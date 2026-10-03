# Part 02 · A.2: Neurotransmitter and neuromodulator systems

> Brain-research study for Vyom's brain redevelopment. This is Part 2 of 24. The method and the 13-section template are described in [README.md](README.md).

**Summary.** The brain uses two kinds of chemical signalling.

- **Fast, "wired" transmission (glutamate, GABA).** It is point-to-point, takes about a millisecond, and carries the *content* of computation.
- **Slow, "broadcast" neuromodulation (dopamine, serotonin, norepinephrine, acetylcholine, histamine, orexin).**
  - Each system comes from a small source nucleus with very wide axon arbours.
  - It acts mostly through GPCRs, over hundreds of milliseconds to minutes.
  - These systems don't carry content. They set the **parameters** of the computation: learning rate, gain, exploration, patience and arousal ([Doya 2002](https://people.sissa.it/~ale/EvolNeurComp/2022/II_Doya_2002.pdf); [Marder 2012](https://pubmed.ncbi.nlm.nih.gov/23040802/)).

**The key correction.** The finding that matters most for a software brain, and one that recent work has overturned: **neuromodulators are *not* one global "mood" variable.** Their release is gated locally at each target, often independently of the source neurons' firing ([Mohebi 2019](https://www.nature.com/articles/s41586-019-1235-y); [Liu 2022](https://www.science.org/doi/10.1126/science.abn0532)).

---

## 1. Identity and location

