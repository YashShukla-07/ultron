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

## History hop (2026-10-11) — the history in the volatile tail is now prefix-stable (`VYOM_HISTORY_HOP`, default ON)

The live battery (2026-10-11) measured warm `hii` at ~5–7 s again. Root cause, measured with a recording proxy in front
of Ollama + direct replays: Vyom's prompts WERE prefix-stable up to the conversation history (78–92% shared), and
Ollama reused that prefix (identical prompt → 42 ms; same prefix + tiny tail → ~100 ms) — but the history block
SLID by one exchange every turn (`recentFlow(12)` = exactly the last 12; past 40 turns the deque folded one turn per
turn, changing the summary + the whole 40-turn history). Its first line changed every turn, so the WHOLE history was
re-evaluated each turn at ~210 tok/s of new prompt (more turns of long answers in the history → 1.5–5 s).
Fix (`Conversation.windowFrom` / `evictPastCap`): windows HOP — the start moves every n/3 turns (12-exchange casual
window spans 12..15) and the deque folds in batches of cap/8 (holds 40..44) — never fewer turns than before.
Unit: consecutive casual prompts sharing the history prefix 11/39 → 32/39; full history past 40 turns 0/79 → 67/79.

| warm `hii`, turns 2–4, same session (Low Power Mode on) | peval | total |
|---|---:|---:|
| `VYOM_HISTORY_HOP=0` (old sliding window) | 1,166–1,483 ms | 2,942–3,407 ms |
| **hop (default)** | **116–138 ms** | **823–1,256 ms** |

Every n/3-th turn the window hops and pays ~1 s once. NOTE: macOS Low Power Mode was ON for this capture
(`pmset -g` → `lowpowermode 1`): it throttles the GPU (3B Q8 decode ~10 tok/s); it is a user setting, not changed.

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

---

# A1.1 — Condition A: ONLINE baseline + the online=cloud rule + A1 online verdict (2026-10-09)

> Measurement only. The single "change" was pinning the brain ONLINE for the capture — done in a **cloned
> workspace** (`VYOM_WORKSPACE` → an APFS clone of `runtime/vyom-workspace`), so the real `brain.txt` stayed
> `LOCAL` throughout and the capture's turns never wrote into the real memory stores. Local-model RAM was read from a
> **private Ollama on :11435** (`VYOM_OLLAMA_URL`) that only the capture process talked to, so `ollama ps` there is
> exactly what the online engine loaded (a parallel session was using the shared :11434 at the time).

**Setup.** Build = clean `git archive` of `96c8cba` (A1) — suite **2363/0** on that build; the Atma fix `e873e04`
landed mid-capture (it only bounds self-context) and the current HEAD is **2382/0**. Headless `VyomEngine.run` driver,
`Brain.ONLINE` (cloud only, `localEnabled()=false`), Powertrain started like `VyomUI` does, a streaming sink attached
(so `ttft`/`first` are real), `stdout` line-timestamped. Keys from `runtime/vyom-workspace/keys.env` (GROQ, GEMINI,
MISTRAL, OPENROUTER, NVIDIA, CF, HF — **no Anthropic**, so `claude-opus`/`claude-sonnet` are skipped and groq leads
planning). Laptop on **battery (13 % → 9 %)** — irrelevant to cloud latency, but noted. Two full runs of the same
10-goal set, each on its own fresh clone: **ON** = `VYOM_PROMPT_CACHE=1` (shipped default) and **OFF** = `=0`.

## Per-stage breakdown (the `TURN` lines)

| # | goal (class) | run | total | ttft = first | route | plan | triage | debate | ground | answer | verify | answered by |
|---|---|---|---:|---:|---|---:|---:|---:|---:|---:|---:|---|
| 1 | `hii` (SIMPLE) | ON | **1,068** | 1,016 | fast | 0 | – | – | 17 | 996 | – | groq (streamed) |
| | | OFF | 1,428 | 1,347 | fast | 0 | – | – | 19 | 1,343 | – | groq |
| 2 | why is the sky blue (NORMAL→MEDIUM) | ON | 10,565 | 10,547 | fast | 0 | 311 | 1,573 | 25 | 7,727 | – | gemini-3.5-lite (whole) |
| | | OFF | 4,854 | 4,837 | fast | 0 | 614 | 1,461 | 33 | 2,064 | – | gemini-3.5-lite |
| 3 | TCP vs UDP (→HARD) | ON | 20,415 | 20,391 | fast | 0 | 2,201 | 4,034 | 36 | 14,068 | – | gemini-3.5-lite (whole) |
| | | OFF | 10,249 | 10,241 | fast | 0 | 2,037 | 5,184 | 41 | 2,926 | – | gemini-3.5-lite |
| 4 | how does a vaccine train… | ON | 2,872 | 1,950 | fast | 0 | 0 | 1,109 | 35 | 1,660 | – | groq (streamed) |
| | | OFF | 3,976 | 3,969 | fast | 0 | 0 | 1,291 | 43 | 2,589 | – | gemini-3.5-lite |
| 5 | what causes inflation | ON | 15,868 | 15,851 | planned | 2,849 | 0 | 67 | 13 | 12,872 | – | gemini-3.8 (whole) |
| | | OFF | 8,268 | 7,167 | planned | 4,388 | 0 | 1,830 | 15 | 1,986 | – | groq |
| 6 | who wrote 1984… | ON | 8,861 | 8,843 | planned | 2,786 | 0 | – | 44 | 5,953 | – | gemini-3.5 (whole) |
| | | OFF | 29,466 | 29,451 | planned | 4,017 | 0 | – | 38 | 25,346 | – | gemini-3.5 (whole) |
| 7 | reverse a list in python (CODE) | ON | 9,133 | 6,913 | fast | 0 | 2,516 | 1,283 | 19 | 5,243 | – | or-dots |
| | | OFF | 9,986 | 6,928 | fast | 0 | 609 | 1,715 | 13 | 7,579 | – | or-dots |
| 8 | **analyze in depth** nuclear vs solar (COMPLEX) | ON | **76,275** | 72,205 | planned | **29,569** | 448 | **20,145** | 936 | 6,490 | – | groq |
| | | OFF | 60,387 | 59,867 | planned | **25,182** | – | – | 0 | 20,540 | 509 | gemini (vision bucket!) |
| 9 | microservices vs monolith (COMPLEX) | ON | 38,314 | 37,963 | planned | 12,822 | – | – | 0 | 16,539 | 333 | gemini-3.5-lite |
| | | OFF | 38,629 | 38,255 | planned | 25,560 | – | – | 0 | 2,450 | 356 | gemini-3.5-lite |
| 10 | search the web: latest Starship news (TOOL) | ON | 15,467 | 15,456 | planned | 8,266 | 0 | – | 2,449 | 2,222 | – | gemini-3.5-lite |
| | | OFF | 19,402 | 19,390 | planned | 10,909 | 0 | 1,222 | 3,618 | 1,409 | – | gemini-3.5-lite |

(ms; `steps`/`synth`/`gate` omitted — `gate` ≤ 304 ms, `synth` 0 everywhere. Every `TURN` line had **no `models=`
segment**: no generative local model ran in either full run.)

