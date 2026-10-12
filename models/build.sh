#!/usr/bin/env bash
# Build Vyom's dedicated per-tier models. No training - each is a base model plus
# instructions, so this takes seconds and costs ~0 disk (Ollama shares the base blob).
set -euo pipefail
cd "$(dirname "$0")"

build() {                                    # build <name> <modelfile>
  # The FROM base may be deleted (its weights live on inside the dedicated model - shared blob).
  # ollama create needs it present, so re-pull if missing; this reuses the on-disk blob (cheap).
  local base
  base="$(awk 'tolower($1)=="from"{print $2; exit}' "$2")"
  if [[ -n "$base" ]] && ! ollama show "$base" >/dev/null 2>&1; then
    echo "  base $base absent - re-pulling (reuses shared blob)…"
    ollama pull "$base" >/dev/null 2>&1 || true
  fi
  if ollama create "$1" -f "$2" >/dev/null 2>&1; then
    echo "  ok   $1"
  else
    echo "  SKIP $1  (base model not pulled?)"
  fi
}

echo "==> building Vyom tier models"
build vyom-fast:3b   vyom-fast.Modelfile
build vyom-code:7b   vyom-code.Modelfile
build vyom-think:30b vyom-think-30b.Modelfile
build vyom-think:30b-chat vyom-think-30b-chat.Modelfile   # same 30B weights, chat persona (VYOM_LOCAL_CHAIR_MODEL)
echo "==> done"
