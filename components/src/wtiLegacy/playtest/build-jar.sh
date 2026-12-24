#!/bin/bash
# Builds the desktop playtest as one runnable jar, outside Gradle (the xapi repo isn't needed):
# the viewer (components/src/ui), the adapter over today's parser (components/src/wtiLegacy),
# the launcher, the parser classes, libGDX 1.13.1 with LWJGL 3.3.3 for Windows, Linux and macOS,
# FreeType, the WTI-UI-01 fixtures, and Carlito and DejaVu Sans Mono fonts.
# Usage: build-jar.sh <parser classes> <dir of libGDX/LWJGL jars> <fixtures dir> <fonts dir> <out.jar>
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd); SRC=$(cd "$HERE/../.." && pwd)
PARSER=${1:?}; LIBS=${2:?}; FIX=${3:?}; FONTS=${4:?}; OUTJAR=${5:?}
W=$(mktemp -d); mkdir -p "$W/classes" "$W/fat/wti-playtest/fixtures" "$W/fat/wti-playtest/fonts"
CP="$PARSER:$(ls "$LIBS"/*.jar | tr '\n' ':')"
javac --release 8 -nowarn -encoding UTF-8 -cp "$CP" -d "$W/classes" \
  $(find "$SRC/ui/java/net/wti/ui/components/wti" "$SRC/wtiLegacy/java" "$HERE" -name '*.java') 2>&1 | grep -v '^warning\|^Picked up\|warnings$' || true
cd "$W/fat"
for j in "$LIBS"/*.jar; do unzip -qo "$j" -x 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/*.DSA' 'META-INF/MANIFEST.MF' 'module-info.class' 'META-INF/versions/*' 2>/dev/null || true; done
cp -r "$PARSER"/. .
cp -r "$W/classes"/. .
cp "$FIX"/*.wti wti-playtest/fixtures/
cp "$FONTS"/*.ttf "$FONTS"/LICENSE-*.txt wti-playtest/fonts/
printf 'Main-Class: net.wti.ui.components.wti.playtest.WtiDocPlaytest\n' > "$W/manifest"
jar cfm "$OUTJAR" "$W/manifest" .
echo "built $OUTJAR ($(du -h "$OUTJAR" | cut -f1))"
