# Vyom — Latency Baseline (SPEED-AND-MULTIMODAL-ROADMAP A0)

> **A0 is instrumentation only.** This doc records (1) the per-turn stage instrument added in A0, (2) a measured
> baseline on a representative task set, and (3) the named top hotspots each later Track-A phase will attack. No
> behaviour was changed — the instrument is pure observability (null/exception-safe, always-on like `LAP`, silence
> with `VYOM_TURNLAP=0`). Re-run the harness (below) to refresh these numbers; the measure-first bar for A1–A7 is
> "beat the number in this file".

## The instrument

Two companion stdout lines per turn, both emitted to `app.log` (captured by `run.sh`):

- **`LAP …`** — the pre-existing *per-`Ai.ask`* trace ([`src/ai/Lap.java`](../src/ai/Lap.java)): `ftt`/`done` for ONE model
  call, plus the faculty/triage/bhaav/mind thread-local tokens. A turn makes several asks (planner, debate, answer,
  Samiksha judge…), so `LAP` alone can't say where a slow *turn* went.
- **`TURN …`** — the new *per-turn* stage profile ([`src/ai/TurnLap.java`](../src/ai/TurnLap.java)), the A0 deliverable.
  One line per turn, bracketing the whole run:

```
TURN total=108210ms ttft=- first=- route=fast plan=0ms/1 steps=108156ms/1 synth=0ms/1 triage=5ms/1 gate=264ms/1 ground=27ms/1 answer=107836ms/1
```

