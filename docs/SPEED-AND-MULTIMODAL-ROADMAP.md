# Vyom — Instant Tasks + Flawless Multimodal (Roadmap, 2026-SOTA-informed)

> **Goal.** Two tracks, built the way the brain redevelopment was — atomically, measure-first, verify-first, with
> **zero quality drop** — and using the **top-tier 2026 techniques** (researched, below), not just Vyom's current
> idioms. **Track A:** Vyom performs tasks *instantly*. **Track B:** Vyom does *multimodal* tasks flawlessly.
>
> **Branch:** `feat/f1-powertrain`. Each phase: fetch/ff-merge first, build, commit + push, append to the phase log.

---

## The discipline (every phase — identical to the brain work, §E.1)
1. **Measure/reproduce FIRST** on the UNCHANGED code (a number or a failing case) — no "before", no claim.
2. **Verify-first:** a deterministic test that proves the behaviour, before and after.
3. **NO QUALITY DROP (hard constraint).** Anything with a quality surface (model routing, skipping a step) is **A/B'd on a labelled set and defaulted ON only when proven equal-or-better**. Behind a `VYOM_*` env flag, old value documented.
4. **Suite green.** Baseline **2253 / 0** on a clean rebuild (classpath MUST include `lib/jcef/*`; javafx module/export flags per `run.sh`; ignore the env-only fail if `models/train/data/train.jsonl` is absent).
5. **`src/ui/VyomUI.java` is OFF-LIMITS** (parallel session owns it) — expose a clean engine entry for the UI owner if a UI change is needed.
6. **Reversible + commit/push per phase**; append a paragraph to the phase log here.

## Top-tier techniques folded in (2026 SOTA — from the research, with the caveat that many figures are vendor-reported)
**Latency (Track A):**
- **Prompt caching / prefix reuse is the #1 agent-loop lever** — an agent resends the same long system+tools+persona prompt every turn; caching that prefix cuts TTFT **50–90%** on repeats. Requires the prompt be **prefix-stable** (stable system/tools/persona FIRST, volatile user-turn + gated context LAST). → **A1**.
- **Cheap ROUTING, not deep cascades, on the interactive path** — a <1 ms static / ~5–20 ms semantic classifier picks the tier; cascades add a full round-trip per rejected stage. Vyom already has the classifier (`FastRouter.complexity`). → **A2**.
- **Parallel tool calls** — independent tool I/O run concurrently = **1.4–3.7×**; the planner/synthesis parts can't parallelize. → **A3**.
- **Streaming + TTFT focus** (target sub-500 ms first visible output); **per-step delays compound** across a loop, so measure per-stage. → **A0/A4**.
- **Speculative decoding** (self-hosted/local only; audit acceptance ≥~70% first) + **speculative agent-action execution** (predict + pre-launch the next step) — Vyom's `Sanchalan` forward-model already predicts outcomes, a natural fit. → **A6 (stretch)**.

**Multimodal (Track B):**
- **Native image → frontier VLM**, not OCR-then-text. 2026 top vision: **Gemini 3.x Pro / 3.5 Flash** (fast + strong on detection/OCR/extraction/reasoning), GPT-5 / Claude vision; **Qwen3-VL** = best open-weight, InternVL3 permissive. → **B1/B2**.
- **Computer-use / screen understanding** (OSWorld): frontier proprietary models lead (~85% OSWorld-Verified), Qwen3-VL best open; the hard long-horizon bench (OSWorld 2.0) still only ~70%. Drive screen understanding with a strong VLM; **evaluate on YOUR real screenshots/apps, not leaderboards.** → **B3/B4**.

