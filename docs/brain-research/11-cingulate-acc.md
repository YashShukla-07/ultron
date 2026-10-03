# Part 11 · C.11: Cingulate cortex / ACC (conflict and error monitoring, effort)

> Brain-research study for Vyom's brain redevelopment. This is Part 11 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for Vyom's `Nirnay` (pre-answer check), `Samiksha` (post-answer review), `Bodh` (deliberation) and Powertrain routing — the layer that should decide *whether spending extra control is worth it*.

**The core idea.** The dorsal anterior cingulate (dACC) and anterior mid-cingulate cortex (aMCC) watch your own performance and decide whether extra effort is worth spending. They detect three things:

- **conflict** between competing responses ([Botvinick et al. 2001](https://www.semanticscholar.org/paper/Conflict-monitoring-and-cognitive-control.-Botvinick-Braver/05b199fc0e63bc3a7975f9112b79fa0d21bd3161));
- **errors and surprising outcomes** ([Holroyd & Coles 2002](https://www.semanticscholar.org/paper/The-neural-basis-of-human-error-processing:-and-the-Holroyd-Coles/a497b6f27fa708805f5dab7b7470509e72deb8b2); [Alexander & Brown 2011](https://www.nature.com/articles/nn.2921));
- **how volatile the world is**, which sets how fast to learn ([Behrens et al. 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962)).

It then weighs the payoff of applying cognitive control against what that control costs — the **Expected Value of Control** ([Shenhav, Botvinick & Cohen 2013](https://www.semanticscholar.org/paper/The-Expected-Value-of-Control:-An-Integrative-of-Shenhav-Botvinick/4dc26de3ee2e546d0d2abb5a54ccdc658066dca2)). It also decides when to **give up and switch** ([Hayden et al. 2011](https://www.nature.com/articles/nn.2856)), and underlies the **will to persevere** ([Parvizi et al. 2013](https://www.sciencedirect.com/science/article/pii/S0896627313010301)).

**Why this matters for Vyom.** `Nirnay` and `Samiksha` currently wrap *every* answer. The ACC does the opposite: it spends control only when its expected value exceeds its cost.

---

## 1. Identity & location

The cingulate gyrus wraps the corpus callosum on the medial wall. Front to back:

| Subdivision | Key role |
|---|---|
| **Subgenual ACC (sgACC, area 25)** | Mood, autonomic and threat regulation. Implicated in depression ([Mayberg 2005](https://www.researchgate.net/publication/7985062_Deep_Brain_Stimulation_for_Treatment-Resistant_Depression)) |
| **Pregenual ACC (pgACC)** | Affect and value. Coupled to the brainstem arousal hub (B.3) |
| **Dorsal ACC / anterior midcingulate (dACC/aMCC)** | Conflict, errors, effort, persistence. The focus of this part |
| **Posterior midcingulate** | Motor and orienting functions |
| **Posterior cingulate (PCC) / retrosplenial** | Default-mode network hub for self, memory, context ([tripartite PCC, 2022](https://www.nature.com/articles/s41583-022-00661-x)); Part 18 |

**Network membership.** dACC/aMCC + anterior insula form the **salience network** ([Seeley 2007](https://www.jneurosci.org/content/27/9/2349)).

**A field without consensus.** dACC is called a "Rorschach test" for neuroscience: conflict, error, value, foraging, surprise, pain and effort theories all claim it ([Ebitz & Hayden 2016](https://www.nature.com/articles/nn.4387)).

## 2. Micro: cells, transmitters, motifs

- **Agranular cortex.** No layer 4, like anterior insula. In predictive-coding accounts (C.10), agranular regions send predictions rather than receive detailed sensory input.
- **Von Economo neurons** are concentrated in ACC and frontoinsula (C.10).
- **Dense dopamine input.** The error-related negativity (ERN) is proposed to arise when a negative dopamine prediction-error signal reaches ACC, which then uses it to adjust behaviour ([Holroyd & Coles 2002](https://www.semanticscholar.org/paper/The-neural-basis-of-human-error-processing:-and-the-Holroyd-Coles/a497b6f27fa708805f5dab7b7470509e72deb8b2)).
- **Neuron types found by recording:** error and reward cells in monkey ACC, with **no conflict cells** in a saccade-countermanding task ([Ito et al. 2003](https://www.science.org/doi/10.1126/science.1087847)); human dACC neurons encoding cognitive demand/conflict ([Sheth et al. 2012](https://www.nature.com/articles/nature11239)); cells that ramp to a threshold before abandoning a patch ([Hayden 2011](https://www.nature.com/articles/nn.2856)).

## 3. Meso: what it computes

Several computations have been proposed; each has its own evidence, and they are not mutually exclusive.

- **Conflict monitoring.** ACC measures co-activation of incompatible responses and signals that more control is needed; a feedback loop then increases control on the next trial ([Botvinick et al. 2001](https://www.semanticscholar.org/paper/Conflict-monitoring-and-cognitive-control.-Botvinick-Braver/05b199fc0e63bc3a7975f9112b79fa0d21bd3161)). Human dACC neurons encode demand, and focal lesions abolished trial-to-trial adaptation ([Sheth 2012](https://www.nature.com/articles/nature11239)). ⚠️ A later study argues **practice**, not loss of conflict monitoring, explains the abolished adaptation ([Sheth lesion re-analysis 2015](https://www.nature.com/articles/srep09721)).
- **Action–outcome prediction (PRO model).** mPFC/ACC learns to predict what an action will lead to and signals surprise when the prediction fails; one mechanism reproduces conflict, error and many other ACC effects ([Alexander & Brown 2011](https://www.nature.com/articles/nn.2921)).
- **Error processing as reinforcement learning.** A dopamine prediction error drives the ERN, which ACC uses to adjust behaviour ([Holroyd & Coles 2002](https://www.semanticscholar.org/paper/The-neural-basis-of-human-error-processing:-and-the-Holroyd-Coles/a497b6f27fa708805f5dab7b7470509e72deb8b2)).
- **Volatility estimation → learning rate.** ACC activity tracks an optimal estimate of volatility, and individual differences predict people's learning rates ([Behrens et al. 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962)).
- **Expected Value of Control (EVC).** dACC combines payoff, control required and effort cost to decide whether, where and how much control to allocate ([Shenhav et al. 2013](https://www.semanticscholar.org/paper/The-Expected-Value-of-Control:-An-Integrative-of-Shenhav-Botvinick/4dc26de3ee2e546d0d2abb5a54ccdc658066dca2); [Shenhav et al. 2016](https://www.nature.com/articles/nn.4384)).
- **Foraging: stay or leave.** dACC tracks how rich the environment is ([Kolling et al. 2012](https://www.science.org/doi/10.1126/science.1216930)). ⚠️ A rival study finds dACC tracks **choice difficulty**, not foraging value ([Shenhav et al. 2014](https://www.nature.com/articles/nn.3771)). Single neurons integrate to a fixed threshold for leaving a patch; travel cost raises the threshold ([Hayden et al. 2011](https://www.nature.com/articles/nn.2856)).
- **Belief integration from experience and observation.** ACC combines an animal's own experience with what it observes a partner experience into one dynamic belief, weighting observed evidence less ([Chen et al., Nature 2026](https://www.nature.com/articles/s41586-025-09885-0)).

## 4. Macro: role for the whole mind

- **Performance monitoring and adaptive control**, with lateral PFC ([Botvinick 2001](https://www.semanticscholar.org/paper/Conflict-monitoring-and-cognitive-control.-Botvinick-Braver/05b199fc0e63bc3a7975f9112b79fa0d21bd3161)).
- **Effort and persistence.** Rats with ACC lesions choose low-effort, low-reward options ([Walton et al. 2003](https://www.jneurosci.org/content/23/16/6475)); stimulating human aMCC produces an immediate feeling of **determination to push through** ([Parvizi et al. 2013](https://www.sciencedirect.com/science/article/pii/S0896627313010301)).
- **Pain affect.** Hypnotic suggestion that changed how unpleasant pain *felt*, without changing its intensity, altered ACC activity and left somatosensory cortex unchanged ([Rainville et al. 1997](https://www.semanticscholar.org/paper/Pain-affect-encoded-in-human-anterior-cingulate-but-Rainville-Duncan/db29eed2bd2a310a8ea848a1056805e2bbb1e754)). ⚠️ Whether dACC is selective for pain is disputed ([Lieberman & Eisenberger 2015](https://sites.lifesci.ucla.edu/psych-sanlab/wp-content/uploads/sites/31/2016/08/A-97.pdf) vs [Wager et al. 2016](https://www.pnas.org/doi/10.1073/pnas.1600282113)).
- **Control broadcast.** Frontal midline theta (~4–8 Hz) is proposed as the shared signal communicating the need for control across regions ([Cavanagh & Frank 2014](https://www.semanticscholar.org/paper/Frontal-theta-as-a-mechanism-for-cognitive-control-Cavanagh-Frank/f18540a5c5e307abe9317b22adcf05a0d0ab0db4)).
- **Arousal coupling.** ACC and OFC project to the locus coeruleus and help set its mode (A.2; Aston-Jones & Cohen 2005).
- **Mood (sgACC).** Over-activating area 25 in marmosets blunts reward anticipation and makes animals give up sooner; ketamine prevents this ([Alexander et al. 2019](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC6344231/)). Over-activation also amplifies threat responses ([Nat Commun 2020](https://www.nature.com/articles/s41467-020-19167-0)).

## 5. FIRING: when and why

| Signal | Trigger | Timescale | Source |
|---|---|---|---|
| **ERN** | An error, even an unnoticed one | Fast, right after the response | [Nieuwenhuis et al. 2001](https://onlinelibrary.wiley.com/doi/10.1111/1469-8986.3850752) |
| **Pe** | Conscious recognition of an error → remedial action | Later than ERN | [Nieuwenhuis 2001](https://onlinelibrary.wiley.com/doi/10.1111/1469-8986.3850752) |
| **Conflict / demand coding** | Competing responses | Within a trial, carried into the next | [Sheth 2012](https://www.nature.com/articles/nature11239) |
| **Error / reward cells** | Outcome of an action | After the outcome | [Ito 2003](https://www.science.org/doi/10.1126/science.1087847) |
| **Surprise (PRO)** | Outcome differs from predicted | After the outcome | [Alexander & Brown 2011](https://www.nature.com/articles/nn.2921) |
| **Volatility signal** | Each outcome, scaled by estimated volatility | Across trials | [Behrens 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962) |
| **Ramp to threshold** | Each decision to stay in a depleting patch | Across decisions → leave | [Hayden 2011](https://www.nature.com/articles/nn.2856) |
| **Frontal midline theta** | Novelty, conflict, punishment, errors | ~4–8 Hz bursts | [Cavanagh & Frank 2014](https://www.semanticscholar.org/paper/Frontal-theta-as-a-mechanism-for-cognitive-control-Cavanagh-Frank/f18540a5c5e307abe9317b22adcf05a0d0ab0db4) |

**Why it fires.** When something didn't go as predicted, or might not: conflict, error, surprise, rising cost, or a depleting payoff. The signal means **"consider spending control, or consider switching"**.

## 6. WIRING: inputs and outputs

**Inputs:** dopamine (VTA) carrying reward prediction errors; anterior insula (salience/interoception, C.10); amygdala (relevance, C.9); mediodorsal and intralaminar thalamus (B.5); medial pain pathways; OFC/vmPFC (value) and dlPFC (task rules).

**Outputs:** lateral PFC (implements the control); cingulate motor areas and striatum (select actions, shift strategy); locus coeruleus (arousal mode); sgACC → hypothalamus, brainstem and amygdala (autonomic, threat, mood — [Nat Commun 2020](https://www.nature.com/articles/s41467-020-19167-0)).

## 7. Neuromodulation & state dependence

- **Dopamine** delivers the error/reward teaching signal ACC uses to adjust behaviour ([Holroyd & Coles 2002](https://www.semanticscholar.org/paper/The-neural-basis-of-human-error-processing:-and-the-Holroyd-Coles/a497b6f27fa708805f5dab7b7470509e72deb8b2)).
- **Norepinephrine** runs as a loop: ACC sets LC mode for focus vs exploration, and LC sets arousal back (A.2).
- **Ketamine/glutamate.** Ketamine protects against the anhedonia caused by sgACC over-activity ([Alexander 2019](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC6344231/)).
- **Clinical neuromodulation.** DBS near sgACC produced sustained remission in 4 of 6 treatment-resistant depression patients ([Mayberg 2005](https://www.researchgate.net/publication/7985062_Deep_Brain_Stimulation_for_Treatment-Resistant_Depression)); cingulate dynamics track recovery during DBS ([Nature 2023](https://www.nature.com/articles/s41380-023-02306-6)).

## 8. Plasticity & learning rule

- **The learning rate itself is learned.** ACC tracks volatility, and the learning rate follows ([Behrens 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962)). Compare the cerebellar "memory of errors" (B.7).
- **Action–outcome association learning** with prediction-error updates ([Alexander & Brown 2011](https://www.nature.com/articles/nn.2921)).
- **Trial-to-trial control adaptation.** After conflict, control increases on the next trial ([Botvinick 2001](https://www.semanticscholar.org/paper/Conflict-monitoring-and-cognitive-control.-Botvinick-Braver/05b199fc0e63bc3a7975f9112b79fa0d21bd3161); [Sheth 2012](https://www.nature.com/articles/nature11239)).
- **Pathological plasticity.** In chronic pain, LTP-like plasticity in ACC keeps an aversive monitoring signal running long after the injury ([Bliss et al. 2016](https://www.nature.com/articles/nrn.2016.68)) — a monitor that has learned to stay stuck "on".

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **Bilateral ACC damage** | Akinetic mutism: awake but no spontaneous action or speech; reduced pain response, abnormal social behaviour ([Devinsky, Morrell & Vogt 1995](https://www.semanticscholar.org/paper/Contributions-of-anterior-cingulate-cortex-to-Devinsky-Morrell/57fa68e846907981a0b977fa1f7fc67c4c9c8bf4)) | ACC supplies the **motivation to initiate and persist**. Without it there is no reason to act |
| **ACC lesions (rats)** | Systematically choose the low-effort option ([Walton 2003](https://www.jneurosci.org/content/23/16/6475)) | ACC justifies spending effort |
| **Cingulotomy** | Loss of conflict adaptation ([Sheth 2012](https://www.nature.com/articles/nature11239)), though practice may explain it ([2015](https://www.nature.com/articles/srep09721)) | Control adjustment needs a monitor — and this is debated |
| **Depression (sgACC over-activity)** | Anhedonia, giving up quickly, amplified threat ([Alexander 2019](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC6344231/); [Nat Commun 2020](https://www.nature.com/articles/s41467-020-19167-0)) | Cost/effort accounting skewed toward "not worth it" |
| **Chronic pain** | ACC plasticity sustains suffering ([Bliss 2016](https://www.nature.com/articles/nrn.2016.68)) | A monitoring alarm that won't extinguish |

## 10. COMPUTATIONAL PRINCIPLE

1. **Performance monitoring.** Detect conflict, error and surprise (actual vs predicted outcome).
2. **Cost–benefit control allocation (EVC).** Spend control only when expected payoff exceeds effort cost.
3. **Meta-learning of the learning rate** from volatility.
4. **Integrate to a threshold for switching** (stay/leave, persist/quit), with the threshold set by switching cost.
5. **Two-stage error handling.** Fast automatic detection (ERN), then slower conscious acknowledgement and correction (Pe).
6. **Belief integration** across one's own experience and observations of others, weighted by source.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for `Nirnay`, `Samiksha`, `Bodh` and Powertrain routing)

| Brain mechanism | Vyom design rule |
|---|---|
| **EVC: control only when worth it** | Don't wrap every answer in `Nirnay`/`Samiksha` cross-checks. Compute `EVC = (stakes × P(error) × error-reduction from checking) − (latency + compute cost)`. Run checks, `Bodh` debate, or a heavier engine tier only when EVC > 0. Greetings never qualify; high-stakes factual/action requests do. |
| **Conflict detection** | Signals that should raise control: disagreement between sources, between faculties, between models, or between the plan and live state. Low conflict → answer fast; high conflict → verify, debate, or ask. |
| **Action-outcome prediction (PRO)** | Before acting, predict the outcome (shares the forward model with `Sanchalan`, B.7). Afterwards, surprise = difference from prediction. **Surprise, not raw failure,** drives monitoring. |
| **Two-stage error handling** | ERN-like: an immediate automatic reaction to a mismatch (pause the chain, slow down, stop stacking actions). Pe-like: deliberate acknowledgement, a report to the user, and a learning update. The second stage pairs with insula error awareness (C.10). |
| **Post-conflict adaptation** | After an error/conflict, raise caution on the next few steps (more verification), then relax gradually. |
| **Volatility → learning rate** | When outcomes change often (a flaky API, a user whose preferences shift), learn faster from new evidence; when stable, learn slowly ([Behrens 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962)). |
| **Stay/leave threshold** | Accumulate evidence that the current approach is failing (retry failures, diminishing returns). Abandon it at a threshold that rises with switching cost ([Hayden 2011](https://www.nature.com/articles/nn.2856)). This replaces fixed retry counts. |
| **Persistence when worth it** | High-value goals allow more retries and effort; low-value goals quit early. Effort is budgeted, not uniform. |
| **Observed vs experienced evidence** | Integrate what Vyom saw happen to the user, or learned from others, with what happened to Vyom directly — weighting direct experience more ([Chen et al. 2026](https://www.nature.com/articles/s41586-025-09885-0)). |

**Freshness and timing.** Conflict and error signals are momentary. Raise control for the next steps, then let it decay. A monitor whose alarm never extinguishes (the chronic-pain pattern) makes a system permanently over-cautious. Error histories should feed the learning rate, but they must decay.

**Firing preconditions.** Fire on conflict, error, surprise, or rising cost, then apply EVC. Silence is the default for easy, unconflicted turns. This is the firing contract applied to Vyom's self-checking layer.

**Common mistakes when simplifying**
1. **Checking everything, always.** No cost model, wasting latency (the current Nirnay/Samiksha pattern).
2. **Checking nothing.** No conflict/error monitor → silent failures.
3. Fixed retry counts instead of an evidence-to-threshold quit rule that scales with switching cost.
4. Constant learning rate that ignores volatility.
5. Errors handled in one stage only (reflex with no acknowledgement, or reporting with no immediate brake).
6. Monitors that never relax.

## 12. Open questions & novel findings

- ⚠️ **What is dACC's core function?** Conflict, PRO/surprise, EVC, foraging, volatility and pain all have evidence ([Ebitz & Hayden 2016](https://www.nature.com/articles/nn.4387)). Candidate synthesis: it predicts outcomes and allocates control by expected value.
- ⚠️ **Conflict cells?** Present in humans ([Sheth 2012](https://www.nature.com/articles/nature11239)) but absent in monkey countermanding ([Ito 2003](https://www.science.org/doi/10.1126/science.1087847)).
- ⚠️ **Foraging value or choice difficulty?** ([Kolling 2012](https://www.science.org/doi/10.1126/science.1216930) vs [Shenhav 2014](https://www.nature.com/articles/nn.3771)).
- ⚠️ **Is dACC pain-selective?** ([Lieberman & Eisenberger 2015](https://sites.lifesci.ucla.edu/psych-sanlab/wp-content/uploads/sites/31/2016/08/A-97.pdf) vs [Wager 2016](https://www.pnas.org/doi/10.1073/pnas.1600282113)).
- 🔬 **Social and observational belief integration** in ACC ([Nature 2026](https://www.nature.com/articles/s41586-025-09885-0)).
- 🔬 **Determination as a stimulable state** ([Parvizi 2013](https://www.sciencedirect.com/science/article/pii/S0896627313010301)).

## 13. Sources

**Theories**
- [Botvinick 2001](https://www.semanticscholar.org/paper/Conflict-monitoring-and-cognitive-control.-Botvinick-Braver/05b199fc0e63bc3a7975f9112b79fa0d21bd3161)
- [Holroyd & Coles 2002](https://www.semanticscholar.org/paper/The-neural-basis-of-human-error-processing:-and-the-Holroyd-Coles/a497b6f27fa708805f5dab7b7470509e72deb8b2)
- [Alexander & Brown 2011](https://www.nature.com/articles/nn.2921)
- [Shenhav 2013](https://www.semanticscholar.org/paper/The-Expected-Value-of-Control:-An-Integrative-of-Shenhav-Botvinick/4dc26de3ee2e546d0d2abb5a54ccdc658066dca2)
- [Shenhav 2016](https://www.nature.com/articles/nn.4384)
- [Ebitz & Hayden 2016](https://www.nature.com/articles/nn.4387)
- [Cavanagh & Frank 2014](https://www.semanticscholar.org/paper/Frontal-theta-as-a-mechanism-for-cognitive-control-Cavanagh-Frank/f18540a5c5e307abe9317b22adcf05a0d0ab0db4)

**Single neurons & lesions**
- [Ito 2003](https://www.science.org/doi/10.1126/science.1087847)
- [Sheth 2012](https://www.nature.com/articles/nature11239)
- [Practice account 2015](https://www.nature.com/articles/srep09721)
- [Hayden 2011](https://www.nature.com/articles/nn.2856)
- [Walton 2003](https://www.jneurosci.org/content/23/16/6475)
- [Parvizi 2013](https://www.sciencedirect.com/science/article/pii/S0896627313010301)
- [Devinsky 1995](https://www.semanticscholar.org/paper/Contributions-of-anterior-cingulate-cortex-to-Devinsky-Morrell/57fa68e846907981a0b977fa1f7fc67c4c9c8bf4)

**Learning & belief**
- [Behrens 2007](https://www.semanticscholar.org/paper/Learning-the-value-of-information-in-an-uncertain-Behrens-Woolrich/9264abe89167c81944f3744493f3c4ebbce43962)
- [Kolling 2012](https://www.science.org/doi/10.1126/science.1216930)
- [Shenhav 2014](https://www.nature.com/articles/nn.3771)
- [Chen 2026](https://www.nature.com/articles/s41586-025-09885-0)

**Errors**
- [Nieuwenhuis 2001](https://onlinelibrary.wiley.com/doi/10.1111/1469-8986.3850752)

**Pain & mood**
- [Rainville 1997](https://www.semanticscholar.org/paper/Pain-affect-encoded-in-human-anterior-cingulate-but-Rainville-Duncan/db29eed2bd2a310a8ea848a1056805e2bbb1e754)
- [Lieberman & Eisenberger 2015](https://sites.lifesci.ucla.edu/psych-sanlab/wp-content/uploads/sites/31/2016/08/A-97.pdf)
- [Wager 2016](https://www.pnas.org/doi/10.1073/pnas.1600282113)
- [Bliss 2016](https://www.nature.com/articles/nrn.2016.68)
- [Mayberg 2005](https://www.researchgate.net/publication/7985062_Deep_Brain_Stimulation_for_Treatment-Resistant_Depression)
- [Alexander 2019](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC6344231/)
- [sgACC threat 2020](https://www.nature.com/articles/s41467-020-19167-0)

---

**Citation caveats.**
- **Ito 2003** (*Science* 302:120, DOI 10.1126/science.1087847), **Walton 2003** (*J. Neurosci.* 23:6475) and **Sheth 2012** (*Nature* 488:218, DOI 10.1038/nature11239) link via reconstructed publisher URLs; all three titles/venues were confirmed by search, but I did not re-open the landing pages.
- **Mayberg 2005** (*Neuron* 45:651) links to a ResearchGate copy; **Lieberman & Eisenberger 2015** links to a UCLA-hosted PDF of the PNAS paper.
- **Bliss 2016** links via the DOI-pattern Nature URL (nrn.2016.68); the title, authors, volume and pages were confirmed by search.
- **Aston-Jones & Cohen 2005** is a cross-reference to Part A.2 and is named without a link here.