`total` = turn wall-clock. `ttft` = first streamed model token on the turn (`Ai.ask`'s `onPartial` seam). `first` =
first answer text that reached the user's streaming sink (`SpeakStream`) — the **first-visible-output**; `-` when no
sink is attached (CLI/headless), where the reply only lands at `total`. `route` = how the plan was chosen
(`reflex`/`-` · `attach` · `fast` · `cache` · `planned` · `hier`). Each stage is `ms/count`.

**Stages nest — read them as a tree, not a sum** (why the instrument is a separate per-turn accumulator, not more
fields on the per-ask `Lap`, is documented at the top of `TurnLap.java`):

```
turn ── plan        choosePlan / planner.plan   (cheap on attach/fast/cache; the planner LLM otherwise)
     ── decompose   planner.decompose            (hierarchical path only)
     ── steps        tool execution (seed plan + parallel waves)
     │    └─ (an `ask` step expands into the AskTool sub-stages below)
     ── replan       planner.nextAction           (the agentic follow-up loop)
     └── synth        synthesizeAnswer / hierarchical wrap-up

ask  ── triage      Nirnay model re-check
     ── gate         Dwar.admit + the faculty contributions it calls
     ── debate       Bodh (uuch/param/local)
     ── ground       knowledge.forPrompt + Grounding.web
     ── answer       ai.ask — the one streamed model call
     └── verify       Samiksha (incl. its forced web lookup)
```

Because an `ask` runs *inside* a `steps` block, `answer`/`triage`/`gate`/… overlap `steps`; on a parallel wave the
ask sub-stages can even exceed the `steps` wall-clock. Compare siblings, not parent-vs-child.

### Harness (re-run to refresh)

Build per `run.sh` (classpath **must** include `lib/jcef/*`; javafx module/export flags as in `run.sh`), then drive
`VyomEngine.run(goal)` headlessly over a goal set and read the `TURN`/`LAP` lines. A minimal driver constructs
`VyomEngine`, optionally pins `setBrain(AiRouter.Brain.LOCAL)` for a clean offline profile, and runs each goal. The
A0 unit contract (format, nesting, first-visible seam, fault-safety) is pinned in
[`src/test/SpeedA0Tests.java`](../src/test/SpeedA0Tests.java).

## Measured baseline

**Environment (this capture, 2026-10-08).** Honest caveats, because they shape every number below:
- **Offline only.** No cloud API keys present in the capture environment, so `Brain.LOCAL` was pinned — the online
  path (the product's primary brain) is **not** exercised here. Its hotspots are structural and documented below;
  the live on-AC/online capture is user-driven (roadmap A7/B4).
- **Fast tier `:8000` DOWN.** The MLX 4-bit fast tier (`models/train/fused-4bit`) was not running, so SIMPLE/NORMAL
  fell back to **Ollama** (warm 3B, cold-then-warm 7B). Per the engine-spine note, a warm `:8000` answers `hii` at
  **167 ms ftt / 416 ms done** — the ~10 s below is the *fallback* cost, not the fast path.
- **On battery, discharging (87%).** Not AC; no throttle override.
- Headless CLI driver → no streaming sink attached, so `ttft`/`first` show `-` (the seam is unit-proven in
  `SpeedA0Tests`); a GUI turn populates both.

| Goal | route | total | answer | other stages | path | notes |
|------|-------|-------:|-------:|---|---|---|
| `time` | fast | **42 ms** | — | plan 0 · steps 5 · synth 0 | reflex (clock) | model-free built-in; no `ask` at all |
| `what is my battery` | `-` | **579 ms** | — | — | reflex (Jagat power) | interoception reflex; returns before `choosePlan`, so no stages |
| `hii` | fast | **10,200 ms** | **10,158 ms** | gate 2 · ground 18 · triage/synth 0 | ollama `vyom-fast-trained:3b` | casual path; **answer = 99.6% of the turn**. Would be ~0.4 s on a warm `:8000`. |
| `what is the capital of France` | fast→escalated | **108,211 ms** | **107,836 ms** | gate 264 · ground 27 · triage 5 · synth 0 | ollama `qwen2.5:7b` (fallbacks=1) | **COLD 7B load** dominates; `answer = 99.7%`. Faculty/gate/triage/ground together < 300 ms. |
| `explain what photosynthesis is` | fast | **> 150 s (did not finish)** | (in `answer`) | — | ollama `qwen2.5:7b` (warm) | long explanatory generation on the offline 7B exceeds a 150 s cap — offline generation throughput is the wall. |

## Top hotspots (named)

**The offline profile is unambiguous: the model `answer` stage is ~99% of every non-reflex turn; all of Vyom's
own machinery — triage, the Dwar gate + faculty contributions, grounding, synth — is collectively < 300 ms.** So
offline, latency *is* local inference latency. Two concrete offline hotspots:

1. **Fast tier down → 10 s greetings.** With `:8000` absent, SIMPLE/casual turns fall back to the warm Ollama 3B
   (~10 s) instead of the ~0.4 s MLX path. **Keeping `:8000` warm is the single biggest offline win** (owned by the
   Powertrain supervisor; the pre-warm is already mode-aware per the recent commits).
2. **Cold model loads + offline generation throughput.** A NORMAL ask that cold-loads the 7B paid ~108 s, almost all
   of it load + generate; a long explanatory answer on the warm 7B still blew past 150 s. Heavy offline tiers are a
   quality fallback, not an interactive path.

**Online (the product's primary path) — structural hotspots, to be captured live on AC (A7).** Not measurable in
this keyless/battery environment, but the decomposition is already known (roadmap §"What's already known",
confirmed by the stage seams this instrument now times): a non-trivial online turn is **2–4+ sequential frontier
round-trips** —
- **`plan`** = `CloudPicker.planOrder()` puts **`claude-opus` first, sequentially** (a deliberate quality choice) →
   the first big serial cost on every planned turn. *(A1 prompt-caching the prefix; A2 tiered planner.)*
- **`debate`** = MEDIUM/HARD route to **Bodh** multi-model deliberation (proposer→critic→chair), several model
   calls. *(A1 caching; the EVC gate already bounds when it runs.)*
- **`verify`** = **Samiksha** cross-examination, EVC-gated, but on a confident-unbacked answer it forces a web
   lookup + a judge call. *(Already gated; A1 caching helps the judge prompt.)*
- **`answer`** itself already races + streams (`askCloudsRaceStream`), so TTFT there is close to provider
   first-token — the serial `plan`/`debate`/`verify` around it, not `answer`, are the online wall.

**What this baseline hands the next phases.** A1 (prompt caching / prefix-stable prompts) targets the repeated
`plan`/`answer`/`debate` prefixes — measure `ttft` on a repeated-context online turn before/after. A2 (tiered
planner) targets `plan` on SIMPLE/NORMAL. A3 (parallel tools) targets `steps` on multi-tool turns. A5 (remembered
plans) drives `plan`→≈0 on a repeat (`route=cache`). Each phase's accept is a `TURN`-line delta against the numbers
above, at no quality cost.

---

# A0.1 — model-load / RAM accounting + the three-condition baseline (2026-10-08)

> A0's capture above was offline-only and left two gaps: the **online** profile (the real target) was unmeasured,
> and a trivial ask "cost 108 s" without saying how much was cold model-load vs generation, or which faculty loaded
> it. A0.1 adds per-call model accounting and re-captures the baseline in three clearly-labelled conditions. Still
> pure observability — no behaviour change.

## The model-load segment (new)

Every **local (Ollama) model call** now appends one entry to a `models=` segment on the `TURN` line, read straight
from Ollama's `load_duration` / `eval_duration` / `eval_count`:

```
models=qwen2.5:7b[faculty=answer,cloudPrimary=false,load=5020ms,gen=23707ms,tok=120,keepAlive=5m]
```

- **faculty** — who initiated it: `answer` (the answer path's local brain, `Ai.callOllama*`) or, on the cloud
  router's local fallback (`AiRouter.callOllama*`), `planner` / `triage` / `bodh` / `gyan` (set via a thread-local
  by each caller; `?` if unattributed).
- **cloudPrimary** — was the cloud the primary brain at call time (`cloudPrimary()` / `online()&&cloudEnabled()`)?
  `true` here means a local model ran *despite* cloud being primary — i.e. a cloud miss fell back to local.
- **load / gen** — cold model-load ms vs generation ms, finally split. A warm model shows `load≈0`; `?` = the field
  was absent. (Cloud calls are not in this segment; a reflex/Pratibha turn makes no model call, so `models=` is
  omitted entirely.)

Null/exception-safe, no-op outside a turn, gated by `VYOM_TURNLAP`, byte-parity on the answer path, `VyomUI.java`
untouched. Accounting contract pinned by the `a01 …` checks in `SpeedA0Tests` (clean rebuild **2311/0**).

## Three conditions

### (B) OFFLINE, fast tier up — the CORRECT offline base *(measured, this box)*

Fast-tier proxy warmed (`vyom-fast-trained:3b`, `:8000` MLX engine still down so the warm Ollama 3B carries SIMPLE):

| Goal | total | answer | `models=` | note |
|------|------:|-------:|---|---|
| `hii` (SIMPLE) | **10,394 ms** | 10,287 ms | `vyom-fast-trained:3b[faculty=answer,cloudPrimary=false,load=1971ms,gen=1045ms,tok=8,keepAlive=5m]` | **model compute was only ~3.0 s (load+gen); the turn took 10.4 s** |
| `what is the capital of France` (repeat) | **425 ms** | — | *(none)* | **Pratibha reflex** — a settled stable fact served from memory, zero model call |

**New finding — the SIMPLE local path has ~7 s of non-generation overhead.** `hii`'s `answer` stage was 10.3 s but
Ollama reported only 1.97 s load + 1.05 s gen. The LAP confirms one call (`path=ollama:vyom-fast-trained:3b
done=10282ms fallbacks=0`), so the unattributed ~7 s is engine/Ollama overhead *outside the model's own compute* —
candidate causes: the `:8000` fast-tier probe path taken when `:8000` is down, `prompt_eval` not in the load/gen
split, Ollama queue/HTTP first-byte. **Isolating it is a later-phase task** (A0.1 only surfaces it). The Pratibha
row is the genuinely-fast offline case: a repeated stable fact needs no model at all.

### (C) BROKEN BASE, fast tier down — A0's capture, now explained

A0's `capital of France` was **108,211 ms** (`answer=107,836ms`, LAP `qwen2.5:7b fallbacks=1`). A0.1's raw
ground-truth measurements on the same 7B explain it:

| measurement | value | so… |
|---|---|---|
| 7B **cold-load** (`load_duration`) | **~5.0 s** | the cold load is **modest**, not the 108 s |
| 7B **warm load** | ~0.2 s | |
| 7B **generation throughput** (warm) | **5.1 tok/s** | a ~500-token NORMAL answer ≈ **100 s** |
| 7B resident RAM | **5.1 GB** (3B ≈ 2.4 GB) | the RAM spike is real; the latency is not load |

**So A0's 108 s = ~5 s cold-load + ~500 tokens @ 5.1 tok/s ≈ 100 s of generation.** The earlier framing ("a 108 s
cold-load RAM spike") is **half right**: loading the model is a real ~5 GB RAM spike, but the *latency* is
**generation-bound**, not load-bound. On battery here, any substantial offline NORMAL/COMPLEX engine answer runs
>150 s and was repeatedly cut off by the capture watchdog — which is itself the headline: **offline, generation
throughput on the heavy tier (5 tok/s) is the wall**, and routing a trivial ask to it (because `:8000` is down) is
the broken part the next phase fixes.

### (A) ONLINE, cloud-primary — the real target *(NOT measurable in this environment)*

**No cloud API keys are present anywhere on this machine** (no repo-root `keys.env`, none at `~/vyom-workspace/keys.env`
or `~/.vyom/keys.env`, none in the environment), and the box is on battery — so condition (A) cannot be captured
here without fabricating it, which this doc will not do. What is known (A0 structural analysis, now confirmed by the
stage seams the instrument times): an online non-trivial turn is **2–4+ sequential frontier round-trips** —
`plan` (`CloudPicker.planOrder()`, **`claude-opus` first, sequential**) → `debate` (Bodh, MEDIUM/HARD) →
`verify` (Samiksha, EVC-gated, forces a web lookup + judge on confident-unbacked) — wrapped around an `answer` that
already races + streams (`askCloudsRaceStream`, so its own TTFT ≈ provider first-token). **The sequential
`plan`/`debate`/`verify` round-trips, not `answer`, are the online dominant cost.**

**User-driven live-AC capture checklist (condition A).** Run on the Mac, on AC, with the instrument now in place:
1. Put real cloud keys in `keys.env` (repo root) or `~/vyom-workspace/keys.env`; confirm internet is reachable.
2. Start the app on AC (so no battery throttle) and, for the correct fast base, bring the `:8000` fast tier up
   (Powertrain auto-launch, or a warm `vyom-fast-trained:3b`).
3. In `app.log`, read the `TURN` lines (and `LAP`) for the representative set: a greeting (`hii`), a simple fact,
   a NORMAL explanatory ask, and one deliberately HARD ask (to exercise `debate`). `VYOM_TURNLAP` unset.
4. Record, per turn: `total`, `ttft`, `first`, `route`, the per-stage ms, and the `models=` segment (empty when the
   cloud answers). Name the dominant stage per turn — expected `plan` (Opus) and `debate` on the HARD ask.
5. Paste those `TURN` lines back under this section as "A0.1 (A) — online, measured live on AC" so A1/A2's
   before/after has a real online number to beat.

---

# A0.2 — BASE-FIX 1: the warm-local "~7 s overhead" was prompt-eval, not dispatch (2026-10-08)

> A0.1 flagged a warm `hii` paying `answer`≈10.3 s while the `models=` segment showed only ~3.0 s (load+gen), and
> called the ~7 s gap "engine/dispatch overhead." A0.2 measured it precisely and the premise was wrong: **there is
> no dispatch waste — the gap is Ollama's `prompt_eval_duration`** (prompt ingestion), which the A0.1 segment didn't
> display. The fix is to show it; after that, `load+peval+gen` accounts for the whole local call. Still pure
> observability (no behaviour change; `VYOM_TURNLAP=0` reverts).

## Measured attribution (warm `vyom-fast-trained:3b`, this box, on battery)

Temporary fine-grained brackets inside `Ai.ask` isolated where the warm-`hii` wall-clock went:

| segment | ms | note |
|---|---:|---|
| `routerBlock` (hedge + askCloudsRaceStream + askBest) | **0 ms** | returns instantly under the `brain==LOCAL` guard |
| `colibri.up()` (:8000 probe) | **2–7 ms** | `:8000` refuses in 0.000 s (closed port) and is cached 5 s |
| absent model in the fallback loop | **14 ms** | Ollama 404s immediately — no timeout |
| Java `http.send` wall | **≈ Ollama `total_duration`** | zero Java-side overhead around the call |
| **Ollama `prompt_eval_duration`** | **4842–6149 ms** | **the real cost** — ingesting a **1026-token** prompt at ~180 tok/s on the throttled 3B |
| Ollama `load_duration` (warm) | 0.2 s | cold ~1.6 s |
| Ollama `eval_duration` (generation) | ~1.0 s | 10 output tokens |

The fallback loop was never even reached (`fallbacks=0` — the first model answered). So **every dispatch suspect A0.1
named is <15 ms**; the ~7 s is prompt-ingestion of the **static persona + agent-tools preamble + depth rubric**
(~1026 tokens) that every answer-path turn sends, re-evaluated on each call (Ollama did not reuse the prefix KV cache
across the two identical `hii` calls — `peval` stayed ~5.7 s both times).

## Before / after (warm `hii`, the `TURN` line)

- **Before (A0.1 segment):** `… answer=10287ms models=vyom-fast-trained:3b[…,load=218ms,gen=893ms,…]`
  → ~9 s "unexplained", mislabelled dispatch overhead.
- **After (A0.2 segment):** `… answer=6813ms models=vyom-fast-trained:3b[…,load=221ms,peval=5531ms,gen=1003ms,…]`
  → `load+peval+gen = 6755 ms ≈ answer 6813 ms`. **Fully accounted; the phantom "overhead" is gone** — it was
  prompt-eval all along. (The wall-clock didn't drop because A0.2 *attributes* the cost; it doesn't reduce it.)

## What A0.2 fixes, and what it deliberately does NOT

- **Fixed:** the instrument now shows `peval`, so a warm local turn is self-accounting and "dispatch overhead" can
  never be mis-called again. Verified by `a02 …` checks in `SpeedA0Tests` (stubbed response → `load+peval+gen`
  contiguous; peval dominant; reversible under `VYOM_TURNLAP`).
- **Confirmed absent:** there is **no removable dispatch waste** on the warm local path (probes cached + 2–7 ms,
  absent-model 14 ms, zero Java overhead) — so no "fast-fail / skip-absent-model" change was warranted; forcing one
  would be change-for-change's-sake.
- **Deliberately NOT done here (quality surface — out of this phase's byte-identical constraint):** the real latency
  lever is cutting `peval` — either trimming the 1026-token prompt for the casual path, or **prefix prompt-caching
  of the static persona/preamble** (a stable prefix → identical answer, so genuinely zero-quality). Both change the
  prompt handling and must be A/B'd. **This is now A1's #1 target, backed by hard data:** `peval ≈ 5.5 s` on the 3B
  for a 1026-token static prefix that is identical every turn and is not being cache-reused today.

---

# A1 — prompt caching + prefix-stable prompts (2026-10-09)

> A0.2 handed A1 "peval ≈ 5.5 s ingesting a 1026-token static persona/preamble prefix that is identical every turn
> and not cache-reused." Measure-first showed the premise was **half wrong**, and the real cause is worse — so A1's
> offline fix is about making the prompt *fit and stay stable*, not just flipping on a cache.

## Measure-first (unchanged code, warm 3B, battery, logging proxy in front of Ollama)

1. **Ollama 0.32.5 already reuses the prefix KV** (it now runs `llama-server`, one slot, prompt cache on). Direct
   probe with a 1733-token prompt: cold peval **9,739 ms** → identical re-send **52 ms** → same prefix + new question
   **255 ms**. So reuse is available for free — *if* the prefix survives.
2. **It never survived, for two reasons:**
   - **Truncation.** The casual answer prompt is **~4,962 tokens** (CORE ~1.65k + preamble ~0.45k + a 40-turn flow),
     but the SIMPLE tier sent `num_ctx=2048`. When a prompt exceeds `num_ctx`, Ollama keeps the first 4 tokens and
     the **last `num_ctx/2`** (`truncating input prompt limit=1026 prompt=4962 keep=4 new=1026`). So the "1026-token
     static prefix" was really the **last 1,022 tokens of the conversation flow + the question** — the persona, the
     mood, the date and the agent preamble were **silently dropped on every casual turn**, and because the kept window
     starts somewhere new each turn, nothing was ever reusable (`cached n_tokens = 4`).
   - **Runner reloads.** The SIMPLE window (2048) differed from the 8192 that the Modelfile, the Powertrain warm ping
     and `AiRouter` send, so any interleaving **reloaded the runner** (`load≈1.6 s`) and wiped the cache.
3. BEFORE, the real engine (headless `VyomEngine` LOCAL-pinned + the GUI's Powertrain warmer), back-to-back:

| turn | answer | load | peval | prompt tokens actually ingested |
|---|---:|---:|---:|---|
| `hii` | 8,152 ms | 1,623 ms (reload after warm ping) | 5,428 ms | 1,026 of 4,962 (truncated) |
| `hello` | 7,132 ms | 218 | 5,570 | 1,026 of 5,053 |
| `thanks bro` | 7,063 ms | 218 | 5,614 | 1,026 of 5,081 |

   → **the 2nd/3rd turn's peval does NOT collapse** (5.4 → 5.6 → 5.6 s): the cache is never hit.

## What A1 changed (`VYOM_PROMPT_CACHE`, default ON)

- **Prefix-stable answer prompt** (`AskTool` → `Personality.voiceStable`): `CORE + preamble` (byte-identical, only the
  date varies daily) **first**, then the volatile tail: `RIGHT NOW: mood`, depth rubric, gated context, evidence,
  conversation, question. Same sections; only the mood/rubric/gated-context move behind the preamble. The stable
  block is registered with `PromptCache` so every transport knows where the cacheable prefix ends.
- **One local window** (`FastRouter.numCtx` → 8192 for every tier): the prompt fits (no truncation) and the runner is
  never reloaded by a warm ping or a router call.
- **Bounded casual tail**: a casual turn carries the last 12 exchanges (`VYOM_CASUAL_FLOW_TURNS`) and the head of its
  gated context (`VYOM_CASUAL_CONTEXT_CHARS`, 2400) — needed because a 25 KB self-context once pushed a "how are you"
  past the window (see the Atma note below).
- **Prefix pre-fill**: the Powertrain warm ping now sends the stable block (same `num_ctx`) instead of `"hi"`, so the
  first real turn ingests only its tail; a re-ping on a warm cache costs ~50 ms.
- **Online seam**: the Anthropic request splits the user content into `[stable block + cache_control: ephemeral] +
  [tail]` (same bytes); the planner's already-leading header + tool catalog is registered too (prompt unchanged).
  OpenAI-compatible providers and Gemini cache a stable prefix automatically, so prefix-stability is their whole
  change. Anthropic responses now log `CACHE <model> read=… write=… in=…`.

## Offline before / after (same harness, same box, battery)

AFTER, cold model → Powertrain pre-fill (2,091 tokens, 10.9 s, in the background at boot) → the same turns:

| turn | BEFORE answer | **AFTER answer** | BEFORE peval | **AFTER peval** | AFTER tokens (cached + new) |
|---|---:|---:|---:|---:|---|
| `hii` | 8,152 ms | **3,044 ms** | 5,428 ms | **1,239 ms** | 2,294 (2,091 cached + ~200 new) |
| `hello` | 7,132 ms | **3,182 ms** | 5,570 ms | **1,675 ms** | 2,404 |
| `thanks bro` | 7,063 ms | **3,861 ms** | 5,614 ms | **1,715 ms** | 2,456 |
| `how are you` | — | 9,209 ms | — | 5,909 ms | 3,124 (≈1k-token Atma context) |

**The 2nd-turn peval now collapses: 5.4–5.6 s → 1.2–1.7 s (−70%), answer wall-clock −45…−63%** — while the model
now actually reads the 2,091-token persona+preamble it was being sent (and the replies say "sir" again). The residual
peval is the per-turn volatile tail (~200–400 tokens at ~180 tok/s on battery). `how are you` is the honest outlier:
its tail carries ~1k tokens of gated Atma self-context — see below.

## Quality proofs

- **Flag OFF = byte-identical to pre-A1.** The pre-A1 commit and the new build with `VYOM_PROMPT_CACHE=0` assemble
  **byte-identical prompts on all 10 fixture goals** (casual, Hinglish, Devanagari, identity, NORMAL), and the window /
  warm ping / Anthropic shape revert to the old values (unit-pinned in `SpeedA1Tests`).
- **Cache reuse never changes an answer.** The same prompt answered cold (model unloaded, full ingest) and warm
  (prefix hit) gives **byte-identical output on 5/5 fixture prompts** (greeting, thanks, Hinglish, Devanagari,
  identity; cold peval 11.7–12.5 s → warm 43–54 ms), plus the direct probe. The Anthropic blocks concatenate back to
  the exact prompt (unit-pinned).
- **NORMAL tier (7B, 2 items, answers capped at 100 tokens to fit the battery budget):** `capital of France` →
  "Paris, sir." on both; `why is the sky blue` → correct on both (NEW slightly more complete). Equal. (Their wall-clock
  was dominated by a cold 7B in a fresh process on battery and is not reported as a latency result.)
- **Costs, stated:** the 3B's KV cache at 8192 is ~288 MB vs ~72 MB at 2048 (+~216 MB while resident — the size the
  warm ping and router already loaded it at); the boot pre-fill ingests ~2.1k tokens once (~11 s on battery, in the
  background); a casual turn typed during that pre-fill waits for it.
- **The reorder + bounded casual window were A/B'd** (old build vs new, 3B, labelled casual set over a fixed 8-turn
  conversation, judged against the persona's own rules — mirror his language, never invent the time/a task, address
  him as sir, no assistant-script lines):

| goal | OLD (pre-A1) | NEW | verdict |
|---|---|---|---|
| hii | Hello, sir. What are we doing? | Hello, sir. What are we doing? | = |
| thanks bro | Anytime, sir. | Anytime, sir. Have a moment. | ≈ (odd tail) |
| how are you | Sir, I'm functioning well. Thanks for asking. What are we doing next? | Sir, I am just a program. But I appreciate your concern. If you have any questions … go ahead. | ≈ (follows the "honest you're a program" mood; scripted tail) |
| kya chal raha hai | It's still doing well, sir. … | **Sab theek hai, sir. Aap batao?** | NEW (mirrors Hinglish; OLD broke the language rule) |
| कैसे हो | हाँ सर, सब ठीक है. क्या आप कुछ चाहते हैं? | (identical) | = |
| who are you | Vyom is a program you built in this version. I'm a simple script… | **Vyom, a program you built in Java, running on your Mac.** … | NEW (correct identity) |
| good night | Goodnight, sir. Rest well … | (identical) | = |
| hey whats up | **Good morning**, sir. What are we doing? | Sir, what are we doing? | NEW (OLD invented the time of day) |
| haha nice one | Ha ha, glad you think so! What else can I help with today, sir? | Haha, glad you think so! … | = |

  **Verdict: equal-or-better (3 wins, 4 ties, 2 near-ties, 0 losses) → default ON.** The A/B also caught a real
  regression in the first cut: a **6**-exchange casual window made `hii` after a "never mind" read as a sign-off
  ("Goodnight, sir") — reproduced deterministically and isolated to the window, *not* the reorder (old order + 6 turns
  said the same; old order + full flow did not) — so the window is 12 (≈ what the model saw pre-A1).

Verify-first contract: 42 `a1 …` checks in [`src/test/SpeedA1Tests.java`](../src/test/SpeedA1Tests.java) (prefix
stability across turns/moods, flag-off old order, one window, Anthropic request shape, cache-usage parsing, bounded
registry, casual view helpers); clean rebuild **2363/0**.

## Online — seam built + unit-proven; live TTFT deferred to the AC capture

- **What's built:** Anthropic `cache_control: ephemeral` on the stable block of every answer prompt and on the
  planner's header + tool catalog (`CloudModel.anthropicBody`, unit-pinned: two text blocks, the first marked, the pair
  concatenating to the exact prompt; flag off → the old plain string). Both blocks clear the Opus 5 / Sonnet 5
  minimum cacheable prefix (512 / 1024 tokens; answer block ≈ 2.1k tokens). OpenAI-compatible providers (Groq,
  Mistral, OpenRouter, NVIDIA, HF, Cloudflare) and Gemini cache a stable prefix automatically — prefix-stability of the
  answer prompt is their whole change.
- **Not measured here:** there is no `ANTHROPIC_API_KEY`, and the box is on battery. **Correction to A0.1:** keys for
  the other providers *do* exist on this machine, in `runtime/vyom-workspace/keys.env` (the third path `Env` reads;
  A0.1 only checked `~/vyom-workspace` and `~/.vyom`) — A1 deliberately made no live cloud calls (per the phase brief).
- **AC capture (user-driven):** on AC with an Anthropic key, run a planned online goal twice within 5 minutes and read
  `app.log`: the second `CACHE claude-opus read=…` should show `read≈`(planner head tokens) and the `TURN` line's
  `plan`/`ttft` should drop vs the first; repeat with two different questions to see the answer block read. For the
  automatic-cache providers, compare `ttft` of a 1st vs 2nd online answer turn.

## Not in A1 (found while measuring — filed separately)

- **Atma self-context grows without bound — FIXED right after A1 (2026-10-09):** `Manthan.reflectSoul` appended a new
  "I keep growing – I now hold N things…" line per consolidation (only exact duplicates were removed), so the store
  filled to its 300-line cap: **267 growth lines beside 6 real self-lines, identity block 24,473 chars (~6k tokens)**.
  Now the growth line is a STANDING statement (a new one replaces the old) and a polluted store is compacted on load —
  before the 300-line cap, so noise can never evict the seeded identity — with a one-time `self.txt.bak`. On a copy of
  the real store: **24,473 → 1,852 chars**, every identity/value/bond line and all 6 real self-lines kept.
  `VYOM_ATMA_COMPACT=0` restores the old append-only narrative. 19 checks in `AtmaCompactTests`; suite **2382/0**.
  Answer probes on the battery-throttled 3B (old store vs compacted, same harness): `how are you` same in substance;
  `your name?` both fine (NEW adds "sir"); `who are you` changed — OLD ended with the banned "How can I help you
  today?", NEW misread the NATURE line as "a real person… not a pretence" — a 3B prompt-sensitivity flip, not lost
  content (the NATURE line is in both); `what are you` hit the SIMPLE timeout under throttling (inconclusive). The
  bigger effect is on NON-casual self-questions, where the old 24 KB block pushed the prompt past 8,192 tokens and
  Ollama dropped the persona entirely.
- **Offline planner prompts are truncated too:** the local planner prompt reaches ~7.5–9.3k tokens on the 7B at
  `num_ctx=8192`, so Ollama keeps only its last 4,098 tokens — dropping the planner header and tool catalog. The
  planner's static rules also sit *after* its per-goal context, so only its head is prefix-stable; reordering it is a
  plan-quality change for a plan A/B (A2), not done here.
