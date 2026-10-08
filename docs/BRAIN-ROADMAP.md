# Vyom Brain Redevelopment — Master Roadmap

> # ✅ ROADMAP COMPLETE (2026-10-08)
>
> **All 15 phases delivered.** The faculty-by-faculty rebuild — freshness · gate · firing · triage · forward-model ·
> neuromodulation · sleep-cycle · integration · tuning · quality · robustness · self-repair · perception ·
> action-mastery · personalization — is **built, research-grounded (§E.1, each deliverable traceable to a
> `docs/brain-research/` dossier claim), verify-first, reversible, and `VyomUI.java` left untouched.** A clean
> from-scratch rebuild is **2253 passed / 0 failed** (grown from 1284). The whole-brain audit's 13 findings are fixed
> and the R1–R7 residual pass is HEALTHY. Per-phase detail: [`brain-research/PHASE0-LOG.md`](brain-research/) …
> [`PHASE15-LOG.md`](brain-research/PHASE15-LOG.md); audit in [`brain-research/BRAIN-AUDIT.md`](brain-research/BRAIN-AUDIT.md).
>
> **The steering wheel the project set out to build — right function, right firing time, live data, right wiring — is
> in place and validated at the code+suite level.** The one honest caveat, not a reopening: the **live-ship battery**
> (PHASE15-LOG steps 4–10: a forced-fault degraded reply, a thrash self-repair, a spoken-prosody reorient, a cua
> desktop-action forward-model line, the multi-session personalization prune, the faculty-trace audit) plus
> **`./package.sh`** are the hands-on operational hand-off — run on AC, several user-driven (GUI/mic/cua). Steps 1–3
> (boot, interoception reflex, self-model) were run live on 2026-10-08 and passed.

> **What this is.** The build plan for rebuilding Vyom's mind so each faculty works *the way the
> human brain actually does that job* — right function, firing at the right time, on **live** data,
> wired to the right neighbours. It is driven from two sources together: the 24-part human-brain
> study ([`docs/brain-research/`](brain-research/), distilled in [`00-synthesis.md`](brain-research/00-synthesis.md))
> and the real code (`src/mind/`, `src/tools/AskTool.java`). It *deepens* [`BRAIN.md`](BRAIN.md)
> — the existing map and rough phase sketch — rather than repeating it.
>
> **The thesis (from BRAIN.md Part I, confirmed in code).** Vyom is a strong engine with no
> steering wheel. The faculties are ~24/29 faithful *in concept*; faithfulness fails in the
> **connective tissue** — freshness, gating, arbitration, prediction, offline hygiene — not in any
> single module. The worked bug: type `hii` → *"Battery 12%, charging…"* when it isn't charging =
> stale percept (`Jagat`) + wrong firing (world-state hard-injected into a greeting) + frozen replay
> (a cached answer carrying a live value). All three are tissue failures.
>
> **How the sections fit.** **A** maps every faculty to its brain system, state, the principle it
> must honour, its gap, and the phase that fixes it. **B** defines the two cross-cutting contracts
> (Freshness, Firing) concretely enough to code against. **C** specifies the four missing systems.
> **D** is the phased build (lowest-risk / highest-leverage first, starting with `Jagat` freshness),
> each phase with files, deps, deliverables, acceptance criteria, and in-app verification. **E** is
> risks and sequencing — what must not break, what to prove before each phase proceeds.
>
> **Research anchors.** Part numbers below refer to [`docs/brain-research/NN-*.md`](brain-research/);
> principle numbers (P1–P13) refer to [`00-synthesis.md`](brain-research/00-synthesis.md) Part A.

---

## A. Faculty map — every faculty → brain system → principle → gap → phase

Fidelity key: ✅ faithful · ⚠️ present but mis-wired / stale / wrong-firing · ❌ missing.
"Phase" points into Section D. Faculties live in `src/mind/` unless noted; the sensory/motor/
background organs (`Netra`, `Vaani`, `Kara`, `Gyan`, `Manthan`, `Bodh`, `Playbook`/`PlanCache`,
`Powertrain`, `Prahari`) are wired in `VyomCore`/`src/tools/` and are included because the brain map
is incomplete without them.

### A.1 — Cognition core (reasoning, triage, workspace)

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Chetana** (global workspace) | Fronto-parietal broadcast / global neuronal workspace (→ 23) | ✅ present, under-wired | P10 one global state broadcasts the single winner; ignition threshold keeps routine work local | Written to but not *read as the bus*: faculties still reach into the turn directly in `AskTool` rather than publishing to / reading from one workspace. No ignition threshold — everything is "conscious". | 1, 7 |
| **Vivek** (triage) | PFC fast cost/depth appraisal + hierarchy of effort (→ 12, 9 of synth) | ✅ | P9 fast gist then recurrent refinement — spend depth only on ambiguous input | Keyword-only; false-SIMPLE on plainly-worded hard questions (why `Nirnay` exists). Depth not yet modulated by neuromodulation gain. | 3, 5 |
| **Nirnay** (model-checked routing) | dlPFC re-appraisal / conflict-triggered control (→ 11, 12) | ✅ | P13 spend control where it pays (Expected Value of Control) | Fires only in the false-SIMPLE quadrant (correct), but the EVC decision is hard-coded, not driven by a value/urgency signal. | 5 |
| **Bodh** (3 debate tiers) | PFC deliberation / recurrent refinement (→ 12) | ✅ | P9 escalate only hard cases; P1 predict-then-refine | Tiers are capability ladders, not prediction loops; no forward-model check of each step (see `Sanchalan`). | 4 |
| **Buddhi** (mind facade) | — (grouping of cognition organs) | ✅ facade | — | Not a faculty; it is where the gate (`Dwar`) and neuromodulation (`Bhaav`) buses should be owned and handed to the answer path. | 1, 5 |

### A.2 — Perception & interoception (the Freshness front line)

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Jagat** (world/situation state) | Interoception — insula; + exteroceptive context (→ 10, 13) | ⚠️ **stale** | P2 never serve a stale percept as "now": `(value, t_sensed, t_received, source, reliability)`, refresh-on-demand or label, emit on change | **The battery bug.** Caches one snapshot and serves it as current with no age; hard-injected into every turn via `Jagat.I.forPrompt()` regardless of relevance. | **0**, 1, 2 |
| **Netra** (vision) | V1–V4 ventral "what" stream (→ 13) | ✅ | P2 freshness (a frame has a capture time); P9 fast gist then refine | A read image has no explicit staleness/age contract; recognition vs action-guidance not formally split. | 0, 4 |
| **Karna** (prosody) | A1 / auditory + affective tagging (→ 13, 9) | ✅ | P2 freshness on the feature feed; feeds affect, doesn't arbitrate | Pure core is fine; the live feature feed is daemon-supplied and currently un-aged. | 0 |
| **Prahari** (health sentinel) | Interoception + homeostatic alarm (→ 4, 10) | ⚠️ can go stale | P2 freshness; P11 homeostatic set-points drive urgency | Health readings can be stale and are not yet the input to a needs/urgency controller. | 0, 5 |