| System | Source nucleus | Projects to | Main receptors |
|---|---|---|---|
| **Glutamate** | Every principal (excitatory) neuron | Everywhere, point-to-point | AMPA, NMDA, kainate (ion channels); mGluR1–8 (GPCRs) ([Traynelis 2010](https://pmc.ncbi.nlm.nih.gov/articles/PMC2964903/)) |
| **GABA** | Local interneurons; striatal and other projection neurons | Local circuits | GABA-A (Cl⁻ channel), synaptic *and* extrasynaptic; GABA-B (GPCR) ([Farrant & Nusser 2005](https://www.nature.com/articles/nrn1625)) |
| **Dopamine (DA)** | VTA, substantia nigra pars compacta | Striatum (incl. nucleus accumbens), PFC, amygdala, hippocampus | D1-like (excitatory, Gs), D2-like (inhibitory, Gi) |
| **Serotonin (5-HT)** | Dorsal and median raphe | Almost the entire forebrain | Many subtypes, including 5-HT1A (inhibitory) and 5-HT2A (excitatory, plasticity) ([Carhart-Harris & Nutt 2017](https://journals.sagepub.com/doi/full/10.1177/0269881117725915)) |
| **Norepinephrine (NE)** | Locus coeruleus (LC), a small pontine nucleus | Whole cortex, thalamus, hippocampus, cerebellum, spinal cord ([Poe 2020](https://www.nature.com/articles/s41583-020-0360-9)) | α1 (Gq), α2 (Gi; also the LC's own autoreceptor), β (Gs) |
| **Acetylcholine (ACh)** | Basal forebrain (to cortex and hippocampus); brainstem PPT/LDT; striatal cholinergic interneurons | Cortex, hippocampus, thalamus; striatum locally | Nicotinic (ion channel), muscarinic M1–M5 ([Picciotto 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3466476/)) |
| **Histamine (HA)** | Tuberomammillary nucleus (TMN), posterior hypothalamus | Almost the whole brain ([Haas 2008](https://journals.physiology.org/doi/pdf/10.1152/physrev.00043.2007)) | H1, H2 (postsynaptic); H3 (autoreceptor) |
| **Orexin / hypocretin** | Lateral hypothalamus | LC, TMN, raphe, VTA, basal forebrain, cortex, i.e. the other arousal systems ([Saper 2010](https://www.sciencedirect.com/science/article/pii/S0896627310009748)) | OX1R, OX2R |

Two complications to the simple picture:

- **Co-transmission is normal.** Dopamine neurons also release **GABA**, loaded through the vesicular transporter VMAT2, and this rapidly inhibits striatal output ([Tritsch 2012](https://www.nature.com/articles/nature11466)). "One neuron, one transmitter" is false.
- **Source nuclei are modular, not uniform.**
  - Dorsal raphe 5-HT neurons split into a cortex-projecting stream and a subcortex-projecting stream. Both are excited by reward but respond *oppositely* to punishment ([Ren 2018](https://pmc.ncbi.nlm.nih.gov/articles/PMC6173627/)).
  - The LC has differentiated, target-specific ensembles ([Totah 2018](https://research.manchester.ac.uk/en/publications/the-locus-coeruleus-is-a-complex-and-differentiated-neuromodulato/)).

## 2. Micro: cells, receptors, motifs

- **Glutamate.**
  - AMPA receptors carry fast excitation.
  - **NMDA receptors** are the coincidence detector covered in A.1.
  - **mGluRs** are slow and modulatory. Together with muscarinic receptors, they keep pyramidal-cell dendrites coupled to the cell body ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)).
  - Full receptor biology: [Traynelis 2010](https://pmc.ncbi.nlm.nih.gov/articles/PMC2964903/).
- **GABA.**
  - **Phasic** inhibition is synaptic and millisecond-scale.
  - **Tonic** inhibition comes from extrasynaptic GABA-A receptors responding to ambient GABA. It sets a continuous "shunt" on the neuron's excitability ([Farrant & Nusser 2005](https://www.nature.com/articles/nrn1625)). Inhibition therefore has its own fast and slow channels.
  - ⚠️ In development GABA can be **depolarising** until the chloride exporter KCC2 matures ([Ben-Ari 2002](https://www.nature.com/articles/nrn920)). How much of that is an experimental artifact is contested ([Bregestovski & Bernard 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3329772/)).
- **Same signal, opposite effects.** One neuromodulator can push in opposite directions depending on the receptor. D1 vs D2, 5-HT1A vs 5-HT2A, and α2 vs α1/β are opposed pairs. The receptor profile at the target decides the effect, not the molecule.
- **Dopamine release geometry: the "domain-overlap" model.**
  - At baseline, dopamine activates only receptors within about a micrometre of each release site.
  - When dopamine neurons fire in synchrony, those domains overlap and the signal becomes broad ([Liu, Goel & Kaeser 2021](https://www.nature.com/articles/s41583-021-00455-7)).
  - So dopamine is neither purely "diffuse volume transmission" nor purely synaptic.
- **ACh is also precise.** Cortical ACh arrives in **phasic, second-scale transients** tied to cues, not just as slow diffuse tone ([Sarter, Parikh & Howe 2009](https://www.nature.com/articles/nrn2635)).
- **Local control of release (striatum).**
  - Cholinergic interneurons fire **action potentials that start in distal dopamine axons**, via nicotinic receptors. That triggers dopamine release *without the dopamine cell body firing* ([Liu et al. 2022](https://www.science.org/doi/10.1126/science.abn0532)).
  - Striatal dopamine and ACh also fluctuate together in an intrinsic **~2 Hz rhythm**, even when no reward is present ([Krok 2023](https://www.nature.com/articles/s41586-023-05995-9)).

## 3. Meso: what each system signals

**Dopamine**

- **Reward prediction error (RPE).** Dopamine neurons burst for unexpected rewards, shift that response to the cues that predict reward, and **pause** when an expected reward is omitted ([Schultz, Dayan & Montague 1997](https://www.jstor.org/stable/2893707)).
- The response moves backwards from reward to cue **gradually, through intermediate time points**, exactly like the TD error in machine learning ([Amo 2022](https://www.nature.com/articles/s41593-022-01109-2)).
- **Distributional code.** Individual dopamine neurons are differently "optimistic" or "pessimistic", so the population encodes a whole **distribution** of possible future reward, not just its mean ([Dabney 2020](https://www.nature.com/articles/s41586-019-1924-6)).
- **Release differs from firing.**
  - Dopamine *release* in the nucleus accumbens tracks moment-to-moment **value and motivation**, even when VTA *firing* shows only RPE ([Mohebi 2019](https://www.nature.com/articles/s41586-019-1235-y)).
  - Berke's synthesis: dopamine is a dynamic estimate of **"is it worth spending a limited resource (energy, time, attention) right now?"** ([Berke 2018](https://www.nature.com/articles/s41593-018-0152-y)).
- **Tonic dopamine as opportunity cost.** Tonic dopamine encodes the average reward rate. That sets how costly it is to be idle, and so sets response **vigour** ([Niv et al. 2007](https://link.springer.com/article/10.1007/s00213-006-0502-4)).

**Serotonin**

- It **resists simple theories** ([Dayan & Huys 2015](https://elifesciences.org/articles/07390)).
- Activating serotonin neurons **increases patience**: animals wait longer for delayed rewards ([Miyazaki 2014](https://www.cell.com/article/S0960-9822(14)00904-X/fulltext)).
- It runs on several timescales at once ([Cohen, Amoroso & Uchida 2015](https://elifesciences.org/articles/06346)):
  - tonic firing shifts over **minutes** between reward and punishment contexts;
  - phasic bursts follow punishment;
  - phasic bursts also follow reward cues.
- Serotonin neurons fire when a fully predicted reward is omitted. This links them to flexibility, i.e. lower choice "stickiness" ([Matias 2017](https://datadryad.org/dataset/doi:10.5061/dryad.649nk)).
- 🔬 **2025 unifying account: a "prospective code for value."** The raphe receives a distributed value signal and outputs a **mixture of value and its time derivative**. That pre-compensates for slow, leaky integration downstream, and explains why serotonin neurons respond to both reward and punishment ([Harkin et al. 2025, *Nature*](https://ideas.repec.org/a/nat/nature/v641y2025i8064d10.1038_s41586-025-08731-7.html)).

**Norepinephrine (locus coeruleus)**

- **Adaptive gain theory** describes two firing modes ([Aston-Jones & Cohen 2005](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709)):
  - **Phasic mode:** moderate tonic firing plus sharp, task-locked bursts. Supports focused **exploitation**.
  - **High-tonic mode:** distractible, scanning. Supports **exploration** and disengagement.
- **Unexpected uncertainty.** NE signals that the context has changed without warning and the current model is wrong ([Yu & Dayan 2005](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)).
- **"Network reset."** Phasic NE interrupts the currently active functional networks so new ones can form ([Bouret & Sara 2005](https://www.cell.com/neuron/fulltext/S0896-6273(12)00819-7)).

**Acetylcholine**

- **Expected uncertainty.** ACh tracks how *known* the unreliability of current cues is ([Yu & Dayan 2005](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)).
- **Cue detection.** Second-scale prefrontal ACh transients mark detection of a behaviourally significant cue, not reward delivery ([Parikh 2007](https://www.semanticscholar.org/paper/Prefrontal-Acetylcholine-Release-Controls-Cue-on-Parikh-Kozak/c40f0f05084a05513c259225f25c50c5756f79a1)).
- **Surprise broadcast.** Basal forebrain cholinergic neurons fire fast, cortex-wide bursts to **surprising** reward or punishment ([Hangya 2015](https://www.sciencedaily.com/releases/2015/08/150827130143.htm)).
- **Encode vs retrieve switch.** High ACh puts the hippocampus into encoding mode; low ACh lets it retrieve and consolidate ([Hasselmo 2006](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)).

**Histamine**

- A **vigilance** signal. TMN neurons fire slowly (<10 Hz) and tonically, **only during waking**, and more with higher vigilance ([Takahashi, Lin & Sakai 2006](https://www.semanticscholar.org/search?q=Neuronal%20Activity%20of%20Histaminergic%20Tuberomammillary%20Neurons%20During%20Wake%E2%80%93Sleep%20States%20in%20the%20Mouse)).

**Orexin**

- A **wake-state stabiliser driven by energy state.**
- Optogenetic stimulation of orexin neurons raises the probability of waking from slow-wave or REM sleep ([Adamantidis 2007](https://www.nature.com/articles/nature06310)).
- These neurons sense **macronutrient balance**: amino acids excite them, glucose inhibits them, and the two inputs combine nonlinearly ([Karnani 2011](https://www.cell.com/neuron/fulltext/S0896-6273(11)00782-3)).

## 4. Macro: role in the whole mind

Doya's influential mapping treats the neuromodulators as **meta-learning parameters** ([Doya 2002](https://people.sissa.it/~ale/EvolNeurComp/2022/II_Doya_2002.pdf)):

| Modulator | Meta-parameter (Doya) | Later refinements |
|---|---|---|
| DA | Reward prediction error (the learning signal) | Plus value/vigour; distributional; possibly causal ([Berke](https://www.nature.com/articles/s41593-018-0152-y); [Dabney](https://www.nature.com/articles/s41586-019-1924-6); [Jeong](https://www.science.org/doi/10.1126/science.abq6740)) |
| 5-HT | Time scale of prediction (discount factor) | Patience, withdrawal, prospective value ([Miyazaki](https://www.cell.com/article/S0960-9822(14)00904-X/fulltext); [Harkin 2025](https://ideas.repec.org/a/nat/nature/v641y2025i8064d10.1038_s41586-025-08731-7.html)) |
| NE | Randomness of action choice (inverse temperature) | Gain, exploration, unexpected uncertainty, reset ([Aston-Jones & Cohen](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709); [Yu & Dayan](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)) |
| ACh | Learning rate / speed of memory update | Expected uncertainty; encoding vs consolidation ([Hasselmo](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)) |

**Brain state.** Histamine, orexin, NE, ACh and 5-HT together depolarise thalamocortical and cortical neurons. That suppresses sleep rhythms and puts the brain into a state ready for processing ([Lee & Dan 2012](https://www.semanticscholar.org/paper/Neuromodulation-of-Brain-States-Lee-Dan/0f615a3c96dff64dbb1b36ebe32a0ea15958bc94)).

**Same wiring, different circuits.** Neuromodulators let the *same* hard-wired circuit produce many different outputs ([Marder 2012](https://pubmed.ncbi.nlm.nih.gov/23040802/)).

## 5. Firing: when and why

| System | Baseline (tonic) | Evoked (phasic) | Timescale | Sleep |
|---|---|---|---|---|
| Glu / GABA | Spontaneous; tonic GABA shunt from ambient transmitter | Every spike | ms | Active in all states |
| DA | Pacemaker-like tonic firing; tonic level ≈ average reward rate ([Niv 2007](https://link.springer.com/article/10.1007/s00213-006-0502-4)) | Burst to unexpected reward or cue; **pause** on omission ([Schultz 1997](https://www.jstor.org/stable/2893707)); local release without somatic firing ([Mohebi](https://www.nature.com/articles/s41586-019-1235-y); [Liu](https://www.science.org/doi/10.1126/science.abn0532)) | ~100 ms bursts; ~2 Hz intrinsic striatal rhythm ([Krok](https://www.nature.com/articles/s41586-023-05995-9)) | — |
| 5-HT | Slow, regular; tonic shifts over **minutes** with context ([Cohen 2015](https://elifesciences.org/articles/06346)) | Punishment; reward cues; omission of predicted reward ([Matias 2017](https://datadryad.org/dataset/doi:10.5061/dryad.649nk)) | Sub-second to minutes | — |
| NE (LC) | Low tonic = drowsy; high tonic = exploring ([Aston-Jones & Cohen](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709)) | Bursts to salient or unexpected events; LC spikes precede pupil dilation ([Joshi 2016](https://www.semanticscholar.org/paper/Relationships-between-Pupil-Diameter-and-Neuronal-Joshi-Li/32bfeba4fb2e3e6d3e1dd184324b7b929f9159aa)) | 100s of ms bursts | **Infraslow ~1 cycle/min oscillation in NREM** ([Kjaerby 2022](https://www.nature.com/articles/s41593-023-01313-8)) |
| ACh | High in wake and REM, low in NREM ([Hasselmo](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)) | Surprising reinforcement ([Hangya](https://www.sciencedaily.com/releases/2015/08/150827130143.htm)); cue detection ([Parikh](https://www.semanticscholar.org/paper/Prefrontal-Acetylcholine-Release-Controls-Cue-on-Parikh-Kozak/c40f0f05084a05513c259225f25c50c5756f79a1)) | Sub-second to seconds | REM: high |
| HA | Fires **only in wake**, <10 Hz ([Takahashi 2006](https://www.semanticscholar.org/search?q=Neuronal%20Activity%20of%20Histaminergic%20Tuberomammillary%20Neurons%20During%20Wake%E2%80%93Sleep%20States%20in%20the%20Mouse)) | Tracks vigilance level | Seconds to minutes | Silent |
| Orexin | Wake-active | Stimulation raises the probability of waking ([Adamantidis 2007](https://www.nature.com/articles/nature06310)); nutrient state changes rate ([Karnani 2011](https://www.cell.com/neuron/fulltext/S0896-6273(11)00782-3)) | Seconds to hours | Low |

**How the signal ends: active clearance.** Each transmitter is actively removed after release: by reuptake transporters for the monoamines, and by acetylcholinesterase for ACh. A neuromodulatory signal is therefore **actively ended**, not left to fade on its own ([Purves, *Neuroscience*](https://www.ncbi.nlm.nih.gov/books/NBK10799/); [Picciotto 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3466476/)).

## 6. Wiring: what the source nuclei listen to and drive

- **LC (NE).**
  - Inputs: prominent direct input from **ACC and OFC**, the regions that judge task utility. Frontal cortex sets LC mode ([Aston-Jones & Cohen 2005](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709)).
  - Outputs: the whole brain, with partly target-specific modules ([Totah 2018](https://research.manchester.ac.uk/en/publications/the-locus-coeruleus-is-a-complex-and-differentiated-neuromodulato/); [Poe 2020](https://www.nature.com/articles/s41583-020-0360-9)).
- **VTA/SNc (DA).**
  - Inputs: glutamatergic inputs already deliver a reward-prediction-error signal to dopamine neurons ([Neuron 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00979-0)). The RPE is partly computed upstream and partly assembled at the dopamine cell.
  - Outputs: striatum, PFC, limbic regions.
  - Release is then **re-gated locally** by striatal ACh ([Liu 2022](https://www.science.org/doi/10.1126/science.abn0532)).
- **Dorsal raphe (5-HT).**
  - Inputs: a distributed value signal ([Harkin 2025](https://ideas.repec.org/a/nat/nature/v641y2025i8064d10.1038_s41586-025-08731-7.html)).
  - Outputs: two parallel streams (cortical vs subcortical) with opposite aversive responses ([Ren 2018](https://pmc.ncbi.nlm.nih.gov/articles/PMC6173627/)).
- **Orexin.**
  - Inputs: nutrient and energy signals ([Karnani 2011](https://www.cell.com/neuron/fulltext/S0896-6273(11)00782-3)).
  - Outputs: excites the wake-promoting monoaminergic and cholinergic nuclei. Those nuclei in turn mutually inhibit the sleep-promoting nuclei, forming a **flip-flop switch** that orexin stabilises ([Saper et al. 2010](https://www.sciencedirect.com/science/article/pii/S0896627310009748)).
- **Glia as an extra relay.** NE can act **through astrocytes**: α1A receptors → ATP → adenosine → presynaptic depression ([Lefton 2025](https://www.science.org/doi/10.1126/science.adq5480), from A.1).

## 7. Neuromodulation and state dependence (the systems acting on each other)

- **Inverted U.** PFC working memory needs a *moderate* level of NE and DA. Too little or too much impairs it. Stress floods PFC with catecholamines and **takes it offline**, handing control to more habitual circuits ([Arnsten 2009](https://www.nature.com/articles/nrn2648)).
- **DA–ACh coupling in striatum.** The two are tightly coordinated. ACh can trigger dopamine release directly ([Liu 2022](https://www.science.org/doi/10.1126/science.abn0532)), and their spontaneous rhythms keep a fixed relationship that mirrors reward-evoked patterns ([Krok 2023](https://www.nature.com/articles/s41586-023-05995-9)).
- **The arousal hierarchy.** Orexin drives LC, TMN, raphe and basal forebrain. Losing orexin destabilises the whole wake state, causing more sleep/wake transitions and more time in "in-between" states ([Saper 2010](https://www.sciencedirect.com/science/article/pii/S0896627310009748)).
- **Feedback can shape output only when the modulators allow it.** mGluR/muscarinic tone keeps the apical dendrite coupled to the cell body ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)). Whether top-down context can affect output at all is set by neuromodulatory state.

## 8. Plasticity and learning rules

- **DA, NE and ACh act as the "third factor."** They turn a decaying synaptic eligibility trace into a lasting weight change ([Gerstner 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)).
- **The dopamine signal itself is learned.** Its response migrates from reward to cue over trials ([Amo 2022](https://www.nature.com/articles/s41593-022-01109-2)).
- **ACh sets the memory mode.** High ACh means encode new input; low ACh means consolidate and retrieve ([Hasselmo 2006](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)).
- **NE structures sleep consolidation.** Infraslow NE oscillations during NREM sleep organise sleep microstructure: spindle-rich sleep vs micro-arousals. Suppressing NE at regular intervals after learning **improved memory** ([Kjaerby 2022](https://www.nature.com/articles/s41593-023-01313-8)).
- **5-HT2A drives plasticity.** Psychedelics trigger structural plasticity by activating **intracellular** (Golgi-located) 5-HT2A receptors → mTOR ([Vargas 2023](https://www.science.org/doi/10.1126/science.adf0435)). ⚠️ A 2025 report found psychedelic-induced plasticity in neurons *lacking* 5-HT2A ([Mol Psychiatry 2025](https://www.nature.com/articles/s41380-025-03257-w)).
- **Ketamine.** It blocks NMDA receptors, leading to BDNF/mTOR-driven synaptogenesis and a rapid antidepressant effect ([Zanos & Gould 2018](https://www.nature.com/articles/mp2017255)). 🔬 A 2025 study points to **adenosine signalling** as a mechanism shared by ketamine and ECT ([Nature 2025](https://www.nature.com/articles/s41586-025-09755-9)).

## 9. Failure modes

| Disorder | What breaks | What it reveals |
|---|---|---|
| **Parkinson's** | Dopamine markers in dorsal putamen are **virtually gone by 4 years after diagnosis**, while some nigral cell bodies survive for decades ([Kordower 2013](https://academic.oup.com/brain/article-pdf/136/8/2419/11140480/awt192.pdf)) | The **axonal release apparatus** fails first. Fast dopamine dynamics aren't needed to *move*, but are needed for reward-driven performance ([Cai 2024](https://www.nature.com/articles/s41586-024-08038-z)) |
| **Schizophrenia** | Raised **presynaptic striatal dopamine**, the "final common pathway" ([Howes & Kapur 2009](https://www.researchgate.net/publication/24237892_The_Dopamine_Hypothesis_of_Schizophrenia_Version_III--The_Final_Common_Pathway)) | Dopamine assigns **salience**; too much makes irrelevant things feel meaningful |
| **Narcolepsy** | **85–95% loss of orexin neurons** ([Thannickal 2000](https://www.sciencedirect.com/science/article/pii/S0896627300000581)); 🔬 a 2026 report adds LC degeneration ([Nat Commun 2026](https://www.nature.com/articles/s41467-026-70899-x)) | Without the stabiliser, the sleep/wake flip-flop **flickers** |
| **Alzheimer's** | The LC is the **earliest site of tau pathology**, decades before cortical tangles ([Braak 2011](https://pmc.ncbi.nlm.nih.gov/articles/PMC13211810/)) | Neuromodulatory nuclei are the brain's most vulnerable "single points of failure" |
| **Anti-NMDAR encephalitis** | Antibodies remove NMDA receptors → **psychosis, memory loss, seizures, dyskinesia, coma** ([Dalmau 2008](https://pmc.ncbi.nlm.nih.gov/articles/PMC3983958/)) | NMDA coincidence detection underlies coherent cognition |
| **Acute stress** | Catecholamine flood → PFC offline ([Arnsten 2009](https://www.nature.com/articles/nrn2648)) | Modulators *switch which systems are in control* |
| **Depression and 5-HT** | ⚠️ An umbrella review found **no convincing evidence** that depression is caused by low serotonin ([Moncrieff 2022](https://kclpure.kcl.ac.uk/portal/en/publications/the-serotonin-theory-of-depression-a-systematic-umbrella-review-o/)); this is strongly contested ([rebuttal](https://www.nature.com/articles/s41380-023-02095-y)) | "Chemical imbalance" is too simple. Serotonin probably shapes **plasticity and coping** rather than encoding mood level ([Carhart-Harris & Nutt](https://journals.sagepub.com/doi/full/10.1177/0269881117725915)) |
| **Antihistamine sedation** | Blocking H1 receptors in the brain causes drowsiness ([Haas 2008](https://journals.physiology.org/doi/pdf/10.1152/physrev.00043.2007)) | Histamine helps hold the wake state |

## 10. Computational principle

1. **Separate content from parameters.** Glutamate and GABA compute. Modulators set the learning rate, gain/temperature, discount, and plasticity gate ([Doya 2002](https://people.sissa.it/~ale/EvolNeurComp/2022/II_Doya_2002.pdf)).
2. **Uncertainty bookkeeping.** ACh means "my cues are known to be noisy, so rely more on priors". NE means "the world changed, so throw out the model" ([Yu & Dayan 2005](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)).
3. **Explore/exploit control** through LC mode ([Aston-Jones & Cohen](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709)).
4. **Prediction-error learning**, TD-like, with a distributional twist ([Amo](https://www.nature.com/articles/s41593-022-01109-2); [Dabney](https://www.nature.com/articles/s41586-019-1924-6)).
5. **Resource allocation.** Dopamine asks "is this worth the effort?" ([Berke](https://www.nature.com/articles/s41593-018-0152-y)); serotonin asks "how long should I wait?" ([Miyazaki](https://www.cell.com/article/S0960-9822(14)00904-X/fulltext)).
6. **Bistable state switching with hysteresis** for wake/sleep ([Saper 2010](https://www.sciencedirect.com/science/article/pii/S0896627310009748)).
7. **Broadcast, then local gating.** A global signal is re-gated by the local circuit at each target ([Mohebi](https://www.nature.com/articles/s41586-019-1235-y); [Liu](https://www.science.org/doi/10.1126/science.abn0532); [Liu, Goel & Kaeser](https://www.nature.com/articles/s41583-021-00455-7)).

## 11. Software replication notes

**Freshness and timing**

- **Each modulator has two channels with different lifetimes.**
  - *Phasic* events last 100 ms to a few seconds.
  - *Tonic* levels drift over minutes (5-HT context, [Cohen 2015](https://elifesciences.org/articles/06346); DA average reward rate, [Niv 2007](https://link.springer.com/article/10.1007/s00213-006-0502-4)).
  - Arousal state (orexin/HA) changes over hours.
  - Store them as separate variables with **separate decay constants**.
- **Signals are actively cleared.** Reuptake and enzymes mean a phasic signal *ends on purpose*. A "surprise" flag that is still set three turns later is a bug, not memory.
- **NE is the brain's cache-invalidation signal.** "Unexpected uncertainty" ([Yu & Dayan](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)) and "network reset" ([Bouret & Sara](https://www.cell.com/neuron/fulltext/S0896-6273(12)00819-7)) mean that when observations break expectations, the system should **drop held beliefs and re-sample the world**. This is the missing half of a Freshness Contract: aging data is one trigger for a refresh, and *surprise* should be another.
- **Arousal gates processing.** HA and orexin define whether the system is "awake enough" to run costly faculties, and orexin integrates the energy budget ([Karnani 2011](https://www.cell.com/neuron/fulltext/S0896-6273(11)00782-3)). The software analogue is an arousal level, driven by user presence, system load and battery, that decides which background faculties may run. Use **hysteresis**, like the flip-flop, so the state doesn't flicker.

**Firing preconditions to copy**

- **Burst only on prediction error**, not on every reward-like keyword. A fully predicted outcome gets **no** dopamine response ([Schultz 1997](https://www.jstor.org/stable/2893707)). The *omission* of an expected outcome is itself a signal (a pause, i.e. a negative RPE).
- **Commit learning only with a third factor.** No write to long-term memory without a DA/NE/ACh-like event while the eligibility trace is still alive.
- **ACh-like mode switch.** Use "encoding" mode when the user is present and engaged, and "consolidation" mode when idle ([Hasselmo](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)). Don't run both at full strength at once.

**Common modelling mistakes**

1. **Dopamine = pleasure or reward.** It is prediction error plus "worth the effort", and it is distributional.
2. **Serotonin = happiness.** It concerns patience, discounting, coping and prospective value; the depression link is disputed.
3. **One global "mood" scalar.** Release is target-specific and locally gated, and the source nuclei are modular.
4. **Modulators that *cause* actions directly.** They tune parameters; their effects come from changing gain, threshold, learning rate and temperature.
5. **Monotonic effects.** NE/DA effects in PFC follow an inverted U; too much is as bad as too little ([Arnsten](https://www.nature.com/articles/nrn2648)).
6. **Ignoring receptor sign.** The same molecule excites or inhibits depending on the target's receptor.
7. **Missing opponent and paired systems**, such as DA/ACh in striatum or serotonin's two streams.
8. **Implementing only dopamine.** Without NE, ACh and 5-HT the agent has no surprise-reset, no trust calibration and no patience.

**Mapping to Vyom (`docs/BRAIN.md`)**

- Prerna currently covers dopamine (RPE/drive). The planned **`Bhaav`** layer would add:
  - **NE:** surprise → invalidate cached percepts and shift toward exploration. This directly addresses the stale-Jagat problem.
  - **ACh:** cue reliability → how far to trust a percept versus prior expectation; plus the encode/consolidate switch that should gate `Manthan`.
  - **5-HT:** patience and discounting; giving up on futile retries (links to the A.1 astrocyte futility finding).
  - **Orexin/HA:** an arousal and energy state that gates background faculties.

## 12. Open questions and new findings

- ⚠️ **TD error vs causal learning.**
  - [Jeong 2022 (ANCCR)](https://www.science.org/doi/10.1126/science.abq6740) argues dopamine signals *retrospective causal* association, not TD error.
  - [Qian et al. 2025](https://www.nature.com/articles/s41593-025-01915-4) finds dopamine tracks *prospective* contingency, which TD with the right state representation explains and ANCCR doesn't.
  - This is still actively debated; see the review in [Nat Neurosci 2024](https://www.nature.com/articles/s41593-024-01705-4).
- 🔬 **Release without firing.** Axonal action potentials started by ACh ([Liu 2022](https://www.science.org/doi/10.1126/science.abn0532)) and motivation signals present in release but absent in firing ([Mohebi 2019](https://www.nature.com/articles/s41586-019-1235-y)). Much of what a neuromodulator "means" may be decided at the target.
- 🔬 **Dopamine dynamics aren't needed for movement.** L-DOPA restores movement *without* restoring fast dopamine dynamics, but reward learning still needs them ([Cai 2024](https://www.nature.com/articles/s41586-024-08038-z)).
- 🔬 **A unified serotonin theory?** Prospective value as value plus its derivative ([Harkin 2025](https://ideas.repec.org/a/nat/nature/v641y2025i8064d10.1038_s41586-025-08731-7.html)); and a 2026 paper reports that [serotonin reduces belief stickiness](https://www.nature.com/articles/s44220-026-00621-9).
- 🔬 **NE and sleep consolidation.** The NE oscillation during NREM may be a consolidation clock ([Kjaerby 2022](https://www.nature.com/articles/s41593-023-01313-8); [LC as NREM–REM gatekeeper, 2024](https://www.nature.com/articles/s41593-024-01822-0)). Part 21 picks this up.
- ⚠️ **How necessary is histamine for wakefulness?** A 2019 reassessment questions TMN's role in arousal control ([J Neurosci 2019](https://www.jneurosci.org/content/39/45/8929)). Paradoxically, narcolepsy patients have **more** TMN histamine neurons ([Valko 2013](https://onlinelibrary.wiley.com/doi/abs/10.1002/ana.24019)).
- ⚠️ **Is developmental excitatory GABA partly an artifact?** ([Ben-Ari 2002](https://www.nature.com/articles/nrn920) vs [Bregestovski & Bernard 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3329772/))
- **Measurement is changing.** Genetically encoded sensors (GRAB, dLight) now show release with sub-second, cell-type resolution ([Sabatini & Tian 2020](https://www.sciencedirect.com/science/article/pii/S0896627320307601)). Much of the textbook picture predates them.

## 13. Sources

**Frameworks and reviews**
- [Doya 2002](https://people.sissa.it/~ale/EvolNeurComp/2022/II_Doya_2002.pdf)
- [Yu & Dayan 2005](https://www.gatsby.ucl.ac.uk/~dayan/papers/yud2005.pdf)
- [Marder 2012](https://pubmed.ncbi.nlm.nih.gov/23040802/)
- [Lee & Dan 2012](https://www.semanticscholar.org/paper/Neuromodulation-of-Brain-States-Lee-Dan/0f615a3c96dff64dbb1b36ebe32a0ea15958bc94)
- [Sabatini & Tian 2020](https://www.sciencedirect.com/science/article/pii/S0896627320307601)
- [Purves, *Neuroscience* (NCBI)](https://www.ncbi.nlm.nih.gov/books/NBK10799/)

**Glutamate / GABA**
- [Traynelis 2010](https://pmc.ncbi.nlm.nih.gov/articles/PMC2964903/)
- [Farrant & Nusser 2005](https://www.nature.com/articles/nrn1625)
- [Ben-Ari 2002](https://www.nature.com/articles/nrn920)
- [Bregestovski & Bernard 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3329772/)
- [Dalmau 2008 / review](https://pmc.ncbi.nlm.nih.gov/articles/PMC3983958/)
- [Zanos & Gould 2018](https://www.nature.com/articles/mp2017255)
- [Adenosine–ketamine/ECT 2025](https://www.nature.com/articles/s41586-025-09755-9)

**Dopamine**
- [Schultz, Dayan & Montague 1997](https://www.jstor.org/stable/2893707)
- [Niv 2007](https://link.springer.com/article/10.1007/s00213-006-0502-4)
- [Berke 2018](https://www.nature.com/articles/s41593-018-0152-y)
- [Mohebi 2019](https://www.nature.com/articles/s41586-019-1235-y)
- [Dabney 2020](https://www.nature.com/articles/s41586-019-1924-6)
- [Liu, Goel & Kaeser 2021](https://www.nature.com/articles/s41583-021-00455-7)
- [Liu 2022](https://www.science.org/doi/10.1126/science.abn0532)
- [Amo 2022](https://www.nature.com/articles/s41593-022-01109-2)
- [Jeong 2022](https://www.science.org/doi/10.1126/science.abq6740)
- [Qian 2025](https://www.nature.com/articles/s41593-025-01915-4)
- [Krok 2023](https://www.nature.com/articles/s41586-023-05995-9)
- [Cai 2024](https://www.nature.com/articles/s41586-024-08038-z)
- [Tritsch 2012](https://www.nature.com/articles/nature11466)
- [Glutamate RPE inputs 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00979-0)
- [Kordower 2013](https://academic.oup.com/brain/article-pdf/136/8/2419/11140480/awt192.pdf)
- [Howes & Kapur 2009](https://www.researchgate.net/publication/24237892_The_Dopamine_Hypothesis_of_Schizophrenia_Version_III--The_Final_Common_Pathway)

**Serotonin**
- [Dayan & Huys 2015](https://elifesciences.org/articles/07390)
- [Cohen 2015](https://elifesciences.org/articles/06346)
- [Miyazaki 2014](https://www.cell.com/article/S0960-9822(14)00904-X/fulltext)
- [Matias 2017 data](https://datadryad.org/dataset/doi:10.5061/dryad.649nk)
- [Ren 2018](https://pmc.ncbi.nlm.nih.gov/articles/PMC6173627/)
- [Harkin 2025](https://ideas.repec.org/a/nat/nature/v641y2025i8064d10.1038_s41586-025-08731-7.html)
- [Carhart-Harris & Nutt 2017](https://journals.sagepub.com/doi/full/10.1177/0269881117725915)
- [Vargas 2023](https://www.science.org/doi/10.1126/science.adf0435)
- [Moncrieff 2022](https://kclpure.kcl.ac.uk/portal/en/publications/the-serotonin-theory-of-depression-a-systematic-umbrella-review-o/) and [rebuttal](https://www.nature.com/articles/s41380-023-02095-y)

**Norepinephrine**
- [Aston-Jones & Cohen 2005](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.28.061604.135709)
- [Bouret & Sara 2005 (via Sara & Bouret 2012)](https://www.cell.com/neuron/fulltext/S0896-6273(12)00819-7)
- [Poe 2020](https://www.nature.com/articles/s41583-020-0360-9)
- [Totah 2018](https://research.manchester.ac.uk/en/publications/the-locus-coeruleus-is-a-complex-and-differentiated-neuromodulato/)
- [Joshi 2016](https://www.semanticscholar.org/paper/Relationships-between-Pupil-Diameter-and-Neuronal-Joshi-Li/32bfeba4fb2e3e6d3e1dd184324b7b929f9159aa)
- [Kjaerby 2022](https://www.nature.com/articles/s41593-023-01313-8)
- [Arnsten 2009](https://www.nature.com/articles/nrn2648)
- [Braak 2011 (via review)](https://pmc.ncbi.nlm.nih.gov/articles/PMC13211810/)
- [Lefton 2025](https://www.science.org/doi/10.1126/science.adq5480)

**Acetylcholine**
- [Hasselmo 2006](https://www.bu.edu/hasselmo/HasselmoCurrOpinion2006.pdf)
- [Picciotto 2012](https://pmc.ncbi.nlm.nih.gov/articles/PMC3466476/)
- [Sarter 2009](https://www.nature.com/articles/nrn2635)
- [Parikh 2007](https://www.semanticscholar.org/paper/Prefrontal-Acetylcholine-Release-Controls-Cue-on-Parikh-Kozak/c40f0f05084a05513c259225f25c50c5756f79a1)
- [Hangya 2015](https://www.sciencedaily.com/releases/2015/08/150827130143.htm)

**Histamine / orexin**
- [Haas 2008](https://journals.physiology.org/doi/pdf/10.1152/physrev.00043.2007)
- [Takahashi 2006](https://www.semanticscholar.org/search?q=Neuronal%20Activity%20of%20Histaminergic%20Tuberomammillary%20Neurons%20During%20Wake%E2%80%93Sleep%20States%20in%20the%20Mouse)
- [TMN reassessment 2019](https://www.jneurosci.org/content/39/45/8929)
- [Valko 2013](https://onlinelibrary.wiley.com/doi/abs/10.1002/ana.24019)
- [Adamantidis 2007](https://www.nature.com/articles/nature06310)
- [Saper 2010](https://www.sciencedirect.com/science/article/pii/S0896627310009748)
- [Thannickal 2000](https://www.sciencedirect.com/science/article/pii/S0896627300000581)
- [Karnani 2011](https://www.cell.com/neuron/fulltext/S0896-6273(11)00782-3)
- [Narcolepsy + LC 2026](https://www.nature.com/articles/s41467-026-70899-x)

---

**Caveats.** Three sources were paywalled, so the claims drawn from them come from search-result summaries only: the 2026 narcolepsy/LC paper, the 2019 TMN reassessment, and the full text of Harkin 2025. Those claims are reported, not verified.
