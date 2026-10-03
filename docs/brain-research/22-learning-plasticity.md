# Part 22 · E.22: Neuroplasticity & learning rules (Hebbian, STDP, homeostatic, predictive coding)

> Brain-research study for Vyom's brain redevelopment. This is Part 22 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the **rule-level** spec: *how* synapses change. It underlies every learning loop Vyom has — PlanCache, Playbook, `Sadhana`, `Manthan` — and ties together the reward signal (Part 20) and offline consolidation (Part 21).

**The core idea.** The brain's learning is a few simple local rules, held in balance. Five findings matter most for a software brain:

- **Hebbian / STDP: timing-dependent association.** If a presynaptic spike *precedes* a postsynaptic one by tens of ms, the synapse strengthens (LTP); if it *follows*, it weakens (LTD) — "cells that fire together wire together," made precise ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)).
- **Pure Hebbian learning is unstable.** Positive feedback drives runaway potentiation; it *needs* a stabiliser ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178)).
- **Homeostatic plasticity provides that stabiliser.** Synaptic scaling adjusts *all* of a neuron's synapses up or down to hold a target firing rate — keeping the network stable while still plastic ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
- **Learning is gated by a third factor.** Hebbian coincidence sets an *eligibility trace*; a neuromodulator (dopamine = RPE, Part 20) decides whether and how it's consolidated — three-factor learning, solving delayed credit assignment.
- **The overarching rule may be prediction-error minimisation.** Feedback carries predictions, feedforward carries residual errors; the brain learns by reducing surprise — predictive coding / the free-energy principle ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).

---

## 1. Identity & location (the rules, not a region)

| Rule | Mechanism | Where |
|---|---|---|
| **LTP / LTD** | NMDA-dependent, Ca²⁺-triggered strengthening/weakening | Hippocampus (Bliss & Lømo 1973), cortex, everywhere |
| **STDP** | Sign & size set by pre/post spike order and lag | Cultured & cortical synapses ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)) |
| **Homeostatic / synaptic scaling** | Multiplicative up/down-scaling to a firing-rate set-point | Cortical pyramidal neurons ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)) |
| **Three-factor (neuromodulated)** | Hebbian eligibility × dopamine/ACh/NE gate | Striatum (B.6, Part 20), cortex |
| **Metaplasticity (BCM)** | The LTP/LTD threshold itself slides with recent activity | Bienenstock–Cooper–Munro 1982; Abraham |
| **Predictive coding** | Minimise top-down-prediction vs bottom-up-input error | Cortical hierarchies ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79)) |

## 2. Micro: cellular basis

- **Coincidence detection.** The NMDA receptor is a molecular AND-gate (presynaptic glutamate *and* postsynaptic depolarisation), making LTP associative; Ca²⁺ magnitude sets LTP vs LTD.
- **Asymmetric STDP window.** ~±20 ms, causal (pre→post) potentiates, anti-causal depresses — the synapse learns *temporal order*, i.e. prediction ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)).
- **Scaling is multiplicative.** Homeostatic scaling multiplies all weights by a common factor, preserving *relative* strengths (and thus learned content) while fixing the total — the same arithmetic as sleep downscaling (SHY, Part 21; [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
- **Eligibility trace.** A synapse tagged by coincident activity stays "eligible" for seconds; a later neuromodulator converts eligibility into lasting change — bridging the gap between action and delayed reward (Frémaux & Gerstner 2016; Part 20).

## 3. Meso: what the rules compute together

1. **Association + prediction.** STDP strengthens connections from events that *predict* later ones — the circuit learns the temporal structure of its input ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)).
2. **Stability–plasticity balance.** Fast Hebbian change + slow homeostatic normalisation = learn new things without erasing old ones or saturating ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)).
3. **Gated consolidation.** Not everything that coincides is learned; a relevance/reward signal gates which eligible traces persist (three-factor; B.6, Part 20).
4. **Sliding threshold (metaplasticity).** Recent high activity raises the bar for further LTP, preventing runaway and tuning sensitivity (BCM).
5. **Hierarchical error minimisation.** Each level predicts the level below; only the *error* propagates up; learning adjusts predictions to shrink future error ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).

## 4. Macro: role for the whole mind

- **One substrate, many memories.** The same local rules implement perceptual learning, skill (B.6, B.7), episodic binding (C.8) and semantic abstraction (D.16) — differing by *where* and *what gates* them.
- **Predictive coding as a unifying frame.** Perception, action and learning all reduce to minimising prediction error (free energy); it recurs in sensory cortex (D.13), the cerebellum (B.7) and reward (Part 20) ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).
- **Learning is multi-timescale.** Milliseconds (STDP), seconds (eligibility), minutes–hours (consolidation, Part 21), and developmental (critical periods, D.13).