### A.3 — Memory system (episodic / semantic / prospective / forgetting / procedural)

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Smriti** (episodic) | Hippocampus / MTL — fast one-shot, time-and-context bound (→ 8) | ✅ | P8 two-store memory; keep episodic distinct from semantic; salience-gated capture | Capture gated by `Dhyaan` (good); handoff to semantic (`Gyan`/`Knowledge`) is not a staged replay (see `Manthan`). | 6 |
| **Gyan + Knowledge** (semantic) | Association neocortex — amodal hub-and-spoke (→ 16) | ✅ | P8 slow interleaved semantic learning; degrade specific→general, never fabricate a confident specific | Add-only risk; de-duplication onto invariant concepts and graceful specific→general degradation not enforced. | 6 |
| **Vichar** (semantic/meaning layer) | Temporal semantic hub; amodal meaning (→ 16) | ✅ optional accelerator | P8 recognise on invariant identity, not surface form | Optional (embeddings); every caller keeps a keyword fallback (correct), but concept de-dup is not wired through it. | 6 |
| **Manthan** (consolidation) | Hippocampo-cortical replay during offline state (→ 21, 8, 18) | ⚠️ single idle pass | P7 protected offline mode: replay tagged episodes → abstract → **prune** → maintain → prospect | One idle pass, no sleep-stage structure, no pruning pairing. Not yet the home of learning hygiene. | 6 |
| **Vismriti** (forgetting) | Synaptic pruning / homeostatic downscaling (→ 22, 21) | ✅ | P6 pair every strengthening with pruning/downscaling or the system saturates | Decays `Smriti` well, but is not yet paired into the *learning* loops (PlanCache/Playbook/Gyan) as their normalising counterpart. | 6 |
| **Kaal** (prospective memory) | PFC + hippocampus prospective intention (→ 12, 8) | ✅ | P2 fire when due on a fresh clock; never act, only surface | Faithful. Must read time through the Freshness Contract, not a private clock, once `Dwar` exists. | 2 |
| **Playbook / PlanCache** (procedural) | Basal ganglia / striatum — automate proven sequences (→ 6) | ⚠️ replays stale | P6 learn on reward-prediction-error, prune-paired; P2 cache the *plan*, regenerate time-sensitive *words* | **Frozen-replay bug.** Replays a cached answer verbatim even when it embedded a live value; reinforce-only, no RPE, no pruning. | 0, 6 |
| **Memory** (facts about Yash) | Semantic/personal store (→ 16) | ✅ | P8 distinct store; P12 this is *other*-model data, keep separate from self | Fine; relates to `Antara` (what Yash knows) — link, don't merge. | 6 |

### A.4 — Executive, value, learning, action

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Kalpana** (imagination/foresight) | PFC prospective simulation; one-shot "look before you leap" (→ 12) | ❌ for continuous | P1 predict → compare → correct on *every* step (this is the cerebellar gap) | Foresees *once* before a grave step. No continuous forward model comparing predicted vs actual outcome — the missing `Sanchalan`. | 4 |
| **Prerna** (reward/drive) | VTA/SNc dopamine → striatum; reward-prediction-error (→ 20, 2) | ✅ (DA only) | P6 update on RPE not raw outcome; P11 value relative to need | Supplies DA-like drive; but it is the *only* neuromodulator — NE/5-HT/ACh missing (`Bhaav`). Learning signals are not yet RPE-shaped everywhere. | 5 |
| **Dhyaan** (salience) | Salience network / parietal priority map (→ 19, 15) | ⚠️ under-used | P5 one priority field = salience × relevance, read by all; relevance **gates** salience | Scores salience but is not the single gate the answer path consults; relevance does not yet suppress loud-but-irrelevant context (notification/keyword hijack). | 1, 2 |
| **Iccha** (volition / ask-first) | Pre-SMA/SMA initiation + "free won't" (→ 14, 6) | ✅ | P4 default-closed; release one option, inhibit the rest; explicit stop | Faithful (offers, never acts). Should draw its one offer from the priority field, not scan independently. | 2 |
| **Dharma** (conscience/veto) | vmPFC value check; "free won't" veto (→ 12, 6) | ✅ | P4 first-class stop path; surfaces tension, Gate is the hard stop | Faithful; wire as a veto node on the selection/gate path, not a side-check. | 2 |
| **Seema** (self-upgrade boundary) | Self/other & agency boundary (→ 18, 23) | ✅ | P12 separate self from other/world; single source of truth for "is this inside me?" | Faithful. Keep as the one boundary oracle the gate and forward-model defer to. | 4 |
| **Kara** (hands / desktop automation) | Motor system — dorsal "how" action stream (→ 14) | ✅ | P1 forward-model the action, compare outcome; P9 action pipeline separate from recognition | No predictive check before/after an action (feeds `Sanchalan`); outward actions already confirm-once (keep). | 4 |

### A.5 — Self, other, affect, evidence, language

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Atma** (identity/soul) | DMN self-model — mPFC/PCC/precuneus (→ 18) | ✅ | P10 reportable self-model; P7 matured offline | Faithful; folded into the turn only when asked about himself. Should be part of the one global self-model `Antahkarana` reports. | 7 |
| **Ahamkara** (metacognition/ego) | ACC/PFC self-monitoring & confidence (→ 11, 23) | ✅ | P13 self-monitor; P10 honest uncertainty report | Faithful and deterministic; its confidence should feed the EVC gate for when `Samiksha` runs (spend control where it pays). | 5, 7 |
| **Antahkarana** (inner life) | Default-mode network — productive idle (→ 18) | ✅ | P7 idle is productive: prospection, pointing consolidation; P10 reportable | Faithful think-only; should become the reportable global-state/self narrator and the DMN half of the mode switch (anticorrelated with task mode). | 7 |
| **Antara** (theory of mind) | Right TPJ / mentalising — model of *other* (→ 15, 18) | ✅ | P12 keep the user-model separate from the self-model | Faithful. Must stay distinct from `Atma`/`Ahamkara`; link to `Memory` (facts about Yash), never merge. | 7 |
| **Manas** (affect) | Amygdala affective appraisal + tagging (→ 9) | ✅ | P11 affect tags value; P5 urgent affect rides the priority field | Faithful; its URGENT mood should enter `Dhyaan`'s priority field as a salience term, not just a tone directive. | 1, 2 |
| **Hetu** (causal lead-up) | PFC/hippocampus causal inference (→ 12, 8) | ✅ | P12 honest about limits (sequence ≠ cause) | Faithful. Fires on a causal-question precondition — keep it gated, don't blanket-inject. | 2 |
| **Samiksha** (verification) | Conduction/self-monitor loop — detect *and repair* (→ 17, 7) | ✅ | P13 re-check output against intent before commit, with a repair path; EVC-gated | Faithful (solves independently, corrects). Currently always-on for HIGH-confidence; gate by EVC so trivial turns skip it. | 5 |
| **Praman** (evidence/citation) | dlPFC reality-testing (→ 12) | ✅ | P12 never let fluency stand in for truth; cite real support | High-precision, faithful. Keep; it is the grounding counterweight to the language layer. | — |
| **Pratibha** (intuition/reflex) | Fast System-1 recall (→ 16, 9) | ⚠️ freshness | P2 never cache a time-sensitive answer; P9 fast lane for settled items | Good (caution + TTL + needsFresh skip), but is exactly where a stale live value can slip through — enforce the Freshness Contract on cache entries. | 0 |
| **Personality + Vaani** (language production/voice) | Broca's / production (→ 17) | ✅ | P12 renders language, does **not** arbitrate truth; P2 voice feed aged | Correct separation (truth lives in grounding/Samiksha). Keep language non-authoritative over facts. | — |

### A.6 — Life-support / arousal (background)