Sources: [morphllm — inference optimization 2026](https://www.morphllm.com/llm-inference-optimization), [kunalganglani — sub-500ms TTFT levers](https://www.kunalganglani.com/blog/llm-latency-benchmark-optimization), [LLMCompiler (parallel function calling)](https://arxiv.org/pdf/2312.04511), [truefoundry — routing cost/quality](https://www.truefoundry.com/blog/llm-routing-cost-quality-aware-model-selection), [tianpan — routing & cascades](https://tianpan.co/blog/2025-11-03-llm-routing-model-cascades), [Dynamic Speculative Agent Planning (arXiv 2509.01920)](https://arxiv.org/pdf/2509.01920), [mixpeek — best VLMs 2026](https://mixpeek.com/curated-lists/best-vision-language-models), [roboflow — best CV models 2026](https://blog.roboflow.com/best-computer-vision-models/), [OSWorld 2.0 leaderboard](https://leaderboard.steel.dev/leaderboards/osworld-2/).

## What's already known in Vyom (don't re-discover)
- **Latency causes (measured 2026-10-08):** planning = `CloudPicker.planOrder()` → **`claude-opus` first, sequential** (deliberate quality choice); **MEDIUM/HARD → Bodh multi-model debate**; then tools + Samiksha verify ⇒ 2–4+ sequential frontier calls = 10–30s. Greetings already skip planning (`FastRouter.isCasualChat`); the answer path already races+streams (`askCloudsRaceStream`); verify is EVC-gated; **RAM already fixed** (lean-online pre-warm, 3.8 GB → 0.3 GB idle online); `Lap` emits `ftt`/`done`.
- **Multimodal surface (exists):** `image.look` (Netra, pool gemini + free OpenRouter vision bench → key-free but flaky; better keyed), `screen.read`, `ocr`, `pdf`, `image.generate`, `photo.show`/`web.image`, `video.show`, Vaani voice, Karna prosody. Image INPUT = an attachment the UI folds into the goal (`VyomEngine.attach` → `AiPlanner` → `image.look`). Likely "can't do multimodal" cause = the input path + free-bench flakiness.

---

# TRACK A — Instant task performance

### A0 — Instrument + baseline (measure-first)
- Extend `Lap` with per-stage timings (triage, plan, ground, debate, tool-steps, verify, answer) + **TTFT / first-visible-output**; capture a baseline profile on a representative online+offline task set into `docs/latency-baseline.md`. Name the top hotspots (expected: plan=Opus, debate, sequential verify).
- **Accept:** LAP shows a per-stage ms + TTFT breakdown; baseline doc complete; instrumentation-only, suite green.

### A0.1 — Model-load / RAM accounting + the online profile (measure-first, cont.)
- A0's capture was OFFLINE-ONLY (no cloud keys, `:8000` down, battery, `Brain.LOCAL`), so the ONLINE profile — the
  real target — was unmeasured, and a trivial ask that "cost 108 s" wasn't split into cold-model-load vs generation,
  nor attributed to a faculty. A0.1 closes both as pure observability (no fix — fast-tier-warm / lean-online-v2 is a
  later phase).
- **Part 1 (instrument):** at every local (Ollama) call site (`Ai.callOllama*`, `AiRouter.callOllama*`) read the
  response's `load_duration` / `eval_duration` / `eval_count` and record per call: model, initiating faculty
  (answer / planner / triage / bodh / gyan), cloud-primary state at call time, cold-load ms vs generation ms,
  keep_alive. Fold a compact `models=` segment into the `TURN` line. Null/exception-safe, `VYOM_TURNLAP`-gated,
  byte-parity, `VyomUI.java` untouched.
- **Part 2 (capture):** baseline in three clearly-labelled conditions into `docs/latency-baseline.md` — (A) ONLINE
  cloud-primary (load `keys.env`; if keys genuinely absent, a crisp user-driven live-AC checklist, not a fake),
  (B) OFFLINE with the fast tier UP (the correct offline base), (C) the BROKEN BASE (fast tier down) kept labelled.
- **Accept:** `models=` segment on the `TURN` line with the load/gen split + faculty + cloud-primary tag; deterministic
  accounting tests (stubbed Ollama response → correct split/tags, no-op outside a turn, fault-safe); three-condition
  baseline doc naming the online dominant cost + the model-load/RAM findings; suite green; any online-only captures
  listed as user-driven on AC.

### A0.2 — BASE-FIX 1: eliminate the warm-local "~7 s overhead" (measure-first)
- A0.1 flagged a warm `hii` paying `answer`≈10 s while `models=` showed ~3 s (load+gen) — a ~7 s gap it called
  "engine/dispatch overhead." A0.2's first job is to ATTRIBUTE it precisely, then collapse any real dispatch waste
  with ZERO quality surface (winning model + exact answer byte-identical).
- **Finding (measured):** the gap is **not** dispatch — it is Ollama `prompt_eval_duration` (ingesting the ~1026-token
  static persona/preamble prefix at ~180 tok/s on the throttled 3B). Every dispatch suspect is <15 ms (`:8000` probe
  2–7 ms + cached; `askClouds*` instant under LOCAL; absent-model 14 ms; zero Java overhead; the fallback loop isn't
  even reached). So there is no removable dispatch waste.
- **Fix:** add `prompt_eval_duration` (`peval`) to the `models=` segment so `load+peval+gen` accounts for the whole
  local call — the phantom "overhead" was an instrument gap. Pure observability; reversible via `VYOM_TURNLAP`;
  `VyomUI.java` untouched. The actual peval reduction (trim the casual prompt / prefix-cache the static prefix) is a
  quality surface → deferred to A1 (now with hard data).
- **Accept:** `peval` on the `TURN` line; deterministic tests (stubbed Ollama response → `load+peval+gen` contiguous,
  peval dominant, fault-safe, reversible); before/after warm-`hii` lines in the baseline doc; suite green; answers
  byte-identical (no answer-path change).

### A1 — Prompt caching + prefix-stable prompts (the #1 lever)
- Make the big reused prompts (planning, answer, tool-definitions, persona) **prefix-stable**: stable system/tools/persona FIRST, volatile user-turn + gated context LAST. Enable provider **prompt caching** (Anthropic `cache_control` / OpenAI automatic cache) on those prefixes via the cloud path. Zero quality cost (identical output, cached prefix).
- **Accept:** on a repeated-context turn, measured TTFT drops materially (A0 harness; target 50%+ on the cached prefix); answers byte-identical; reversible (`VYOM_PROMPT_CACHE`); suite green.

### A2 — Cheap complexity routing for the planner (route, don't cascade)
- Use `FastRouter.complexity` (already a cheap classifier) to pick the planner model: a fast strong-instruction model (groq / gemini-flash / or-qwen) for `SIMPLE`/`NORMAL`, frontier (`claude-opus`/`sonnet`) for `COMPLEX`/`CODE` and as fallback. No sequential cascade on the hot path. Env `VYOM_TIERED_PLANNER`.
- **NO QUALITY DROP:** A/B on a labelled task set — tiered planner picks the same/better tool plan as Opus on SIMPLE/NORMAL; default on only when proven; COMPLEX/CODE unchanged.
- **Accept:** plan-stage latency down sharply on SIMPLE/NORMAL; plan-quality A/B equal-or-better; reversible; suite green.

### A3 — Parallel tool calls
- Run **independent** tool steps concurrently (the engine already has a parallel-group seam); keep order-dependent steps sequential; handle multi-tool responses whether or not the model requested them in parallel. Byte-identical results, lower wall-clock.
- **Accept:** multi-tool tasks measurably faster (target 1.4×+); outputs identical to A0 baseline; suite green.

### A4 — Perceived-instant streaming
- Stream to `onPartial` from token 0 on every path (no silent pause); surface the plan + each step live to the HUD; confirm the casual/fast path is a single streamed call.
- **Accept:** first-visible-output ms ≈ model first-token time; no blank wait on any turn; suite green.

### A5 — Skip redundant work (remembered plans, no duplicate calls)
- A recognised/repeated task **skips the planner** via `PlanCache`/`Playbook` (reuse the proven plan, still re-validated on rising Sanchalan error); fold any duplicate LLM round-trip on the hot path (e.g. a pre-triage that re-asks what planning asks).
- **Accept:** repeated task shows `plan`≈0 (cache hit) in LAP; no duplicate model calls; correctness unchanged; suite green.

### A6 — (STRETCH) Speculative action execution via `Sanchalan`
- Use the existing forward-model to **predict the next tool/step and pre-launch it speculatively** while the model is still deciding; commit if the prediction matches, discard harmlessly if not (safe/read-only steps only; never a side-effecting/outward action — Seema boundary unchanged). Offline-safe. Optional; only if A0 shows step-dispatch latency is a real hotspot.
- **Accept:** a predicted safe step's result is ready early on a hit; a miss changes nothing (same output, no side effects); boundaries intact; suite green.

### A7 — Ship Track A (the latency + quality battery)
- A/B report: per-stage before/after (A0 harness) + quality A/B (same answers/plans) across the task set; flip proven defaults on; update `docs/latency-baseline.md`.
- **Accept:** representative tasks measurably faster (target: simple online tasks to low single-digit seconds), quality equal-or-better, suite green, all reversible.

---

# TRACK B — Flawless multimodal

### B0 — Multimodal surface audit (measure-first)
- `docs/multimodal-audit.md` capability matrix for {attach-image, image path/URL, screen.read, ocr, pdf, image.generate, photo.show, web.image, voice-in, voice-out}: works today? how is input given? what fails + why (reproduce each)? Exercise `image.look` on a real file + `screen.read` live; note vision-pool reliability + whether a key is set.
- **Accept:** matrix complete with a reproduced pass/fail + root cause per row; real gaps named.

### B1 — Frictionless image input (native image → VLM)
- Make image input never fail for lack of a path: the attach/drag-drop path reliably folds an image into the goal → `image.look`; accept a bare **file path or URL** in the goal and route to vision; honest "attach the image / give a path" when none provided. Pass the image **natively to the VLM** (not OCR-first).
- **Accept:** "analyse this image" + attached/path/URL reliably reaches `image.look` and answers; no-image → honest ask (not a wrong answer); verify-first routing tests (deterministic); suite green.

### B2 — Top-tier vision + reliability (no silent junk)
- Upgrade the Netra pool to **prefer a frontier/fast VLM when keyed** (Gemini 3.5 Flash-class for speed+OCR+reasoning; keep a strong fallback; Qwen3-VL as the open option), health-aware ordering, reject junk/refusals, and return an **honest** "couldn't read that" when all fail — never a fabricated description. Document the key that upgrades quality.
- **Accept:** deterministic test (stubbed pool): a good model wins; all-junk → honest failure (never fabricated); a flaky free model never beats a real answer. Suite green.

### B3 — Multimodal chaining: see → reason → act / compare
- Prove + smooth `screen.read → decide → desktop action` (via Kara/cua, Phase-13 forward-model + Seema boundary unchanged) and `image.look → ask/compare`; the planner reliably sequences these; honest degradation on failure.
- **Accept:** deterministic driver proves the right multi-step multimodal plan for representative goals ("read the error on my screen and fix it", "compare this photo to the website's"); boundaries/confirm-once intact; suite green.

### B4 — Ship Track B (live battery on YOUR real data)
- `docs/multimodal-audit.md` "after" section + a **live Mac battery** (app on AC, parts user-driven), evaluated on **real screenshots/your apps** (not leaderboards): attach image → correct description; "what's on my screen" → correct read; a PDF → extracted/answered; `image.generate` → image; `photo.show` → shows one; voice in → task → voice out. Keys documented.
- **Accept:** every row green or an honest/correct degradation when a key/daemon is absent; suite green; no quality regression.

---

## Phase log (append one paragraph per phase as it lands)

**A0 — Instrument + baseline (2026-10-08, DONE).** Added a per-TURN stage profile — `src/ai/TurnLap.java`, a
companion to the per-ask `Lap` (the design note explains why a separate accumulator, not more `Lap` fields: a turn
makes many asks across worker threads, and `run()` is single-turn, so a process-wide active-turn with nested
begin/end is the honest seam). It emits one `TURN total=… ttft=… first=… route=… <stage=ms/count>` line, timing the
nesting stage tree: turn-level `plan`/`decompose`/`steps`/`replan`/`synth`, and the AskTool ask sub-stages
`triage`/`gate`/`debate`/`ground`/`answer`/`verify`. TTFT rides `Ai.ask`'s existing `onPartial` seam; first-visible
rides a one-line wrap of the `SpeakStream` sink (`src/ui/VyomUI.java` untouched — the wrap is in `SpeakStream.set`).
Pure observability: every entry point is null/exception-safe and a no-op outside a turn, always-on, `VYOM_TURNLAP=0`
silences the line. Verify-first: 28 deterministic checks in `src/test/SpeedA0Tests.java` (format/order, nesting →
one line at the outermost end, route first-wins, negative-clock clamp, fault-safety via `guardTurn`, first-visible
through the real sink wrapper); clean rebuild **2281/0** (2253 baseline + 28). Baseline captured headless into
`docs/latency-baseline.md`. **Measured offline (keyless + `:8000` down + battery, so `Brain.LOCAL`): the model
`answer` stage is ~99% of every non-reflex turn** (`hii` 10.2 s / answer 10.16 s on the Ollama-3B fallback; `capital
of France` 108 s dominated by a COLD 7B load), while Vyom's own machinery — triage 5 ms, Dwar gate + faculties
264 ms, ground 27 ms, synth 0 — is collectively < 300 ms; reflexes (`time` 42 ms, battery 579 ms) skip the model
entirely. So offline the named hotspots are (1) the fast `:8000` tier being down forcing ~10 s greetings vs a warm
~0.4 s, and (2) cold model loads + offline generation throughput. **Online — not measurable in this keyless/battery
env, to capture live on AC (A7)** — the structural hotspots are the sequential frontier round-trips the stage seams
now time: `plan` (Opus-first, sequential), `debate` (Bodh), `verify` (Samiksha's forced lookup+judge), around an
`answer` that already races+streams. The instrument is the measure-first bar every later Track-A phase beats.

**A0.1 — Model-load / RAM accounting + three-condition baseline (2026-10-08, DONE).** Extended `TurnLap` with a
per-local-call `models=` segment (faculty / cloudPrimary / cold-load ms / generation ms / tokens / keep_alive),
read from Ollama's `load_duration`/`eval_duration`/`eval_count` at all four local call sites (`Ai.callOllama` +
stream = the answer path; `AiRouter.callOllama` + stream = the router's local fallback, with faculty tagged via a
thread-local set by AiPlanner/Nirnay/Bodh.localBodh/Gyan). Pure observability (null/exception-safe, `VYOM_TURNLAP`,
byte-parity, `VyomUI.java` untouched); 30 deterministic `a01 …` checks in `SpeedA0Tests`; clean rebuild **2311/0**.
Captured three labelled conditions in `docs/latency-baseline.md`. **Model-load / RAM findings (corrects A0's
framing):** the 7B cold-load (`load_duration`) is only **~5 s** and warm **~0.2 s**; the real wall is **generation
throughput — 5.1 tok/s warm** on this M3/16GB (battery) — so A0's "108 s" = ~5 s load + ~500 tokens @ 5 tok/s ≈
100 s of *generation*, **not** a 108 s load spike. The RAM spike is real (7B ≈ 5.1 GB resident, 3B ≈ 2.4 GB) but the
latency is generation-bound; routing a trivial ask to the heavy tier (because `:8000` is down) is the broken part.
**Which faculty loads what:** offline, the `answer` faculty cold-loads the heavy 7B on the first non-SIMPLE ask of a
session; planner/triage/bodh/gyan ride the router local path. **Newly surfaced:** even the warm SIMPLE local turn
has ~7 s of non-generation overhead (`hii` answer=10.3 s vs Ollama load+gen=3.0 s) — candidate: the `:8000` probe
path when the fast tier is down — flagged to isolate in a later phase. A repeated stable fact is served by the
**Pratibha reflex in 425 ms with no model call**. **Online dominant cost (not measurable here — no cloud keys on
this machine, on battery):** the sequential frontier round-trips the seams now time — `plan` (Opus-first) → `debate`
(Bodh) → `verify` (Samiksha), around an already-racing/streaming `answer`. **Still needs the user live on AC:** the
whole condition-(A) online capture (real keys + AC + fast tier up) — a step-by-step checklist is in the baseline doc.

**A0.2 — BASE-FIX 1 (2026-10-08, DONE).** Measure-first disproved A0.1's premise: the warm-local "~7 s dispatch
overhead" is **not dispatch at all — it is Ollama `prompt_eval_duration`.** Fine-grained brackets inside `Ai.ask`
showed every dispatch suspect is negligible — `:8000` probe 2–7 ms (closed port refuses in 0.000 s, cached 5 s),
`askCloudsRaceStream`/`askBest` return instantly under the `brain==LOCAL` guard, an absent model in the fallback
loop 404s in 14 ms, and `http.send` wall ≈ Ollama `total_duration` (zero Java overhead); the fallback loop wasn't
even reached (`fallbacks=0`). The real cost is **prompt ingestion of the ~1026-token static persona/preamble/rubric
prefix at ~180 tok/s on the battery-throttled 3B = ~5.5 s**, which A0.1's `models=` segment simply didn't display.
Fix = add `prompt_eval_duration` (`peval`) to the segment so a warm turn is self-accounting: **before** `answer=10287ms
models=[…load=218ms,gen=893ms…]` (~9 s "unexplained"); **after** `answer=6813ms models=[…load=221ms,peval=5531ms,gen=1003ms…]`
→ `load+peval+gen=6755ms ≈ answer` (phantom overhead gone). No answer-path change — byte-identical answers, reversible
via `VYOM_TURNLAP`, `VyomUI.java` untouched; 10 new `a02` checks; clean rebuild **2321/0**. **No removable dispatch
waste exists**, so none was removed (forcing a fast-fail/skip change would be change-for-change's-sake). The genuine
latency lever — cutting `peval` by trimming the casual prompt or **prefix-caching the static prefix** (stable prefix →
identical answer = zero-quality) — is a prompt-handling change and is handed to **A1 with hard data** (peval ≈ 5.5 s
on a 1026-token prefix that is identical every turn and not cache-reused today).

**A1 — Prompt caching + prefix-stable prompts (2026-10-09, DONE — offline measured; online seam built, live TTFT at
the AC capture).** Measure-first overturned A0.2's premise. Ollama 0.32.5 (now `llama-server`, one slot, prompt cache
on) already reuses a matching prefix — identical prompt peval 9,739 → 52 ms — but the casual answer prompt never had
one: it is ~4,962 tokens, the SIMPLE tier sent `num_ctx=2048`, and Ollama keeps only a too-long prompt's **last
`num_ctx/2` tokens**. So the "1026-token static prefix" was really the tail of the conversation flow; the persona,
mood, date and agent preamble were **silently dropped on every casual turn**, the kept window shifted each turn
(zero KV reuse: peval 5.4 → 5.6 → 5.6 s on back-to-back turns), and the 2048-vs-8192 mismatch with the Powertrain warm
ping/AiRouter **reloaded the runner** (~1.6 s, cache wiped). **Built (behind `VYOM_PROMPT_CACHE`, default ON;
`=0` restores the old order, window, warm ping and request shape — prompts proven byte-identical to the pre-A1 build on
10 fixture goals):** a new `src/ai/PromptCache.java` registry; the answer prompt is now `CORE + preamble` (one
byte-identical block, only the date varies) FIRST and the volatile tail (mood, depth rubric, gated context, evidence,
conversation, question) LAST (`Personality.voiceStable`, `AskTool`); one 8192 local window for every tier (fits, no
reloads); a bounded casual tail (last 12 exchanges, head of the gated context ≤2,400 chars); the Powertrain warm ping
pre-fills the stable block at the same `num_ctx`; online, the Anthropic request carries `cache_control: ephemeral` on
that block (and on the planner's already-leading header + tool catalog — planner prompt unchanged), OpenAI-compatible/
Gemini providers get automatic prefix caching from the stable prefix, and Anthropic responses log `CACHE read/write`.
**Offline win (real engine + Powertrain, warm 3B, battery):** 2nd/3rd-turn peval **5.4–5.6 s → 1.2–1.7 s (−70%)**,
casual answer **8.2/7.1/7.1 s → 3.0/3.2/3.9 s**, while the model now actually reads the 2,091-token persona+preamble.
**Quality:** cache reuse never changes an answer (cold vs warm byte-identical on 5/5 fixture prompts; Anthropic blocks
concatenate to the exact prompt); the reorder + bounded window were A/B'd old-vs-new on a labelled casual set (3 wins —
Hinglish mirrored, no invented "Good morning", correct identity — 4 ties, 2 near-ties, 0 losses) plus 2 NORMAL items
on the 7B (equal) → default ON. The A/B caught and fixed a regression in the first cut (a 6-exchange window made `hii`
after "never mind" read as "Goodnight, sir" — isolated to the window, not the reorder). 42 `a1 …` checks in
`src/test/SpeedA1Tests.java`; clean rebuild **2363/0**. **Deferred to the AC capture:** live online TTFT/`CACHE read` (no Anthropic key; on
battery — and, correcting A0.1, other providers' keys *are* in `runtime/vyom-workspace/keys.env`; no live cloud calls
were made). **Filed, not fixed here:** Atma's self-context grows without bound (25 KB of repeated "I keep growing…"
lines); offline planner prompts (~7.5–9.3k tokens) are truncated by the same Ollama rule, and the planner's static
rules sit after its per-goal context (reordering is a plan A/B for A2). Numbers + tables: `docs/latency-baseline.md` § A1.

