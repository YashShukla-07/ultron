#!/bin/bash
# setup-vaani-ear.sh - local STT sidecar for Vaani (faster-whisper, optional moonshine).
# Installs into ~/vyom-ear. Vaani uses it when present; otherwise Groq + whisper.cpp still work.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="${VYOM_EAR_HOME:-$HOME/vyom-ear}"
PY="${PYTHON:-python3}"

echo "==> venv $DEST"
"$PY" -m venv "$DEST"
"$DEST/bin/pip" install -U pip wheel
echo "==> faster-whisper (CTranslate2 Whisper — primary local command STT)"
"$DEST/bin/pip" install "faster-whisper>=1.0"
# Moonshine is optional: small streaming-friendly ASR. Skip if the package isn't on PyPI yet.
if "$DEST/bin/pip" install "useful-moonshine" >/dev/null 2>&1 \
   || "$DEST/bin/pip" install "moonshine" >/dev/null 2>&1; then
  echo "==> moonshine installed (wake/fast path)"
else
  echo "==> moonshine skipped (optional)"
fi
# Optional extras (never required): ONNX runtime for a trained hey_vyom.onnx / smart_turn.onnx
"$DEST/bin/pip" install "onnxruntime" >/dev/null 2>&1 && echo "==> onnxruntime (wake/turn ONNX if you drop models in $DEST)" || true
"$DEST/bin/pip" install "silero-vad" >/dev/null 2>&1 && echo "==> silero-vad (optional sidecar VAD)" || echo "==> silero-vad skipped (optional)"
cp "$ROOT/scripts/vaani_ear.py" "$DEST/vaani_ear.py"
chmod +x "$DEST/vaani_ear.py"
echo "==> probe"
"$DEST/bin/python" "$DEST/vaani_ear.py" <<'EOF' || true
{"op":"stt","wav":"/dev/null","mode":"wake"}
EOF
echo "done. Vaani will pick up ~/vyom-ear on next launch (engine: ear)."
