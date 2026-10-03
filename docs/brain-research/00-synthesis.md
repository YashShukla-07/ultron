# Synthesis · The deepest design principles for Vyom's brain — and what AI brains get wrong

> Capstone of the 24-part brain-research study (see [README.md](README.md)). This distils the whole study into the principles that should most shape Vyom's redevelopment, and names the places where AI cognitive architectures — Vyom's current one included — most often diverge from the brain. Unlike Parts 1–24 it is not a region dossier, so it does not follow the 13-section template; instead it is organised as **principles → AI failure modes → priority order**. Every principle is anchored to a primary source *and* to the dossier that treats it in full: follow either for the evidence.

**How to read this.** Each of the 13 principles below names (a) the neuroscience, with its anchor paper linked inline, (b) the home dossier(s) with the complete treatment, and (c) the concrete rule for Vyom. Part B is the mirror image: the recurring ways software "brains" break, each pointing back to the principle that fixes it. Part C orders the fixes by leverage against [`BRAIN.md`](../BRAIN.md)'s gap analysis. The complete, categorised source list is in §Sources at the end.

---

## Part A — The 13 deepest design principles

### 1. Be a prediction machine, not a reactor
The most general fact about the brain: each level **predicts** the level below and passes **only the residual error** upward, rather than re-transmitting the raw signal ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79)); at the limit this is cast as a single imperative to minimise prediction error / free energy ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). It shows up concretely as cerebellar forward models (Part [7](07-cerebellum.md)), sensory predictive coding and self-cancellation (Part [13](13-sensory-cortices.md)), and the plasticity rules of Part [22](22-learning-plasticity.md). **For Vyom:** every faculty should hold an expectation and surface the deviation. Converting Vyom's reactive faculties to *predict → compare → flag-the-error* is the single highest-leverage change, and the precondition for most of the principles below.