## 5. FIRING: when and why plasticity engages

| Rule | Engages when | Source |
|---|---|---|
| LTP (strengthen) | Pre precedes post within ~20 ms | [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464) |
| LTD (weaken) | Post precedes pre | [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464) |
| Homeostatic scaling | Firing rate drifts from set-point (slow, hours+) | [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950) |
| Three-factor consolidation | Eligibility trace **and** neuromodulator present | Part 20; Frémaux & Gerstner 2016 |
| Predictive-coding update | Prediction error ≠ 0 | [Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79) |

**Why plasticity fires.** On *coincidence with correct temporal order*, gated by *relevance*, against a slow *homeostatic* backdrop — and, at the system level, in proportion to *prediction error*. Perfectly predicted, irrelevant, or saturated input produces little change.

## 6. WIRING: what plasticity connects

Plasticity is not a pathway but a property of synapses throughout the brain. Its control signals come from: local activity (Hebbian/STDP), the cell's own rate history (homeostatic), neuromodulators broadcasting relevance/reward/arousal (A.2, Part 20), and top-down predictions from higher cortex (predictive coding; D.13). Its targets are the weights of every circuit described in Parts 5–20.

## 7. Neuromodulation & state dependence

- **Dopamine** gates reward-relevant plasticity (three-factor; Part 20); **acetylcholine** gates attention-relevant encoding and sets encode-vs-consolidate mode (A.2, C.8); **noradrenaline** flags surprise/arousal.
- **Sleep** runs the homeostatic/downscaling arm (SHY, Part 21).
- **Critical periods** open and close plasticity windows via inhibitory maturation (D.13).

## 8. Plasticity & learning rule (the rule itself)

- **Combine fast + slow.** Fast associative change needs a slow stabiliser or it is useless ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178)).
- **Tag-and-capture.** Weakly-tagged synapses can be consolidated if a strong (plasticity-related-protein-producing) event occurs nearby in time — behavioural tagging links trivial events to salient ones.
- **Gate, don't learn everything.** Relevance/reward decides what sticks (Part 20).

## 9. Failure modes

| Condition | Rule failure | What it reveals |
|---|---|---|
| **Runaway potentiation / epilepsy** | Hebbian positive feedback without homeostasis | Pure associative learning is unstable ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178)) |
| **Catastrophic forgetting (AI)** | New learning overwrites old weights | No stability mechanism / no protected consolidation (Parts 8, 21) |
| **Saturation** | All weights maxed, no capacity for new learning | Missing downscaling/scaling ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)) |
| **Learning noise** | Ungated plasticity consolidates irrelevant coincidences | Without a relevance gate, the system learns garbage (Part 20) |
| **Over-strong priors** | Prediction dominates input; hallucination | Predictive coding with too much top-down weight ignores the world ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)) |

## 10. COMPUTATIONAL PRINCIPLE

1. **Local, associative, timing-dependent learning** (STDP) — strengthen predictive connections.
2. **A stabiliser is mandatory** — pair every Hebbian rule with homeostatic normalisation.
3. **Preserve relative structure while rescaling** (multiplicative scaling keeps content, fixes totals).
4. **Gate plasticity by relevance** (three-factor) — learn what matters, not every coincidence.
5. **Eligibility traces** for delayed credit assignment.
6. **Sliding thresholds (metaplasticity)** to prevent runaway and tune sensitivity.
7. **Prediction-error minimisation** as the system-wide objective, with top-down priors balanced against bottom-up evidence.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for every Vyom learning loop)

| Brain mechanism | Vyom design rule |
|---|---|
| **Associative, order-aware updates** | Learn associations with *direction/order* (this cue → that good outcome), not mere co-occurrence — STDP learns "A predicts B," not "A and B happened" ([Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)). PlanCache keys should encode predictive antecedents. |
| **Always pair plastic with homeostatic** | Every additive learning loop (PlanCache/Playbook reinforcement, `Sadhana` dataset growth) **must** be paired with a normalising/pruning counterpart ([Abbott & Nelson 2000](https://www.nature.com/articles/nn1100_1178); [Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)). Reinforcing-only loops run away or saturate. This is the rule-level twin of the SHY/pruning lesson (Part 21). |
| **Multiplicative rescale preserves content** | When renormalising weights, scale **proportionally** so relative rankings (the learned content) survive — don't clip or reset ([Turrigiano 2008](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)). |
| **Gate learning by relevance (three-factor)** | A coincidence is written to long-term stores **only** when a relevance/reward signal (`Kavach`/value, Part 20) also fires. Set an **eligibility trace** at the moment of action, consolidate it when the outcome's value arrives — this is how to credit a decision whose payoff comes later (Frémaux & Gerstner 2016). |
| **Metaplasticity / sliding threshold** | Make the learning rate adapt to recent change: after rapid updating, raise the bar for further change to avoid thrash; where things are stable, stay sensitive (BCM analogue). |
| **Stability–plasticity by design** | Protect old knowledge explicitly (slow semantic store `Gyan`, replay-based rehearsal in `Manthan`, Part 21) so new learning doesn't overwrite it — the direct fix for catastrophic forgetting. |
| **Predictive coding as the architecture** | Make *predict-then-learn-from-error* the default everywhere: `Jagat`/`Netra` predict the next reading and pass only the error (D.13); `Sanchalan` predicts action outcomes (B.7); the planner predicts the result of a plan and updates on the gap. Only the surprise flows up ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); [Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). |
| **Balance priors vs evidence** | Weight top-down expectation against bottom-up evidence by *reliability*; too-strong priors = confident hallucination (the Wernicke/over-prior trap, Part 17), too-weak = no stability ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)). |

