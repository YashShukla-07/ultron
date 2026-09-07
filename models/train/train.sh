#!/usr/bin/env bash
# train.sh - LoRA fine-tune a small base model into "Vyom" on Apple Silicon with MLX.
#
# This is REAL training (weights change), unlike models/build.sh (Modelfile only). It runs on your
# M3/16GB because MLX trains on the Apple GPU and we LoRA-tune a 4-bit base (only small adapter
# matrices are learned). Expect ~10-40 min for a short run. It shapes STYLE + tool FORMAT, not raw IQ.
#
#   models/train/train.sh              # default: Qwen2.5-3B, 300 iters
#   BASE=... ITERS=... models/train/train.sh
set -euo pipefail
cd "$(dirname "$0")"

BASE="${BASE:-mlx-community/Qwen2.5-3B-Instruct-4bit}"   # HF/MLX base (auto-downloaded, ~2GB)
ITERS="${ITERS:-300}"
ADAPTERS="${ADAPTERS:-adapters}"
DATA="data"

echo "==> checking prerequisites"
command -v python3 >/dev/null || { echo "!! need python3"; exit 1; }
if ! python3 -c "import mlx_lm" 2>/dev/null; then
  echo "   installing mlx-lm (Apple MLX LLM toolkit)…"
  python3 -m pip install --quiet --upgrade "mlx-lm>=0.18" || { echo "!! pip install mlx-lm failed"; exit 1; }
fi
[ -f "$DATA/train.jsonl" ] || { echo "!! no data - run: python3 gen_dataset.py"; exit 1; }

echo "==> LoRA fine-tuning $BASE for $ITERS iters (adapters -> $ADAPTERS)"
# --num-layers: how many top transformer blocks get LoRA adapters (fewer = lighter/faster).
# --batch-size 1 + short --max-seq-length keep it inside 16GB. Adjust iters up as your dataset grows.
python3 -m mlx_lm lora \
  --model "$BASE" \
  --train \
  --data "$DATA" \
  --iters "$ITERS" \
  --batch-size 1 \
  --num-layers 8 \
  --max-seq-length 1024 \
  --learning-rate 1e-4 \
  --adapter-path "$ADAPTERS" \
  --save-every 100 \
  --steps-per-report 20

echo "==> done. Adapters in $ADAPTERS/"
echo "    quick test:  python3 -m mlx_lm generate --model $BASE --adapter-path $ADAPTERS --prompt 'hey vyom' --max-tokens 60"
echo "    ship to Ollama:  models/train/fuse_and_gguf.sh"
