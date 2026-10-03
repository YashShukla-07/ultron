# Part 15 · D.15: Parietal cortex (attention, spatial integration, TPJ / theory of mind)

> Brain-research study for Vyom's brain redevelopment. This is Part 15 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for Vyom's **attention and priority layer** — `Dhyaan` — for its **spatial/reference-frame handling** (where things are, in whose coordinates), and for the one faculty almost every AI brain skips: a **separate model of the other mind** (the user's beliefs and intentions), which the brain builds at the temporo-parietal junction.

**The core idea.** Parietal cortex is where the brain turns *sensing* into *where-to-act* and *whose-frame-is-this*. Five findings matter most for a software brain:

- **Attention is a single priority map, read by many consumers.** Area LIP holds a map of space weighted by salience *and* behavioural relevance; its peak is read out by both covert attention and the eye-movement system ([Bisley & Goldberg 2003/2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf); [Gottlieb, Kusunoki & Goldberg 1998](https://www.nature.com/articles/35135)).
- **There are two attention systems, not one.** A dorsal (IPS/FEF) system applies top-down goals; a right-lateralised ventral (TPJ/VFC) system is a **circuit-breaker** that reorients to salient, unexpected-but-relevant events ([Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755)).
- **Space is represented in many frames at once**, tied together by *gain fields* — basis functions that let one frame be read out in another ([Zipser & Andersen 1988](https://www.nature.com/articles/331679a0); [Colby & Goldberg 1999](https://www.allpsych.uni-giessen.de/rauisch06/readings/colby.goldberg.ARN.1999.pdf)).
- **Locations are remapped before they go stale.** Parietal neurons update a remembered location *around the time of* an eye movement, so the world stays stable across self-motion ([Duhamel, Colby & Goldberg 1992](https://www.science.org/doi/10.1126/science.1553535)).
- **The same patch of cortex (right TPJ) that reorients attention also reasons about other minds** ([Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)) — a self/other boundary Vyom must build explicitly.

---

## 1. Identity & location

| Region | Location | Core role |
|---|---|---|
| **Superior parietal lobule (SPL)** | Dorsomedial PPC, behind S1 | Top-down spatial attention, sensorimotor integration, part of the dorsal attention network |
| **Intraparietal sulcus (IPS)** + subregions | Fissure between SPL/IPL | **LIP** (priority/saccade map), **VIP** (head/face-centred, multisensory), **MIP/PRR** (reach planning), **AIP** (grasp) |
| **Inferior parietal lobule (IPL)**: supramarginal (SMG) + angular gyrus (AG) | Ventral PPC | Right SMG/TPJ = reorienting; left AG = number, language, DMN node |
| **Temporo-parietal junction (TPJ)** | IPL meets posterior STS; right-lateralised | Reorienting (ventral attention) **and** theory of mind |

The postcentral gyrus (S1) is covered in [Part 13](13-sensory-cortices.md); this part is the *association* parietal cortex behind it. PPC sits at the top of the **dorsal ("where/how") visual stream** ([Goodale & Milner 1992](https://www.sciencedirect.com/science/article/abs/pii/0166223692903448); D.13 §1).

## 2. Micro: cells, transmitters, motifs

- **Gain-field neurons.** A parietal neuron's retinotopic response is multiplicatively scaled by eye- and head-position signals. A network trained on the head-centred transform spontaneously reproduces exactly this gain modulation ([Zipser & Andersen 1988](https://www.nature.com/articles/331679a0)); such responses are **basis functions** from which any reference frame can be read out ([Pouget & Sejnowski 1997](https://papers.cnl.salk.edu/PDFs/Spatial%20Transformations%20in%20the%20Parietal%20Cortex%20Using%20Basis%20Functions%201997-3669.pdf)).
- **Priority-map neurons (LIP).** Strong visual response to an abrupt or behaviourally significant stimulus in the receptive field; little response to the same stimulus when it is irrelevant ([Gottlieb et al. 1998](https://www.nature.com/articles/35135)).
- **Evidence-accumulator neurons (LIP).** In a motion-decision task, LIP firing ramps up in proportion to accumulated sensory evidence and reaches a threshold at the decision ([Roitman & Shadlen 2002](https://www.jneurosci.org/content/22/21/9475)).
- **Number/magnitude neurons.** Parietal neurons tuned to numerosity and other analog magnitudes underlie an abstract "mental number line" ([Nieder & Dehaene 2009](https://www.nature.com/articles/nrn2334)).
- **Cholinergic gain.** Acetylcholine sharpens attentional selection and suppresses distractors across parietal and visual cortex (A.2; [Colby & Goldberg 1999](https://www.allpsych.uni-giessen.de/rauisch06/readings/colby.goldberg.ARN.1999.pdf)).

## 3. Meso: what local circuits compute

1. **Priority map.** LIP combines **bottom-up salience** (abrupt onsets, contrast) with **top-down relevance** (task goals, value) into one topographic map; the peak selects the next locus of attention *and* the next saccade ([Bisley & Goldberg 2003/2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)). Irrelevant salient items are actively suppressed ([Gottlieb 1998](https://www.nature.com/articles/35135)).
2. **Coordinate transformation.** Gain fields let PPC convert eye-centred visual input into head-, body- and hand-centred frames for action, without ever committing to a single master frame ([Zipser & Andersen 1988](https://www.nature.com/articles/331679a0); [Pouget & Sejnowski 1997](https://papers.cnl.salk.edu/PDFs/Spatial%20Transformations%20in%20the%20Parietal%20Cortex%20Using%20Basis%20Functions%201997-3669.pdf)).
3. **Predictive remapping.** Before each saccade, the representation of a remembered target shifts to its *future* retinal location, so space is stabilised across self-generated motion ([Duhamel, Colby & Goldberg 1992](https://www.science.org/doi/10.1126/science.1553535)).
4. **Intention maps.** PRR is active while a reach is *planned*, not while a saccade is planned — parietal activity encodes *what the animal intends to do*, held through a delay ([Snyder, Batista & Andersen 1997](https://www.nature.com/articles/386167a0)).
5. **Evidence accumulation to a bound** ([Roitman & Shadlen 2002](https://www.jneurosci.org/content/22/21/9475)).
6. **Abstract magnitude** (number, size, time) on a common parietal metric ([Nieder & Dehaene 2009](https://www.nature.com/articles/nrn2334)).

## 4. Macro: role for the whole mind

- **Two attention systems** ([Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755); [Vossel, Geng & Fink 2014](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4107817/)): a bilateral **dorsal** network (IPS + frontal eye fields) that holds goals and voluntarily orients attention; a right-lateralised **ventral** network (TPJ + ventral frontal cortex) that detects behaviourally relevant, unexpected events and acts as a **"circuit-breaker"** interrupting the dorsal set. Neither works alone; their interaction gives flexible control.
- **Theory of mind at the TPJ.** The right TPJ responds selectively when a person reasons about the *contents of another mind* (beliefs, intentions), far more than for matched non-mental facts ([Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)). Whether the reorienting-TPJ and the ToM-TPJ are one region or neighbours is debated (§12).
- **Agency and intention awareness.** Direct electrical stimulation of human parietal cortex produces a *conscious urge to move* and, at higher intensity, a false belief that one has moved — while premotor stimulation produces real movement the patient denies making. Conscious intention arises from parietal activity *before* execution ([Desmurget et al. 2009](https://www.science.org/doi/10.1126/science.1169896)).
- **DMN membership.** The angular gyrus is also a hub of the Default Mode Network (E.18), linking parietal cortex to memory, self and prospection.

## 5. FIRING: when and why

| Signal | Trigger | Timing | Source |
|---|---|---|---|
| Exogenous capture | Abrupt, salient onset | Fast, transient; large reorienting cost if attention was elsewhere | [Posner 1980](http://www2.psychology.uiowa.edu/faculty/hollingworth/prosem/SCAN_Posner_1980.pdf) |
| Endogenous orienting | Goal/cue about where to attend | Slower, sustained (dorsal network) | [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755) |
| Circuit-breaker reorienting | Salient event that is **also task-relevant/unexpected** | Phasic (ventral TPJ, right) | [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755); [Vossel 2014](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4107817/) |
| Predictive remapping | Impending eye movement | *Before/around* saccade onset | [Duhamel 1992](https://www.science.org/doi/10.1126/science.1553535) |
| Intention/plan delay activity | Movement goal set, awaiting go | Held through the delay | [Snyder 1997](https://www.nature.com/articles/386167a0) |
| Evidence ramp | Accumulating noisy evidence | Rises to a fixed bound = decision | [Roitman & Shadlen 2002](https://www.jneurosci.org/content/22/21/9475) |
| ToM response | Reasoning about another's mental state | Sustained during the inference | [Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8) |

**Why parietal cortex fires.** For *where* something relevant is, for *what to do about it*, when a stored location must be *updated for self-motion*, and when the world contains *another agent with a mind*. It is quiet for salient-but-irrelevant items — salience alone is not enough ([Gottlieb 1998](https://www.nature.com/articles/35135)).

## 6. WIRING: inputs and outputs

**Inputs:** the dorsal visual stream (MT/V3 → IPS; D.13); eye-, head- and hand-position signals for gain fields; corollary discharge enabling remapping (B.7, D.14); top-down goals from the frontal eye fields and dlPFC (D.12); pulvinar and other thalamic nuclei (B.5); for the ventral network, a strong link to the locus-coeruleus noradrenergic system (A.2, B.3; [Corbetta, Patel & Shulman 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/)).

**Outputs:** to the frontal eye fields and premotor/motor cortex for gaze, reach and grasp (D.14); back to PFC for goal maintenance (D.12); to MTL for spatial memory (C.8); to the superior colliculus for saccades (B.3). TPJ is coupled to posterior STS, medial PFC and the DMN for mentalising (E.18).

## 7. Neuromodulation & state dependence

- **Acetylcholine** raises the gain on attended inputs and narrows the spotlight, reducing distractor interference (A.2).
- **Noradrenaline (LC-NE)** drives the ventral reorienting network; phasic LC bursts to salient targets are the neuromodulatory basis of the circuit-breaker ([Corbetta et al. 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/)). Tonic NE sets the breadth of attention (explore vs exploit; B.3).
- **Arousal** sets overall orienting capacity; under low arousal the priority map blurs and reorienting slows (B.3).

## 8. Plasticity & learning rule

- **Value-driven attention.** Stimuli previously paired with reward automatically capture attention afterward — the priority map *learns* what to weight ([Anderson, Laurent & Yantis 2011](https://www.pnas.org/doi/10.1073/pnas.1104047108)). This is the attentional read-out of basal-ganglia/dopamine value learning (B.6, Part 20).
- **Perceptual learning** sharpens parietal spatial tuning with practice.
- **Neglect recovery** depends on rebalancing the two hemispheres' attention networks; prism adaptation and the intact left-ventral network support partial recovery ([Corbetta et al. 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/)).

## 9. Failure modes

| Condition | Lesion | What breaks | What it reveals |
|---|---|---|---|
| **Hemispatial neglect** | Right IPL/TPJ (ventral network) | Ignores the left side of space — and of *imagined* scenes: patients describe only the right side of a remembered Milan piazza, then only the other right side when they mentally turn around ([Bisiach & Luzzatti 1978](https://www.semanticscholar.org/paper/Unilateral-Neglect-of-Representational-Space-Bisiach-Luzzatti/30be31aea2b450b12cc0be6b48f3975f48df9aef)) | Attention operates on an internal spatial representation, not just the retina; a biased priority map silently drops a region and the patient is unaware |
| **Extinction** | Right parietal | Detects a single stimulus either side, but misses the left one when both appear together | Attention is a limited resource allocated competitively |
| **Bálint's syndrome** | Bilateral parietal-occipital | Simultanagnosia (one object at a time), optic ataxia (misreaching under vision), ocular apraxia (can't voluntarily shift gaze) ([Rizzo & Vecera review](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC3945799/)) | Spatial attention and visuomotor binding are parietal; without them, vision fragments |
| **Optic ataxia** | SPL/IPS | Accurate recognition but inaccurate visually-guided reach ([Andersen et al. 2014](https://www.sciencedirect.com/science/article/pii/S0896627314001561)) | The "how" pathway's online guidance is separable from the "what" pathway |
| **Gerstmann syndrome** | Left angular gyrus | Acalculia, agraphia, finger agnosia, left-right confusion | Number, body-map and spatial code share left parietal substrate |
| **ToM deficits** | Right TPJ disruption | Impaired belief attribution ([Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)) | Modelling another mind is a dedicated computation, not general reasoning |

## 10. COMPUTATIONAL PRINCIPLE

1. **One priority map, many consumers.** Fuse bottom-up salience and top-down relevance into a single spatial weighting; let attention *and* action read the same peak.
2. **Relevance gates salience.** Salient-but-irrelevant input is suppressed; priority ≠ raw signal strength.
3. **Reference frames via basis functions.** Keep representations in multiple frames at once and transform between them on demand, rather than committing to one absolute frame.
4. **Predictive remapping.** Update stored locations *for your own motion before the input arrives*, so the world stays stable.
5. **Two-system attention with a circuit-breaker.** A goal-driven system that stays on task, plus a right-lateralised interrupt that fires only for events that are salient **and** relevant/unexpected.
6. **Accumulate to a bound** for decisions; **analog magnitude** for number/size/time.
7. **A separate model of the other mind** (TPJ), held apart from the self model.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for `Dhyaan`, spatial handling, and a user-model)

| Brain mechanism | Vyom design rule |
|---|---|
| **One priority map** | `Dhyaan` maintains a single ranked salience field over candidate foci (notifications, files, UI elements, open questions, goals). One score per item = `bottom_up_salience × top_down_relevance`. The same ranking feeds *both* what Vyom attends to and what `Kara` acts on next — don't keep two competing attention scores. |
| **Relevance gates salience** | A loud event (a toast, a chime, a new message) does **not** win attention on salience alone; it must also be relevant to an active goal or be a genuine deviant ([Gottlieb 1998](https://www.nature.com/articles/35135)). This is the fix for being hijacked by every notification. |
| **Circuit-breaker, not open interrupt** | Model the ventral network: a *right-lateralised* interrupt that breaks the current focus **only** for salient-AND-relevant/unexpected events ([Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755)). Everything else is queued, not interrupted. Pair with the thalamic gate `Dwar` (B.5) and alarm-bypass (B.3). |
| **Reference frames + transform, not absolute coords** | Store spatial references as `(frame, value, transform)` — e.g. a UI target as *element identity in the app's own frame* plus a transform to screen pixels — never as bare absolute pixels ([Zipser & Andersen 1988](https://www.nature.com/articles/331679a0)). cua element handles vs raw coordinates are exactly this split. |
| **Predictive remapping** | When Vyom's own viewport changes (a scroll, a window switch, a new turn, a resized pane), **remap** stored locations to the new frame using the known self-motion, rather than re-perceiving from scratch ([Duhamel 1992](https://www.science.org/doi/10.1126/science.1553535)). A cached click target survives a scroll if its frame is updated. |
| **Intention held through a delay** | A planned action (the next `Kara` step) is represented as an *intention in the plan's frame* and held until the "go", separate from its execution ([Snyder 1997](https://www.nature.com/articles/386167a0)). |
| **Accumulate to a bound** | For ambiguous decisions (is this the right element? is the task done?), accumulate evidence to a confidence threshold before committing ([Roitman & Shadlen 2002](https://www.jneurosci.org/content/22/21/9475)) — ties to `Nirnay`/`Samiksha` (C.11). |
| **A dedicated user-model (TPJ)** | Keep an explicit, *separate* model of the **user's** mental state — what they currently believe, know, want, and have/haven't been told — distinct from Vyom's own knowledge ([Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)). This is where `PeopleTool`/`Sampark` belong. The self/other boundary must be a first-class type, not an implicit blur. |
| **Value-trained priority** | The priority weighting *learns* from reward/feedback ([Anderson 2011](https://www.pnas.org/doi/10.1073/pnas.1104047108)): foci that previously led to a good outcome (a tool the user liked, a file they kept returning to) gain standing attention weight. Ties to B.6/Playbook/PlanCache. |

**The neglect lesson for Vyom.** A priority map with a systematically biased or damaged weighting *silently drops a whole region of the input space — and the system is not aware it is blind there* ([Bisiach & Luzzatti 1978](https://www.semanticscholar.org/paper/Unilateral-Neglect-of-Representational-Space-Bisiach-Luzzatti/30be31aea2b450b12cc0be6b48f3975f48df9aef)). `Dhyaan` must be auditable: log *what was in the candidate set but never attended*, and periodically sweep the unattended tail, so a persistent blind spot (one notification source always ranked to zero, one screen region never read) is detectable rather than invisible.

**Firing preconditions.** Attend on salience **gated by** relevance; reorient (break focus) only for salient-and-relevant-and-unexpected; remap stored locations on self-motion before re-perceiving; hold intentions through the delay; spin up the user-model whenever another agent's behaviour is in play.

**Common simplification mistakes**
1. Attention = "most recent / loudest event" (salience without relevance gating) → notification hijack.
2. Storing positions as absolute coordinates with no frame or transform → everything breaks on scroll/resize/re-layout.
3. Re-perceiving the whole scene after any self-motion instead of remapping.
4. A single global interrupt instead of a relevance-filtered circuit-breaker.
5. No separate user-model — conflating "what Vyom knows" with "what the user knows" (telling them what they already said, or assuming they can see what only Vyom sees).
6. A static priority weighting that never learns from outcomes.
7. No audit of the unattended set → silent, unnoticed blind spots (the neglect failure).

## 12. Open questions & novel findings

- ⚠️ **Is the reorienting-TPJ the same region as the theory-of-mind TPJ?** Overlapping but possibly dissociable sub-regions; the relationship is unresolved ([Corbetta et al. 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/); [Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)).
- ⚠️ **Does parietal cortex *generate* conscious intention or merely represent it?** The Desmurget stimulation result is striking but its interpretation is contested ([Desmurget et al. 2009](https://www.science.org/doi/10.1126/science.1169896); and the published Comment/Response).
- ⚠️ **Priority map vs separate attention and intention maps** in LIP — one map read by many, or distinct dorsal/ventral LIP functions ([Bisley & Goldberg 2010](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)).
- 🔬 **Shared magnitude code** (number, space, time) on a common parietal metric, and its relation to the mental number line ([Nieder & Dehaene 2009](https://www.nature.com/articles/nrn2334)).
- 🔬 **Angular gyrus as a cross-modal convergence hub** bridging attention, memory, number and the DMN (E.18).

## 13. Sources

**Attention systems & priority**
- [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755)
- [Vossel, Geng & Fink 2014](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4107817/)
- [Corbetta, Patel & Shulman 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/)
- [Gottlieb, Kusunoki & Goldberg 1998](https://www.nature.com/articles/35135)
- [Bisley & Goldberg 2010 (review)](https://www.allpsych.uni-giessen.de/rauisch16/readings/Bisley_Goldberg.2010.pdf)
- [Posner 1980](http://www2.psychology.uiowa.edu/faculty/hollingworth/prosem/SCAN_Posner_1980.pdf)
- [Colby & Goldberg 1999](https://www.allpsych.uni-giessen.de/rauisch06/readings/colby.goldberg.ARN.1999.pdf)

**Space, reference frames & action**
- [Zipser & Andersen 1988](https://www.nature.com/articles/331679a0)
- [Pouget & Sejnowski 1997 (basis functions)](https://papers.cnl.salk.edu/PDFs/Spatial%20Transformations%20in%20the%20Parietal%20Cortex%20Using%20Basis%20Functions%201997-3669.pdf)
- [Duhamel, Colby & Goldberg 1992 (remapping)](https://www.science.org/doi/10.1126/science.1553535)
- [Snyder, Batista & Andersen 1997 (intention/PRR)](https://www.nature.com/articles/386167a0)
- [Roitman & Shadlen 2002 (evidence accumulation)](https://www.jneurosci.org/content/22/21/9475)
- [Nieder & Dehaene 2009 (number)](https://www.nature.com/articles/nrn2334)
- [Desmurget et al. 2009 (intention/awareness)](https://www.science.org/doi/10.1126/science.1169896)

**Theory of mind**
- [Saxe & Kanwisher 2003](https://www.semanticscholar.org/paper/People-thinking-about-thinking-people-The-role-of-Saxe-Kanwisher/8b175fab5d56791fcb017c149350a66f1a36e7b8)

**Plasticity**
- [Anderson, Laurent & Yantis 2011 (value-driven attention)](https://www.pnas.org/doi/10.1073/pnas.1104047108)

**Failure modes**
- [Bisiach & Luzzatti 1978 (representational neglect)](https://www.semanticscholar.org/paper/Unilateral-Neglect-of-Representational-Space-Bisiach-Luzzatti/30be31aea2b450b12cc0be6b48f3975f48df9aef)
- [Rizzo & Vecera / Bálint review](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC3945799/)
- [Andersen et al. 2014 (optic ataxia → PRR)](https://www.sciencedirect.com/science/article/pii/S0896627314001561)

---

**Citation caveats.**
- **Bisley & Goldberg** is cited from the 2010 *Annual Review of Neuroscience* review ("Attention, intention, and priority in the parietal lobe"), which consolidates the 2003 *Science* priority-map findings; the linked PDF is a hosted course copy.
- **Bisiach & Luzzatti 1978** (*Cortex* 14:129–133) and **Saxe & Kanwisher 2003** (*NeuroImage*) link to Semantic Scholar entries; the original journals are paywalled.
- **Posner 1980** and **Colby & Goldberg 1999** link to hosted course-reading PDFs of the published papers (*QJEP* 32:3–25; *Annu. Rev. Neurosci.* 22:319–349).
- **Duhamel 1992** and **Desmurget 2009** link via their Science DOIs; landing pages confirmed by search, full text paywalled. The Desmurget **Comment/Response** exchange (*Science* 2010) is named without a separate link.
- **Pouget & Sejnowski 1997** links to a Salk-hosted PDF; **Roitman & Shadlen 2002** to the *J. Neurosci.* page.
- **Gerstmann syndrome** and **extinction** are treated as textbook clinical background; the **Bálint's** triad is cited from the linked NCBI review.
- Gain-field detail beyond Zipser & Andersen (head-position variants, e.g. Brotchie et al. 1995) is treated as background.