| Faculty | Brain system (→ part) | State | Brain principle it must honour | Gap / mis-wiring | Phase |
|---|---|---|---|---|---|
| **Powertrain / Presence** (engine supervisor, heartbeat) | Brainstem / RAS — arousal, wake/sleep, life-support (→ 3) | ⚠️ new, partial | P11 homeostatic set-points; P4 arousal sets global gain | Keeps engines alive (good); not yet wired to a neuromodulation/arousal layer (`Bhaav`) that would set global speed/depth from state. | 5 |

**Read-out (deepening BRAIN.md Part II).** The gaps cluster exactly where the research says
faithfulness lives — the tissue, not the modules:
1. **Freshness front line** — `Jagat`, `Pratibha`, `Playbook`/`PlanCache`, `Netra`, `Prahari` (P2). → Phase 0.
2. **Relay/gating + arbitration** — `Chetana`, `Dhyaan`, and the hard-injects in `AskTool` (P3, P4, P5). → Phases 1–2.
3. **Prediction** — `Kalpana`/`Kara`/`Bodh` have no continuous forward model (P1). → Phase 4.
4. **Neuromodulation** — only `Prerna` (DA); NE/5-HT/ACh missing (P4, P5, P11). → Phase 5.
5. **Learning hygiene + offline consolidation** — reinforce-only loops, single idle pass, pruning unpaired (P6, P7). → Phase 6.
6. **Integration + honest self-report** — one global state and a reportable self-model (P10, P13). → Phase 7.

---

## B. The cross-cutting contracts every faculty must obey

Two contracts generalise beyond the battery bug and are the precondition for every phase. They are
specified here concretely enough to code against — interfaces, fields, and the rule at each call site.
Both derive from the research: Freshness from P2 (no percept is "now") and P1 (predict → send only
the error); Firing from P4 (gate everything, default-closed), P5 (relevance gates salience), and
P13 (spend control where it pays).

### B.1 — The Freshness Contract (perception & belief)

> **Rule.** No faculty may assert a fact about the present without an age. Every reading is
> `(value, t_sensed, t_received, source, reliability)`; on use, it is refreshed-on-demand if stale,
> or labelled with its age, or omitted — **never re-asserted as "now."** Signal change, not steady
> state. (Research: P2; Parts 1, 4, 7, 10, 13.)

**The datum type.** One carrier every sensor/belief faculty returns, instead of a bare value:

```java
// A reading that knows how old it is. Immutable.
public record Fresh<T>(
    T       value,        // the reading itself (null = no reading)
    long    tSensed,      // epoch ms when the world was actually sampled
    long    tReceived,    // epoch ms when Vyom received it (>= tSensed)
    String  source,       // "pmset", "frontApp", "Netra:frame", "web:duckduckgo" …
    double  reliability   // 0..1 confidence in this source right now
) {
    public long ageMs()            { return System.currentTimeMillis() - tSensed; }
    public boolean stale(long hz)  { return ageMs() > hz; }           // hz = this field's horizon
    public boolean present()       { return value != null; }
}
```

**Per-field staleness horizons** (the datum is only "now" inside its horizon; tune in one table):

| Field | Horizon | Why |
|---|---|---|
| battery %, charging | ~15 s | changes fast; the bug field |
| front app / online | ~30 s | changes on user action |
| health (`Prahari`) | ~60 s | slow drift, spikes matter |
| time-of-day bucket | ~5 min | coarse |
| day / date | hours | rarely changes |
| a cached answer's embedded live value | = the value's own horizon | the frozen-replay rule |

**The three legal moves at a use site** (and the one illegal one):

1. **Refresh-on-demand.** If `stale(hz)` and a cheap probe exists, re-sample now (a blocking `pmset`
   is fine for one field on the hot path) → fresh datum.
2. **Label.** If re-sampling is too costly, surface with its age: *"battery ~12% (as of 3 min ago)"*.
3. **Omit / decay to empty.** Past a hard horizon, `forPrompt()` returns `""` rather than a stale claim.
4. **ILLEGAL:** print `value` with no age as if current. This is the battery bug; it must be
   impossible to express once faculties return `Fresh<T>`.

**Change-detection (predict → send only the error, P1).** A faculty emits into a turn only on a
*change* from its last-reported value (or on first read), not every steady-state tick — and cancels
self-caused change (Vyom opened VS Code → "you're in VS Code" is not news). Concretely each faculty
keeps `last` and reports when `!Objects.equals(value, last)` or on demand.

**Applies to:** `Jagat` (all fields), `Prahari`, `Netra`/`Karna` feeds, `Pratibha` and
`Playbook`/`PlanCache` entries (cache the plan, regenerate any time-sensitive words), `Sankalp`/
`Chetana` intent (must expire — already decays), and any web/`Knowledge` fact with a volatility tag.

**Enforcement point.** Once `Dwar` exists (Section C.1), freshness is enforced in *one* place: the
gate rejects or re-samples any datum published stale, so no individual faculty can leak a stale "now".
Before `Dwar`, enforce it inside `Jagat` first (Phase 0).

### B.2 — The Firing Contract (when a faculty may speak into a turn)

> **Rule.** A faculty injects into a turn **only when its precondition is genuinely met and its
> relevance clears the gate** — never on a keyword, never unconditionally. Default-closed: silence is
> the resting state. Selection releases one option and inhibits the rest. (Research: P4, P5, P13;
> Parts 5, 6, 15, 19.)

**The precondition interface.** Every enrichment faculty implements a uniform shape so the answer
path stops hand-rolling an `if` per faculty (the current `AskTool` pattern):

```java
public interface Enrichment {
    String name();
    // Does this faculty have anything to say on THIS turn? Cheap, deterministic, no model call.
    boolean fires(TurnContext t);        // the precondition (relevance signal)
    double  relevance(TurnContext t);    // 0..1 — how much it matters now (feeds Dhyaan's field)
    Fresh<String> contribute(TurnContext t);  // the aged line to inject, or empty
}
```

**The gate rule** (what the answer path does, replacing the ungated hard-injects):

1. Collect `relevance(t)` from every enrichment → **one priority field** in `Dhyaan`
   (`salience × relevance`, P5).
2. Admit only contributions above a **salience threshold**, and **budget** the turn (top-N by the
   field) so a loud-but-irrelevant item is *suppressed*, not merely out-competed (P5; the
   notification/keyword-hijack fix).
3. A greeting / acknowledgement / one-word command is a **reflex**: it skips the whole enrichment
   stack entirely (already partly done — widen the detector to fuzzy/prefix match so `hii`, `heya`,
   typos count).
4. **No frozen replay of a time-sensitive answer** (ties to B.1): `Pratibha`/`PlanCache` may serve a
   cached *approach*, but any embedded live value is re-fetched or the entry is skipped.

**Default-closed, concretely.** `fires()` returns `false` unless there is a real precondition:
`Jagat` fires only on a *situational* question ("what should I do now?", "am I online?"), not on a
greeting or a factual lookup; `Hetu` only on a causal question; `Antara` only once a knowledge
profile exists; `Sankalp` only on a live thread. The current `AskTool` injects `Jagat`, `Sankalp`,
`Sambandh`, etc. behind loose `if`s — those become `fires()` + a `Dhyaan` relevance score.

**Spend control where it pays (EVC, P13).** The expensive checks — `Nirnay` re-triage, `Samiksha`
verification, `Kalpana`/`Sanchalan` simulation — gate on expected value: run when confidence is low,
stakes are high, or the action is irreversible; skip on trivial turns. `Ahamkara`'s confidence and
`Dhyaan`'s salience are the inputs to that decision.