**The stability–plasticity lesson for Vyom.** The brain's single most important learning insight is that *you cannot have a pure Hebbian learner* — it saturates and forgets. Every effective learning system pairs fast associative change with slow homeostatic stabilisation, gates change by relevance, and protects consolidated knowledge. Any Vyom loop that only strengthens is, at the rule level, the same bug as a network with no homeostasis.

**Firing preconditions.** Update on correct-order coincidence; consolidate only when a relevance/reward gate also fires; set eligibility now and resolve credit when the outcome lands; always run a normalising/pruning counter-process; propagate prediction error, not raw signal; weight priors against evidence by reliability.

**Common simplification mistakes**
1. Reinforce-only learning with no normalisation/pruning → runaway, saturation (no homeostasis).
2. Co-occurrence without order/direction → learns correlation, not prediction.
3. Ungated plasticity → consolidates irrelevant coincidences (learning noise).
4. No eligibility trace → can't assign credit for delayed outcomes.
5. New learning overwriting old with no protection → catastrophic forgetting.
6. Fixed learning rate (no metaplasticity) → thrash or sluggishness.
7. Priors overwhelming evidence (or vice-versa) → hallucination or instability.

## 12. Open questions & novel findings

- ⚠️ **Is STDP the real in-vivo rule**, or an in-vitro special case of rate/voltage/burst-dependent plasticity? (Debated; Lisman & Spruston.)
- ⚠️ **Does the brain do backprop?** Approximations exist (predictive coding, feedback alignment, NGRAD) but exact backprop is biologically implausible ([Rao & Ballard 1999](https://www.nature.com/articles/nn0199_79); Lillicrap et al. 2020).
- ⚠️ **Is the free-energy principle falsifiable / useful**, or too general? ([Friston 2010](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)).
- 🔬 **Behavioural tagging / synaptic tag-and-capture** linking trivial events to salient ones within a time window.
- 🔬 **Dendritic & three-factor rules** as the biological route to credit assignment that AI is now borrowing (Part 20).

## 13. Sources

**Hebbian / STDP**
- [Bi & Poo 1998 (STDP)](https://www.jneurosci.org/content/18/24/10464)

**Stability & homeostasis**
- [Turrigiano 2008 (synaptic scaling)](https://www.semanticscholar.org/paper/The-Self-Tuning-Neuron:-Synaptic-Scaling-of-Turrigiano/55545a6e5f99e8b02df3335b762ae7307c489950)
- [Abbott & Nelson 2000 (taming the beast)](https://www.nature.com/articles/nn1100_1178)

**Predictive coding / free energy**
- [Rao & Ballard 1999 (predictive coding)](https://www.nature.com/articles/nn0199_79)
- [Friston 2010 (free-energy principle)](https://www.semanticscholar.org/paper/The-free-energy-principle:-a-unified-brain-theory-Friston/1ed6a4a10589618d4f26350f1a296ee767ceff6b)

---

**Citation caveats.**
- **Bi & Poo 1998** links to the open *J. Neurosci.* full text (18:10464–10472).
- **Turrigiano 2008** (*Cell* 135:422–435) and **Friston 2010** (*Nat. Rev. Neurosci.* 11:127–138) link to Semantic Scholar entries; originals paywalled.
- **Abbott & Nelson 2000** (*Nat. Neurosci.* 3:1178–1183) and **Rao & Ballard 1999** (*Nat. Neurosci.* 2:79–87) link to Nature pages (abstracts open).
- **Bliss & Lømo 1973** (LTP), **Markram et al. 1997** (STDP in neocortex), **Bienenstock, Cooper & Munro 1982** (BCM/metaplasticity), **Frémaux & Gerstner 2016** (three-factor rules), **Abraham 2008** (metaplasticity), and **Lillicrap et al. 2020** (backprop and the brain) are cited as named background without separate links. Hebb (1949) is textbook.
