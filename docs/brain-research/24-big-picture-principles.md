# Part 24 · E.24: Cross-cutting principles for a faithful software brain

> Brain-research study for Vyom's brain redevelopment. This is Part 24 of 24 — the last dossier before the [synthesis](00-synthesis.md). The method and the 13-section template are described in [README.md](README.md). The earlier parts each dissected one structure; this one names the **principles that recur across all of them** and that a faithful software brain must implement system-wide. Citations here point back to where each principle was established.

**The core idea.** The brain is not a bag of modules; it is a small set of **organising principles** instantiated everywhere. Five run through every prior part:

- **The brain predicts; it does not merely react.** Every level sends predictions down and errors up ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79), [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b); Parts 7, 13, 22).
- **Representations are stale, and the brain knows it.** Perception compensates for delay; it never treats delayed data as "now" ([Thorpe 1996](https://www.nature.com/articles/381520a0), [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036); Part 13).
- **Everything is gain-controlled and gated.** Attention, arousal and neuromodulators set what gets through and how strongly ([Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136); Parts 2, 5, 13, 15).
- **Learning is error-driven, relevance-gated, and paired with pruning** ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35), [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950); Parts 20–22).
- **Arbitration beats capability.** Flexible behaviour comes from *switching the right network in at the right time*, not from strong modules ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); Part 19).

---

## 1. The predictive brain

The single most general principle: **the brain is a prediction machine.** Feedback connections carry predictions, feedforward connections carry residual error, and the system acts to minimise surprise ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). It recurs as: cerebellar forward models (B.7), sensory predictive coding and reafference cancellation (D.13), reward *prediction* error (Part 20), and language prediction (D.17).

**Vyom rule.** Default to *predict → compare → send only the error*. Each faculty holds an expectation and surfaces the deviation, not the raw stream. Most of Vyom's current faculties *react*; converting them to predict-and-flag is the deepest single upgrade.

## 2. Freshness: no percept is "now"