**A1.1 — ONLINE baseline + online=cloud rule + A1 online verdict (2026-10-09, DONE — measurement only).** Captured
condition (A) live: headless `VyomEngine` pinned `Brain.ONLINE` in a **cloned workspace** (real `brain.txt` never left
`LOCAL`), local RAM read from a private Ollama (:11435) only the capture used, streaming sink attached, two fresh runs
of a 10-goal set (`VYOM_PROMPT_CACHE` on/off). **Per-stage:** `hii` 1.07 s (TTFT 1.0 s, groq streamed); NORMAL
3–21 s; COMPLEX 38–76 s; web-news TOOL 15–19 s. **Named online hotspots:** (1) the planner walks a dead chain
sequentially — groq **413** on every planner prompt (8–16k tokens vs an 8k-TPM cap), or-qwen/or-deepseek 404,
hf-* 402 — before or-super answers, and the first plan is often rejected so it plans twice → `plan` 25–30 s on
COMPLEX; (2) **Bodh: 0 verdicts in 12 debated turns** (panels 404/402/429) — 1–5 s, once 20 s, of pure waste;
(3) Gemini wins 13/20 answer races but isn't streamed → `ttft = total` (6–25 s) vs 0.75–1 s when groq wins;
(4) `CloudPicker.IMAGE_WORDS` `draw` ⊂ "drawbacks" in the evidence-laden ask hint routes text answers to the vision
bucket (reproduced); Samiksha's judges were all 429 (verify ~0.4 s = no cross-check). **Rule:** idle-online local RAM
= **0 MB**; no generative local model in either full run, but **four violations**: V1 `nomic-embed-text` 370 MB
resident from the first non-casual turn (Embeddings/Vichar/Memory recall, fired); V2 AiPlanner's local-action branch
loads **qwen2.5:7b 4.98 GB** online (`find my file named budget` → plan 93.9 s, turn 111.6 s, fired); V3 Gyan's
cloud-exhausted distil fallback loads qwen2.5:7b 5.12 GB under ONLINE (reproduced); V4 AiPlanner's online 7B
fallback (static) — none check `localEnabled()`. **A1 online:** no keyed provider reports prefix-cache hits (groq
gives no `cached_tokens`; gemini 0/2.1k on 12 calls) and groq's 2k-token prefill is ~100 ms, so **no TTFT gain
online** (ON≈OFF within noise); live quality A/B ON vs OFF: correctness equal, ON mirrors English 8/10 vs OFF 4/10,
**ON better 5 / tie 5 / worse 0 → keep default ON**. Anthropic `cache_control` still unmeasured (no key). Docs-only;
suite **2363/0** on the measured build, **2382/0** at HEAD. Details + hand-offs (A2 planner pruning, Bodh quorum
skip, Gemini streaming, whole-word routing, `localEnabled()` guards): `docs/latency-baseline.md` § A1.1.

