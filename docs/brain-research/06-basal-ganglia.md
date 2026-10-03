# Part 06 · B.6: Basal Ganglia (action selection, habit, reward learning)

> Brain-research study for Vyom's brain redevelopment. This is Part 6 of 24. The method and the 13-section template are described in [README.md](README.md).

**The core idea.** The basal ganglia hold every possible action **on a brake by default**. They release one action at a time, actively suppress its competitors, and learn which releases paid off from dopamine-timed plasticity ([Redgrave, Prescott & Gurney 1999](https://link.springer.com/chapter/10.1007/978-1-4615-0179-4_26); [Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953)).

The same circuit does more than pick actions:
- It decides **what enters working memory** ([McNab & Klingberg 2008](https://www.nature.com/articles/nn2024)).
- It sets **how vigorously** an action runs ([Yttri & Dudman 2016](https://pubmed.ncbi.nlm.nih.gov/27135927/)).
- It **raises the decision threshold when options conflict** ([Frank 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)).
- It turns repeated successes into **habits**: cached policies that stop checking whether the outcome is still wanted ([Yin & Knowlton 2006](https://www.nature.com/articles/nrn1919)).

That last point is where staleness lives in a software brain.

---

## 1. Identity & location

- **Input nuclei.** The **striatum** (caudate and putamen dorsally, nucleus accumbens ventrally, plus a posterior "tail") and the **subthalamic nucleus (STN)**.
- **Intermediate nucleus.** **GPe**, the external globus pallidus.
- **Output nuclei.** **GPi** (internal globus pallidus) and **SNr** (substantia nigra pars reticulata). Both are GABAergic and fire tonically, inhibiting thalamus, superior colliculus and brainstem motor centres ([Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953)).
- **Modulatory.** **SNc/VTA** dopamine (see A.2).
- **Parallel loops.** At least five cortex → basal ganglia → thalamus → cortex circuits: motor, oculomotor, dorsolateral prefrontal, lateral orbitofrontal, and anterior cingulate/limbic ([Alexander, DeLong & Strick 1986](https://www.annualreviews.org/content/journals/10.1146/annurev.ne.09.030186.002041)). The same machinery selects movements, thoughts and motivations.
- **Functional territories in rodents.**
  - **Dorsomedial striatum (DMS):** associative, goal-directed.
  - **Dorsolateral striatum (DLS):** sensorimotor, habits.

  The two differ in connectivity, receptors and plasticity rules ([Yin & Knowlton 2006](https://www.nature.com/articles/nrn1919)).

## 2. Micro: cell types, transmitters, motifs

**Spiny projection neurons (SPNs), the striatal output cells** ([Albin, Young & Penney 1989](https://www.frontiersin.org/articles/10.3389/fnana.2011.00039)):
- **dSPNs (direct pathway):** D1 receptors, substance P and dynorphin. They project straight to GPi/SNr.
- **iSPNs (indirect pathway):** D2 receptors and enkephalin. They project to GPe, which feeds STN, which feeds GPi/SNr.
- **Recurrent collaterals:** iSPNs also inhibit other SPNs inside the striatum. That local inhibition, rather than the long-range pathway, may carry some of what was credited to the "indirect pathway" ([Isett et al. 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00302-1)).

**Hyperdirect pathway.** Cortex → STN → GPi/SNr. It is the fastest route and acts as a quick, broad **brake** on unwanted movement ([Nambu, Tokuno & Takada 2002](https://link.springer.com/chapter/10.1007/978-4-431-87704-2_9)).

**Interneurons.** Cholinergic interneurons control dopamine release locally, and dopamine and ACh fluctuate together (A.2; [Liu 2022](https://www.science.org/doi/10.1126/science.abn0532); [Krok 2023](https://www.nature.com/articles/s41586-023-05995-9)).

**The core motif is disinhibition.**
1. Output neurons tonically inhibit their targets: SNr → superior colliculus, GPi → thalamus.
2. Striatal firing briefly inhibits the output neurons.
3. That **releases** the chosen target.

([Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953))

**Co-transmission.** Dopamine terminals also release GABA (A.2; [Tritsch 2012](https://www.nature.com/articles/nature11466)).

## 3. Meso: what the circuit computes

**Selection.**
- Both pathways turn on **together** at action initiation ([Cui et al. 2013](https://www.nature.com/articles/nature11846)). The likely reading is "go" for the chosen action and "no-go" for its competitors.
- Under optogenetic stimulation ([Kravitz et al. 2010](https://www.nature.com/articles/nature09159)):
  - activating dSPNs promotes locomotion;
  - activating iSPNs causes freezing and bradykinesia;
  - in parkinsonian mice, dSPN activation **rescues** movement.

**Vigour.** Closed-loop stimulation during movement shows that the direct pathway **speeds** movements up and the indirect pathway **slows** them down, without changing which action is chosen ([Yttri & Dudman 2016](https://pubmed.ncbi.nlm.nih.gov/27135927/)).

**Behavioural grammar.**
- DLS activity represents sub-second behavioural **"syllables"** and the **grammar** that strings them together ([Markowitz et al. 2018](https://www.cell.com/cell/pdf/S0092-8674(18)30512-9.pdf)).
- **Start/stop signals** appear at the beginning and end of a learned sequence as it is learned ([Jin & Costa 2010](https://www.nature.com/articles/nature09263)).
- Habit formation produces **"task-bracketing"**: activity concentrates at the beginning and end of an automated routine ([Jog et al. 1999](https://www.semanticscholar.org/paper/Building-neural-representations-of-habits.-Jog-Kubota/99ce2fc76b11e3ae59cc031bd98adcc3252cf9f0)).

**Threshold control.** The STN **raises the response threshold when options conflict**, which buys time to gather evidence. Speed pressure lowers the threshold ([Frank et al. 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)).

**Working-memory gating.**
- In models, striatal "go" disinhibits the thalamus, which **opens the gate** for an item to enter or update prefrontal working memory ([Frank, Loughry & O'Reilly 2001](https://link.springer.com/article/10.3758/CABN.1.2.137); [O'Reilly & Frank 2006](https://ccnlab.org/papers/OReillyFrank06.pdf)).
- In humans, PFC and basal ganglia (especially globus pallidus) activity **predicts how well irrelevant items are kept out** of working memory ([McNab & Klingberg 2008](https://www.nature.com/articles/nn2024)).

## 4. Macro: role for the whole mind

- **A general action-selection device** for movements, thoughts and goals, built into every vertebrate ([Redgrave 1999](https://link.springer.com/chapter/10.1007/978-1-4615-0179-4_26)).
- **Actor–critic reinforcement learning.**
  - Ventral striatum is the **critic**: it predicts value.
  - Dorsal striatum is the **actor**: it learns which action to take ([O'Doherty et al. 2004](https://science.sciencemag.org/content/304/5669/452)).
- **Two controllers, arbitrated by uncertainty.**
  - A **goal-directed** system (PFC + DMS, model-based).
  - A **habit** system (DLS, model-free).
  - Control goes to whichever is likely to be more accurate at that moment ([Daw, Niv & Dayan 2005](https://www.nature.com/articles/nn1560)).
- **Two axes of reinforcement.**
  - Value, through dopamine to the ventral and dorsal striatum.
  - **Threat and novelty**, through dopamine to the striatal **tail**, which reinforces avoidance ([Menegas et al. 2018](https://www.nature.com/articles/s41593-018-0222-1); [2025 follow-up](https://www.nature.com/articles/s41593-025-01902-9)).
- **Integration with the cerebellum.** STN projects to cerebellar cortex, and the cerebellar dentate nucleus projects to striatum, each through just two synapses. Basal ganglia, cerebellum and cortex form **one integrated network** ([Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)).

## 5. FIRING: when and why

| Element | Baseline | Evoked | Timescale |
|---|---|---|---|
| GPi/SNr output | **High tonic firing**, a constant brake | **Pause** to release the chosen target ([Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953)) | ms–100s of ms |
| dSPN + iSPN | Low | Both rise transiently **at action initiation** ([Cui 2013](https://www.nature.com/articles/nature11846)) | 100s of ms |
| DLS ensembles | — | Locked to sub-second syllables and their transitions ([Markowitz 2018](https://www.cell.com/cell/pdf/S0092-8674(18)30512-9.pdf)) | ~0.3–1 s |
| Sequence-bracketing cells | — | At the **start and stop** of learned chunks ([Jin & Costa 2010](https://www.nature.com/articles/nature09263); [Jog 1999](https://www.semanticscholar.org/paper/Building-neural-representations-of-habits.-Jog-Kubota/99ce2fc76b11e3ae59cc031bd98adcc3252cf9f0)) | Per chunk |
| STN | — | Under **conflict** between options, raising the threshold ([Frank 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)) | 100s of ms |
| Dopamine to striatum | Tonic level ≈ opportunity cost / vigour (A.2) | Bursts on positive reward prediction error, **dips** on negative ([Iino 2020](https://www.frontiersin.org/journals/computational-neuroscience/articles/10.3389/fncom.2020.00066/full)) | Sub-second |

**Why the brake is always on.** Without a constant brake, every candidate action and thought would leak into execution. Firing is therefore **selective release**, a brief pause in the brake, not a broadcast "go".

## 6. WIRING: inputs and outputs

**Inputs**
- **Cortex**, from virtually every area, topographically into its loop ([Alexander 1986](https://www.annualreviews.org/content/journals/10.1146/annurev.ne.09.030186.002041)).
- **Cortex → STN**, the hyperdirect route ([Nambu 2002](https://link.springer.com/chapter/10.1007/978-4-431-87704-2_9)).
- **Thalamus** (intralaminar nuclei).
- **Dopamine**: SNc → dorsal striatum; VTA → ventral striatum; and a separate tail-projecting population ([Menegas 2018](https://www.nature.com/articles/s41593-018-0222-1)).
- **Cerebellum**, through the dentate → thalamus → striatum route ([Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)).

**Outputs**
- GPi/SNr → **thalamus**: VA/VL to motor cortex, MD to PFC. This closes the loop, and it is how the basal ganglia open the thalamic gate (B.5).
- SNr → **superior colliculus**, for orienting and saccades ([Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953)).
- **Brainstem locomotor and orienting centres** (B.3).
- STN → **cerebellum** ([Bostan & Strick](https://www.nature.com/articles/s41583-018-0002-7)).

## 7. Neuromodulation & state dependence

- **Dopamine has opposite effects on the two pathways.**
  - D1 and D2 signalling make corticostriatal plasticity **bidirectional and Hebbian** in both SPN types ([Shen et al. 2008](https://www.semanticscholar.org/paper/Dichotomous-Dopaminergic-Control-of-Striatal-Shen-Flajolet/e188d0374d20b8274b9ef7a588641df7285cb07d)).
  - D2 SPNs respond specifically to **dopamine dips**, and they drive **discrimination learning**: learning which cue does *not* pay off ([Iino et al. 2020](https://www.frontiersin.org/journals/computational-neuroscience/articles/10.3389/fncom.2020.00066/full)).
- **Too much dopamine-receptor drive produces disinhibited behaviour.** Parkinson's patients on dopamine agonists have impulse-control disorders at **17.1% vs 6.9%** without agonists, an odds ratio of 2.72 ([Weintraub et al. 2010](https://pubmed.ncbi.nlm.nih.gov/20457959/)).
- **Losing the brake.** STN deep-brain stimulation increases impulsive responding **under high-conflict choices** ([Frank et al. 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)).
- **ACh and dopamine are coupled locally** in the striatum (A.2).
- **Tonic dopamine sets vigour and opportunity cost** ([Niv 2007](https://link.springer.com/article/10.1007/s00213-006-0502-4)).

## 8. Plasticity & learning rule

**Three-factor rule with a measured eligibility window.** At striatal spines, dopamine enlarges a spine only if it arrives **roughly 0.3–2 s after** paired pre- and postsynaptic activity. A narrow cAMP/PKA window detects that timing ([Yagishita et al. 2014](https://www.semanticscholar.org/search?q=A%20critical%20time%20window%20for%20dopamine%20actions%20on%20the%20structural%20plasticity%20of%20dendritic%20spines); [signalling model](https://journals.plos.org/ploscompbiol/article?id=10.1371%2Fjournal.pcbi.1008078)). This is the eligibility trace from A.1, measured directly.

**Opponent Go/NoGo learning.**
- dSPNs learn "Go" from dopamine **bursts** (positive prediction error).
- iSPNs learn "NoGo" from dopamine **dips** (negative prediction error) ([Shen 2008](https://www.semanticscholar.org/paper/Dichotomous-Dopaminergic-Control-of-Striatal-Shen-Flajolet/e188d0374d20b8274b9ef7a588641df7285cb07d); [Iino 2020](https://www.frontiersin.org/journals/computational-neuroscience/articles/10.3389/fncom.2020.00066/full); [opponent-learning model](https://pmc.ncbi.nlm.nih.gov/articles/PMC3704294/)).

**Habit formation.**
- With overtraining, control shifts from DMS (goal-directed) to DLS (habit) ([Yin & Knowlton 2006](https://www.nature.com/articles/nrn1919)).
- Sequences become **chunked** and bracketed ([Jog 1999](https://www.semanticscholar.org/paper/Building-neural-representations-of-habits.-Jog-Kubota/99ce2fc76b11e3ae59cc031bd98adcc3252cf9f0); [Jin & Costa 2010](https://www.nature.com/articles/nature09263)).
- In pathology the shift runs **ventral → dorsal**, giving actions → habits → compulsions ([Everitt & Robbins 2005](https://www.nature.com/articles/nn1579)).

**"Tutor" vs "controller" debate.**
- *Tutor view:* inactivating GPi barely disrupts selection or overlearned sequences, but it reduces **vigour** and impairs **learning**. On this view the basal ganglia teach cortex and then step back ([Turner & Desmurget 2010](https://www.researchgate.net/publication/46305193_Basal_Ganglia_Contributions_to_Motor_Control_A_Vigorous_Tutor)).
- *Controller view:* lesioning DLS **after** learning erases the learned skill kinematics, independently of motor cortex ([Dhawale et al. 2021](https://www.nature.com/articles/s41593-021-00889-3)).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Parkinson's disease** | Striatal dopamine loss → too much brake: slowness, difficulty starting, freezing. Driving dSPNs rescues this in mice ([Kravitz 2010](https://www.nature.com/articles/nature09159)) | Starting an action **and** its vigour both need a dopamine-tuned release |
| **Huntington's disease** | **Early loss of enkephalin iSPNs** projecting to GPe → chorea ([Reiner et al. 1988](https://www.pnas.org/doi/pdf/10.1073/pnas.85.15.5733)) | Lose the "NoGo" and unwanted movements leak through |
| **Caudate lesions** | **Abulia** (loss of initiative, spontaneous thought and emotion) in 28% of caudate cases, sometimes alternating with disinhibition ([Bhatia & Marsden 1994](https://www.semanticscholar.org/paper/The-behavioural-and-motor-consequences-of-focal-of-Bhatia-Marsden/0ea0845132ff4e9e113907460c7672fc82f08957)) | The same selector releases **thoughts and motives**, not just movements |
| **OCD** | Responding continues **whether or not the outcome is still wanted**, a habit bias ([Gillan et al. 2011](https://uhra.herts.ac.uk/id/eprint/2697/)) | Habits are insensitive to outcome value: a cached policy acting on stale value |
| **Addiction** | Control moves from PFC to striatum, and from ventral to dorsal striatum → compulsion ([Everitt & Robbins 2005](https://www.nature.com/articles/nn1579)) | Unchecked habit consolidation hijacks the selector |
| **Dopamine-agonist impulse-control disorders** | Gambling, buying, eating and sexual compulsions ([Weintraub 2010](https://pubmed.ncbi.nlm.nih.gov/20457959/)) | Too much "go" teaching signal produces runaway selection |
| **STN-DBS impulsivity** | Fast, error-prone choices under conflict ([Frank 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)) | Without "hold your horses", deliberation collapses |

## 10. COMPUTATIONAL PRINCIPLE

1. **Selection by disinhibition.** The default is "no" for everything. Release one option and actively suppress its competitors: winner-take-all with a tonic veto.
2. **Actor–critic reinforcement learning** with dopamine prediction errors and a **three-factor, eligibility-windowed** update.
3. **Opponent learning.** Learn from successes (Go) and from failures or omissions (NoGo) in separate channels.
4. **Dual-controller arbitration.** Model-based and cached (habit) policies, with control going to whichever is more reliable right now ([Daw 2005](https://www.nature.com/articles/nn1560)).
5. **Adaptive decision threshold.** Raise it under conflict, lower it under urgency (STN). A fast global stop runs through the hyperdirect pathway.
6. **Learned gating of working memory.** The same selector decides which item enters or updates the active context.
7. **Chunking.** Compile reliable sequences into units with start/stop markers.
8. **Vigour.** Expected value and opportunity cost scale effort and speed.

## 11. SOFTWARE-REPLICATION NOTES

This is the brain part closest to Vyom's planner, PlanCache, Playbook, Habits and Iccha.

**Firing preconditions (selection)**
- **Default veto.** Every candidate (tool call, offer, faculty contribution, plan step) is suppressed unless explicitly released. Selection should **release one and inhibit the rest**, so the agent doesn't do two conflicting things or speak in two voices.
- **Conflict → hold.** When the top two candidates are close, or the stakes are high, **raise the threshold**: gather information, ask a clarifying question, or wait. Under explicit urgency, lower it ([Frank 2007](https://link.springer.com/article/10.1007/s13760-021-01684-4)).
- **A hyperdirect "stop".** One fast, global stop path that overrides everything and cancels in-flight actions. The quantum audit memory lists "stop" as a top firing defect; the brain's answer is a dedicated short-latency brake, not a flag checked between steps.

**Freshness and timing (where staleness hides)**
- **Habits are stale by design.** A habit fires on the *stimulus*, not on the *current value* of the outcome. That is why OCD and addiction persist after the outcome stops being wanted ([Gillan 2011](https://uhra.herts.ac.uk/id/eprint/2697/)).
- So a **PlanCache or Playbook entry must be re-validated** when any of these happen:
  - prediction errors start rising;
  - the context changes (the NE reset from A.2);
  - the user signals the outcome is no longer wanted (devaluation).
- **Arbitrate cached vs deliberate by reliability** ([Daw 2005](https://www.nature.com/articles/nn1560)). Use the cache only while it has recently been right in this context.
- **Select per moment.** Striatal selection runs on sub-second syllables ([Markowitz 2018](https://www.cell.com/cell/pdf/S0092-8674(18)30512-9.pdf)). Re-decide at each step from the current state rather than executing a long plan blind, and keep chunks short enough to interrupt.

**Learning rule to copy**
- **Eligibility window.** Tag each decision with a trace that decays over a few turns, the analogue of the 0.3–2 s window ([Yagishita 2014](https://journals.plos.org/ploscompbiol/article?id=10.1371%2Fjournal.pcbi.1008078)). Reinforce only decisions whose trace is still alive when feedback arrives; otherwise reward gets credited to the wrong action.
- **Learn from dips as well as bursts.** User corrections, ignored offers and omitted expected outcomes should train a separate **NoGo** memory ("don't do this here"), not only lower a single score ([Iino 2020](https://www.frontiersin.org/journals/computational-neuroscience/articles/10.3389/fncom.2020.00066/full)).
- **Learned gating of context.** The basal ganglia decide *which* item enters working memory, and the thalamus (`Dwar`, B.5) carries the gate. So `Dwar`'s per-channel gains shouldn't stay hand-set forever. Learn them by RL: which context sources, loaded for which intents, led to good answers ([Frank 2001](https://link.springer.com/article/10.3758/CABN.1.2.137); [McNab & Klingberg 2008](https://www.nature.com/articles/nn2024)).
- **Vigour.** Scale answer length, effort and model tier with expected value and opportunity cost, not uniformly.

**Common simplification mistakes**
1. **"Basal ganglia = reward centre."** They are a selector and a learner; reward is only the teaching signal.
2. **Direct = go, indirect = stop, strictly.** Both pathways co-activate ([Cui 2013](https://www.nature.com/articles/nature11846)), and the indirect pathway may mostly signal punishment ([Isett 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00302-1)).
3. **Argmax with no threshold.** No hold under conflict, so the agent makes impulsive errors.
4. **Habit caches without devaluation checks**, which produce compulsive, stale behaviour.
5. **Learning only from success**, with no NoGo channel.
6. **No eligibility timing**, so credit lands on whatever happened last.
7. **Ignoring vigour**, so every action gets the same effort.

## 12. Open questions & new findings

- ⚠️ **Does the direct/indirect model need replacing?** See the critical reappraisal ([Calabresi 2014](https://www.nature.com/articles/nn.3743)), the indirect pathway as a punishment signal rather than motor suppression ([Isett 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00302-1)), and "from avoidance to new action" ([Nat Rev Neurosci 2025](https://www.nature.com/articles/s41583-025-00925-2)).
- ⚠️ **Selector, vigour-setter or tutor?** GPi inactivation spares selection ([Turner & Desmurget 2010](https://www.researchgate.net/publication/46305193_Basal_Ganglia_Contributions_to_Motor_Control_A_Vigorous_Tutor)), yet DLS lesions erase learned kinematics ([Dhawale 2021](https://www.nature.com/articles/s41593-021-00889-3)). A 2025 report argues striatal modulation supports **context-specific reinforcement, not action selection** ([Cell Reports 2025](https://www.cell.com/cell-reports/fulltext/S2211-1247(25)00822-8)).
- ⚠️ **Do start/stop signals really exist?** Proposed by [Jin & Costa 2010](https://www.nature.com/articles/nature09263); contested by ["No discrete start/stop signals", Curr Biol 2018](https://www.cell.com/current-biology/pdfExtended/S0960-9822(18)30937-0).
- 🔬 **A threat-learning axis.** Tail-striatum dopamine reinforces avoidance of novel or intense stimuli ([Menegas 2018](https://www.nature.com/articles/s41593-018-0222-1)). An agent may need a separate "this is risky or new" learner alongside value learning.
- 🔬 **One network with the cerebellum** ([Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)). This sets up B.7.
- 🔬 **Finer dopamine resolution.** Striatal dopamine transmission has discrete spatiotemporal coding ([Science 2025](https://www.science.org/doi/abs/10.1126/science.adp9833)).

## 13. Sources

**Frameworks**
- [Redgrave 1999](https://link.springer.com/chapter/10.1007/978-1-4615-0179-4_26)
- [Alexander 1986](https://www.annualreviews.org/content/journals/10.1146/annurev.ne.09.030186.002041)
- [Albin 1989 (via review)](https://www.frontiersin.org/articles/10.3389/fnana.2011.00039)
- [Hikosaka 2000](https://journals.physiology.org/doi/full/10.1152/physrev.2000.80.3.953)
- [Nambu 2002](https://link.springer.com/chapter/10.1007/978-4-431-87704-2_9)
- [Calabresi 2014](https://www.nature.com/articles/nn.3743)
- [Bostan & Strick 2018](https://www.nature.com/articles/s41583-018-0002-7)

**Selection, vigour and sequences**
- [Cui 2013](https://www.nature.com/articles/nature11846)
- [Kravitz 2010](https://www.nature.com/articles/nature09159)
- [Yttri & Dudman 2016](https://pubmed.ncbi.nlm.nih.gov/27135927/)
- [Markowitz 2018](https://www.cell.com/cell/pdf/S0092-8674(18)30512-9.pdf)
- [Jin & Costa 2010](https://www.nature.com/articles/nature09263)
- [Jog 1999](https://www.semanticscholar.org/paper/Building-neural-representations-of-habits.-Jog-Kubota/99ce2fc76b11e3ae59cc031bd98adcc3252cf9f0)
- [Isett 2023](https://www.cell.com/neuron/fulltext/S0896-6273(23)00302-1)
- [Turner & Desmurget 2010](https://www.researchgate.net/publication/46305193_Basal_Ganglia_Contributions_to_Motor_Control_A_Vigorous_Tutor)
- [Dhawale 2021](https://www.nature.com/articles/s41593-021-00889-3)

**Learning and control**
- [O'Doherty 2004](https://science.sciencemag.org/content/304/5669/452)
- [Daw, Niv & Dayan 2005](https://www.nature.com/articles/nn1560)
- [Yin & Knowlton 2006](https://www.nature.com/articles/nrn1919)
- [Shen 2008](https://www.semanticscholar.org/paper/Dichotomous-Dopaminergic-Control-of-Striatal-Shen-Flajolet/e188d0374d20b8274b9ef7a588641df7285cb07d)
- [Yagishita 2014 model](https://journals.plos.org/ploscompbiol/article?id=10.1371%2Fjournal.pcbi.1008078)
- [Iino 2020](https://www.frontiersin.org/journals/computational-neuroscience/articles/10.3389/fncom.2020.00066/full)
- [Menegas 2018](https://www.nature.com/articles/s41593-018-0222-1)
- [Frank 2001](https://link.springer.com/article/10.3758/CABN.1.2.137)
- [O'Reilly & Frank 2006](https://ccnlab.org/papers/OReillyFrank06.pdf)
- [McNab & Klingberg 2008](https://www.nature.com/articles/nn2024)
- [Frank 2007 (via review)](https://link.springer.com/article/10.1007/s13760-021-01684-4)

**Disorders**
- [Reiner 1988](https://www.pnas.org/doi/pdf/10.1073/pnas.85.15.5733)
- [Bhatia & Marsden 1994](https://www.semanticscholar.org/paper/The-behavioural-and-motor-consequences-of-focal-of-Bhatia-Marsden/0ea0845132ff4e9e113907460c7672fc82f08957)
- [Gillan 2011](https://uhra.herts.ac.uk/id/eprint/2697/)
- [Everitt & Robbins 2005](https://www.nature.com/articles/nn1579)
- [Weintraub 2010](https://pubmed.ncbi.nlm.nih.gov/20457959/)

---

**Citation caveats.**
- Frank et al. 2007 and Albin 1989 are cited through secondary reviews; the originals weren't directly retrieved.
- The 0.3–2 s window for Yagishita 2014 comes from the study's reported findings, cited via a signalling-model paper.
- Exact SPN proportions and up/down-state figures are not cited because they weren't verified.
