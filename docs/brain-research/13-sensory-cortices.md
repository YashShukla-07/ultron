Part D.13: Sensory cortices (visual ventral/dorsal, auditory, somatosensory, olfactory)

Core idea. Sensory cortex doesn't record the world. It infers the world. Five findings matter most for a software brain:

Every percept is already stale. Visual signals take roughly 70 ms to reach cortex, and object categorisation takes about 150 ms (Thorpe et al. 1996; Nijhawan 1994 delay estimate, via Hogendoorn's review). The brain compensates in one of two ways (debated):
extrapolating forward to the present (Nijhawan 1994);
waiting briefly and integrating before committing to a percept (Eagleman & Sejnowski 2000).
It signals change, not steady state. Repeated inputs are suppressed and deviant inputs amplified (Ulanovsky et al. 2003).
It reports prediction errors, including errors relative to what your own movement should have produced (Keller et al. 2012).
It cancels sensations you cause yourself, such as your own voice and footsteps (Schneider, Nelson & Mooney 2014).
It fuses sources weighted by their reliability (Ernst & Banks 2002).

Taken together, this is the brain's own Freshness Contract. It is the layer that Vyom's Jagat, Netra and Vaani should copy.

1. Identity and location
Modality	Primary area	Hierarchy and streams
Vision	V1 (occipital)	Ventral stream (V1 → V2 → V4 → IT): what, for perception. Dorsal stream (V1 → MT → posterior parietal): where/how, for action (Goodale & Milner 1992; Scholarpedia). In the macaque: about 35 areas wired as a distributed hierarchy with interleaved streams (Felleman & Van Essen 1991)
Audition	A1 (superior temporal)	Antero-ventral stream (what) and postero-dorsal stream (where, linking to premotor and parietal) (Rauschecker & Tian 2000)
Somatosensation	S1 (postcentral gyrus): a body map	→ S2, posterior parietal; ties to motor and insula (C.10)
Olfaction	Olfactory bulb → piriform cortex. Reaches cortex without a mandatory thalamic relay	Piriform cortex → OFC, amygdala, entorhinal cortex

Canonical cortex, with one exception. Vision, hearing and touch use topographic maps (retinotopic, tonotopic, somatotopic). Piriform cortex is the exception: neurons responding to an odour are scattered with no spatial order, and neighbours are as likely to respond to different odours as to the same one (Stettler & Axel 2009).

2. Micro: cells, transmitters, motifs
Feedforward and feedback use different channels.
Feedforward influence travels on theta (~4 Hz) and gamma (~60–80 Hz).
Feedback travels on beta (~14–18 Hz) (Bastos et al. 2015).
Bottom-up "here's what I see" and top-down "here's what I expect" are carried on separate frequency bands.
Prediction-error neurons. In predictive processing, a subset of neurons signals mismatch between predicted and actual input (Keller & Mrsic-Flogel 2018). Mouse V1 contains motor-related and visuomotor mismatch responses, and those responses depend on prior experience (Keller, Bonhoeffer & Hübener 2012).
Divisive normalization. A neuron's response is divided by the pooled activity of its neighbours. This canonical computation appears across vision, olfaction, attention and multisensory integration (Carandini & Heeger 2012).
PV interneurons implement corollary discharge. During movement, motor cortex drives auditory-cortex PV interneurons, which suppress excitatory neurons there (Schneider, Nelson & Mooney 2014).
Inhibitory maturation opens critical periods. Maturation of local GABA inhibition triggers critical-period plasticity. Manipulating tonic GABA alone is enough to start it (Hensch 2005).
3. Meso: what local circuits compute

1. Fast feedforward gist, then recurrent refinement.

A ~150 ms feedforward sweep gives rapid categorisation ("is there an animal?") (Thorpe 1996).
Recurrent processing then adds context and resolves ambiguity (Lamme & Roelfsema 2000).
For harder images, the object identity in IT cortex appears about 30 ms later. Recurrent networks, or much deeper networks, capture these late responses (Kar et al. 2019).
Performance-optimised deep networks predict V4 and IT responses (Yamins et al. 2014).

2. Deviance detection.

Stimulus-specific adaptation: A1 neurons respond more to a rare sound than to the same sound when it is common. This is a single-neuron correlate of mismatch negativity (Ulanovsky et al. 2003).

3. Prediction error relative to self-motion (Keller 2012).

4. Self-cancellation (corollary discharge).

Auditory cortex is suppressed before and during movement (Schneider 2014).
With experience, it learns to selectively suppress the specific sound that the animal's own movement produces (Schneider, Sundararajan & Mooney 2018).
In primate auditory cortex, neurons suppressed during vocalisation become more sensitive to errors in vocal feedback. Self-generated input is muted, but deviations from the expected self-input are flagged (Eliades & Wang 2008).

5. Optimal cue combination. Vision and touch are combined like a maximum-likelihood estimator: each cue is weighted by its reliability (inverse variance) (Ernst & Banks 2002).

6. Attentional selection.

In a two-speaker mixture, auditory cortex represents the attended speaker almost as if the other weren't there (Mesgarani & Chang 2012).
Normalization supplies the gain mechanism (Carandini & Heeger 2012).

7. Stability through serial dependence. Current perception is pulled toward recent input within a spatiotemporally tuned "continuity field". The system trades some change-sensitivity for stability (Fischer & Whitney 2014).

4. Macro: role for the whole mind
Perception vs action. The ventral stream supports conscious recognition. The dorsal stream guides action online and can work even when recognition fails (Goodale & Milner 1992).
Body ownership is multisensory inference. If a rubber hand is stroked in sync with your hidden real hand, you feel the touch on the rubber hand (Botvinick & Cohen 1998).
Sensory cortex encodes behaviour too. Over 10,000 V1 neurons carry a high-dimensional behavioural state signal. Visual responses are added along orthogonal dimensions rather than replacing it (Stringer et al. 2019). Locomotion increases V1 responses (Niell & Stryker 2010).
Perception is postdictive or predictive, never instantaneous (§5).
5. FIRING: when and why
Signal	Trigger	Timing	Source
Feedforward sweep	Stimulus onset	Roughly 70 ms (retina → cortex) to about 150 ms (categorisation)	Thorpe 1996; Lamme 2000
Recurrent refinement	Ambiguous or hard inputs	About 30 ms later than easy ones in IT	Kar 2019
Adaptation / SSA	Repetition	Responses fall; deviants rise	Ulanovsky 2003
Mismatch	Sensory feedback ≠ motor prediction	Immediate	Keller 2012
Corollary-discharge suppression	Before and during own movement or vocalisation	Precedes movement	Schneider 2014; Eliades & Wang 2008
Postdictive integration	Flash plus subsequent motion	Percept depends on events up to about 80 ms after the flash	Eagleman & Sejnowski 2000
Serial dependence	Similar input recently	Biased toward the past within the continuity field	Fischer & Whitney 2014
State gain	Locomotion, arousal	Ongoing	Niell & Stryker 2010; McGinley 2015 (B.3)

Why sensory cortex fires. It fires most for change, surprise and deviance. It fires less for repetition, for what was predicted, and for what the system itself caused.

6. WIRING: inputs and outputs

Inputs

First-order thalamus carries driver input (B.5). Olfaction bypasses this.
Higher cortical areas send feedback predictions over beta channels (Bastos 2015).
Motor cortex sends corollary discharge (Schneider 2014).
Neuromodulators set state and gain (A.2, B.3).

Outputs

Up the hierarchy: ventral stream to temporal cortex (Part 16), dorsal stream to parietal cortex (Part 15) (Felleman & Van Essen 1991).
Layer 5 output to higher-order thalamus and subcortical targets (B.5).
Layer 6 output back to thalamus.
Auditory "where" stream to premotor cortex (Rauschecker & Tian 2000).
Olfactory cortex to OFC, amygdala and entorhinal cortex.
7. Neuromodulation and state dependence
Arousal and locomotion raise sensory gain. Locomotion boosts V1 responses (Niell & Stryker 2010). Detection follows an inverted U with pupil-indexed arousal (McGinley 2015, B.3).
Ongoing behavioural state is a large, hidden part of "sensory" activity (Stringer 2019).
Attention acts as normalization gain (Carandini & Heeger 2012).
Sleep keeps input but weakens feedback. Responses remain, but cortical feedback processing is reduced (B.3; Hayat 2022).
8. Plasticity and learning rule
Critical periods. Experience shapes sensory maps within windows, and inhibition sets their timing (Hensch 2005). Thalamocortical LTP has its own critical period (B.5; Crair & Malenka 1995).
Learned prediction. Mismatch responses depend on prior visuomotor experience (Keller 2012). Auditory cortex learns which sounds to cancel (Schneider 2018).
Representational drift.
Piriform odour codes drift so far that a classifier trained on day 1 is near chance by day 32. Daily exposure slows the drift (Schoonover et al. 2021).
Compare hippocampal drift in C.8.
Reorganisation after deafferentation. ⚠️ Classic work linked phantom-limb pain to maladaptive cortical remapping. Makin et al. 2013 instead found phantom pain associated with a preserved former-hand representation (methods debate).
9. Failure modes
Condition	What breaks	What it reveals
Blindsight (V1 lesion)	Patient DB discriminated stimuli in his blind field "by guesswork" while denying seeing them (Weiskrantz et al. 1974; Scholarpedia)	Information can guide behaviour without conscious access. Detection and awareness are separable
Akinetopsia (bilateral MT/V5)	Patient L.M. couldn't perceive motion. The world appeared as a series of stills (Zihl, von Cramon & Mai 1983)	Motion, i.e. change over time, is computed as its own dedicated feature
Visual form agnosia (patient DF, ventral stream)	Can't recognise shapes but can grasp them accurately (Goodale & Milner 1992)	"What" and "how" are separate pipelines
Rubber hand illusion	Touch is felt on a fake hand (Botvinick & Cohen 1998)	Reliability-weighted fusion can be fooled by spurious consistency
Phantom limb	Sensation and pain from a missing limb (Makin 2013)	The cortical model persists without input. It isn't refreshed, which is a stale representation of the body
10. COMPUTATIONAL PRINCIPLE
Hierarchical inference. A fast feedforward pass, then recurrent refinement where the input is ambiguous.
Predictive coding. Send prediction errors upward and predictions downward, on distinct frequency channels.
Change and deviance detection. Adapt to repetition, amplify the rare.
Reafference cancellation. Subtract the predicted consequences of your own actions, and flag deviations from them.
Latency handling. Extrapolate to the present, or integrate over a short postdictive window, rather than treating delayed data as current.
Reliability-weighted fusion (maximum-likelihood cue combination).
Divisive normalization for gain control and attention.
Bounded temporal smoothing (serial dependence) for stability.
Parallel streams for perception ("what") and action ("how/where").
11. SOFTWARE-REPLICATION NOTES (blueprint for Jagat, Netra, Vaani)
Brain mechanism	Vyom design rule
Every percept carries latency	Each sensor reading is stored as (value, t_sensed, t_received, source, reliability). There are no bare values.
Extrapolate or postdict, never present stale data as now	For continuously changing quantities (battery %, CPU, download progress), extrapolate to "now" with the forward model (B.7) and label the result estimated. For discrete events, allow a short integration window before committing to a percept. Never serve t_sensed data as current.
Change detection (SSA)	Sensors should emit on change, not stream. Identical repeated readings are suppressed. A deviant reading (a sudden drop, a state flip such as charging → not charging) is amplified and gets salience (C.9/C.10).
Prediction-error coding	Pass upward only the difference from expectation (what Dwar's top-down expectation predicted). A routine reading that matches prediction stays quiet.
Reafference cancellation	Tag self-caused input. Vyom's own TTS audio is cancelled from STT. Windows and files Vyom opened, and CPU load from its own models, are labelled "self". Unlike plain muting, watch for deviations from the expected self-input (Vyom spoke but heard garbled output, so the audio device is failing), as the auditory cortex does (Eliades & Wang 2008; Schneider 2018).
Reliability-weighted fusion	When several sources report the same quantity (e.g. power state via pmset, IOKit and a UI scrape), weight them by reliability and freshness (Ernst & Banks 2002). When they disagree badly, treat that as a conflict (C.11) and re-sample. Don't pick one at random.
Bounded smoothing	Smoothing noisy, slowly varying signals toward recent values is allowed (Fischer & Whitney 2014). Never smooth across a detected change. "Charging" doesn't inherit stickiness from the last reading.
Fast gist, then refine	Run a fast cheap pass (small model or heuristic) for gist and triage. Escalate to a recurrent or heavier pass only for ambiguous inputs (Kar 2019). This pairs with the Powertrain tiers.
Attention as normalization	In multi-source input (several speakers, many notifications), amplify the attended stream and suppress the others (Mesgarani & Chang 2012). Gain comes from Dwar's goal bias.
Separate "what" and "how" pipelines	Netra identification (what is on screen) and action guidance (where to click) can run as separate fast paths, as in the cua driver vs the vision LLM.
Drift	Embedding and recognition models drift, so re-baseline periodically. A reading's meaning can change even if the raw value doesn't (Schoonover 2021).
Phantom-limb lesson	A model of a subsystem that no longer receives input (a disconnected device, a revoked permission) must decay and be marked as disconnected. Don't keep reporting it from memory.

The direct fix for the Jagat battery bug, from sensory cortex:

Readings are timestamped and event-driven: a change triggers an update.
The charging-state flip is a deviant event that cancels any smoothing.
A stale reading is either extrapolated (with uncertainty and an estimated label) or re-sampled.
Multiple sources are fused by reliability, and a disagreement between them triggers a re-sample.

Firing preconditions

Sensors fire on change, deviance or prediction error.
Self-caused changes are suppressed unless they deviate from what was expected.
Attended channels get gain; unattended ones stay quiet unless a deviant breaks through (B.5 burst path).

Common simplification mistakes

Poll-and-cache as the perception model, which produces stale "current" values.
Treating readings as instantaneous. No latency or age is recorded.
Streaming everything instead of signalling change or error.
No self/other tagging. Echo loops, and the system reacting to its own actions.
Equal-weight or first-wins fusion across sources.
Smoothing across state changes.
A single fixed-depth pass for every input, with no gist-then-refine.
Keeping models of disconnected inputs alive (the phantom-limb pattern).
12. Open questions and new findings
⚠️ Extrapolation vs postdiction vs differential latency for compensating neural delay: still unresolved after 25 years of flash-lag debate (Hogendoorn 2020 review; differential-latency rebuttal).
⚠️ Does serial dependence help perception or reflect a decision bias? (eLife 2025 review; Nature Rev Psych 2024 on continuity fields)
⚠️ How many odours can humans discriminate? The "trillion" claim (Bushdid 2014) was shown to be an artifact of the estimation method (Gerkin & Castro 2015).
⚠️ Phantom pain: remapping vs preserved representation (Makin 2013).
🔬 Sensory cortex as a sensory–motor engine (A sensory–motor theory of the neocortex, Nat Neurosci 2024). Much of "sensory" activity is behavioural (Stringer 2019).
🔬 Layer-specific prediction-error signals in human cortex (Curr Biol 2024).
🔬 Corollary discharge in human speech (PNAS 2024), directly relevant to Vyom's own voice.
13. Sources

### Verified links (landmark references)
- Felleman & Van Essen 1991, *Distributed hierarchical processing in the primate cerebral cortex*, Cereb Cortex — https://doi.org/10.1093/cercor/1.1.1-a
- Goodale & Milner 1992, *Separate visual pathways for perception and action* (two streams), Trends Neurosci — https://doi.org/10.1016/0166-2236(92)90344-8
- Yamins et al. 2014, *Performance-optimized hierarchical models predict neural responses in higher visual cortex*, PNAS — https://www.pnas.org/doi/10.1073/pnas.1403112111

### Additional references (author–year — from the original dossier)

Hierarchy and streams

Felleman & Van Essen 1991
Goodale & Milner 1992
Rauschecker & Tian (maps & streams)
Bastos 2015
Yamins 2014
Kar 2019
Lamme & Roelfsema 2000
Thorpe 1996

Prediction and self-cancellation

Keller & Mrsic-Flogel 2018
Keller 2012
Schneider 2014
Schneider 2018
Eliades & Wang 2008
Ulanovsky 2003

Time and stability

Nijhawan / flash-lag review
Eagleman & Sejnowski 2000
Fischer & Whitney 2014

Gain and integration

Carandini & Heeger 2012
Mesgarani & Chang 2012
Ernst & Banks 2002
Botvinick & Cohen 1998
Niell & Stryker 2010
Stringer 2019

Olfaction

Stettler & Axel 2009
Schoonover 2021
Gerkin & Castro 2015

Plasticity and disorders

Hensch 2005
Makin 2013
Weiskrantz 1974
Zihl 1983

Caveats on sourcing.

The ~70 ms retina-to-cortex figure comes via the flash-lag review's summary of Nijhawan, not the original 1994 paper.
Rauschecker & Tian 2000 is cited through Rauschecker & Scott's maps-and-streams review.
Somatosensory homunculus details, barrel cortex and Hubel & Wiesel are treated as textbook background. I didn't add separate citations for them this round.
