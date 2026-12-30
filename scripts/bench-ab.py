#!/usr/bin/env python3
"""Paired A/B benchmark runner for the SDUI server.

Can use two already-running server URLs, or start both server distributions
fresh on fixed loopback ports (--a-dist/--b-dist). It compiles
scripts/bench-http.c, logs in to each build, then measures each endpoint with
paired repetitions and reports means, sample SDs, CVs, medians, 95%
confidence intervals, paired speedups and latency percentiles from the load
generator. Raw per-round samples are written to JSONL for reproducibility.

Usage:
  python3 scripts/bench-ab.py --a-url http://127.0.0.1:18081 \
    --b-url http://127.0.0.1:18082 --reps 8 --seconds 2

  # Fresh servers from two built distributions (ports default 18081/18080):
  python3 scripts/bench-ab.py \
    --a-dist ~/.cache/sdui-bench/baseline-dist \
    --b-dist server/build/install/sdui_frontend \
    --label-a baseline --label-b candidate --warmup 3 --reps 8 --seconds 1.5

The load generator is closed-loop HTTP/1.1 keep-alive (no TLS, no gzip).
`--bust` sends a globally unique body field per request (it still pays
response-cache lookup/insert bookkeeping, so it measures render/validate/
serialize path, not cache-hit throughput). Only Python stdlib is used.
See docs/performance.md for interpretation limits.
"""

from __future__ import annotations

import argparse
import json
import math
import os
import random
import re
import shutil
import signal
import socket
import statistics
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BENCH_C = ROOT / "scripts" / "bench-http.c"

# (name, kind, method, path, auth)
ENDPOINTS = [
    ("version", "static", "GET", "/version", "none"),
    ("theme", "static", "GET", "/theme", "none"),
    ("a (static)", "static", "POST", "/content/a", "none"),
    ("a (static + jwt)", "static", "POST", "/content/a", "jwt"),
    ("d (static)", "static", "POST", "/content/d", "jwt"),
    ("gallery (static)", "static", "POST", "/content/gallery", "jwt"),
    ("index (dynamic)", "dynamic", "POST", "/content/index", "jwt"),
    ("pos (dynamic)", "dynamic", "POST", "/content/pos", "jwt"),
    ("delivery (dynamic)", "dynamic", "POST", "/content/delivery", "jwt"),
    ("inventory (dynamic)", "dynamic", "POST", "/content/inventory", "jwt"),
]

# Endpoints served pre-serialized/static; --bust does not change their path.
STATIC_ENDPOINTS = {"version", "theme", "a (static)", "a (static + jwt)", "d (static)", "gallery (static)"}

# Two-sided 95% t critical values for df 1..30, then a few larger values.
T_TABLE = {
    1: 12.706, 2: 4.303, 3: 3.182, 4: 2.776, 5: 2.571, 6: 2.447, 7: 2.365,
    8: 2.306, 9: 2.262, 10: 2.228, 11: 2.201, 12: 2.179, 13: 2.160, 14: 2.145,
    15: 2.131, 16: 2.120, 17: 2.110, 18: 2.101, 19: 2.093, 20: 2.086,
    21: 2.080, 22: 2.074, 23: 2.069, 24: 2.064, 25: 2.060, 26: 2.056,
    27: 2.052, 28: 2.048, 29: 2.045, 30: 2.042, 40: 2.021, 60: 2.000,
    120: 1.980,
}


def t_critical(df: int) -> float:
    if df < 1:
        raise ValueError(f"t_critical needs df >= 1, got {df}")
    if df in T_TABLE:
        return T_TABLE[df]
    if df > 120:
        return 1.960
    # Conservative interpolation between table entries.
    keys = sorted(T_TABLE)
    lower = max(k for k in keys if k <= df)
    upper = min(k for k in keys if k >= df)
    if lower == upper:
        return T_TABLE[lower]
    frac = (df - lower) / (upper - lower)
    return T_TABLE[lower] + frac * (T_TABLE[upper] - T_TABLE[lower])