**A1.3 — Lean planner prompt (2026-10-09, DONE).** Measure-first: the planner prompt was 13.6–15.2k tokens — past the
offline 8,192 window (Ollama kept only its last 4,098 tokens, so the 7B planned blind to its header and tool catalog)
and past Groq's 8,000 TPM (413 on every plan, so the Groq seat never planned online). New `src/ai/PlannerPrompt.java`
(behind `VYOM_PLANNER_LEAN`, default ON; `=0` byte-identical to before): a stable cacheable block first — header,
every tool as a one-liner, every general rule, the examples — then the per-goal tail: full detail only for the tools
and tool-specific rules the goal points at (rarity-weighted word overlap), a bounded context (notes ≤1.2k chars,
conversation ≤2k keeping the newest turns), the goal. No `num_ctx` change, zero RAM cost. Average tokens 14.8k → 6.0k.
Plan A/B on 30 labelled goals: same model (NVIDIA Nemotron-120B) FULL 30/30 vs LEAN 29/30 with 26/30 identical tool
sequences; **Groq LEAN 30/30 correct, HTTP 200 on all 30 (was 413), median 1.1 s/plan**; offline 7B LEAN 26/30 vs
today's truncated FULL 18/30 (6 malformed → 0). Stated cost: offline plan model-time median 2.2 s → 19.5 s (the old
speed was a cache hit on the truncated, blind tail). 25 `PlannerLeanTests` checks; suite 2440/0.

