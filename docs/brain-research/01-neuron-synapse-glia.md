# Part 01 · A.1: The Neuron, the Synapse, and Glia

> Brain-research study for Vyom's brain redevelopment. This is Part 1 of 24. The method and the 13-section template are described in [README.md](README.md).

**Scope.** This part covers the basic unit of brain computation. The main thing to unlearn up front: the real unit is not a "point neuron" (a weighted sum passed through a nonlinearity). It is a **cell with separate compartments, connected by synapses whose strength changes moment to moment, and wrapped in glia that work on slower timescales**. Most of what software brains get wrong traces back to flattening this.

---

## 1. Identity & location

- **Counts.** The adult human brain has about **86 billion neurons and about 85 billion non-neuronal cells**, roughly a 1:1 ratio ([Azevedo et al. 2009, *J Comp Neurol*](https://onlinelibrary.wiley.com/doi/10.1002/cne.21974)).
  - The often-quoted "10 glia per neuron, a trillion glia" figure is a myth. It came from misread early data and was carried forward in textbooks ([von Bartheld et al. 2016 review](https://www.researchgate.net/publication/303319159_The_Search_for_True_Numbers_of_Neurons_and_Glial_Cells_in_the_Human_Brain_A_Review_of_150_Years_of_Cell_Counting_Quantification_of_Neurons_and_Glia_in_Human_Brain)).
  - ⚠️ *Debated:* even the 86B figure rests on four male brains. A 2025 *Brain* review questions how precise it really is ([Eighty-six billion and counting?](https://pmc.ncbi.nlm.nih.gov/articles/PMC11884752/)).
- **Cell-type diversity.** Single-nucleus RNA-seq of over 3 million nuclei from about 100 human brain regions found **461 clusters and 3,313 subclusters**. They are organised mainly by developmental origin, and astrocytes and oligodendrocyte-lineage cells also vary by region ([Siletti et al. 2023, *Science*](https://www.science.org/doi/10.1126/science.add7046)). "Neuron" is a family of cell types, not one type.
- **Neuron anatomy.**
  - The parts are **dendrites** (where input arrives), the **soma** (cell body), the **axon initial segment** (where the spike starts), the **axon** (myelinated or not), and **presynaptic terminals**.
  - Cortical pyramidal cells add a second input zone, the **apical tuft** in layer 1, which sits electrically far from the soma ([Larkum 2013, *Trends Neurosci*](https://www.semanticscholar.org/paper/A-cellular-mechanism-for-cortical-associations:-an-Larkum/4890d678183a2e14a65e5669fc929fe8ddb21a10)).
- **Neuron classes.**
  - **Excitatory principal cells** are glutamatergic: pyramidal, spiny stellate and granule cells.
  - **Inhibitory interneurons** are GABAergic. In neocortex they fall into three main non-overlapping families ([Tremblay, Lee & Rudy 2016, *Neuron*](https://www.semanticscholar.org/paper/GABAergic-Interneurons-in-the-Neocortex:-From-to-Tremblay-Lee/ea99491086c3b3bc17f5ae5a843db46e484653bf)):
    - **PV**: fast-spiking; target the soma and axon initial segment.
    - **SST**: target dendrites.
    - **VIP**: mostly inhibit other interneurons.
- **Glia.**
  - **Astrocytes** wrap synapses, take up glutamate and K⁺, support metabolism, and respond to neuromodulators.
  - **Oligodendrocytes** make CNS myelin.
  - **OPCs** (oligodendrocyte precursors) are a proliferating reserve that receives synaptic input.
  - **Microglia** are the brain's resident immune cells and also prune synapses.

## 2. Micro: cell types, transmitters, receptors, motifs

**Spike machinery.** The action potential comes from voltage-gated Na⁺ channels letting Na⁺ in (depolarisation), then voltage-gated K⁺ channels letting K⁺ out (repolarisation). Hodgkin and Huxley captured this quantitatively in 1952 ([Hodgkin & Huxley 1952, *J Physiol*](https://physoc.onlinelibrary.wiley.com/doi/10.1113/jphysiol.1952.sp004764); [Purves, *Ionic Basis of APs*](https://www.ncbi.nlm.nih.gov/books/NBK10897/); [Purves, *Ion Channels Underlying APs*](https://www.ncbi.nlm.nih.gov/books/NBK10841/)).

**Synaptic release.** Ca²⁺ enters through channels at the release site and flows directly onto synaptotagmin, the Ca²⁺ sensor, which triggers SNARE-mediated vesicle fusion. This tight coupling is why release follows the spike within about a millisecond ([Südhof 2013, *Neuron*](https://pubmed.ncbi.nlm.nih.gov/24183019/)).

**Release is probabilistic.** Each synapse has its own release probability (Pr). Pr varies widely between synapses and is set dynamically by local feedback, including feedback from the postsynaptic side ([Branco & Staras 2009, *Nat Rev Neurosci*](https://www.nature.com/articles/nrn2634)). A spike reaching a terminal often releases **nothing**, and that is by design.

**Receptors (detailed in A.2):**
- Glutamate acts on two main receptor types:
  - **AMPA receptors** give fast depolarisation.
  - **NMDA receptors** are coincidence detectors. They pass current only when glutamate is bound *and* the membrane is already depolarised, which removes their Mg²⁺ block. Ca²⁺ entering through NMDA receptors is what triggers plasticity.
- GABA acts on **GABA-A** receptors (fast inhibition) and **GABA-B** receptors (slow inhibition).

**Silent synapses are common in adults.**
- Super-resolution imaging of about 2,200 synapses in adult mouse V1 found **about 25% lack AMPA receptors**; they have NMDA receptors only.
- These sit on **filopodia**, which make up about 30% of dendritic protrusions, roughly ten times more than previously thought ([Vardalaki, Chung & Harnett 2022, *Nature*](https://www.nature.com/articles/s41586-022-05483-6)).
- The adult brain therefore keeps a large pool of "wired but not yet switched on" connections ready for new learning.

**Key microcircuit motifs:**
- **Feedforward and feedback inhibition.** PV cells clamp output timing.
- **Dendritic inhibition.** SST cells gate what reaches the dendrites.
- **Disinhibition.** VIP cells inhibit SST cells (and some PV cells), which opens the gate for principal cells. VIP cells are recruited by **reward and punishment** and raise the gain of principal neurons ([Pi et al. 2013, *Nature*](https://ideas.repec.org/a/nat/nature/v503y2013i7477d10.1038_nature12676.html)).
- **Excitation–inhibition (E/I) balance.** Inhibitory currents track excitatory currents **on a millisecond timescale** ([Denève & Machens 2016, *Nat Neurosci*](https://www.nature.com/articles/nn.4243)).
- **Like-to-like wiring.** In the MICrONS cubic millimetre (about 75k functionally imaged neurons and 0.5 billion EM-reconstructed synapses), neurons with similar responses connect preferentially. This holds within and across layers and areas, *including feedback connections* ([MICrONS 2025, *Nature*](https://www.nature.com/articles/s41586-025-08790-w); [wiring rule paper](https://www.nature.com/articles/s41586-025-08840-3)).

## 3. Meso: what the cell and local circuit compute

**A single neuron is a deep network.**
- To reproduce a realistic layer 5 pyramidal cell's input/output at millisecond resolution, a temporally convolutional DNN needed **5–8 layers and about 1,000 units** ([Beniaguev, Segev & London 2021, *Neuron*](https://www.researchgate.net/publication/346665271_Single_Cortical_Neurons_as_Deep_Artificial_Neural_Networks)). The NMDA-dependent dendritic nonlinearities drive most of that complexity.
- Human layer 2/3 dendrites produce **calcium-mediated dendritic action potentials (dCaAPs)** whose amplitude *falls* as input grows. That gives a non-monotonic activation function, so **one dendrite can compute XOR**, a function normally thought to need a multi-layer network ([Gidon et al. 2020, *Science*](https://www.science.org/doi/10.1126/science.aax6239)).

**Two compartments, two information streams.**
- The **basal dendrites** receive feedforward, *external* input (sensory evidence).
- The **apical tuft** receives feedback, *internal* input (context and predictions from higher cortex and higher-order thalamus).
- When the two coincide in time, a back-propagating spike combines with a tuft Ca²⁺ spike, and the cell switches into **burst firing ("BAC firing")**. The cell acts as an **AND gate between "what's out there" and "what I expect / care about"** ([Larkum 2013](https://www.researchgate.net/publication/234009941_A_cellular_mechanism_for_cortical_associations_An_organizing_principle_for_the_cerebral_cortex)).

**How information is coded:**
- **Rate *and* timing.** Driven by realistic fluctuating input, cortical neurons spike with **sub-millisecond reproducibility**; spike generation itself adds little noise ([Mainen & Sejnowski 1995, *Science*](https://www.science.org/doi/10.1126/science.7770778)).
- **The synapse decides which code gets through.** Fast-depressing synapses pass *synchrony*; slow-depressing synapses pass *rate*. Even synapses from the same axon differ ([Tsodyks & Markram 1997, *PNAS*](https://pmc.ncbi.nlm.nih.gov/articles/PMC19580/)).
- **Single spikes vs bursts are separate channels.** Bursts appear to carry a different signal from single spikes, possibly a learning or teaching signal (see §8).
- **Sparse, heavy-tailed activity.** Firing rates and synaptic weights are roughly **lognormal**. A minority of highly active neurons does most of the work all of the time, and a long tail stays nearly silent ([Buzsáki & Mizuseki 2014, *Nat Rev Neurosci*](https://www.nature.com/articles/nrn3687)).

## 4. Macro: role for the whole mind

At brain scale these components produce three things:

1. **Representation.** Sparse population codes, made efficient by E/I balance. Balanced networks may be "orders of magnitude more precise than a Poisson rate code" for the same number of spikes ([Denève & Machens 2016](https://www.nature.com/articles/nn.4243)).
2. **Association of context with evidence.** BAC coupling is proposed as a cellular basis of *perception and conscious access*:
   - Apical dendritic Ca²⁺ activity in layer 5 tracks the threshold for **perceptual detection** in mice ([Takahashi et al. 2016, *Science*](https://www.science.org/doi/10.1126/science.aah6066)).
   - General anaesthesia **disconnects the apical dendrite from the soma**. Blocking mGluR or cholinergic receptors, or silencing higher-order thalamus, has the same effect ([Suzuki & Larkum 2020, *Cell*](https://www.sciencedirect.com/science/article/pii/S0092867420301057)).

   On this view, **consciousness may partly depend on whether feedback is allowed to influence output**.
3. **Memory.** Memory is stored as changes to synapses and to intrinsic excitability (§8). Glia shape this:
   - microglia prune synapses;
   - oligodendrocytes retune conduction timing;
   - astrocytes integrate state over seconds.

## 5. FIRING: when and why

| Element | Baseline | Evoked trigger | Timescale |
|---|---|---|---|
| Axonal spike | Spontaneous, lognormal rates; most cells slow, a few fast ([Buzsáki & Mizuseki](https://www.nature.com/articles/nrn3687)) | Summed input pushes the axon initial segment past threshold → Na⁺ spike ([Purves](https://www.ncbi.nlm.nih.gov/books/NBK10897/)) | ~1 ms spike plus a refractory period |
| Synaptic release | Stochastic, Pr < 1 ([Branco & Staras](https://www.nature.com/articles/nrn2634)) | Spike → Ca²⁺ → synaptotagmin ([Südhof](https://pubmed.ncbi.nlm.nih.gov/24183019/)) | Sub-ms coupling; short-term depression or facilitation over 100s of ms to seconds |
| Dendritic Ca²⁺ / plateau | Mostly silent | Feedback and feedforward input coincide ([Larkum](https://www.researchgate.net/publication/234009941_A_cellular_mechanism_for_cortical_associations_An_organizing_principle_for_the_cerebral_cortex)); a plateau drives one-shot learning ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)) | 10s of ms to ~seconds |
| Astrocyte Ca²⁺ | Slow fluctuations | Neuromodulators (NE) acting on GPCRs ([Lefton 2025](https://www.science.org/doi/10.1126/science.adq5480)); accumulated futility ([Mu 2019](https://www.cell.com/cell/fulltext/S0092-8674(19)30621-X)) | Seconds to tens of seconds |
| Microglial pruning | Continuous surveillance | Low-activity, complement-tagged synapses ([Schafer 2012](https://pubmed.ncbi.nlm.nih.gov/22632727/)) | Hours to days |
| Myelination | Developmental | Sustained neuronal activity ([Gibson 2014](https://www.science.org/doi/10.1126/science.1252304)) | Days to weeks |

**Why activity is sparse: energy.**
- In rodent grey matter, signalling energy breaks down as **47% action potentials, 34% postsynaptic glutamate effects, 13% resting potential, and 3% glutamate recycling**.
- That budget points to codes with **≤15% of neurons active at once**, and each extra spike per neuron per second has a measurable oxygen cost ([Attwell & Laughlin 2001](https://journals.sagepub.com/doi/pdf/10.1097/00004647-200110000-00001); [updated budgets](https://pmc.ncbi.nlm.nih.gov/articles/PMC3390818/)).
- **Firing is expensive, so the brain fires only when it has to.**

## 6. WIRING: inputs and outputs (for a cortical pyramidal cell)

- **Inputs (afferents).**
  - **Basal and proximal dendrites:** feedforward input from lower areas and first-order thalamus, plus local recurrent excitation.
  - **Apical tuft (L1):** feedback from higher cortical areas and **higher-order thalamus**. That thalamic link is the one anaesthesia cuts ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)).
  - **Soma and initial segment:** PV inhibition.
  - **Dendrites:** SST inhibition.
  - **Diffuse neuromodulatory input:** ACh, NE, DA, 5-HT (covered in A.2).
- **Outputs (efferents).** The axon projects to local targets and to long-range ones: other cortical areas, striatum, thalamus, brainstem and spinal cord, depending on layer. Connections are biased **like-to-like**, including feedback ([MICrONS 2025](https://www.nature.com/articles/s41586-025-08840-3)).
- **Glia wiring.**
  - Astrocytes sit beside synapses and receive neuromodulators.
  - Microglia contact synapses, tag them, and engulf them.
  - Oligodendrocytes wrap the axons that are most active.

## 7. Neuromodulation & state-dependence (cellular level; full treatment in A.2)

- **ACh and mGluR keep the apical tuft coupled to the soma.** Blocking them reproduces the anaesthetised "decoupled" state ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)). Neuromodulatory state therefore decides *whether context and feedback can influence output*.
- **Norepinephrine acts mainly through astrocytes, not neurons.** The pathway is NE → astrocytic α1A receptors → ATP → adenosine → presynaptic A1 receptors → **reduced presynaptic efficacy** ([Lefton et al. 2025, *Science*](https://www.science.org/doi/10.1126/science.adq5480); [Science perspective](https://www.science.org/doi/10.1126/science.adx7102)). 🔬 *New:* the glia are the transducer for the modulator.
- **Reward and punishment open a gate.** They recruit VIP cells, which disinhibit principal cells and raise their gain ([Pi et al. 2013](https://ideas.repec.org/a/nat/nature/v503y2013i7477d10.1038_nature12676.html)).
- **Dopamine and other modulators act as the "third factor" in learning.** They decide whether a recent pre/post coincidence becomes a lasting weight change (§8; [Gerstner et al. 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)).

## 8. Plasticity & learning rules

**1. Long-term potentiation (LTP).** High-frequency stimulation produced potentiation lasting 30 minutes to 10+ hours. Bliss and Lømo already saw *two* mechanisms: stronger synapses *and* more excitable cells ([Bliss & Lømo 1973, *J Physiol*](https://www.moscalab.org/s/Bliss-and-Lomo-1973.pdf)). Intrinsic plasticity is as old as synaptic plasticity.

**2. Spike-timing-dependent plasticity (STDP).**
- Pre-before-post within about 20 ms gives LTP; post-before-pre gives LTD ([Markram et al. 1997, *Science*](https://www.science.org/doi/abs/10.1126/science.275.5297.213); [Bi & Poo 1998, *J Neurosci*](https://www.jneurosci.org/content/18/24/10464); [Scholarpedia: STDP](http://www.scholarpedia.org/article/Spike-timing_dependent_plasticity)).
- In Bi & Poo's data, only **weak** synapses potentiated readily.
- ⚠️ **Surprising:** at *physiological* extracellular Ca²⁺ (1.3–1.5 mM, versus the 2–2.5 mM used in most slice work), **classic pairwise STDP does not occur**. Plasticity comes back only with **postsynaptic bursts or high firing rates** ([Inglebert, Aljadeff, Brunel & Debanne 2020, *PNAS*](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117)). The textbook rule may be a slice artifact.

**3. Calcium-control rule (a unifying model).** Synaptic change depends on how long postsynaptic Ca²⁺ stays above an LTD threshold versus a higher LTP threshold. This explains how plasticity depends on spike pattern, rate, and dendritic location ([Graupner & Brunel 2012, *PNAS*](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109); [code](https://github.com/mgraupe/CalciumBasedPlasticityModel)).

**4. Behavioural-timescale synaptic plasticity (BTSP).**
- A *single* dendritic plateau potential in CA1 potentiates inputs that were active **seconds before or after it**. That creates a place field in **one trial**.
- The rule is **non-Hebbian**: the postsynaptic cell doesn't need to fire with the input ([Bittner et al. 2017, *Science*](https://www.science.org/doi/10.1126/science.aan3846)).
- Models show BTSP supports one-shot, content-addressable memory even with binary synapses ([Nature Comms 2024](https://www.nature.com/articles/s41467-024-55563-6)).
- 🔬 This is the leading candidate for how episodic memories form after a single exposure.

**5. Three-factor rules and eligibility traces.** A pre/post coincidence leaves a decaying **eligibility trace** at the synapse. The weight changes only if a third factor (dopamine, NE, ACh, a surprise or reward signal) arrives while the trace is still alive, over a window of seconds ([Gerstner et al. 2018, *Front Neural Circuits*](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)).

**6. Synaptic tagging and capture (consolidation).** Weak stimulation sets a short-lived "tag" at a synapse. Strong stimulation elsewhere on the same neuron, within hours, produces plasticity proteins. Tagged synapses capture them, turning early LTP (<3 h) into late LTP ([Frey & Morris 1997, *Nature*](https://www.nature.com/articles/385533a0); [Redondo & Morris review](https://pmc.ncbi.nlm.nih.gov/articles/PMC6673289)). Whether a memory survives depends on **what else important happened around the same time**.

**7. Homeostatic synaptic scaling (stability).** Neurons sense their own firing rate through Ca²⁺. If the rate drifts, they scale *all* their excitatory synapses up or down by the same factor. That restores the set-point rate while keeping the relative weights, which is where the learning is stored ([Turrigiano 2008, *Cell*](https://www.cell.com/fulltext/S0092-8674(08)01298-1); [review](https://pmc.ncbi.nlm.nih.gov/articles/PMC3378479/)). Without this, Hebbian learning runs away.

**8. Burst-dependent plasticity (theory).** If bursts signal teaching or error and single spikes signal ordinary content, then dendritic bursting could solve **credit assignment across layers**, approximating backprop ([Payeur et al. 2021, *Nat Neurosci*](https://www.nature.com/articles/s41593-021-00857-x)).

**9. Glial plasticity.**
- **Activity-dependent myelination** improves motor function ([Gibson et al. 2014, *Science*](https://www.science.org/doi/10.1126/science.1252304)). The brain learns **conduction delays**, not only synaptic weights.
- **Microglial pruning** removes low-activity synapses through complement C3/CR3 ([Schafer et al. 2012, *Neuron*](https://pubmed.ncbi.nlm.nih.gov/22632727/)).

## 9. Failure modes: what breaks shows the real job

| Failure | What breaks | What it reveals |
|---|---|---|
| **Dravet syndrome** (SCN1A/NaV1.1 loss) | Na⁺ current drops in **inhibitory interneurons only**, not pyramidal cells → seizures ([Yu et al. 2006, *Nat Neurosci*](https://www.nature.com/articles/nn1754)) | Inhibition is the stabiliser. Weaken the brakes slightly and the whole network runs away |
| **Alzheimer's disease** | Cognitive decline correlates poorly with plaques and tangles but **very strongly with neocortical synapse density** (r≈0.96 in a multivariate model) ([Terry et al. 1991, *Ann Neurol*](https://www.alzforum.org/papers/physical-basis-cognitive-alterations-alzheimers-disease-synapse-loss-major-correlate)) | Cognition lives in the synapses, not just in cell counts |
| **Schizophrenia risk (C4A)** | More C4A copies → **excessive complement-mediated pruning** in development ([Sekar et al. 2016, *Nature*](https://www.researchgate.net/publication/292073725_Schizophrenia_risk_from_complex_variation_of_complement_component_4)) | Pruning has to be calibrated. Over-pruning damages cognition |
| **Anaesthesia** | Apical dendrite disconnected from soma ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)) | Feeding context and feedback into output is necessary for awareness |
| **Motor futility** (zebrafish) | Radial astrocytes accumulate evidence that actions are failing, then switch the animal to passivity ([Mu et al. 2019, *Cell*](https://www.cell.com/cell/fulltext/S0092-8674(19)30621-X)) | Glia integrate slow evidence about the animal's state and can switch behaviour |

## 10. COMPUTATIONAL PRINCIPLE (abstract)

1. **Coincidence detection at every scale.**
   - NMDA receptors: glutamate AND depolarisation.
   - BAC firing: feedforward AND feedback input.
   - STDP: pre AND post spikes in a time window.
   - Three-factor rules: coincidence AND a neuromodulator.
2. **Gain control by inhibition.** E/I balance gives efficient, precise codes. Disinhibition (VIP) is the gate that opens.
3. **Dynamic filtering.** Synapses are temporal filters, not constants. Short-term depression and facilitation decide whether rate or synchrony gets through.
4. **Sparse, energy-limited coding.** Activity is a scarce, costly resource.
5. **Learn fast, stabilise slowly.** Plasticity runs on several timescales: ms (STDP), seconds (BTSP, eligibility traces), hours (tagging and capture), and days (scaling, myelin, pruning).
6. **Stochastic transmission.** Unreliable release may implement *sampling*, i.e. a way of representing uncertainty. This is a hypothesis ([synaptic sampling](https://arxiv.org/pdf/1505.04544)).

## 11. SOFTWARE-REPLICATION NOTES

**Freshness and timing: the brain's actual rules**

- **All state decays by default.**
  - Membrane potential leaks back to rest within tens of ms ([Purves](https://www.ncbi.nlm.nih.gov/books/NBK10879/)).
  - Short-term facilitation and depression fade over 100s of ms to seconds.
  - Eligibility traces fade over seconds.
  - Early LTP fades in under ~3 hours unless captured ([Frey & Morris](https://www.nature.com/articles/385533a0)).
  - The only long-lived state is **consolidated synaptic weight and structure**. That is "knowledge", not a percept.
- **Holding a percept is never free.** Keeping something "in mind" means continuously re-generating the activity, and that costs energy ([Attwell & Laughlin](https://journals.sagepub.com/doi/pdf/10.1097/00004647-200110000-00001)). **The brain has no cache that quietly serves an old value as current.** A software brain should do the same: every percept carries a timestamp and a decay, and once it has decayed it gets **re-sampled**, not re-asserted.
- **Repetition attenuates.** Because of short-term depression, the same input repeated quickly gets a smaller response. That is built-in habituation, so a module should not respond equally to the tenth identical trigger.

**Firing preconditions to copy**

- **Gate on coincidence, not on a single input.** A module should drive output strongly (a "burst") only when feedforward evidence (current input) **and** feedback context (goal, expectation, salience) line up. This is the BAC principle, and the closest neural precedent for a salience-gated firing rule.
- **Separate "content" signals from "teach" signals.** Single spikes carry information; bursts and plateaus trigger learning. Don't let ordinary activity write to long-term memory.
- **Learning needs a third factor.** Record coincidences as decaying eligibility traces. Commit them only when a reward, surprise, or salience signal arrives within the window.
- **Consolidate by context.** A weak memory survives if something important happened near it in time (tagging and capture).

**Common simplification mistakes**

1. **Point-neuron fallacy.** Modelling each unit as a single weighted sum. Real cells have separate dendritic compartments, and one cell may need about 1,000 ANN units to reproduce ([Beniaguev 2021](https://www.researchgate.net/publication/346665271_Single_Cortical_Neurons_as_Deep_Artificial_Neural_Networks)).
2. **Static weights.** Ignoring short-term plasticity removes habituation, novelty sensitivity, and rate-vs-synchrony routing.
3. **Hebbian learning with no homeostasis.** It runs away or saturates. Synaptic scaling is required ([Turrigiano 2008](https://www.cell.com/fulltext/S0092-8674(08)01298-1)).
4. **Treating pairwise STDP as "the" rule.** It may not hold at physiological Ca²⁺ ([Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117)). Burst-, plateau-, and Ca²⁺-threshold rules are better supported.
5. **No inhibition, or inhibition as an afterthought.** Inhibition is the clock, the gain knob, and the stability guarantee (Dravet syndrome shows what happens without it).
6. **Deterministic transmission.** Pr < 1 is a property of the system, not noise to remove.
7. **Treating glia as packing material.** Astrocytes carry NE's effect and integrate futility over tens of seconds, and microglia set connectivity. A faithful system needs a **slow, state-integrating layer** alongside the fast one.
8. **Dense activity.** Real brains run sparse and heavy-tailed. Firing every module on every turn is the opposite of how a brain works.

**Mapping to Vyom's redevelopment plan** (`docs/BRAIN.md`)

- Membrane decay plus costly maintenance supports the **Freshness Contract**: percepts should decay and be re-sampled, never served from cache as "now". The stale Jagat battery reading is exactly the failure the brain avoids.
- BAC coincidence plus VIP disinhibition is the cellular basis for the **Firing Contract** and the planned `Dwar` thalamic gate.
- Three-factor, eligibility-trace, and tagging-and-capture rules give a principled write policy for memory and for Sadhana learning.
- The astrocyte "futility integrator" is a concrete model for a slow state layer, relevant to the planned `Bhaav` neuromodulation layer.

## 12. Open questions & novel findings worth exploring

- 🔬 **Are human dendrites different in kind?** XOR computation via dCaAPs has so far been shown most clearly in human tissue ([Gidon 2020](https://www.science.org/doi/10.1126/science.aax6239); [*TiCS* review](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7903140/)).
- ⚠️ **Does gliotransmission exist in vivo?**
  - The dispute is published directly: [Fiacco & McCarthy 2018](https://www.jneurosci.org/content/38/1/3) ("does not occur under physiological conditions") vs [Savtchouk & Volterra 2018](https://www.jneurosci.org/content/38/1/14) ("beyond black-and-white").
  - The 2025 NE → astrocyte → adenosine result shifts the debate toward glia actively signalling ([Lefton 2025](https://www.science.org/doi/10.1126/science.adq5480)).
- ⚠️ **Is STDP the brain's real rule, or are BTSP and burst rules?** ([Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117); [Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846); [Payeur 2021](https://www.nature.com/articles/s41593-021-00857-x))
- 🔬 **Silent synapses as an adult learning reserve.** About 25% of adult synapses are AMPA-silent ([Vardalaki 2022](https://www.nature.com/articles/s41586-022-05483-6)). This suggests a design pattern: keep pre-wired *latent* connections and *activate* them, rather than always creating new ones.
- 🔬 **Glia as decision-makers.** Astrocytes that accumulate evidence of futility ([Mu 2019](https://www.cell.com/cell/fulltext/S0092-8674(19)30621-X)) suggest a separate slow layer whose job is to decide when to give up or switch strategy.
- ⚠️ **Does sleep clear waste faster?**
  - [Miao et al. 2024, *Nat Neurosci*](https://www.nature.com/articles/s41593-024-01638-y) reported clearance is *reduced* by about 30% in sleep.
  - That result is strongly contested ([rebuttal commentary](https://www.nature.com/articles/s41593-025-01897-3); [counter-preprint](https://www.biorxiv.org/content/10.1101/2024.08.24.609514.full.pdf)).
  - This comes back in Part 21.
- 🔬 **Connectome rules at scale.** Like-to-like wiring holds even for feedback ([MICrONS 2025](https://www.nature.com/articles/s41586-025-08840-3)), so feedback appears to target *matching* features rather than broadcasting.
- **Uncertainty in the 86-billion figure** ([*Brain* 2025](https://pmc.ncbi.nlm.nih.gov/articles/PMC11884752/)).

## 13. Sources

**Textbook / foundations**
- [Purves *Neuroscience*, NCBI Bookshelf](https://www.ncbi.nlm.nih.gov/books/NBK10799/): [Ionic basis of APs](https://www.ncbi.nlm.nih.gov/books/NBK10897/), [Ion channels](https://www.ncbi.nlm.nih.gov/books/NBK10841/), [Ionic currents](https://www.ncbi.nlm.nih.gov/books/NBK10879/)
- [Hodgkin & Huxley 1952](https://physoc.onlinelibrary.wiley.com/doi/10.1113/jphysiol.1952.sp004764)
- [Scholarpedia: STDP](http://www.scholarpedia.org/article/Spike-timing_dependent_plasticity)

**Cells, counts, connectome**
- [Azevedo 2009](https://onlinelibrary.wiley.com/doi/10.1002/cne.21974)
- [von Bartheld 2016](https://www.researchgate.net/publication/303319159_The_Search_for_True_Numbers_of_Neurons_and_Glial_Cells_in_the_Human_Brain_A_Review_of_150_Years_of_Cell_Counting_Quantification_of_Neurons_and_Glia_in_Human_Brain)
- [*Brain* 2025](https://pmc.ncbi.nlm.nih.gov/articles/PMC11884752/)
- [Siletti 2023](https://www.science.org/doi/10.1126/science.add7046)
- [Tremblay 2016](https://www.semanticscholar.org/paper/GABAergic-Interneurons-in-the-Neocortex:-From-to-Tremblay-Lee/ea99491086c3b3bc17f5ae5a843db46e484653bf)
- [Pi 2013](https://ideas.repec.org/a/nat/nature/v503y2013i7477d10.1038_nature12676.html)
- [MICrONS 2025a](https://www.nature.com/articles/s41586-025-08790-w)
- [MICrONS 2025b](https://www.nature.com/articles/s41586-025-08840-3)

**Synapse**
- [Südhof 2013](https://pubmed.ncbi.nlm.nih.gov/24183019/)
- [Branco & Staras 2009](https://www.nature.com/articles/nrn2634)
- [Tsodyks & Markram 1997](https://pmc.ncbi.nlm.nih.gov/articles/PMC19580/)
- [Vardalaki 2022](https://www.nature.com/articles/s41586-022-05483-6)

**Dendrites & coding**
- [Larkum 2013](https://www.researchgate.net/publication/234009941_A_cellular_mechanism_for_cortical_associations_An_organizing_principle_for_the_cerebral_cortex)
- [Gidon 2020](https://www.science.org/doi/10.1126/science.aax6239)
- [Beniaguev 2021](https://www.researchgate.net/publication/346665271_Single_Cortical_Neurons_as_Deep_Artificial_Neural_Networks)
- [Takahashi 2016](https://www.science.org/doi/10.1126/science.aah6066)
- [Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)
- [Mainen & Sejnowski 1995](https://www.science.org/doi/10.1126/science.7770778)
- [Denève & Machens 2016](https://www.nature.com/articles/nn.4243)
- [Buzsáki & Mizuseki 2014](https://www.nature.com/articles/nrn3687)
- [Attwell & Laughlin 2001](https://journals.sagepub.com/doi/pdf/10.1097/00004647-200110000-00001)

**Plasticity**
- [Bliss & Lømo 1973](https://www.moscalab.org/s/Bliss-and-Lomo-1973.pdf)
- [Markram 1997](https://www.science.org/doi/abs/10.1126/science.275.5297.213)
- [Bi & Poo 1998](https://www.jneurosci.org/content/18/24/10464)
- [Inglebert 2020](https://www.pnas.org/doi/pdf/10.1073/pnas.2013663117)
- [Graupner & Brunel 2012](https://www.pnas.org/doi/pdf/10.1073/pnas.1109359109)
- [Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)
- [Gerstner 2018](https://lcnwww.epfl.ch/gerstner/PUBLICATIONS/Gerstner18.pdf)
- [Frey & Morris 1997](https://www.nature.com/articles/385533a0)
- [Turrigiano 2008](https://www.cell.com/fulltext/S0092-8674(08)01298-1)
- [Payeur 2021](https://www.nature.com/articles/s41593-021-00857-x)

**Glia**
- [Lefton 2025](https://www.science.org/doi/10.1126/science.adq5480)
- [Mu 2019](https://www.cell.com/cell/fulltext/S0092-8674(19)30621-X)
- [Fiacco & McCarthy 2018](https://www.jneurosci.org/content/38/1/3)
- [Schafer 2012](https://pubmed.ncbi.nlm.nih.gov/22632727/)
- [Gibson 2014](https://www.science.org/doi/10.1126/science.1252304)
- [Miao 2024](https://www.nature.com/articles/s41593-024-01638-y)

**Disease**
- [Yu 2006](https://www.nature.com/articles/nn1754)
- [Terry 1991](https://www.alzforum.org/papers/physical-basis-cognitive-alterations-alzheimers-disease-synapse-loss-major-correlate)
- [Sekar 2016](https://www.researchgate.net/publication/292073725_Schizophrenia_risk_from_complex_variation_of_complement_component_4)
