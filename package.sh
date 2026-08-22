#!/bin/bash
# package.sh - build a standalone, clickable Vyom.app for macOS with jpackage.
#
# Produces dist/Vyom.app: a self-contained bundle with its own Java runtime AND
# the JavaFX modules baked in (jlink'd from the JavaFX maven jars), so it runs
# without any system Java or JavaFX. Launches VyomUI; OllamaManager auto-starts
# ollama; keys come from ~/vyom-workspace/keys.env at runtime (never bundled).
#
# Usage:   ./package.sh [path/to/icon.png-or-.icns]
#   - no arg      -> jpackage's default icon
#   - a .icns     -> used directly
#   - a .png      -> converted to Vyom.icns via sips/iconutil (square, ideally 1024x1024)
set -euo pipefail
cd "$(dirname "$0")"

FX=~/.m2/repository/org/openjfx
FXVER=21.0.6
FXMP="$FX/javafx-base/$FXVER/javafx-base-$FXVER-mac-aarch64.jar:$FX/javafx-graphics/$FXVER/javafx-graphics-$FXVER-mac-aarch64.jar:$FX/javafx-controls/$FXVER/javafx-controls-$FXVER-mac-aarch64.jar:$FX/javafx-media/$FXVER/javafx-media-$FXVER-mac-aarch64.jar:$FX/javafx-web/$FXVER/javafx-web-$FXVER-mac-aarch64.jar"
JDK="$(/usr/bin/dirname "$(/usr/bin/dirname "$(command -v jpackage)")")"

BUILD=build
DIST=dist
APPNAME=Vyom
MODULES="java.base,java.desktop,java.management,jdk.management,java.logging,java.net.http,jdk.unsupported,jdk.crypto.ec,jdk.httpserver,javafx.controls,javafx.graphics,javafx.media,javafx.web"
LIBCP="lib/*"   # extra jars (PDFBox) on the app classpath

echo "==> clean"
rm -rf "$BUILD" "$DIST"
mkdir -p "$BUILD/classes" "$BUILD/input" "$DIST"