**A1.4 — Online routing correctness (2026-10-09, DONE).** The standing rule (online = cloud only) was broken in three
places A1.1 measured: the planner's local-action branch planned on the local 7B even online (V2: "find my file named
budget" 102.8 s, plan 91.3 s, 5.12 GB loaded), its online fallback loaded the 7B when every planning cloud failed (V4),
and Gyan distilled on the 7B when every cloud failed (V3). New `src/ai/OnlineRouting.java` (behind
`VYOM_ONLINE_ROUTING`, default ON; `=0` restores the old routing): online, the planner uses the cloud chain first for
local actions too, keeps the 7B fallback only where `localEnabled()` (the Bodh/Nirnay/Samiksha pattern), and Gyan defers
instead of loading local; offline / LOCAL pin unchanged. CloudPicker's image words now match whole words and need an
actual image, so "drawbacks"/"withdraw"/"drawn" no longer race the vision models. Live: the same "find my file" turn
**8.4 s, plan 1.2 s in the cloud, no 7B loaded**, same result. 27 `OnlineRoutingTests` checks (16 fail on the old
routing); suite 2467/0. Follow-up found: `nextAction`/`recoverStep` still send the full catalog (Groq 413 on replans).


**A4 — Gemini streaming (2026-10-10, DONE).** `CloudModel.supportsStream()` now streams Gemini through its native
SSE endpoint (`…:streamGenerateContent?alt=sse`), so Gemini joins `askCloudsRaceStream` and a Gemini win shows tokens
as they generate instead of a blank screen until the whole answer lands — closing §A1.1 hotspot #3. Default ON
(`VYOM_GEMINI_STREAM=0` restores the whole-answer path); the streamed final is **byte-identical** to the non-streamed
call (same body, temp 0, same `extractGemini` parse per `data:` line). `Atma.honestStream` also wraps the live SELF
stream (forwards only closed clauses, latches silent on an un-guarded human-claim). Measured live (gemini win): a
2,000-char answer's first visible output lands **1.3–3.0 s early**, earlier still as answers grow. 29 off-network
`GeminiStreamTests` checks; suite **2525/0**. Details: `docs/latency-baseline.md` § A4.

