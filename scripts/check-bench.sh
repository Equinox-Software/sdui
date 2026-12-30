#!/usr/bin/env bash
# Deterministic tests for benchmark/statistics tooling (no JVM or network needed).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
PY="${PYTHON:-python3}"
command -v "$PY" >/dev/null || { echo "python3 is required" >&2; exit 1; }
PYTHONDONTWRITEBYTECODE=1 "$PY" -m unittest discover -s "$ROOT/scripts" -p 'test_*.py' "$@"
