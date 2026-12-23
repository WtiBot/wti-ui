#!/bin/bash
# Builds and runs WtiDocRenderProbe outside Gradle: the viewer (components/src/ui), the adapter
# over today's parser (components/src/wtiLegacy) and the probe, on libGDX 1.13.1 headless.
# Usage: build.sh <parser classes dir> <libGDX jar dir> <file.wti> <width> <out.png> [open]
# The parser classes come from WtiBot/wti's Wti.jjt (see WtiBot/wti spike/parser-isolation/build.sh
# on branch claude/project-thread-gnna5o until the shared artifact is wired into this build).
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd); SRC=$(cd "$HERE/../.." && pwd)
PARSER=${1:?parser classes}; LIB=${2:?libGDX jar dir}; shift 2
OUT=$(mktemp -d)
CP="$PARSER:$LIB/gdx-jnigen-loader-2.5.2.jar:$LIB/gdx-1.13.1.jar:$LIB/gdx-backend-headless-1.13.1.jar:$LIB/gdx-platform-1.13.1-natives-desktop.jar"
javac --release 8 -nowarn -encoding UTF-8 -cp "$CP" -d "$OUT" \
  $(find "$SRC/ui/java/net/wti/ui/components/wti" "$SRC/wtiLegacy/java" "$HERE" -name '*.java') 2>&1 | grep -v '^warning\|^Picked up\|warnings$' || true
java -cp "$CP:$OUT" net.wti.ui.components.wti.view.WtiDocRenderProbe "$@" 2>&1 | grep -v '^Picked up'
