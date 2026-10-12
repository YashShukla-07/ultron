#!/bin/bash
export FXMP="$(ls lib/fx/javafx-base-*.jar):$(ls lib/fx/javafx-graphics-*.jar):$(ls lib/fx/javafx-controls-*.jar):$(ls lib/fx/javafx-media-*.jar):$(ls lib/fx/javafx-web-*.jar):$(ls lib/fx/javafx-swing-*.jar)"
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
      --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED \
      -cp "build/classes:lib/*:lib/jcef/*" \
      -d build/classes $(find src -name '*.java')
# JCEF (the Chromium web.open engine) makes a DIRECT static call into sun.awt.AWTAccessor to get the native
# window handle, so java.desktop must EXPORT sun.awt to the unnamed module (--add-opens alone is not enough:
# opens grants reflection, not the compiled-in static access CEF uses). Without --add-exports .../sun.awt the
# engine downloads + inits fine but throws IllegalAccessError in buildNativeWebWindow and NO web window appears.
# The sun.lwawt / peer opens keep CEF's own AWT embedding happy on macOS.
# Heap: the SAME ceiling + GC flags as the packaged app (package.sh). Without -Xmx the JVM defaults to 1/4 of RAM
# (~4 GB here) and G1 lets garbage pile up toward it. Measured 2026-10-11 (GC log, no attach): GUI idle peak 77 MB
# used / 39 MB live; 4 real turns (incl. local 30B + web search) peak 422 MB used / 17 MB live after GC, 0 full
# GCs — 1024m is >10x the combined live set.
java -Xmx1024m -XX:+UseStringDeduplication -XX:G1PeriodicGCInterval=30000 -XX:+G1PeriodicGCInvokesConcurrent \
     --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
     --add-opens java.desktop/sun.awt=ALL-UNNAMED --add-opens java.desktop/sun.lwawt=ALL-UNNAMED \
     --add-opens java.desktop/sun.lwawt.macosx=ALL-UNNAMED --add-opens java.desktop/java.awt.peer=ALL-UNNAMED \
     --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED \
     --add-exports java.desktop/sun.awt=ALL-UNNAMED \
     -cp "build/classes:lib/*:lib/jcef/*:." VyomUI > app.log 2>&1 &
PID=$!
sleep 18
cat app.log
# Stop GRACEFULLY: SIGTERM lets the JVM run Lifecycle's exit hook (stops ollama/engines it started). A bare
# kill -9 skipped all cleanup and orphaned a Vyom-started ollama for days. Hard kill only if it hangs.
kill $PID 2>/dev/null
for i in $(seq 1 20); do kill -0 $PID 2>/dev/null || break; sleep 0.5; done
kill -9 $PID 2>/dev/null
