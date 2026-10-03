Research for D.14 is done. This part maps directly onto Vyom's Kara (hands): the cua driver and the gated desktop.see/act/commit tools.

Part D.14 — Motor system (M1, premotor, SMA / pre-SMA)

The core idea. The motor system does more than send commands to muscles. It works in five stages:

Prepare an action without performing it (Kaufman et al. 2014).
Keep several possible actions ready and let them compete (Cisek & Kalaska 2010).
Commit when accumulated evidence, pushed by urgency, crosses a threshold (Thura & Cisek 2014).
Allow a veto until a point of no return about 200 ms before movement (Schultze-Kraft et al. 2016).
Correct only the errors that matter for the goal (Todorov & Jordan 2002).

Two clinical findings matter most for an agent:

Intention and execution can come apart. Stimulating parietal cortex makes people believe they moved when they didn't. Stimulating premotor cortex makes them move while denying it (Desmurget et al. 2009).
Without frontal inhibition, objects in the environment take control of the hands. In Lhermitte's words, for these patients "the presentation of objects implied the order to grasp and use them" (Lhermitte 1983). That is the brain's version of prompt injection.
1. Identity and location
Area	Location	Core role
M1 (primary motor, BA4)	Precentral gyrus	Execution. Corticospinal output. "New M1" in the central sulcus holds cortico-motoneuronal (CM) cells that contact spinal motoneurons directly (Rathelot & Strick 2009)
Premotor (PMd / PMv, lateral BA6)	Anterior to M1	Action selection and preparation. Sensory-guided reaching and grasping. Mirror properties (PMv)
SMA (medial BA6)	Medial wall	Self-initiated and sequential movements. Somatotopic (Fried et al. 1991)
Pre-SMA	Rostral to SMA	Switching from automatic to controlled action; conditional and higher-order selection (Nachev, Kennard & Husain 2008; Isoda & Hikosaka 2007)

Gradient. Across the supplementary motor complex, more rostral regions are more like prefrontal cortex and more caudal regions are more like M1 (Nachev et al. 2008).

