# Part 13 · D.13: Sensory cortices (visual ventral/dorsal, auditory, somatosensory, olfactory)

> Brain-research study for Vyom's brain redevelopment. This is Part 13 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for Vyom's perception stack — `Jagat`, `Netra`, `Vaani` — and is where **perception freshness** is actually built.

**The core idea.** Sensory cortex doesn't record the world. It **infers** the world. Five findings matter most for a software brain:

- **Every percept is already stale.** Visual signals take ~70 ms to reach cortex, and object categorisation takes ~150 ms ([Thorpe et al. 1996](https://www.nature.com/articles/381520a0)). The brain compensates either by **extrapolating** forward to the present (Nijhawan 1994) or by **waiting briefly and integrating** before committing ([Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036)) — the two are debated.
- It signals **change, not steady state**. Repeated inputs are suppressed and deviant inputs amplified ([Ulanovsky et al. 2003](https://www.nature.com/articles/nn1032)).
- It reports **prediction errors**, including errors relative to what your own movement should have produced ([Keller et al. 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844)).
- It **cancels sensations you cause yourself**, such as your own voice and footsteps ([Schneider, Nelson & Mooney 2014](https://www.nature.com/articles/nature13724)).
- It **fuses sources weighted by their reliability** ([Ernst & Banks 2002](https://www.nature.com/articles/415429a)).

Taken together, this is the brain's own **Freshness Contract** — the layer Vyom's `Jagat`, `Netra` and `Vaani` should copy.

---

## 1. Identity & location

| Modality | Primary area | Hierarchy & streams |
|---|---|---|
| **Vision** | V1 (occipital) | Ventral stream (V1→V2→V4→IT): *what*, for perception. Dorsal stream (V1→MT→parietal): *where/how*, for action ([Goodale & Milner 1992](https://www.sciencedirect.com/science/article/abs/pii/0166223692903448)). ~35 areas as a distributed hierarchy ([Felleman & Van Essen 1991](https://www.cns.nyu.edu/~tony/vns/readings/felleman-vanessen-1991.pdf)) |
| **Audition** | A1 (superior temporal) | Antero-ventral *what* and postero-dorsal *where* streams ([Rauschecker & Tian 2000](https://www.pnas.org/doi/10.1073/pnas.97.22.11800)) |
| **Somatosensation** | S1 (postcentral gyrus): a body map | → S2, posterior parietal; ties to motor and insula (C.10) |
| **Olfaction** | Olfactory bulb → piriform cortex (no mandatory thalamic relay) | Piriform → OFC, amygdala, entorhinal cortex |

**Canonical cortex, with one exception.** Vision, hearing and touch use topographic maps (retinotopic, tonotopic, somatotopic). Piriform is the exception: neurons responding to an odour are **scattered with no spatial order** ([Stettler & Axel 2009](https://doi.org/10.1016/j.neuron.2009.09.005)).

## 2. Micro: cells, transmitters, motifs

- **Feedforward and feedback use different channels.** Feedforward travels on theta (~4 Hz) and gamma (~60–80 Hz); feedback on beta (~14–18 Hz) ([Bastos et al. 2015](https://doi.org/10.1016/j.neuron.2014.12.018)). Bottom-up "what I see" and top-down "what I expect" are carried on separate bands.
- **Prediction-error neurons.** A subset signals mismatch between predicted and actual input ([Keller & Mrsic-Flogel 2018](https://www.sciencedirect.com/science/article/pii/S0896627318308572)); mouse V1 contains experience-dependent visuomotor mismatch responses ([Keller et al. 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844)).
- **Divisive normalization.** A neuron's response is divided by the pooled activity of its neighbours — a canonical computation across vision, olfaction, attention and multisensory integration ([Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136)).
- **PV interneurons implement corollary discharge.** During movement, motor cortex drives auditory-cortex PV interneurons, suppressing excitatory neurons there ([Schneider, Nelson & Mooney 2014](https://www.nature.com/articles/nature13724)).
- **Inhibitory maturation opens critical periods** ([Hensch 2005](https://www.nature.com/articles/nrn1787)).

## 3. Meso: what local circuits compute

1. **Fast feedforward gist, then recurrent refinement.** A ~150 ms feedforward sweep gives rapid categorisation ([Thorpe 1996](https://www.nature.com/articles/381520a0)); recurrent processing then adds context and resolves ambiguity ([Lamme & Roelfsema 2000](https://doi.org/10.1016/S0166-2236(00)01657-X)). For harder images, object identity appears ~30 ms later in IT, captured by recurrent or much deeper networks ([Kar et al. 2019](https://www.nature.com/articles/s41593-019-0392-5)). Performance-optimised deep nets predict V4/IT responses ([Yamins et al. 2014](https://www.pnas.org/doi/10.1073/pnas.1403112111)).
2. **Deviance detection.** A1 neurons respond more to a rare sound than to the same sound when common — stimulus-specific adaptation, a single-neuron correlate of mismatch negativity ([Ulanovsky et al. 2003](https://www.nature.com/articles/nn1032)).
3. **Prediction error relative to self-motion** ([Keller 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844)).
4. **Self-cancellation (corollary discharge).** Auditory cortex is suppressed before/during movement ([Schneider 2014](https://www.nature.com/articles/nature13724)), learning to suppress the specific self-produced sound ([Schneider et al. 2018](https://www.nature.com/articles/s41586-018-0520-5)). In primates, neurons suppressed during vocalisation become **more sensitive to feedback errors** — self-input muted, deviations flagged ([Eliades & Wang 2008](https://www.nature.com/articles/nature06910)).
5. **Optimal cue combination.** Vision and touch combine like a maximum-likelihood estimator, each cue weighted by reliability ([Ernst & Banks 2002](https://www.nature.com/articles/415429a)).
6. **Attentional selection.** In a two-speaker mixture, auditory cortex represents the attended speaker almost as if the other weren't there ([Mesgarani & Chang 2012](https://www.nature.com/articles/nature11020)); normalization supplies the gain ([Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136)).
7. **Stability through serial dependence.** Current perception is pulled toward recent input within a spatiotemporally tuned "continuity field" ([Fischer & Whitney 2014](https://www.nature.com/articles/nn.3689)).

## 4. Macro: role for the whole mind

- **Perception vs action.** The ventral stream supports conscious recognition; the dorsal stream guides action online and can work even when recognition fails ([Goodale & Milner 1992](https://www.sciencedirect.com/science/article/abs/pii/0166223692903448)).
- **Body ownership is multisensory inference.** Synchronous stroking of a rubber hand and the hidden real hand makes touch felt on the rubber hand ([Botvinick & Cohen 1998](https://www.nature.com/articles/35784)).
- **Sensory cortex encodes behaviour too.** >10,000 V1 neurons carry a high-dimensional behavioural-state signal, added along orthogonal dimensions ([Stringer et al. 2019](https://www.science.org/doi/10.1126/science.aav7893)); locomotion increases V1 responses ([Niell & Stryker 2010](https://doi.org/10.1016/j.neuron.2010.01.033)).
- **Perception is postdictive or predictive, never instantaneous** (§5).

## 5. FIRING: when and why

| Signal | Trigger | Timing | Source |
|---|---|---|---|
| Feedforward sweep | Stimulus onset | ~70 ms (retina→cortex) to ~150 ms (categorisation) | [Thorpe 1996](https://www.nature.com/articles/381520a0); [Lamme 2000](https://doi.org/10.1016/S0166-2236(00)01657-X) |
| Recurrent refinement | Ambiguous/hard inputs | ~30 ms later in IT | [Kar 2019](https://www.nature.com/articles/s41593-019-0392-5) |
| Adaptation / SSA | Repetition | Responses fall; deviants rise | [Ulanovsky 2003](https://www.nature.com/articles/nn1032) |
| Mismatch | Sensory feedback ≠ motor prediction | Immediate | [Keller 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844) |
| Corollary-discharge suppression | Before/during own movement or vocalisation | Precedes movement | [Schneider 2014](https://www.nature.com/articles/nature13724); [Eliades & Wang 2008](https://www.nature.com/articles/nature06910) |
| Postdictive integration | Flash plus subsequent motion | Percept depends on events up to ~80 ms after the flash | [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036) |
| Serial dependence | Similar input recently | Biased toward the past within the continuity field | [Fischer & Whitney 2014](https://www.nature.com/articles/nn.3689) |
| State gain | Locomotion, arousal | Ongoing | [Niell & Stryker 2010](https://doi.org/10.1016/j.neuron.2010.01.033); McGinley 2015 (B.3) |

**Why sensory cortex fires.** Most for change, surprise and deviance. Less for repetition, for what was predicted, and for what the system itself caused.

## 6. WIRING: inputs and outputs

**Inputs:** first-order thalamus carries driver input (B.5; olfaction bypasses this); higher cortical areas send feedback predictions over beta channels ([Bastos 2015](https://doi.org/10.1016/j.neuron.2014.12.018)); motor cortex sends corollary discharge ([Schneider 2014](https://www.nature.com/articles/nature13724)); neuromodulators set state and gain (A.2, B.3).

**Outputs:** up the hierarchy — ventral stream to temporal cortex (Part 16), dorsal stream to parietal cortex (Part 15) ([Felleman & Van Essen 1991](https://www.cns.nyu.edu/~tony/vns/readings/felleman-vanessen-1991.pdf)); layer-5 output to higher-order thalamus and subcortical targets (B.5); layer-6 output back to thalamus; auditory "where" stream to premotor cortex ([Rauschecker & Tian 2000](https://www.pnas.org/doi/10.1073/pnas.97.22.11800)); olfactory cortex to OFC, amygdala, entorhinal cortex.

## 7. Neuromodulation & state dependence

- **Arousal and locomotion raise sensory gain.** Locomotion boosts V1 responses ([Niell & Stryker 2010](https://doi.org/10.1016/j.neuron.2010.01.033)); detection follows an inverted U with pupil-indexed arousal (McGinley 2015, B.3).
- **Ongoing behavioural state is a large hidden part of "sensory" activity** ([Stringer 2019](https://www.science.org/doi/10.1126/science.aav7893)).
- **Attention acts as normalization gain** ([Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136)).
- **Sleep keeps input but weakens feedback** (B.3; Hayat 2022).

## 8. Plasticity & learning rule

- **Critical periods.** Experience shapes sensory maps within windows, with inhibition setting their timing ([Hensch 2005](https://www.nature.com/articles/nrn1787)); thalamocortical LTP has its own critical period (B.5; Crair & Malenka 1995).
- **Learned prediction.** Mismatch responses depend on prior visuomotor experience ([Keller 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844)); auditory cortex learns which sounds to cancel ([Schneider 2018](https://www.nature.com/articles/s41586-018-0520-5)).
- **Representational drift.** Piriform odour codes drift so far that a day-1 classifier is near chance by day 32; daily exposure slows it ([Schoonover et al. 2021](https://www.nature.com/articles/s41586-021-03628-7)). Compare hippocampal drift (C.8).
- **Reorganisation after deafferentation.** ⚠️ Classic work linked phantom-limb pain to maladaptive remapping; [Makin et al. 2013](https://www.nature.com/articles/ncomms2571) instead found phantom pain associated with a **preserved** former-hand representation.

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Blindsight** (V1 lesion) | Patient DB discriminated stimuli in his blind field "by guesswork" while denying seeing them ([Weiskrantz et al. 1974](https://ora.ox.ac.uk/objects/uuid:bae71800-5f6f-4e75-a4af-c36cd6a5719d)) | Information can guide behaviour without conscious access; detection and awareness are separable |
| **Akinetopsia** (bilateral MT/V5) | Patient L.M. couldn't perceive motion; the world was a series of stills ([Zihl et al. 1983](https://www.semanticscholar.org/paper/Selective-disturbance-of-movement-vision-after-Zihl-Cramon/5faea865b2469a0ad96f594a1639ddd6ad7dbf43)) | Motion (change over time) is computed as its own feature |
| **Visual form agnosia** (patient DF, ventral stream) | Can't recognise shapes but can grasp them accurately ([Goodale & Milner 1992](https://www.sciencedirect.com/science/article/abs/pii/0166223692903448)) | "What" and "how" are separate pipelines |
| **Rubber hand illusion** | Touch is felt on a fake hand ([Botvinick & Cohen 1998](https://www.nature.com/articles/35784)) | Reliability-weighted fusion can be fooled by spurious consistency |
| **Phantom limb** | Sensation and pain from a missing limb ([Makin 2013](https://www.nature.com/articles/ncomms2571)) | The cortical model persists without input — a stale representation of the body |

## 10. COMPUTATIONAL PRINCIPLE

1. **Hierarchical inference.** A fast feedforward pass, then recurrent refinement where input is ambiguous.
2. **Predictive coding.** Send prediction errors upward and predictions downward, on distinct frequency channels.
3. **Change and deviance detection.** Adapt to repetition, amplify the rare.
4. **Reafference cancellation.** Subtract the predicted consequences of your own actions, and flag deviations.
5. **Latency handling.** Extrapolate to the present, or integrate over a short postdictive window — never treat delayed data as current.
6. **Reliability-weighted fusion** (maximum-likelihood cue combination).
7. **Divisive normalization** for gain control and attention.
8. **Bounded temporal smoothing** (serial dependence) for stability.
9. **Parallel streams** for perception ("what") and action ("how/where").

## 11. SOFTWARE-REPLICATION NOTES (blueprint for `Jagat`, `Netra`, `Vaani`)

| Brain mechanism | Vyom design rule |
|---|---|
| **Every percept carries latency** | Each sensor reading is stored as `(value, t_sensed, t_received, source, reliability)`. There are no bare values. |
| **Extrapolate or postdict, never present stale data as now** | For continuously changing quantities (battery %, CPU, download progress), extrapolate to "now" with the forward model (B.7) and label it `estimated`. For discrete events, allow a short integration window before committing. Never serve `t_sensed` data as current. |
| **Change detection (SSA)** | Sensors emit on change, not stream. Identical repeated readings are suppressed; a deviant reading (a sudden drop, charging→not-charging) is amplified and gets salience (C.9/C.10). |
| **Prediction-error coding** | Pass upward only the difference from expectation (what `Dwar`'s top-down prediction expected). A routine reading that matches prediction stays quiet. |
| **Reafference cancellation** | Tag self-caused input: Vyom's own TTS audio is cancelled from STT; windows/files Vyom opened, and CPU load from its own models, are labelled "self". But watch for **deviations** from expected self-input (Vyom spoke yet heard garbled output → the audio device is failing), as auditory cortex does ([Eliades & Wang 2008](https://www.nature.com/articles/nature06910); [Schneider 2018](https://www.nature.com/articles/s41586-018-0520-5)). |
| **Reliability-weighted fusion** | When several sources report the same quantity (power state via pmset, IOKit, a UI scrape), weight by reliability and freshness ([Ernst & Banks 2002](https://www.nature.com/articles/415429a)). When they disagree badly, treat it as a conflict (C.11) and re-sample. Don't pick one at random. |
| **Bounded smoothing** | Smoothing noisy, slowly-varying signals toward recent values is allowed ([Fischer & Whitney 2014](https://www.nature.com/articles/nn.3689)); **never smooth across a detected change**. "Charging" doesn't inherit stickiness from the last reading. |
| **Fast gist, then refine** | Run a cheap fast pass (small model/heuristic) for gist and triage; escalate to a recurrent/heavier pass only for ambiguous inputs ([Kar 2019](https://www.nature.com/articles/s41593-019-0392-5)). Pairs with the Powertrain tiers. |
| **Attention as normalization** | In multi-source input (several speakers, many notifications), amplify the attended stream and suppress the others ([Mesgarani & Chang 2012](https://www.nature.com/articles/nature11020)); gain comes from `Dwar`'s goal bias. |
| **Separate "what" and "how" pipelines** | `Netra` identification (what is on screen) and action guidance (where to click) run as separate fast paths, as in the cua driver vs the vision LLM. |
| **Drift** | Embedding/recognition models drift — re-baseline periodically; a reading's meaning can change even if the raw value doesn't ([Schoonover 2021](https://www.nature.com/articles/s41586-021-03628-7)). |
| **Phantom-limb lesson** | A model of a subsystem that no longer receives input (a disconnected device, a revoked permission) must decay and be marked disconnected. Don't keep reporting it from memory. |

**The direct fix for the Jagat battery bug, from sensory cortex:** readings are timestamped and event-driven; the charging-state flip is a deviant event that cancels smoothing; a stale reading is either extrapolated (with uncertainty, labelled `estimated`) or re-sampled; multiple sources are fused by reliability, and a disagreement triggers a re-sample.

**Firing preconditions.** Sensors fire on change, deviance or prediction error. Self-caused changes are suppressed unless they deviate from expectation. Attended channels get gain; unattended ones stay quiet unless a deviant breaks through (B.5 burst path).

**Common simplification mistakes**
1. **Poll-and-cache** as the perception model → stale "current" values.
2. Treating readings as instantaneous (no latency/age recorded).
3. Streaming everything instead of signalling change or error.
4. No self/other tagging → echo loops, reacting to one's own actions.
5. Equal-weight or first-wins fusion across sources.
6. Smoothing across state changes.
7. A single fixed-depth pass for every input (no gist-then-refine).
8. Keeping models of disconnected inputs alive (the phantom-limb pattern).

## 12. Open questions & novel findings

- ⚠️ **Extrapolation vs postdiction vs differential latency** for compensating neural delay — still unresolved after 25 years of flash-lag debate ([Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036); Nijhawan 1994; Hogendoorn 2020 review).
- ⚠️ **Does serial dependence help perception or reflect a decision bias?** ([Fischer & Whitney 2014](https://www.nature.com/articles/nn.3689)).
- ⚠️ **How many odours can humans discriminate?** The "trillion" claim was shown to be an artifact of the estimation method ([Gerkin & Castro 2015](https://elifesciences.org/articles/08127)).
- ⚠️ **Phantom pain:** remapping vs preserved representation ([Makin 2013](https://www.nature.com/articles/ncomms2571)).
- 🔬 **Sensory cortex as a sensory–motor engine** — much of "sensory" activity is behavioural ([Stringer 2019](https://www.science.org/doi/10.1126/science.aav7893)).
- 🔬 **Corollary discharge in human speech**, directly relevant to Vyom's own voice.

## 13. Sources

**Hierarchy & streams**
- [Felleman & Van Essen 1991](https://www.cns.nyu.edu/~tony/vns/readings/felleman-vanessen-1991.pdf)
- [Goodale & Milner 1992](https://www.sciencedirect.com/science/article/abs/pii/0166223692903448)
- [Rauschecker & Tian 2000](https://www.pnas.org/doi/10.1073/pnas.97.22.11800)
- [Bastos 2015](https://doi.org/10.1016/j.neuron.2014.12.018)
- [Yamins 2014](https://www.pnas.org/doi/10.1073/pnas.1403112111)
- [Kar 2019](https://www.nature.com/articles/s41593-019-0392-5)
- [Lamme & Roelfsema 2000](https://doi.org/10.1016/S0166-2236(00)01657-X)
- [Thorpe 1996](https://www.nature.com/articles/381520a0)

**Prediction & self-cancellation**
- [Keller & Mrsic-Flogel 2018](https://www.sciencedirect.com/science/article/pii/S0896627318308572)
- [Keller 2012](https://www.sciencedirect.com/science/article/pii/S0896627312003844)
- [Schneider 2014](https://www.nature.com/articles/nature13724)
- [Schneider 2018](https://www.nature.com/articles/s41586-018-0520-5)
- [Eliades & Wang 2008](https://www.nature.com/articles/nature06910)
- [Ulanovsky 2003](https://www.nature.com/articles/nn1032)

**Time & stability**
- [Eagleman & Sejnowski 2000](https://www.science.org/doi/10.1126/science.287.5460.2036)
- [Fischer & Whitney 2014](https://www.nature.com/articles/nn.3689)

**Gain & integration**
- [Carandini & Heeger 2012](https://www.nature.com/articles/nrn3136)
- [Mesgarani & Chang 2012](https://www.nature.com/articles/nature11020)
- [Ernst & Banks 2002](https://www.nature.com/articles/415429a)
- [Botvinick & Cohen 1998](https://www.nature.com/articles/35784)
- [Niell & Stryker 2010](https://doi.org/10.1016/j.neuron.2010.01.033)
- [Stringer 2019](https://www.science.org/doi/10.1126/science.aav7893)

**Olfaction**
- [Stettler & Axel 2009](https://doi.org/10.1016/j.neuron.2009.09.005)
- [Schoonover 2021](https://www.nature.com/articles/s41586-021-03628-7)
- [Gerkin & Castro 2015](https://elifesciences.org/articles/08127)

**Plasticity & disorders**
- [Hensch 2005](https://www.nature.com/articles/nrn1787)
- [Makin 2013](https://www.nature.com/articles/ncomms2571)
- [Weiskrantz 1974](https://ora.ox.ac.uk/objects/uuid:bae71800-5f6f-4e75-a4af-c36cd6a5719d)
- [Zihl 1983](https://www.semanticscholar.org/paper/Selective-disturbance-of-movement-vision-after-Zihl-Cramon/5faea865b2469a0ad96f594a1639ddd6ad7dbf43)

---

**Citation caveats.**
- Links using `doi.org/...` (Bastos 2015, Stettler & Axel 2009, Niell & Stryker 2010, Lamme & Roelfsema 2000) resolve by DOI; titles/venues confirmed by search, landing pages not re-opened.
- **Eagleman & Sejnowski 2000** links via the reconstructed Science DOI (10.1126/science.287.5460.2036); **Weiskrantz 1974** links to the Oxford Research Archive copy and **Zihl 1983** to its Semantic Scholar entry (both *Brain*, paywalled originals).
- **Nijhawan 1994** (the motion-extrapolation account) and the **Hogendoorn 2020** flash-lag review, and the B.3/B.5 cross-references (**McGinley 2015**, **Hayat 2022**, **Crair & Malenka 1995**), are named without links here.
- Somatosensory homunculus detail, barrel cortex and Hubel & Wiesel are treated as textbook background.
