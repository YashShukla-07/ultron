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
java --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
     --add-opens java.desktop/sun.awt=ALL-UNNAMED --add-opens java.desktop/sun.lwawt=ALL-UNNAMED \
     --add-opens java.desktop/sun.lwawt.macosx=ALL-UNNAMED --add-opens java.desktop/java.awt.peer=ALL-UNNAMED \
     --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED \
     --add-exports java.desktop/sun.awt=ALL-UNNAMED \
     -cp "build/classes:lib/*:lib/jcef/*:." VyomUI > app.log 2>&1 &
PID=$!
sleep 18
cat app.log
kill -9 $PID
