# Part 22 · E.22: Neuroplasticity & learning rules (Hebbian, STDP, homeostatic, predictive coding)

> Brain-research study for Vyom's brain redevelopment. This is Part 22 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the **rule-level** spec: *how* synapses change. It underlies every learning loop Vyom has — PlanCache, Playbook, `Sadhana`, `Manthan` — and ties together the reward signal (Part 20) and offline consolidation (Part 21).

**The core idea.** The brain's learning is a few simple local rules, held in balance. Six findings matter most for a software brain:

- **Hebbian / STDP: timing-dependent association.** If a presynaptic spike *precedes* a postsynaptic one by tens of ms, the synapse strengthens (LTP); if it *follows*, it weakens (LTD) — "cells that fire together wire together," made precise and first shown in neocortex and then in cultured hippocampal neurons ([Markram et al. 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213); [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)), on the LTP foundation of [Bliss & Lømo 1973](https://www.moscalab.org/s/Bliss-and-Lomo-1973.pdf).
- **Pure Hebbian learning is unstable.** Positive feedback drives runaway potentiation; it *needs* a stabiliser ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178)).
- **Homeostatic plasticity provides that stabiliser.** Synaptic scaling adjusts *all* of a neuron's synapses up or down to hold a target firing rate — keeping the network stable while still plastic ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)) — and the LTP/LTD threshold itself slides with recent activity ([Bienenstock, Cooper & Munro 1982](https://www.jneurosci.org/content/2/1/32); [Abraham 2008](https://www.nature.com/articles/nrn2356)).
- **Learning is gated by a third factor.** Hebbian coincidence sets an *eligibility trace*; a neuromodulator (dopamine = RPE, Part 20) decides whether and how it's consolidated — three-factor learning, solving delayed credit assignment ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); [Gerstner et al. 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)).
- **The textbook pairwise rule may be the special case.** At physiological calcium, classic pairwise STDP largely disappears and plasticity needs bursts/high rates; a **calcium-control** rule unifies the cases, and a dendritic plateau can write a memory in **one shot** (BTSP) ([Inglebert et al. 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117); [Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109); [Bittner et al. 2017](https://www.science.org/doi/10.1126/science.aan3846)).
- **The overarching objective may be prediction-error minimisation.** Feedback carries predictions, feedforward carries residual errors; the brain learns by reducing surprise, and feedback circuits may locally **approximate backprop** ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b); [Lillicrap et al. 2020](https://www.nature.com/articles/s41583-020-0277-3)).

---

## 1. Identity & location (the rules, not a region)

| Rule | Mechanism | Where / source |
|---|---|---|
| **LTP / LTD** | NMDA-dependent, Ca²⁺-triggered strengthening/weakening | Hippocampus ([Bliss & Lømo 1973](https://www.moscalab.org/s/Bliss-and-Lomo-1973.pdf)), cortex |
| **STDP** | Sign & size set by pre/post spike order and lag | Neocortex ([Markram 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213)); cultured synapses ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)) |
| **Calcium-control / BTSP** | Ca²⁺ level sets LTP vs LTD; a plateau gives one-shot learning | [Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109); [Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846) |
| **Homeostatic / synaptic scaling** | Multiplicative up/down-scaling to a firing-rate set-point | Cortical pyramidal neurons ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)) |
| **Three-factor (neuromodulated)** | Hebbian eligibility × dopamine/ACh/NE gate | Striatum (B.6, Part 20), cortex ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full)) |
| **Metaplasticity (BCM)** | The LTP/LTD threshold itself slides with recent activity | [Bienenstock, Cooper & Munro 1982](https://www.jneurosci.org/content/2/1/32); [Abraham 2008](https://www.nature.com/articles/nrn2356) |
| **Predictive coding** | Minimise top-down-prediction vs bottom-up-input error | Cortical hierarchies ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79)) |

## 2. Micro: cellular basis