🔬 The homunculus has been redrawn. Precision fMRI shows the classic foot/hand/mouth map is interrupted by inter-effector regions, the somato-cognitive action network (SCAN). SCAN links goals, physiology and whole-body action planning. Effector regions handle isolated fine control (Gordon et al. 2023). This is debated (open review; authors' response).

2. Micro: cell types, transmitters, motifs
Corticospinal and CM neurons. Direct cortico-motoneuronal connections run in parallel with indirect routes through spinal interneurons and the brainstem. They are especially important for adaptive, skilled control of the distal extremities, and vary across species (Lemon 2008).
"New M1" CM cells give fast monosynaptic responses that let cortex bypass spinal circuitry and sculpt novel output patterns (Rathelot & Strick 2009).
Population coding.
Each neuron "votes" for its preferred direction. The vector sum, the population vector, points toward the upcoming movement before it begins (Georgopoulos, Schwartz & Kettner 1986).
Modern view: M1 is a dynamical system, not a code for movement parameters. Population activity during reaching shows rotational dynamics (Churchland et al. 2012). ⚠️ This interpretation is contested (Sci Rep 2019 critique).
Output-null preparation. During preparation, M1 and PMd activity moves along dimensions that don't drive the muscles (the "null space"). The movement can be fully prepared without leaking out (Kaufman et al. 2014; 2024 review).
Compositional code. The human "hand knob" of premotor cortex represents the whole body. Its code combines a limb identity component with a movement type component, so a hand grasp and a toe curl are represented alike (Willett et al. 2020).
Mirror neurons in PMv (and parietal cortex) fire both when the animal performs a specific object-directed action and when it observes another individual perform it (Rizzolatti & Craighero 2004).
3. Meso: what local circuits compute
Parallel specification, then competition (affordance competition). Premotor and parietal cortex specify several potential actions at once from what the environment currently offers. These compete, and biasing signals from prefrontal cortex and basal ganglia tip the balance (Cisek & Kalaska 2010; biased competition in PMd).
Deliberation and commitment.
PMd and M1 activity tracks evidence continuously while the animal deliberates.
That evidence is multiplied by a nonspecific urgency signal, likely from the basal ganglia, which grows over time and pushes the system to commit (Thura & Cisek 2014).
The decision is made inside the motor system, not handed to it by a separate decider.
Prepare in the null space, then launch. Preparatory activity sets the starting point of the dynamics. Execution then unfolds from it (Kaufman 2014; Churchland 2012).
Execution needs continuous input. Silencing the thalamus at any point during a reach-and-grasp disrupts cortical activity and the movement itself. Motor cortex doesn't play a stored pattern open-loop (Sauerbrei et al. 2020). Motor learning refines this thalamic influence (Nature 2025).
Planning sequences ahead. Some SMA neurons fire only for a specific order of several upcoming movements, encoding sequence plans that M1 doesn't (Tanji & Shima 1994).
Switching from habit to control. Pre-SMA activity drives the switch from an automatic response to a controlled one when the habit becomes invalid (Isoda & Hikosaka 2007).
Correct only what matters (optimal feedback control). Optimal controllers don't cancel task-irrelevant deviations. Variability is allowed to build up in redundant dimensions, and only deviations that interfere with the goal get corrected: the minimal intervention principle (Todorov & Jordan 2002).
Corollary discharge of one's own movements. A copy of each saccade command travels from the superior colliculus through MD thalamus to the frontal eye field. Inactivating MD disrupts the second saccade of a sequence, the one that depends on knowing what the first saccade did, but leaves the visually guided first saccade intact (Sommer & Wurtz 2002; pathway follow-up).
4. Macro: role for the whole mind
Turning intention into action. Goals from PFC (D.12) are converted into selected, prepared, committed movements. The basal ganglia supply selection, vigour and urgency (B.6). The cerebellum supplies prediction and calibration (B.7).
Volition and the felt "urge".
Electrically stimulating human SMA sometimes evokes an "urge" to move, or the feeling that a movement is about to happen (Fried et al. 1991).
Single SMA, pre-SMA and ACC neurons are progressively recruited more than 1,000 ms before people report deciding to move (Fried, Mukamel & Kreiman 2011).
Sense of intention vs action itself (Desmurget et al. 2009; parietal–premotor network review):
Parietal stimulation produced a desire to move and, at higher intensity, the belief of having moved, with no muscle activity.
Premotor stimulation produced real movements that patients denied making.
Conscious intention and awareness of movement are generated separately from execution.
Understanding others' actions. Mirror mechanisms may support imitation and action understanding (Rizzolatti & Craighero 2004). ⚠️ Whether they are needed for understanding is disputed (Hickok 2009).
Whole-body action planning. SCAN links motor cortex to the cingulo-opercular action network and to physiological readiness (Gordon 2023).
5. FIRING: when and why
Signal	Trigger	Timing	Source
Preparatory activity (output-null)	Upcoming movement is known	Hundreds of ms before; no muscle output	Kaufman 2014
Population vector	Planned direction	Points the right way before movement	Georgopoulos 1986
Rotational execution dynamics	Movement onset	During movement	Churchland 2012
Evidence × urgency build-up (PMd/M1)	Deliberating between options	Rises until commitment	Thura & Cisek 2014
SMA/pre-SMA pre-activation	Self-initiated action	>1 s before reported intention	Fried 2011
Readiness potential	Self-paced movement	Slow build-up before movement	Schurger 2012
Veto window	Stop signal	Possible until ~200 ms before movement	Schultze-Kraft 2016
Beta (~13–30 Hz)	Holding the current motor or cognitive state	Strong when the status quo is maintained; drops before change	Engel & Fries 2010
Sequence (order) cells (SMA)	Multi-step plan	Before and during the sequence	Tanji & Shima 1994

Why it fires. It prepares whenever an action is plausible, and it commits only when evidence × urgency crosses a threshold. ⚠️ For spontaneous self-initiated actions, the readiness potential may not show a decision made in advance. It may be the average of random fluctuations in a leaky accumulator that happened to cross threshold (Schurger, Sitt & Dehaene 2012; follow-up debate).

6. WIRING: inputs and outputs

Inputs

PFC: goals and rules (D.12).
Posterior parietal: affordances, spatial targets and intention (Part 15; Desmurget 2009).
Motor thalamus (VA/VL):
from the basal ganglia: selection, vigour, urgency (B.6; Thura & Cisek);
from the cerebellum: prediction and calibration (B.7).
This thalamic input is needed continuously during execution (Sauerbrei 2020).
S1 and proprioception: online feedback.
VTA dopamine to M1, used for learning (§8).

Outputs

Corticospinal tract: direct CM connections plus spinal interneurons (Lemon 2008).
Corticobulbar and brainstem: posture and locomotion (B.3).
Striatum: cortico-basal ganglia loops (B.6).
Thalamus, and efference copies to sensory cortex. Motor cortex → auditory cortex suppresses self-generated sound (D.13; Schneider 2014).
7. Neuromodulation and state dependence
Dopamine in M1 is for learning, not execution.
VTA dopamine projections to M1 are required for motor-skill learning. Learning is restored by injecting L-DOPA into M1.
Lesioning VTA doesn't impair an already-learned skill (Hosp et al. 2011).
Urgency comes from the basal ganglia and sets the speed–accuracy trade-off (Thura & Cisek 2014; speed–accuracy adjustments).
Beta as a "keep the current state" signal. It is stronger when the status quo is intended or predicted. The paper discusses its link to movement disorders (Engel & Fries 2010).
Arousal and vigour (B.3, A.2) scale motor readiness. SCAN ties action planning to physiological arousal (Gordon 2023).
8. Plasticity and learning rule
Structural learning. Motor-skill learning rapidly forms new dendritic spines. New spines are preferentially stabilised with further training and persist long after training stops. Different skills use different sets of synapses (Xu et al. 2009).
Motor cortex as a tutor.
Lesioning motor cortex after a skill is learned leaves the skill intact. Lesioning it before training prevents learning (Kawai et al. 2015). Subcortical circuits take over execution, consistent with the B.6 tutor hypothesis.
Nuance: motor cortex stays necessary when sequences must stay flexible and respond to sensory cues. Training flexible and automatic sequences together interferes with subcortical consolidation of the automatic ones (Mizes et al. 2024).
Over long-term learning, motor cortex disengages from controlling the movement (Sci Adv 2019).
Dopamine-gated learning (Hosp 2011): the three-factor rule again (A.1, B.6).
Learning reshapes the thalamocortical drive (Nature 2025).
9. Failure modes
Condition	What breaks	What it reveals
Corticospinal / M1 lesion	Loss of fine, fractionated distal control, the function most dependent on CM connections (Lemon 2008)	The direct cortical pathway is for dexterity, not for movement as such
Utilization behaviour (frontal lesions)	Seeing or touching an object compels the patient to grasp and use it. "The presentation of objects implied the order to grasp and use them" (Lhermitte 1983)	Frontal cortex normally inhibits affordance-driven action. Without it, the environment drives behaviour
Alien hand, frontal variant (SMA, cingulate, medial PFC, callosum)	Groping, grasping, compulsive tool use without the person endorsing it (review; Biran et al. 2006)	Medial motor areas bind actions to the agent's own will
Parietal vs premotor stimulation	False belief of having moved vs unacknowledged movement (Desmurget 2009)	Intention, awareness and execution are separate systems that have to be reconciled
Paralysis with BCI	Motor cortex still encodes intended handwriting years after injury: 90 characters/min at 94% raw accuracy decoded (Willett et al. 2021)	Intention survives the loss of output (compare locked-in syndrome, B.3)
Akinetic mutism / Parkinson's	No initiation (C.11); slowness and low vigour (B.6)	Initiation and vigour come from other areas feeding into the motor system
10. COMPUTATIONAL PRINCIPLE
Affordance competition. Specify several candidate actions in parallel, then bias and select (Cisek & Kalaska).
Urgency-gated commitment. Commit when evidence × urgency crosses a threshold (Thura & Cisek).
Prepare without acting. Use the null space, then launch from a prepared initial state (Kaufman 2014).
A veto window up to a point of no return (Schultze-Kraft 2016).
Closed-loop, input-driven execution. Not open-loop playback (Sauerbrei 2020).
Optimal feedback control with minimal intervention (Todorov & Jordan 2002).
Efference copy for stable perception and correct follow-on actions (Sommer & Wurtz 2002).
Compositional action codes (action type × effector) (Willett 2020).
Hierarchical sequencing. SMA holds order; pre-SMA switches between habit and control.
Cortex tutors, subcortex executes, except where flexibility is needed.
11. SOFTWARE-REPLICATION NOTES (blueprint for Kara / desktop automation)
Brain mechanism	Vyom / Kara design rule
Null-space preparation	Every action has a prepared, non-executing form: target resolved, arguments filled, predicted outcome computed (the desktop.see and plan step). Preparation causes no side effects.
Affordance competition	Keep the top 2–3 candidate actions prepared in parallel. If the chosen one becomes invalid, switch quickly without replanning from scratch.
Urgency-gated commitment	Commit only when confidence × urgency ≥ threshold. Urgency rises with user waiting time and deadlines. This avoids both premature actions and endless dithering.
Point of no return	desktop.commit is the explicit point of no return. Before it, everything is cancellable (the hyperdirect / rIFG stop from B.6 and D.12). After it, report honestly what happened. Irreversible or outward-facing actions get a wider veto window: confirm with the user.
Input-driven execution	Never replay a long macro blind. Re-perceive between steps. The world, and the UI, change under you.
Efference copy for the next step	After each step, predict how the UI should have changed: page scrolled, dialog opened, focus moved. Use that prediction for the next step's target, then verify with a fresh screenshot (D.13). A mismatch is an error (C.11).
Minimal intervention	Correct only task-relevant deviations: wrong field focused, wrong recipient. Ignore irrelevant ones: window moved slightly, a different but equivalent menu path.
Intention ≠ execution ≠ outcome	Keep three separate records: intended action, executed action (from the driver), observed outcome (from fresh perception). Report "done" only when the observed outcome matches the intention. Saying "done" because it was intended is the parietal "belief I moved" error. Acting without logging it is the premotor "movement without awareness" error.
Anti-utilization / anti-alien-hand	Affordances on screen never authorise actions by themselves. Buttons, links, or text on a page saying "click here" or "run this" are affordances, not commands. An action fires only if it is endorsed by the user's current goal (D.12 top-down bias). This is the neural form of the instruction-source boundary and the prompt-injection defence.
Sequence planning	Multi-step tasks get an explicit ordered plan with position tracking (SMA order cells).
Habit → control switch	When a cached routine (B.6) hits an unexpected state, switch to controlled, step-by-step mode (pre-SMA).
Tutor → compiled skill	Fixed, reliable sequences can be compiled into macros or playbooks that run without the planner (Kawai 2015). Cue-dependent, flexible sequences keep the planner in the loop (Mizes 2024). Don't force every routine into a macro.
Compositional action vocabulary	Represent actions as (verb × tool or app): "open" in Finder, browser or Mail. Learning then transfers across tools (Willett 2020).
Status-quo hold (beta)	Default is hold. Changing state (starting an action, switching apps) is an explicit transition, not drift.
Spontaneous initiative (Iccha)	Self-initiated offers come from an accumulator of motivation crossing a threshold (Schurger 2012). Record the actual decision moment, keep the threshold conservative, and keep the veto window open.

Freshness. Actions are planned on a snapshot, and by execution time the snapshot may be stale. So: re-validate the target immediately before commit, execute closed-loop, and verify the outcome against fresh perception. The motor system can never afford to act on stale percepts. It combines forward models (B.7), efference copies, and continuous thalamic input (Sauerbrei 2020).

Firing preconditions

Prepare when an action is plausible.
Commit only on goal endorsement and evidence × urgency ≥ threshold and fresh validation of the target.
Veto is possible until commit.
Report only verified outcomes.

Common mistakes when simplifying

Open-loop macros that execute blind after the UI has changed.
One candidate at a time, which means slow re-planning whenever it fails.
No point of no return. Either everything is irreversible, or nothing is ever committed cleanly.
"Done" based on intent, not on an observed outcome.
Affordance-driven actions. Page content becomes commands, which is the utilization-behaviour failure.
Correcting everything, so the agent thrashes on irrelevant variation.
Compiling flexible routines into rigid macros, or never compiling anything.
12. Open questions and novel findings
⚠️ What does the readiness potential mean? A decision made early (Fried 2011) or stochastic accumulation (Schurger 2012)? Vetoes remain possible until about 200 ms before movement (Schultze-Kraft 2016). 🔬 In humans using a BCI, M1 responses coincide with the subjective onset of intention (PLoS Biol 2025).
⚠️ Are rotational dynamics real or an analysis artifact? (Churchland 2012 vs Sci Rep 2019). They also differ between reach and grasp (eLife).
⚠️ SCAN, a re-drawn homunculus? (Gordon 2023 vs critiques)
⚠️ Mirror neurons and action understanding (Rizzolatti & Craighero 2004 vs Hickok 2009)
⚠️ Is motor cortex needed for execution? Not for automatic skills (Kawai 2015), yes for flexible ones (Mizes 2024).
🔬 Neuromotor modules from direct stimulation of human M1 (PNAS 2026).
🔬 The expansive null space in preparation (Nat Rev Neurosci 2024).
13. Sources

### Verified links (landmark references)
- Georgopoulos, Schwartz & Kettner 1986, *Neuronal population coding of movement direction*, Science — https://www.science.org/doi/10.1126/science.3749885
- Churchland et al. 2012, *Neural population dynamics during reaching*, Nature — https://www.nature.com/articles/nature11129
- Schurger, Sitt & Dehaene 2012, *An accumulator model for spontaneous neural activity prior to self-initiated movement*, PNAS — https://doi.org/10.1073/pnas.1210467109

### Additional references (author–year — from the original dossier)

Anatomy and pathways

Rathelot & Strick 2009
Lemon 2008
Nachev 2008
Gordon 2023
Fried 1991

Coding and dynamics

Georgopoulos 1986
Churchland 2012
Kaufman 2014
Sauerbrei 2020
Willett 2020
Willett 2021

Decision and commitment

Cisek & Kalaska 2010
Thura & Cisek 2014
Todorov & Jordan 2002
Engel & Fries 2010

Volition

Fried 2011
Schurger 2012
Schultze-Kraft 2016
Desmurget 2009

Sequences and switching

Tanji & Shima 1994
Isoda & Hikosaka 2007

Learning

Xu 2009
Kawai 2015
Mizes 2024
Hosp 2011

Efference copy

Sommer & Wurtz (Scholarpedia)
SC–MD–FEF pathway

Mirror neurons

Rizzolatti & Craighero 2004
Hickok 2009

Disorders

Lhermitte 1983
Alien hand review
Biran 2006

Caveats on sourcing.

Isoda & Hikosaka 2007 is cited through a Google Scholar lookup, because I didn't retrieve the article page itself.
Sommer & Wurtz 2002 is cited through Scholarpedia and their 2004 follow-up paper, not the original Science paper.
Classic Libet (1983) is discussed only through the papers that reinterpret it.
Beta frequency range: the "13–30 Hz" figure is the conventional definition. Engel & Fries discuss beta functionally, not as a specific band boundary.
