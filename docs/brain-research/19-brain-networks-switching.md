# Part 19 · E.19: Large-scale networks & their switching (Salience, Central-Executive, Dorsal/Ventral Attention)

> Brain-research study for Vyom's brain redevelopment. This is Part 19 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the **steering wheel**. It is about how the brain *arbitrates* between its big networks — the salience network decides what matters and **switches control** between the internal (DMN, Part 18) and external-executive (CEN) modes. This is the direct model for Vyom's mode-switching and the fix for the "no steering wheel" defect in the audit.

**The core idea.** A brain with good faculties still needs something to decide *which faculty drives, right now*. Six findings matter most for a software brain:

- **Three core networks, recovered reproducibly.** A **default mode network** (internal/self, Part 18), a **central-executive / frontoparietal network** (external goal-directed control), and a **salience network** (anterior insula + dorsal ACC) that detects what matters — the *triple network* ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/)), sitting within a reproducible whole-cortex parcellation of 7–17 intrinsic networks ([Yeo et al. 2011](https://journals.physiology.org/doi/full/10.1152/jn.00338.2011)).
- **The salience network is the switch.** The right fronto-insular cortex causally **initiates switching** between the executive and default networks ([Sridharan, Levitin & Menon 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)), a causal direction replicated with dynamic causal modelling ([Goulden et al. 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)).
- **Salience and control are dissociable systems** with distinct intrinsic connectivity and distinct jobs (detect vs execute) ([Seeley et al. 2007](https://www.jneurosci.org/content/27/9/2349)).
- **Detect → tag → engage control.** The insula marks a salient event and emits the control signal that reconfigures the networks; its subdivisions do this across domains, and atypical insular engagement recurs across disorders ([Menon & Uddin 2010](https://www.semanticscholar.org/paper/Saliency,-switching,-attention-and-control:-a-model-Menon-Uddin/7fd8bee2d3a38b29ae2228466d3431a34c7ae240); [Uddin 2015](https://www.nature.com/articles/nrn3857)).
- **The executive network is a flexible hub.** The frontoparietal control network rapidly **re-routes its connectivity by task**, like a traffic router, which is how one control system serves many goals ([Cole et al. 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)).
- **Internal and external modes are intrinsically anticorrelated** ([Fox et al. 2005](https://www.pnas.org/doi/10.1073/pnas.0504136102)); good cognition is their well-timed alternation, plus the dorsal/ventral attention systems nested underneath (D.15; [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755)).

---

## 1. Identity & location

| Network | Key nodes | Job |
|---|---|---|
| **Salience network (SN)** | Anterior insula (esp. right fronto-insular) + dorsal ACC; amygdala, VTA/SN, thalamus | Detect the most relevant internal/external event; **switch** the others ([Seeley 2007](https://www.jneurosci.org/content/27/9/2349); [Uddin 2015](https://www.nature.com/articles/nrn3857)) |
| **Central-executive / frontoparietal (CEN)** | dlPFC + posterior parietal | Goal-directed control, working memory, flexible-hub routing (D.12; [Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)) |
| **Default mode (DMN)** | mPFC, PCC/precuneus, IPL, MTL | Internal mentation, self, memory, prospection (Part 18) |
| **Dorsal attention (DAN)** | IPS + FEF | Top-down spatial/feature orienting (D.15) |
| **Ventral attention (VAN)** | TPJ + ventral frontal (right) | Stimulus-driven reorienting / circuit-breaker (D.15) |

These are **intrinsic connectivity networks** — coherent at rest, not just during tasks — recovered reproducibly from 1,000 subjects as a 7- and 17-network parcellation of cortex ([Yeo et al. 2011](https://journals.physiology.org/doi/full/10.1152/jn.00338.2011)), with the SN's insular subdivisions mapping onto distinct salience functions ([Uddin 2015](https://www.nature.com/articles/nrn3857)).

## 2–3. Micro / Meso: what the switching computes

1. **Salience detection.** The SN integrates interoceptive (C.10), affective (C.9) and external signals into a single "how much does this matter now" estimate, built on the insula's von Economo neurons for fast broadcast ([Menon & Uddin 2010](https://www.semanticscholar.org/paper/Saliency,-switching,-attention-and-control:-a-model-Menon-Uddin/7fd8bee2d3a38b29ae2228466d3431a34c7ae240); [Uddin 2015](https://www.nature.com/articles/nrn3857); C.10).
2. **Causal switching.** On a salient event, the right fronto-insular cortex **transiently** fires and drives the CEN up and the DMN down (or vice-versa) — shown with Granger-causal and chronometric analysis ([Sridharan et al. 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)) and replicated with dynamic causal modelling, which confirms the SN as the directed controller over DMN and CEN ([Goulden et al. 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)).
3. **Dissociation of detect vs execute.** SN activity tracks anxiety/relevance; CEN activity tracks task performance — different networks for *noticing* and *doing* ([Seeley 2007](https://www.jneurosci.org/content/27/9/2349)).
4. **Flexible-hub control.** Once engaged, the frontoparietal CEN reconfigures its whole-brain connectivity to fit the current task, so one controller implements many goals, even novel ones ([Cole et al. 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)).
5. **Anticorrelation.** DMN and the task-positive networks are negatively correlated; good cognition requires their **balanced, well-timed alternation**, not one dominating ([Fox et al. 2005](https://www.pnas.org/doi/10.1073/pnas.0504136102); [Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/)).
6. **Nested attention control.** Within the external mode, DAN sustains the goal and VAN interrupts for relevant surprises (D.15; [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755)).

## 4. Macro: role for the whole mind

- **The triple network as an operating system.** The SN continuously monitors; when something matters it hands control to the CEN (act on the world) or to the DMN (reflect/simulate), and modulates attention networks underneath ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/)).
- **Flexible cognition = good switching**, not strong individual networks; the CEN's flexible-hub routing and the SN's switch are what give that flexibility ([Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2); [Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)). Many disorders are reframed as *switching* failures (§9).
- **Hierarchy of timescales.** Sensory/attention networks operate fast; SN switching is transient; DMN integrates slowly (Part 18). Control flows across these scales.

## 5. FIRING: when and why

| Event | Network response | Source |
|---|---|---|
| Salient external stimulus | SN (rFIC/dACC) transient → CEN up, DMN down | [Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce); [Goulden 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/) |
| Demanding goal-directed task | CEN sustained & reconfigured to the task; DMN suppressed | [Seeley 2007](https://www.jneurosci.org/content/27/9/2349); [Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2) |
| Rest / internal focus | DMN up; CEN/attention down (anticorrelated) | [Fox 2005](https://www.pnas.org/doi/10.1073/pnas.0504136102); [Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/) |
| Interoceptive/affective change | SN engages first, tags it | [Menon & Uddin 2010](https://www.semanticscholar.org/paper/Saliency,-switching,-attention-and-control:-a-model-Menon-Uddin/7fd8bee2d3a38b29ae2228466d3431a34c7ae240); [Uddin 2015](https://www.nature.com/articles/nrn3857) |
| Relevant surprise during a task | VAN circuit-breaker reorients within external mode | [Corbetta & Shulman 2002](https://www.nature.com/articles/nrn755) |

**Why the switch fires.** Transiently, at the moment relevance changes — the SN is a *change/arbitration* signal, not a continuous controller. Control then rests with whichever network it engaged until the next salient change.

## 6. WIRING: inputs and outputs

**Inputs to the SN:** interoception from the insula (C.10), threat/value from amygdala (C.9) and dopamine systems (B.6, Part 20), conflict/error from the ACC (C.11), and external salience from attention networks (D.15).

**Outputs of the SN:** transient control signals to CEN (dlPFC/parietal) and DMN, plus autonomic drive ([Goulden 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)). The CEN outputs to motor/action systems and re-routes to task-relevant regions ([Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)); the DMN to memory/simulation. The whole is modulated by brainstem arousal (B.3) and neuromodulators (A.2).

## 7. Neuromodulation & state dependence

- **Arousal sets the regime.** Low arousal → DMN-dominant; rising salience/NE → SN switch → CEN-dominant (B.3, A.2).
- **Dopamine** biases the SN toward reward-relevant events (Part 20); aberrant dopamine distorts what the SN tags as salient ([Uddin 2015](https://www.nature.com/articles/nrn3857)).
- **Noradrenaline (LC)** underlies the phasic reorienting that the SN/VAN implement ([Corbetta et al. 2008](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/), D.15).

## 8. Plasticity & learning rule

- **Switching improves with development and practice**; SN↔CEN↔DMN dynamics mature through adolescence ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/)).
- **What counts as salient is learned** (value/relevance history; Part 20, D.15) — the SN's weighting adapts.
- **Flexible-hub connectivity itself is reconfigured** trial-by-trial as task rules change, the substrate of rapid task learning ([Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)).
- **Maladaptive switching is trainable back** (basis for some cognitive/attention therapies).

## 9. Failure modes

| Condition | Switching defect | What it reveals |
|---|---|---|
| **Schizophrenia** | Aberrant SN salience assignment; **dysregulated SN control** over DMN/CEN by DCM ([Goulden 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/); [Uddin 2015](https://www.nature.com/articles/nrn3857)) | Misattributed salience → delusions; the switch itself can break ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/)) |
| **Depression** | DMN dominance, weak switch out of rumination | Can't hand control from internal to external mode (Part 18) |
| **ADHD** | DMN intrudes on task (CEN); unstable switching | Failure to suppress the default mode during goals |
| **Anxiety** | SN hyperactive; over-tags threat | Over-switching, constant interruption ([Seeley 2007](https://www.jneurosci.org/content/27/9/2349)) |
| **Frontotemporal dementia / autism** | Atypical insular engagement in the SN ([Uddin 2015](https://www.nature.com/articles/nrn3857)) | Salience detection is a dedicated, vulnerable subsystem |
| **rFIC lesion** | Impaired network switching | The switch is a distinct, necessary component ([Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)) |

**The unifying lesson.** Across disorders, the common fault is not a broken faculty but **broken arbitration** — the wrong network in control at the wrong time ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); [Uddin 2015](https://www.nature.com/articles/nrn3857)).

## 10. COMPUTATIONAL PRINCIPLE

1. **Separate "detect" from "execute."** A salience system that only notices what matters, distinct from the control system that acts.
2. **A dedicated, transient switch** that reassigns control between internal and external modes on salient change.
3. **Mutually exclusive modes with anticorrelation** — don't run internal and external control at full strength at once.
4. **A flexible-hub controller** that re-routes to fit the current task rather than one controller per task.
5. **Learned salience** — what triggers a switch adapts with value/relevance history.
6. **Nested control** — coarse mode switch on top, fast attention reorienting underneath.
7. **Transient, not continuous, arbitration** — the switch fires at change points, then yields control.

## 11. SOFTWARE-REPLICATION NOTES (the steering wheel: `Dhyaan`/`Kavach` SN + Powertrain `Route` + planner CEN)

| Brain mechanism | Vyom design rule |
|---|---|
| **Detect vs execute split** | Keep a **salience layer** (`Dhyaan` relevance + `Kavach` threat + `Jagat` interoception) that only decides *what matters now*, separate from the **executive** (`Bodh`/`Nirnay`/planner, D.12) that acts. Don't fuse "notice" and "do" into one pass ([Seeley 2007](https://www.jneurosci.org/content/27/9/2349); [Uddin 2015](https://www.nature.com/articles/nrn3857)). |
| **A real switch (the steering wheel)** | Build an explicit **arbiter** — the rFIC analogue — that, on each salient change, chooses the active mode: *task-execution* (CEN), *internal* (DMN: idle consolidation/prospection, Part 18), or *reorient*. One component owns "which mode drives," fed by salience, emitting a transient switch ([Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce); [Goulden 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)). The Powertrain `Route` is the same idea for engine tiers — generalise it to modes. |
| **Flexible-hub executive** | Make the executive a **router**, not a monolith: it reconfigures which tools/faculties it talks to per task, so one control layer serves many goals, including unseen ones ([Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)). |
| **Anticorrelated modes** | Enforce that internal/offline work and external task-execution are **mutually exclusive at full strength** (Part 18's toggle): the arbiter suppresses one when engaging the other, so consolidation never competes with a live request ([Fox 2005](https://www.pnas.org/doi/10.1073/pnas.0504136102)). |
| **Transient switching, persistent control** | The arbiter fires at *change points* (new message, task done, error, idle onset), not every tick; between switches, control stays with the engaged mode. Avoid re-deciding the mode on every token. |
| **Learned salience** | What counts as "salient enough to switch" is learned from outcome history (Part 20, B.6) — a source the user ignored stops triggering switches; a pattern that mattered gains weight. Ties to Playbook/PlanCache. |
| **Nested attention under the mode** | Within task-execution, keep the DAN/VAN split from D.15: sustain the goal, but allow a relevance-filtered circuit-breaker to reorient without a full mode switch. |
| **Switching-health metrics** | Instrument the arbiter: log mode dwell-times and switch events. The disorder lessons map directly to monitorable failures — stuck internal (rumination/ADHD-like missed tasks), over-switching (anxiety-like thrash), mis-salience (acting on the wrong trigger) ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); [Uddin 2015](https://www.nature.com/articles/nrn3857)). |

**The triple-network lesson for Vyom.** The audit's core finding — a strong engine with *no steering wheel* — is precisely the brain's most common failure class: good networks, broken arbitration. The fix is not more faculties but a dedicated salience-driven switch that owns mode selection, fires transiently on relevance change, and is itself observable and tunable.

**Firing preconditions.** The salience layer runs continuously and cheaply; the switch fires only on a relevance change above threshold; engaging one mode suppresses its anticorrelated counterpart; the arbiter's choices are logged and its dwell/switch statistics are monitored for the stuck/thrash/mis-salience failure modes.

**Common simplification mistakes**
1. No arbiter at all — faculties fire ad hoc, nothing owns "which mode drives" (the no-steering-wheel defect).
2. Fusing detect and execute, so salience and action can't be tuned or debugged separately.
3. Continuous re-arbitration every tick instead of transient switching at change points → thrash and latency.
4. Running internal and external modes concurrently at full strength (no anticorrelation) → consolidation fights live tasks.
5. A monolithic executive instead of a flexible hub that re-routes per task.
6. Fixed, hand-coded salience thresholds that never learn from outcomes.
7. No instrumentation of switching → stuck-mode and over-switching failures go unseen.

## 12. Open questions & novel findings

- ⚠️ **Is the rFIC the sole switch**, or one of several hubs (frontoparietal control network as mediator; Vincent et al. 2008)? ([Sridharan 2008](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce); [Goulden 2014](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)).
- ⚠️ **How many networks, really?** 7 vs 17 vs finer parcellations — the boundaries are graded ([Yeo et al. 2011](https://journals.physiology.org/doi/full/10.1152/jn.00338.2011)).
- ⚠️ **Does anticorrelation reflect true opposition** or partly a preprocessing artifact (global-signal regression debate; Fox 2005 vs Murphy et al. 2009)? ([Fox 2005](https://www.pnas.org/doi/10.1073/pnas.0504136102)).
- 🔬 **Dynamic/time-varying connectivity** — networks reconfigure on the scale of seconds, so "the" network state is really a trajectory; the CEN's flexible-hub reconfiguration is one well-mapped example ([Cole 2013](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)).
- 🔬 **Triple-network model as a transdiagnostic framework** for psychopathology, and its appeal as an engineering spec for an arbiter ([Menon 2011](https://pubmed.ncbi.nlm.nih.gov/21908230/); [Uddin 2015](https://www.nature.com/articles/nrn3857)).

## 13. Sources

**Triple network & switching**
- [Menon 2011 (triple network model)](https://pubmed.ncbi.nlm.nih.gov/21908230/)
- [Sridharan, Levitin & Menon 2008 (rFIC switch)](https://www.semanticscholar.org/paper/A-critical-role-for-the-right-fronto-insular-cortex-Sridharan-Levitin/ce314cb1ef276388dc5b1af5c8d7635fd42257ce)
- [Goulden et al. 2014 (SN switch, DCM replication)](https://research.bangor.ac.uk/en/publications/the-salience-network-is-responsible-for-switching-between-the-def/)
- [Menon & Uddin 2010 (saliency, switching, attention, control)](https://www.semanticscholar.org/paper/Saliency,-switching,-attention-and-control:-a-model-Menon-Uddin/7fd8bee2d3a38b29ae2228466d3431a34c7ae240)
- [Seeley et al. 2007 (dissociable SN/CEN)](https://www.jneurosci.org/content/27/9/2349)

**Salience & insula**
- [Uddin 2015 (salience processing & insular function/dysfunction)](https://www.nature.com/articles/nrn3857)

**Network architecture & dynamics**
- [Yeo et al. 2011 (7/17-network cortical parcellation)](https://journals.physiology.org/doi/full/10.1152/jn.00338.2011)
- [Fox et al. 2005 (anticorrelated functional networks)](https://www.pnas.org/doi/10.1073/pnas.0504136102)
- [Cole et al. 2013 (frontoparietal flexible hubs)](https://www.cell.com/trends/cognitive-sciences/fulltext/S1364-6613(13)00222-2)

**Attention networks (nested within)**
- [Corbetta & Shulman 2002 (dorsal/ventral attention)](https://www.nature.com/articles/nrn755)
- [Corbetta, Patel & Shulman 2008 (reorienting & LC)](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC2441869/)

---

**Citation caveats.**
- **Menon 2011** (*Trends Cogn. Sci.* 15:483–506) links to its PubMed record; **Sridharan et al. 2008** (*PNAS* 105:12569–12574) and **Menon & Uddin 2010** (*Brain Struct. Funct.* 214:655–667) link to Semantic Scholar entries (open PMC copies also exist).
- **Seeley et al. 2007** (*J. Neurosci.* 27:2349–2356) and **Yeo et al. 2011** (*J. Neurophysiol.* 106:1125–1165) link to open full text; **Uddin 2015** (*Nat. Rev. Neurosci.* 16:55–61) and **Fox et al. 2005** (*PNAS* 102:9673–9678) link via verified DOIs/records.
- **Cole et al. 2013**: the linked *Trends Cogn. Sci.* article ("Fronto-parietal network: flexible hub of cognitive control") states the flexible-hub concept; the companion empirical paper is Cole et al., *Nat. Neurosci.* 16:1348–1355 ("Multi-task connectivity reveals flexible hubs"), named here.
- **Goulden et al. 2014** (*NeuroImage* 99:180–190) links to the Bangor University research record; the publisher original (DOI 10.1016/j.neuroimage.2014.05.052) is paywalled.
- **Power et al. 2011** (*Neuron*), **Vincent et al. 2008** (*J. Neurophysiol.*, frontoparietal control) and **Murphy et al. 2009** (global-signal debate) are cited as named background. Von Economo neuron detail is carried from Part 10 (C.10).
