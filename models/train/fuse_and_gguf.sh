#!/usr/bin/env bash
# fuse_and_gguf.sh - turn the trained LoRA adapters into an Ollama model Vyom can use offline.
#
# Verified path (no llama.cpp needed): fuse adapters into the base as fp16 safetensors, then let
# Ollama import + quantize them directly. The one gotcha we hit and fixed: Ollama derives a BROKEN
# chat template for a safetensors import ("{{ .Prompt }}" with no <|im_start|> markers, no system
# slot), so the model ignores the system prompt and never gets the assistant cue - it behaves like a
# raw base. We therefore set the correct Qwen2.5 TEMPLATE explicitly below. Result: vyom-fast-trained:3b.
#
#   models/train/fuse_and_gguf.sh
#   QUANT=q4_K_M NAME=vyom-fast-trained:3b models/train/fuse_and_gguf.sh
set -euo pipefail
cd "$(dirname "$0")"

BASE="${BASE:-mlx-community/Qwen2.5-3B-Instruct-4bit}"
ADAPTERS="${ADAPTERS:-adapters}"
FUSED="fused"                       # fp16 HF safetensors (fused base + adapters)
NAME="${NAME:-vyom-fast-trained:3b}"
QUANT="${QUANT:-q8_0}"              # q8_0 preserves the fine-tune signal well; q4_K_M is smaller

[ -d "$ADAPTERS" ] || { echo "!! no adapters - run train.sh first"; exit 1; }

echo "==> 1/3 fusing adapters into the base (fp16 safetensors)"
# NOTE the flag is --dequantize (not --de-quantize); mlx's own --export-gguf does NOT support qwen2,
# which is why we hand the fp16 safetensors to Ollama instead.
HF_HUB_OFFLINE=0 python3 -m mlx_lm fuse --model "$BASE" --adapter-path "$ADAPTERS" --save-path "$FUSED" --dequantize

echo "==> 2/3 registering with Ollama as $NAME (quantize $QUANT, with the CORRECT Qwen template)"
ollama list >/dev/null 2>&1 || { echo "   starting ollama serve…"; (nohup ollama serve >/tmp/ollama.log 2>&1 &); sleep 3; }
cat > Modelfile.trained <<'EOF'
FROM ./fused
TEMPLATE """{{ if .System }}<|im_start|>system
{{ .System }}<|im_end|>
{{ end }}<|im_start|>user
{{ .Prompt }}<|im_end|>
<|im_start|>assistant
"""
PARAMETER stop "<|im_start|>"
PARAMETER stop "<|im_end|>"
PARAMETER temperature 0.4
PARAMETER top_p 0.9
PARAMETER num_ctx 8192
SYSTEM """You are Vyom, Yash's personal AI agent on his Mac. Concise, warm, honest; call him sir/boss naturally. Treat a short message as a follow-up to the conversation. For an action reply ONLY with tool steps (toolname | key=value, one per line, ${n} references step n); for a question answer directly."""
EOF
ollama create -q "$QUANT" "$NAME" -f Modelfile.trained

echo "==> 3/3 done. Test:  ollama run $NAME 'hey vyom'"
echo "    Wired into src/Ai.java localFor() SIMPLE tier -> $NAME (rebuild with ./package.sh)."