- **Coincidence detection.** The NMDA receptor is a molecular AND-gate (presynaptic glutamate *and* postsynaptic depolarisation), making LTP associative; Ca²⁺ magnitude sets LTP vs LTD, formalised in the calcium-control model ([Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)).
- **Asymmetric STDP window.** ~±20 ms, causal (pre→post) potentiates, anti-causal depresses — the synapse learns *temporal order*, i.e. prediction ([Markram 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213); [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)).
- **⚠️ But the pairwise rule is fragile.** At physiological extracellular Ca²⁺ (~1.3–1.5 mM), classic pairwise STDP does **not** occur; plasticity returns only with postsynaptic bursts or high rates, so the textbook rule may be a slice artifact ([Inglebert et al. 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117)).
- **One-shot, non-Hebbian plasticity.** A single dendritic plateau potential potentiates inputs active *seconds* before or after it, forming a place field in one trial — behavioural-timescale synaptic plasticity ([Bittner et al. 2017](https://www.science.org/doi/10.1126/science.aan3846)).
- **Scaling is multiplicative.** Homeostatic scaling multiplies all weights by a common factor, preserving *relative* strengths (and thus learned content) while fixing the total — the same arithmetic as sleep downscaling (SHY, Part 21; [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
- **Eligibility trace.** A synapse tagged by coincident activity stays "eligible" for seconds; a later neuromodulator converts eligibility into lasting change — bridging the gap between action and delayed reward ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); [Gerstner et al. 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf); Part 20).

## 3. Meso: what the rules compute together

1. **Association + prediction.** STDP strengthens connections from events that *predict* later ones — the circuit learns the temporal structure of its input ([Markram 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213); [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)).
2. **Stability–plasticity balance.** Fast Hebbian change + slow homeostatic normalisation = learn new things without erasing old ones or saturating ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
3. **Gated consolidation.** Not everything that coincides is learned; a relevance/reward signal gates which eligible traces persist (three-factor; [Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); B.6, Part 20).
4. **Sliding threshold (metaplasticity).** Recent high activity raises the bar for further LTP, preventing runaway and tuning sensitivity, the heart of BCM ([Bienenstock, Cooper & Munro 1982](https://www.jneurosci.org/content/2/1/32); [Abraham 2008](https://www.nature.com/articles/nrn2356)).
5. **Hierarchical error minimisation.** Each level predicts the level below; only the *error* propagates up; learning adjusts predictions to shrink future error, and feedback may approximate the gradient ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Lillicrap et al. 2020](https://www.nature.com/articles/s41583-020-0277-3)).

## 4. Macro: role for the whole mind

- **One substrate, many memories.** The same local rules implement perceptual learning, skill (B.6, B.7), episodic binding (C.8) and semantic abstraction (D.16) — differing by *where* and *what gates* them.
- **Predictive coding as a unifying frame.** Perception, action and learning all reduce to minimising prediction error (free energy); it recurs in sensory cortex (D.13), the cerebellum (B.7) and reward (Part 20) ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).
- **Credit assignment is the hard problem both fields share.** The brain solves delayed, deep credit assignment with eligibility traces + neuromodulators and with feedback that approximates backprop — the same problem AI solves with gradients ([Gerstner et al. 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf); [Lillicrap et al. 2020](https://www.nature.com/articles/s41583-020-0277-3)).
- **Learning is multi-timescale.** Milliseconds (STDP), seconds (eligibility, BTSP), minutes–hours (consolidation, Part 21), and developmental (critical periods, D.13).

## 5. FIRING: when and why plasticity engages

| Rule | Engages when | Source |
|---|---|---|
| LTP (strengthen) | Pre precedes post within ~20 ms (bursts/high-Ca² at physiological levels) | [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464); [Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117) |
| LTD (weaken) | Post precedes pre | [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464) |
| BTSP (one-shot) | A dendritic plateau near (±seconds) the input | [Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846) |
| Homeostatic scaling | Firing rate drifts from set-point (slow, hours+) | [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950) |
| Threshold slide (BCM) | After sustained high/low activity | [Bienenstock 1982](https://www.jneurosci.org/content/2/1/32); [Abraham 2008](https://www.nature.com/articles/nrn2356) |
| Three-factor consolidation | Eligibility trace **and** neuromodulator present | [Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full) |
| Predictive-coding update | Prediction error ≠ 0 | [Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79) |

**Why plasticity fires.** On *coincidence with correct temporal order* (or a plateau), gated by *relevance*, against a slow *homeostatic/metaplastic* backdrop — and, at the system level, in proportion to *prediction error*. Perfectly predicted, irrelevant, or saturated input produces little change.

## 6. WIRING: what plasticity connects

Plasticity is not a pathway but a property of synapses throughout the brain. Its control signals come from: local activity (Hebbian/STDP/BTSP), the cell's own rate history (homeostatic/metaplastic, [Abraham 2008](https://www.nature.com/articles/nrn2356)), neuromodulators broadcasting relevance/reward/arousal (A.2, Part 20), and top-down predictions from higher cortex (predictive coding; D.13). Its targets are the weights of every circuit described in Parts 5–20.

## 7. Neuromodulation & state dependence

- **Dopamine** gates reward-relevant plasticity (three-factor; Part 20); **acetylcholine** gates attention-relevant encoding and sets encode-vs-consolidate mode (A.2, C.8); **noradrenaline** flags surprise/arousal ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full)).
- **Sleep** runs the homeostatic/downscaling arm (SHY, Part 21).
- **Prior activity sets the threshold.** Metaplasticity means the *same* input produces LTP or LTD depending on recent history ([Abraham 2008](https://www.nature.com/articles/nrn2356)).
- **Critical periods** open and close plasticity windows via inhibitory maturation (D.13).

## 8. Plasticity & learning rule (the rule itself)

- **Combine fast + slow.** Fast associative change needs a slow stabiliser or it is useless ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
- **Tag-and-capture / BTSP.** Weakly-tagged synapses can be consolidated if a strong (plasticity-related-protein-producing) event occurs nearby in time; a single plateau can capture inputs active seconds earlier — behavioural-timescale learning ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)).
- **Gate, don't learn everything.** Relevance/reward decides what sticks, over a seconds-wide eligibility window ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); Part 20).
- **Calcium as the common currency.** The sign and size of change track postsynaptic Ca²⁺ relative to two thresholds, unifying rate-, timing- and burst-dependence ([Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)).

## 9. Failure modes

| Condition | Rule failure | What it reveals |
|---|---|---|
| **Runaway potentiation / epilepsy** | Hebbian positive feedback without homeostasis or a sliding threshold | Pure associative learning is unstable ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Bienenstock 1982](https://www.jneurosci.org/content/2/1/32)) |
| **Catastrophic forgetting (AI)** | New learning overwrites old weights | No stability mechanism / no protected consolidation (Parts 8, 21); a core gap biological credit assignment avoids ([Lillicrap 2020](https://www.nature.com/articles/s41583-020-0277-3)) |
| **Saturation** | All weights maxed, no capacity for new learning | Missing downscaling/metaplasticity ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950); [Abraham 2008](https://www.nature.com/articles/nrn2356)) |
| **Learning noise** | Ungated plasticity consolidates irrelevant coincidences | Without a relevance gate, the system learns garbage ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); Part 20) |
| **Over-strong priors** | Prediction dominates input; hallucination | Predictive coding with too much top-down weight ignores the world ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)) |

## 10. COMPUTATIONAL PRINCIPLE

1. **Local, associative, timing-dependent learning** (STDP) — strengthen predictive connections.
2. **A stabiliser is mandatory** — pair every Hebbian rule with homeostatic normalisation and a sliding (metaplastic) threshold.
3. **Preserve relative structure while rescaling** (multiplicative scaling keeps content, fixes totals).
4. **Gate plasticity by relevance** (three-factor) — learn what matters, not every coincidence.
5. **Eligibility traces + plateaus** for delayed and one-shot credit assignment.
6. **Calcium/threshold as a unifying currency** for the various rules.
7. **Prediction-error minimisation** as the system-wide objective, with top-down priors balanced against bottom-up evidence.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for every Vyom learning loop)

| Brain mechanism | Vyom design rule |
|---|---|
| **Associative, order-aware updates** | Learn associations with *direction/order* (this cue → that good outcome), not mere co-occurrence — STDP learns "A predicts B," not "A and B happened" ([Markram 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213); [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)). PlanCache keys should encode predictive antecedents. |
| **Always pair plastic with homeostatic** | Every additive learning loop (PlanCache/Playbook reinforcement, `Sadhana` dataset growth) **must** be paired with a normalising/pruning counterpart ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)). Reinforcing-only loops run away or saturate. The rule-level twin of the SHY/pruning lesson (Part 21). |
| **Sliding threshold (metaplasticity)** | Make the learning rate adapt to recent change: after rapid updating raise the bar for further change to avoid thrash; where things are stable, stay sensitive ([Bienenstock 1982](https://www.jneurosci.org/content/2/1/32); [Abraham 2008](https://www.nature.com/articles/nrn2356)). This also ties to volatility-driven learning rate (C.11). |
| **Multiplicative rescale preserves content** | When renormalising weights, scale **proportionally** so relative rankings (the learned content) survive — don't clip or reset ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)). |
| **Gate learning by relevance (three-factor)** | A coincidence is written to long-term stores **only** when a relevance/reward signal (`Kavach`/value, Part 20) also fires. Set an **eligibility trace** at the moment of action, consolidate it when the outcome's value arrives ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); [Gerstner 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)). |
| **Allow one-shot writes for salient events** | Don't require many repetitions to learn something important: a single high-salience episode can be written immediately (the BTSP analogue), then stabilised or pruned later ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)). |
| **Stability–plasticity by design** | Protect old knowledge explicitly (slow semantic store `Gyan`, replay-based rehearsal in `Manthan`, Part 21) so new learning doesn't overwrite it — the direct fix for catastrophic forgetting ([Lillicrap 2020](https://www.nature.com/articles/s41583-020-0277-3)). |
| **Predictive coding as the architecture** | Make *predict-then-learn-from-error* the default everywhere: `Jagat`/`Netra` predict the next reading and pass only the error (D.13); `Sanchalan` predicts action outcomes (B.7); the planner predicts the result of a plan and updates on the gap ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). |
| **Balance priors vs evidence** | Weight top-down expectation against bottom-up evidence by *reliability*; too-strong priors = confident hallucination (the over-prior trap, Part 17), too-weak = no stability ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). |
| **Don't trust one rule** | The textbook pairwise-STDP rule may not hold in vivo; prefer rate/burst/calcium-threshold-style rules and validate empirically ([Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117); [Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)). |

