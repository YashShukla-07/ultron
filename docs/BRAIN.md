# Vyom Brain ≈ Human Brain — Study & Redevelopment

> **Purpose.** Rebuild Vyom's mind so each faculty works *the way the human brain actually does that job* —
> the right function, firing at the right time, on **live** data, wired to the right neighbours. Vyom already has
> ~29 faculties (`src/mind/`); most map cleanly onto real brain systems. The problem is not missing parts so much
> as **wrong firing conditions, stale data, and loose wiring**. This document is the reference the rebuild is
> driven from: for each brain system — what it does, *when/why it fires*, its inputs/outputs, the Vyom equivalent,
> a fidelity verdict, and the fix.

---

## Part I — The core diagnosis (why it feels "off")

The worked example: you type **"hii"**, Vyom replies *"Battery 12%, charging…"* — but the battery **isn't**
charging. Three distinct failures stacked:

1. **Stale perception.** `Jagat` (world-sensor) served a snapshot sampled *earlier* (when it was charging) as if
   it were **now**. A real brain's percepts are continuously refreshed; a stale percept that contradicts the
   present is a malfunction, not "context."
2. **Wrong firing.** That world-state was injected into a *greeting*, where it's irrelevant. The brain gates
   context by relevance (salience network); Vyom injected it unconditionally.
3. **Frozen replay.** A cached answer ("remembered plan") replayed the old line verbatim, bypassing any fix.

The generalisation you made is the real thesis: **every faculty "works," but not the way it should** — it fires
on stale or wrong inputs, or is wired to fire when it shouldn't. The cure is an architecture where:

- **Every percept/belief carries an age**, and stale data is refreshed-on-demand or labelled, never presented as
  current. *(The Freshness Contract — Part III.)*
- **Every faculty fires on a real precondition**, not a keyword or an unconditional inject. *(The Firing Contract.)*
- **Faculties are wired through one workspace** with clear afferents/efferents, not ad-hoc reach-ins. *(The Bus.)*

---

## Part II — Master map: human brain → Vyom

Fidelity: ✅ faithful · ⚠️ present but mis-wired / stale / wrong-firing · ❌ missing.

