# Part 05 · B.5: Thalamus (sensory relay and attentional gating)

> Brain-research study for Vyom's brain redevelopment. This is Part 5 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for the planned `Dwar` gate (Phase 1 of the redevelopment roadmap).

**The core idea.** The textbook picture of the thalamus as a passive relay station is wrong. The thalamus decides what reaches the cortex, how strongly, in which mode (faithful relay or "wake-up" alert), and which cortical areas get to talk to each other.

Three findings reshape it:
1. Thalamic inputs split into **drivers**, which carry content, and **modulators**, which set gain. Most of the input is modulatory ([Sherman 2016](https://www.nature.com/articles/nn.4269)).
2. **Higher-order thalamus routes communication from one cortical area to another** ([Sherman & Guillery 2011](https://journals.physiology.org/doi/full/10.1152/jn.00429.2011)).
3. The mediodorsal thalamus **amplifies and switches** prefrontal context without carrying the content itself ([Schmitt 2017](https://www.nature.com/articles/nature22073); [Rikhye 2018](https://www.nature.com/articles/s41593-018-0269-z)).

These map almost one-to-one onto what `Dwar` needs to be.

---

## 1. Identity & location

The thalamus is a paired structure in the diencephalon, wrapped in a thin GABAergic shell called the **thalamic reticular nucleus (TRN)**.

| Class | Nuclei | Driver input | Role |
|---|---|---|---|
| **First-order** | LGN (vision), MGN (hearing), VPL/VPM (touch), VA/VL (motor, from cerebellum and basal ganglia) | Subcortical (retina, lemniscus, cerebellum) | Brings new information into cortex ([Sherman 2016](https://www.nature.com/articles/nn.4269)) |
| **Higher-order** | Pulvinar, MD (mediodorsal), LP, POm | **Cortical layer 5** | Cortex → thalamus → cortex ("transthalamic") routing ([Sherman & Guillery 2011](https://journals.physiology.org/doi/full/10.1152/jn.00429.2011)) |
| **Intralaminar / midline** | CL, CM-Pf, PVT, reuniens | Brainstem, hypothalamus, cortex | Arousal and consciousness ([Redinbaugh 2020](https://www.cell.com/neuron/fulltext/S0896-6273(20)30005-2)); salience ([Zhu 2018](https://www.science.org/doi/10.1126/science.aat0481)) |
| **Anterior** | ATN | Mammillary bodies | Limbic and memory circuits |
| **TRN (inhibitory shell)** | Organised into sector subnetworks | Collaterals of thalamocortical and corticothalamic axons | Selection and gating ([Crick 1984](https://www.pnas.org/doi/10.1073/pnas.81.14.4586); [Halassa 2014](https://www.researchgate.net/publication/264794835_State-Dependent_Architecture_of_Thalamic_Reticular_Subnetworks)) |

**Core vs matrix cells** ([Jones 2001](https://pubmed.ncbi.nlm.nih.gov/11576674/)):
- **Core** cells (parvalbumin-positive) project point-to-point to cortical layer 4, preserving the topographic map.
- **Matrix** cells (calbindin-positive) project diffusely to superficial layers, **across area boundaries**. They are thought to support cortex-wide synchrony.

## 2. Micro: cells, transmitters, motifs

- **Relay cells** are glutamatergic. Their **T-type Ca²⁺ channels** give them two firing modes (§5) ([Sherman 2001](https://www.semanticscholar.org/paper/Tonic-and-burst-firing:-dual-modes-of-relay-Sherman/b6e15b093e05a43a0062b88e17fcfbe27ad3452c)).
- **Drivers vs modulators** ([Sherman 2016](https://www.nature.com/articles/nn.4269)):
  - **Drivers** (class 1) carry information. Their synapses are large, strong, and close to the cell body.
  - **Modulators** (class 2) change how driver input is processed. Their synapses are small and have metabotropic components.
  - In the LGN, the retinal driver input is only a small minority of the synapses on a relay cell. Most input comes from layer 6 cortical feedback, the TRN, and the brainstem. **Content arrives through a narrow channel; control arrives through a wide one.**
- **TRN.** GABAergic cells that receive collaterals from both thalamus→cortex and cortex→thalamus axons, and inhibit relay cells. Function is organised into **subnetworks**:
  - limbic-projecting TRN cells track arousal;
  - sensory-projecting TRN cells take part in sleep spindles ([Halassa 2014](https://www.researchgate.net/publication/264794835_State-Dependent_Architecture_of_Thalamic_Reticular_Subnetworks));
  - molecularly distinct core and shell subnetworks exist ([Li et al. 2020](https://www.nature.com/articles/s41586-020-2504-5)).
- **MD has two output streams with opposite jobs:** a D2-expressing projection that **amplifies** prefrontal signal, and a second that **suppresses** prefrontal noise ([Mukherjee et al. 2021](https://www.nature.com/articles/s41586-021-04056-3)).
- **Motifs:**
  - feedforward inhibition through the TRN;
  - the cortex → thalamus → cortex loop;
  - reciprocal cortex ↔ thalamus loops that keep activity going ([Guo et al. 2017](https://pubmed.ncbi.nlm.nih.gov/28541347/)).

## 3. Meso: what local circuits compute

**1. Gain control and selection**
- Prefrontal cortex biases **TRN sector subnetworks**, which apply tunable feedforward inhibition to the visual (or auditory) thalamus. That **selects which modality gets through** ([Wimmer et al. 2015](https://ideas.repec.org/a/nat/nature/v526y2015i7575d10.1038_nature15398.html)).
- This fulfils Crick's searchlight idea: the TRN steers an attentional spotlight ([Crick 1984](https://www.pnas.org/doi/10.1073/pnas.81.14.4586)).

**2. Amplification without content**
- MD keeps rule representations in PFC going **without carrying categorical information itself**. It amplifies local PFC connectivity so that rule-specific activity can emerge.
- Raising PFC excitability broadly *hurt* performance; raising MD excitability *helped* ([Schmitt et al. 2017](https://www.nature.com/articles/nature22073)).

**3. Context inference and switching**
- MD tracks the **statistics of which cues are appearing** and is required for switching between task contexts.
- One set of MD responses sustains the relevant PFC representation. Another **suppresses the irrelevant one while preserving it for later** ([Rikhye et al. 2018](https://www.nature.com/articles/s41593-018-0269-z)).
- Prefrontal uncertainty processed through thalamus drives flexible switching ([Nature 2024](https://www.nature.com/articles/s41586-024-08180-8)).

**4. Routing between cortical areas**
- The pulvinar **synchronises two cortical areas according to where attention is allocated**, which controls how much information passes between them ([Saalmann et al. 2012](https://www.science.org/doi/10.1126/science.1223082)).
- Transthalamic pathways carry driver-strength signals. Because layer 5 axons also branch to motor centres, those signals double as **efference copies**: a record of what a cortical area is currently instructing ([Sherman & Guillery 2011](https://journals.physiology.org/doi/full/10.1152/jn.00429.2011)).

**5. Salience tagging for learning**
- PVT neurons respond to novel stimuli, reinforcers, their predictive cues, and **omission of an expected reward**. The response scales with stimulus intensity and with homeostatic state.
- Silencing PVT blocks associative learning ([Zhu et al. 2018](https://www.science.org/doi/10.1126/science.aat0481)).

## 4. Macro: role for the whole mind

- **An integrative hub.** In humans, most thalamic subdivisions sit at the junction of many cortical functional networks and take part in many cognitive domains ([Hwang et al. 2017](https://www.jneurosci.org/content/37/23/5594)). Halassa and colleagues call it a "switchboard for cortical operations" ([Mukherjee & Halassa 2024](https://journals.sagepub.com/doi/10.1177/10738584221112861); [Halassa & Kastner 2017](https://www.nature.com/articles/s41593-017-0020-1)).
- **A gate for conscious access.**
  - Human intracranial recordings show that **intralaminar and medial thalamic nuclei respond to consciously perceived stimuli earlier and more strongly than prefrontal cortex**, with information flowing **from thalamus to PFC** ([Science 2025](https://www.science.org/doi/10.1126/science.adr3675)).
  - Stimulating central lateral thalamus **wakes anaesthetised macaques** ([Redinbaugh et al. 2020](https://www.cell.com/neuron/fulltext/S0896-6273(20)30005-2)).
  - Anaesthesia decouples layer 5 dendrites from their cell bodies, and inactivating higher-order thalamus has the same effect (A.1; [Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057)).
- **Working-memory maintenance.** Persistent preparatory activity needs a **reciprocal frontal–thalamic loop**: cortex depends on thalamus and thalamus depends on cortex ([Guo et al. 2017](https://pubmed.ncbi.nlm.nih.gov/28541347/)).

## 5. FIRING: when and why

**Two modes, set by membrane state** ([Sherman 2001](https://www.semanticscholar.org/paper/Tonic-and-burst-firing:-dual-modes-of-relay-Sherman/b6e15b093e05a43a0062b88e17fcfbe27ad3452c)):

| Mode | When | Signal properties | Function |
|---|---|---|---|
| **Tonic** | Relay cell depolarised (awake, attended, ACh/NE present) | **Linear** summation: output is a faithful copy of input | High-fidelity relay of *what* is there |
| **Burst** | After sustained hyperpolarisation, which re-enables the T-type channels | Nonlinear, all-or-none; **better detectability**, worse linearity | A "wake-up call" that flags a *change* while the channel was idle |

- **Cortical feedback can switch the mode** ([Sherman 2001](https://www.semanticscholar.org/paper/Tonic-and-burst-firing:-dual-modes-of-relay-Sherman/b6e15b093e05a43a0062b88e17fcfbe27ad3452c)). Bursts are also what Crick proposed as the searchlight's signature ([Crick 1984](https://www.pnas.org/doi/10.1073/pnas.81.14.4586)).
- **Sleep.** Hyperpolarised thalamus produces **spindles**, driven by TRN–relay cell interaction ([Fernandez & Lüthi 2020](https://journals.physiology.org/doi/pdf/10.1152/physrev.00042.2018)). Input still reaches the cortex, but **cortical feedback processing is reduced** ([Hayat 2022](https://www.nature.com/articles/s41593-022-01107-4)).
- **Timescales:**
  - relay: about a millisecond;
  - bursts: tens of ms;
  - spindles: about 0.5–2 s;
  - MD-supported persistent activity: seconds ([Guo 2017](https://pubmed.ncbi.nlm.nih.gov/28541347/)).
- **Clinical readout.** Burst vs tonic patterns in thalamic recordings track patients' **level of consciousness and their recovery** ([2025 clinical study](https://pubmed.ncbi.nlm.nih.gov/40432773/)).

## 6. WIRING: inputs and outputs

**Driver inputs (content)**
- Retina → LGN; medial lemniscus → VPL; cerebellum → VL.
- **Cortical layer 5 → higher-order nuclei** ([Sherman 2016](https://www.nature.com/articles/nn.4269)).

**Modulator inputs (gain, mode, selection)**
- **Cortical layer 6 feedback** to every relay nucleus.
- **TRN** inhibition.
- **Brainstem** ACh/NE/5-HT (B.3).
- **Basal ganglia output**: GPi/SNr inhibition of the motor thalamus (Part 6).
- **PFC → TRN**, for attentional selection ([Wimmer 2015](https://ideas.repec.org/a/nat/nature/v526y2015i7575d10.1038_nature15398.html)).

**Outputs**
- Core cells → layer 4, topographic; matrix cells → layer 1, diffuse ([Jones 2001](https://pubmed.ncbi.nlm.nih.gov/11576674/)).
- MD → PFC, via the amplify and suppress streams ([Mukherjee 2021](https://www.nature.com/articles/s41586-021-04056-3)).
- PVT → limbic forebrain, linking internal states to learning ([Zhu 2018](https://www.science.org/doi/10.1126/science.aat0481)).
- Collaterals back to the TRN, closing the inhibitory loop.

## 7. Neuromodulation & state dependence

- **Brainstem neuromodulators set the operating point.** ACh and other modulators depolarise thalamocortical and TRN neurons. That suppresses sleep rhythms and enables the waking, processing state ([Lee & Dan 2012](https://www.semanticscholar.org/paper/Neuromodulation-of-Brain-States-Lee-Dan/0f615a3c96dff64dbb1b36ebe32a0ea15958bc94)).
- This brainstem → thalamus route is the "dorsal branch" of the arousal system (B.3; [Saper 2005](https://www.nature.com/articles/nature04284)).
- **Dopamine.** The D2-expressing MD → PFC projection is the one that amplifies PFC signals ([Mukherjee 2021](https://www.nature.com/articles/s41586-021-04056-3)).
- **Homeostatic state reaches the thalamus.** PVT salience responses change with hunger and other internal states ([Zhu 2018](https://www.science.org/doi/10.1126/science.aat0481)).
- **State-dependent TRN subnetworks.** Limbic TRN cells track arousal; sensory TRN cells synchronise with slow waves during sleep ([Halassa 2014](https://www.researchgate.net/publication/264794835_State-Dependent_Architecture_of_Thalamic_Reticular_Subnetworks)).

## 8. Plasticity & learning rule

- **Developmental critical period.** LTP at thalamocortical synapses is possible only during the window when barrel cortex is still shaped by experience. The loss of LTP coincides with falling NMDA receptor currents ([Crair & Malenka 1995](https://www.nature.com/articles/375325a0)).
- In adults, sensory deprivation can **restore critical-period-like plasticity** at these synapses ([PMC 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7443048/)).
- **Contextual statistics learning.** MD learns the regularities of cue presentation, which is what lets it detect a context switch ([Rikhye 2018](https://www.nature.com/articles/s41593-018-0269-z)). Models show thalamocortical circuits can infer context rapidly ([Nat Commun 2024](https://www.nature.com/articles/s41467-024-52289-3)).
- **Gating what gets learned.** PVT salience signals decide which associations form ([Zhu 2018](https://www.science.org/doi/10.1126/science.aat0481)).
- **Sleep consolidation.** Spindles are shaped by waking experience and contribute to memory consolidation. Disease-linked genes are concentrated in the thalamic circuits that generate spindles ([Fernandez & Lüthi 2020](https://journals.physiology.org/doi/pdf/10.1152/physrev.00042.2018)).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Fatal familial insomnia** | Prion degeneration of anterior and dorsomedial thalamus → total insomnia, fever, autonomic failure, dreamlike states, then coma and death ([Lugaresi 1986](https://psycnet.apa.org/record/1987-34926-001)) | The thalamus is essential for orchestrating sleep and autonomic state |
| **Central thalamic injury (TBI)** | Minimally conscious state for years. Central thalamic DBS **improved responsiveness 6 years after injury** ([Schiff 2007](https://www.nature.com/articles/nature06041)) | Intralaminar thalamus drives the cortex into a responsive state |
| **Absence epilepsy** | Excess T-type (CaV3.2) **burst firing** in TRN produces thalamocortical spike–wave seizures; knocking down CaV3.2 shortens them ([Cain 2018](https://pubmed.ncbi.nlm.nih.gov/29468672/)) | When pathology takes over burst mode, conscious access is lost |
| **TRN dysfunction (Ptchd1)** | Weakened TRN → **attention deficits and hyperactivity**, rescued by an SK-channel enhancer ([Wells et al. 2016](https://www.nature.com/articles/nature17427)) | A weak gate makes the system distractible |
| **Schizophrenia** | Thalamus **under-connected to PFC** and **over-connected to sensorimotor cortex** ([Anticevic 2014](https://www.researchgate.net/publication/245029647_Characterizing_Thalamo-Cortical_Disturbances_in_Schizophrenia_and_Bipolar_Illness)) | Routing errors: too much raw sensory input, too little executive context |
| **Thalamocortical dysrhythmia** | Pathological low-frequency thalamic bursting and coherence in pain, tinnitus, Parkinson's and depression ([Llinás 1999](https://www.semanticscholar.org/paper/Thalamocortical-dysrhythmia:-A-neurological-and-by-Llin%C3%A1s-Ribary/f8569b5adc6476977b54c4690dcd103b34deb53c)) | Using the wrong firing mode at the wrong time produces symptoms |
| **Anaesthesia** | Higher-order thalamic coupling to cortex is lost ([Suzuki & Larkum 2020](https://www.sciencedirect.com/science/article/pii/S0092867420301057); [Redinbaugh 2020](https://www.cell.com/neuron/fulltext/S0896-6273(20)30005-2)) | Without the thalamus there is no conscious access |

## 10. COMPUTATIONAL PRINCIPLE

1. **Relay and gate.** Content arrives through drivers; gain, mode and selection come from modulators. The gate is **closed by default** (TRN feedforward inhibition) and **opened by goal-directed bias** from PFC.
2. **Two output codes.** **Fidelity mode** (tonic, linear) for what is currently attended; **detection mode** (burst, nonlinear) for "something changed while you weren't looking".
3. **Control of cortical connectivity.** The thalamus doesn't compute the content. It **amplifies** the relevant cortical network, **suppresses** competing ones, and **routes** communication between areas by synchronising them ([Schmitt 2017](https://www.nature.com/articles/nature22073); [Saalmann 2012](https://www.science.org/doi/10.1126/science.1223082)).
4. **Context inference.** Track input statistics, decide which context is active, and swap the active representation, **keeping the inactive one stored rather than deleting it**.
5. **Signal and noise handled separately.** Amplify when evidence is clear; damp everything when it's noisy ([Mukherjee 2021](https://www.nature.com/articles/s41586-021-04056-3)).
6. **Efference-copy broadcast.** Transthalamic signals tell other areas what an area is currently *doing*, not only what it is *seeing*.

## 11. SOFTWARE-REPLICATION NOTES (the `Dwar` blueprint)

**What the brain's gate looks like as a spec**

| Brain mechanism | `Dwar` design rule |
|---|---|
| Driver vs modulator | Faculties publish **content** (percepts, facts). Goals and context publish **gain settings only**. A modulator never injects content into the answer. |
| TRN feedforward inhibition | **Default-closed.** Nothing reaches the reasoning core just because it exists. Each channel has a gain, and baseline gain is low. |
| PFC → TRN selection | The current goal or intent (from the planner) **raises gain** on relevant channels and **lowers it** on irrelevant ones. This is done per channel (subnetwork), not with one global switch. |
| Tonic vs burst | An open channel passes live data faithfully. A *closed* channel can still fire **one compact "burst" alert** when its signal changes a lot (novelty or threshold). Use **change detection, not streaming**. |
| MD amplification without content | `Dwar` shouldn't hold or rewrite content. It **boosts** the currently relevant context so that it dominates the turn. |
| MD context switching | When the topic changes, **suppress the old context but keep it**, and restore it if the user returns. Never wipe it. |
| MD signal vs noise | When sources conflict or are uncertain, **lower gain on everything** and prefer clarifying over asserting. |
| PVT salience → learning | Only salient events (novel, reward, *omission of an expected outcome*) are forwarded to memory and learning. That is the memory **write gate**. |
| Transthalamic efference copy | When a faculty acts (a tool call, an offer), broadcast "I'm doing X" through `Dwar` so other faculties don't contradict or duplicate it. |
| Intralaminar consciousness gate | What enters the global workspace (Chetana) goes **through** `Dwar`. If it isn't gated in, it isn't "conscious" this turn. |

**Freshness and timing**
- **The relay holds no cache.** The thalamus forwards live signals in about a millisecond. The only persistence is an **actively maintained loop**: cortex and thalamus keep each other going, and the activity stops when the loop stops ([Guo 2017](https://pubmed.ncbi.nlm.nih.gov/28541347/)).
- So `Dwar` shouldn't keep a percept store. It should **pull or receive live values with timestamps** from Jagat and the other faculties, and drop anything outside its validity window (the Freshness Contract from A.1/B.4).
- **Mode depends on state.** In idle or "sleep" state the gate passes input to logging only, with feedback interpretation off, as in Hayat 2022. On wake, it opens the channels and **re-samples** (B.3).

**Firing preconditions** (this is the Firing Contract)
- A channel's content enters the turn only if **(gain from goal relevance) × (signal salience or change) > threshold**.
- A separate **burst path** lets large unexpected changes through even when the channel's gain is low. That path should **habituate** to repeats (B.3).
- **Safety floor:** critical alarms bypass the gate (B.4).

**Common simplification mistakes**
1. **Treating the thalamus as a pipe.** It selects, amplifies, routes and switches context.
2. **Default-open gating.** This is exactly the current AskTool problem: every faculty injects context into every turn.
3. **One global attention scalar.** The TRN works per modality (subnetworks).
4. **Content in the control path.** Modulators that add text violate driver/modulator separation.
5. **No novelty channel.** With only an attended stream, the system misses important changes on unattended channels.
6. **Deleting suppressed context**, which loses the ability to switch back.
7. **Caching inside the router.** Stale data then looks fresh because it came from "the gate".

**Mapping to Vyom.** `AskTool.run()` is currently where faculties "hard-inject context into every turn regardless of relevance". In brain terms that is a **TRN-less thalamus**: every channel at full gain, all the time. The table above is a direct refactor spec:
- one gate;
- per-channel gains set by the planner's intent;
- live, timestamped pulls;
- a burst path for change;
- context suppression without deletion;
- a salience write-gate into learning.

## 12. Open questions & novel findings

- 🔬 **Does the thalamus gate consciousness first?** In humans, thalamus leads PFC in conscious perception ([Science 2025](https://www.science.org/doi/10.1126/science.adr3675)). That challenges cortex-only theories (Part 23).
- ⚠️ **How much does the thalamus matter for *arousal*, compared with consciousness?** Rodent lesion data downplay the thalamic arousal route (B.3; [Fuller 2011](https://pmc.ncbi.nlm.nih.gov/articles/PMC3119596/)), yet central lateral thalamus stimulation wakes anaesthetised primates ([Redinbaugh 2020](https://www.cell.com/neuron/fulltext/S0896-6273(20)30005-2)). One resolution: the thalamus may matter more for *conscious access and cortical state* than for raw wakefulness.
- 🔬 **Transthalamic communication between cortical areas** is under-modelled. Most AI architectures connect modules directly ([Sherman & Guillery 2011](https://journals.physiology.org/doi/full/10.1152/jn.00429.2011); [transthalamic perception review 2026](https://www.nature.com/articles/s42003-026-10042-0)).
- 🔬 **Thalamic uncertainty computation.** PFC uncertainty routed through thalamus drives switching ([Nature 2024](https://www.nature.com/articles/s41586-024-08180-8); [MD and task uncertainty, Nat Commun 2025](https://www.nature.com/articles/s41467-025-58011-1)).
- **Crick's rapidly modifiable synapses** for temporary bindings ([Crick 1984](https://www.pnas.org/doi/10.1073/pnas.81.14.4586)) remain largely untested.
- **Human thalamocortical maps** from direct electrical stimulation are only now arriving ([Nat Neurosci 2025](https://www.nature.com/articles/s41593-025-02009-x)).

## 13. Sources

**Frameworks**
- [Sherman 2016](https://www.nature.com/articles/nn.4269)
- [Sherman & Guillery 2011](https://journals.physiology.org/doi/full/10.1152/jn.00429.2011)
- [Sherman 2001](https://www.semanticscholar.org/paper/Tonic-and-burst-firing:-dual-modes-of-relay-Sherman/b6e15b093e05a43a0062b88e17fcfbe27ad3452c)
- [Jones 2001](https://pubmed.ncbi.nlm.nih.gov/11576674/)
- [Crick 1984](https://www.pnas.org/doi/10.1073/pnas.81.14.4586)
- [Halassa & Kastner 2017](https://www.nature.com/articles/s41593-017-0020-1)
- [Mukherjee & Halassa 2024](https://journals.sagepub.com/doi/10.1177/10738584221112861)
- [Hwang et al. 2017](https://www.jneurosci.org/content/37/23/5594)

**Gating and cognition**
- [Wimmer 2015](https://ideas.repec.org/a/nat/nature/v526y2015i7575d10.1038_nature15398.html)
- [Halassa 2014](https://www.researchgate.net/publication/264794835_State-Dependent_Architecture_of_Thalamic_Reticular_Subnetworks)
- [Li 2020 TRN subnetworks](https://www.nature.com/articles/s41586-020-2504-5)
- [Schmitt 2017](https://www.nature.com/articles/nature22073)
- [Rikhye 2018](https://www.nature.com/articles/s41593-018-0269-z)
- [Mukherjee 2021](https://www.nature.com/articles/s41586-021-04056-3)
- [Transthalamic uncertainty 2024](https://www.nature.com/articles/s41586-024-08180-8)
- [Saalmann 2012](https://www.science.org/doi/10.1126/science.1223082)
- [Guo 2017](https://pubmed.ncbi.nlm.nih.gov/28541347/)
- [Zhu 2018](https://www.science.org/doi/10.1126/science.aat0481)
- [Context inference model 2024](https://www.nature.com/articles/s41467-024-52289-3)

**Consciousness and state**
- [Redinbaugh 2020](https://www.cell.com/neuron/fulltext/S0896-6273(20)30005-2)
- [Science 2025](https://www.science.org/doi/10.1126/science.adr3675)
- [Schiff 2007](https://www.nature.com/articles/nature06041)
- [Fernandez & Lüthi 2020](https://journals.physiology.org/doi/pdf/10.1152/physrev.00042.2018)
- [Burst/tonic consciousness 2025](https://pubmed.ncbi.nlm.nih.gov/40432773/)

**Plasticity**
- [Crair & Malenka 1995](https://www.nature.com/articles/375325a0)
- [Adult restoration 2020](https://pmc.ncbi.nlm.nih.gov/articles/PMC7443048/)

**Disorders**
- [Lugaresi 1986](https://psycnet.apa.org/record/1987-34926-001)
- [Cain 2018](https://pubmed.ncbi.nlm.nih.gov/29468672/)
- [Wells 2016](https://www.nature.com/articles/nature17427)
- [Anticevic 2014](https://www.researchgate.net/publication/245029647_Characterizing_Thalamo-Cortical_Disturbances_in_Schizophrenia_and_Bipolar_Illness)
- [Llinás 1999](https://www.semanticscholar.org/paper/Thalamocortical-dysrhythmia:-A-neurological-and-by-Llin%C3%A1s-Ribary/f8569b5adc6476977b54c4690dcd103b34deb53c)

---

**Caveats.** The claim that retinal drivers are only a small minority of LGN synapses is standard Sherman/Guillery material, cited here via Sherman 2016 rather than the original electron-microscopy counts. The 2025 Science paper and the 2025 burst/tonic clinical study are cited from their abstracts.