**The stability–plasticity lesson for Vyom.** The brain's single most important learning insight is that *you cannot have a pure Hebbian learner* — it saturates and forgets. Every effective learning system pairs fast associative change with slow homeostatic stabilisation and a sliding threshold, gates change by relevance, and protects consolidated knowledge. Any Vyom loop that only strengthens is, at the rule level, the same bug as a network with no homeostasis.

**Firing preconditions.** Update on correct-order coincidence or a salient plateau; consolidate only when a relevance/reward gate also fires; set eligibility now and resolve credit when the outcome lands; always run a normalising/pruning counter-process with a sliding threshold; propagate prediction error, not raw signal; weight priors against evidence by reliability.

**Common simplification mistakes**
1. Reinforce-only learning with no normalisation/pruning → runaway, saturation (no homeostasis/metaplasticity).
2. Co-occurrence without order/direction → learns correlation, not prediction.
3. Ungated plasticity → consolidates irrelevant coincidences (learning noise).
4. No eligibility trace → can't assign credit for delayed outcomes.
5. New learning overwriting old with no protection → catastrophic forgetting.
6. Fixed learning rate (no metaplasticity/volatility adaptation) → thrash or sluggishness.
7. Requiring many repetitions for everything (no one-shot path for salient events).
8. Priors overwhelming evidence (or vice-versa) → hallucination or instability.

