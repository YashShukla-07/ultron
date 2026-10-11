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

FXVER=21.0.6
# JavaFX modules. Prefer the jars VENDORED in lib/fx (self-contained: builds on any Apple-Silicon Mac with
# a JDK, no maven/internet needed). Fall back to the local maven repo if lib/fx is absent.
if ls lib/fx/javafx-base-*.jar >/dev/null 2>&1; then
  echo "==> JavaFX: using vendored lib/fx"
  FXMP="$(ls lib/fx/javafx-base-*.jar):$(ls lib/fx/javafx-graphics-*.jar):$(ls lib/fx/javafx-controls-*.jar):$(ls lib/fx/javafx-media-*.jar):$(ls lib/fx/javafx-web-*.jar):$(ls lib/fx/javafx-swing-*.jar)"
else
  echo "==> JavaFX: lib/fx missing, falling back to ~/.m2"
  FX=~/.m2/repository/org/openjfx
  FXMP="$FX/javafx-base/$FXVER/javafx-base-$FXVER-mac-aarch64.jar:$FX/javafx-graphics/$FXVER/javafx-graphics-$FXVER-mac-aarch64.jar:$FX/javafx-controls/$FXVER/javafx-controls-$FXVER-mac-aarch64.jar:$FX/javafx-media/$FXVER/javafx-media-$FXVER-mac-aarch64.jar:$FX/javafx-web/$FXVER/javafx-web-$FXVER-mac-aarch64.jar:$FX/javafx-swing/$FXVER/javafx-swing-$FXVER-mac-aarch64.jar"
fi
JDK="$(/usr/bin/dirname "$(/usr/bin/dirname "$(command -v jpackage)")")"

BUILD=build
DIST=dist
APPNAME=Vyom
MODULES="java.base,java.desktop,java.management,jdk.management,java.logging,java.net.http,jdk.unsupported,jdk.crypto.ec,jdk.httpserver,java.sql,javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing"
LIBCP="lib/*:lib/jcef/*"   # extra jars: PDFBox + JCEF (Chromium) subsystem

echo "==> clean"
rm -rf "$BUILD" "$DIST"
mkdir -p "$BUILD/classes" "$BUILD/input" "$DIST"

echo "==> compile"
# Sources are organised into subfolders under src/ (core, ai, tools, mind, voice, ...) but ALL remain
# in Java's default package, so the compiler just needs every .java handed to it. See docs/ARCHITECTURE.md.
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
      --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED -cp "$LIBCP" \
      -d "$BUILD/classes" $(find src -name '*.java')

echo "==> test (gate the build on the unit suite)"
java -cp "$BUILD/classes:$LIBCP" TestRunner || { echo "!! tests failed - aborting build"; exit 1; }
java -cp "$BUILD/classes:$LIBCP" ToolAudit 2>/dev/null || echo "   (ToolAudit skipped - needs Ollama running)"

