#!/usr/bin/env python3
"""Paired A/B benchmark runner for the SDUI server.

Starts from two already-running server URLs (A = baseline, B = candidate),
compiles scripts/bench-http.c, logs in to each build, then measures each
endpoint with paired, alternating-order repetitions and reports means,
sample standard deviations, 95% confidence intervals and paired speedups.

Usage:
  python3 scripts/bench-ab.py --a-url http://127.0.0.1:18081 \
    --b-url http://127.0.0.1:18082 --reps 8 --seconds 2

The load generator is closed-loop HTTP/1.1 keep-alive (no TLS, no gzip);
see docs/performance.md for interpretation limits. Only Python stdlib is used.
"""

from __future__ import annotations

import argparse
import json
import math
import os
import random
import re
import shutil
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


def run_cmd(cmd: list[str], *, cwd: Path | None = None, timeout: float | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, cwd=cwd, timeout=timeout, text=True, capture_output=True)


def parse_base(url: str) -> tuple[str, int]:
    match = re.match(r"^(https?)://([^/:]+)(?::(\d+))?", url)
    if not match:
        raise SystemExit(f"invalid URL: {url}")
    host, port = match.group(2), match.group(3)
    if not port:
        raise SystemExit(f"URL needs an explicit port: {url}")
    return host, int(port)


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


