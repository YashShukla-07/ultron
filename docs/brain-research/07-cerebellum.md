# Part 07 · B.7: Cerebellum (forward models, timing, error-based skill learning)

> Brain-research study for Vyom's brain redevelopment. This is Part 7 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for the planned `Sanchalan` cerebellar loop, one of the two systems `docs/BRAIN.md` lists as missing from Vyom.

**The core idea.** The cerebellum is the brain's **prediction engine for its own actions**. For every outgoing command it predicts what should happen next, compares that with what actually happened, and uses the difference both to correct the next command and to update itself. The idea traces back to Marr, Albus and Ito ([Kawato et al., "50 years since Marr, Ito, Albus"](https://arxiv.org/pdf/2003.05647)) and was framed as internal models by [Wolpert, Miall & Kawato 1998](https://www.sciencedirect.com/science/article/abs/pii/S1364661398012212).

It also holds about **80% of the brain's neurons**: roughly 69 of 86 billion, nearly all of them granule cells ([Azevedo 2009](https://onlinelibrary.wiley.com/doi/10.1002/cne.21974)).

Most of the human cerebellum talks to association cortex, not motor cortex ([Buckner 2011](https://journals.physiology.org/doi/full/10.1152/jn.00339.2011)). So "predict, compare, correct" applies to thought as much as to movement ([Sokolov, Miall & Ivry 2017](https://www.sciencedirect.com/science/article/abs/pii/S1364661317300347)).

For this project, the cerebellum is the brain's answer to **acting on delayed or stale data**. Feedback always arrives late, so the brain doesn't wait for it. It predicts the present from its own last command, then corrects as soon as real feedback lands.

---

## 1. Identity & location

**Where it is.** At the back of the brain, under the occipital lobes, attached to the brainstem by three peduncles.

**Cortical layers:**
- **Molecular layer:** Purkinje cell dendrites, parallel fibres, stellate and basket cells.
- **Purkinje layer.**
- **Granular layer:** granule cells and Golgi cells.

**Output.** Through the **deep cerebellar nuclei** (fastigial, interposed, dentate) and the vestibular nuclei.

**Functional zones:**
- **Vestibulocerebellum:** balance and eye movements.
- **Spinocerebellum:** limb and body control.
- **Cerebrocerebellum:** the lateral hemispheres, which loop with prefrontal and parietal cortex via the dentate nucleus.

**Maps of the cerebrum.** Resting-state connectivity shows the cerebellum holds **at least two complete, mirror-image maps of the cerebral cortex**. Lobules VII and IX map onto prefrontal and parietal association networks ([Buckner et al. 2011](https://journals.physiology.org/doi/full/10.1152/jn.00339.2011)).

## 2. Micro: cell types, transmitters, motifs

**The core circuit** ([Raymond & Medina 2018](https://www.annualreviews.org/doi/abs/10.1146/annurev-neuro-080317-061948)):

- **Mossy fibres** bring context: cortex via the pons, plus spinal and vestibular input. They excite **granule cells**.
- **Granule cells** send **parallel fibres** to Purkinje cells.
  - Each granule cell receives only a handful of mossy-fibre inputs.
  - Each Purkinje cell receives **about five orders of magnitude more** inputs than a granule cell.
  - That **expansion** creates a high-dimensional representation of context that is easy to learn from ([Litwin-Kumar et al. 2017](https://www.sciencedirect.com/science/article/pii/S0896627317300545); [granule axons support high-dimensional codes, 2021](https://www.nature.com/articles/s41593-021-00873-x)).
- **Purkinje cells** are the sole output of the cerebellar cortex. They are GABAergic and inhibit the deep nuclei.
- **Climbing fibres** come from the inferior olive. **One climbing fibre wraps each Purkinje cell** and triggers a **complex spike**, the classic error or teaching signal ([Raymond & Medina 2018](https://www.annualreviews.org/doi/abs/10.1146/annurev-neuro-080317-061948)).
  - The teaching signal is **graded, not all-or-none**: longer climbing-fibre bursts give longer complex spikes, more synaptic depression and stronger learning ([Yang & Lisberger 2014](https://www.nature.com/articles/nature13282)).
- **Interneurons:** Golgi cells provide feedback inhibition onto granule cells; stellate and basket cells provide feedforward inhibition onto Purkinje cells.

**Key motif: supervised learning.** A context input (parallel fibre) is paired with an instructive signal (climbing fibre) that says which output was wrong.

## 3. Meso: what the local circuit computes

**1. Forward and inverse models**
- A **forward model** predicts the sensory consequences of a motor command, which lets the brain work around **feedback delays**.
- An **inverse model** computes the command needed to reach a desired outcome.
- The cerebellum may hold many paired forward/inverse models ([Wolpert, Miall & Kawato 1998](https://www.sciencedirect.com/science/article/abs/pii/S1364661398012212)).

**2. Sensory prediction error, computed live**
- During voluntary head movements in monkeys, cerebellar neuron sensitivities **tracked trial by trial** how well the prediction matched actual feedback.
- The internal model **updated rapidly**, so the system learned to "expect the unexpected" ([Brooks, Carriot & Cullen 2015](https://www.nature.com/articles/nn.4077)).
- Purkinje cells combine motor and sensory information to predict the sensory consequences of self-motion ([Nat Commun 2024](https://www.nature.com/articles/s41467-024-48376-0)).

**3. Cancelling self-generated input**
- You can't tickle yourself. The cerebellum predicts the sensory consequences of your own movement, and that prediction **cancels** the response in somatosensory cortex ([Blakemore, Wolpert & Frith 1998](https://www.nature.com/articles/nn1198_635)).

**4. Timing**
- Purkinje cells can learn the **time interval** between two stimuli, and the timing mechanism is **intrinsic to the Purkinje cell** ([Johansson et al. 2014](https://www.researchgate.net/publication/266324384_Memory_trace_and_timing_mechanism_localized_to_cerebellar_Purkinje_cells)).
- A follow-up study implicates the mGluR7 receptor ([Learned response sequences, PNAS 2017](https://pmc.ncbi.nlm.nih.gov/articles/PMC5468669)).

**5. Predictive and reward signals in the granule layer**
- During eyeblink conditioning, **two-thirds of granule cells** developed responses whose timing matched or **preceded** the learned movement. The representation is dense and predictive ([Giovannucci et al. 2017](https://www.nature.com/articles/nn.4531)).
- Granule cells also encode **reward expectation** and **reward omission** ([Wagner et al. 2017](https://www.semanticscholar.org/paper/Cerebellar-granule-cells-encode-the-expectation-of-Wagner-Kim/f179da39a67c6f21d5c3123d5d9be116d5b3d654)).

## 4. Macro: role for the whole mind

- **Adaptive prediction for both movement and cognition**, including language, social cognition and working memory ([Sokolov, Miall & Ivry 2017](https://www.sciencedirect.com/science/article/abs/pii/S1364661317300347); [Ito 2008](https://www.nature.com/articles/nrn2332)).
- **Sustaining plans.** Persistent preparatory activity in frontal motor cortex depends on a **cortex ↔ cerebellum loop**. The fastigial nucleus projects back through the thalamus to the part of frontal cortex relevant to the behaviour. Disrupting it erases the plan's selectivity ([Gao et al. 2018](https://www.nature.com/articles/s41586-018-0633-x)).
- **Reward and social behaviour.** A **direct cerebellum → VTA** projection is rewarding, and it is **required for normal social preference** in mice ([Carta et al. 2019](https://science.sciencemag.org/content/363/6424/eaav0581)).
- **One network with the basal ganglia.** Loops only two synapses long link the cerebellum and basal ganglia directly (B.6; [Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)).

## 5. FIRING: when and why

| Signal | Baseline | Evoked | Meaning |
|---|---|---|---|
| **Purkinje simple spikes** | **High, continuous tonic firing** (tens of Hz) | Rate rises or pauses in step with movement | Ongoing output and prediction: a **continuously updated** command ([Raymond & Medina 2018](https://www.annualreviews.org/doi/abs/10.1146/annurev-neuro-080317-061948)) |
| **Complex spikes** (climbing fibre) | **Rare**, about 1 Hz | Errors and unexpected outcomes; strength graded by burst duration ([Yang & Lisberger 2014](https://www.nature.com/articles/nature13282)) | Teaching signal: "your prediction was wrong, by this much" |
| **Granule cells** | Context-dependent | Become predictive with learning, leading the movement ([Giovannucci 2017](https://www.nature.com/articles/nn.4531)) | A rich basis of context and time |
| **Deep nuclei** | Tonic | Released when Purkinje cells pause | Final corrective output to thalamus, brainstem and VTA |

**Why it fires all the time.** The cerebellum runs a **continuous prediction loop**, not an on-demand query: it always predicts the next state from the current command. Learning, by contrast, is driven by **sparse error events** (complex spikes), not by every spike.

## 6. WIRING: inputs and outputs

**Inputs**
- **Mossy fibres** carrying cortical intent and efference copy, via the pontine nuclei, plus spinal and vestibular state.
- **Climbing fibres** from the inferior olive carrying errors and surprises, including **reward-related** climbing-fibre signals ([reward signals review](https://www.nature.com/articles/npp2017186)).
- **Basal ganglia**, via the STN, two synapses away ([Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)).

**Outputs**
- Deep nuclei → **thalamus (VL)** → motor, premotor and **prefrontal** cortex, closing the loop ([Gao 2018](https://www.nature.com/articles/s41586-018-0633-x)).
- → **Red nucleus**, **vestibular nuclei** and brainstem.
- → **VTA**, for reward and social behaviour ([Carta 2019](https://science.sciencemag.org/content/363/6424/eaav0581)).
- → **Striatum**, via the dentate and thalamus ([Bostan & Strick](https://www.nature.com/articles/s41583-018-0002-7)).

**Topography.** Motor, cognitive and affective territories each form their own closed loops ([Buckner 2011](https://journals.physiology.org/doi/full/10.1152/jn.00339.2011); [Schmahmann & Sherman 1998](https://www.mindlinkfoundation.org/wp-content/uploads/2009/11/1998-The-cerebellar-cognitive-affective-syndrome-Brain.pdf)).

## 7. Neuromodulation & state dependence

- **Reward is fed in.** Granule cells and climbing fibres carry reward-expectation and reward-prediction signals, so the cerebellum's "error" isn't only sensorimotor ([Wagner 2017](https://www.semanticscholar.org/paper/Cerebellar-granule-cells-encode-the-expectation-of-Wagner-Kim/f179da39a67c6f21d5c3123d5d9be116d5b3d654)).
- 🔬 A 2026 study reports that cerebellar encoding of dopamine reward drives motivated behaviour ([Nat Neurosci 2026](https://www.nature.com/articles/s41593-026-02449-z)).
- **Reward is also sent out.** The cerebellum projects to the VTA and drives it ([Carta 2019](https://science.sciencemag.org/content/363/6424/eaav0581)).
- **The learning rate itself adapts.** The brain keeps a **memory of past errors**. When errors are consistent, sensitivity to them rises; when they look like noise, it falls ([Herzfeld et al. 2014](https://www.researchgate.net/publication/264865755_A_Memory_of_Errors_in_Sensorimotor_Learning); [follow-up, Nat Hum Behav](https://www.nature.com/articles/s41562-020-01036-x)).

## 8. Plasticity & learning rule

- **Classic rule (Marr–Albus–Ito).** When a parallel fibre is active together with a climbing-fibre error, that **parallel fibre → Purkinje synapse weakens (LTD)**, so the error-causing output is suppressed next time ([Kawato et al. review](https://arxiv.org/pdf/2003.05647)). The amount of learning scales with error size ([Yang & Lisberger 2014](https://www.nature.com/articles/nature13282)).
- **Plasticity is distributed.** Many synaptic and intrinsic plasticity sites in the granular layer, molecular layer and nuclei change **together and synergistically** ([Gao, van Beugen & De Zeeuw 2012](https://www.nature.com/articles/nrn3312)).
  - ⚠️ Whether LTD is necessary is debated. One study found **no parallel fibre → Purkinje LTD during eyeblink conditioning** ([Sci Rep 2018](https://www.nature.com/articles/s41598-018-32791-7)).
- **Sensory prediction errors drive the learning, not task errors.** People with cerebellar ataxia show impaired adaptation, and adaptation in healthy controls needs only the sensory prediction error, not online corrections ([Tseng et al. 2007](https://journals.physiology.org/doi/full/10.1152/jn.00266.2007)).
- **Two learners running at once** ([Smith, Ghazizadeh & Shadmehr 2006](https://journals.plos.org/plosbiology/article?id=10.1371%2Fjournal.pbio.0040179)):
  - a **fast** process that learns strongly but forgets quickly;
  - a **slow** process that learns weakly but retains.

  Together they explain **savings** (faster relearning), **spontaneous recovery**, interference, and rapid unlearning.
- **Learning rate set by error history.** Consistent errors raise error sensitivity ([Herzfeld 2014](https://www.researchgate.net/publication/264865755_A_Memory_of_Errors_in_Sensorimotor_Learning)).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Cerebellar ataxia** | Overshoot (dysmetria), intention tremor, poor coordination; **failure to adapt** to perturbations ([Tseng 2007](https://journals.physiology.org/doi/full/10.1152/jn.00266.2007)) | Without a forward model, control relies on **delayed feedback**, which overshoots and oscillates. Intention tremor is what feedback-only control with delay looks like |
| **Cerebellar cognitive affective syndrome** | Executive dysfunction, impaired visuospatial skills, flattened affect or personality change, agrammatism and prosody problems ([Schmahmann & Sherman 1998](https://www.mindlinkfoundation.org/wp-content/uploads/2009/11/1998-The-cerebellar-cognitive-affective-syndrome-Brain.pdf); [meta-analysis](https://pmc.ncbi.nlm.nih.gov/articles/PMC6761084/)) | The same "smoothing and prediction" serves thought: **dysmetria of thought** |
| **Complete cerebellar agenesis** | A living 24-year-old with **no cerebellum**: unsteady gait and dizziness, but able to live independently ([Yu et al. 2015](https://www.semanticscholar.org/paper/A-new-case-of-complete-primary-cerebellar-agenesis:-Yu-Jiang/78dfa6562d0e3a03f35f51d8c8d2eb8bd657763d)) | ⚠️ Surprising compensation. The cerebellum **optimises** behaviour; other systems can partly substitute when it's missing from birth |
| **Autism (Tsc1 in Purkinje cells)** | Purkinje-specific loss of Tsc1 → autistic-like social and repetitive behaviours, preventable with rapamycin ([Tsai et al. 2012](https://www.nature.com/articles/nature11310)) | Cerebellar prediction also serves social cognition |
| **Self-monitoring failure** | Patients with hallucinations or passivity experiences **don't attenuate self-produced tickle** ([Blakemore et al. 2000](https://www.semanticscholar.org/paper/The-perception-of-self-produced-sensory-stimuli-in-Blakemore-Smith/392232d7084dd7828175ab07e1d4073b8c721d13)) | If self-generated input isn't cancelled, **one's own actions feel as if they come from outside** |

## 10. COMPUTATIONAL PRINCIPLE

1. **Forward model plus error correction.** Predict the consequence of every command, compare it with feedback, correct online, and learn from the difference. It works like a learned Kalman/Smith predictor that hides feedback delay.
2. **Supervised learning with expansion recoding.** Granule cells turn context into a high-dimensional basis, Purkinje cells form a **linear readout**, and climbing fibres supply graded supervision ([Raymond & Medina 2018](https://www.annualreviews.org/doi/abs/10.1146/annurev-neuro-080317-061948)).
3. **Reafference cancellation.** Subtract what you **predicted from your own actions**, so that only **external** surprises stand out.
4. **Learned timing.** Predict *when*, not just *what*.
5. **Multi-rate adaptation.** Fast and slow learners run in parallel, with the learning rate set by how consistent errors have been.
6. **Smoothing and coordination.** Prediction lets several actions run together without overshoot. The same applies to sequences of thoughts.

## 11. SOFTWARE-REPLICATION NOTES (the `Sanchalan` blueprint)

`docs/BRAIN.md` lists the cerebellum as missing; Vyom has only one-shot `Kalpana` foresight. The brain's spec, translated:

| Brain mechanism | `Sanchalan` design rule |
|---|---|
| Efference copy → forward model | **Every action Vyom takes emits a prediction** before it runs: expected result, expected latency, expected world-state change, expected user reaction. |
| Climbing-fibre error | When the outcome arrives, compute **prediction error = actual − predicted**. The error is graded, not pass/fail, and it is the **only** thing that triggers learning. |
| Reafference cancellation | **Tag self-caused changes** so perception doesn't treat them as external events (see the freshness section below). |
| Forward model hides delay | When a percept is **stale**, don't serve the old reading as "now". Serve a **model-propagated estimate** (last reading + elapsed time + known dynamics + own actions since then), **labelled "estimated"**, and correct it when a fresh reading arrives. |
| Learned timing | Predict **when** results should arrive. "Late beyond the predicted window" is itself an error signal, a smarter timeout than a fixed number. |
| Two-rate learner | Keep a **fast** adapter (this session) and a **slow** adapter (consolidated over days). The fast one handles transient quirks; the slow one keeps durable knowledge. In a new environment, the fast learner reacts without overwriting the slow one. |
| Memory of errors | **Raise the learning rate when errors repeat consistently**; lower it when errors look like noise. |
| Expansion recoding | Represent the context of each prediction richly (tool, args, time of day, load, network, model tier), so that the error lands on the right context and doesn't smear across all of them. |
| Cortico-cerebellar loop for plans | Multi-step plans keep a running prediction of the *next* step's state. If the prediction fails mid-plan, **correct or re-plan**; don't keep executing blind (this ties to B.6 habits). |

**Freshness: why the cerebellum is the deepest answer to the "battery 12% charging" bug**
- Sensory feedback is always late, so the brain **never acts on raw stale feedback**. It acts on a **prediction of the present**, built from the last measurement plus its own known actions, and corrects that prediction as soon as feedback arrives ([Wolpert, Miall & Kawato 1998](https://www.sciencedirect.com/science/article/abs/pii/S1364661398012212); [Brooks 2015](https://www.nature.com/articles/nn.4077)).
- For Jagat, each percept carries three things:
  - `measured_value @ t_measured`;
  - a **dynamics model** (battery drain or charge rate, load trend);
  - an **uncertainty** that grows with age.
- At query time, either take a fresh measurement or return the **propagated estimate with its uncertainty and source**. Never return the old measured value labelled as "now".
- If the estimate and a later measurement disagree, that difference is the error. It updates the dynamics model, for example a learned drain rate.
- **Reafference matters in practice for Vyom:**
  - its **own TTS audio** must not re-enter STT as user speech;
  - a window or file Vyom opened must not be reported as "something happened";
  - its own CPU spike from running a model must not read as external load.

  Failing to cancel these is the software equivalent of tickling yourself, or of a hallucination.

**Firing preconditions**
- **Prediction runs continuously** (Purkinje tonic firing) but is **cheap**.
- **Learning fires only on error** (sparse complex spikes, about 1 Hz). Don't update models on every event; update when prediction error crosses a noise-adjusted threshold.

**Common simplification mistakes**
1. **Treating the cerebellum as motor-only.** Most of the human cerebellum serves association cortex ([Buckner 2011](https://journals.physiology.org/doi/full/10.1152/jn.00339.2011)).
2. **Feedback-only control.** Acting on delayed or stale feedback causes overshoot and oscillation, which is ataxia in software.
3. **One learning rate.** Without fast and slow processes there are no savings, and new learning overwrites old (catastrophic overwrite).
4. **Binary errors.** Real instruction signals are graded ([Yang & Lisberger 2014](https://www.nature.com/articles/nature13282)).
5. **No self/other distinction.** The system reacts to its own actions as if they were news.
6. **One-shot foresight** (the current `Kalpana`) instead of a **continuous predict–compare–correct loop**.

## 12. Open questions & novel findings

- 🔬 **Granule cells may separate contexts in cortex.** A 2026 report: "granule cells reorient cortical trajectories to separate contexts" ([Nature 2026](https://www.nature.com/articles/s41586-026-10946-1)).
- 🔬 **Unsupervised non-motor learning in the human cerebellum** ([2026 report](https://pubmed.ncbi.nlm.nih.gov/42539180/)) challenges the purely supervised view.
- ⚠️ **Sparse or dense granule coding?** Marr–Albus assumed sparse coding, but imaging finds **dense, redundant, predictive** activity ([Giovannucci 2017](https://www.nature.com/articles/nn.4531); [Current Biology commentary](https://www.cell.com/current-biology/fulltext/S0960-9822(17)30418-9)).
- ⚠️ **Is LTD the memory?** Distributed plasticity ([Gao 2012](https://www.nature.com/articles/nrn3312)), timing stored inside Purkinje cells ([Johansson 2014](https://www.researchgate.net/publication/266324384_Memory_trace_and_timing_mechanism_localized_to_cerebellar_Purkinje_cells)), and no LTD in eyeblink conditioning ([Sci Rep 2018](https://www.nature.com/articles/s41598-018-32791-7)) all complicate the classic Marr–Albus–Ito rule.
- 🔬 **The cerebellum as a reward and social organ** ([Carta 2019](https://science.sciencemag.org/content/363/6424/eaav0581); [Nat Neurosci 2026](https://www.nature.com/articles/s41593-026-02449-z); [social prediction review](https://www.annualreviews.org/content/journals/10.1146/annurev-neuro-100120-092143)).
- **Population-level error signals** in rapid skill adjustment ([Nat Neurosci 2025](https://www.nature.com/articles/s41593-025-02126-7)).
- **Prediction, timescale and continuity** as a unifying cerebellar framework ([PNAS 2026](https://www.pnas.org/doi/10.1073/pnas.2524258123)).

## 13. Sources

**Frameworks**
- [Wolpert, Miall & Kawato 1998](https://www.sciencedirect.com/science/article/abs/pii/S1364661398012212)
- [Ito 2008](https://www.nature.com/articles/nrn2332)
- [Raymond & Medina 2018](https://www.annualreviews.org/doi/abs/10.1146/annurev-neuro-080317-061948)
- [Kawato et al., 50 years of Marr–Ito–Albus](https://arxiv.org/pdf/2003.05647)
- [Sokolov, Miall & Ivry 2017](https://www.sciencedirect.com/science/article/abs/pii/S1364661317300347)
- [Azevedo 2009](https://onlinelibrary.wiley.com/doi/10.1002/cne.21974)

**Circuit and coding**
- [Litwin-Kumar 2017](https://www.sciencedirect.com/science/article/pii/S0896627317300545)
- [Granule axons 2021](https://www.nature.com/articles/s41593-021-00873-x)
- [Giovannucci 2017](https://www.nature.com/articles/nn.4531)
- [Wagner 2017](https://www.semanticscholar.org/paper/Cerebellar-granule-cells-encode-the-expectation-of-Wagner-Kim/f179da39a67c6f21d5c3123d5d9be116d5b3d654)
- [Johansson 2014](https://www.researchgate.net/publication/266324384_Memory_trace_and_timing_mechanism_localized_to_cerebellar_Purkinje_cells)
- [Yang & Lisberger 2014](https://www.nature.com/articles/nature13282)

**Prediction and self-cancellation**
- [Brooks, Carriot & Cullen 2015](https://www.nature.com/articles/nn.4077)
- [Purkinje predictive coding 2024](https://www.nature.com/articles/s41467-024-48376-0)
- [Blakemore 1998](https://www.nature.com/articles/nn1198_635)
- [Blakemore 2000](https://www.semanticscholar.org/paper/The-perception-of-self-produced-sensory-stimuli-in-Blakemore-Smith/392232d7084dd7828175ab07e1d4073b8c721d13)

**Learning**
- [Smith, Ghazizadeh & Shadmehr 2006](https://journals.plos.org/plosbiology/article?id=10.1371%2Fjournal.pbio.0040179)
- [Herzfeld 2014](https://www.researchgate.net/publication/264865755_A_Memory_of_Errors_in_Sensorimotor_Learning)
- [Tseng 2007](https://journals.physiology.org/doi/full/10.1152/jn.00266.2007)
- [Gao, van Beugen & De Zeeuw 2012](https://www.nature.com/articles/nrn3312)
- [No LTD in eyeblink conditioning 2018](https://www.nature.com/articles/s41598-018-32791-7)

**Cognition and networks**
- [Buckner 2011](https://journals.physiology.org/doi/full/10.1152/jn.00339.2011)
- [Gao et al. 2018](https://www.nature.com/articles/s41586-018-0633-x)
- [Carta 2019](https://science.sciencemag.org/content/363/6424/eaav0581)
- [Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)
- [Schmahmann & Sherman 1998](https://www.mindlinkfoundation.org/wp-content/uploads/2009/11/1998-The-cerebellar-cognitive-affective-syndrome-Brain.pdf)

**Disorders**
- [Yu 2015 agenesis](https://www.semanticscholar.org/paper/A-new-case-of-complete-primary-cerebellar-agenesis:-Yu-Jiang/78dfa6562d0e3a03f35f51d8c8d2eb8bd657763d)
- [Tsai 2012](https://www.nature.com/articles/nature11310)

---

**Citation caveats.**
- The Purkinje firing rates (simple spikes at tens of Hz, complex spikes around 1 Hz) are standard textbook values, cited here through the Raymond & Medina review rather than original recordings.
- The 2026 items (granule-cell context separation, unsupervised cerebellar learning, cerebellar dopamine) are cited from their titles and abstracts only.
- The agenesis patient's independent living is the commonly reported outcome; the retrieved abstract confirms only the motor symptoms and the complete absence of the cerebellum.