**Instrumentation (both contracts).** Every turn records a **faculty-trace**: for each faculty,
`{fired?, relevance, datum age, source, admitted/suppressed}`. This is what makes "works" mean
*observably* fired-right, on fresh data — and it is the raw material Section D verifies against
(LAP telemetry + faculty-trace). A faculty that *should* have fired and didn't, or injected stale, is
visible instead of silent.

---

## C. Missing systems to add

Four systems the brain has and Vyom lacks. Each is named, given its brain basis and research anchor,
a proposed module with a concrete interface, its afferents/efferents, and the failure it removes.
Ordered as they are built in Section D.

### C.1 — `Dwar` (द्वार, "gate") — the thalamic relay + gate

- **Brain basis.** Nothing in the brain is on an open bus. The **thalamus** gates almost all input to
  cortex and can switch it off in burst mode (Part 5); conscious access requires crossing an
  **ignition** threshold (Part 23). The brain is default-closed. (P4; also P2's single enforcement point.)
- **The gap it fills.** Routing today is scattered — `AiRouter`/`FastRouter`/`Vivek` plus ungated
  hard reach-ins in `AskTool` (`Jagat.I.forPrompt()`, `Sankalp.I.forPrompt()`, …). There is no one
  place that admits/denies context, and no one place to enforce freshness.
- **Proposed module.** `src/mind/Dwar.java` — a relay all context faculties *publish* timestamped
  `Fresh<T>` into, and all reasoning faculties *read* from, through a salience gate.

  ```java
  public final class Dwar {
      public static final Dwar I = new Dwar();
      // context faculties publish aged readings here (never straight into a turn)
      public <T> void publish(String channel, Fresh<T> datum);
      // reasoning reads a channel; a stale datum is re-sampled or withheld per the Freshness Contract
      public <T> Fresh<T> read(String channel);
      // the answer path asks the gate what is admitted THIS turn, salience-gated + budgeted
      public List<Contribution> admit(TurnContext t, Dhyaan field, int budget);
      // default-closed: nothing is admitted unless its relevance clears the threshold
  }
  ```
- **Afferents:** `Jagat`, `Prahari`, `Netra`, `Karna`, `Sankalp`, `Sambandh`, `Memory`, `Knowledge`.
  **Efferents:** `AskTool` (reads admitted contributions only), `Dhyaan` (owns the field).
- **Removes:** the ungated hard-inject class of bug (wrong-firing), and makes the Freshness Contract
  enforceable in one place. This is the wiring backbone for Phases 1–2.

### C.2 — `Sanchalan` (संचालन, "coordination") — the cerebellar forward-model

- **Brain basis.** The **cerebellum** forward-models the outcome of *every* action, compares predicted
  to actual, and uses the **prediction error** to correct and to automate skill; it also cancels
  self-caused sensation (Part 7). The deepest single principle: predict → compare → send only the
  error (P1; Part 13 reafference cancellation; Part 22 plasticity).
- **The gap it fills.** `Kalpana` foresees *once* before a grave step. Nothing predicts the result of
  each ordinary tool step, compares to reality, and learns from the miss — so Vyom "runs the plan" but
  never "gets better at running plans."
- **Proposed module.** `src/mind/Sanchalan.java` — wraps every tool/action step:

  ```java
  public final class Sanchalan {
      Prediction predict(Step s, TurnContext t);     // expected result + confidence, BEFORE the step
      Error      compare(Prediction p, Result r);     // actual vs predicted → signed error + magnitude
      void       correct(Error e);                    // feed error to Prerna (RPE) + Playbook (skill) + Dwar
      // self-cancellation: an expected, self-caused change is NOT surprising → suppress it (ties to B.1)
  }
  ```
- **Afferents:** `Kara`/tool results, `Kalpana` (shares the risk read), `Seema` (boundary oracle).
  **Efferents:** `Prerna` (the error *is* the reward-prediction-error), `Playbook` (automate what
  succeeds), `Dwar`/`Dhyaan` (a large error is salient → reorient).
- **Removes:** reactive-only execution; turns tool use into a predict/compare/correct loop and feeds
  genuine RPE into learning (Phase 4, depends on `Dwar`).

### C.3 — `Bhaav` (भाव, "state/disposition") — the neuromodulation layer

- **Brain basis.** Nothing is passed at fixed gain. Beyond dopamine, three nuclei globally retune the
  whole brain (Part 2): **NE** (locus coeruleus) = arousal / **unexpected uncertainty** → **drop held beliefs
  and re-sample the world** (Part 02 §11 L201; BRAIN-AUDIT #4 — the earlier "faster, shallower, tighter focus"
  here was not in Part 02 and is retired); **5-HT** = patience → deeper deliberation (not "warmer tone" —
  Part 02 §11 mistake #2, BRAIN-AUDIT #1); **ACh** = attention/
  learning-rate → sample more and learn faster under novelty/uncertainty. Gain control and gating are
  everywhere (P4, P5, P11; Parts 2, 3).
- **The gap it fills.** Only `Prerna` (DA) exists. Every other faculty hard-codes its own thresholds
  (timeouts, debate depth, learning rate) instead of being tuned by one global state.
- **Proposed module.** `src/mind/Bhaav.java` — a neuromodulation bus read by many faculties:

  ```java
  public final class Bhaav {
      public static final Bhaav I = new Bhaav();
      double ne();   // 0..1 urgency/arousal  — deadline, error spike, low battery → ↑
      double sht();  // 0..1 patience/calm     — relaxed context, high momentum → ↑
      double ach();  // 0..1 attention/learn   — novelty, uncertainty, prediction error → ↑
      void   set(Signal s);  // updated from Prahari/Jagat/Sanchalan/Prerna/Manas
  }
  ```
  **Consumers:** `Vivek`/`Nirnay` (depth & timeouts from NE), `Bodh` (deliberation length from 5-HT),
  learning loops (rate from ACh), `Personality`/`Vaani` (tone from 5-HT), `Dhyaan` (gain from NE).
- **Afferents:** `Prahari`, `Jagat` (low battery → NE↑), `Sanchalan`/`Prerna` (error → ACh↑),
  `Manas` (affect), `Powertrain` (resource pressure). **Efferents:** every faculty that today has a
  magic-number threshold.
- **Removes:** the "every faculty hard-codes its own thresholds" smell; makes relevance need-gated
  (a low battery makes power-related input salient and *nothing else does*, P11). Phase 5.

### C.4 — Staged `Manthan` — sleep-cycle offline consolidation

- **Brain basis.** Memory is captured fast and labile, then integrated slowly offline by **replay** in
  a protected input-free state; the slow-oscillation↔spindle↔ripple nesting *times* consolidation, and
  sleep actively **downscales/prunes** (SHY) so the system doesn't saturate (Parts 21, 8). The resting
  brain is the productive **default mode** — autobiography, prospection, simulation (Part 18). (P6, P7.)
- **The gap it fills.** `Manthan` is a single idle pass with no stage structure and no pruning pairing;
  learning loops (`PlanCache`/`Playbook`/`Gyan`) are reinforce-only.
- **Proposed module.** Extend `Manthan` into ordered stages, each interruptible by the arbiter:

  ```
  Stage 1 REPLAY      — replay Dhyaan-tagged episodes from Smriti
  Stage 2 ABSTRACT    — promote episodic → semantic (Gyan/Knowledge), de-dup onto invariant concepts
  Stage 3 DOWNSCALE   — Vismriti prunes/normalises: every strengthened loop gets its paired weakening
  Stage 4 MAINTAIN    — housekeeping (caches, indices, stale-horizon sweeps)
  Stage 5 PROSPECT    — Antahkarana rehearses the last hard thing, seeds Gyan
  ```
- **Afferents:** `Smriti` (+ `Dhyaan` tags), `Prerna` (RPE), the learning loops. **Efferents:**
  `Gyan`/`Knowledge` (abstracted), `Vismriti` (pruned), `Antahkarana` (prospection).
- **Removes:** unbounded add-only growth and reinforce-only saturation; makes idle *productive* and
  always interruptible by the arbiter (ties to the mode switch). Phase 6.

---

## D. Phased plan

Ordered lowest-risk / highest-leverage first, starting with `Jagat` freshness. Each phase lists its
**goal**, **files/faculties touched**, **dependencies**, **deliverables**, **acceptance criteria**,
and **in-app verification**. Verification everywhere uses the same two instruments:

- **LAP telemetry** — the per-turn `Lap` the Powertrain already records (tier, routing, timings).
- **Faculty-trace** — per turn, for each faculty: `{fired?, relevance, datum age, source,
  admitted/suppressed}` (Section B.2 instrumentation). "Works" = *observably* fired right, on fresh
  data, wired right — not just "a test passed."

A phase does not proceed until its acceptance criteria pass **and** the full suite (currently
1284 tests) is green (Section E).

### Phase 0 — Stop the bleeding: Freshness in `Jagat` (+ reflex widening)

- **Goal.** Kill the battery/stale-percept class of bug immediately, with no architectural change.
- **Touched.** `src/mind/Jagat.java` (per-field `Fresh<T>`, horizons, refresh-on-demand, "as of"
  labelling, decay-to-empty); `src/mind/Pratibha.java` + `Playbook`/`PlanCache` (never serve a cached
  time-sensitive value — cache plan, regenerate words); the greeting/reflex detector (fuzzy/prefix so
  `hii`/`heya`/typos count, skipping enrichment). Add the `Fresh<T>` record (Section B.1).
- **Dependencies.** None. Deliberately first and self-contained.
- **Deliverables.** `Fresh<T>`; `Jagat` fields carry age + horizon; a cheap blocking re-sample when
  stale; "(as of N min ago)" labelling; cache entries stripped of live values; widened reflex gate.
- **Acceptance criteria.**
  1. `hii` → a greeting with **no** world-state injected (reflex path, enrichment skipped).
  2. A situational question with a stale battery → either a re-sampled value or an "(as of …)" label —
     **never** a bare stale "now."
  3. No cached answer ever replays an embedded live value.
  4. New unit tests for `Fresh.ageMs/stale`, per-field horizons, and the reflex detector.
- **In-app verification.** Type `hii`: faculty-trace shows `Jagat fired=false`. Unplug power, ask
  "am I charging?": trace shows `Jagat battery age<15s, source=pmset(resampled)`; answer matches reality.

### Phase 1 — The gate: `Dwar` thalamic relay (wiring backbone)

- **Goal.** One place that admits/denies context and enforces freshness; retire the ad-hoc reach-ins.
- **Touched.** New `src/mind/Dwar.java` (Section C.1); `src/mind/Dhyaan.java` (owns the priority
  field); `src/mind/Chetana.java` (read *as the bus*); `src/tools/AskTool.java` (read admitted
  contributions from the gate instead of hard-injecting); `src/mind/Buddhi.java` (owns/hands the gate).
- **Dependencies.** Phase 0 (`Fresh<T>` exists).
- **Deliverables.** `Dwar.publish/read/admit`; context faculties publish `Fresh<T>` to it; `AskTool`
  reads only admitted, salience-gated contributions; the faculty-trace instrument (Section B.2) emitted
  into LAP.
- **Acceptance criteria.**
  1. No faculty value reaches a turn except through `Dwar` (grep: no direct `*.I.forPrompt()` inject in
     `AskTool`).
  2. A stale datum published to `Dwar` is re-sampled or withheld at the gate (freshness enforced once).
  3. Faculty-trace appears in every turn's LAP.
  4. Behaviour parity on the existing suite (the gate must not change *what* fires yet — only *how*).
- **In-app verification.** Any turn's LAP shows the faculty-trace; a deliberately stale channel shows
  `withheld@gate`; answers unchanged vs Phase 0 on a regression set of real turns.

### Phase 2 — Firing discipline: relevance-gated enrichment

- **Goal.** Each enrichment speaks only on a real precondition, scored by relevance; loud-but-
  irrelevant context is suppressed (notification/keyword-hijack fix).
- **Touched.** `Jagat`, `Hetu`, `Sankalp`, `Sambandh`, `Antara`, `Prerna`, `Antahkarana`, `Manas`,
  `Kaal`, `Iccha`, `Dharma` — each implements `Enrichment.fires()/relevance()` (Section B.2);
  `Dhyaan` builds the one priority field + budget; `Iccha`/`Dharma` draw from the field / sit on the
  selection path.
- **Dependencies.** Phase 1 (`Dwar` + field + trace).
- **Deliverables.** Uniform `Enrichment` preconditions; `Dhyaan` priority field (`salience × relevance`)
  + top-N budget; `Manas` URGENT enters the field as a salience term; `Kaal` reads time via `Dwar`.
- **Acceptance criteria.**
  1. `Jagat` world-state appears **only** on situational questions; `Hetu` only on causal ones;
     `Antara` only with a profile; `Sankalp` only on a live thread (trace-verified).
  2. A loud-but-irrelevant item (e.g. a notification keyword) is `suppressed` in the trace, not admitted.
  3. A faculty with nothing relevant is silent (`fired=false`), not empty-injecting.
  4. No latency regression (LAP ftt/done within Phase-0 envelope on the warm `hii` and a typical turn).
- **In-app verification.** Ask a factual question while a notification-like token is present: trace
  shows the irrelevant context `suppressed`; answer is on-topic. Ask "what should I do now?": `Jagat`
  admitted with fresh data.

### Phase 3 — Triage as hierarchy (fast gist, escalate only hard cases)

- **Goal.** Make depth-spending explicit and ambiguity-driven (P9), readying the tiers for prediction
  and neuromodulation.
- **Touched.** `src/mind/Vivek.java`, `src/mind/Nirnay.java` (EVC hook stubbed), `Bodh` tiers,
  Powertrain `Route`.
- **Dependencies.** Phases 1–2 (so triage reads the gated context, not raw injects).
- **Deliverables.** A clean fast→escalate contract: cheap pass always; recurrence/debate only on
  ambiguous or high-stakes input; `Nirnay` upgrade-only property preserved; an EVC seam where Phase 5
  will plug neuromodulation.
- **Acceptance criteria.**
  1. False-SIMPLE rate on a labelled probe set no worse than today; escalations traceable to an
     ambiguity/stakes signal.
  2. Fast-tier latency unchanged (LAP warm `hii` ≈ prior ftt/done).
  3. Upgrade-only invariant test for `Nirnay` still holds (never shallower/less grounded).
- **In-app verification.** A plainly-worded hard question ("is this the right way to structure my
  app") escalates in the trace; a greeting stays fast-tier.

### Phase 4 — Prediction: `Sanchalan` cerebellar forward-model

- **Goal.** Turn reactive execution into predict → compare → correct; produce genuine prediction error.
- **Touched.** New `src/mind/Sanchalan.java` (Section C.2); `Kara`/tool-step path (`src/tools/`);
  `Kalpana` (shares the risk read); `Prerna` (receives RPE); `Playbook` (automates successes);
  `Seema` (boundary oracle); `Dwar`/`Dhyaan` (large error → salient).
- **Dependencies.** Phase 1 (gate), Phase 2 (salience field to raise a surprise on).
- **Deliverables.** `predict/compare/correct` around every tool step; self-caused change cancellation;
  error routed to `Prerna` as RPE and to `Playbook` as a skill signal; a large prediction error
  surfaces as a reorient on the priority field.
- **Acceptance criteria.**
  1. Every tool step logs a prediction and a signed error in the trace.
  2. A surprising result (predicted success, got failure) raises salience and is visible as a reorient.
  3. A self-caused, expected change is *not* flagged as surprising (reafference cancellation).
  4. Repeated successful sequences show rising `Playbook` confidence driven by low error (not raw count).
- **In-app verification.** Run a multi-step task; trace shows per-step predicted vs actual; induce a
  failure (e.g. a missing file) and watch the error spike, salience rise, and a reorient.

### Phase 5 — Neuromodulation: `Bhaav` (NE / 5-HT / ACh) + EVC

- **Goal.** One global state tunes speed/depth/patience/learning-rate; relevance becomes need-gated.
- **Touched.** New `src/mind/Bhaav.java` (Section C.3); consumers `Vivek`/`Nirnay` (depth, timeouts),
  `Bodh` (deliberation length), `Samiksha` (EVC-gated), learning loops (rate), `Personality`/`Vaani`
  (tone), `Dhyaan` (gain); sources `Prahari`, `Jagat`, `Sanchalan`, `Prerna`, `Manas`, `Powertrain`.
- **Dependencies.** Phase 4 (prediction error drives ACh), Phase 2 (affect/salience in the field).
- **Deliverables.** `Bhaav.ne/sht/ach` updated from state; faculties read gain from `Bhaav` instead of
  magic numbers; `Samiksha`/`Nirnay`/`Kalpana` gate on EVC (`Ahamkara` confidence × `Dhyaan` stakes).
- **Acceptance criteria.**
  1. NE↑ (surprise / low battery / urgency) → held percepts re-sampled at the gate (cache invalidation), visible in LAP. (The original "tighter timeouts / shallower tier" is retired — BRAIN-AUDIT #4.)
  2. Calm, high-momentum context (5-HT↑) → deeper deliberation + warmer tone.
  3. Novel/uncertain input (ACh↑) → more sampling + higher learning rate.
  4. `Samiksha` runs on low-confidence/high-stakes turns and is **skipped** on trivial ones (EVC),
     cutting average turn latency vs Phase 2 with no quality regression on a labelled set.
- **In-app verification.** Trace/LAP show `Bhaav` levels per turn and the thresholds they set; a
  trivial turn shows `Samiksha skipped(EVC)`; a hard, low-confidence turn shows it running.

### Phase 6 — Learning hygiene + staged `Manthan` consolidation

- **Goal.** Error-driven, relevance-gated, pruning-paired learning; a real offline sleep cycle.
- **Touched.** `Manthan` (five stages, Section C.4); `Vismriti` (paired downscaling into the learning
  loops, not only `Smriti`); `PlanCache`/`Playbook`/`Gyan` (RPE-shaped updates); `Smriti`→`Gyan`/
  `Knowledge` handoff via replay; `Vichar` (concept de-dup); `Prerna` (RPE source).
- **Dependencies.** Phase 4 (RPE), Phase 5 (ACh learning-rate gate).
- **Deliverables.** Every reinforce step has a paired prune/downscale; episodic→semantic promotion by
  replay; specific→general graceful degradation under low support; the five-stage interruptible
  `Manthan` cycle.
- **Acceptance criteria.**
  1. No learning loop is reinforce-only (each has a visible pruning counterpart).
  2. Stores stop growing unbounded over a long run (size curve flattens; `Vismriti`/downscale active).
  3. Under low support, answers degrade specific→general rather than fabricating a confident specific.
  4. `Manthan` runs the five stages on idle and yields the instant the arbiter reports user activity.
- **In-app verification.** Leave the app idle; trace shows the five stages running and aborting on
  `touch()`; over a session, store sizes plateau; a thin-evidence question answers generally, not
  falsely specific.

### Phase 7 — Integration: one global state + honest self-report + the mode switch

- **Goal.** One coherent broadcast winner with an ignition threshold; a reportable self-model;
  anticorrelated task/internal modes with a salience-driven switch (the steering wheel, completed).
- **Touched.** `Chetana` (ignition threshold, single winner broadcast), `Antahkarana` (the reportable
  self-model + DMN half of the switch), `Atma`/`Ahamkara` (fold into the self-report), `Antara` (kept
  separate — other-model), `Dhyaan`/`Dwar` (own the mode switch: task-execution / internal / reorient).
- **Dependencies.** Phases 1–6 (gate, field, prediction, neuromodulation, consolidation all feed it).
- **Deliverables.** Ignition threshold so routine work stays local; one broadcast of the current
  winner; a reportable self-model (`Antahkarana.report()`) giving honest status + uncertainty; a mode
  arbiter enforcing anticorrelation and instrumented for stuck/thrash/mis-salience.
- **Acceptance criteria.**
  1. Routine turns stay local (no global broadcast below ignition); only bottleneck content goes global.
  2. "What are you doing / how sure are you?" is answered from the real self-model, no fabrication
     (honours `Personality`'s never-invent rule).
  3. Mode switches are transient and anticorrelated (task vs internal), visible in the trace; a
     stuck/thrash mode is detectable in LAP.
  4. Self/other stays separated (`Antahkarana`/`Atma` vs `Antara`) — no telling the user what they just
     said, no assuming they see what only Vyom sees.
- **In-app verification.** LAP shows mode transitions and ignition events; ask Vyom for his state — the
  answer matches the trace; idle→active flips internal→task mode on the arbiter.

---

> **Extension phases (added after Phases 0–7 shipped + were reviewed).** Phases 0–7 BUILT the brain,
> deliberately conservative (neutral/parity defaults). The two phases below do not change any of 0–7;
> they are forward additions: **8 TUNES** the built brain, **9** addresses the one lever wiring can't —
> the model/engine. Added because live testing showed the brain is "a bit better" (machinery in, dials
> low) and because answer *quality* on hard turns is model/cloud-bound, not architecture-bound.

### Phase 8 — Tuning: fast output + better understanding + hungry to learn

- **Goal.** Turn up the dials the Phase 0–7 systems expose so three qualities are *noticeably* better —
  speed, understanding, and appetite to learn — driven by telemetry, bounded, reversible, no regression.
  NOT new architecture; calibration + audit only.
- **Touched (dials, not structure).** `Dwar` (ADMIT_THRESHOLD/budget), `Dhyaan` (priority/EVC), `Bhaav`
  (NE/5-HT/ACh gains + drive thresholds), `Sanchalan` (error weighting / learning rate), `Manthan`
  (consolidation cadence), `Gyan`/`Prerna` (curiosity/drive), `Vichar` (semantic recall).
- **Dependencies.** Phases 0–7 complete (all the dials + the telemetry to tune against).
- **Deliverables.** Evidence-tuned, env-configurable, reversible dials: (1) FAST — more turns fast
  (EVC/admit/NE), no quality drop; (2) UNDERSTANDING — the gate admits the *right* context (fix over-
  AND under-gating), better recall (Vichar/Smriti); (3) HUNGRY — ACh rate / error weighting / Gyan
  curiosity / Manthan cadence / Prerna drive turned up so learning COMPOUNDS over use (stores still
  plateau, Phase-6 bound intact).
- **Acceptance.** (1) measurable latency improvement on real turns with no labelled-quality-set
  regression; (2) relevance gate trace-verified to admit the right context (over- and under-gating both
  checked); (3) learning measurably compounds over a multi-session run while stores plateau; (4) every
  dial change reversible (env) with its old value + the telemetry that justified it in PHASE8-LOG.
- **In-app verification.** `./run.sh`; show BEFORE/AFTER — average LAP latency down, faculty-trace
  admitting the right context, a learning-accumulation run that measurably improves, quality set held.

### Phase 9 — Quality: the engine + the online/cloud path

- **Goal.** The one lever wiring can't move: raw answer *quality* on hard turns. Harden the online/cloud
  routing (the frontier engine) and the local heavy tier so hard answers are reliably good, not degraded.
- **Touched.** `AiRouter`/`CloudPicker`/`CloudModel` (health, keys, fallback, goal-aware routing),
  `Prahari` (cloud-health → routing), the local heavy tier (Ollama 30B), `Bodh` (debate quality).
- **Dependencies.** Phase 8 (so the brain is tuned before judging engine quality in isolation).
- **Deliverables.** A reliable cloud path (no silent all-DEGRADED fall-through to the slow local tier);
  goal-aware routing to the best available brain; a measured quality bar on a labelled hard-question set.
  Honest ceiling noted: offline on 16 GB the local model caps quality — only a better model/hardware or
  solid cloud routing lifts it (see [[model-training-and-routing]]).
- **Acceptance.** On a labelled hard-question set: measurably better answers vs today; no silent cloud
  failure (a degraded cloud is detected + routed around, visible in LAP); latency within budget.
- **In-app verification.** `./run.sh`; a hard question answers well via the best available brain; induce
  a cloud outage → LAP shows detection + reroute, not a silent 75 s local stall.

---

> **Maturation phases (10–15).** 0–7 BUILT the brain, 8 TUNED it, 9 hardened QUALITY. 10–15 mature it
> from "architecturally complete" to "reliable, self-aware, perceptive, skilled, personal, and shipped."
> Each builds on all prior phases, is research-anchored, and follows the same discipline (§E): verify-first,
> suite green, reversible, no regression, with live-only checks deferred to a Mac checklist. None change 0–9.

### Phase 10 — Robustness & failure-mode hardening

- **Goal.** The integrated brain stays correct and bounded under stress — offline, degraded clouds, errors,
  resource pressure, long runs. No deadlocks, no leaks, no runaway, always graceful degradation.
- **Brain basis.** Brainstem/RAS + homeostasis keep the organism alive under insult (Parts 3/4; P11).
- **Touched.** Every new system (`Dwar`/`Sanchalan`/`Bhaav`/staged `Manthan`) + the hot path; `Powertrain`.
- **Deps.** Phases 0–9.
- **Deliverables.** A stress/chaos test suite (each faculty forced to fail/stall/return stale → the turn
  still completes, degraded not broken); bounded resource use proven over a long run; every model-backed
  path degrades to today's behaviour offline.
- **Acceptance.** Fault injected into any faculty → the answer path still returns (degraded), no hang/leak;
  long-run memory/thread/handle counts flat; suite green incl. the new chaos checks.

### Phase 11 — Self-diagnosis & active self-repair

- **Goal.** The brain NOTICES its own malfunctions (stuck faculty, stale channel, thrash, mis-salience) and
  corrects them, instead of silently degrading — the metacognitive loop, closed.
- **Brain basis.** ACC error/conflict monitoring (Part 11); metacognition (`Ahamkara`); the Phase-7
  thrash/stuck detectors; interoceptive alarm (Part 10). P13 self-monitor.
- **Touched.** `Ahamkara`, `Dhyaan`/`Dwar` (modeHealth), the faculty-trace, `Prahari`, `Samiksha`.
- **Deps.** Phases 7 (detectors) + 10 (fault surface).
- **Deliverables.** A self-check pass that reads the faculty-trace/mode-health, flags a degraded faculty,
  and takes a corrective action (re-sample, reset mode, widen a gate, escalate) — reportable via the
  self-model.
- **Acceptance.** Injected degradation is DETECTED in the trace and auto-corrected; the self-report names
  the issue honestly; no false alarms on healthy turns.

### Phase 12 — Perception depth: vision & hearing into the gate

- **Goal.** Wire `Netra` (vision) and `Karna` (prosody) through `Dwar` with the Freshness Contract (aged
  percepts), and let a salient perceptual event reorient (Phase-7 mode switch) — real exteroception, gated.
- **Brain basis.** Sensory cortices + the ventral/dorsal streams (Part 13); salience-driven reorienting (19).
- **Touched.** `Netra`, `Karna`, `Dwar`/`Dhyaan`, `Fresh<T>` feeds.
- **Deps.** Phases 1–2 (gate + firing), 7 (reorient).
- **Deliverables.** Perceptual channels publish `Fresh<T>` to `Dwar`; recognition vs action-guidance split;
  a salient visual/audio event raises salience and can reorient; percepts carry capture-time age.
- **Acceptance.** A stale frame is re-captured/withheld at the gate; a salient perceptual event is a visible
  reorient in the trace; perception never asserted as "now" without its age.

### Phase 13 — Action mastery: forward-modeled tool & desktop control

- **Goal.** Extend `Sanchalan`'s predict→compare→correct to real desktop/tool actions (`Kara`/cua): predict
  an action's outcome, detect the surprise, build reliable skill — the hands get the mind's forward model.
- **Brain basis.** Motor system + cerebellar forward models for action (Parts 14/07); basal-ganglia skill (06).
- **Touched.** `Kara`/cua action path, `Sanchalan`, `Playbook` (motor skill), `Seema` (boundary), `Kalpana`.
- **Deps.** Phase 4 (`Sanchalan`), 10 (robustness).
- **Deliverables.** Every outward action predicted + compared + corrected; action RPE → skill confidence;
  a large action-surprise reorients; confirm-once + `Seema` boundary unchanged (no new autonomy).
- **Acceptance.** Each action logs predicted vs actual + signed error; a failed action spikes error +
  reorients; repeated success raises action-skill confidence by low error; boundaries intact.

### Phase 14 — Long-horizon personalization

- **Goal.** `Antara` + `Smriti` + staged `Manthan` + `Gyan` compound a persistent, evolving user-model over
  weeks — Vyom genuinely learns Yash's patterns/preferences/context and adapts, without losing the self/other wall.
- **Brain basis.** Theory of mind (Part 15/18) + complementary learning systems (Part 08) + consolidation (21).
- **Touched.** `Antara`, `Smriti`, `Manthan` (ABSTRACT→user-model), `Gyan`, `Memory` (facts about Yash).
- **Deps.** Phase 6 (consolidation), 8 (learning turned up), 11 (self-repair so the model stays clean).
- **Deliverables.** A durable user-model that consolidation grows + prunes; preferences/patterns feed depth
  + tone + proactivity; strictly separate from the self-model (`Antahkarana`/`Atma`), never echoing the user.
- **Acceptance.** Over a simulated multi-week run the user-model measurably sharpens (better anticipation)
  while staying bounded + accurate; self/other separation tests still hold; no confident fabrication.

### Phase 15 — Final integration audit & ship

- **Goal.** Prove the whole rebuilt+tuned+hardened brain end-to-end, then ship it: every faculty fires right,
  on fresh data, wired right — the steering wheel, complete and validated.
- **Brain basis.** Whole-system integration (Part 23 + §E); the project thesis closed.
- **Touched.** None new — a full-system audit + the Mac validation battery + `./package.sh`.
- **Deps.** Phases 0–14.
- **Deliverables.** A complete faculty-trace audit across a representative turn set (each faculty observably
  fires right); the full deferred-Mac checklist run and green; packaged `Vyom.app` on the real engine; a
  final BRAIN.md/roadmap reconciliation.
- **Acceptance.** The end-to-end Mac battery passes; `./package.sh` + a live `hii`/`am I charging?`/self-report
  all correct; no open deferred checks; suite green; the roadmap marked COMPLETE.

---

## E. Risks & sequencing notes

### E.1 — What must not break (invariants, every phase)

- **Research-grounded, never invented (the first invariant).** Every deliverable in every phase (0–15)
  must trace to a SPECIFIC finding in a `docs/brain-research/` dossier. The builder reads that dossier's
  **SOFTWARE-REPLICATION NOTES before coding**, cites the exact part + the actual claim in the code comment
  AND the `PHASE<n>-LOG.md` (not a bare part number), and the reviewer **verifies the cited claim really
  appears in that dossier**. A design choice with no real research basis is rejected — find the research in
  `docs/brain-research/`, or STOP and flag the gap for a research pass. Never invent the neuroscience, never
  anchor to a part that doesn't support the claim. This is what "the brain, faithfully" means in practice.
- **The 1284 passing tests stay green.** No phase merges on a red suite. Faculties are built
  "verify-first" (pure/static cores unit-tested without a model, as the current faculties already are),
  so each new contract (`Fresh<T>`, `Enrichment`, `Dwar.admit`, `Sanchalan.compare`, `Bhaav`) ships
  with its own deterministic tests *before* it is wired into the answer path.
- **The answer path (`src/tools/AskTool.java`) keeps working at every step.** Phase 1 is explicitly a
  **behaviour-parity** refactor: `Dwar` changes *how* context reaches a turn, not *what* fires, proven
  against a regression set of real turns. Firing changes land only in Phase 2, behind the trace.
- **Offline degradation is preserved.** Every model-backed addition degrades to today's behaviour when
  offline/erroring (the `Samiksha`/`Nirnay`/`Vichar` pattern): `Dwar` passes through, `Sanchalan`
  no-ops its prediction, `Bhaav` returns neutral gain. A classifier/model outage degrades Vyom to
  current behaviour, never worse.
- **Latency envelope holds.** The warm-`hii` fast path (≈167 ms ftt / 416 ms done on the fast tier) is
  a guardrail: Phases 1–7 must not regress it. The gate, trace, and `Bhaav` reads are cheap/in-memory;
  anything that would add hot-path I/O is pushed behind a precondition or EVC gate.
- **Boundaries stay intact.** `Seema` remains the single "is this inside me?" oracle; `Sanchalan` and
  self-upgrade defer to it. Outward actions keep confirm-once; `Iccha` keeps offering-not-acting;
  `Dharma` surfaces tension, the Gate stays the hard stop. No new autonomy is introduced by any phase.
- **Privacy unchanged.** `Jagat` still carries app *names* only (no window titles/contents); `Dwar`
  must not widen what is published. The faculty-trace logs *that* a datum fired and its age/source —
  not sensitive contents.

### E.2 — Sequencing rationale (why this order)

1. **Phase 0 before everything.** It is self-contained, needs no new architecture, and kills the known
   bug class immediately — the highest leverage per line of risk.
2. **`Dwar` (1) before firing discipline (2).** You cannot gate firing until there is a gate; and the
   trace that Phase 2 is judged by is born in Phase 1.
3. **Firing (2) before prediction (4).** `Sanchalan`'s surprise must be able to raise salience on a
   real priority field — which Phase 2 builds.
4. **Prediction (4) before neuromodulation (5).** ACh (learning-rate/attention) is driven by prediction
   error; `Bhaav` needs a real error signal to modulate from.
5. **Neuromodulation (5) before learning hygiene (6).** The ACh learning-rate gate and EVC are inputs to
   the consolidation/pruning loops.
6. **Integration (7) last.** One global state + the mode switch is only meaningful once gating,
   prediction, neuromodulation and consolidation exist to be integrated and arbitrated between.

Triage-as-hierarchy (3) is sequenced after firing because it should read gated context, but it carries
low risk and can be reordered or parallelised if a phase stalls — it is the one movable piece.

### E.3 — What to prove before each phase proceeds

| Before starting | Prove |
|---|---|
| Phase 1 (`Dwar`) | Phase 0 acceptance all pass; `Fresh<T>` unit-tested; a captured regression set of real turns exists to measure parity against. |
| Phase 2 (firing) | Faculty-trace is emitted and readable in LAP; Phase 1 behaviour-parity confirmed on the regression set. |
| Phase 3 (triage) | Phases 1–2 green; a labelled false-SIMPLE probe set exists to measure against. |
| Phase 4 (`Sanchalan`) | The priority field (Phase 2) can carry and surface a salience spike; a boundary (`Seema`) check covers every predicted step. |
| Phase 5 (`Bhaav`) | `Sanchalan` emits a usable error signal; neutral-gain fallback verified offline. |
| Phase 6 (consolidation) | RPE (Phase 4) and ACh gate (Phase 5) live; a long-run store-size baseline captured to show the plateau. |
| Phase 7 (integration) | All prior traces stable; a stuck/thrash detector defined so the mode switch is observable, not just asserted. |

### E.4 — Cross-cutting risks

- **Over-gating (false silence).** A too-tight Firing Contract could suppress genuinely useful context.
  Mitigation: the faculty-trace shows `suppressed` items, so false silence is visible and the threshold
  is tunable against the regression set — not guessed.
- **Trace/telemetry cost.** The per-turn faculty-trace must stay cheap (in-memory, structured, sampled
  if needed) so instrumentation never becomes the latency it is meant to measure.
- **Thrash in the mode switch (Phase 7).** A salience-driven switch can oscillate. Mitigation: transient
  switching with hysteresis + an instrumented thrash detector (Part 19's failure mode, made observable).
- **Neuromodulation coupling (Phase 5).** Global gain touches many faculties at once; a bad `Bhaav`
  signal could degrade everything together. Mitigation: neutral-gain default, bounded ranges, and
  per-consumer opt-in so `Bhaav` is additive, never a single point of failure.

---

### Sections written

| Section | Content | Lines |
|---|---|---|
| Header + thesis | purpose, thesis, how sections fit, anchors | 1–27 |
| **A** | Faculty map — 29+ faculties → brain system → state → principle → gap → phase (6 sub-tables + read-out) | 29–111 |
| **B** | The two contracts — Freshness (`Fresh<T>`, horizons, legal moves, change-detection) + Firing (`Enrichment`, gate rule, EVC, instrumentation) | 113–228 |
| **C** | Four missing systems — `Dwar`, `Sanchalan`, `Bhaav`, staged `Manthan` (brain basis, interface, afferents/efferents, what it removes) | 230–341 |
| **D** | Phased plan — Phases 0–15 (0–7 the core rebuild; 8 tuning; 9–15 quality → robustness → self-repair → perception → action → personalization → ship), each with goal / files / deps / deliverables / acceptance / in-app verification | 343–639 |
| **E** | Risks & sequencing — invariants that must not break (§E.1 opens with the research-grounding invariant), sequencing rationale, pre-phase proofs, cross-cutting risks | 641–716 |

The file is `docs/BRAIN-ROADMAP.md`.