**A7 — TRACK A RE-BASELINE + SHIP (2026-10-10, DONE — measurement + docs only, no behaviour change).** Re-captured
condition A (`VyomEngine` pinned ONLINE in an APFS workspace clone, private Ollama :11435, streaming sink, on AC,
keys sans Anthropic) with the **full Track-A stack default-ON** — A1 prefix cache, fast-fail, lean planner, online
routing, lean re-plan catalog, code-case parity, identity guard, Gemini streaming — build HEAD `a5d64f4`, suite
**2525/0**. **Headline (vs the §A1.1 original online baseline): everyday/NORMAL turns ~10–20 s → ~2–6 s** — why is
the sky blue 10.6→4.9 s (−54%), TCP/UDP 20.4→5.0 s (−76%), inflation 15.9→6.0 s (−62%), vaccine 2.9→2.2 s; greetings
flat at ~1 s (already streamed); **`find my file` 102→8 s** (§A1.4's V2 fix — this run's 28 s was the deferred
replan-catalog 413, not the plan); **a Gemini win now streams** (ttft < total on #5/#9; was ttft=total in §A1.1).
**Track-A mechanisms confirmed firing live in `app.log`:** 5 dead providers benched 600 s and skipped (fast-fail),
groq's oversized replan prompts skipped via the 413 size-ceiling, Gemini inside the stream race, and the local-action
turn planned in the cloud with an empty `models=` segment (no 7B). **Quality equal-or-better:** every answered goal
correct except one **non-reproducible** run-1 COMPLEX junk ("WhatsApp Web") caused by an `or-super` placeholder-URL
plan (`${1}/${2}/${3}`) misbinding when groq was 429 — both fresh re-runs answered correctly, no Track-A flag touches
step-variable binding, and the P10 net degraded it honestly. **The quality-gated flags stay default-ON only where
proven, each reversible to the exact pre-change behaviour.** **Honest caveat (the discipline):** COMPLEX wall-clock is
dominated by provider-timing noise — the identical nuclear-vs-solar goal spanned 66 / 157 / 73 s across three runs
purely on which live-but-slow provider won the race — so the Track-A effect is isolated by the deterministic tests
and the per-stage/log evidence, **never by a single COMPLEX wall-clock number. Deferred (the remaining ceiling):**
offline generation throughput (~5 tok/s) is physics; **the rotted free bench + the absent Anthropic key are the
remaining online ceiling** (an Anthropic/paid key is the single biggest remaining latency+quality lever and unlocks
the still-unmeasured A1 `cache_control` TTFT win); filed — the agentic replan still 413s on groq (extend the lean
catalog to `nextAction`/`recoverStep`), and placeholder-URL plans can misbind on multi-fetch COMPLEX goals. Full
tables: `docs/latency-baseline.md` § A7. **TRACK A IS COMPLETE.**

**B0 — MULTIMODAL SURFACE AUDIT (2026-10-10, DONE — audit only, no code change). TRACK B BEGINS.** Full capability
matrix in `docs/multimodal-audit.md`, every row reproduced on unchanged HEAD `4a72e42` by driving the real compiled
tool classes with the live `keys.env` (GEMINI/OPENROUTER/GROQ/CF/HF present; no Anthropic). **Rows that WORK
(reproduced live):** attach-image (`image.look` on a known PNG via **Gemini** read "VYOM TEST 42" + both shapes/colors,
4.5 s), `screen.read` (routes deterministically + captures + reads with **honest grounding, no fabrication**), `ocr`
(offline Apple Vision read the text exactly; 56 s cold warmup), `image.generate` (pollinations, 3.9 s), `web.image`
(downloaded an Eiffel-Tower photo from Wikipedia, 14 s). **WORK (code-verified):** reading a PDF = `fs.read`→DocText→
PDFBox (the `pdf` tool is structural merge/split/info, *not* reading), `photo.show` (display), `video.show`.
**DEFERRED to B4 (need mic/daemons):** voice-in + voice-out + `media.transcribe` — code-verified and keyed (Groq STT),
not headless-reproducible. **THE ONE FIRING DEFECT — the input path IS the culprit (confirmed):** a typed image
**path or URL for *analysis*** has no deterministic route to `image.look` — `FastRouter` sends "what does /x.jpg say"
and "look at /x.png and read the error" to **`photo.show` (display, wrong)**, sends "analyse /x.jpg" / URL cases to the
non-deterministic LLM planner, and `VisionTool` can't fetch a URL at all; **only the UI attachment block reaches
`image.look` reliably** (→ B1). **Second named gap:** the **free OpenRouter vision bench is rotted** — live `404` +
repeated `429` on every call — so vision reliability rests entirely on the **Gemini key**; Netra already keeps gemini
in the race and rejects free-model junk, which is why answers were still correct (→ B2). **Third:** `screen.read`'s
live capture needs the app's Screen Recording TCC grant (a terminal `java` lacks it → honest "blank/dark-grey", not a
fabrication) — an environment reality to verify live in B4. **Verdict: image understanding / OCR / generation /
web-image / PDF-text all work today; the input path for typed image analysis is the real gap, as suspected.** No
fixes made (B1/B2). Details + matrix: `docs/multimodal-audit.md`.

