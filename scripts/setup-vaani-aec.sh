#!/bin/bash
# WebRTC AEC for Vaani — required, not optional. Installs ~/vyom-aec.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="${VYOM_AEC_HOME:-$HOME/ALPHAP/ultron/runtime/vyom-aec}"
PY="${PYTHON:-python3}"

echo "==> venv $DEST"
"$PY" -m venv "$DEST"
"$DEST/bin/pip" install -U pip wheel
echo "==> WebRTC audio processing (AEC + NS + AGC)"
"$DEST/bin/pip" install "webrtc-audio-processing>=0.7" || \
  "$DEST/bin/pip" install webrtc-audio-processing
cp "$ROOT/scripts/vaani_aec.py" "$DEST/vaani_aec.py"
chmod +x "$DEST/vaani_aec.py"
echo "==> probe"
"$DEST/bin/python" "$DEST/vaani_aec.py" < /dev/null || true
echo "done. Vaani uses WebRTC AEC on the next launch."