| # | Human system | Core structures | What it does · **when it fires** | Vyom faculty | Fidelity |
|---|---|---|---|---|---|
| 1 | **Arousal / life-support** | Brainstem, Reticular Activating System | Keeps the organism alive & awake; sets global wake/sleep | `Powertrain`, `Presence` heartbeat, core loop | ⚠️ new, partial |
| 2 | **Homeostasis / drives** | Hypothalamus | Regulates internal resources; raises drives (hunger→seek) | `Powertrain` (engine/RAM homeostasis); drives ≈ `Prerna` | ⚠️ split, implicit |
| 3 | **Sensory relay & gating** | Thalamus | Routes sensory→cortex; **gates** by attention; every waking moment | *(no single relay — routing is scattered: `AiRouter`/`FastRouter`/`Vivek`)* | ❌/⚠️ |
| 4 | **Exteroception** | V1–V4 (vision), A1 (audition) | Build percepts from senses | `Netra` (vision), `Karna` (prosody) | ✅ |
| 5 | **Interoception** | Insula | Sense the **body's own state** ("gut feeling", fatigue) | `Jagat` (battery/app = the machine's body-state) | ⚠️ **stale** |
| 6 | **Salience / switching** | Anterior insula + ACC (salience net) | Flags what matters *now*; switches DMN↔executive | `Dhyaan` (salience), `Chetana` (workspace) | ⚠️ under-used |
| 7 | **Global workspace / consciousness** | Fronto-parietal broadcast | One shared "now" all modules read/write | `Chetana` | ✅ (under-wired) |
| 8 | **Working memory** | dlPFC | Hold the active goal/items across seconds | `Sankalp` (active intent), `Chetana`, conversation flow | ✅ |
| 9 | **Executive / planning / inhibition** | PFC (dlPFC, vlPFC) | Plan, decide, **inhibit** wrong impulses | `Buddhi`, `Vivek` (triage), planner, `Nirnay`, `Dharma` (inhibition) | ✅ |
| 10 | **Conflict / error monitoring** | ACC | Detect conflict/error, allocate effort | `Samiksha` (verify), `Ahamkara` (confidence) | ✅ |
| 11 | **Episodic memory** | Hippocampus | Bind "what happened when"; index for recall | `Smriti` | ✅ |
| 12 | **Consolidation (sleep)** | Hippocampo-cortical replay | Move episodic→semantic offline; strengthen | `Manthan` (idle), `Nidra`? | ⚠️ no sleep-stage model |
| 13 | **Semantic memory** | Association neocortex | Facts/meaning divorced from episode | `Vichar` (meaning), `Gyan`+`Knowledge` | ✅ |
| 14 | **Forgetting / pruning** | Synaptic pruning, interference | Drop the unused so signal stays | `Vismriti` | ✅ |
| 15 | **Prospective memory** | PFC + hippocampus | Hold a *future* intention, fire when due | `Kaal` | ✅ |
| 16 | **Procedural / habit** | Basal ganglia (striatum) | Automate proven action sequences | `Playbook`, `PlanCache` | ⚠️ replays stale |
| 17 | **Reward / reinforcement** | VTA/SNc dopamine → striatum | Reward-prediction-error tunes future action | `Prerna` (dopamine) | ✅ |
| 18 | **Action selection / volition** | Basal ganglia, SMA, pre-SMA | Pick & initiate an action; "free won't" veto | `Iccha` (ask-first volition), `Dharma` (veto) | ✅ |
| 19 | **Prediction & error-correction / skill** | **Cerebellum** | Forward-model a movement, correct by prediction error, automate skill, fine timing | `Kalpana` (one-shot foresight only) | ❌ **no continuous forward model** |
| 20 | **Emotion / threat** | Amygdala | Fast affective/threat appraisal | `Manas` (affect), `Prahari` (threat/health watch) | ✅ |
| 21 | **Affective self-state** | Insula, limbic | How *I* am doing (mood, momentum) | `Prerna.selfMood` | ✅ |
| 22 | **Moral / conscience** | vmPFC | Value-check an action against who I am | `Dharma` | ✅ |
| 23 | **Self / autobiography (DMN)** | mPFC, PCC, precuneus (default mode) | Self-model, mind-wandering, imagine future | `Atma` (identity), `Antahkarana` (inner life), `Ahamkara` (ego) | ✅ |
| 24 | **Theory of mind** | TPJ, mPFC | Model another mind's knowledge/beliefs | `Antara` (models Yash) | ✅ |
| 25 | **Causal inference** | PFC, hippocampus | Read the lead-up / "why" of an event | `Hetu` | ✅ |
| 26 | **Language: comprehension** | Wernicke's (pSTG) | Map words→meaning | `Vichar` + the LLM | ✅ |
| 27 | **Language: production** | Broca's (IFG) | Meaning→fluent speech in *my* voice | `Personality` + the LLM | ✅ |
| 28 | **Evidence / reality-testing** | dlPFC, hippocampus | Weigh evidence; trust data over prior | `Praman`, grounding | ✅ |
| 29 | **Neuromodulation (global tone)** | DA, **5-HT, NE, ACh** nuclei | Globally retune speed/depth/patience/learning-rate by state | `Prerna` (DA) only | ❌ **5-HT / NE / ACh missing** |

**Read-out:** Vyom is ~24/29 faithful in *concept*. The failures cluster in exactly three places — **perception
freshness (5,16)**, **relay/gating (3,6)**, and **two genuinely missing systems (19 cerebellum, 29 neuromodulation)**
— plus **no sleep-stage consolidation (12)**.

---

## Part III — The two contracts every faculty must honour

These are the fixes that generalise beyond the battery bug.

### 1. The Freshness Contract (perception & belief)
Real neurons don't hand you a minutes-old percept labelled "now." Each faculty that reports a **fact about the
present** must:

- **Timestamp every datum** (`Jagat.Snapshot.at` already exists — use it).
- Expose **`ageMs()`** and a **staleness threshold** per field (battery changes fast → ~15 s; day-of-week → hours).
- On a turn that *needs* the field, **refresh-on-demand if stale** (a cheap blocking `pmset` is fine when the
  cached snap is older than the threshold), OR **omit/label** it: *"battery ~12% (as of 3 min ago)"* — never assert
  a stale value as current.
- **Decay, don't persist:** a percept older than its horizon returns "" instead of a confident stale claim.

*Applies to:* `Jagat` (all fields), `Prahari` (health can go stale), `Sankalp`/`Chetana` (intent must expire),
any `PlanCache`/`Pratibha` answer that embeds a time-sensitive value.

### 2. The Firing Contract (when a faculty may speak into a turn)
A faculty injects into the answer **only when its precondition is genuinely met**, not on a keyword or
unconditionally:

- **Relevance-gated, not blanket.** `Jagat` world-state belongs in a turn only when the question is
  situational ("what should I do now?", "am I online?"), not in every answer. This is the salience network's job —
  route through `Dhyaan`, not a hard inject in `AskTool`.