**B2 — TOP-TIER VISION + RELIABILITY (2026-10-10, DONE).** Vision no longer rests on one key. Netra's pool is now
**tiered**: Gemini (PREFERRED, unchanged first model `gemini-3.6-flash`, now rotating to `gemini-3.8-flash` /
`gemini-3.5-flash-lite` on a per-model 429 — each model has its own 20/day free quota) → **keyed fallbacks verified live
on real images**: Mistral **Pixtral-12B**, Cloudflare **Mistral-Small-3.1-24B** + **Llama-4-Scout**, NVIDIA
**Llama-3.2-11B-Vision** → the free OpenRouter bench (two hard-404 entries dropped) → a **local Ollama VLM** as the offline
eye (online = cloud, offline/LOCAL-pin = local only, like text). A lower tier fires only when the tier above failed or
stalled past the hedge (8 s), so a weaker model never pre-empts a healthy Gemini; junk/refusals still never win; a
fallback that fails twice is benched 2 min; all-fail → OCR text or an honest "couldn't read that image", never a
fabrication. **Live proof of the SPOF:** mid-phase `gemini-3.6-flash` hit its daily free quota (429, retry ≈ 12 h) —
Pixtral answered, then Gemini resumed via 3.8-flash. Reversible flags `VYOM_VISION_*`. Deterministic stubbed-pool suite
`VisionB2Tests`. Details, per-provider live table, dropped models, flags, key advice: `docs/multimodal-audit.md` §B2.

