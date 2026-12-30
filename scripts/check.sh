#!/usr/bin/env bash
# Deterministic verification dispatcher for sdui.
# Default: quick benchmark-script tests only.
# Options: --scripts-only (default), --server, --client, --backend, --all,
#          --require-client (fail instead of skip when no Android SDK is found).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
run_scripts=0
run_server=0
run_client=0
run_backend=0
require_client=0
if [ "$#" -eq 0 ]; then
  run_scripts=1
fi
while [ "$#" -gt 0 ]; do
  case "$1" in
    --scripts-only) run_scripts=1 ;;
    --server) run_server=1 ;;
    --client) run_client=1 ;;
    --backend) run_backend=1 ;;
    --all) run_scripts=1; run_server=1; run_client=1; run_backend=1 ;;
    --require-client) require_client=1 ;;
    -h|--help)
      sed -n '2,5p' "$0" | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *) echo "unknown option: $1" >&2; exit 64 ;;
  esac
  shift
done

if [ "$run_scripts" = 1 ]; then
  echo "== benchmark script tests =="
  "$ROOT/scripts/check-bench.sh"
fi

if [ "$run_server" = 1 ]; then
  echo "== server tests =="
  (cd "$ROOT/server" && timeout 300 ./gradlew test --no-daemon --console=plain)
fi

if [ "$run_backend" = 1 ]; then
  echo "== backend tests =="
  (cd "$ROOT/backend" && timeout 300 ./gradlew test --no-daemon --console=plain)
fi

if [ "$run_client" = 1 ]; then
  echo "== client tests =="
  SDK="${ANDROID_HOME:-$HOME/.local/android-sdk}"
  if [ -d "$SDK" ]; then
    (cd "$ROOT/client" && ANDROID_HOME="$SDK" timeout 600 ./gradlew :shared:desktopTest :app:testDebugUnitTest --no-daemon --console=plain)
  elif [ "$require_client" = 1 ]; then
    echo "client tests required but Android SDK not found at $SDK" >&2
    exit 1
  else
    echo "SKIP client tests (Android SDK not found at $SDK)"
  fi
fi
