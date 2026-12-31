#!/usr/bin/env python3
"""Fetch real server pages and render deterministic offscreen UI previews.

Usage:
  python3 scripts/preview-ui.py --label before
  python3 scripts/preview-ui.py --label after --base http://127.0.0.1:18080
  python3 scripts/preview-ui.py --label after --sizes 390x844,1280x900

Starts a fresh server distribution on 18090 unless --base is given, logs in as
admin/admin, saves the page JSON responses, runs the desktop preview test
(PagePreviewScreenshotTest), and writes PNGs + a contact sheet under
/tmp/opencode/ui-preview/<label>/.
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DIST = ROOT / "server" / "build" / "install" / "sdui_frontend"

# (name, path, body, expected-status?) -- order matters for stateful pages:
# non-mutating pages first, then cart/order/ship/notification mutations.
PAGES = [
    ("index", "/content/index", {}),
    ("basics", "/content/b", {}),
    ("pos", "/content/pos", {}),
    ("pos-product", "/content/pos/product", {"id": "sofa-lennart"}),
    ("pos-cart-empty", "/content/pos/cart", {}),
    ("pos-cart", "/content/pos/cart", {"add": "sofa-lennart", "qty": "1"}),
    ("pos-checkout", "/content/pos/checkout", {}),
    ("delivery", "/content/delivery", {}),
    ("delivery-detail-open", "/content/delivery/detail", {"id": "D-1001"}),
    ("delivery-detail-onway", "/content/delivery/detail", {"id": "D-1003"}),
    ("delivery-detail-done", "/content/delivery/detail", {"id": "D-1004"}),
    ("inhouse", "/content/inhouse", {}),
    ("time", "/content/inhouse/time", {}),
    ("warehouse", "/content/warehouse", {}),
    ("warehouse-receive", "/content/warehouse/receive", {}),
    ("warehouse-ship", "/content/warehouse/ship", {}),
    ("revenue", "/content/revenue", {}),
    ("invoice", "/content/revenue/invoice", {"id": "INV-2402"}),
    ("inventory", "/content/inventory", {}),
    ("inventory-item", "/content/inventory/item", {"sku": "sofa-lennart"}),
    ("customers", "/content/customers", {}),
    ("customer-detail", "/content/customers/detail", {"id": "C-1"}),
    ("production", "/content/production", {}),
    ("work-order", "/content/production/detail", {"id": "WO-501"}),
    ("purchasing", "/content/purchasing", {}),
    ("purchase-order", "/content/purchasing/detail", {"id": "PO-102"}),
    ("service", "/content/service", {}),
    ("service-detail", "/content/service/detail", {"id": "ST-501"}),
    ("contract", "/content/contract", {}),
    ("agreements", "/content/contract/list", {}),
    ("info", "/content/info", {}),
    ("notifications", "/content/notifications", {}),
    ("images", "/content/images", {}),
    ("capabilities", "/content/capabilities", {}),
    ("gallery", "/content/gallery", {}),
    ("swt", "/content/swt", {}),
    ("swt-plant", "/content/swt/plant", {}),
    ("island", "/content/island/demo", {}),
    ("e", "/content/e", {"abTpuT": "Hello preview"}),
    ("legacy-a", "/content/a", {}),
    ("legacy-c", "/content/c", {}),
    ("legacy-d", "/content/d", {}),
    ("pos-order", "/content/pos/order", {"payment": "invoice", "customer": "C-1"}),
    ("warehouse-pallet", "/content/warehouse/pallet", {"sku": "WIDGET-1", "quantity": "2"}),
    ("warehouse-storage", "/content/warehouse/storage", {"pallet": "P-1", "stellplatz": "A-01-1"}),
    ("notifications-empty", "/content/notifications/clear", {}),
]


class ManagedServer:
    def __init__(self, dist: Path, port: int, log_path: Path):
        self.dist = dist
        self.port = port
        self.log_path = log_path
        self.proc = None
        self._log = None

    @property
    def url(self) -> str:
        return f"http://127.0.0.1:{self.port}"

    def start(self) -> str:
        binary = self.dist / "bin" / "sdui_frontend"
        if not binary.exists():
            raise SystemExit(f"server distribution not found: {binary}")
        try:
            with socket.create_connection(("127.0.0.1", self.port), timeout=0.2):
                raise SystemExit(f"port {self.port} is in use; stop the server or pass --base/--port")
        except OSError:
            pass
        self.log_path.parent.mkdir(parents=True, exist_ok=True)
        self._log = open(self.log_path, "wb")
        env = os.environ.copy()
        for key in list(env):
            if key.startswith(("SDUI_", "JWT_", "AUTH_")) or key in {"INSTANCE_ID", "PORT", "BACKEND_HOST"}:
                env.pop(key, None)
        env["PORT"] = str(self.port)
        self.proc = subprocess.Popen(
            [str(binary)], cwd=str(ROOT), env=env, stdout=self._log, stderr=subprocess.STDOUT,
            start_new_session=True,
        )
        deadline = time.time() + 20
        while time.time() < deadline:
            if self.proc.poll() is not None:
                raise SystemExit(f"server exited {self.proc.returncode}: {self.log_path}")
            try:
                with urllib.request.urlopen(self.url + "/health", timeout=1) as resp:
                    if resp.status == 200:
                        return self.url
            except Exception:
                time.sleep(0.1)
        self.stop()
        raise SystemExit(f"server did not answer on {self.url}")

    def stop(self) -> None:
        if self.proc is not None and self.proc.poll() is None:
            try:
                os.killpg(os.getpgid(self.proc.pid), signal.SIGTERM)
            except Exception:
                pass
            try:
                self.proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                try:
                    os.killpg(os.getpgid(self.proc.pid), signal.SIGKILL)
                except Exception:
                    pass
        if self._log is not None:
            self._log.close()
            self._log = None


def login(base: str) -> str:
    data = json.dumps({"username": "admin", "password": "admin"}).encode()
    req = urllib.request.Request(
        base.rstrip("/") + "/auth/login", data=data,
        headers={"Content-Type": "application/json"}, method="POST",
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        payload = json.loads(resp.read().decode())
        token = payload.get("token")
        if not token:
            raise SystemExit(f"login on {base} returned no token")
        return str(token)


def fetch(base: str, token: str, path: str, body: dict) -> bytes:
    req = urllib.request.Request(
        base.rstrip("/") + path,
        data=json.dumps(body).encode(),
        headers={
            "Content-Type": "application/json",
            "Accept-Language": "en",
            "X-SDUI-Client-Version": "3",
            "Authorization": f"Bearer {token}",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        return resp.read()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--label", default="current")
    parser.add_argument("--base", default="")
    parser.add_argument("--dist", default=str(DEFAULT_DIST))
    parser.add_argument("--port", type=int, default=18090)
    parser.add_argument("--out", default="")
    parser.add_argument("--sizes", default="390x1600,1280x1000")
    parser.add_argument("--only", default="", help="comma-separated page names")
    args = parser.parse_args()

    base_dir = Path("/tmp/opencode/ui-preview")
    out_dir = Path(args.out) if args.out else base_dir / args.label
    pages_dir = out_dir / "pages"
    screens_dir = out_dir / "screens"
    if pages_dir.exists():
        shutil.rmtree(pages_dir)
    if screens_dir.exists():
        shutil.rmtree(screens_dir)
    pages_dir.mkdir(parents=True)
    screens_dir.mkdir(parents=True)

    server = None
    base = args.base
    try:
        if not base:
            server = ManagedServer(Path(args.dist), args.port, out_dir / "server.log")
            base = server.start()
        token = login(base)
        only = [part.strip() for part in args.only.split(",") if part.strip()]
        count = 0
        for name, path, body in PAGES:
            if only and not any(part in name for part in only):
                continue
            try:
                payload = fetch(base, token, path, body)
            except Exception as error:
                print(f"WARN {name} ({path}): {error}", file=sys.stderr)
                continue
            (pages_dir / f"{name}.json").write_bytes(payload)
            count += 1
        print(f"fetched {count} pages into {pages_dir}", file=sys.stderr)
    finally:
        if server is not None:
            server.stop()

    env = os.environ.copy()
    env["SDUI_PREVIEW_INPUT"] = str(pages_dir)
    env["SDUI_PREVIEW_OUTPUT"] = str(screens_dir)
    env["SDUI_PREVIEW_SIZES"] = args.sizes
    local_sdk = Path.home() / ".local" / "android-sdk"
    if "ANDROID_HOME" not in env and local_sdk.is_dir():
        env["ANDROID_HOME"] = str(local_sdk)
    result = subprocess.run(
        ["./gradlew", ":shared:desktopTest", "--tests", "nyx.sdui.ui.PagePreviewScreenshotTest", "--rerun",
         "--no-daemon", "--console=plain", "--max-workers=1",
         "-Dorg.gradle.jvmargs=-Xmx1400m -XX:MaxMetaspaceSize=512m",
         "-Dkotlin.daemon.jvmargs=-Xmx800m"],
        cwd=str(ROOT / "client"), env=env, text=True, capture_output=True, timeout=420,
    )
    if result.returncode != 0:
        print(result.stdout[-4000:], file=sys.stderr)
        print(result.stderr[-4000:], file=sys.stderr)
        return result.returncode
    print(f"previews written to {screens_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
