# Training Vyom's own model (LoRA fine-tune, Apple Silicon)

This folder actually **trains weights** — unlike `models/*.Modelfile` + `distill.py`, which only wrap a
base model in a prompt and a few examples. Here we LoRA fine-tune a small open base into "Vyom" using
**MLX** (Apple's on-device ML framework), so it runs on your M3 / 16 GB.

## Set expectations honestly
Fine-tuning changes **style and format**, not raw intelligence. A fine-tuned 3B is still a 3B — it will
**not** reason like a frontier cloud model. What you *do* get:

- Vyom's **voice** baked in (concise, warm, honest, sir/boss) without a long system prompt.
- Reliable **tool-step format** (`tool | key=value`) so offline plans parse cleanly.
- **Follow-up / coreference** behaviour by example (the ISRO → "about mission mars" pattern).

Net: a steadier, on-brand, tool-accurate **offline** Vyom that behaves well on a *short* prompt (which
matters because small models lose focus on long ones). For maximum intelligence, stay on the cloud path
when online — that's unchanged and is where the real IQ lives.

## Pipeline
```bash
# 1. Build the dataset (MLX chat JSONL -> data/train.jsonl, data/valid.jsonl)
python3 models/train/gen_dataset.py                 # seed only (works offline, no keys)
python3 models/train/gen_dataset.py --teacher 80    # + cloud-teacher persona turns (needs a key in keys.env)

# 2. LoRA fine-tune (Apple GPU; ~10-40 min for a short run). Installs mlx-lm if missing.
models/train/train.sh                               # BASE=... ITERS=... to override

# 3. Fuse + convert to GGUF + register with Ollama as vyom-fast-trained:3b
models/train/fuse_and_gguf.sh                       # clones llama.cpp on first run

# 4. Point Vyom at it: in src/Ai.java localFor(), swap the SIMPLE/NORMAL tier model to
#    "vyom-fast-trained:3b" (or rename it to vyom-fast:3b), then rebuild: ./package.sh
```

## Grow the data (this is what actually helps)
The seed in `gen_dataset.py` is ~30 rows — enough to smoke-test the pipeline, **not** enough for a good
model. For a real result, grow to **300–1000+** rows:
- Add more `PERSONA`, `TOOLS`, and `FOLLOWUPS` entries (real ones you care about).
- Run `--teacher N` to have a strong cloud model write more persona turns in Vyom's voice.
- Best of all: mine your own `~/vyom-workspace` transcripts for real (goal → good outcome) pairs.

More, higher-quality, on-target examples beat more training iterations every time.

## Requirements
- macOS on Apple Silicon (you have M3), Python 3, ~6 GB free disk.
- `mlx-lm` (auto-installed by `train.sh`), and `llama.cpp` (auto-cloned by `fuse_and_gguf.sh`) for GGUF.
- Exact CLI flags vary slightly by `mlx-lm` / `llama.cpp` version — if one errors, check `python3 -m mlx_lm lora --help`.

## 2026-10-12 — cleaned dataset + retrain (v2 → v4)
The dataset carried English questions answered in Hindi (41 rows), one garbage reflex ("Hindi: क्या आप हाँ?"), 261
rows with the OLD system prompt "Speak like a real person", and one "I'm a real person" answer. Fixed at the source
(AnswerQuality + Atma gates in Sadhana/Pratibha, self-healing) and in the data: the 41 questions were RE-ANSWERED in
their own language/script by the cloud (30 kept), system prompts rewritten. Retrains (MLX LoRA, 300 iters, ~5 min,
new tags only — `vyom-fast-trained:3b` is never overwritten):
* v2 (rows deleted, not repaired): lost casual Hinglish → looped ("kholo kholo…"). Rejected.
* v3 (repaired rows, old system prompt): fixed "Goodnight"-for-"good morning" but said "I'm Vyom, a real person". Rejected.
* **v4 (repaired rows + fixed system prompt)**: better than the original on 6 of 9 fast-model turns, no human claims,
  17/17 language; Hinglish small talk still weak (too little clean Hinglish data). Opt-in via VYOM_FAST_OLLAMA_MODEL.
Never run `fuse_and_gguf.sh` with its defaults for an experiment — it overwrites `vyom-fast-trained:3b` and `fused/`.

