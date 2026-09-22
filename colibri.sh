#!/bin/bash
# colibri.sh — start Vyom's preferred OFFLINE brain: colibrì serving Qwen3.6-35B-A3B.
#
# colibrì (external/colibri) is a single-file C engine that runs a 35B Mixture-of-Experts model on this
# 16 GB Mac by streaming its experts from disk, and exposes an OpenAI-compatible API on :8000. Vyom's
# AiRouter/Ai path auto-detects this server (Colibri.up()) and, on the local path (offline or Brain=LOCAL),
# prefers it over the Ollama tiers for anything past trivial chit-chat. Nothing here is required for Vyom
# to run — start it only when you want the bigger local brain.
#
# Usage:
#   ./colibri.sh serve     # build the engine if needed, then serve the model on 127.0.0.1:8000
#   ./colibri.sh chat      # drop into a local terminal chat (no Vyom)
#   ./colibri.sh doctor    # read-only readiness check
#   ./colibri.sh build     # (re)build the qwen36 engine only
set -euo pipefail
cd "$(dirname "$0")"

ENGINE_DIR="external/colibri"
MODEL="${COLI_MODEL:-$HOME/Models/qwen36_i4_gs64}"
HOST="${COLI_HOST:-127.0.0.1}"
PORT="${COLI_PORT:-8000}"
MODEL_ID="${COLI_MODEL_ID:-qwen36-35b-a3b}"
export PATH="$HOME/Library/Python/3.14/bin:$PATH"   # `hf` + user-installed python tools

[ -d "$ENGINE_DIR/c" ] || { echo "!! $ENGINE_DIR not found — clone JustVugg/colibri into external/colibri first"; exit 1; }

build() {
  echo "==> building qwen36 engine (make -C $ENGINE_DIR/c qwen36)"
  make -C "$ENGINE_DIR/c" qwen36
}

case "${1:-serve}" in
  build)  build ;;
  doctor) COLI_MODEL="$MODEL" "$ENGINE_DIR/c/coli" doctor ;;
  chat)   [ -x "$ENGINE_DIR/c/qwen36" ] || build; COLI_MODEL="$MODEL" "$ENGINE_DIR/c/coli" chat ;;
  serve)
    [ -x "$ENGINE_DIR/c/qwen36" ] || build
    [ -d "$MODEL" ] || { echo "!! model not found at $MODEL (still downloading?)"; exit 1; }
    echo "==> colibrì serving $MODEL_ID on http://$HOST:$PORT  (model: $MODEL)"
    echo "    Vyom auto-detects this; pin the Brain to LOCAL (or go offline) to route through it."
    exec env COLI_MODEL="$MODEL" "$ENGINE_DIR/c/coli" serve --host "$HOST" --port "$PORT" --model-id "$MODEL_ID"
    ;;
  *) echo "usage: $0 {serve|chat|doctor|build}"; exit 2 ;;
esac
