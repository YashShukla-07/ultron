# Part 04 · B.4: Hypothalamus (homeostasis and drives)

> Brain-research study for Vyom's brain redevelopment. This is Part 4 of 24. The method and the 13-section template are described in [README.md](README.md).

**The core idea.** The hypothalamus is a set of parallel need-controllers (energy, water, temperature, stress, sleep, reproduction, social behaviour, sickness). Each one senses the body, compares it with a target, and acts through three channels at once: **hormones, the autonomic nervous system, and motivated behaviour** ([Saper & Lowell 2014](https://www.cell.com/current-biology/fulltext/S0960-9822(14)01299-8)).

The most important finding of the last decade for this project is that **these controllers are predictive, not reactive**. Hunger neurons switch off when food is *seen*, before any is eaten. Thirst neurons switch off when drinking *starts*, minutes before the blood changes. Both then check the prediction against the slower ground truth ([Chen 2015](https://knightlab.ucsf.edu/publications); [Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)). That is the brain's answer to the stale-data problem: **use a fast, provisional prediction, label it as a prediction, and reconcile it with slow ground truth.**

---

## 1. Identity & location

The hypothalamus is a small, evolutionarily ancient region below the thalamus, wrapped around the third ventricle. It controls energy metabolism, fluid balance, temperature, sleep and wake, stress responses and reproduction ([Saper & Lowell 2014](https://www.cell.com/current-biology/fulltext/S0960-9822(14)01299-8)).

| Region | Key populations | Job |
|---|---|---|
| **Arcuate nucleus (ARC)** | AgRP/NPY (hunger), POMC (satiety) | Energy balance ([Sternson 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3970718/)) |
| **Preoptic area (POA)** | Warm-sensitive BDNF/PACAP cells ([Tan 2016](https://www.cell.com/fulltext/S0092-8674(16)31079-0)); MnPO thirst; VLPO sleep; MPOA galanin parenting cells ([Wu 2014](https://dash.harvard.edu/handle/1/13454702?show=full)); VMPO sickness cells ([Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)) | Temperature, sleep, fluid, social care, illness |
| **Subfornical organ (SFO)** (a circumventricular organ outside the blood–brain barrier) | Thirst neurons that sample blood directly | Fluid balance ([Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)) |
| **Paraventricular nucleus (PVN)** | CRH (stress), oxytocin, vasopressin | Stress axis, autonomic output ([Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)) |
| **Ventromedial hypothalamus (VMH)** | VMHvl Esr1 cells (aggression) ([Lin 2011](https://www.nature.com/articles/nature09736)); VMHdm SF1 cells (defence) ([Kennedy 2020](https://www.nature.com/articles/s41586-020-2728-4)) | Social and defensive states |
| **Suprachiasmatic nucleus (SCN)** | Clock neurons **plus astrocytes** | Master circadian clock ([Hastings 2018](https://www.nature.com/articles/s41583-018-0026-z)) |
| **Lateral hypothalamus / TMN** | Orexin, MCH, histamine | Arousal (see A.2, B.3) |
| **Dorsomedial hypothalamus (DMH)** | DMH^PDYN cells | Food-anticipation timing ([AgRP circadian 2023](https://www.nature.com/articles/s41593-023-01482-6)) |

## 2. Micro: cell types, signalling, motifs

- **Neuropeptides dominate.** Most hypothalamic cells release a peptide (AgRP, NPY, CRH, oxytocin, orexin, galanin, PACAP) alongside a fast transmitter. Peptides come from dense-core vesicles, diffuse beyond the synapse, act through GPCRs, and have **effects that last much longer** than fast synaptic transmission ([van den Pol 2012](https://www.semanticscholar.org/paper/Neuropeptide-Transmission-in-Brain-Circuits-Pol/369acb249a59bb8ddb02ed2ea5625ac7b82e56b1)).
- **Opponent pairs.**
  - AgRP (hunger) vs POMC (satiety) in the arcuate. Both are reset by food cues ([Chen 2015](https://knightlab.ucsf.edu/publications)).
  - Attack vs mating neurons in VMHvl: **neurons active during attack are inhibited during mating** ([Lin 2011](https://www.nature.com/articles/nature09736)).
- **Labelled-line populations.** Small, molecularly defined groups each dedicated to one need:
  - about 300 AgRP neurons carry hunger's suppression of pain ([Alhadeff 2018](https://www.sciencedaily.com/releases/2018/03/180322125024.htm));
  - BDNF/PACAP cells sense warmth ([Tan 2016](https://www.cell.com/fulltext/S0092-8674(16)31079-0));
  - QRFP "Q neurons" trigger torpor ([Takahashi 2020](https://gwern.net/doc/cryonics/2020-takahashi-2.pdf)).
- **Direct blood sampling.** Circumventricular organs such as the SFO lack a blood–brain barrier, so they read the blood directly ([Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)).
- **Paracrine immune sensing.** During infection, non-neuronal cells release immune signals that activate nearby VMPO neurons ([Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)).
- **Glia as clockmakers.** An astrocyte-only Cry1 clock is enough to restore circadian behaviour in otherwise clockless mice ([Brancaccio 2019](https://www.sciencedaily.com/releases/2019/01/190110141818.htm)).

## 3. Meso: what local circuits compute

**1. Predict, then verify (anticipatory homeostasis)**

- **Hunger.**
  - Seeing or smelling food shuts AgRP neurons off **within seconds**, often before a single bite ([Chen et al. 2015](https://knightlab.ucsf.edu/publications)).
  - The cue-driven drop is *provisional*. Post-ingestive, nutritive signals are what actually control AgRP activity ([Su et al. 2017](https://pmc.ncbi.nlm.nih.gov/articles/PMC5724395/)).
  - Calories in the gut inhibit AgRP neurons **in proportion to the calories**, through serotonin, CCK and PYY. Leptin acts **slowly, over hours** ([Beutler et al. 2017](https://www.cell.com/neuron/fulltext/S0896-6273(17)30912-1)).
- **Thirst.** SFO neurons combine fast signals from the mouth during eating and drinking with blood composition. That gives them a prediction of fluid balance **tens of minutes ahead**, which they use to decide when to start and stop drinking ([Zimmerman et al. 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)).
- **Timing.** AgRP neurons combine *when past meals happened* with current need to **predict circadian feeding time**. This depends on the SCN and on DMH^PDYN neurons ([AgRP circadian feeding 2023](https://www.nature.com/articles/s41593-023-01482-6)).

**2. Drive as a teaching signal**

- AgRP activity is **aversive**: mice avoid it, and switching it off conditions a preference for flavours and places. Thirst neurons behave the same way. Hunger and thirst therefore work as **negative-valence teaching signals** that train the animal toward whatever relieves them ([Betley et al. 2015](https://www.nature.com/articles/nature14416)).
- ⚠️ The opposite has also been reported. Brief AgRP stimulation *before* food is available drives feeding for **tens of minutes** afterwards, by potentiating food's reward value ([Chen et al. 2016](https://elifesciences.org/articles/18640)).
- When a food cue inhibits AgRP, that inhibition is what **guides learning** of cue-triggered food seeking ([Berrios et al. 2021](https://www.nature.com/articles/s41586-021-03729-3)).

**3. Persistent internal states as attractors**

- VMHvl population activity forms an **approximate line attractor**. Position along it encodes how intense and how persistent aggressiveness is ([Nair et al. 2023](https://www.researchgate.net/publication/366912613_An_approximate_line_attractor_in_the_hypothalamus_encodes_an_aggressive_state)).
- Holographic optogenetics gives causal evidence ([Vinograd et al. 2024](https://www.nature.com/articles/s41586-024-07915-x)):
  - stimulation *along* the attractor is **integrated** and persists;
  - stimulation *off* the attractor quickly relaxes back.
- The attractor **requires neuropeptide signalling** ([Cell 2024](https://www.cell.com/cell/fulltext/S0092-8674(24)00906-1)).
- VMH^SF1 neurons hold a **persistent, stimulus-specific defensive state** on timescales "orders of magnitude longer" than cortical working memory ([Kennedy et al. 2020](https://www.nature.com/articles/s41586-020-2728-4)).

**4. Arbitration between drives**

- Hunger, via AgRP neurons, suppresses competing drives (thirst, anxiety, innate fear, social interaction), **often only when food is actually available** ([Burnett et al. 2016](https://www.semanticscholar.org/paper/Hunger-Driven-Motivational-State-Competition-Burnett-Li/e9d0733b6ee90b41f82c9254d76a5f1101ef0d70)).
- Hunger suppresses **inflammatory (chronic) pain but not acute pain**, via NPY acting in the parabrachial nucleus ([Alhadeff et al. 2018](https://www.sciencedaily.com/releases/2018/03/180322125024.htm)). Priority is graded: a strong need overrides a weaker one but **never silences a life-threatening alarm**.

## 4. Macro: role for the whole mind

The hypothalamus decides **what the organism currently needs**, and therefore **what is valuable right now**. It sets the motivational context for the striatum, VTA, amygdala and PFC.

It acts on three output channels at once ([Saper & Lowell 2014](https://www.cell.com/current-biology/fulltext/S0960-9822(14)01299-8); [Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)):
- **Endocrine:** pituitary control of the stress, thyroid and growth axes, plus oxytocin and vasopressin.
- **Autonomic:** through brainstem and spinal pre-autonomic neurons.
- **Behavioural:** motivated actions such as feeding, drinking, fighting, parenting, seeking warmth or shade, and sleeping.

It is a set of **survival circuits**: blueprints that organise flexible, goal-directed behaviour around needs ([Sternson 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3970718/)). It also adds **context** to stress: PVN CRH neurons encode whether a stressor is **controllable**, and that shifts the animal between escape and freezing ([Daviu et al. 2020](https://www.nature.com/articles/s41593-020-0591-0)).

## 5. FIRING: when and why

| Population | Baseline | Evoked (and *why*) | Timescale |
|---|---|---|---|
| AgRP | Rises with energy deficit | **Drops within seconds** at food cues (a prediction); held down by gut calories; reset by leptin over hours ([Chen 2015](https://knightlab.ucsf.edu/publications); [Beutler 2017](https://www.cell.com/neuron/fulltext/S0896-6273(17)30912-1)) | s (cue) → min (gut) → h (leptin) |
| SFO thirst | Tracks blood osmolality | Drops at drinking onset (an oral prediction), then is checked against blood ([Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)) | s → tens of min |
| PVN CRH | Low | **Rises *before* escape**; scales with how controllable the stress is ([Daviu 2020](https://www.nature.com/articles/s41593-020-0591-0)) | s to min |
| VMHvl / VMH^SF1 | Low | Persistent, integrating activity during and after social or threat encounters ([Nair 2023](https://www.researchgate.net/publication/366912613_An_approximate_line_attractor_in_the_hypothalamus_encodes_an_aggressive_state); [Kennedy 2020](https://www.nature.com/articles/s41586-020-2728-4)) | Minutes (attractor) |
| Warm-sensitive POA | Low | Ambient warmth via skin sensors → heat defence ([Tan 2016](https://www.cell.com/fulltext/S0092-8674(16)31079-0)) | s to min |
| VMPO sickness cells | Silent | Immune signals → fever and loss of appetite ([Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)) | Hours |
| SCN | Rhythmic | Light entrains it; it paces every other clock ([Hastings 2018](https://www.nature.com/articles/s41583-018-0026-z)) | ~24 h |
| Q neurons | Silent | Activation → **days** of hypothermic, hypometabolic torpor ([Takahashi 2020](https://gwern.net/doc/cryonics/2020-takahashi-2.pdf)) | Days |

**The pattern behind the table:** every need-controller runs on **at least two clocks at once**. One is fast and predictive (cues, mouth, gut); the other is slow and authoritative (blood, fat stores, immune state).

## 6. WIRING: inputs and outputs

**Inputs (what it listens to)**
- **Blood**, sampled directly through circumventricular organs ([Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)).
- **Hormones:** leptin from fat ([Pinto 2004](https://www.semanticscholar.org/paper/Rapid-Rewiring-of-Arcuate-Nucleus-Feeding-Circuits-Pinto-Roseberry/d7a8609782c9caee77eb9194c49ecc2ea733d66e)); gut 5-HT, CCK and PYY ([Beutler 2017](https://www.cell.com/neuron/fulltext/S0896-6273(17)30912-1)).
- **Skin temperature** ([Tan 2016](https://www.cell.com/fulltext/S0092-8674(16)31079-0)).
- **Immune signals** ([Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)).
- **Visceral signals** relayed from the brainstem NTS and PB (see B.3).
- **Sensory cues** about food, water and conspecifics; these are its predictive inputs ([Chen 2015](https://knightlab.ucsf.edu/publications)).
- **Light**, to the SCN.
- **Limbic and cortical input** (amygdala, hippocampus, PFC) that shapes the stress response ([Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)).

**Outputs (what it drives)**
- The **pituitary**: magnocellular cells release oxytocin and vasopressin into the posterior pituitary; parvocellular cells send releasing hormones to the anterior pituitary ([Saper & Lowell 2014](https://www.cell.com/current-biology/fulltext/S0960-9822(14)01299-8)).
- **Pre-autonomic brainstem and spinal** targets.
- **Arousal systems**: orexin and histamine projections (see A.2).
- **Motivation and valence circuits**. AgRP axons fan out to many targets that together coordinate feeding ([Sternson 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3970718/)), including the PBN, where hunger suppresses pain ([Alhadeff 2018](https://www.sciencedaily.com/releases/2018/03/180322125024.htm)).

## 7. Neuromodulation & state dependence

- **The hypothalamus is itself a neuromodulatory source**, through orexin, histamine and its many neuropeptides ([van den Pol 2012](https://www.semanticscholar.org/paper/Neuropeptide-Transmission-in-Brain-Circuits-Pol/369acb249a59bb8ddb02ed2ea5625ac7b82e56b1)). Its persistent states depend on neuropeptides ([Cell 2024](https://www.cell.com/cell/fulltext/S0092-8674(24)00906-1)).
- **Gut serotonin**, a peripheral source, is part of the calorie signal to AgRP neurons ([Beutler 2017](https://www.cell.com/neuron/fulltext/S0896-6273(17)30912-1)).
- **State gates behaviour.**
  - Hunger wins against fear and social drives only when food is actually available ([Burnett 2016](https://www.semanticscholar.org/paper/Hunger-Driven-Motivational-State-Competition-Burnett-Li/e9d0733b6ee90b41f82c9254d76a5f1101ef0d70)).
  - The circadian phase set by the SCN gates when AgRP neurons expect food ([AgRP circadian 2023](https://www.nature.com/articles/s41593-023-01482-6)).
- **Chronic stress** remodels the HPA circuitry, which overlaps with memory and reward circuits ([Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)).

## 8. Plasticity & learning rule

- **Need-driven synaptic plasticity.** Fasting activation of AgRP neurons **requires NMDA receptors**, and it comes with **new dendritic spines and more excitatory input** ([Liu et al. 2012](https://www.cell.com/neuron/fulltext/S0896-6273(12)00031-1)). The hunger circuit physically rewires with need.
- **Hormonal rewiring.** In leptin-deficient mice, giving leptin **normalises arcuate synapse numbers within 6 hours, before food intake changes** ([Pinto et al. 2004](https://www.semanticscholar.org/paper/Rapid-Rewiring-of-Arcuate-Nucleus-Feeding-Circuits-Pinto-Roseberry/d7a8609782c9caee77eb9194c49ecc2ea733d66e)).
- **Teaching-signal learning.** Relief of a need (AgRP inhibition) reinforces whatever actions and cues preceded it ([Betley 2015](https://www.nature.com/articles/nature14416); [Berrios 2021](https://www.nature.com/articles/s41586-021-03729-3)).
- **Learning the schedule.** Restricted feeding times re-entrain the daily AgRP rhythm and create food-anticipatory behaviour ([AgRP circadian 2023](https://www.nature.com/articles/s41593-023-01482-6)).
- **Experience memory in the stress axis.** CRH neurons hold a physiological memory of positive and negative experiences ([Nat Commun 2023](https://www.nature.com/articles/s41467-023-44163-5)).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Congenital leptin deficiency** | No leptin, so the brain reads "starving" regardless of actual fat stores → hyperphagia and severe early obesity ([Montague et al. 1997](https://www.semanticscholar.org/paper/Congenital-leptin-deficiency-is-associated-with-in-Montague-Farooqi/9b9a0fa13fdf421efef7ca00d29b270e3e624d3c)) | A **missing ground-truth sensor** makes the controller act on a permanently wrong estimate of state |
| **MC4R mutations** | Found in **5.8%** of severe childhood obesity; codominant (two mutant copies worse than one); hyperphagia ([Farooqi 2003](https://www.semanticscholar.org/paper/Clinical-spectrum-of-obesity-and-mutations-in-the-4-Farooqi-Keogh/a692b344e8f2002a7ef740bf0039fdfa9b9d00e6)) | The satiety output stage alone can break the loop |
| **Obesity** | AgRP neurons become **desensitised to dietary fat, long-term** ([eLife 2020](https://elifesciences.org/articles/55909)) | Chronic overload degrades the controller's predictive inputs |
| **Narcolepsy** | Loss of orexin (see A.2, B.3) | Failure of a hypothalamic stabiliser destabilises global state |
| **Sickness** | VMPO cells coordinate fever and loss of appetite ([Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)) | "Feeling sick" is an **adaptive, centrally coordinated mode switch**, not just damage |
| **Chronic stress** | HPA circuitry adapts and stays altered ([Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)) | A controller with persistent state can lock into a maladaptive operating point |
| **Circadian disruption** | Mismatch between the SCN and peripheral clocks, such as AgRP feeding time | Predictions keyed to time of day go stale when the schedule changes |

## 10. COMPUTATIONAL PRINCIPLE

1. **Allostasis: predictive regulation.** Good regulation anticipates needs and prepares for them before they arise. That keeps errors smaller and less frequent than **homeostasis**, which waits for an error and then corrects it ([Sterling 2012](https://pubmed.ncbi.nlm.nih.gov/21684297/)). In engineering terms, the hypothalamus is a **feedforward predictor combined with slow feedback correction**: roughly a Kalman-style fusion of fast predictions with lagging measurements.
2. **Drive = error signal *and* teaching signal.** The deficit both energises behaviour and trains it ([Betley 2015](https://www.nature.com/articles/nature14416)).
3. **Persistent internal states as continuous attractors.** Slow, integrating dynamics carried by neuropeptides let a state outlast its trigger and build up over repeated events ([Vinograd 2024](https://www.nature.com/articles/s41586-024-07915-x)).
4. **Priority arbitration with a safety floor.** Drives inhibit each other according to urgency, but life-threatening alarms always get through ([Alhadeff 2018](https://www.sciencedaily.com/releases/2018/03/180322125024.htm)).
5. **One controller fans out to three output channels**: endocrine, autonomic and behavioural.
6. **Coordinated mode switches** (sickness, torpor, sleep), each set off by a small dedicated population.

## 11. SOFTWARE-REPLICATION NOTES

**Freshness & timing: the hypothalamus's rules**

- **Two-clock state estimation.** Each need keeps two estimates: a *measured* state (slow, lagging, authoritative) and a *predicted* state (fast, provisional, driven by cues and actions). The system may act on the prediction, but:
  - it stays **labelled as predicted**;
  - it **must be confirmed** by the slow measurement, and it reverts if no confirmation arrives. AgRP drops on a food cue, but only nutritive signals keep it down ([Su 2017](https://pmc.ncbi.nlm.nih.gov/articles/PMC5724395/)).
- **Applied to Jagat's battery bug.** A "plugged in" event can *predict* charging, but the answer must come from a fresh measured reading. If the measurement is older than its validity window, either re-sample or say "as of X". The worst bug is presenting a prediction or an old reading as a current measurement, which is what produced "12%, charging".
- **Every sensor has its own latency.** Cues take seconds, the gut minutes, hormones hours. Store percepts with source and latency metadata so you know which estimate is freshest.
- **States persist, but decay and reset.** Drives shouldn't vanish between turns (attractor), and they shouldn't linger after the need is met (reset on confirmed satisfaction).

**Firing preconditions**

- **Need × opportunity.** A drive speaks only when (a) the deficit, measured or predicted, crosses a threshold **and** (b) a relevant opportunity exists. Hunger dominates only when food is accessible ([Burnett 2016](https://www.semanticscholar.org/paper/Hunger-Driven-Motivational-State-Competition-Burnett-Li/e9d0733b6ee90b41f82c9254d76a5f1101ef0d70)). This is the hypothalamic form of a firing contract: need × opportunity, not need alone.
- **Arbitration with a safety floor.** At most one dominant drive at a time, ranked by urgency. Critical alarms always break through.
- **Time-of-day priors.** Learn recurring schedules and fire *before* the need is expressed, as AgRP neurons do for circadian feeding time ([AgRP circadian 2023](https://www.nature.com/articles/s41593-023-01482-6)).

**Common simplification mistakes**

1. **Thermostat homeostasis**: purely reactive set-point correction. The real system is anticipatory ([Sterling 2012](https://pubmed.ncbi.nlm.nih.gov/21684297/)).
2. **Drive as an instantaneous function of the current deficit.** That misses persistence, integration and anticipation.
3. **One scalar for "motivation".** In reality there are many labelled-line needs that compete.
4. **Treating fast cue signals as ground truth**, or slow signals as fresh.
5. **Drives that act but don't teach.** Need reduction is itself a learning signal.
6. **Ignoring coordinated modes.** Sickness, torpor and sleep are whole-system switches.

**Mapping to Vyom (`docs/BRAIN.md`)**

- **Jagat** is the interoceptive *sensor* layer. What's missing is the **hypothalamic controller** that turns those readings into needs. One option is a small `needs` layer that tracks resources (battery, thermal, memory, network) as measured-vs-predicted states with validity windows, plus learned user rhythms.
- That layer would gate **Iccha** (ask-first offers) by need × opportunity, and give **Kaal** time-of-day priors.
- A **degraded "sickness" mode** fits here too. When resources run low, coordinate the slowdown from one controller (fewer background faculties, shorter answers, deferred consolidation) instead of letting each faculty fail separately.

## 12. Open questions & new findings

- ⚠️ **Is hunger aversive or rewarding?** One study finds AgRP activity is a negative-valence teaching signal ([Betley 2015](https://www.nature.com/articles/nature14416)); another finds it is a sustained *positive* reinforcement signal ([Chen 2016](https://elifesciences.org/articles/18640)). The answer may depend on timing relative to food access.
- 🔬 **Hypothalamic line attractors.** Neural-manifold accounts of affective states are spreading ([Annual Review, neural manifold view](https://www.annualreviews.org/content/journals/10.1146/annurev-neuro-090225-115629)), and causal perturbation evidence now exists ([Vinograd 2024](https://www.nature.com/articles/s41586-024-07915-x)). Are hunger, thirst and fear also attractor states?
- 🔬 **Astrocyte-driven clocks** ([Brancaccio 2019](https://www.sciencedaily.com/releases/2019/01/190110141818.htm)). Glia keep the brain's master time, which echoes the "glia as slow integrators" theme from A.1.
- 🔬 **Induced torpor** ([Takahashi 2020](https://gwern.net/doc/cryonics/2020-takahashi-2.pdf)) has medical relevance, for example protecting organs during surgery ([JTCVS Open](https://www.jtcvsopen.org/article/S2666-2736(22)00373-4/fulltext)).
- **How are predictive cue signals learned?** Food-cue inhibition of AgRP neurons guides learning ([Berrios 2021](https://www.nature.com/articles/s41586-021-03729-3)), but where the cue-to-prediction mapping is stored is still open.
- **Mouse-to-human gap.** Almost all of this circuit work is in mice. Human genetics (leptin, MC4R) confirms the core energy loop, but the social and affective attractors are untested in humans.

## 13. Sources

**Overviews**
- [Saper & Lowell 2014](https://www.cell.com/current-biology/fulltext/S0960-9822(14)01299-8)
- [Sternson 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3970718/)
- [Sterling 2012](https://pubmed.ncbi.nlm.nih.gov/21684297/)
- [van den Pol 2012](https://www.semanticscholar.org/paper/Neuropeptide-Transmission-in-Brain-Circuits-Pol/369acb249a59bb8ddb02ed2ea5625ac7b82e56b1)
- [Ulrich-Lai & Herman 2009](https://www.nature.com/articles/nrn2647)
- [Hastings et al. 2018](https://www.nature.com/articles/s41583-018-0026-z)

**Hunger / thirst**
- [Chen 2015 (Knight Lab list)](https://knightlab.ucsf.edu/publications)
- [Su 2017](https://pmc.ncbi.nlm.nih.gov/articles/PMC5724395/)
- [Beutler 2017](https://www.cell.com/neuron/fulltext/S0896-6273(17)30912-1)
- [Betley 2015](https://www.nature.com/articles/nature14416)
- [Chen 2016](https://elifesciences.org/articles/18640)
- [Berrios 2021](https://www.nature.com/articles/s41586-021-03729-3)
- [Zimmerman 2016](https://ideas.repec.org/a/nat/nature/v537y2016i7622d10.1038_nature18950.html)
- [Burnett 2016](https://www.semanticscholar.org/paper/Hunger-Driven-Motivational-State-Competition-Burnett-Li/e9d0733b6ee90b41f82c9254d76a5f1101ef0d70)
- [Alhadeff 2018](https://www.sciencedaily.com/releases/2018/03/180322125024.htm)
- [AgRP circadian 2023](https://www.nature.com/articles/s41593-023-01482-6)
- [Liu 2012](https://www.cell.com/neuron/fulltext/S0896-6273(12)00031-1)
- [Pinto 2004](https://www.semanticscholar.org/paper/Rapid-Rewiring-of-Arcuate-Nucleus-Feeding-Circuits-Pinto-Roseberry/d7a8609782c9caee77eb9194c49ecc2ea733d66e)
- [AgRP fat desensitisation 2020](https://elifesciences.org/articles/55909)

**Social / defensive / stress**
- [Lin 2011](https://www.nature.com/articles/nature09736)
- [Wu 2014](https://dash.harvard.edu/handle/1/13454702?show=full)
- [Kennedy 2020](https://www.nature.com/articles/s41586-020-2728-4)
- [Nair 2023](https://www.researchgate.net/publication/366912613_An_approximate_line_attractor_in_the_hypothalamus_encodes_an_aggressive_state)
- [Vinograd 2024](https://www.nature.com/articles/s41586-024-07915-x)
- [Neuropeptide attractor, Cell 2024](https://www.cell.com/cell/fulltext/S0092-8674(24)00906-1)
- [Daviu 2020](https://www.nature.com/articles/s41593-020-0591-0)
- [CRH memory 2023](https://www.nature.com/articles/s41467-023-44163-5)

**Temperature / sickness / torpor / clock**
- [Tan 2016](https://www.cell.com/fulltext/S0092-8674(16)31079-0)
- [Osterhout 2022](https://www.nature.com/articles/s41586-022-04793-z)
- [Takahashi 2020](https://gwern.net/doc/cryonics/2020-takahashi-2.pdf)
- [Brancaccio 2019](https://www.sciencedaily.com/releases/2019/01/190110141818.htm)

**Human genetics**
- [Montague 1997](https://www.semanticscholar.org/paper/Congenital-leptin-deficiency-is-associated-with-in-Montague-Farooqi/9b9a0fa13fdf421efef7ca00d29b270e3e624d3c)
- [Farooqi 2003](https://www.semanticscholar.org/paper/Clinical-spectrum-of-obesity-and-mutations-in-the-4-Farooqi-Keogh/a692b344e8f2002a7ef740bf0039fdfa9b9d00e6)

---

**Citation caveats.** Four sources are cited from abstracts or search summaries rather than full text, because the full text was paywalled:
- the Cell 2024 neuropeptide-attractor paper;
- Chen 2015 (cited via the Knight Lab publication list);
- Nat Commun 2023 CRH memory;
- Alhadeff 2018 (cited via a press summary).