def preflight(base: str, method: str, path: str, token: str | None) -> tuple[int, int]:
    headers = {
        "Content-Type": "application/json",
        "Accept-Language": "en",
        "X-SDUI-Client-Version": "3",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = b"{}" if method == "POST" else None
    req = urllib.request.Request(base.rstrip("/") + path, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=15) as resp:
        body = resp.read()
        return resp.status, len(body)


def bench_once(client: Path, host: str, port: int, method: str, path: str, token: str | None, seconds: float, concurrency: int, bust: bool = False) -> tuple[float, int, float]:
    token_arg = token if token is not None else "-"
    result = run_cmd([str(client), host, str(port), method, path, token_arg, str(seconds), str(concurrency), "1" if bust else "0"], timeout=seconds + 30)
    if result.returncode != 0:
        raise SystemExit(f"bench-http failed ({result.returncode}): {result.stderr.strip()}")
    line = result.stdout.strip()
    match = re.search(r":\s*([0-9.]+)\s+req/s.*?([0-9]+) errors, ([0-9.]+) B/resp", line)
    if not match:
        raise SystemExit(f"cannot parse bench-http output: {line!r}")
    return float(match.group(1)), int(match.group(2)), float(match.group(3))


def summarize(values: list[float]) -> tuple[float, float, float, float]:
    mean = statistics.fmean(values)
    sd = statistics.stdev(values) if len(values) > 1 else 0.0
    half = t_critical(max(1, len(values) - 1)) * sd / math.sqrt(len(values)) if len(values) > 1 else 0.0
    return mean, sd, mean - half, mean + half


def paired_ratio(a_values: list[float], b_values: list[float]) -> tuple[float, float, float]:
    ratios = [math.log(b / a) for a, b in zip(a_values, b_values) if a > 0 and b > 0]
    if not ratios:
        return float("nan"), float("nan"), float("nan")
    geo = math.exp(statistics.fmean(ratios))
    if len(ratios) == 1:
        return geo, geo, geo
    sd = statistics.stdev(ratios)
    half = t_critical(len(ratios) - 1) * sd / math.sqrt(len(ratios))
    return geo, math.exp(statistics.fmean(ratios) - half), math.exp(statistics.fmean(ratios) + half)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--a-url", required=True)
    parser.add_argument("--b-url", required=True)
    parser.add_argument("--label-a", default="A")
    parser.add_argument("--label-b", default="B")
    parser.add_argument("--reps", type=int, default=8, help="paired rounds per endpoint (default 8)")
    parser.add_argument("--seconds", type=float, default=2.0, help="measured seconds per sample (default 2)")
    parser.add_argument("--warmup", type=float, default=1.0, help="warm-up seconds per build/endpoint (default 1)")
    parser.add_argument("--concurrency", type=int, default=50)
    parser.add_argument("--seed", type=int, default=20261229)
    parser.add_argument("--only", default="", help="comma-separated endpoint names (substring match)")
    parser.add_argument("--jsonl", default="")
    parser.add_argument("--markdown", default="")
    parser.add_argument("--no-preflight", action="store_true")
    parser.add_argument("--bust", action="store_true", help="append a unique query per request (measures render path, not cache hits)")
    args = parser.parse_args()

    if args.reps < 2:
        raise SystemExit("--reps must be at least 2 to estimate variance")

    a_host, a_port = parse_base(args.a_url)
    b_host, b_port = parse_base(args.b_url)

    work = Path(tempfile.mkdtemp(prefix="sdui-bench-ab."))
    try:
        client = work / "bench-http"
        cc = os.environ.get("CC", "cc")
        built = run_cmd([cc, "-O2", "-pthread", "-o", str(client), str(BENCH_C)])
        if built.returncode != 0:
            raise SystemExit(f"failed to compile bench-http: {built.stderr}")

        token_a = login(args.a_url)
        token_b = login(args.b_url)

        only = [part.strip() for part in args.only.split(",") if part.strip()]
        endpoints = [e for e in ENDPOINTS if not only or any(part in e[0] for part in only)]
        if not endpoints:
            raise SystemExit(f"no endpoints match --only {args.only!r}")

        rng = random.Random(args.seed)
        # Randomize endpoint block order (recorded seed makes it reproducible).
        rng.shuffle(endpoints)

        print(
            f"A={args.a_url} B={args.b_url} reps={args.reps} seconds={args.seconds} "
            f"warmup={args.warmup} concurrency={args.concurrency} seed={args.seed} bust={args.bust}",
            file=sys.stderr,
        )
        print("endpoints:", ", ".join(e[0] for e in endpoints), file=sys.stderr)

        samples: list[Sample] = []
        preflight_info: dict[str, dict] = {}
        for name, kind, method, path, auth in endpoints:
            token_for = {"none": None, "jwt": "jwt"}

            def token_arg(auth_name: str) -> str | None:
                return token_a if auth_name == "jwt" else None

            # Preflight correctness/size check (not measured).
            info = {}
            if not args.no_preflight:
                status_a, size_a = preflight(args.a_url, method, path, token_a if auth == "jwt" else None)
                status_b, size_b = preflight(args.b_url, method, path, token_b if auth == "jwt" else None)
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
                        bench_once(client, a_host, a_port, method, path, token_a if auth == "jwt" else None, args.warmup, args.concurrency, args.bust)
                    else:
                        bench_once(client, b_host, b_port, method, path, token_b if auth == "jwt" else None, args.warmup, args.concurrency, args.bust)

            a_values: list[float] = []
            b_values: list[float] = []
            for round_index in range(1, args.reps + 1):
                # Alternate which build goes first to cancel order/drift effects.
                order = ["A", "B"] if round_index % 2 == 1 else ["B", "A"]
                for position, which in enumerate(order):
                    if which == "A":
                        rate, errors, bytes_per = bench_once(client, a_host, a_port, method, path, token_a if auth == "jwt" else None, args.seconds, args.concurrency, args.bust)
                        a_values.append(rate)
                    else:
                        rate, errors, bytes_per = bench_once(client, b_host, b_port, method, path, token_b if auth == "jwt" else None, args.seconds, args.concurrency, args.bust)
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
                        )
                    )
                    if errors:
                        raise SystemExit(f"sample {name} build {which} round {round_index} had {errors} errors")
            print(f"done {name}: A={statistics.fmean(a_values):.0f} B={statistics.fmean(b_values):.0f} req/s", file=sys.stderr)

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
            resolved = "yes" if not (r_lo <= 1.0 <= r_hi) else "no"
            rows.append({
                "endpoint": name,
                "kind": kind,
                "auth": auth,
                "n": len(a_values),
                "a_mean": a_mean,
                "a_sd": a_sd,
                "a_ci": [a_lo, a_hi],
                "b_mean": b_mean,
                "b_sd": b_sd,
                "b_ci": [b_lo, b_hi],
                "paired_ratio": ratio,
                "paired_ci": [r_lo, r_hi],
                "arith_ratio": b_mean / a_mean if a_mean else float("nan"),
                "resolved": resolved,
                "preflight": preflight_info[name],
                "a_cv": a_sd / a_mean if a_mean else 0.0,
                "b_cv": b_sd / b_mean if b_mean else 0.0,
            })

        md = []
        md.append(f"# A/B benchmark: {args.label_a} vs {args.label_b}\n")
        md.append(
            f"reps={args.reps} x {args.seconds}s per build/endpoint, concurrency={args.concurrency}, "
            f"warmup={args.warmup}s, seed={args.seed}, loopback HTTP/1.1 keep-alive (no TLS/gzip)"
            + ("\nUnique query per request (cache-busting render path).\n" if args.bust else "\n")
        )
        md.append("| Endpoint | Kind | Auth | n | " + args.label_a + " mean req/s (SD, CV) | 95% CI | " + args.label_b + " mean req/s (SD, CV) | 95% CI | Paired geo-mean ratio B/A (95% CI) | Resolved |")
        md.append("| --- | --- | --- | ---: | ---: | --- | ---: | --- | ---: | --- |")
        for row in rows:
            md.append(
                f"| `{row['endpoint']}` | {row['kind']} | {row['auth']} | {row['n']} | "
                f"{row['a_mean']:.0f} ({row['a_sd']:.0f}, {row['a_cv']*100:.1f}%) | "
                f"[{row['a_ci'][0]:.0f}, {row['a_ci'][1]:.0f}] | "
                f"{row['b_mean']:.0f} ({row['b_sd']:.0f}, {row['b_cv']*100:.1f}%) | "
                f"[{row['b_ci'][0]:.0f}, {row['b_ci'][1]:.0f}] | "
                f"**{row['paired_ratio']:.2f}×** [{row['paired_ci'][0]:.2f}, {row['paired_ci'][1]:.2f}] | {row['resolved']} |"
            )
        markdown = "\n".join(md) + "\n"
        print(markdown)

        if args.markdown:
            Path(args.markdown).write_text(markdown)
        if args.jsonl:
            with open(args.jsonl, "w", encoding="utf-8") as handle:
                handle.write(json.dumps({"type": "meta", "a_url": args.a_url, "b_url": args.b_url, "reps": args.reps, "seconds": args.seconds, "warmup": args.warmup, "concurrency": args.concurrency, "seed": args.seed, "label_a": args.label_a, "label_b": args.label_b, "bust": args.bust}) + "\n")
                for sample in samples:
                    handle.write(json.dumps({"type": "sample", **sample.__dict__}) + "\n")
                for row in rows:
                    handle.write(json.dumps({"type": "summary", **row}) + "\n")
        return 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
