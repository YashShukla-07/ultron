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
_(empty — fill in as A0…A7, B0…B4 complete)_