**B3 — MULTIMODAL CHAINING: see → reason → act / compare (2026-10-10, DONE).** Reproduced first on the unchanged
router: "read the error on my screen and fix it" ran a **one-shot `screen.read` with no agentic loop**, so the fix was
silently dropped; "compare /a.png and /b.png" went to `photo.show` (display); "what's different between /a.png and
/b.png" looked at a.png only. New pure faculty `src/ai/VisionChain.java`: **SEE→ACT** seeds `[screen.read]` (a
see-focused question) and keeps the loop ON with a loop goal naming the Kara route (`desktop.see` → `desktop.act` /
`desktop.commit`) — the act is still chosen from what was seen and still passes the unchanged Gate/Seema/payment
boundary + Phase-13 forward model; **LOOK→COMPARE** builds `image.look × N` (page = `web.shot show=false` → look) **then
one compare `ask`** for typed paths/URLs (FastRouter) and attachments (`attachmentPlan`); **honest degradation** —
`actGate` ends the turn with "I couldn't make out your screen, so I haven't touched anything" on a blank/no-grant/
all-eyes-down read, and an unreadable compare image skips the compare. Deterministic driver `MultimodalB3Tests`
(real router + WorkflowEngine + Gate + Sanchalan, scripted eyes/hands): screen.read → desktop.see → desktop.act;
image.look → web.shot → image.look → ask; desktop.commit confirms every time; blank screen → 0 actions. Live
`nextAction` check (cloud planner): Finder alert → desktop.see → **desktop.act click OK**; Mail send failure →
desktop.see → **desktop.commit "Try Again"** (confirms). Reversible `VYOM_VISION_CHAIN=0`. Suite **2575 → 2665/0**.
Details: `docs/multimodal-audit.md` §B3.

**B4 — SHIP TRACK B: live battery on YOUR real data (2026-10-10, DONE). TRACK B COMPLETE.** Re-confirmed the whole
multimodal stack on the **built** classes with the live `keys.env`, driving the real tool classes via the throwaway
driver `src/test/B4Battery.java` (manual `main`, not in the suite; temp artifacts deleted, nothing under `runtime/`
committed). **Headless — every row green live:** attach-image → `image.look` (**Gemini**, 4.6 s, read the test PNG
correctly); **typed image URL** → `image.look` fetched it and — with Gemini on its daily 429 — **Pixtral** answered
"the Eiffel Tower in Paris" (B1 URL-fetch + B2 keyed fallback both firing); no-image analysis → the honest
"attach one / give me a path", **never fabricated**; `ocr` → "VYOM TEST 42" exact (offline, no key); PDF via `fs.read`
→ "INVOICE #7731 TOTAL $482.19" exact (PDFBox); `image.generate` → a jpg; `web.image` → a real photo downloaded; and
the B1/B3 **routing** all deterministic-correct (typed path/URL/`what does X say` → `image.look`; `show` → `photo.show`;
`read the error on my screen and fix it` → the B3 SEE→ACT seed; `compare`/`what's different` → `image.look ×2 → ask`;
the non-hijack guards hold for `capital of france`, `read main.py`, `what's on my screen`). **The one fix this phase
made (closes the B2 open item — the LOCAL OFFLINE eye):** driven through the real `Netra.see` offline (`stages()=
[[local]]`, zero cloud), `qwen3-vl:4b` **truncated mid-sentence** (`done_reason=length`, ~95 chars) because Ollama
0.32.5 does **not** honour `think:false` for it — the model spends ~800 tokens in a separate `thinking` field that the
old `num_predict:768` cap starved. Raised the local budget to **2048** (`VYOM_VISION_LOCAL_NUMPREDICT`, local path
only, cloud/UI untouched, reversible): re-measured `done_reason=stop`, the offline read **completes in full** — red
rectangle, blue circle, "VYOM TEST 42". Pull = `ollama pull qwen3-vl:4b`; **RAM 4.2 GB resident / 100% GPU** (3.3 GB
disk), released after the keep-alive; ~66–92 s/look (offline = the correctness guarantee, not the fast path).
**USER-DRIVEN live checklist (app on AC, with exact pass criteria — in `docs/multimodal-audit.md` §B4):** (1)
`screen.read` with the Screen-Recording grant → real read; (2) voice-in (mic→Groq/whisper STT) → task runs; (3)
voice-out (Kokoro/piper/espeak) → speaks; (4) `photo.show` → displays in the HUD; (5) a see→act desktop action through
the confirm-once boundary (reversible proceeds after one confirm, outward re-asks every time, payment hands off, blank
screen → zero actions). **No quality regression (suite 2665/0 = B3's count; cloud path byte-unchanged); every row is
green live or degrades honestly when a key/daemon/grant is absent.** The biggest remaining quality lever is a **paid
`GEMINI_API_KEY`** (lifts the 20-looks/day free cap, vision's only real SPOF). Details + matrices:
`docs/multimodal-audit.md` §B4. **TRACK B IS COMPLETE.**