echo "==> jar (main class VyomUI + Class-Path to bundled libs)"
cp lib/*.jar lib/jcef/*.jar "$BUILD/input"/       # ship the extra jars (PDFBox + JCEF) next to vyom.jar
# voice sidecars are optional at runtime; bundle whichever are present (scripts/* is gitignored,
# so a fresh checkout may not have them). Missing ones just degrade to the next STT/TTS fallback.
for pyd in vaani_aec.py kokoro_daemon.py vaani_ear.py piper_hindi_wrapper.py; do
  if [[ -f "scripts/$pyd" ]]; then cp "scripts/$pyd" "$BUILD/input/"; else echo "   (skip $pyd - not present)"; fi
done
[[ -f scripts/hinglish_lexicon.tsv ]] && cp scripts/hinglish_lexicon.tsv "$BUILD/input/"   # Hindi voice lexicon
# Build the manifest. A JAR manifest allows at most 72 BYTES per physical line (including the
# line terminator); a Class-Path longer than that MUST be wrapped onto continuation lines that
# each start with a single space. We have ~20 bundled jars (incl. the ~71-char JCEF basename),
# so the unwrapped single line is ~700 bytes and `jar --manifest` rejects it with
# "java.io.IOException: line too long (line 2)". Wrap it properly (and de-dupe the lib/ vs
# lib/jcef/ overlap), then fail fast if any line would still exceed the limit.
JARS=""; for j in lib/*.jar lib/jcef/*.jar; do JARS="$JARS $(basename "$j")"; done
python3 - "$BUILD/manifest.txt" $JARS <<'PY'
import sys
out_path = sys.argv[1]
seen, jars = set(), []
for j in sys.argv[2:]:
    if j not in seen:                      # de-dupe lib/ vs lib/jcef/ overlap (harmless but wasteful)
        seen.add(j); jars.append(j)
cp = "Class-Path: " + " ".join(jars)
def wrap(line):
    b = line.encode("utf-8")
    parts = [b[:71]]                       # first line: <=71 bytes of content (+newline = 72)
    rest = b[71:]
    while rest:
        parts.append(b" " + rest[:70])     # continuation: leading space + <=70 bytes (+newline = 72)
        rest = rest[70:]
    return b"\n".join(parts).decode("utf-8")
body = "\n".join(["Manifest-Version: 1.0", "Main-Class: VyomUI", wrap(cp)])
for ln in body.split("\n"):                # check each PHYSICAL line (71 content bytes + newline = 72)
    if len(ln.encode("utf-8")) > 71:
        sys.exit("manifest line exceeds 72 bytes (incl. newline): %r" % ln)
open(out_path, "w").write(body + "\n\n")   # manifest ends with a blank line
PY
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

echo "==> bundle ollama binary + runner (drop the Homebrew dependency)"
OBIN=$(readlink -f "$(command -v ollama 2>/dev/null)" 2>/dev/null || true)
if [[ -n "${OBIN:-}" && -f "$OBIN" ]]; then
  cp "$OBIN" "$BUILD/input/ollama"; codesign -f -s - "$BUILD/input/ollama" 2>/dev/null || true
  # ollama execs lib/ollama/llama-server to actually run a model. Ship it next to the
  # binary or every local model request dies with "llama-server binary not found".
  ORUN="$(dirname "$OBIN")/lib/ollama"
  if [[ -d "$ORUN" ]]; then
    rm -rf "$BUILD/input/lib/ollama"; mkdir -p "$BUILD/input/lib/ollama"
    # -L: deref symlinks (libmlxc.dylib points back into Homebrew) so the app is standalone.
    cp -RL "$ORUN"/ "$BUILD/input/lib/ollama"/
    find "$BUILD/input/lib/ollama" -type f -exec codesign -f -s - {} \; 2>/dev/null || true
    echo "   bundled ollama + runner ($(du -sh "$BUILD/input/lib/ollama" | cut -f1))"
  else
    echo "!! ollama runner (lib/ollama) not found - LOCAL MODELS WILL FAIL"
  fi
else
  echo "!! ollama not found - app will use the system one"
fi


echo "==> jlink runtime (java + JavaFX)"
rm -rf "$BUILD/runtime"   # jlink refuses to write into an existing dir (stale runtime -> "Duplicate entry")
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
  --java-options "--add-modules=javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing" \
  --java-options "-Djava.awt.headless=false" \
  --java-options "-Dsun.java2d.metal=false" \
  --java-options "--add-opens=java.desktop/sun.awt=ALL-UNNAMED" \
  --java-options "--add-exports=java.desktop/sun.awt=ALL-UNNAMED" \
  --java-options "--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED" \
  --java-options "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED" \
  --java-options "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED" \
  --java-options "--add-exports=java.desktop/com.apple.eawt=ALL-UNNAMED" \
  --java-options "--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED" \
  --java-options "--enable-native-access=ALL-UNNAMED" \
  --java-options "-Xmx1024m" \
  --java-options "-XX:+UseStringDeduplication" \
  --java-options "-XX:G1PeriodicGCInterval=30000" \
  --java-options "-XX:+G1PeriodicGCInvokesConcurrent" \
  ${ICON_ARG[@]+"${ICON_ARG[@]}"} \
  --dest "$DIST"

# Inject required TCC keys before signing
PLIST="$DIST/$APPNAME.app/Contents/Info.plist"
if [[ -f "$PLIST" ]]; then
  echo "==> injecting TCC descriptions into Info.plist"
  plutil -insert NSBluetoothAlwaysUsageDescription -string "Vyom needs Bluetooth access to detect devices." "$PLIST" || true
fi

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

# Install into /Applications so the app you LAUNCH is always this fresh build. Without this,
# a stale /Applications/Vyom.app keeps running (same bundle id -> `open` relaunches the old
# one), which silently defeats every rebuild. Kill any running copy, replace, de-quarantine.
echo "==> installing to /Applications/$APPNAME.app"
pkill -9 -f "/Applications/$APPNAME.app/Contents/MacOS/$APPNAME" 2>/dev/null || true   # -9: skip JCEF's crashing shutdown hook
sleep 1
rm -rf "/Applications/$APPNAME.app"
ditto "$DIST/$APPNAME.app" "/Applications/$APPNAME.app"
xattr -cr "/Applications/$APPNAME.app" 2>/dev/null || true
echo "==> installed: /Applications/$APPNAME.app"
echo "   launch:  open -n /Applications/$APPNAME.app"