@dataclass
class Sample:
    endpoint: str
    build: str
    round: int
    order: str
    req_per_s: float
    errors: int
    bytes_per_resp: float
    p50_us: float | None = None
    p95_us: float | None = None
    p99_us: float | None = None
    mean_us: float | None = None


def run_cmd(cmd: list[str], *, cwd: Path | None = None, timeout: float | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, cwd=cwd, timeout=timeout, text=True, capture_output=True)


def read_loadavg() -> list[float]:
    try:
        parts = Path("/proc/loadavg").read_text().split()
        return [float(parts[0]), float(parts[1]), float(parts[2])]
    except Exception:
        return [float("nan")] * 3


def git_revision() -> tuple[str, bool]:
    try:
        head = run_cmd(["git", "rev-parse", "HEAD"], cwd=ROOT, timeout=5).stdout.strip()
        dirty = bool(run_cmd(["git", "status", "--porcelain"], cwd=ROOT, timeout=5).stdout.strip())
        return head or "unknown", dirty
    except Exception:
        return "unknown", False


def read_build_meta(dist: str | None) -> dict | None:
    if not dist:
        return None
    path = Path(dist).expanduser() / "baseline-metadata.json"
    if not path.exists():
        return None
    try:
        return json.loads(path.read_text())
    except Exception:
        return None


def parse_base(url: str) -> tuple[str, int]:
    match = re.match(r"^(https?)://([^/:]+)(?::(\d+))?", url)
    if not match:
        raise SystemExit(f"invalid URL: {url}")
    host, port = match.group(2), match.group(3)
    if not port:
        raise SystemExit(f"URL needs an explicit port: {url}")
    return host, int(port)


class ManagedServer:
    """Starts one server distribution on a fixed loopback port and stops it cleanly."""

    def __init__(self, dist: Path, port: int, log_dir: Path, label: str):
        self.dist = Path(dist).expanduser().resolve()
        self.port = port
        self.label = label
        self.log_path = log_dir / f"server-{label}.log"
        self.process: subprocess.Popen[bytes] | None = None
        self._log_handle = None

    @property
    def url(self) -> str:
        return f"http://127.0.0.1:{self.port}"

    def start(self) -> str:
        binary = self.dist / "bin" / "sdui_frontend"
        if not binary.exists():
            raise SystemExit(f"server distribution not found: {binary}")
        try:
            with socket.create_connection(("127.0.0.1", self.port), timeout=0.2):
                raise SystemExit(
                    f"port {self.port} is already in use; stop the existing server before starting {self.label}"
                )
        except OSError:
            pass
        instance = f"sdui-ab-{self.label.lower()}-{os.getpid()}-{time.time_ns()}"
        env = os.environ.copy()
        for key in list(env):
            if key in {"BACKEND_HOST", "THEME_FILE", "INSTANCE_ID", "PORT"} or key.startswith(("SDUI_", "JWT_", "AUTH_")):
                env.pop(key, None)
        env["PORT"] = str(self.port)
        env["INSTANCE_ID"] = instance
        self.log_path.parent.mkdir(parents=True, exist_ok=True)
        self._log_handle = open(self.log_path, "wb")
        self.process = subprocess.Popen(
            [str(binary)],
            cwd=str(ROOT),
            env=env,
            stdout=self._log_handle,
            stderr=subprocess.STDOUT,
            start_new_session=True,
        )
        deadline = time.time() + 20
        while time.time() < deadline:
            if self.process.poll() is not None:
                self._log_handle.flush()
                raise SystemExit(
                    f"server {self.label} exited with {self.process.returncode}; log {self.log_path}:\n{self.tail()}"
                )
            try:
                with urllib.request.urlopen(self.url + "/health", timeout=1) as response:
                    if response.status == 200:
                        health = json.loads(response.read().decode())
                        if health.get("instance") != instance:
                            raise SystemExit(
                                f"port {self.port} answered by another instance {health.get('instance')!r}, expected {instance!r}"
                            )
                        return self.url
            except SystemExit:
                raise
            except Exception:
                time.sleep(0.1)
        self.stop()
        raise SystemExit(f"server {self.label} did not answer /health on {self.url}; log {self.log_path}:\n{self.tail()}")

    def stop(self) -> None:
        if self.process is not None and self.process.poll() is None:
            try:
                os.killpg(os.getpgid(self.process.pid), signal.SIGTERM)
            except Exception:
                pass
            try:
                self.process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                try:
                    os.killpg(os.getpgid(self.process.pid), signal.SIGKILL)
                except Exception:
                    pass
                try:
                    self.process.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    pass
        if self._log_handle is not None:
            try:
                self._log_handle.close()
            except Exception:
                pass
            self._log_handle = None

    def tail(self, lines: int = 20) -> str:
        try:
            return "\n".join(self.log_path.read_text(errors="replace").splitlines()[-lines:])
        except Exception:
            return ""


