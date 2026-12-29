#!/usr/bin/env bash
# Reproducible local server benchmark.
#
# Builds the server distribution, starts it on a free loopback port (or uses
# BENCH_BASE when set), logs in as the demo admin, compiles scripts/bench-http.c
# and measures a set of representative endpoints with keep-alive connections.
#
# Usage: scripts/bench-server.sh [--seconds N] [--concurrency N] [--no-warmup]
# Env:   BENCH_BASE=http://127.0.0.1:18080  # benchmark an already running server
#        BENCH_PORT=18080                  # port for the server this script starts
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
SECONDS_PER_ENDPOINT="${BENCH_SECONDS:-3}"
CONCURRENCY="${BENCH_CONCURRENCY:-50}"
WARMUP=1
while [ "$#" -gt 0 ]; do
  case "$1" in
  --seconds) SECONDS_PER_ENDPOINT="$2"; shift 2 ;;
  --concurrency) CONCURRENCY="$2"; shift 2 ;;
  --no-warmup) WARMUP=0; shift ;;
  -h | --help)
    sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  *) echo "ERROR: unknown option '$1' (use --help)" >&2; exit 64 ;;
  esac
done

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/sdui-bench.XXXXXX")"
SERVER_PID=""
cleanup() {
  if [ -n "$SERVER_PID" ]; then
    kill "$SERVER_PID" 2>/dev/null || true
    wait "$SERVER_PID" 2>/dev/null || true
  fi
  rm -rf -- "$WORK_DIR"
}
trap cleanup EXIT INT TERM

CC="${CC:-cc}"
"$CC" -O2 -pthread -o "$WORK_DIR/bench-http" "$REPO_ROOT/scripts/bench-http.c"

if [ -n "${BENCH_BASE:-}" ]; then
  BASE="${BENCH_BASE%/}"
else
  PORT="${BENCH_PORT:-18080}"
  BASE="http://127.0.0.1:${PORT}"
  echo "building server distribution..." >&2
  (cd "$REPO_ROOT/server" && ./gradlew installDist --no-daemon >/dev/null 2>&1)
  echo "starting server on $BASE ..." >&2
  (cd "$REPO_ROOT/server" && PORT="$PORT" exec build/install/sdui_frontend/bin/sdui_frontend) \
    >"$WORK_DIR/server.log" 2>&1 &
  SERVER_PID=$!
  for _ in $(seq 1 100); do
    if curl -fsS -m 1 "$BASE/health" >/dev/null 2>&1; then break; fi
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
      echo "server exited early; log:" >&2
      tail -30 "$WORK_DIR/server.log" >&2
      exit 1
    fi
    sleep 0.1
  done
  curl -fsS -m 1 "$BASE/health" >/dev/null
fi

HOST="$(printf '%s' "$BASE" | sed -E 's#^https?://##; s#[:/].*$##')"
PORT_NUM="$(printf '%s' "$BASE" | sed -E 's#^https?://[^:/]+:?([0-9]*).*#\1#')"
[ -n "$PORT_NUM" ] || { echo "BENCH_BASE/BENCH_PORT needs an explicit port" >&2; exit 64; }

TOKEN="$(curl -fsS -m 5 -X POST "$BASE/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin"}' |
  python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])')"

bench() {
  local name="$1" method="$2" path="$3" auth="$4"
  local token_arg="-"
  if [ "$auth" = "jwt" ]; then token_arg="$TOKEN"; fi
  if [ "$WARMUP" = 1 ]; then
    "$WORK_DIR/bench-http" "$HOST" "$PORT_NUM" "$method" "$path" "$token_arg" 1 "$CONCURRENCY" >/dev/null
  fi
  local line
  line="$("$WORK_DIR/bench-http" "$HOST" "$PORT_NUM" "$method" "$path" "$token_arg" "$SECONDS_PER_ENDPOINT" "$CONCURRENCY")"
  printf '%-20s %s\n' "$name" "$line"
}

echo "sdui-server benchmark: base=$BASE concurrency=$CONCURRENCY seconds=$SECONDS_PER_ENDPOINT"
bench "health"               GET  /health           none
bench "version"              GET  /version          none
bench "theme"                GET  /theme            none
bench "a (static)"           POST /content/a        none
bench "a (static + jwt)"     POST /content/a        jwt
bench "d (static 16 KB)"     POST /content/d        jwt
bench "gallery (static)"     POST /content/gallery  jwt
bench "index (dynamic)"      POST /content/index    jwt
bench "pos (dynamic)"        POST /content/pos      jwt
bench "delivery (dynamic)"   POST /content/delivery jwt
bench "inventory (dynamic)"  POST /content/inventory jwt