### 2. Never serve a stale percept as "now" (the Freshness Contract)
No reading is current: vision reaches cortex ~70 ms late and categorisation takes ~150 ms, so the brain **extrapolates to the present or integrates over a brief postdictive window** rather than treating delayed data as live ([Thorpe et al. 1996](https://www.nature.com/articles/381520a0); [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036)); it cancels self-caused input and signals **change, not steady state** (Part [13](13-sensory-cortices.md)). **For Vyom:** every reading is `(value, t_sensed, t_received, source, reliability)`; extrapolate or re-sample, never re-assert; emit on change; cancel self-effects but flag deviations from them. *This is the direct, principled fix for the `Jagat` stale-battery bug.*

### 3. Build the steering wheel: arbitration beats capability
The brain's most common failure mode is not a broken module but the **wrong network in control**. A dedicated salience-driven switch (right fronto-insular cortex) transiently reassigns control between the internal (default-mode) and external (central-executive) systems ([Sridharan, Levitin & Menon 2008](https://www.pnas.org/doi/10.1073/pnas.0800005105)), the core of the triple-network model ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); Part [19](19-brain-networks-switching.md)). **For Vyom:** one arbiter owns mode selection (task / internal / reorient), fires transiently on a change in relevance, enforces anticorrelation between modes, and is instrumented. *This is the audit's central "no steering wheel" finding, restated in neuroscience.*

### 4. Gate everything; be default-closed
Nothing in the brain is on an open bus. Thalamus gates what reaches cortex and can switch it off in burst mode (Part [5](05-thalamus.md)); the basal ganglia hold actions under tonic **default inhibition** and *release* only the selected one, with an explicit hyperdirect **stop** (Part [6](06-basal-ganglia.md)); conscious access requires crossing an **ignition** threshold ([Dehaene & Changeux 2011](https://www.semanticscholar.org/paper/The-Global-Neuronal-Workspace-Model-of-Conscious-to-Dehaene-Changeux/950908ac5f6bf4d69f30367b682d610c30083521); Part [23](23-consciousness.md)). **For Vyom:** a `Dwar` gate plus a default-closed Firing Contract — faculties stay silent unless salience, relevance or error opens them; selection releases one option and inhibits the rest; a first-class stop path can cancel in flight.

### 5. One priority field, read by all; relevance gates salience
A single topographic map fuses **bottom-up salience with top-down relevance**, and its peak drives both covert attention and the eye-movement system — one map, many consumers ([Bisley & Goldberg 2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)); salient-but-irrelevant items are actively **suppressed**, not merely out-competed ([Gottlieb, Kusunoki & Goldberg 1998](https://www.nature.com/articles/35135); Part [15](15-parietal-attention.md)). **For Vyom:** `Dhyaan` maintains one ranked field (`salience × relevance`) that feeds both attention and `Kara`'s next action; a loud event does **not** win on salience alone. *This is the fix for notification/keyword hijack.*

### 6. Learn from error, gate by relevance, and always pair with pruning
Three laws that must operate together: update on **reward prediction error**, not raw outcome ([Schultz, Dayan & Montague 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35); Part [20](20-reward-system.md)); **gate** plasticity by relevance/neuromodulation with eligibility traces for delayed credit (the three-factor rule, Parts [1](01-neuron-synapse-glia.md), [22](22-learning-plasticity.md)); and pair every strengthening with **homeostatic downscaling / pruning**, or the system saturates and forgets ([Turrigiano 2008](https://www.cell.com/fulltext/S0092-8674(08)01298-1); [Tononi & Cirelli 2014](https://centerforsleepandconsciousness.psychiatry.wisc.edu/wp-publications/rn309/); Part [21](21-sleep-memory.md)). **For Vyom:** PlanCache / Playbook / `Sadhana` learn on prediction error, gated by value, with a normalising/pruning counterpart built into every loop — never reinforce-only.

### 7. A protected offline mode: consolidate, abstract, prune, maintain
Memory is captured fast and labile in the moment, then integrated slowly and stably **offline**, by replaying experience in an input-free state ([Wilson & McNaughton 1994](https://www.weizmann.ac.il/brain-sciences/labs/ulanovsky/sites/neurobiology.labs.ulanovsky/files/uploads/wilson_mcnaughton_reactivationofhippocampalensembleactivity_science_1994.pdf); [Diekelmann & Born 2010](https://www.nature.com/articles/nrn2762); Parts [8](08-hippocampus-mtl.md), [21](21-sleep-memory.md)). The "resting" brain is in fact running the default-mode network — doing autobiography, prospection and simulation, not idling (Part [18](18-default-mode-network.md)). **For Vyom:** idle `Manthan` replays **tagged** episodes into `Gyan`, downscales/prunes, runs housekeeping, and does prospection — never truly idle, always interruptible by the arbiter.

### 8. Two-stage, two-store memory with graceful degradation
Fast one-shot episodic learning (hippocampus) hands off to slow, interleaved semantic learning (neocortex), avoiding catastrophic interference (Part [8](08-hippocampus-mtl.md)); the semantic store is an amodal **hub-and-spoke** concept system that degrades **specific-before-general** — "Labrador → dog → animal" ([Patterson, Nestor & Rogers 2007](https://www.nature.com/articles/nrn2277); Part [16](16-temporal-semantic-memory.md)). **For Vyom:** keep `Smriti` (episodic, time-and-context bound) and `Gyan` (semantic, timeless) distinct; recognise on invariant identity and de-duplicate surfaces into one concept; under low support, answer **more generally** rather than fabricate a confident specific.

### 9. Fast gist, then recurrent refinement; parallel streams
A cheap, largely feedforward pass yields a usable gist in ~150 ms; recurrence is spent **only where input is ambiguous**, adding the last, hardest cases ([Kar et al. 2019](https://www.nature.com/articles/s41593-019-0392-5); [Thorpe et al. 1996](https://www.nature.com/articles/381520a0)); and "what" (identity/meaning) runs in a stream separate from "how/where" (action) (Parts [13](13-sensory-cortices.md), [15](15-parietal-attention.md), [16](16-temporal-semantic-memory.md)). **For Vyom:** triage on a fast tier and escalate only hard cases (the Powertrain tiers); keep recognition and action-guidance pipelines separate (the vision model vs the cua driver).

### 10. One global state that broadcasts the single winner
A limited-capacity workspace **broadcasts** winning content to all modules, balancing integration with differentiation; most computation stays parallel and local, and only the bottleneck content goes global ([Dehaene & Changeux 2011](https://www.semanticscholar.org/paper/The-Global-Neuronal-Workspace-Model-of-Conscious-to-Dehaene-Changeux/950908ac5f6bf4d69f30367b682d610c30083521); [Tononi et al. 2016](https://philpapers.org/rec/TONIIT-2); Part [23](23-consciousness.md)). **For Vyom:** one coherent global state (`Antahkarana`) with an ignition threshold that keeps routine work local, plus a **reportable self-model** for honest status and uncertainty. *(Scope: this is functional/access integration only — no claim about phenomenal experience.)*

### 11. Embodied value and homeostatic set-points
Behaviour exists to defend regulated set-points (Part [4](04-hypothalamus.md)); interoception continuously predicts the body's state and tags it with value and affect (Part [10](10-insula.md)), with threat/relevance tagged by the amygdala (Part [9](09-amygdala.md)); and value is computed **relative to need and to the current range**, not on an absolute scale (Part [20](20-reward-system.md)). **For Vyom:** a needs controller that compares *measured vs predicted* internal state — resources, latency, error rate, user satisfaction — and lets that state set mode and urgency, so relevance is need-gated (a low battery makes power-related input salient and nothing else does).

### 12. Separate self from other; never let fluency stand in for truth
The brain keeps a dedicated model of **other** minds (right TPJ: beliefs, intentions) held apart from the self-model ([Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8); Parts [15](15-parietal-attention.md), [18](18-default-mode-network.md)); and fluent, grammatical, **empty** speech is a recognised lesion, not a sign of understanding (Wernicke's aphasia in the dual-stream model — [Hickok & Poeppel 2007](https://www.nature.com/articles/nrn2113); Part [17](17-language-areas.md)). **For Vyom:** a first-class user-model separate from the self-model (`PeopleTool`/`Sampark`); `Vaani` renders language but does not arbitrate truth; gate confident output on grounded support, since the language layer can be perfectly fluent and wrong.

### 13. Self-monitor every output before it commits — and repair, not just detect
A dedicated loop lets the brain hear and check itself against intent; sever it and you get **conduction aphasia** — errors the patient can detect but not fix ([Hickok & Poeppel 2007](https://www.nature.com/articles/nrn2113); Part [17](17-language-areas.md)) — while the cerebellum compares predicted against actual outcomes continuously and corrects (Part [7](07-cerebellum.md)). **For Vyom:** route every outgoing utterance/action back through comprehension against the original intent (`Samiksha`), with an explicit **repair** path. Detect *and* fix before commit; never detect-and-ship. Apply the Expected-Value-of-Control rule (Part [11](11-cingulate-acc.md)) so this check is spent where it pays, not on every trivial turn.

---

## Part B — What AI brains (including Vyom's current one) most often get wrong

The recurring gaps between the brain and typical AI cognitive architectures. Each maps to a principle above.

1. **Poll-and-cache instead of a Freshness Contract.** Treating a cached reading as "now" — no age, no extrapolation, no change-detection → the whole class of stale-data bugs (the `Jagat` battery flip). → Principle 2.
2. **No steering wheel.** Faculties fire ad hoc; nothing owns "which mode drives." A strong engine with no arbitration — exactly the brain's commonest failure class. → Principle 3.
3. **React instead of predict.** Passing raw signal upward rather than prediction error; no top-down expectation anywhere → misses the brain's single most general principle. → Principle 1.
4. **Reinforce-only learning.** Loops that strengthen on raw success, never on prediction error, and never prune or downscale → over-fit the familiar, saturate, and forget. → Principle 6.
5. **Everything is "conscious" / global.** No ignition threshold and no gating → the shared bus thrashes, routine work competes with the novel, and there is no default-closed quiet. → Principles 4, 10.
6. **One flat memory.** Episodic and semantic conflated; no offline consolidation; add-only with no pruning; recognition on surface form not invariant identity → unbounded growth, falling signal, brittle matching. → Principles 7, 8.
7. **Fluency mistaken for correctness.** Letting the language model also be the arbiter of truth; shipping fluent, ungrounded output → confident hallucination (the Wernicke trap). → Principles 12, 13.
8. **Salience without relevance.** Attention = loudest / most-recent event → hijacked by every notification; no priority field gating salience by goal. → Principle 5.
9. **No self-monitor, or detect-without-repair.** Output never re-checked against intent before commit, or errors detected and emitted anyway (the conduction trap). → Principle 13.
10. **Silent failures and no instrumentation.** Swallowed errors, no logging of what was *not* attended, no arbitration-health metrics → blind spots (neglect) and stuck/thrash modes go unseen. → Principles 3, 5.
11. **No self/other separation.** Conflating what Vyom knows with what the user knows → telling users what they just said, or assuming they can see what only Vyom sees. → Principle 12.
12. **Idle means halted.** No productive default mode → no consolidation, no pruning, no prospection, a stale self-model, and no learning between tasks. → Principles 7, 10.

---

## Part C — Priority order for Vyom (mapping to the roadmap)

From [`BRAIN.md`](../BRAIN.md)'s gap analysis, the fixes in rough order of leverage:

1. **Freshness Contract** across `Jagat`/`Netra`/`Vaani` (Principle 2) — fixes the known perception-staleness defects. *Phase 0.*
2. **The steering wheel** — a salience-driven arbiter (`Dhyaan`/`Kavach` + a mode switch generalising the Powertrain `Route`) (Principle 3). *The central structural gap.*
3. **`Dwar` thalamic gate + Firing Contract**, default-closed (Principle 4). *Phase 1.*
4. **Predict-and-flag** retrofit of reactive faculties, plus the `Sanchalan` forward model (Principles 1, 13) — the missing cerebellar/predictive layer.
5. **`Bhaav` neuromodulation layer** (NE / ACh / 5-HT / arousal) setting gain and mode (Principles 4, 5, 11) — a system the gap analysis lists as missing.
6. **Learning hygiene** — RPE-based, relevance-gated, pruning-paired loops (Principle 6), consolidated offline in `Manthan` (Principle 7).
7. **Integration + self-model** — one global state and honest self-report (Principles 10, 13).

The through-line: Vyom already has strong faculties. The brain's lesson is that **faithfulness comes from the connective tissue** — freshness, gating, arbitration, prediction, and offline hygiene — far more than from any single faculty. Build the tissue, and the existing engine finally gets a steering wheel.

---

## Sources

The anchor paper for each principle is linked inline above and treated in full, with its complete reference list, in the home dossier. The load-bearing primary sources, grouped by principle cluster:

**Prediction & free energy (P1)**
- [Rao & Ballard 1999 — predictive coding](https://www.nature.com/articles/nn0199_79)
- [Friston 2010 — the free-energy principle](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)

**Freshness & timing (P2, P9)**
- [Thorpe, Fize & Marlot 1996 — speed of visual processing](https://www.nature.com/articles/381520a0)
- [Eagleman & Sejnowski 2000 — motion/postdiction](https://www.science.org/doi/10.1126/science.287.5460.2036)
- [Kar et al. 2019 — recurrence for hard recognition](https://www.nature.com/articles/s41593-019-0392-5)

**Arbitration & networks (P3)**
- [Menon 2011 — triple-network model](https://pubmed.ncbi.nlm.nih.gov/21908230/)
- [Sridharan, Levitin & Menon 2008 — rFIC as the switch](https://www.pnas.org/doi/10.1073/pnas.0800005105)

**Gating, priority & attention (P4, P5)**
- [Bisley & Goldberg 2010 — priority map in parietal cortex](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)
- [Gottlieb, Kusunoki & Goldberg 1998 — relevance gates salience in LIP](https://www.nature.com/articles/35135)

**Learning, value & homeostasis (P6, P11)**
- [Schultz, Dayan & Montague 1997 — reward prediction error](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)
- [Turrigiano 2008 — homeostatic synaptic scaling](https://www.cell.com/fulltext/S0092-8674(08)01298-1)
- [Tononi & Cirelli 2014 — synaptic homeostasis (SHY)](https://centerforsleepandconsciousness.psychiatry.wisc.edu/wp-publications/rn309/)

**Offline mode & consolidation (P7)**
- [Wilson & McNaughton 1994 — hippocampal replay](https://www.weizmann.ac.il/brain-sciences/labs/ulanovsky/sites/neurobiology.labs.ulanovsky/files/uploads/wilson_mcnaughton_reactivationofhippocampalensembleactivity_science_1994.pdf)
- [Diekelmann & Born 2010 — the memory function of sleep](https://www.nature.com/articles/nrn2762)

**Memory stores (P8)**
- [Patterson, Nestor & Rogers 2007 — hub-and-spoke semantic memory](https://www.nature.com/articles/nrn2277)

**Global integration (P10)**
- [Dehaene & Changeux 2011 — global neuronal workspace](https://www.semanticscholar.org/paper/The-Global-Neuronal-Workspace-Model-of-Conscious-to-Dehaene-Changeux/950908ac5f6bf4d69f30367b682d610c30083521)
- [Tononi, Boly, Massimini & Koch 2016 — integrated information](https://philpapers.org/rec/TONIIT-2)

**Self/other & language (P12, P13)**
- [Saxe & Kanwisher 2003 — theory of mind at the TPJ](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)
- [Hickok & Poeppel 2007 — dual-stream language (Wernicke's / conduction)](https://www.nature.com/articles/nrn2113)

---

**Citation caveats.** This is a synthesis part: it introduces **no new sources**. Every link above is the anchor paper used — and verified — in its home dossier (Parts 1–24), where the full, categorised reference list and any per-source caveats live. Each principle also deliberately spans several parts; the inline "Part N" cross-references point to the complete treatment and its sources. Two links carried from home dossiers were **not re-opened in this session** and are flagged there rather than here: Seth & Bayne 2022 (Part [23](23-consciousness.md)) — not load-bearing for any principle above — and the paywalled originals noted in each dossier's caveats, which are linked via publisher landing pages or hosted copies as stated in those parts.