## 12. Open questions & novel findings

- ⚠️ **Is STDP the real in-vivo rule**, or an in-vitro special case of rate/voltage/burst/calcium-dependent plasticity? At physiological Ca²⁺ the pairwise rule largely vanishes ([Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117); [Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)).
- ⚠️ **Does the brain do backprop?** Approximations exist (predictive coding, feedback alignment, NGRAD) but exact backprop is biologically implausible; feedback-driven local error signals may suffice ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Lillicrap et al. 2020](https://www.nature.com/articles/s41583-020-0277-3)).
- ⚠️ **Is the free-energy principle falsifiable / useful**, or too general? ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).
- 🔬 **Behavioural-timescale plasticity (BTSP)** as a one-shot, non-Hebbian rule, and tag-and-capture linking trivial events to salient ones ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)).
- 🔬 **Three-factor / dendritic rules** as the biological route to credit assignment that AI is now borrowing ([Frémaux & Gerstner 2016](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full); [Lillicrap 2020](https://www.nature.com/articles/s41583-020-0277-3); Part 20).

## 13. Sources

**Hebbian / STDP / LTP**
- [Bliss & Lømo 1973 (LTP discovery)](https://www.moscalab.org/s/Bliss-and-Lomo-1973.pdf)
- [Markram et al. 1997 (STDP in neocortex)](https://www.science.org/doi/abs/10.1126/science.275.5297.213)
- [Bi & Poo 1998 (STDP window)](https://www.jneurosci.org/content/18/24/10464)
- [Inglebert et al. 2020 (STDP at physiological Ca²⁺)](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117)
- [Graupner & Brunel 2012 (calcium-based plasticity)](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)
- [Bittner et al. 2017 (BTSP, one-shot)](https://www.science.org/doi/10.1126/science.aan3846)

**Stability, homeostasis & metaplasticity**
- [Turrigiano 2008 (synaptic scaling)](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)
- [Abbott & Nelson 2000 (synaptic plasticity: taming the beast)](https://www.nature.com/articles/nn1100_1178)
- [Bienenstock, Cooper & Munro 1982 (BCM theory)](https://www.jneurosci.org/content/2/1/32)
- [Abraham 2008 (metaplasticity)](https://www.nature.com/articles/nrn2356)

**Three-factor / credit assignment**
- [Frémaux & Gerstner 2016 (three-factor rules)](https://www.frontiersin.org/articles/10.3389/fncir.2015.00085/full)
- [Gerstner et al. 2018 (eligibility traces)](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)
- [Lillicrap et al. 2020 (backpropagation and the brain)](https://www.nature.com/articles/s41583-020-0277-3)

**Predictive coding / free energy**
- [Rao & Ballard 1999 (predictive coding)](https://www.nature.com/articles/nn0199_79)
- [Friston 2010 (free-energy principle)](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)

---

**Citation caveats.**
- **Bi & Poo 1998** (*J. Neurosci.* 18:10464) and **Bienenstock, Cooper & Munro 1982** (*J. Neurosci.* 2:32–48) link to open full text; **Markram et al. 1997** (*Science* 275:213) links via its DOI.
- **Turrigiano 2008** (*Cell* 135:422–435) and **Friston 2010** (*Nat. Rev. Neurosci.* 11:127–138) link to Semantic Scholar entries; **Abbott & Nelson 2000** (*Nat. Neurosci.* 3:1178), **Abraham 2008** (*Nat. Rev. Neurosci.* 9:387) and **Lillicrap et al. 2020** (*Nat. Rev. Neurosci.* 21:335–346) and **Rao & Ballard 1999** (*Nat. Neurosci.* 2:79–87) link to Nature pages (abstracts open).
- **Inglebert et al. 2020** (*PNAS* 117:33639) and **Graupner & Brunel 2012** (*PNAS* 109:3991) link to PNAS PDFs; **Bittner et al. 2017** (*Science* 357:1033) via DOI; **Frémaux & Gerstner 2016** (*Front. Neural Circuits* 9:85) and **Gerstner et al. 2018** (*Front. Neural Circuits* 12:53) link to open full text/PDF.
- **Bliss & Lømo 1973** (*J. Physiol.* 232:331) links to a hosted PDF. Hebb (1949) is textbook.