echo "==> compile"
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web -cp "$LIBCP" \
      -d "$BUILD/classes" src/*.java

echo "==> jar (main class VyomUI + Class-Path to bundled libs)"
cp lib/*.jar "$BUILD/input"/                      # ship the extra jars next to vyom.jar
CP_LINE="Class-Path:"; for j in lib/*.jar; do CP_LINE="$CP_LINE $(basename "$j")"; done
printf 'Main-Class: VyomUI\n%s\n' "$CP_LINE" > "$BUILD/manifest.txt"
jar --create --file "$BUILD/input/vyom.jar" --manifest "$BUILD/manifest.txt" -C "$BUILD/classes" .

echo "==> bundle standalone whisper-cli (drop the Homebrew dependency)"
WBIN=$(readlink -f "$(command -v whisper-cli 2>/dev/null)" 2>/dev/null || true)
if [[ -n "${WBIN:-}" && -f "$WBIN" ]]; then
  WD="$BUILD/input/whisper"; mkdir -p "$WD"
  cp "$WBIN" "$WD/whisper-cli"
  cp -L /opt/homebrew/lib/libwhisper.1.dylib    "$WD/" 2>/dev/null || true
  cp -L /opt/homebrew/lib/libggml.0.dylib       "$WD/" 2>/dev/null || true
  cp -L /opt/homebrew/lib/libggml-base.0.dylib  "$WD/" 2>/dev/null || true
  cp -L /opt/homebrew/opt/libomp/lib/libomp.dylib "$WD/" 2>/dev/null || true
  chmod +w "$WD"/* 2>/dev/null || true
  install_name_tool -change @rpath/libwhisper.1.dylib @loader_path/libwhisper.1.dylib \
    -change /opt/homebrew/opt/ggml/lib/libggml.0.dylib @loader_path/libggml.0.dylib \
    -change /opt/homebrew/opt/ggml/lib/libggml-base.0.dylib @loader_path/libggml-base.0.dylib "$WD/whisper-cli" 2>/dev/null || true
  install_name_tool -change /opt/homebrew/opt/ggml/lib/libggml.0.dylib @loader_path/libggml.0.dylib \
    -change /opt/homebrew/opt/ggml/lib/libggml-base.0.dylib @loader_path/libggml-base.0.dylib "$WD/libwhisper.1.dylib" 2>/dev/null || true
  install_name_tool -change @rpath/libggml-base.0.dylib @loader_path/libggml-base.0.dylib "$WD/libggml.0.dylib" 2>/dev/null || true
  install_name_tool -change /opt/homebrew/opt/libomp/lib/libomp.dylib @loader_path/libomp.dylib "$WD/libggml-base.0.dylib" 2>/dev/null || true
  for f in "$WD"/*; do codesign -f -s - "$f" 2>/dev/null || true; done
  echo "   bundled whisper-cli + dylibs"
else
  echo "!! whisper-cli not found - app will use the system one"
fi

echo "==> bundle ollama binary (drop the Homebrew dependency)"
OBIN=$(readlink -f "$(command -v ollama 2>/dev/null)" 2>/dev/null || true)
if [[ -n "${OBIN:-}" && -f "$OBIN" ]]; then
  cp "$OBIN" "$BUILD/input/ollama"; codesign -f -s - "$BUILD/input/ollama" 2>/dev/null || true
  echo "   bundled ollama"
else
  echo "!! ollama not found - app will use the system one"
fi


echo "==> jlink runtime (java + JavaFX)"
jlink --module-path "$JDK/jmods:$FXMP" \
      --add-modules "$MODULES" \
      --strip-debug --no-header-files --no-man-pages --compress=zip-6 \
      --output "$BUILD/runtime"

# --- optional icon: convert a PNG to .icns, or use a provided .icns ---
ICON_ARG=()
if [[ "${1:-}" != "" ]]; then
  SRC="$1"
  if [[ "$SRC" == *.icns ]]; then
    ICON_ARG=(--icon "$SRC")
  elif [[ "$SRC" == *.png ]]; then
    echo "==> convert $SRC -> $BUILD/$APPNAME.icns"
    ICONSET="$BUILD/$APPNAME.iconset"; rm -rf "$ICONSET"; mkdir -p "$ICONSET"
    for s in 16 32 64 128 256 512; do
      sips -z $s $s     "$SRC" --out "$ICONSET/icon_${s}x${s}.png"      >/dev/null
      sips -z $((s*2)) $((s*2)) "$SRC" --out "$ICONSET/icon_${s}x${s}@2x.png" >/dev/null
    done
    iconutil -c icns "$ICONSET" -o "$BUILD/$APPNAME.icns"
    ICON_ARG=(--icon "$BUILD/$APPNAME.icns")
  else
    echo "!! icon must be .png or .icns; ignoring '$SRC'" >&2
  fi
fi

echo "==> jpackage app-image"
jpackage --type app-image --name "$APPNAME" \
  --input "$BUILD/input" --main-jar vyom.jar --main-class VyomUI \
  --runtime-image "$BUILD/runtime" \
  --java-options "--add-modules=javafx.controls,javafx.graphics,javafx.media,javafx.web" \
  --java-options "-Djava.awt.headless=false" \
  ${ICON_ARG[@]+"${ICON_ARG[@]}"} \
  --dest "$DIST"

# Sign with a STABLE self-signed identity ("Vyom Local Signing") instead of ad-hoc.
# Ad-hoc changes the code hash every build, so macOS TCC grants (Screen Recording, etc.)
# are lost on each rebuild. A fixed cert keeps the designated requirement constant, so a
# permission granted once survives all future rebuilds. Falls back to ad-hoc if the
# signing keychain is missing (run scripts/setup-signing.sh once to create it).
SIGN_KC="$HOME/Library/Keychains/vyom-signing.keychain-db"
if security find-identity -p codesigning "$SIGN_KC" 2>/dev/null | grep -q "Vyom Local Signing"; then
  echo "==> codesign (stable identity: Vyom Local Signing)"
  security unlock-keychain -p "vyom-local-signing" "$SIGN_KC" 2>/dev/null || true
  codesign --force --deep -s "Vyom Local Signing" --keychain "$SIGN_KC" "$DIST/$APPNAME.app"
else
  echo "==> ad-hoc codesign (no signing keychain - run scripts/setup-signing.sh for a permanent grant)"
  codesign --force --deep -s - "$DIST/$APPNAME.app"
fi

echo "==> done: $DIST/$APPNAME.app"
echo "   to install:  ditto \"$DIST/$APPNAME.app\" \"/Applications/$APPNAME.app\" && xattr -cr \"/Applications/$APPNAME.app\""