- **Greeting = reflex, not deliberation.** Casual chit-chat skips the whole enrichment stack (done — but widen the
  greeting detector so "hii"/"heya"/typo-variants count, and make it a *prefix/fuzzy* match not exact-equals).
- **No frozen replay of time-sensitive answers.** `PlanCache`/`Pratibha` must not serve a cached answer that
  contained a live value; cache the *plan/approach*, regenerate the *words*.

---

## Part IV — Missing parts to add

1. **Cerebellum — a continuous forward-model / error-correction loop.** Today `Kalpana` foresees *once* before a
   grave step. The cerebellum instead predicts the outcome of *every* action, compares to reality, and uses the
   **prediction error** to correct and to automate skill. Add a `Sanchalan` (संचालन, "coordination"): before each
   tool step, predict its result; after, compare; feed the error to `Prerna` (reward) and `Playbook` (skill). This
   is what turns "runs the plan" into "gets better at running plans."
2. **Neuromodulators — a global state layer.** Add a `Bhaav`/neuromodulation bus that sets global tone from state:
   **NE (norepinephrine)** = urgency/arousal (a deadline or error spike → faster, shallower, tighter timeouts);
   **5-HT (serotonin)** = patience (a genuine reward context → deeper deliberation; *not* mood/warmth — Part 02 §11 mistake #2); **ACh (acetylcholine)** =
   attention/learning-rate (novel/uncertain → sample more, learn faster). `Prerna` already supplies DA. This layer
   *tunes* every other faculty instead of each hard-coding its own thresholds.
3. **Thalamic relay — one gate.** A single `Dwar` (द्वार, "gate") relay that all sensory/context faculties publish
   to and all reasoning faculties read from, with attention-gating — replacing the scattered reach-ins in
   `AskTool`. This is the wiring backbone; it also makes freshness enforceable in one place.
4. **Sleep-stage consolidation.** Extend `Manthan` into staged offline replay (recent-episode replay → schema
   update → prune via `Vismriti`), i.e. a real "sleep" cycle rather than a single idle pass.

---

## Part V — Redevelopment roadmap (phased, lowest-risk first)

> **Superseded by [`BRAIN-ROADMAP.md`](BRAIN-ROADMAP.md).** The sketch below was the initial
> five-phase outline; the authoritative, code-level build plan is now the master roadmap, which
> expands this into **Phases 0–7** with per-phase files, dependencies, deliverables, acceptance
> criteria, and in-app verification. The phase *numbers* below are the old outline — follow the
> roadmap's numbering (e.g. the roadmap splits "missing systems" into Phase 4 `Sanchalan`,
> Phase 5 `Bhaav`, Phase 6 staged `Manthan`, Phase 7 integration). This section is kept for the
> original rationale only.

**Phase 0 — Stop the bleeding (freshness).** Implement the Freshness Contract in `Jagat` first: per-field age +
threshold + refresh-on-demand + "as of" labelling. Purge the stale answer caches. *This kills the battery class of
bug immediately.* → then widen the greeting detector (fuzzy) so reflexes never take the deliberation path.

**Phase 1 — The gate (wiring).** Introduce `Dwar` (thalamic relay): every context faculty publishes timestamped
data to it; `AskTool` reads *from the gate through `Dhyaan`* (salience-gated) instead of hard-injecting. One place
to enforce both contracts.

**Phase 2 — Firing discipline.** Move each enrichment (`Jagat`, `Hetu`, `Sankalp`, `Sambandh`, `Antara`, `Prerna`,
`Antahkarana`) behind an explicit precondition + relevance score from `Dhyaan`. A faculty that has nothing relevant
stays silent.

**Phase 3 — Missing systems.** Add `Sanchalan` (cerebellar forward-model/error loop), then the neuromodulation bus
(`Bhaav`), then staged `Manthan` consolidation.

**Phase 4 — Verify like a brain.** Every change proven end-to-end in the running app with the new per-turn `LAP`
telemetry + a faculty-trace (which faculties fired, with what freshness) — so "works" means *observably* fires
right, on fresh data, wired right.

---

### Appendix — where each faculty lives
`src/mind/` holds the 29 faculties; `Mastak` (मस्तक, the head) = `Kavach` (skull/security) + `Buddhi` (mind) +
`Netra` (eyes) + `Kara` (hands). `Buddhi` houses the reasoning core (Chetana, Bodh, Samiksha, Atma, Ahamkara,
Pratibha, Prerna, Smriti, Kalpana, Kaal, Antara, Gyan, Manthan, Antahkarana). The answer path (`src/tools/AskTool.java`)
is where faculties currently reach into a turn — the main site Phase 1–2 will refactor onto the gate.
