#!/usr/bin/env python3
"""Build a server distribution from a git ref into a stable cache directory.

This avoids losing baseline binaries in temp directories and records enough
metadata (commit, jar hash, class hash) to verify which code an A/B run used.

Usage:
  python3 scripts/build-baseline.py --ref 2fd8888 --label baseline
  python3 scripts/build-baseline.py --ref HEAD~2 --label pre-fix --force
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def run(cmd: list[str], *, cwd: Path | None = None, timeout: float | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, cwd=cwd, timeout=timeout, text=True, capture_output=True)


def resolve_commit(ref: str) -> str:
    result = run(["git", "rev-parse", "--verify", f"{ref}^{{commit}}"], cwd=ROOT, timeout=10)
    if result.returncode != 0:
        raise SystemExit(f"unknown git ref {ref!r}: {result.stderr.strip()}")
    return result.stdout.strip()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def class_hash(dist: Path) -> str:
    """Hash sorted class entries in the server jar (ignores build-info timestamps)."""
    jars = sorted((dist / "lib").glob("sdui_frontend-*.jar"))
    if not jars:
        raise SystemExit(f"no sdui_frontend jar under {dist / 'lib'}")
    digest = hashlib.sha256()
    with zipfile.ZipFile(jars[0]) as archive:
        for name in sorted(archive.namelist()):
            if not name.endswith(".class"):
                continue
            digest.update(name.encode())
            digest.update(hashlib.sha256(archive.read(name)).digest())
    return digest.hexdigest()


def extract_ref(commit: str, target: Path) -> None:
    result = subprocess.run(["git", "archive", commit], cwd=ROOT, timeout=120, capture_output=True)
    if result.returncode != 0:
        raise SystemExit(f"git archive failed: {result.stderr.decode(errors='replace')}")
    with tarfile.open(fileobj=io.BytesIO(result.stdout), mode="r:") as archive:
        archive.extractall(target, filter="data")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--ref", default="2fd8888", help="git ref/commit to build (default: 2fd8888)")
    parser.add_argument("--label", default="", help="distribution label (default: short commit)")
    parser.add_argument("--cache-dir", default=str(Path.home() / ".cache" / "sdui-bench"), help="cache directory")
    parser.add_argument("--force", action="store_true", help="rebuild if the distribution already exists")
    args = parser.parse_args()

    commit = resolve_commit(args.ref)
    label = args.label or commit[:7]
    cache_dir = Path(args.cache_dir).expanduser()
    cache_dir.mkdir(parents=True, exist_ok=True)
    out_dir = cache_dir / f"{label}-dist"
    meta_path = cache_dir / f"{label}-dist.json"
    if out_dir.exists() and not args.force:
        print(f"{out_dir} already exists (use --force to rebuild); commit={commit}")
        return 0

    work = Path(tempfile.mkdtemp(prefix=f"sdui-baseline-{label}-", dir=cache_dir))
    try:
        source = work / "source"
        source.mkdir()
        print(f"extracting {commit} ({args.ref}) -> {source}", file=sys.stderr)
        extract_ref(commit, source)
        print("building server distribution (gradlew installDist --no-daemon)...", file=sys.stderr)
        started = time.time()
        build = run(
            ["./gradlew", "installDist", "--no-daemon", "--console=plain"],
            cwd=source / "server",
            timeout=600,
        )
        if build.returncode != 0:
            print(build.stdout[-4000:], file=sys.stderr)
            print(build.stderr[-4000:], file=sys.stderr)
            raise SystemExit(f"gradle installDist failed ({build.returncode})")
        built_dist = source / "server" / "build" / "install" / "sdui_frontend"
        if not (built_dist / "bin" / "sdui_frontend").exists():
            raise SystemExit(f"missing built distribution under {built_dist}")
        if out_dir.exists():
            shutil.rmtree(out_dir)
        shutil.copytree(built_dist, out_dir)
        jar = sorted((out_dir / "lib").glob("sdui_frontend-*.jar"))[0]
        meta = {
            "label": label,
            "ref": args.ref,
            "commit": commit,
            "built_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            "build_seconds": round(time.time() - started, 2),
            "dist": str(out_dir),
            "jar": jar.name,
            "jar_sha256": sha256_file(jar),
            "class_sha256": class_hash(out_dir),
            "command": "python3 scripts/build-baseline.py " + " ".join(sys.argv[1:]),
        }
        meta_path.write_text(json.dumps(meta, indent=2) + "\n")
        (out_dir / "baseline-metadata.json").write_text(json.dumps(meta, indent=2) + "\n")
        print(json.dumps(meta, indent=2))
        return 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