Run-to-run spread is large (e.g. #2 10.6 s vs 4.9 s, #6 8.9 s vs 29.5 s) and is explained by **which provider wins
the race and which ones are 429/503 at that moment**, not by the flag — see the controlled probe below.

## The named online hotspots (with numbers)

1. **The planner walks a dead provider chain, sequentially, and often plans twice.** `CloudPicker.planOrder()` online
   = `groq → or-qwen → hf-glm53 → or-deepseek → hf-deepseek-r1 → or-super …`. Live: **groq HTTP 413** (the planner
   prompt is 8–16k tokens; this groq org's `on_demand` TPM cap is 8,000, so groq can *never* take a full planner
   prompt), **or-qwen / or-deepseek 404** (no longer free), **hf-glm53 / hf-deepseek-r1 402** (no credits) — then
   `or-super` answers. Timestamped (OFF #8): dead chain **2.9 s** on the first call (~0.9 s once cooled), then
   `or-super` **7.4 s**, plan rejected → the whole chain again + `or-super` **14.1 s**; the replan (`nextAction`) pays
   the chain again (+1 s) + `or-super` 4.4 s. ⇒ **`plan` = 25–30 s on COMPLEX, 8–11 s on the TOOL goal, 2.8–4.4 s
   on NORMAL.** The roadmap's premise "groq (sub-second) leads planning" does not hold for the planner: groq 413s on
   every planner prompt here.
2. **Bodh debate is pure overhead online: 0 verdicts in 12 debated turns.** Its proposer/critic panels are mostly
   dead keys (`or-deepseek`/`or-minimax27` 404, `hf-glm53`/`hf-deepseek-r1` 402, `gemini-3.1-pro`/`mistral-medium`/
   `or-gemma-flash` 429). It spends **1.1–5.2 s per MEDIUM/HARD turn (20.1 s on ON #8)** and returns null, so the
   single-model answer runs anyway. Sum: ON **28.2 s** of debate across 6 turns, OFF **12.7 s** across 6 — all wasted.
   (No `path=debate:*` LAP in either run.)
3. **Gemini wins the answer race but is not streamed → `ttft = total`.** `askCloudsRaceStream` streams OpenAI-
   compatible providers, but Gemini answers whole (`c.ask`), so when a Gemini model wins (13 of 20 answers) the user
   sees **nothing until the answer is complete** — 6–25 s on NORMAL turns. When groq wins, TTFT is **0.75–1.0 s**
   (`hii` 1,016 ms; vaccine LAP ftt 746 ms). This, not the prompt prefix, is the online first-visible gap.
4. **Keyword routing misfire: text answers routed to the vision bucket.** The `ask` step's goal-hint carries the
   fetched web text; `CloudPicker.IMAGE_WORDS` contains `draw`, which substring-matches **"draw­backs"** →
   `[gemini, gemma4, or-ling-vl, nv-llama-vision, …]` (reproduced deterministically: "…advantages and drawbacks" →
   vision order; same sentence without it → the default `[groq, gemini-3.8, …]`). OFF #8: gemini 503 after **7.7 s**,
   then a fallback race → `answer` 20.5 s.
5. **Nirnay triage** adds 0.3–2.5 s on ambiguous NORMAL turns (escalating 3 of the 6 NORMAL asks to MEDIUM/HARD →
   which then feed the dead debate of #2).
6. **Samiksha verify is cheap because it is effectively off:** 333–509 ms — all its judges (`gemini-3.1-pro`,
   `magistral`, `mistral-medium`) were 429 at the time, so no cross-check happened. A quality gap, not a latency one.

So the online wall on a non-trivial turn is the chain **dead-provider planner (×2) → dead debate → non-streamed
Gemini answer**, exactly the expected `plan`/`debate` shape, plus two causes the structural analysis didn't predict
(groq 413 on planner prompts, Gemini non-streaming). Greetings are fine (~1 s, streamed).

## The standing rule: online = cloud only, no local model in RAM

**Idle online:** private Ollama empty for the whole idle window (30 s + 15 s), `:8000` down (Powertrain lean-online
stayed lazy), capture JVM ≈ 260 MB. **Idle-online local-model RAM = 0 MB.**

**During the two 10-goal runs:** zero `/api/generate` calls, zero `models=` entries → **no generative local model**.
But:

| # | faculty / path | local model | RAM | how found | status |
|---|---|---|---:|---|---|
| V1 | **Embeddings** (`nomic-embed-text`, used by Vichar's semantic layer + Memory/SemanticIndex recall) | nomic-embed-text 137M F16 | **370 MB** | `ollama ps` on :11435 — loaded on the **first non-casual turn** (#2) and kept resident (keep-alive 5 m, refreshed every turn); 29 embed calls/run, cold 306 ms, warm ~30 ms | **FIRED — rule violation** (small, but a local model in RAM while cloud-primary) |
| V2 | **AiPlanner local-action branch** (`isLocalAction`: "find my", "open ", "read ", "list my" …) | qwen2.5:7b | **4.98 GB** | live turn `find my file named budget` under ONLINE: `models=qwen2.5:7b[faculty=planner,cloudPrimary=true,load=2787ms,peval=63500ms,gen=13449ms]` ×2; **plan 93.9 s, turn 111.6 s** — and the reply was only "Ek second sir, main … dhoondhta hoon" (no result) | **FIRED — rule violation** (no `localEnabled()` check on that branch) |
| V3 | **Gyan** cloud-exhausted distil fallback (`Gyan.distill → tryLocalDistill`) | qwen2.5:7b | **5.12 GB** | deterministic repro: router `Brain.ONLINE` (`localEnabled=false`), no cloud answers → `distill` returned from the local 7B in 3.1 s | **reproduced — rule violation** (no `localEnabled()` / cloud-primary guard); didn't fire in the runs only because some distil cloud answered |
| V4 | **AiPlanner online fallback** (`order = [__CLOUDS__, qwen2.5:7b]`) | qwen2.5:7b | ~5 GB | static read: if every `planOrder()` cloud fails, the 7B plans — no `localEnabled()` check | latent (not fired: or-super always answered) |

Guarded correctly (checked): `Route.localAllowed` (answer path + the SIMPLE local hedge), `Bodh.localBodh`,
`Nirnay`, `Samiksha`. Note for AUTO (the product default, not tested here): the SIMPLE hedge runs the local `:8000`
engine first *by design* when it is up — under AUTO a local model in RAM online is intended, under ONLINE it is not.

## A1 online verdict

**(a) TTFT on a repeated-context turn — no measurable gain, because no keyed provider caches here.** Controlled probe
(`Personality.voiceStable` vs the pre-A1 `Personality.voice` on the real 2.1k-token CORE+answer-preamble, 6 questions,
interleaved ON/OFF, one provider at a time):

| provider | cached tokens reported | ON (median) | OFF (median) | note |
|---|---|---:|---:|---|
| groq `gpt-oss-120b` (streamed) | **field absent** (no `prompt_tokens_details`) | TTFT ~650 ms | ~670 ms | prefill of 2.06k tokens is already **~100 ms** (`prompt_time`) — nothing left for a cache to save |
| gemini `3.5-flash-lite` (whole) | **0 / 2,118–2,127** on all 12 calls | 2.04 s | 2.25 s | no implicit-cache hits on this key/size; spread is queueing (one OFF call 13.0 s) |

Also structural: both layouts start with the same persona CORE (~1.65k tokens); A1 only adds the ~0.45k-token
preamble to the cacheable prefix, so even a caching provider would gain little online. The prefix-stability matters
for **Anthropic `cache_control`** (unmeasurable — no key) and for **local KV reuse** (A1's proven −70 % peval).

**(b) NORMAL/COMPLEX quality A/B (live, ON vs OFF, 9 labelled non-greeting asks + `hii`; judged on correctness and the
persona's "mirror his language" rule — every question was in English):**

- Correctness: equal — every answered item was factually right in both (Rayleigh scattering, TCP/UDP handshake/
  reliability, antigen→B/T-cell memory, demand-pull/cost-push, Orwell/1949/Big Brother, `reverse()`/`[::-1]`/
  `reversed()`, nuclear vs solar LCOE/capacity factor, monolith for 5 people).
- Language rule: **ON 8/10 English, OFF 4/10** — OFF answered `hii`, sky-blue, TCP/UDP, vaccine and microservices in
  Hinglish; ON slipped on TCP/UDP and the Starship summary.
- Task completion: OFF #10 failed ("fetched content mein … koi latest news available nahi hai"); ON summarised the
  news. (Probably web-search variance, not the flag.)
- Per item: **ON better 5** (#1, #2, #4, #9, #10), **tie 5** (#3, #5, #6, #7, #8), **ON worse 0**.
- Caveat: one sample per condition, and the winning provider differed on #1/#4/#5/#8 — but the same-provider pairs
  (#2, #9 on gemini-3.5-lite) show the same direction (ON English, OFF Hinglish).

⇒ **Equal-or-better with the cache ON → keep `VYOM_PROMPT_CACHE` default ON for NORMAL/COMPLEX too.** There is no
online TTFT win to claim from it on these providers; its online value is Anthropic-only until a key exists.

## Handed to the next phases (not fixed here — measurement only)

- **A2 (planner):** drop/skip planners that can't take the prompt — groq's 8k-TPM cap 413s every planner prompt;
  `or-qwen`/`or-deepseek` are 404 and `hf-*` are 402 (prune from `planOrder()` or make `ModelHealth` demote
  hard 4xx immediately); find why the first `or-super` plan is rejected (the 2nd full call doubles `plan`).
- **Bodh:** repopulate its panels with live models, or skip the debate when the panel's health is below quorum —
  today it is 1–20 s of guaranteed waste per MEDIUM/HARD turn.
- **A4 (streaming):** stream Gemini (`streamGenerateContent`) so a Gemini win shows tokens early — the online
  first-visible gap is 6–25 s today purely from this.
- **Routing:** `IMAGE_WORDS`/`CloudPicker.order` should match whole words on the user's goal, not substrings of the
  evidence-laden step text (`draw` ⊂ "drawbacks").
- **Rule fixes:** guard V2/V3/V4 with `router.localEnabled()` (V2 also makes a local-action goal take ~112 s online);
  decide whether the embedder (V1, 370 MB) is exempt or moves to a cloud embedding when cloud-primary.
- **Keys:** the bench has rotted — 5 planner slots and most Bodh/Samiksha slots return 404/402/429. An Anthropic key
  (or any paid tier) is the single biggest online quality+latency lever available.

# A1.2 — ONLINE FAST-FAIL: stop paying for the dead/rotted cloud bench (2026-10-09)

> Change: four quality-NEUTRAL fixes that SKIP dead cloud stages — the live provider still answers, only the
> stages that could produce nothing are no longer walked. All behind one reversible flag, `VYOM_ONLINE_FASTFAIL`
> (default ON; `=0/false/no/off` restores the pre-fix behaviour exactly). Measured in the same harness as §A1.1
> (headless `VyomEngine.run`, `Brain.ONLINE`, a streaming sink attached, a **fresh APFS clone** of the workspace
> per run, a private Ollama on `:11999` so the shared server is never touched, keys from the clone's `keys.env` —
> no Anthropic, so groq leads planning). Build = current HEAD with the fix; suite **2415/0**.

## What the flag controls (the four fixes, §A1.1 #1/#2/#6)

1. **Hard-4xx bench.** A 404 (model id gone) / 402 (out of credits) / 401 (bad key) benches that model for a long,
   bounded window (`VYOM_ONLINE_HARDDOWN_MS`, default 600 s) via the same `cooldownUntil` the 429 path uses, so
   `available()` skips it next turns instead of re-walking it every turn. A **413 (payload too big) is NOT a bench**
   — a smaller prompt may still fit — so it records a per-model SIZE CEILING (`tooBigChars`); only a prompt at/over
   that size is skipped.
2. **Planner re-walk cap.** A validation-rejected cloud plan's fix re-ask (`AiPlanner.plan` attempt 2) no longer
   re-walks the whole `planOrder()` chain — it re-asks only the model that produced the plan (`lastCloudWinner`).
   (The §A1.1 "plan rejected → the whole chain again" doubling.)
3. **Bodh skip.** `uuchBodh`/`paramBodh` return null immediately when the proposer panel is all-unavailable
   (`AiRouter.anyAvailable(PROPOSE_ORDER)` false) — both tiers require a first proposal and return null the moment
   it's blank, so a dead panel can only have cost 1–20 s and produced nothing. The single-model answer runs anyway.
4. **Samiksha skip.** `verify`/`faithful` take the cloud cross-check path only when `anyAvailable(JUDGE_ORDER)` —
   a dead judge panel falls through to the LOCAL judge (AUTO) or to UNSURE/no-change (ONLINE pin), instead of a
   pretend-0.4 s "verify".

`anyAvailable` is deliberately the **same predicate the stage's own call path uses** (`available()` = keyed AND not
benched) and does NOT read Prahari's advisory DOWN — `askClouds` ignores Prahari and `askCloudsRace` falls back past
it, so the skip fires iff the call would have found nothing to try. Provably it never skips a model that could have
answered.

## Deterministic proof (off-network, `OnlineFastFailTests`, 26 checks)

404/402/401 bench (available()→false, cooldown > 1 min); a transient 503 does NOT bench; a 413 sets a size ceiling
(not a bench) and only prompts ≥ the ceiling are skipped, a smaller one still goes through, and a smaller 413 lowers
the ceiling while a larger one doesn't loosen it; `anyAvailable` reports a live panel, stays live while one member
survives, goes false only when all are benched, ignores Prahari's advisory DOWN for an available model; and with
`VYOM_ONLINE_FASTFAIL=0` every one of these is a no-op (old behaviour). Full suite **2415/0**.

## Live mechanism firing (every ON run, absent in OFF)

| signal | OFF (BEFORE) | ON (AFTER) |
|---|---|---|
| dead providers benched | **0** | **6** every run: `or-qwen`/`or-deepseek`/`or-minimax27`/`or-ling` (404), `hf-glm53`/`hf-deepseek-r1` (402) — benched once, then skipped for the rest of the run |
| groq 413 size ceiling | not recorded | recorded (`prompts >= ~30–60 k chars`); in one run **2 oversized prompts skipped** with no round-trip |
| debate when panel dead | walks dead proposers 1–20 s → null | `debate=0 ms` (skipped), single model answers |

## Per-stage before/after (ms; BEFORE = OFF, AFTER = ON; the run where the bench was dead so the skips fired)

| # | goal | plan B→A | debate B→A | verify B→A | total B→A | winner B→A |
|---|---|---|---|---|---|---|
| 2 | why is the sky blue | 0→0 | 1360→1365 | –→– | 3193→3023 | groq→groq |
| 3 | TCP vs UDP | 0→0 | **7378→0** | –→– | **10642→3115** | gemini-3.5-lite→gemini-3.5-lite |
| 4 | what causes inflation | 3386→2597 | –→– | –→– | 5936→5147 | gemini-3.5-lite→gemini-3.5-lite |
| 5 | reverse a list (CODE) | **6041→3331** | –→– | –→– | 6053→3353 | or-super→or-super |
| 6 | nuclear vs solar (COMPLEX) | 18130→27443 | –→– | 352→328 | 34450→32813 | gemini-3.5-lite→gemini-3.5-lite |
| 7 | microservices (COMPLEX) | **17294→9171** | **10982→0** | –→3783 | **33399→18182** | groq-instant→groq |
| 8 | Starship (TOOL) | **30881→7984** | –→1981 | –→– | **42439→16565** | gemini-3.5-lite→gemini-3.5-lite |

**COMPLEX plan+debate drop (the headline):** TCP/UDP debate **7.4 s → 0**; microservices plan+debate **28.3 s →
9.2 s**; Starship plan **30.9 s → 8.0 s**. **Quality-neutral:** the live provider that answered is UNCHANGED —
7/8 identical, 1 same family (groq-instant→groq, both the groq fast tier); every answer was factually the same.

## Honest caveat: single live runs carry large provider-timing noise

§A1.1 already documented that run-to-run spread is dominated by **which provider is 429/503 at that moment**, not by
any flag. A second ON run showed this starkly: the nuclear/solar COMPLEX turn took **34 s → 189 s** (its debate ran —
the panel happened to be alive — and a *live-but-slow* proposer stalled `steps` 150 s), while the hard-4xx bench and
the 413 skips still fired identically. This is why the flag's EFFECT is isolated by the deterministic tests and the
per-stage/log evidence above, not by any single turn's wall clock: the fix only ever SKIPS a dead stage — it can
never add latency, and when the panel is alive the debate runs exactly as before.

---

# A1.3 — LEAN planner prompt: fits the offline window AND Groq's 8k TPM (2026-10-09)

> `VYOM_PLANNER_LEAN` (default ON; `=0` restores the full prompt — proven byte-identical to the pre-change build on
> 5 goals). Code: `src/ai/PlannerPrompt.java` + `AiPlanner.buildPrompt`; 25 checks in `PlannerLeanTests`.

## Measure-first (real `AiPlanner.buildPrompt`, this workspace)

The full planner prompt was **53–59k chars = 13,596–15,188 tokens** (qwen2.5 tokenizer): tool catalog 29.7k chars
(112 tools, avg 261 chars/line — 55%), Rules 14.4k (28 general + 32 tool-specific "To X, use Y" lines), per-goal
context 3–9k, examples 1.5k, and a `registeredGuidance` block that repeated every catalog hint (3.8k).
- **Offline:** > 8,192 → Ollama keeps only the last 4,098 tokens, so the 7B planned without its header, directives
  or tool catalog.
- **Online:** Groq `openai/gpt-oss-120b` → **HTTP 413 "Limit 8000, Requested 14,045"** (and 15,454) — the Groq seat
  never planned; the chain fell through to slower providers.

## What the lean prompt is

STABLE block first (identical every goal; registered as the cacheable prefix): header + directives, **every tool as
a one-liner** (name, args, first clause ≤56 chars), every general rule, the chaining examples. Then the per-goal
tail: full description + WHEN hint for the tools the goal points at (rarity-weighted word overlap: rules for a tool
the goal names, rules matching the goal text, top-6 scored tools, plus ask/web.search/web.fetch; ≤4 tool rules),
then the context — date always, recalled notes ≤1,200 chars, conversation ≤2,000 chars keeping its header and the
newest turns — then the goal. The duplicate hint block is dropped (hints stay on the detailed lines). No `num_ctx`
change → **zero RAM cost** (respects the online=cloud / no-offline-bloat rule).

**Size:** 30-goal set average **56.6k → 22k chars**; real tokens **14,823 → 6,024** (NVIDIA count, mean of 30).

## Plan A/B (30 labelled goals; "correct" = the plan uses an accepted tool for the goal's key action)

| arm | model | correct | malformed / invented tool lines | notes |
|---|---|---:|---:|---|
| FULL | NVIDIA nemotron-3-super-120b (same model both arms) | 30/30 | 0 | 14.8k tokens |
| LEAN | NVIDIA nemotron-3-super-120b | 29/30 | 0 | 6.0k tokens; **26/30 tool sequences identical to FULL** |
| FULL | Groq gpt-oss-120b | — | — | **413 on every prompt** (can't run) |
| LEAN | Groq gpt-oss-120b | **30/30** | 0 | **HTTP 200 30/30**, median 5.6k tokens (max 7.2k), **median 1.1 s/plan** |
| FULL (truncated to 4,098) | offline qwen2.5:7b (today's offline planner) | 18/30 | 6 | prose instead of plans, `clip: op=paste`, 2 timeouts |
| LEAN | offline qwen2.5:7b | **26/30** | **0** | 3 transport timeouts at the 240 s probe cap |

Same-model differences (NVIDIA, 4/30): WhatsApp — both drive `ui` (FULL adds a `desktop.see`; scored as LEAN's one
"miss", effectively a tie); resume — LEAN does one spotlight instead of four searches; `code | op=find` — LEAN added a
wrong `path=`; USD→INR — both `fx.rate` (different arithmetic step). An earlier lean cut regressed "remind me…"
(`schedule` instead of `reminders`) and bitcoin (`web.search` instead of `crypto.price`); the selector was fixed
(prefix-aware word matching, rules for a tool the goal names) and both now match FULL exactly.

## The cost, stated: offline plan latency goes UP

Ollama's own timings (no queueing), 6 goals: FULL median **2.2 s** model-time, LEAN median **19.5 s** (max 50 s).
FULL was only fast because every truncated prompt is the same rules tail + a different goal line (a cache hit on
4,097 tokens) — it planned blind. LEAN reuses its 4.1k-token stable block from the KV cache (`cached n_tokens = 4179`
in the server log) but must ingest its per-goal tail (1–3k tokens) at ~60 tok/s on this 7B. So offline: **+~17 s per
plan for correct plans** (26/30 vs 18/30, 0 vs 6 malformed). Online the trade is the other way: Groq goes from
impossible to ~1 s.

---

# A1.4 — Online routing correctness: no local 7B while online (V2–V4) + the "draw" misroute (2026-10-09)

> `VYOM_ONLINE_ROUTING` (default ON; `=0` restores the old routing exactly). Code: `src/ai/OnlineRouting.java`,
> `AiPlanner.plan` (model order), `Gyan.tryLocalDistill`, `CloudPicker.visionGoal`. 27 checks in
> `OnlineRoutingTests` — **16 of them fail on the old routing** (verify-first), the rest pin "offline unchanged".

## What changed

| # | before | after |
|---|---|---|
| V2 | planner local-action branch ("find my…", "open…", "read…") planned on the **local 7B first, even online** | cloud primary → the **cloud planning chain first**; the 7B only as a fallback where local is allowed |
| V4 | online planner fell back to the 7B when every planning cloud failed | that fallback only when `router.localEnabled()` (the Bodh/Nirnay/Samiksha/answer pattern); ONLINE pin → none, the planner ends on its conversational `ask` (cloud) |
| V3 | Gyan (background research) distilled on the 7B when every cloud failed, online | **defers** while the cloud is the brain (empty result → its pacing backs off); only a LOCAL pin may distil locally |
| draw | image words matched as substrings ("draw" ⊂ "drawbacks") → text questions raced the vision models | whole-word match (plus plurals) **and** the goal must carry an actual image (image path/URL, attached image, `data:image/`) |

Offline / LOCAL-pinned behaviour is unchanged (pinned by tests). Under **AUTO** (the default) the change also stops
the local-first planning online; the 7B stays only as AUTO's last-resort fallback, as everywhere else in AUTO.
V1 (`nomic-embed-text`, 370 MB, memory/semantic recall) is small and legitimate — left as is.

## Live "find my file named budget" — online (private Ollama :11435, cloned workspace)

| run | brain | total | plan | local model loaded |
|---|---|---:|---:|---|
| BEFORE (`VYOM_ONLINE_ROUTING=0`) | ONLINE | **102.8 s** | **91.3 s** | `qwen2.5:7b` 5.12 GB (`faculty=planner,cloudPrimary=true,peval=85.7 s`) |
| AFTER | ONLINE | **8.4 s** | **1.2 s** (clouds) | none (only V1 `nomic-embed-text` 0.37 GB) |
| BEFORE (`=0`) | AUTO | 115.8 s | 103.0 s | `qwen2.5:7b` |
| AFTER | AUTO | 31.4 s* | 0 ms (plan cache) | none |

Same result both ways (the same file list). \*The AUTO-after run hit a PlanCache entry from the previous run and spent
30.3 s in `replan` — see below.

## Found while measuring (not changed here)

The agentic **replan** prompt (`AiPlanner.nextAction`) and `recoverStep` still send the FULL tool catalog (~35k chars),
so Groq still 413s on them ("prompts >= 34,952 chars skipped") and replans fall through to slower providers (5–30 s).
The lean prompt (§A1.3) covers `buildPrompt` only — extending it to `nextAction`/`recoverStep` is the next lever.

# A4 — GEMINI STREAMING: first visible output = first token, not whole answer (2026-10-10)

> Change: Gemini now streams through its native SSE endpoint (`…:streamGenerateContent?alt=sse`) and joins the
> streaming race, so a Gemini win shows tokens as they generate instead of a blank screen until the whole answer
> lands. Closes §A1.1 hotspot #3 (the 6–25 s online first-visible gap). Default ON;
> `VYOM_GEMINI_STREAM=0/false/no/off` restores the whole-answer path exactly. Final answer is byte-identical to the
> non-streamed Gemini call (same `contents` body, same `temperature 0`, same `extractGemini` parse — the SSE chunks
> are just that parse applied per `data:` line, concatenated).

## What changed

- `CloudModel.supportsStream()` — `askStream` now streams OpenAI-shaped providers **and** Gemini (via SSE); only
  Anthropic (which answers whole) and `VYOM_GEMINI_STREAM=0` fall back to the whole-answer call. Native structured
  tool-calling still gates on `supportsOpenAiStream()` (OpenAI-only), unchanged.
- `AiRouter.askCloudsRaceStream` / `askCloudsStream` (Bodh's chair) now let a Gemini racer **claim the `onPartial`
  sink** on its first token, exactly like an OpenAI-shaped racer. Same claim-by-CAS rule → no interleaving.
- `Atma.honestStream` — the identity guard now also wraps the LIVE stream on a SELF turn (closing 8e2e9fa's "the
  spoken preview can differ from the guarded final" caveat): it forwards only text up to the last CLOSED clause and
  LATCHES SILENT if a closed clause claims to be human, so an un-guarded human-claim can never be shown or spoken;
  `flushStream` releases the held-back tail when the answer completes. The very same sink object on every other turn
  and under `VYOM_STREAM_SELF_GUARD=0`.

## Measured — live, online, a Gemini-winning turn (the `gemini` seat = gemini-3.6-flash)

Driven through the real `AiRouter.askCloudsRaceStream` path with a first-visible-timestamping sink (the §A1.1 seam),
`gemini` forced to win. `done_ms` is unchanged by the flag (same model, same full answer); the win is **first visible
output**, and the "blank until done" coupling that grows with answer length is broken.

| prompt (answer len) | mode | first_visible_ms | done_ms | gap (done − first) |
|---|---|---:|---:|---:|
| "why is the sky blue" (~580 ch) | BEFORE (`=0`, whole) | **7,169** | 7,174 | 5 ms |
| | AFTER (streamed) | **6,486** | 7,396 | 910 ms |
| TCP handshake vs UDP, ~12 sentences (~2,000 ch) | BEFORE (whole), 3 runs | **11,540 / 10,731 / 11,950** | 11,545 / 10,736 / 11,955 | ~5 ms |
| | AFTER (streamed), 3 runs | **9,020 / 8,915 / 8,764** | 11,582 / 11,886 / 10,076 | **1.3–3.0 s** |

BEFORE, `first_visible == done`: the user sees nothing until the whole answer is complete — the gap scales to the
6–25 s §A1.1 reported on long turns. AFTER, the first token lands **1.3–3.0 s early on a 2,000-char answer** (and
earlier still as answers get longer), at the model's real first-token time. Quality unchanged: the deterministic test
pins the streamed final as **byte-identical** to the whole-answer call.

## Verify-first

`src/test/GeminiStreamTests.java` (29 checks, off-network via `CloudModel.transportForTest`): the SSE chunks parse
and feed `onPartial` as accumulated text; the streamed final == the whole-answer (`:generateContent`) call byte-for-
byte; the first partial is visible while the stream is still open; Gemini participates in `askCloudsRaceStream` and
claims the sink (no interleave); `VYOM_GEMINI_STREAM=0` restores the whole-answer path; and the live identity guard
never lets a human-claim reach the sink on a SELF turn, releases a benign answer in full, and is a no-op elsewhere.
Suite **2525/0**.

---

# A7 — TRACK A RE-BASELINE + SHIP (2026-10-10)

> **Condition A, re-measured with the FULL Track-A stack active** — all flags default ON, all reversible: A1 prefix
> cache (`96c8cba`), online fast-fail (`d2287d4`), lean planner (`f962827`/A1.3), online-routing correctness
> (`f2d62d6`/A1.4), lean re-plan catalog (`750179b`), code-case plan parity (`760c260`), identity guard (`8e2e9fa`),
> Gemini streaming (`a5d64f4`/A4). Measurement + docs only — **no behaviour changed in this phase.** Same safe method
> as §A1.1/§A1.2: build = clean HEAD (`a5d64f4`), suite **2525/0**; headless `VyomEngine.run` pinned `Brain.ONLINE`
> in an **APFS clone** of the workspace (real `brain.txt` stayed `LOCAL` throughout), a streaming sink attached (real
> `ttft`/`first`), a **private Ollama on :11435** only the capture talked to (shared server untouched), keys from the
> clone's `keys.env` (**no Anthropic**, so groq leads and `claude-*` are skipped — the same rotted free bench as
> §A1.1). On **AC**. The §A1.1 "original online baseline" (build `96c8cba`, A1-only, cache ON) is the before.

## Condition A — AFTER (full Track-A stack), the `TURN` lines

| # | goal (class) | total | ttft = first | route | plan | triage | debate | ground | answer | replan | winner | reply correct? |
|---|---|---:|---:|---|---:|---:|---:|---:|---:|---:|---|---|
| 1 | `hii` (SIMPLE) | **1,209** | 1,167 | fast | 0 | – | – | 20 | 1,142 | – | groq (streamed) | ✓ |
| 2 | why is the sky blue (NORMAL) | **4,911** | 4,550 | fast | 0 | 742 | 1,759 | 29 | 1,134 | – | groq (streamed) | ✓ |
| 3 | TCP vs UDP (→HARD) | **4,989** | 2,481 | fast | 0 | 948 | 0 | 37 | 3,942 | – | groq (streamed) | ✓ |
| 4 | how does a vaccine train… | **2,242** | 1,179 | fast | 0 | 0 | 0 | 37 | 2,150 | – | groq (streamed) | ✓ |
| 5 | what causes inflation | **5,975** | 4,770 | planned | 3,599 | 0 | 0 | 22 | 2,291 | – | gemini-3.8 (**streamed**) | ✓ |
| 6 | who wrote 1984 | 24,509 / **11,384**ʳ | 24,393 / 6,549ʳ | planned | 9,478 / 2,089ʳ | 0 | – | 42 | 14,861 / 9,187ʳ | – | gemini (whole) | ✓ |
| 7 | reverse a list in python (CODE) | **8,864** | 8,430 | fast | 0 | 5,251 | 1,976 | 19 | 1,552 | – | gemini (whole) | ✓ |
| 8 | **analyze in depth** nuclear vs solar (COMPLEX) | 65,767 / **156,798**ʳ / **72,829**ʳ | –/37,143ʳ/43,173ʳ | planned | 49,903 / 8,099ʳ / 15,922ʳ | 3,183ʳ | 19,660ʳ | 72ʳ | 125,017ʳ | – | or-super→gemini | run1 **junk** (see below); **both re-runs ✓** |
| 9 | microservices vs monolith (COMPLEX) | **27,522** | 21,288 | planned | 7,133 | 4,112 | 8,606 | 68 | 7,543 | – | gemini (**streamed**) | ✓ |
| 10 | search web: latest Starship (TOOL) | 32,159 / **19,087**ʳ | 29,150 / 18,701ʳ | planned | 5,301 / 8,240ʳ | 0 | – | 2,830 / 3,965ʳ | 18,616 / 1,450ʳ | – | groq / gemini | ✓ |
| 11 | `find my file named budget` (local-action) | **28,292** | – | planned | 1,018 | – | – | – | – | 26,116 | gemini | ✓ (file list) |

(ms; a value marked ʳ is a fresh-clone re-run of that noisy goal. `synth`/`gate`/`steps` omitted — `gate` ≤ 296 ms, `synth`
≤ 100 ms. **No `models=` segment on any turn** = no generative local model ran online, in either run — the
online=cloud rule held.)

## Track-A mechanisms confirmed FIRING live (from `app.log`)

- **Fast-fail hard-4xx bench (A1.2):** **5 dead providers benched 600 s** on their first failure, then skipped for the
  rest of the run — `or-qwen`/`or-deepseek`/`or-minimax27` (404), `hf-glm53`/`hf-deepseek-r1` (402). In §A1.1 these
  were re-walked every planned turn; here each is paid once.
- **413 size-ceiling (A1.2):** `[groq] HTTP 413 - prompts >= 34441 chars skipped for this model` — groq's oversized
  (replan) prompts are now skipped with no round-trip instead of 413-ing every time.
- **Gemini streaming (A4):** Gemini models now appear **inside the streaming race** (`stream-racing 3 clouds: groq,
  gemini-3.8, gemini-3.5-lite`) and a Gemini win streams — turn #5 (gemini-3.8) `ttft 4,770 < total 5,975` and #9
  (gemini) `ttft 21,288 < total 27,522`. In §A1.1 a Gemini win had `ttft = total` (blank until the whole answer
  landed). The deterministic byte-identical proof + the 1.3–3.0 s first-visible gap are in § A4 above.
- **Online routing (A1.4):** `find my file named budget` planned **in the cloud** (`plan 1,018 ms`, no 7B) and the
  `models=` segment is empty — the §A1.1 V2 violation (local 7B, ~5 GB, ~90 s plan) did not recur.

## Ship table — §A1.1 original online baseline → NOW (full Track-A stack)

Everyday/NORMAL turns — the interactive majority — dropped **sharply and consistently**; these are the headline:

| goal (class) | BEFORE total (§A1.1 ON) | NOW total | BEFORE ttft | NOW ttft | what moved |
|---|---:|---:|---:|---:|---|
| `hii` (SIMPLE) | 1,068 | **1,209** | 1,016 | 1,167 | flat (already streamed, ~1 s) |
| why is the sky blue (NORMAL) | 10,565 | **4,911** | 10,547 | 4,550 | **−54%** — fast-fail + a streamed groq win |
| TCP vs UDP (→HARD) | 20,415 | **4,989** | 20,391 | 2,481 | **−76%** — dead debate skipped, streamed |
| vaccine (NORMAL) | 2,872 | **2,242** | 1,950 | 1,179 | −22% |
| what causes inflation (NORMAL) | 15,868 | **5,975** | 15,851 | 4,770 | **−62%** — streamed gemini (was whole) |
| 1984 (NORMAL) | 8,861 | **11,384**ʳ | 8,843 | 6,549ʳ | ttft −26% (total within provider noise) |
| reverse list (CODE) | 9,133 | **8,864** | 6,913 | 8,430 | flat (provider noise) |
| nuclear vs solar (COMPLEX) | 76,275 | 66–157kᵛ | 72,205 | 37–43kᵛ | ttft earlier; total = provider-noise-bound |
| microservices (COMPLEX) | 38,314 | **27,522** | 37,963 | 21,288 | −28%, ttft now streams (was whole) |
| Starship (TOOL) | 15,467 | **19,087**ʳ | 15,456 | 18,701ʳ | within provider noise |
| **`find my file`** (local-action) | **102,800** (§A1.4 before) | **8,400** (§A1.4) / 28,292 (this run) | — | — | **−92%** (V2 fixed); this run's 28 s = the deferred replan-catalog 413 |

ʳ re-run value. ᵛ three runs of the identical COMPLEX goal spanned 66 / 157 / 73 s — **this is the provider-timing
noise §A1.1 and §A1.2 already documented** (which provider wins the stream race and how fast *it* generates), not a
flag effect. **Per the discipline, the Track-A effect is isolated by the deterministic tests + the per-stage/log
evidence above, never by a single COMPLEX wall-clock number.**

## Quality — equal-or-better, with one honest caveat

- **Correctness:** every answered goal was factually correct in the capture **except run-1 #8**, which returned junk
  ("WhatsApp Web…") — and that was **not a Track-A regression and not reproducible**: groq was 429, so `or-super`
  produced a plan with **placeholder-URL steps** (`web.fetch | url=${1}` / `${2}` / `${3}`) whose references
  misbound, so a fetch landed on whatsapp.com. The P10 degraded-answer net caught it honestly ("I got part of this
  done — search web, read page; but I couldn't read page… Want me to retry…"). **Both fresh-clone re-runs of the same
  goal produced correct, substantive nuclear-vs-solar analyses.** No Track-A flag touches step-variable binding — this
  is **pre-existing planner-placeholder fragility surfaced by provider variance** (filed below).
- **The quality-gated flags stay default-ON only where proven:** `VYOM_PROMPT_CACHE` (A1 A/B: offline −70% peval,
  online quality ON ≥ OFF), `VYOM_ONLINE_FASTFAIL` (A1.2: winner byte-identical 7/8, 1 same family — only dead stages
  skipped), `VYOM_PLANNER_LEAN` (A1.3 A/B: 29–30/30 correct, Groq 413→200), `VYOM_ONLINE_ROUTING` (A1.4: 16 verify-
  first tests fail on the old routing), `VYOM_GEMINI_STREAM` (A4: streamed final byte-identical to the whole call).
  Each is reversible to the exact pre-change behaviour.

## What ships, what's deferred

**SHIPPED (Track A complete).** The interactive online path is materially faster at no quality cost: everyday/NORMAL
turns **~10–20 s → ~2–6 s** (sky-blue −54%, TCP/UDP −76%, inflation −62%); the find-my local-action **102 → 8 s**
(§A1.4); a Gemini win now **streams from the first token** instead of blank-waiting the whole answer (§A4); and the
rotted free bench is no longer paid every turn (5 dead providers benched once, groq's oversized prompts skipped).
All eight levers are default-ON and individually reversible; suite **2525/0**.

**DEFERRED — the remaining online ceiling, honestly (physics + a rotted/absent bench):**
1. **Offline generation throughput is physics** — the heavy local tier generates at ~5 tok/s on this M3/16 GB, so any
   substantial offline answer is generation-bound (§A0.1). Not a Track-A target; it is the hardware.
2. **The rotted free bench + the absent Anthropic key are the remaining ONLINE ceiling.** 5 planner/Bodh slots are
   404/402 and most judges 429; **COMPLEX wall-clock is therefore dominated by whichever live-but-slow provider wins
   the race** (the 66/157/73 s spread). An Anthropic key (or any paid tier) is the single biggest remaining
   online latency+quality lever — and it unlocks the A1 `cache_control` TTFT win that is still unmeasured.
3. **Filed, not fixed here (measurement phase):** (a) the agentic **replan still 413s on groq** on a multi-tool goal
   (`prompts >= 34,441 chars skipped`) → `find my file` paid a 26 s replan this run — extending the lean catalog's
   reach on `nextAction`/`recoverStep` is the next lever (A1.4/FIX-A leaned the build prompt; a residual path remains);
   (b) **planner placeholder-URL plans (`${1}/${2}/${3}`) can misbind** on multi-fetch COMPLEX goals (run-1 #8) —
   a plan-robustness fix (validate/resolve step references, or forbid placeholder URLs) for a later phase.

**TRACK A IS COMPLETE.**

---

## Offline heavy-turn memory budget — one big local model at a time (2026-10-12)

**Flag:** `VYOM_OFFLINE_ONE_HEAVY` (default **ON**, reversible — `0/off/false/no` restores the old behaviour).
Only touches the OFFLINE local path; online/cloud routing is never affected.

### Measure-first (M3 / 16 GB, Low Power Mode ON, battery)

A recording proxy (`VYOM_OLLAMA_URL` → logging forwarder) in front of the shared Ollama, a 5 s sampler
(`memory_pressure` / `vm_stat` / `GET /api/ps`), and a headless driver replaying the **exact** offline COMPLEX
turn `AskTool` runs on a LOCAL-pinned brain (Nirnay triage → `Bodh.localBodh` → `Samiksha.verify`). Prompt:
*"Compare B-tree and LSM-tree storage engines for a write-heavy time-series database …"*.

**Which calls stack the 7B under the 30B** (proxy + /api/ps, BEFORE):

| phase | model | proxy dur | resident during |
|---|---|---|---|
| Nirnay triage | `qwen2.5:7b` | 10.1 s | 7B (5.0 G) |
| `localBodh` **proposer** | `qwen2.5:7b` | **149.9 s** | 7B (5.0 G) |
| `localBodh` **chair** | `vyom-think:30b` | 222.9 s | 30B (11.6 G) |
| `Samiksha.verify` | `vyom-think:30b` | 77.9 s | 30B (11.6 G) |

The turn's **working set spans both big models**: the 7B proposer (≈5 GB) is loaded and run for ~150 s and then the
30B chair (≈13.6 GB) loads. The 7B carries a **5 m `keep_alive`**, so at the moment the 30B loads the 7B is still
resident — the stack. On this box Ollama *usually* evicts the 7B first (its fit-estimate), but a **1 s-resolution
handoff probe** showed the real cost: as the 30B loads, **free memory drops to ~14–18 MB** (matching L3's documented
"min free 14 MB") while the just-freed 7B pages and the loading 30B contend. That eviction is **non-deterministic**
(Ollama's fit-estimate race) and is exactly what produced L3's transient 18.5 GB / both-resident sample through the
GUI. Of the ~420 s turn, the 30B's generation runs the whole time at ~6 % free (continuous compression/swap) — that
pressure is the **30B alone on 16 GB** and is inherent (hardware), not the stack.

### Fix

`OllamaModels.oneHeavyBefore(model, cloudPrimary)` at both local-generate choke points (`AiRouter` and `Ai`): before a
**heavy** model (`FastRouter.isOfflineOnly` — the 30B) loads offline, it issues `keep_alive:0` for OUR resident
**small** non-embedding models and lets that unload **complete** before the heavy `generate` request is sent. Pure
decision in `toReleaseForHeavy` (unit-tested, `OneHeavyTests`). **One-directional** — it never evicts a warm heavy to
make room for a small one (L3: a cold heavy reload costs 5–20 s). Embeddings are always kept (semantic recall needs
them offline too); a model someone else loaded is never touched.

### Before / after (same COMPLEX turn)

| metric | BEFORE (flag off) | AFTER (flag on) |
|---|---|---|
| 7B + 30B co-resident samples | 0 (Ollama race) | **0 (deterministic)** |
| handoff | Ollama fit-estimate evicts 7B | explicit `keep_alive:0` unload **completes before** the 30B request (proxy: `qwen2.5:7b … DONE dur=0.0s` immediately before `vyom-think:30b REQ`) |
| embedding during the 7B phase | — | **kept** (`nomic-embed-text` resident alongside the 7B, verified) |
| peak resident model VRAM | 12.0 G | 11.6 G |
| COMPLEX wall-time | ~420 s | ~428 s (noise) |

The **peak is the 30B alone in both** — the fix removes the co-residence *risk* (makes "one heavy at a time" a
guarantee), it does **not** reduce the single-heavy-model pressure (that is the 13 GB model on 16 GB and cannot be).

### Quality gate (no regression)

3 COMPLEX + 3 NORMAL offline prompts, each via the real `localBodh` path, flag **ON vs OFF**: **all six answers
byte-identical** (temperature 0; the fix changes only *when* the small model unloads, never a generate input). The
same B-tree COMPLEX answer was also byte-identical across the unfixed→fixed build. Suite **2791 → 2805 / 0**
(+14 `OneHeavyTests`).

---

## Offline RAM diet (2026-10-12)

Goal: cut local-model RAM and keep offline answers fast, with zero breakage. Three independent changes, each behind
its own flag, proven with numbers + side-by-side answers, and only switched on if every gate passes.

### Method (same for every number below)

* **Real engine, headless**: a driver boots `Powertrain` + `VyomEngine` exactly as the GUI does, on an APFS clone
  of the workspace with `brain.txt = LOCAL` (the user's own `brain.txt` was never touched — sha `f51a416a…` before
  and after). Each run re-clones, so no reflex/knowledge learned in one run leaks into the next.
* A **recording proxy** in front of the shared Ollama (`VYOM_OLLAMA_URL` → proxy → `:11434`) logs every
  generate with Ollama's own load / prompt-eval / eval timings and **mirrors a client disconnect upstream** (so a
  client timeout aborts generation exactly as it does without the proxy). A **5 s sampler** records
  `kern.memorystatus_vm_pressure_level` (1 normal / 2 warn / 4 critical), free %, free MB, compressor, swap, the
  ollama process-tree RSS and `GET /api/ps`.
* Conditions: M3 / 16 GB, **battery, Low Power Mode 0** for every run (Apple Silicon does not throttle on battery
  without Low Power Mode). The user's own Vyom.app (AUTO, online → cloud brain, only `nomic-embed-text` resident)
  was running throughout; it adds background noise equally to every run.
* Each run starts with no chat model resident on the shared server.

### Baseline (before any change)

| turn | wall | what actually ran (proxy) |
|---|---|---|
| `hii` (first, right after boot pre-warm) | 1.47 s | 3B, prompt 2384 tok cached |
| `hii` (warm) | 0.68 s | 3B, 12 tok @ 25 tok/s |
| NORMAL "What is the difference between a process and a thread?" | 0.96 s | **no model** — a cached Pratibha reflex, **in Hindi** (defect B below) |
| COMPLEX "Compare B-tree and LSM-tree … write-heavy time-series database" | **449 s** | 30B planner **aborted at 180.1 s** → 7B re-plan 55 s → 7B triage 2.4 s → 7B proposer 27 s → 30B chair **aborted at 180.2 s** |

COMPLEX memory: peak resident **11.98 G** (30B 11.61 + embed 0.37), pressure 1/2/4 = 26/55/6 samples, max swap
5.9 G, min free 16 MB, **16 samples with two big models co-resident** (7B + the warmer's 3B, defect C).

The answer the user got was the **7B draft** (the 30B chair never finished inside the client's budget), and it was
wrong on the central point: *"B-tree: Offers faster write performance … LSM-tree: Slower writes"*.

### Defects found while measuring (each fixed + tested + committed separately)

| | defect | evidence | fix |
|---|---|---|---|
| A `5dbff9c` | the heavy 30B was abandoned at a fixed 3-min client timeout, seconds before finishing; the turn shipped the 7B draft after ~6 min of wasted 30B compute | proxy: planner `dur=180.1s ABORTED`, chair `dur=180.2s ABORTED`; given time they finish at 193 s / 158 s | `AiRouter.localTimeout`: heavy model → `VYOM_OLLAMA_HEAVY_TIMEOUT_MS` (default **8 min**), every other model keeps 3 min. COMPLEX turn **449 → 401 s** and the shown answer is the 30B chair's (correct) verdict. +6 `HeavyTimeoutTests` |
| B `36c44c2` | Pratibha replayed a **Devanagari** answer for an **English** question (instant, no model) — breaks "never switch his script" | baseline NORMAL turn, 97 ms | `Pratibha.switchesScript`: recall ignores / learn never settles an answer whose letters are mostly Devanagari (reflex keys are always Latin). +8 `PratibhaScriptTests` |
| C `b0999a0` | the 3-min fast-tier warmer re-loaded the 3B (3.75 G) mid-COMPLEX turn, right after one-heavy released it — next to the 7B, and queued behind the 30B chair | proxy: `vyom-fast-trained:3b keep_alive=5m` at 191 s / 391 s / 495 s; sampler: 7B+3B co-resident | `Powertrain.holdWarm`: under `VYOM_OFFLINE_ONE_HEAVY` the tick holds while a turn is in flight or a heavy is resident. Co-resident big-model samples **16 → 0**. +9 checks in `OneHeavyTests` |

Honest note on A: the 30B's answers are correct but **terse** (50–115 tokens) — `vyom-think:30b` carries the
planning-engine system prompt (+ `/no_think`) from `models/vyom-think-30b.Modelfile`, so as a chair it writes short
verdicts. That is the model's own persona, unchanged here; worth a separate look (a chat-persona variant of the 30B).
Also: under this machine's pressure the 30B planner once took **432 s** (prefill ~16 tok/s) — inside the 8-min
budget, but not by much.

### Change 1 — one heavy model per debated turn (`VYOM_LOCAL_DEBATE_ONE_HEAVY`) — **OFF (failed gates)**

When the debate's chair is the 30B, the 30B also drafts, and Nirnay's offline triage uses an already-resident model,
so a COMPLEX turn never loads the 7B. A/B on the same build (A+B+C applied), flag 0 vs 1:

| | OFF | ON |
|---|---|---|
| peak resident | 11.98 G (30B alone) | 11.98 G (30B alone) — **no change** |
| big-model loads | 14 in 6 turns (7B ↔ 30B evict each other; chair reload 19.7–21.5 s) | 30B only (chair reload 0.2 s) |
| proposal step | 7B: 94 s (466 tok @ 5.9 tok/s) | 30B: **298 s** (376 tok @ **1.5 tok/s**) |
| triage | 7B 7 s | 30B 40 s |
| COMPLEX B-tree | 706 s | **803 s** |
| COMPLEX WAL | 244 s | **336 s** |
| pressure 1/2/4 | 21 % / 72 % / 7.6 % of samples | 3.6 % / 90 % / 5.9 % |

Under this pressure the 30B's decode is 2–5× slower than the 7B's, so moving the ~400-token draft onto it costs
far more than the avoided reload saves. **Peak GB not down + wall time worse ⇒ default stays OFF.** Quality was at
least as good with ON (B-tree: ON says LSM has *lower* write amplification and names the trade-off precisely; OFF
had it backwards) — so this is a real quality-vs-speed trade-off, left as opt-in. The ON run was stopped after 2 of
6 prompts (battery 15 %); the speed verdict was already unambiguous at every stage.
Flag 0 is byte-identical to the old path (models, prompts, order) — `LocalDebateOneHeavyTests` (+37).

### Change 2 — lighter fast brain (`VYOM_FAST_OLLAMA_MODEL=vyom-fast-trained:3b-q4`) — **opt-in**

New tag `vyom-fast-trained:3b-q4` built with `ollama create -q q4_K_M` from the bf16 fused fine-tune
(`models/train/fused` — the same source the Q8 was built from; no download, nothing overwritten). Template, system
prompt and parameters are byte-identical to the Q8 (`ollama show --modelfile` diff). Code: the setting used to steer
only the warmer; it now also leads the SIMPLE answer roster (`Ai.simpleRoster`, unset = old list, `FastModelSettingTests`).
Measured on the production casual prompt (temperature 0, num_ctx 8192, num_predict 384), one model resident at a time:

| | Q8_0 | Q4_K_M |
|---|---|---|
| disk | 3.3 GB | 1.9 GB |
| resident | 3.75 GB | **2.39 GB** |
| decode (median, 15 prompts) | 9.6 tok/s | **16.5 tok/s** |
| warm `hii` | 1.42 s | 1.23 s |
| cold load | 2.7 s | 1.2 s |

Quality (10 casual + 5 NORMAL, side by side): casual roughly equal — Q4 fixes Q8's "good morning → *Goodnight*",
both answer Hinglish "kya chal raha hai" in English (an existing 3B drift) and both tell weak jokes; "sir" persona in
both. NORMAL: **one Q4 factual error** — "How many minutes are in a day?" → *60,480* (Q8: 1440). RAM/speed pass,
correctness is not clearly "at least as good" ⇒ **stays opt-in**; making it the default is the user's call.

### Change 3 — 8-bit KV cache (`VYOM_OLLAMA_KV_Q8`) — **ON for an Ollama Vyom starts**

Private instance `OLLAMA_HOST=127.0.0.1:11500` (same models dir), production options. Ollama 0.32.5 **already
auto-enables flash attention** (`--flash-attn auto` → "Flash Attention enabled"), so the lever is the KV type:

| | default (FA auto, KV f16) | FA + KV q8_0 |
|---|---|---|
| 30B KV @ 8192 | 768 MiB | **408 MiB** |
| 30B resident (`/api/ps`) | 14.27 GB (2.66 GB on CPU) | **13.92 GB** |
| 30B decode | 2.75 / 2.03 tok/s | 3.80 / 2.97 tok/s |
| 3B KV / resident | 288 MiB / 3.75 GB | 153 MiB / 3.62 GB |
| 3B decode | 7.2 / 8.2 tok/s | 12.9 / 6.6 tok/s (mixed; single samples) |
| answers, temperature 0 | — | 3 / 4 byte-identical, 1 adds one equivalent phrase |

`OllamaManager.serverEnv` applies it **only** to a server Vyom itself launches (`OllamaKvQ8Tests`; flag off = the old
two-key env exactly). The user's Ollama is started externally, so it is unchanged. To enable it there:

1. Quit the running server (the terminal running `ollama serve`, or `brew services stop ollama` if you use brew services).
2. Start it with the two variables:
   `OLLAMA_FLASH_ATTENTION=1 OLLAMA_KV_CACHE_TYPE=q8_0 ollama serve`
   (brew services: `launchctl setenv OLLAMA_FLASH_ATTENTION 1; launchctl setenv OLLAMA_KV_CACHE_TYPE q8_0`, then
   `brew services start ollama`).
3. Check: load any model, then `grep "llama_kv_cache: size" ~/.ollama/logs/server.log` (or the serve terminal) should
   say `K (q8_0)`. Undo = start it again without the two variables.

### Summary

| change | RAM before → after | speed before → after | quality | shipped |
|---|---|---|---|---|
| A heavy timeout fix | — | COMPLEX 449 → 401 s; 30B work no longer discarded | 7B draft (wrong) → 30B verdict (correct, terse) | **ON** |
| B reflex script fix | — | — | no Hindi replies to English questions | **ON** |
| C warmer hold | big-model co-resident samples 16 → 0 | — | — | **ON** (`VYOM_OFFLINE_ONE_HEAVY`) |
| 1 one-heavy debate | peak 11.98 → 11.98 G | B-tree 706 → 803 s, WAL 244 → 336 s | ON ≥ OFF | **OFF** (failed gates) |
| 2 Q4 fast brain | 3.75 → 2.39 GB | 9.6 → 16.5 tok/s, warm hii 1.42 → 1.23 s | casual ≈, NORMAL 1 error | **opt-in** |
| 3 KV q8 | 30B 14.27 → 13.92 GB, 3B 3.75 → 3.62 GB | 30B decode ↑, 3B mixed | equivalent | **ON** (Vyom-started ollama only) |

Rollback (one line each): A `VYOM_OLLAMA_HEAVY_TIMEOUT_MS=180000` · B `git revert 36c44c2` · C `VYOM_OFFLINE_ONE_HEAVY=0`
(also turns off the older one-heavy unload) · 1 already off (`VYOM_LOCAL_DEBATE_ONE_HEAVY=0`) · 2 unset
`VYOM_FAST_OLLAMA_MODEL` (and `ollama rm vyom-fast-trained:3b-q4` to drop the tag) · 3 `VYOM_OLLAMA_KV_Q8=0`.
Suite 2827 → 2899 / 0.

### Final verification
* Official build + full suite: **2899 / 0** (also the `./package.sh` gate).
* Flag-off byte-identity: tested per change (`LocalDebateOneHeavyTests`, `FastModelSettingTests`, `OllamaKvQ8Tests`,
  `OneHeavyTests`).
* Online smoke (AUTO + internet, real engine): 2 casual turns answered by the cloud, **zero** Ollama generate calls,
  only `nomic-embed-text` resident.
* `./package.sh` builds and installs `/Applications/Vyom.app`; the installed app **boots clean** (8-step boot.log,
  no new faults, no `hs_err`) and **quits clean** (graceful quit → exited in ~3 s, `app.alive` deleted, kokoro reaped;
  a whisper-cli transcription in flight at quit finished on its own within seconds).
* User state: `brain.txt` unchanged, models list unchanged except the new `vyom-fast-trained:3b-q4` tag, the user's
  `ollama serve` never restarted or reconfigured.
* **Offline smoke on the final build** (`f666c3c`, shipped defaults, LOCAL brain, 35 W MagSafe): **pass** — `hii` 1.4 s
  ("Hi sir, kya chal raha hai?"); NORMAL "process vs thread" 116 s (7B triage → 7B draft → 30B chair; correct, English,
  no Hindi reflex replay); COMPLEX B-tree/LSM 460 s (30B planner 191 s — past the old 180 s cut-off, completed — →
  7B draft → 30B chair 179 s; recommends LSM for write-heavy). 0 aborts, faults.log unchanged (29 → 29), no
  exceptions/`hs_err`, 0 samples with two big models co-resident, peak resident 11.98 G (the 30B alone).
  Run against a fresh **private** `ollama serve` on :11500 (same models, default env): the user's long-running server
  (up 4+ days, through a dead-battery deep sleep) was found **degraded** — the same 3B prompt ran at 66 tok/s prefill /
  4–5 tok/s decode on it vs 443 / 24.7 on a fresh instance (all 37 layers on Metal) on the same power — so a restart
  of it is the user's call. (An earlier attempt on a 20 W / 8 W charger at 3–4 % battery was throttled and discarded.)

## Chat-persona chair for the offline answer roles (`VYOM_LOCAL_CHAIR_MODEL`, 2026-10-12) — **opt-in**

Follow-up to the "Honest note on A" above. `vyom-think:30b` is the planner AND the answer-producing chair of the offline
debate (`Bodh.localBodh`) AND the offline Samiksha judge, but its Modelfile is the planning engine: "emit ONLY steps
that use a tool" + 8 tool-plan few-shots. The chair prompt already carries the full `Personality.CORE`, so the model
was told two contradictory things.

**What was built** (`95f0dc6`)
* New tag `vyom-think:30b-chat` (`models/vyom-think-30b-chat.Modelfile`, also in `models/build.sh`): `FROM` the same
  `hf.co/unsloth/Qwen3-30B-A3B-GGUF:Q3_K_S`, so the **same weights blob** (`sha256-e0019fd8…`). Blobs dir 31 G before
  and after. Vyom's chat persona (after `models/train/Modelfile.trained`), no few-shots, same sampling/`num_ctx`.
  Nothing existing was re-tagged; `vyom-think:30b` is still `7571b3158169`.
* Thinking off: Ollama 0.32.5 renders this GGUF with its **embedded** Qwen3 chat template ("template selection …
  selected=gguf_chat_template") and ignores a Modelfile `TEMPLATE`, so a prefilled empty `<think></think>` did nothing.
  (Measured: the model wrote a 226-token monologue.) The off switch is Qwen3's `/no_think` in SYSTEM, the same one the
  planner tag uses. It leaves an empty `<think></think>` that `AiRouter.stripThink` removes. The request is unchanged.
* `VYOM_LOCAL_CHAIR_MODEL` (unset = `vyom-think:30b`): Bodh's chair (and its one-heavy draft) and Samiksha's local
  judge. The planner (`OnlineRouting.plannerOrder`) and Nirnay's triage heavy stay on `vyom-think:30b`.
* **Two tags, one runner.** Ollama keys a loaded runner by weights blob. With `vyom-think:30b` loaded, a
  `vyom-think:30b-chat` call loads in **0.2 s** on the same runner, and `/api/ps` keeps listing only the first tag's
  name. So the two tags can never double-load, but a name-only residency check misses the chat tag. Bodh's one-heavy
  path would then have loaded the 7B next to a resident 30B. Fixed at the root: residency (`isResidentShared`,
  `triageModelFor`) and the one-heavy hand-off (`toReleaseForHeavy`) compare weights blobs (`/api/show` → `FROM …sha256-…`,
  cached). A same-blob heavy is kept (releasing it would force a ~20 s reload). OUR heavy on *different* weights is
  released before another heavy loads. Lookups only happen for OUR heavy under a different name, so the default path
  makes **zero** new HTTP calls.
* `LocalChairModelTests` (+63): the flag off is byte-identical (models, prompts and order for Bodh, the one-heavy debate,
  Samiksha verify/faithful; zero `/api/show` over a fake Ollama). Plus the chat tag gets every heavy rule (offline-only,
  30 s keep_alive, 8 min timeout, releases the 7B first), the shared-runner hand-off/residency over HTTP, and no 7B
  stacked on a shared runner. Suite **2899 → 2962 / 0**.

**Method.** Same headless `Drive` + recording proxy + 5 s sampler as above, on an APFS clone of the workspace
(`brain.txt = LOCAL`; the user's `brain.txt` was never touched, sha `dad1c6a8…` before and after). Run against a fresh
**private** `ollama serve` on :11500 (the user's :11434 was never restarted or reconfigured). 35 W charger on AC, Low
Power Mode 0, Vyom.app not running, nothing resident at each run's start. ABBA order (OFF-NORMAL, ON-NORMAL,
ON-COMPLEX, OFF-COMPLEX) against thermal drift. The 7B drafts are deterministic, so **all 6 chair prompts were
byte-identical between OFF and ON** (checked from the proxy bodies). The model is the only variable, which makes this a
controlled chair A/B.

| question (router tier) | old chair `vyom-think:30b` | new chair `vyom-think:30b-chat` | |
|---|---|---|---|
| What causes the seasons on Earth? (NORMAL) | 117 tok, correct (tilt; distance minor) | 118 tok, same content | = |
| What is a deadlock and how can it be avoided? (NORMAL) | 76 tok, two vague strategies | 168 tok, the four Coffman conditions to break + Banker's algorithm + request-all-upfront | **new** |
| What is the CAP theorem? (NORMAL) | 53 tok, "only two of three" (the oversimplification) | 115 tok, defines C/A/P; "must choose between C and A **when partitions occur**" | **new** |
| B-tree vs LSM, write-heavy TSDB (COMPLEX) | 123 tok, LSM; B-tree higher write amplification (correct) | 149 tok, same verdict + a trade-offs section | new (structure) |
| TCP congestion control on loss (COMPLEX) | 398 tok, restates the 7B draft: CA "+1 per ACK" ✗, ssthresh = cwnd ✗ | 254 tok, timeout vs 3 dup-ACKs ✓, CA +1/RTT ✓, slow start "doubles each ACK" ✗, ssthresh = cwnd ✗ | = (one growth-rule slip each; both keep the draft's ssthresh error) |
| WAL crash recovery + trade-offs (COMPLEX) | 80 tok | 77 tok, near-identical (both fix the draft's "replays uncommitted") | = |

Correctness: **no regressions** (TCP is a different slip on each side). Depth/structure: new ≥ old on 6/6, better on 3.
"sir": **0/6 on both** (the chat tag doesn't add it). "Certainly." opener on TCP on both.

| | OFF | ON |
|---|---|---|
| chair calls, sum of 6 | 1044 s | 1017 s |
| chair prompt tokens | — | **−303 each** (no planner few-shots) |
| chair output tokens, sum | 847 | 881 |
| turn wall NORMAL | 267 / 241 / 171 s | 393 / 247 / 196 s ¹ |
| turn wall COMPLEX | 672 / 599 / 146 s | 652 / 708 / 171 s ² |
| peak resident | 11.61 / 11.98 G | 11.61 / 11.98 G |
| samples with two heavies, or 7B + 30B | 0 | 0 |
| pressure 1/2/4 (COMPLEX) | 62 / 201 / 7 | 66 / 210 / 7 |
| aborts / exceptions | 0 / 0 | 0 / 0 |

¹ the seasons turn's 7B triage (same model, same prompt) took 100 s vs 34 s; that's not the chair. ² the TCP planner
(`vyom-think:30b` in both runs, same 6504-token prompt) took 417 vs 272 s. Again not the chair, and it's machine noise.
Live proof of the shared runner: in the ON run that planner call loaded in **0.3 s** right after the chat chair, and
`/api/ps` listed it as `vyom-think:30b-chat` while it ran. Separately, at the start of the ON-NORMAL run Ollama kept the
first call's 3B resident next to the 7B triage/draft (~9 G, ~3 min); in the OFF run it evicted it. Both runs made the
same calls before any heavy; it's Ollama's own eviction under different free memory, independent of this flag.
One-heavy released both before the chair loaded.

**Samiksha judge** (6 `judgePrompt`s, correct and planted-wrong answers, temperature 0, both tags): **identical
verdicts 6/6**, every reply a single `AGREE` / `DISAGREE …` line `parseVerdict` reads, and no `<think>` leak. Both
catch the seasons, B-tree and Austen errors; both **miss** "60,480 minutes in a day" (a weakness of the weights).
Judge latency is equal.

**Verdict: every gate passes** (correctness ≥, depth/structure better, time ≈, RAM identical, no co-residence). Per the
standing rule it stays **opt-in**. Making it the default (`DEFAULT_LOCAL_CHAIR`) is the user's call. To use it: set
`VYOM_LOCAL_CHAIR_MODEL=vyom-think:30b-chat` (env or `keys.env`). Rollback: unset it. To drop the tag:
`ollama rm vyom-think:30b-chat` (the weights stay, since they're shared with `vyom-think:30b`).
Not changed (out of scope, worth a look): the offline **single-model** COMPLEX answer (`Ai.localFor` COMPLEX, used when
the debate doesn't run) is still `vyom-think:30b` with the planner persona.