def login(base: str) -> str:
    data = json.dumps({"username": "admin", "password": "admin"}).encode()
    req = urllib.request.Request(
        base.rstrip("/") + "/auth/login",
        data=data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=10) as resp:
                payload = json.loads(resp.read().decode())
                token = payload.get("token")
                if not token:
                    raise SystemExit(f"login on {base} returned no token")
                return str(token)
        except (urllib.error.URLError, TimeoutError) as error:
            if attempt == 4:
                raise SystemExit(f"could not log in to {base}: {error}")
            time.sleep(0.5)
    raise AssertionError("unreachable")


def preflight_body(method: str, bust: bool) -> bytes | None:
    if method != "POST":
        return None
    return b'{"_b":"preflight"}' if bust else b"{}"


def preflight(base: str, method: str, path: str, token: str | None, bust: bool = False) -> tuple[int, int]:
    headers = {
        "Content-Type": "application/json",
        "Accept-Language": "en",
        "X-SDUI-Client-Version": "3",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = preflight_body(method, bust)
    req = urllib.request.Request(base.rstrip("/") + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            body = resp.read()
            return resp.status, len(body)
    except urllib.error.HTTPError as error:
        return error.code, 0


def parse_bench_output(line: str) -> tuple[float, int, float, dict[str, float | None]]:
    match = re.search(r":\s*([0-9.]+)\s+req/s.*?([0-9]+) errors, ([0-9.]+) B/resp", line)
    if not match:
        raise ValueError(f"cannot parse bench-http output: {line!r}")
    latency: dict[str, float | None] = {"p50_us": None, "p95_us": None, "p99_us": None, "mean_us": None}
    latency_match = re.search(
        r"p50=([0-9.]+)us p95=([0-9.]+)us p99=([0-9.]+)us max=[0-9.]+us mean=([0-9.]+)us", line
    )
    if latency_match:
        latency = {
            "p50_us": float(latency_match.group(1)),
            "p95_us": float(latency_match.group(2)),
            "p99_us": float(latency_match.group(3)),
            "mean_us": float(latency_match.group(4)),
        }
    return float(match.group(1)), int(match.group(2)), float(match.group(3)), latency


class SequenceCounter:
    """Deterministic, non-overlapping 16-digit body counters across bench-http runs."""

    STRIDE = 10_000_000_000_000

    def __init__(self, start: int = 1) -> None:
        self.value = start

    def next(self) -> int:
        current = self.value
        self.value = (self.value + self.STRIDE) % 10_000_000_000_000_000
        return current


def bench_once(
    client: Path,
    host: str,
    port: int,
    method: str,
    path: str,
    token: str | None,
    seconds: float,
    concurrency: int,
    bust: bool = False,
    sequence_base: int = 0,
) -> tuple[float, int, float, dict[str, float | None]]:
    token_arg = token if token is not None else "-"
    result = run_cmd(
        [
            str(client), host, str(port), method, path, token_arg, str(seconds), str(concurrency),
            "1" if bust else "0", str(sequence_base),
        ],
        timeout=seconds + 40,
    )
    if result.returncode != 0:
        raise SystemExit(f"bench-http failed ({result.returncode}): {result.stderr.strip()}")
    line = result.stdout.strip()
    try:
        return parse_bench_output(line)
    except ValueError as error:
        raise SystemExit(str(error)) from error


def summarize(values: list[float]) -> tuple[float, float, float, float]:
    if not values:
        raise ValueError("summarize needs at least one value")
    mean = statistics.fmean(values)
    sd = statistics.stdev(values) if len(values) > 1 else 0.0
    half = t_critical(max(1, len(values) - 1)) * sd / math.sqrt(len(values)) if len(values) > 1 else 0.0
    return mean, sd, mean - half, mean + half


def paired_ratio(a_values: list[float], b_values: list[float]) -> tuple[float, float, float]:
    if len(a_values) != len(b_values):
        raise ValueError(f"paired_ratio needs equal lengths, got {len(a_values)} and {len(b_values)}")
    ratios = [math.log(b / a) for a, b in zip(a_values, b_values) if a > 0 and b > 0]
    if not ratios:
        return float("nan"), float("nan"), float("nan")
    geo = math.exp(statistics.fmean(ratios))
    if len(ratios) == 1:
        return geo, geo, geo
    sd = statistics.stdev(ratios)
    half = t_critical(len(ratios) - 1) * sd / math.sqrt(len(ratios))
    return geo, math.exp(statistics.fmean(ratios) - half), math.exp(statistics.fmean(ratios) + half)


def is_resolved(lo: float, hi: float) -> bool:
    if not (math.isfinite(lo) and math.isfinite(hi)):
        return False
    return not (lo <= 1.0 <= hi)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--a-url", help="baseline server URL (or use --a-dist/--b-dist)")
    parser.add_argument("--b-url", help="candidate server URL (or use --a-dist/--b-dist)")
    parser.add_argument("--a-dist", help="baseline server distribution directory (starts a fresh server)")
    parser.add_argument("--b-dist", help="candidate server distribution directory (starts a fresh server)")
    parser.add_argument("--a-port", type=int, default=18081)
    parser.add_argument("--b-port", type=int, default=18080)
    parser.add_argument("--label-a", default="A")
    parser.add_argument("--label-b", default="B")
    parser.add_argument("--reps", type=int, default=8, help="paired rounds per endpoint (default 8)")
    parser.add_argument("--seconds", type=float, default=2.0, help="measured seconds per sample (default 2)")
    parser.add_argument("--warmup", type=float, default=3.0, help="warm-up seconds per build/endpoint (default 3)")
    parser.add_argument("--concurrency", type=int, default=50)
    parser.add_argument("--seed", type=int, default=20261229)
    parser.add_argument("--only", default="", help="comma-separated endpoint names (substring match)")
    parser.add_argument("--jsonl", default="")
    parser.add_argument("--markdown", default="")
    parser.add_argument("--log-dir", default="", help="directory for managed server logs (default: temporary)")
    parser.add_argument("--no-preflight", action="store_true")
    parser.add_argument("--bust", action="store_true", help="send a globally unique body field per request (render path, not cache hits)")
    parser.add_argument("--cv-warn", type=float, default=15.0, help="warn/mark rows whose sample CV exceeds this percent (default 15)")
    parser.add_argument("--max-load", type=float, default=0.0, help="abort before measuring if 1-min loadavg exceeds this (0 = warn only)")
    parser.add_argument("--allow-low-reps", action="store_true", help="permit --reps below 5 (for smoke tests only)")
    args = parser.parse_args()

    if args.reps < 2:
        raise SystemExit("--reps must be at least 2 to estimate variance")
    if args.seconds <= 0 or args.warmup < 0 or args.concurrency < 1:
        raise SystemExit("--seconds and --concurrency must be positive; --warmup must be >= 0")
    if not (1 <= args.a_port <= 65535 and 1 <= args.b_port <= 65535):
        raise SystemExit("--a-port and --b-port must be in 1..65535")
    if args.a_dist and args.a_port == args.b_port:
        raise SystemExit("--a-port and --b-port must differ when starting managed servers")
    if args.reps < 5 and not args.allow_low_reps:
        raise SystemExit("--reps below 5 is too noisy for conclusions; pass --allow-low-reps for smoke tests")
    if bool(args.a_dist) != bool(args.b_dist):
        raise SystemExit("--a-dist and --b-dist must be given together")
    if args.a_dist and (args.a_url or args.b_url):
        raise SystemExit("use either --a-url/--b-url or --a-dist/--b-dist, not both")
    if not args.a_dist and (not args.a_url or not args.b_url):
        raise SystemExit("provide --a-url and --b-url, or --a-dist and --b-dist")

    load_before = read_loadavg()
    nproc = os.cpu_count() or 0
    if load_before[0] == load_before[0] and nproc and load_before[0] > max(1.0, nproc * 0.75):
        print(
            f"WARN host load is high before measuring: loadavg={load_before[0]:.1f} on {nproc} CPUs",
            file=sys.stderr,
        )
    if args.max_load > 0 and load_before[0] > args.max_load:
        raise SystemExit(
            f"host 1-min loadavg {load_before[0]:.1f} exceeds --max-load {args.max_load}; retry on a quieter host"
        )

    work = Path(tempfile.mkdtemp(prefix="sdui-bench-ab."))
    log_dir = Path(args.log_dir).expanduser() if args.log_dir else work
    log_dir.mkdir(parents=True, exist_ok=True)
    managed_a: ManagedServer | None = None
    managed_b: ManagedServer | None = None
    try:
        if args.a_dist:
            managed_a = ManagedServer(Path(args.a_dist), args.a_port, log_dir, "A")
            managed_b = ManagedServer(Path(args.b_dist), args.b_port, log_dir, "B")
            a_url = managed_a.start()
            b_url = managed_b.start()
        else:
            a_url = args.a_url
            b_url = args.b_url

        client = work / "bench-http"
        cc = os.environ.get("CC", "cc")
        built = run_cmd([cc, "-O2", "-pthread", "-o", str(client), str(BENCH_C)])
        if built.returncode != 0:
            raise SystemExit(f"failed to compile bench-http: {built.stderr}")

        token_a = login(a_url)
        token_b = login(b_url)

        only = [part.strip() for part in args.only.split(",") if part.strip()]
        endpoints = [e for e in ENDPOINTS if not only or any(part in e[0] for part in only)]
        if not endpoints:
            raise SystemExit(f"no endpoints match --only {args.only!r}")

        rng = random.Random(args.seed)
        # Randomize endpoint block order (recorded seed makes it reproducible).
        rng.shuffle(endpoints)

        print(
            f"A={a_url} B={b_url} reps={args.reps} seconds={args.seconds} "
            f"warmup={args.warmup} concurrency={args.concurrency} seed={args.seed} bust={args.bust} "
            f"load={load_before[0]:.1f}",
            file=sys.stderr,
        )
        print("endpoints:", ", ".join(e[0] for e in endpoints), file=sys.stderr)

        samples: list[Sample] = []
        preflight_info: dict[str, dict] = {}
        sequence = SequenceCounter()
        for name, kind, method, path, auth in endpoints:
            if args.bust and name in STATIC_ENDPOINTS:
                print(f"NOTE {name}: static endpoint ignores --bust body", file=sys.stderr)

            # Preflight correctness/size check (not measured), in the same mode.
            info = {}
            if not args.no_preflight:
                status_a, size_a = preflight(a_url, method, path, token_a if auth == "jwt" else None, args.bust)
                status_b, size_b = preflight(b_url, method, path, token_b if auth == "jwt" else None, args.bust)
                if status_a != 200 or status_b != 200:
                    raise SystemExit(f"preflight {name}: status A={status_a} B={status_b}")
                if size_a != size_b:
                    print(f"WARN {name}: response size differs A={size_a} B={size_b}", file=sys.stderr)
                info = {"status_a": status_a, "status_b": status_b, "bytes_a": size_a, "bytes_b": size_b}
            preflight_info[name] = info

            # Warm both builds identically, one after the other, never simultaneously.
            if args.warmup > 0:
                order = ["A", "B"] if rng.random() < 0.5 else ["B", "A"]
                for which in order:
                    if which == "A":
                        bench_once(client, *parse_base(a_url), method, path, token_a if auth == "jwt" else None, args.warmup, args.concurrency, args.bust, sequence.next())
                    else:
                        bench_once(client, *parse_base(b_url), method, path, token_b if auth == "jwt" else None, args.warmup, args.concurrency, args.bust, sequence.next())

            a_host, a_port = parse_base(a_url)
            b_host, b_port = parse_base(b_url)
            a_values: list[float] = []
            b_values: list[float] = []
            for round_index in range(1, args.reps + 1):
                # Random per-round order (recorded seed makes it reproducible).
                order = ["A", "B"] if rng.random() < 0.5 else ["B", "A"]
                for position, which in enumerate(order):
                    if which == "A":
                        rate, errors, bytes_per, latency = bench_once(
                            client, a_host, a_port, method, path, token_a if auth == "jwt" else None,
                            args.seconds, args.concurrency, args.bust, sequence.next(),
                        )
                        a_values.append(rate)
                    else:
                        rate, errors, bytes_per, latency = bench_once(
                            client, b_host, b_port, method, path, token_b if auth == "jwt" else None,
                            args.seconds, args.concurrency, args.bust, sequence.next(),
                        )
                        b_values.append(rate)
                    samples.append(
                        Sample(
                            endpoint=name,
                            build=which,
                            round=round_index,
                            order="first" if position == 0 else "second",
                            req_per_s=rate,
                            errors=errors,
                            bytes_per_resp=bytes_per,
                            **latency,
                        )
                    )
                    if errors:
                        raise SystemExit(f"sample {name} build {which} round {round_index} had {errors} errors")
            print(
                f"done {name}: A={statistics.fmean(a_values):.0f} B={statistics.fmean(b_values):.0f} req/s",
                file=sys.stderr,
            )

        # Summary table
        rows = []
        for name, kind, method, path, auth in ENDPOINTS:
            if name not in preflight_info:
                continue
            a_values = [s.req_per_s for s in samples if s.endpoint == name and s.build == "A"]
            b_values = [s.req_per_s for s in samples if s.endpoint == name and s.build == "B"]
            if not a_values or not b_values:
                continue
            a_mean, a_sd, a_lo, a_hi = summarize(a_values)
            b_mean, b_sd, b_lo, b_hi = summarize(b_values)
            ratio, r_lo, r_hi = paired_ratio(a_values, b_values)
            resolved = "yes" if is_resolved(r_lo, r_hi) else "no"
            a_cv = a_sd / a_mean if a_mean else 0.0
            b_cv = b_sd / b_mean if b_mean else 0.0
            noisy = max(a_cv, b_cv) * 100.0 > args.cv_warn
            a_lat = [s.p50_us for s in samples if s.endpoint == name and s.build == "A" and s.p50_us is not None]
            b_lat = [s.p50_us for s in samples if s.endpoint == name and s.build == "B" and s.p50_us is not None]
            rows.append({
                "endpoint": name,
                "kind": kind,
                "auth": auth,
                "n": len(a_values),
                "a_mean": a_mean,
                "a_median": statistics.median(a_values),
                "a_sd": a_sd,
                "a_ci": [a_lo, a_hi],
                "b_mean": b_mean,
                "b_median": statistics.median(b_values),
                "b_sd": b_sd,
                "b_ci": [b_lo, b_hi],
                "paired_ratio": ratio,
                "paired_ci": [r_lo, r_hi],
                "arith_ratio": b_mean / a_mean if a_mean else float("nan"),
                "resolved": resolved,
                "noisy": noisy,
                "a_cv": a_cv,
                "b_cv": b_cv,
                "a_p50_us": statistics.median(a_lat) if a_lat else None,
                "b_p50_us": statistics.median(b_lat) if b_lat else None,
                "preflight": preflight_info[name],
            })

        load_after = read_loadavg()
        commit, dirty = git_revision()
        a_build = read_build_meta(args.a_dist)
        b_build = read_build_meta(args.b_dist)
        noisy_rows = [r["endpoint"] for r in rows if r["noisy"]]
        multiplicity_note = (
            f"Per-endpoint 95% CIs are exploratory over {len(rows)} endpoints "
            f"(independent-null chance of at least one false 'resolved' ≈ "
            f"{(1.0 - 0.95 ** len(rows)) * 100.0:.0f}%); treat 'resolved' as a lead, not a family-wise proof."
        )
        meta = {
            "type": "meta",
            "a_url": a_url,
            "b_url": b_url,
            "a_dist": args.a_dist,
            "b_dist": args.b_dist,
            "reps": args.reps,
            "seconds": args.seconds,
            "warmup": args.warmup,
            "concurrency": args.concurrency,
            "seed": args.seed,
            "label_a": args.label_a,
            "label_b": args.label_b,
            "bust": args.bust,
            "commit": commit,
            "dirty": dirty,
            "nproc": nproc,
            "load_before": load_before,
            "load_after": load_after,
            "log_dir": str(log_dir) if args.log_dir else None,
            "endpoints": [e[0] for e in endpoints],
            "a_build": a_build,
            "b_build": b_build,
            "timestamp": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        }

        md = []
        md.append(f"# A/B benchmark: {args.label_a} vs {args.label_b}\n")
        md.append(
            f"reps={args.reps} x {args.seconds}s per build/endpoint, concurrency={args.concurrency}, "
            f"warmup={args.warmup}s, seed={args.seed}, loopback HTTP/1.1 keep-alive (no TLS/gzip), "
            f"commit={commit}{' (dirty)' if dirty else ''}, load_before={load_before[0]:.1f}, "
            f"load_after={load_after[0]:.1f}"
            + ("\nBody-field cache-busting (`{\"_b\":\"<counter>\"}`, globally unique per request; static endpoints unaffected).\n" if args.bust else "\n")
        )
        md.append(
            "| Endpoint | Kind | Auth | n | " + args.label_a
            + " mean req/s (SD, CV, median) | 95% CI | " + args.label_b
            + " mean req/s (SD, CV, median) | 95% CI | Paired geo-mean ratio B/A (95% CI) | Resolved |"
        )
        md.append("| --- | --- | --- | ---: | ---: | --- | ---: | --- | ---: | --- |")
        for row in rows:
            resolved_label = row["resolved"] + (" (noisy)" if row["noisy"] else "")
            md.append(
                f"| `{row['endpoint']}` | {row['kind']} | {row['auth']} | {row['n']} | "
                f"{row['a_mean']:.0f} ({row['a_sd']:.0f}, {row['a_cv']*100:.1f}%, {row['a_median']:.0f}) | "
                f"[{row['a_ci'][0]:.0f}, {row['a_ci'][1]:.0f}] | "
                f"{row['b_mean']:.0f} ({row['b_sd']:.0f}, {row['b_cv']*100:.1f}%, {row['b_median']:.0f}) | "
                f"[{row['b_ci'][0]:.0f}, {row['b_ci'][1]:.0f}] | "
                f"**{row['paired_ratio']:.2f}×** [{row['paired_ci'][0]:.2f}, {row['paired_ci'][1]:.2f}] | {resolved_label} |"
            )
        md.append("")
        if noisy_rows:
            md.append(f"WARN: high variance (CV > {args.cv_warn:.0f}%) on: {', '.join(noisy_rows)}. Re-run on a quieter host or increase warmup/reps.")
        if args.bust:
            md.append("Note: `--bust` measures render/validate/serialize plus response-cache bookkeeping; it is not a cache-hit benchmark.")
        md.append(multiplicity_note)
        if load_before[0] > max(1.0, nproc * 0.75) or load_after[0] > max(1.0, nproc * 0.75):
            md.append(f"WARN: host load was high during the run (load_before={load_before[0]:.1f}, load_after={load_after[0]:.1f}, nproc={nproc}).")
        markdown = "\n".join(md) + "\n"
        print(markdown)

        if args.markdown:
            Path(args.markdown).write_text(markdown)
        if args.jsonl:
            with open(args.jsonl, "w", encoding="utf-8") as handle:
                handle.write(json.dumps(meta) + "\n")
                for sample in samples:
                    handle.write(json.dumps({"type": "sample", **sample.__dict__}) + "\n")
                for row in rows:
                    handle.write(json.dumps({"type": "summary", **row}) + "\n")
        return 0
    finally:
        if managed_b is not None:
            managed_b.stop()
        if managed_a is not None:
            managed_a.stop()
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
