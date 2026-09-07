#!/usr/bin/env bash
# fuse_and_gguf.sh - turn the trained LoRA adapters into an Ollama model Vyom can use offline.
#
# Steps: fuse adapters back into the base (de-quantized to fp16 so it can convert cleanly) ->
# convert that HF model to GGUF with llama.cpp -> quantize to Q4_K_M -> `ollama create`. After this,
# Ollama has `vyom-fast-trained:3b`; point Ai.localFor()'s SIMPLE/NORMAL tier at it (or rename).
#
#   models/train/fuse_and_gguf.sh
#   LLAMA_CPP=~/llama.cpp models/train/fuse_and_gguf.sh    # if llama.cpp lives elsewhere
set -euo pipefail
cd "$(dirname "$0")"

BASE="${BASE:-mlx-community/Qwen2.5-3B-Instruct-4bit}"
ADAPTERS="${ADAPTERS:-adapters}"
FUSED="fused"                       # fp16 HF model (fused base + adapters)
NAME="${NAME:-vyom-fast-trained:3b}"
LLAMA_CPP="${LLAMA_CPP:-$HOME/llama.cpp}"
GGUF_F16="vyom-fast.f16.gguf"
GGUF_Q4="vyom-fast.Q4_K_M.gguf"

[ -d "$ADAPTERS" ] || { echo "!! no adapters - run train.sh first"; exit 1; }

echo "==> 1/4 fusing adapters into the base (de-quantized fp16)"
python3 -m mlx_lm fuse --model "$BASE" --adapter-path "$ADAPTERS" --save-path "$FUSED" --de-quantize

echo "==> 2/4 converting to GGUF with llama.cpp"
if [ ! -d "$LLAMA_CPP" ]; then
  echo "   llama.cpp not found at $LLAMA_CPP - cloning…"
  git clone --depth 1 https://github.com/ggml-org/llama.cpp "$LLAMA_CPP"
  python3 -m pip install --quiet -r "$LLAMA_CPP/requirements.txt" || true
fi
python3 "$LLAMA_CPP/convert_hf_to_gguf.py" "$FUSED" --outfile "$GGUF_F16" --outtype f16

echo "==> 3/4 quantizing to Q4_K_M (small + fast on 16GB)"
QUANT="$LLAMA_CPP/build/bin/llama-quantize"
[ -x "$QUANT" ] || QUANT="$LLAMA_CPP/llama-quantize"      # older layout
if [ -x "$QUANT" ]; then
  "$QUANT" "$GGUF_F16" "$GGUF_Q4" Q4_K_M
else
  echo "   (llama-quantize not built - shipping the f16 GGUF; build llama.cpp to quantize)"
  GGUF_Q4="$GGUF_F16"
fi

echo "==> 4/4 registering with Ollama as $NAME"
cat > Modelfile.trained <<EOF
FROM ./$GGUF_Q4
PARAMETER temperature 0.4
PARAMETER top_p 0.9
PARAMETER num_ctx 8192
SYSTEM """You are Vyom, Yash's personal AI agent on his Mac. Concise, warm, honest; call him sir/boss naturally. Treat a short message as a follow-up to the conversation. For an action reply ONLY with tool steps (toolname | key=value, one per line, \${n} references step n); for a question answer directly."""
EOF
ollama create "$NAME" -f Modelfile.trained
echo "==> done. Try:  ollama run $NAME 'hey vyom'"
echo "    Then wire it into src/Ai.java localFor() (SIMPLE/NORMAL tier) and rebuild."
