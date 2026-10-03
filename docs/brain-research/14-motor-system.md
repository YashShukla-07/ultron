# Part 14 · D.14: Motor system (M1, premotor, SMA / pre-SMA)

> Brain-research study for Vyom's brain redevelopment. This is Part 14 of 24. The method and the 13-section template are described in [README.md](README.md). This part maps directly onto Vyom's `Kara` (hands): the cua driver and the gated `desktop.see` / `desktop.act` / `desktop.commit` tools.

**The core idea.** The motor system does more than send commands to muscles. It works in five stages:

1. **Prepare** an action without performing it ([Kaufman et al. 2014](https://www.nature.com/articles/nn.3643)).
2. **Keep several possible actions ready** and let them compete ([Cisek & Kalaska 2010](https://www.cisek.org/pavel/Pubs/CisekKalaska2010.pdf)).
3. **Commit** when accumulated evidence, pushed by urgency, crosses a threshold ([Thura & Cisek 2014](https://doi.org/10.1016/j.neuron.2014.01.031)).
4. **Allow a veto** until a point of no return ~200 ms before movement ([Schultze-Kraft et al. 2016](https://www.pnas.org/doi/10.1073/pnas.1513569112)).
5. **Correct only the errors that matter** for the goal ([Todorov & Jordan 2002](https://www.nature.com/articles/nn963)).

Two clinical findings matter most for an agent:
- **Intention and execution can come apart.** Stimulating parietal cortex makes people believe they moved when they didn't; stimulating premotor cortex makes them move while denying it ([Desmurget et al. 2009](https://www.science.org/doi/10.1126/science.1169896)).
- **Without frontal inhibition, objects in the environment take control of the hands.** In Lhermitte's words, "the presentation of objects implied the order to grasp and use them" (Lhermitte 1983). That is the brain's version of **prompt injection**.

---

## 1. Identity & location

| Area | Location | Core role |
|---|---|---|
| **M1** (BA4) | Precentral gyrus | Execution; corticospinal output. "New M1" holds cortico-motoneuronal (CM) cells contacting spinal motoneurons directly ([Rathelot & Strick 2009](https://doi.org/10.1073/pnas.0808362106)) |
| **Premotor** (PMd/PMv, lateral BA6) | Anterior to M1 | Action selection and preparation; sensory-guided reaching/grasping; mirror properties (PMv) |
| **SMA** (medial BA6) | Medial wall | Self-initiated and sequential movements ([Fried et al. 1991](https://www.jneurosci.org/content/11/11/3656)) |
| **Pre-SMA** | Rostral to SMA | Switching from automatic to controlled action; conditional selection ([Nachev et al. 2008](https://www.nature.com/articles/nrn2478); [Isoda & Hikosaka 2007](https://www.nature.com/articles/nn1830)) |

- **Gradient.** Across the supplementary motor complex, more rostral regions are more PFC-like and more caudal regions more M1-like ([Nachev et al. 2008](https://www.nature.com/articles/nrn2478)).
- 🔬 **The homunculus has been redrawn.** Precision fMRI shows the classic foot/hand/mouth map is interrupted by inter-effector regions — the **somato-cognitive action network (SCAN)** — linking goals, physiology and whole-body planning; effector regions handle isolated fine control ([Gordon et al. 2023](https://www.nature.com/articles/s41586-023-05964-2)).

## 2. Micro: cells, transmitters, motifs

- **Corticospinal and CM neurons.** Direct cortico-motoneuronal connections run in parallel with indirect routes, especially important for adaptive, skilled distal control ([Lemon 2008](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.31.060407.125547)); "new M1" CM cells give fast monosynaptic responses that bypass spinal circuitry ([Rathelot & Strick 2009](https://doi.org/10.1073/pnas.0808362106)).
- **Population coding.** Each neuron "votes" for its preferred direction; the **population vector** points toward the upcoming movement before it begins ([Georgopoulos et al. 1986](https://doi.org/10.1126/science.3749885)). Modern view: M1 is a **dynamical system** with rotational dynamics during reaching ([Churchland et al. 2012](https://www.nature.com/articles/nature11129)). ⚠️ This interpretation is contested.
- **Output-null preparation.** During preparation, M1/PMd activity moves along dimensions that don't drive the muscles (the "null space"), so movement can be fully prepared without leaking out ([Kaufman et al. 2014](https://www.nature.com/articles/nn.3643)).
- **Compositional code.** The human "hand knob" of premotor cortex represents the whole body, combining a limb-identity component with a movement-type component ([Willett et al. 2020](https://www.cell.com/cell/fulltext/S0092-8674(20)30220-8)).
- **Mirror neurons** in PMv fire both when performing and observing a specific object-directed action ([Rizzolatti & Craighero 2004](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.27.070203.144230)).

## 3. Meso: what local circuits compute

1. **Affordance competition.** Premotor and parietal cortex specify several potential actions at once from current affordances; these compete, and biasing signals from PFC and basal ganglia tip the balance ([Cisek & Kalaska 2010](https://www.cisek.org/pavel/Pubs/CisekKalaska2010.pdf)).
2. **Deliberation and commitment.** PMd/M1 track evidence continuously, multiplied by a nonspecific **urgency** signal (likely basal-ganglia) that grows over time and pushes commitment ([Thura & Cisek 2014](https://doi.org/10.1016/j.neuron.2014.01.031)). The decision is made **inside** the motor system.
3. **Prepare in the null space, then launch** ([Kaufman 2014](https://www.nature.com/articles/nn.3643); [Churchland 2012](https://www.nature.com/articles/nature11129)).
4. **Execution needs continuous input.** Silencing the thalamus at any point during reach-and-grasp disrupts cortical activity and the movement — motor cortex doesn't play a stored pattern open-loop ([Sauerbrei et al. 2020](https://www.nature.com/articles/s41586-019-1869-9)).
5. **Planning sequences ahead.** Some SMA neurons fire only for a specific **order** of upcoming movements ([Tanji & Shima 1994](https://www.nature.com/articles/371413a0)).
6. **Switching from habit to control.** Pre-SMA drives the switch from an automatic response to a controlled one when the habit becomes invalid ([Isoda & Hikosaka 2007](https://www.nature.com/articles/nn1830)).
7. **Correct only what matters (optimal feedback control).** Variability is allowed in redundant dimensions; only deviations that interfere with the goal get corrected — the **minimal intervention principle** ([Todorov & Jordan 2002](https://www.nature.com/articles/nn963)).
8. **Corollary discharge of one's own movements.** A copy of each saccade command travels SC → MD thalamus → frontal eye field; inactivating MD disrupts the second saccade of a sequence (the one that depends on knowing what the first did) ([Sommer & Wurtz 2002](https://doi.org/10.1126/science.1069590)).

## 4. Macro: role for the whole mind

- **Turning intention into action.** Goals from PFC (D.12) are converted into selected, prepared, committed movements; basal ganglia supply selection/vigour/urgency (B.6), cerebellum supplies prediction/calibration (B.7).
- **Volition and the felt "urge".** Stimulating human SMA evokes an "urge" to move ([Fried et al. 1991](https://www.jneurosci.org/content/11/11/3656)); single SMA/pre-SMA/ACC neurons are progressively recruited >1,000 ms before people report deciding to move ([Fried et al. 2011](https://www.sciencedirect.com/science/article/pii/S0896627311000766)).
- **Sense of intention vs action itself** ([Desmurget et al. 2009](https://www.science.org/doi/10.1126/science.1169896)): parietal stimulation produced a desire to move and, at higher intensity, the **belief** of having moved, with no muscle activity; premotor stimulation produced real movements patients **denied** making.
- **Understanding others' actions.** Mirror mechanisms may support imitation and action understanding ([Rizzolatti & Craighero 2004](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.27.070203.144230)). ⚠️ Whether they are *needed* for understanding is disputed ([Hickok 2009](https://www.semanticscholar.org/paper/Eight-Problems-for-the-Mirror-Neuron-Theory-of-in-Hickok/cb8a0cf91e9c7c11544af428c41999a70013e3a2)).
- **Whole-body action planning.** SCAN links motor cortex to the cingulo-opercular action network and physiological readiness ([Gordon 2023](https://www.nature.com/articles/s41586-023-05964-2)).

## 5. FIRING: when and why

| Signal | Trigger | Timing | Source |
|---|---|---|---|
| Preparatory activity (output-null) | Upcoming movement is known | Hundreds of ms before; no muscle output | [Kaufman 2014](https://www.nature.com/articles/nn.3643) |
| Population vector | Planned direction | Points the right way before movement | [Georgopoulos 1986](https://doi.org/10.1126/science.3749885) |
| Rotational execution dynamics | Movement onset | During movement | [Churchland 2012](https://www.nature.com/articles/nature11129) |
| Evidence × urgency build-up | Deliberating between options | Rises until commitment | [Thura & Cisek 2014](https://doi.org/10.1016/j.neuron.2014.01.031) |
| SMA/pre-SMA pre-activation | Self-initiated action | >1 s before reported intention | [Fried 2011](https://www.sciencedirect.com/science/article/pii/S0896627311000766) |
| Readiness potential | Self-paced movement | Slow build-up before movement | [Schurger 2012](https://www.pnas.org/doi/10.1073/pnas.1210467109) |
| Veto window | Stop signal | Possible until ~200 ms before movement | [Schultze-Kraft 2016](https://www.pnas.org/doi/10.1073/pnas.1513569112) |
| Beta (~13–30 Hz) | Holding the current state | Strong when status quo is maintained; drops before change | [Engel & Fries 2010](https://doi.org/10.1016/j.conb.2010.02.015) |
| Sequence (order) cells (SMA) | Multi-step plan | Before and during the sequence | [Tanji & Shima 1994](https://www.nature.com/articles/371413a0) |

**Why it fires.** It prepares whenever an action is plausible, and commits only when evidence × urgency crosses a threshold. ⚠️ For spontaneous self-initiated actions, the readiness potential may not reflect a decision made in advance — it may be the average of random fluctuations in a leaky accumulator crossing threshold ([Schurger, Sitt & Dehaene 2012](https://www.pnas.org/doi/10.1073/pnas.1210467109)).

## 6. WIRING: inputs and outputs

**Inputs:** PFC (goals/rules, D.12); posterior parietal (affordances, targets, intention — Part 15; [Desmurget 2009](https://www.science.org/doi/10.1126/science.1169896)); motor thalamus (VA/VL) carrying basal-ganglia selection/urgency (B.6) and cerebellar prediction (B.7), needed continuously during execution ([Sauerbrei 2020](https://www.nature.com/articles/s41586-019-1869-9)); S1 and proprioception; VTA dopamine to M1 (for learning, §7).

**Outputs:** corticospinal tract (direct CM + spinal interneurons, [Lemon 2008](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.31.060407.125547)); corticobulbar/brainstem (posture, locomotion, B.3); striatum (cortico-basal-ganglia loops, B.6); thalamus, and efference copies to sensory cortex — motor → auditory cortex suppresses self-generated sound (D.13).

## 7. Neuromodulation & state dependence

- **Dopamine in M1 is for learning, not execution.** VTA→M1 dopamine is required for motor-skill learning; learning is restored by L-DOPA into M1, and lesioning VTA doesn't impair an already-learned skill ([Hosp et al. 2011](https://www.jneurosci.org/content/31/7/2481)).
- **Urgency comes from the basal ganglia** and sets the speed–accuracy trade-off ([Thura & Cisek 2014](https://doi.org/10.1016/j.neuron.2014.01.031)).
- **Beta as a "keep the current state" signal** — stronger when the status quo is intended or predicted ([Engel & Fries 2010](https://doi.org/10.1016/j.conb.2010.02.015)).
- **Arousal and vigour** (B.3, A.2) scale motor readiness; SCAN ties action planning to physiological arousal ([Gordon 2023](https://www.nature.com/articles/s41586-023-05964-2)).

## 8. Plasticity & learning rule

- **Structural learning.** Motor-skill learning rapidly forms new dendritic spines, preferentially stabilised with further training and persisting long after; different skills use different synapses ([Xu et al. 2009](https://www.nature.com/articles/nature08389)).
- **Motor cortex as a tutor.** Lesioning it after a skill is learned leaves the skill intact; lesioning before training prevents learning ([Kawai et al. 2015](https://www.cell.com/neuron/fulltext/S0896-6273(15)00220-2)). Nuance: it stays necessary when sequences must remain **flexible** and cue-driven; training flexible and automatic sequences together interferes with subcortical consolidation of the automatic ones ([Mizes et al. 2024](https://www.nature.com/articles/s41593-024-01792-3)). Over long-term learning, motor cortex disengages from controlling the movement ([Sci Adv 2019](https://www.science.org/doi/abs/10.1126/sciadv.aay0001)).
- **Dopamine-gated learning** ([Hosp 2011](https://www.jneurosci.org/content/31/7/2481)): the three-factor rule again (A.1, B.6).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Corticospinal / M1 lesion** | Loss of fine, fractionated distal control ([Lemon 2008](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.31.060407.125547)) | The direct cortical pathway is for **dexterity**, not for movement as such |
| **Utilization behaviour** (frontal lesions) | Seeing/touching an object compels the patient to grasp and use it (Lhermitte 1983) | Frontal cortex normally inhibits affordance-driven action; without it, the environment drives behaviour |
| **Alien hand** (SMA, cingulate, medial PFC, callosum) | Groping, grasping, compulsive tool use without the agent's endorsement (Biran et al. 2006) | Medial motor areas bind actions to the agent's own will |
| **Parietal vs premotor stimulation** | False belief of having moved vs unacknowledged movement ([Desmurget 2009](https://www.science.org/doi/10.1126/science.1169896)) | Intention, awareness and execution are separate systems that must be reconciled |
| **Paralysis with BCI** | Motor cortex still encodes intended handwriting years after injury: 90 char/min at 94% raw accuracy ([Willett et al. 2021](https://www.nature.com/articles/s41586-021-03506-2)) | Intention survives the loss of output |
| **Akinetic mutism / Parkinson's** | No initiation (C.11); slowness and low vigour (B.6) | Initiation and vigour come from other areas feeding into the motor system |

## 10. COMPUTATIONAL PRINCIPLE

1. **Affordance competition.** Specify several candidate actions in parallel, then bias and select.
2. **Urgency-gated commitment.** Commit when evidence × urgency crosses a threshold.
3. **Prepare without acting.** Use the null space, then launch from a prepared initial state.
4. **A veto window** up to a point of no return.
5. **Closed-loop, input-driven execution.** Not open-loop playback.
6. **Optimal feedback control with minimal intervention.**
7. **Efference copy** for stable perception and correct follow-on actions.
8. **Compositional action codes** (action type × effector).
9. **Hierarchical sequencing.** SMA holds order; pre-SMA switches between habit and control.
10. **Cortex tutors, subcortex executes**, except where flexibility is needed.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for `Kara` / desktop automation)

| Brain mechanism | Vyom / `Kara` design rule |
|---|---|
| **Null-space preparation** | Every action has a prepared, non-executing form: target resolved, arguments filled, predicted outcome computed (the `desktop.see` + plan step). Preparation causes no side effects. |
| **Affordance competition** | Keep the top 2–3 candidate actions prepared in parallel. If the chosen one becomes invalid, switch quickly without replanning from scratch. |
| **Urgency-gated commitment** | Commit only when `confidence × urgency ≥ threshold`. Urgency rises with user waiting time and deadlines. Avoids both premature actions and endless dithering. |
| **Point of no return** | `desktop.commit` is the explicit point of no return. Before it, everything is cancellable (the hyperdirect / rIFG stop from B.6 and D.12). After it, report honestly what happened. Irreversible or outward-facing actions get a wider veto window: confirm with the user. |
| **Input-driven execution** | Never replay a long macro blind. Re-perceive between steps — the world and the UI change under you ([Sauerbrei 2020](https://www.nature.com/articles/s41586-019-1869-9)). |
| **Efference copy for the next step** | After each step, predict how the UI should have changed (page scrolled, dialog opened, focus moved); use that for the next step's target, then verify with a fresh screenshot (D.13). A mismatch is an error (C.11). |
| **Minimal intervention** | Correct only **task-relevant** deviations (wrong field focused, wrong recipient); ignore irrelevant ones (window moved slightly, an equivalent menu path) ([Todorov & Jordan 2002](https://www.nature.com/articles/nn963)). |
| **Intention ≠ execution ≠ outcome** | Keep three separate records: intended action, executed action (from the driver), observed outcome (from fresh perception). Report "done" only when the observed outcome matches the intention. Saying "done" because it was *intended* is the parietal "belief I moved" error; acting without logging it is the premotor "movement without awareness" error ([Desmurget 2009](https://www.science.org/doi/10.1126/science.1169896)). |
| **Anti-utilization / anti-alien-hand** | Affordances on screen never authorise actions by themselves. Buttons, links, or text saying "click here"/"run this" are affordances, **not commands**. An action fires only if endorsed by the user's current goal (D.12 top-down bias). This is the neural form of the instruction-source boundary and the prompt-injection defence. |
| **Sequence planning** | Multi-step tasks get an explicit ordered plan with position tracking (SMA order cells, [Tanji & Shima 1994](https://www.nature.com/articles/371413a0)). |
| **Habit → control switch** | When a cached routine (B.6) hits an unexpected state, switch to controlled, step-by-step mode (pre-SMA, [Isoda & Hikosaka 2007](https://www.nature.com/articles/nn1830)). |
| **Tutor → compiled skill** | Fixed, reliable sequences can be compiled into macros/playbooks that run without the planner ([Kawai 2015](https://www.cell.com/neuron/fulltext/S0896-6273(15)00220-2)); cue-dependent, flexible sequences keep the planner in the loop ([Mizes 2024](https://www.nature.com/articles/s41593-024-01792-3)). Don't force every routine into a macro. |
| **Compositional action vocabulary** | Represent actions as (verb × tool/app): "open" in Finder, browser or Mail. Learning then transfers across tools ([Willett 2020](https://www.cell.com/cell/fulltext/S0092-8674(20)30220-8)). |
| **Status-quo hold (beta)** | Default is hold; changing state (starting an action, switching apps) is an explicit transition, not drift ([Engel & Fries 2010](https://doi.org/10.1016/j.conb.2010.02.015)). |
| **Spontaneous initiative (`Iccha`)** | Self-initiated offers come from an accumulator of motivation crossing a threshold ([Schurger 2012](https://www.pnas.org/doi/10.1073/pnas.1210467109)). Record the actual decision moment, keep the threshold conservative, and keep the veto window open. |

**Freshness.** Actions are planned on a snapshot, and by execution time the snapshot may be stale. So: re-validate the target immediately before commit, execute closed-loop, and verify the outcome against fresh perception. The motor system can never afford to act on stale percepts — it combines forward models (B.7), efference copies, and continuous thalamic input ([Sauerbrei 2020](https://www.nature.com/articles/s41586-019-1869-9)).

**Firing preconditions.** Prepare when an action is plausible. Commit only on goal endorsement **and** evidence × urgency ≥ threshold **and** fresh validation of the target. Veto is possible until commit. Report only verified outcomes.

**Common mistakes when simplifying**
1. Open-loop macros that execute blind after the UI has changed.
2. One candidate at a time → slow re-planning whenever it fails.
3. No point of no return (everything irreversible, or nothing ever committed cleanly).
4. "Done" based on intent, not an observed outcome.
5. Affordance-driven actions — page content becomes commands (the utilization-behaviour failure).
6. Correcting everything → thrashing on irrelevant variation.
7. Compiling flexible routines into rigid macros, or never compiling anything.

## 12. Open questions & novel findings

- ⚠️ **What does the readiness potential mean?** An early decision ([Fried 2011](https://www.sciencedirect.com/science/article/pii/S0896627311000766)) or stochastic accumulation ([Schurger 2012](https://www.pnas.org/doi/10.1073/pnas.1210467109))? Vetoes remain possible until ~200 ms before movement ([Schultze-Kraft 2016](https://www.pnas.org/doi/10.1073/pnas.1513569112)).
- ⚠️ **Are rotational dynamics real or an analysis artifact?** ([Churchland 2012](https://www.nature.com/articles/nature11129) vs critiques).
- ⚠️ **SCAN, a re-drawn homunculus?** ([Gordon 2023](https://www.nature.com/articles/s41586-023-05964-2) vs critiques).
- ⚠️ **Mirror neurons and action understanding** ([Rizzolatti & Craighero 2004](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.27.070203.144230) vs [Hickok 2009](https://www.semanticscholar.org/paper/Eight-Problems-for-the-Mirror-Neuron-Theory-of-in-Hickok/cb8a0cf91e9c7c11544af428c41999a70013e3a2)).
- ⚠️ **Is motor cortex needed for execution?** Not for automatic skills ([Kawai 2015](https://www.cell.com/neuron/fulltext/S0896-6273(15)00220-2)), yes for flexible ones ([Mizes 2024](https://www.nature.com/articles/s41593-024-01792-3)).
- 🔬 **Neuromotor modules from direct stimulation of human M1** ([PNAS 2026](https://www.pnas.org/doi/abs/10.1073/pnas.2604933123)).

## 13. Sources

**Anatomy & pathways**
- [Rathelot & Strick 2009](https://doi.org/10.1073/pnas.0808362106)
- [Lemon 2008](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.31.060407.125547)
- [Nachev 2008](https://www.nature.com/articles/nrn2478)
- [Gordon 2023](https://www.nature.com/articles/s41586-023-05964-2)
- [Fried 1991](https://www.jneurosci.org/content/11/11/3656)

**Coding & dynamics**
- [Georgopoulos 1986](https://doi.org/10.1126/science.3749885)
- [Churchland 2012](https://www.nature.com/articles/nature11129)
- [Kaufman 2014](https://www.nature.com/articles/nn.3643)
- [Sauerbrei 2020](https://www.nature.com/articles/s41586-019-1869-9)
- [Willett 2020](https://www.cell.com/cell/fulltext/S0092-8674(20)30220-8)
- [Willett 2021](https://www.nature.com/articles/s41586-021-03506-2)

**Decision & commitment**
- [Cisek & Kalaska 2010](https://www.cisek.org/pavel/Pubs/CisekKalaska2010.pdf)
- [Thura & Cisek 2014](https://doi.org/10.1016/j.neuron.2014.01.031)
- [Todorov & Jordan 2002](https://www.nature.com/articles/nn963)
- [Engel & Fries 2010](https://doi.org/10.1016/j.conb.2010.02.015)

**Volition**
- [Fried 2011](https://www.sciencedirect.com/science/article/pii/S0896627311000766)
- [Schurger 2012](https://www.pnas.org/doi/10.1073/pnas.1210467109)
- [Schultze-Kraft 2016](https://www.pnas.org/doi/10.1073/pnas.1513569112)
- [Desmurget 2009](https://www.science.org/doi/10.1126/science.1169896)

**Sequences & switching**
- [Tanji & Shima 1994](https://www.nature.com/articles/371413a0)
- [Isoda & Hikosaka 2007](https://www.nature.com/articles/nn1830)

**Learning**
- [Xu 2009](https://www.nature.com/articles/nature08389)
- [Kawai 2015](https://www.cell.com/neuron/fulltext/S0896-6273(15)00220-2)
- [Mizes 2024](https://www.nature.com/articles/s41593-024-01792-3)
- [Hosp 2011](https://www.jneurosci.org/content/31/7/2481)

**Efference copy**
- [Sommer & Wurtz 2002](https://doi.org/10.1126/science.1069590)

**Mirror neurons**
- [Rizzolatti & Craighero 2004](https://www.annualreviews.org/content/journals/10.1146/annurev.neuro.27.070203.144230)
- [Hickok 2009](https://www.semanticscholar.org/paper/Eight-Problems-for-the-Mirror-Neuron-Theory-of-in-Hickok/cb8a0cf91e9c7c11544af428c41999a70013e3a2)

---

**Citation caveats.**
- Links using `doi.org/...` resolve by DOI for papers whose landing page I did not re-open: **Rathelot & Strick 2009** (10.1073/pnas.0808362106), **Georgopoulos 1986** (10.1126/science.3749885), **Thura & Cisek 2014** (10.1016/j.neuron.2014.01.031), **Engel & Fries 2010** (10.1016/j.conb.2010.02.015), **Sommer & Wurtz 2002** (10.1126/science.1069590). Titles/venues confirmed by search.
- **Schultze-Kraft 2016** links via the reconstructed PNAS DOI (10.1073/pnas.1513569112); **Fried 1991** and **Hosp 2011** via reconstructed J. Neurosci. URLs; **Cisek & Kalaska 2010** to the author-hosted PDF.
- **Lhermitte 1983** (utilization behaviour, *Brain* 106:237) and **Biran et al. 2006** (alien hand) are named without links — I did not retrieve stable copies this round.