Every reading is already old, and the brain either **extrapolates** to the present or **integrates** over a short window — never serves delayed data as current ([Thorpe 1996](https://www.nature.com/articles/381520a0); [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036); Part 13). It also cancels self-caused input and signals **change, not steady state** ([Ulanovsky 2003](https://www.nature.com/articles/nn1032); [Schneider 2014](https://www.nature.com/articles/nature13724)).

**Vyom rule.** The Freshness Contract (established in Parts 1, 4, 7, 10, 13): every sensor value carries `(value, t_sensed, t_received, source, reliability)`; extrapolate or re-sample, never present stale as now; emit on change; cancel self-caused effects but flag deviations. This is the direct fix for the `Jagat` battery bug.

## 3. Oscillations, timing & binding

The brain uses **rhythms to route and bind.** Feedforward rides theta/gamma, feedback rides beta ([Bastos 2015](https://doi.org/10.1016/j.neuron.2014.12.018), D.13); phase relationships bind distributed features into one object; sleep's slow-oscillation↔spindle↔ripple nesting times consolidation ([Diekelmann & Born 2010](https://www.nature.com/articles/nrn2762), Part 21). Timing *is* information — STDP learns order on a ±20 ms window ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464), Part 22).

**Vyom rule.** Separate channels for bottom-up ("what I observe") and top-down ("what I expect"); bind related events by a shared tag/time-window into one coherent workspace item (Part 23); schedule phases (encode vs consolidate) rather than doing everything continuously.

## 4. Gain control, attention & salience

Nothing in the brain is passed at fixed gain. **Divisive normalization** sets competitive gain across vision, attention and multisensory fusion ([Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136), D.13); a **priority map** fuses bottom-up salience with top-down relevance ([Bisley & Goldberg 2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf), D.15); a **salience network** decides what matters and switches control ([Menon & Uddin 2010](https://www.semanticscholar.org/paper/Saliency,-switching,-attention-and-control:-a-model-Menon-Uddin/7fd8bee2d3a38b29ae2228466d3431a34c7ae240), Part 19).

**Vyom rule.** One priority field = salience × relevance, read by both attention and action; relevance **gates** salience (fix for notification hijack); amplify the attended stream and suppress the rest.

## 5. Gating & default-closed flow

Information does not flow freely. The **thalamus** gates almost all input to cortex (B.5); the **basal ganglia** are default-inhibitory and *release* selected actions (B.6); **conscious access** requires crossing an ignition threshold (Part 23). The brain is default-closed, opening specific channels on demand.

**Vyom rule.** `Dwar` (thalamic gate) and a default-closed Firing Contract: faculties stay quiet unless salience/relevance/error opens them; selection works by releasing one option and inhibiting competitors, with an explicit stop path (B.6).

## 6. Hierarchy with parallel streams

Processing is **hierarchical** (fast feedforward gist, then recurrent refinement; [Kar 2019](https://www.nature.com/articles/s41593-019-0392-5), D.13) and split into **parallel streams** — ventral "what" vs dorsal "where/how" (D.13, D.15, D.16), comprehension vs production (D.17). Depth is spent where input is ambiguous, not uniformly.

**Vyom rule.** Fast cheap pass for triage (Powertrain fast tier); escalate to a heavier pass only for ambiguous inputs; keep identity/recognition pipelines separate from action-guidance pipelines.

## 7. Learning: error-driven, gated, and pruned

Three laws together (Parts 20–22): learn from **prediction error** not raw outcome ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)); **gate** plasticity by relevance/reward (three-factor, eligibility traces); and **pair every strengthening with homeostatic downscaling/pruning** or the system saturates and forgets ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950); [Tononi & Cirelli 2014](https://centerforsleepandconsciousness.psychiatry.wisc.edu/wp-publications/rn309/)).

**Vyom rule.** PlanCache/Playbook/`Sadhana` update on RPE, gated by value, and every loop has a normalising/pruning counterpart run offline in `Manthan` (Part 21). No reinforce-only loops.

## 8. Offline consolidation & two-stage memory

Fast, labile hippocampal capture in the moment; slow, stable neocortical integration offline, via **replay** during a protected input-free state ([Wilson & McNaughton 1994](https://www.weizmann.ac.il/brain-sciences/labs/ulanovsky/sites/neurobiology.labs.ulanovsky/files/uploads/wilson_mcnaughton_reactivationofhippocampalensembleactivity_science_1994.pdf); [Diekelmann & Born 2010](https://www.nature.com/articles/nrn2762); Parts 8, 21). The default mode is *productive* — self-modelling, consolidation, prospection (Part 18).

**Vyom rule.** Fast episodic `Smriti` → abstracted semantic `Gyan`, promoted during idle `Manthan`; idle time runs consolidation, pruning, housekeeping and prospection — never truly idle.

## 9. Homeostasis & embodied value

Behaviour serves **regulated set-points** (B.4); the body's state is sensed (interoception, C.10) and tags everything with value and affect (C.9). Value is relative to **need and range**, not absolute (Parts 4, 20).

**Vyom rule.** A needs/homeostatic controller comparing measured vs predicted internal state (resources, latency, user satisfaction); interoceptive signals set mode and urgency; value is contextual.

## 10. Arbitration: the steering wheel

The brain's most common *failure* is not a broken module but **broken arbitration** — the wrong network in control ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); Part 19). A dedicated **salience-driven switch** (right fronto-insula) transiently reassigns control between internal (DMN) and external-executive (CEN) modes ([Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)).

**Vyom rule.** Build the steering wheel: one arbiter that owns mode selection (task-execution / internal / reorient), fires transiently on relevance change, enforces anticorrelation, and is instrumented for stuck/thrash/mis-salience failures. This is the audit's central missing piece.

## 11. Integration: one global state

A limited-capacity **global workspace** broadcasts the winning content to all modules ([Dehaene & Changeux 2011](https://www.semanticscholar.org/paper/The-Global-Neuronal-Workspace-Model-of-Conscious-to-Dehaene-Changeux/950908ac5f6bf4d69f30367b682d610c30083521), Part 23), balancing **integration and differentiation** ([Tononi 2016](https://philpapers.org/rec/TONIIT-2)). Most work is parallel and local; only the bottleneck is global.

**Vyom rule.** One coherent global state (`Antahkarana`) that broadcasts the single current winner; an ignition threshold keeps routine work local; a reportable self-model enables honest status and uncertainty.

## 12. Robustness, redundancy & graceful degradation

The brain degrades **gracefully**: bilateral comprehension survives unilateral damage (D.17); semantic knowledge fades specific-before-general ([Patterson 2007](https://www.nature.com/articles/nrn2277), D.16); multiple reference frames and reliability-weighted fusion tolerate noisy inputs (D.13, D.15). Lesions reveal separable, individually-degradable parts.

**Vyom rule.** Redundant sources fused by reliability; answers degrade specific→general under low support (never confident fabrication); subsystems fail soft and announce reduced capability rather than crashing or faking.

## 13. Self/other, and honest self-report

The brain keeps a **separate model of other minds** (TPJ, D.15) distinct from the self-model (DMN, Part 18), and fluency is **not** correctness — fluent empty speech is a known lesion (Wernicke's, D.17).

**Vyom rule.** A first-class user-model separate from Vyom's self-model; language renders but does not arbitrate truth; every outgoing utterance is re-checked against intent and grounded support before commit; report state and confidence honestly.

## Sources

This part consolidates the sources of Parts 1–23; the anchor citations are linked inline above. Key cross-cutting references:
- Prediction: [Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79), [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)
- Freshness: [Thorpe 1996](https://www.nature.com/articles/381520a0), [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036)
- Gain/attention: [Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136), [Bisley & Goldberg 2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)
- Arbitration: [Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/), [Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)
- Learning: [Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35), [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950), [Tononi & Cirelli 2014](https://centerforsleepandconsciousness.psychiatry.wisc.edu/wp-publications/rn309/)
- Integration: [Dehaene & Changeux 2011](https://www.semanticscholar.org/paper/The-Global-Neuronal-Workspace-Model-of-Conscious-to-Dehaene-Changeux/950908ac5f6bf4d69f30367b682d610c30083521), [Tononi et al. 2016](https://philpapers.org/rec/TONIIT-2)

---

**Citation caveats.** This is a synthesis part; all links were verified in their home dossiers (Parts 1–23). No new sources are introduced. Where a principle spans several parts, the inline cross-references (e.g. "Part 13", "B.7") point to the full treatment and its complete source list.
