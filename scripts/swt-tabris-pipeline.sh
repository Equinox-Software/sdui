#!/usr/bin/env bash
# Compiles SWT/Tabris Java pages (or converts an SWT UI JSON tree) to native
# SDUI page JSON using the server's headless SWT/Tabris compatibility runtime.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
if [ ! -f "$ROOT/server/build/install/sdui_frontend/bin/sdui_frontend" ] || [ -n "${SDUI_SWT_PIPELINE_REBUILD:-}" ]; then
  (cd "$ROOT/server" && ./gradlew -q installDist --no-daemon --max-workers=1)
fi
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
exec "$JAVA_BIN" -cp "$ROOT/server/build/install/sdui_frontend/lib/*" sdui_frontend.swtbridge.SwtPipelineKt "$@"
