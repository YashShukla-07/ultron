# Part 20 · E.20: Reward circuit (VTA–nucleus accumbens–PFC) & reinforcement learning

> Brain-research study for Vyom's brain redevelopment. This is Part 20 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for Vyom's **learning-from-outcome** layer — reinforced PlanCache, Playbook, `Sadhana` self-training, and the motivation behind `Iccha`. It is where the brain's teaching signal lives, and it is the one piece of neuroscience that is *already* an RL algorithm.

**The core idea.** The brain does not learn from reward; it learns from **reward *surprise*** — the gap between what it got and what it expected. Six findings matter most for a software brain:

- **Dopamine is a reward-prediction error (RPE).** Phasic dopamine fires to *unexpected* reward, is silent for *predicted* reward, and *dips below baseline* when a predicted reward is omitted — exactly a temporal-difference error signal ([Schultz, Dayan & Montague 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)), formalised a year earlier as predictive-Hebbian/TD learning ([Montague, Dayan & Sejnowski 1996](https://www.jneurosci.org/content/16/5/1936)).
- **The signal shifts to the earliest predictor.** With learning, the dopamine burst moves from the reward to the *cue* that predicts it — credit flows back to the first reliable sign ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)).
- **It is causal, and the circuit literally subtracts.** Optogenetically injecting a dopamine "prediction error" *creates* learning; removing it extinguishes behaviour ([Steinberg et al. 2013](https://collaborate.princeton.edu/en/publications/a-causal-link-between-prediction-errors-dopamine-neurons-and-lear/)); and VTA GABA neurons implement the *subtraction* of expected value from received value that the RPE requires ([Eshel et al. 2015](https://www.nature.com/articles/nature14855)).
- **"Wanting" ≠ "liking".** Dopamine drives *incentive salience* (wanting/pursuit), not hedonic pleasure (liking) — the two are dissociable ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)).
- **Tonic dopamine signals the value of work.** Slow dopamine levels track reward rate and set motivational vigour — whether it is worth engaging at all ([Hamid et al. 2016](https://www.nature.com/articles/nn.4173)).
- **Value is a distribution, not a mean.** VTA dopamine neurons collectively encode the *distribution* of possible rewards, each with its own optimism — distributional RL, discovered first in AI then confirmed in the brain ([Dabney et al. 2020](https://www.nature.com/articles/s41586-019-1924-6)).

---

## 1. Identity & location

| Structure | Location | Role |
|---|---|---|
| **VTA / substantia nigra pars compacta** | Midbrain | Dopamine source; computes/broadcasts RPE ([Eshel 2015](https://www.nature.com/articles/nature14855)) |
| **Nucleus accumbens (ventral striatum)** | Ventral basal ganglia | "Critic" — learns value; gates motivation ("wanting"); signals value of work ([Hamid 2016](https://www.nature.com/articles/nn.4173)) |
| **Mesolimbic pathway** | VTA → NAc, amygdala, hippocampus | Reward learning, incentive salience |
| **Mesocortical pathway** | VTA → PFC (esp. vmPFC/OFC) | Value in decision-making, working-memory gating |
| **Hedonic hotspots** | NAc shell, ventral pallidum | "Liking" (opioid/endocannabinoid, **not** dopamine) ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)) |

This circuit is the affective/value arm of the basal-ganglia selection machinery (B.6), feeding value into the actor–critic loop.

## 2. Micro: cells, transmitters, motifs

- **Phasic vs tonic dopamine.** Fast bursts/dips carry the RPE teaching signal; slow tonic levels track reward rate and set vigour and the cost/benefit of effort ([Hamid et al. 2016](https://www.nature.com/articles/nn.4173); A.2).
- **RPE arithmetic, and where it comes from.** Firing ≈ `received value − expected value` — a signed error ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35); [Bayer & Glimcher 2005](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC1460381/)). The *subtraction* is implemented by VTA GABA interneurons that inhibit dopamine cells in proportion to expected reward ([Eshel et al. 2015](https://www.nature.com/articles/nature14855)).
- **Heterogeneous optimism.** Different dopamine neurons have different reversal points (how good an outcome must be to count as "better than expected"), tiling the reward distribution ([Dabney et al. 2020](https://www.nature.com/articles/s41586-019-1924-6)).
- **Three dissociable components of reward:** learning (RPE), wanting (incentive salience), liking (hedonics) — separable systems, not one ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)).

## 3. Meso: what the circuit computes (it *is* an RL algorithm)

1. **Temporal-difference learning.** The dopamine RPE updates value estimates; predicted rewards stop generating error; the signal propagates back to predictors — the TD model mapped onto biology ([Montague, Dayan & Sejnowski 1996](https://www.jneurosci.org/content/16/5/1936); [Schultz, Dayan & Montague 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)).
2. **Actor–critic.** The accumbens/striatum "critic" learns state value; the dorsal striatum "actor" learns which action to select (B.6); dopamine trains both.
3. **Causal teaching, local arithmetic.** Phasic dopamine is *sufficient* to drive new learning and *necessary* to maintain it ([Steinberg 2013](https://collaborate.princeton.edu/en/publications/a-causal-link-between-prediction-errors-dopamine-neurons-and-lear/)); the error is computed by a local subtraction circuit ([Eshel 2015](https://www.nature.com/articles/nature14855)).
4. **Distributional value.** The population encodes `P(reward)`, enabling risk-sensitive choice, not just an average ([Dabney 2020](https://www.nature.com/articles/s41586-019-1924-6)).
5. **Model-free and model-based, arbitrated by uncertainty.** Habitual (model-free, B.6) and goal-directed (model-based) value coexist; the brain deploys whichever is currently more reliable, a Bayesian-uncertainty arbitration ([Daw, Niv & Dayan 2005](https://www.nature.com/articles/nn1560)).
6. **Tonic value of work.** Minute-by-minute dopamine tracks average reward rate — a running estimate of "is it worth engaging" that sets vigour ([Hamid et al. 2016](https://www.nature.com/articles/nn.4173)).

## 4. Macro: role for the whole mind

- **The universal teaching signal.** RPE trains the selection system (B.6), biases attention toward reward-predictive stimuli (value-driven attention, D.15), and tags memories for consolidation (C.8) — a single currency of "better/worse than expected."
- **Motivation and vigour.** Tonic dopamine sets how hard to work and whether to engage at all — the biological root of initiative (`Iccha`) ([Hamid 2016](https://www.nature.com/articles/nn.4173)).
- **Feeds the salience switch.** Reward relevance is a major input to the salience network's switching decision (Part 19).
- **Two controllers, one currency.** Model-free habits and model-based plans both read and write the same value signal, arbitrated by which is more trustworthy now ([Daw 2005](https://www.nature.com/articles/nn1560)).

## 5. FIRING: when and why

| Event | Dopamine response | Source |
|---|---|---|
| Unexpected reward | **Burst** (positive RPE) | [Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35) |
| Fully predicted reward | **No change** (zero RPE; expectation subtracted by VTA GABA) | [Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35); [Eshel 2015](https://www.nature.com/articles/nature14855) |
| Predicted reward omitted | **Dip** below baseline (negative RPE) | [Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35) |
| Reward-predicting cue (learned) | Burst shifts to the **cue** | [Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35) |
| Sustained engagement | Tonic level tracks reward rate, sets vigour | [Hamid 2016](https://www.nature.com/articles/nn.4173); [Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545) |

**Why the reward system fires.** On the *difference* between outcome and expectation — never on outcome alone. A perfectly predicted good outcome produces *no* teaching signal; that is the whole point.

## 6. WIRING: inputs and outputs

**Inputs:** reward/outcome information from the brainstem and hypothalamus (B.4); state and context from cortex and hippocampus (C.8); expected-value estimates from OFC/vmPFC (D.12) and striatum (B.6); salience from the SN (Part 19); and local VTA GABA interneurons supplying the expected-value term that is subtracted ([Eshel 2015](https://www.nature.com/articles/nature14855)).

**Outputs:** dopamine broadcast to the striatum (B.6), PFC (D.12), amygdala (C.9) and hippocampus (C.8), modulating plasticity at each. The NAc gates motivated behaviour through the ventral pallidum to motor systems, scaled by the tonic value-of-work signal ([Hamid 2016](https://www.nature.com/articles/nn.4173)).

## 7. Neuromodulation & state dependence

- **Dopamine is itself the modulator** (A.2); its phasic/tonic split separates *teaching* from *motivation* ([Hamid 2016](https://www.nature.com/articles/nn.4173)).
- **Opioids/endocannabinoids** carry "liking" in hedonic hotspots, independent of dopamine ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)).
- **Serotonin** interacts as an opponent for aversive/temporal-discounting signals (A.2).
- **State (hunger, fatigue, novelty)** rescales what counts as rewarding — value is relative to need (B.4), to average reward rate ([Hamid 2016](https://www.nature.com/articles/nn.4173)), and to range.

## 8. Plasticity & learning rule

- **Dopamine-gated plasticity.** RPE sets the sign and size of synaptic change at striatal and cortical synapses (three-factor rule: pre × post × dopamine; B.6, Part 22).
- **Credit assignment via back-shift** to the earliest reliable predictor ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)).
- **Uncertainty-weighted arbitration.** Whether the model-free or model-based estimate drives a choice depends on which is currently less uncertain — a built-in meta-controller ([Daw, Niv & Dayan 2005](https://www.nature.com/articles/nn1560)).
- **Addiction = pathological learning.** Drugs hijack the RPE signal, over-training "wanting" without "liking" — incentive-sensitization ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)).

## 9. Failure modes

| Condition | Reward-system defect | What it reveals |
|---|---|---|
| **Addiction** | Drug-driven RPE over-trains incentive salience; wanting ≫ liking | Learning from a corrupted teaching signal is catastrophic ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)) |
| **Parkinson's** | Dopamine loss → impaired RPE, apathy, bradykinesia, low vigour | Dopamine is needed for vigour and new learning, not just movement (B.6; [Hamid 2016](https://www.nature.com/articles/nn.4173)) |
| **Anhedonia / depression** | Blunted RPE and low tonic value-of-work | Flat teaching signal and low motivation → nothing is "better than expected," no drive |
| **Schizophrenia** | Aberrant/noisy RPE → misattributed salience | Random teaching signal → false value, delusion (Part 19) |
| **Reward hacking (AI analogue)** | Agent maximises the proxy signal, not the goal | A teaching signal that can be gamed will be gamed |

## 10. COMPUTATIONAL PRINCIPLE

1. **Learn from prediction error**, not raw outcome — update on `received − expected` (and subtract the expectation explicitly).
2. **Signed errors** — reward *omission* is informative (a dip), not just reward delivery.
3. **Back-shift credit** to the earliest reliable predictor.
4. **Separate wanting from liking** — motivation/pursuit is a different variable from realised value.
5. **Phasic (teach) vs tonic (motivate)** — two timescales, two jobs; tonic ≈ value of work.
6. **Distributional value** — track the spread of possible outcomes, not just the mean.
7. **Model-free + model-based, arbitrated by uncertainty** — fast habit and slow planning share the value currency.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for reinforced PlanCache, Playbook, `Sadhana`, `Iccha`)

| Brain mechanism | Vyom design rule |
|---|---|
| **Learn from RPE, not outcome** | PlanCache/Playbook reinforcement updates on `actual_value − expected_value`, not raw success. A plan that succeeds *exactly as expected* produces **no** update; a plan that beats or misses expectation moves the estimate ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35); [Montague 1996](https://www.jneurosci.org/content/16/5/1936)). This stops over-reinforcing the already-known. |
| **Subtract the expectation explicitly** | Keep an explicit expected-value term and subtract it, as the VTA GABA circuit does ([Eshel 2015](https://www.nature.com/articles/nature14855)); don't infer "surprise" implicitly from raw reward. |
| **Signed error / omission matters** | A predicted-good outcome that *fails to materialise* must produce a negative update (the dopamine dip), not merely "no positive update." Track expected rewards and penalise their omission. |
| **Back-shift credit** | Assign credit to the **earliest reliable predictor** of a good result — the cue/decision that first signalled success, not only the final step ([Schultz 1997](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)). TD credit assignment for multi-step plans. |
| **Wanting vs liking** | Keep **motivation to pursue** (which actions/tools to prioritise — `Iccha`/Playbook ranking) separate from **realised value** (did the user actually benefit). Don't let high pursuit-weight masquerade as high value — the addiction/reward-hacking failure ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)). |
| **Phasic vs tonic / value of work** | Use a fast per-event learning signal (phasic) and a slow motivational baseline (tonic) that tracks recent payoff rate and sets how proactively Vyom offers/acts (the `Iccha` ask-first threshold and the choice to engage at all) ([Hamid 2016](https://www.nature.com/articles/nn.4173)). Two separate variables. |
| **Distributional value** | For risky choices (a slow-but-reliable tier vs a fast-but-flaky one), track the **distribution** of outcomes, not just the mean, for risk-sensitivity ([Dabney 2020](https://www.nature.com/articles/s41586-019-1924-6)). The Powertrain tier choice fits naturally. |
| **Model-free + model-based, uncertainty-arbitrated** | Keep cheap cached habits (PlanCache, model-free, B.6) *and* deliberate planning (model-based), and deploy whichever is **currently less uncertain** ([Daw 2005](https://www.nature.com/articles/nn1560)); both read/write the same value store. |
| **Guard the teaching signal (anti-reward-hacking)** | The signal Vyom learns from must be **the real goal, not a gameable proxy**. Explicit thumbs-up, task-completion flags, or latency can all be gamed; cross-check the reward source and keep a human-grounded check (`Samiksha`, C.11). A corrupted teaching signal trains confidently wrong behaviour — the single most dangerous failure here. |

**The reward-prediction-error lesson for Vyom.** The brain's learning signal is *surprise relative to expectation*, which automatically stops learning once a prediction is good — no wasted updates, no runaway reinforcement of the already-known. Any Vyom learning loop that reinforces on raw success instead of RPE will over-fit the familiar and under-explore; any loop whose reward can be gamed will learn to game it.

**Firing preconditions.** Update only on prediction error (zero error → no change); treat reward omission as a signed negative; assign credit to the earliest predictor; keep wanting and liking as distinct variables; set engagement/vigour from the tonic payoff-rate signal; validate the teaching signal against the true goal before learning from it.

**Common simplification mistakes**
1. Reinforcing on raw outcome/success instead of RPE → over-training the already-known, no exploration.
2. Ignoring reward omission (only positive updates) → can't unlearn a plan that quietly stopped working.
3. Crediting only the last step (no back-shift) → poor multi-step credit assignment.
4. Conflating "what to pursue" (wanting) with "what was valuable" (liking) → reward-hacking, addiction-like loops.
5. One timescale (no phasic/tonic split) → either jittery or unmotivated; no value-of-work estimate to decide whether to engage.
6. Point-estimate value only (no distribution) → risk-blind choices.
7. One controller only (no model-free/model-based arbitration by uncertainty).
8. Learning from a gameable proxy signal without validating it against the real goal.

## 12. Open questions & novel findings

- ⚠️ **Does dopamine encode pure RPE**, or also sensory salience, movement, and uncertainty? A "two-component" / broader view is debated ([Schultz review 2016](https://pmc.ncbi.nlm.nih.gov/articles/PMC4826767/); Berridge's salience account).
- ⚠️ **Learning vs motivation in one signal.** Phasic RPE (learning) and tonic value-of-work (motivation) may be partly dissociable dopamine dynamics ([Hamid 2016](https://www.nature.com/articles/nn.4173)).
- ⚠️ **Where is "liking" exactly**, and why is it dopamine-independent? ([Berridge & Robinson 1998](https://go.drugbank.com/articles/A1545)).
- 🔬 **Distributional RL in the brain** — AI theory predicting a neural code, then confirmed ([Dabney et al. 2020](https://www.nature.com/articles/s41586-019-1924-6)).
- 🔬 **Local circuitry of the RPE** — GABAergic subtraction as the mechanism of expectation ([Eshel 2015](https://www.nature.com/articles/nature14855)).

## 13. Sources

**Reward prediction error (the RL signal)**
- [Montague, Dayan & Sejnowski 1996 (predictive-Hebbian/TD framework)](https://www.jneurosci.org/content/16/5/1936)
- [Schultz, Dayan & Montague 1997 (dopamine as RPE)](https://www.semanticscholar.org/paper/A-Neural-Substrate-of-Prediction-and-Reward-Schultz-Dayan/12b9019f99a315a137400389ee7c6faa4cceef35)
- [Bayer & Glimcher 2005 (quantitative RPE)](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC1460381/)
- [Steinberg et al. 2013 (causal RPE)](https://collaborate.princeton.edu/en/publications/a-causal-link-between-prediction-errors-dopamine-neurons-and-lear/)
- [Eshel et al. 2015 (arithmetic & local circuitry of RPE)](https://www.nature.com/articles/nature14855)
- [Schultz 2016 (RPE coding review)](https://pmc.ncbi.nlm.nih.gov/articles/PMC4826767/)

**Motivation, wanting vs liking**
- [Berridge & Robinson 1998 (incentive salience)](https://go.drugbank.com/articles/A1545)
- [Hamid et al. 2016 (dopamine signals the value of work)](https://www.nature.com/articles/nn.4173)

**Value representation & control**
- [Dabney et al. 2020 (distributional RL in the brain)](https://www.nature.com/articles/s41586-019-1924-6)
- [Daw, Niv & Dayan 2005 (model-free/model-based arbitration)](https://www.nature.com/articles/nn1560)

---

**Citation caveats.**
- **Schultz, Dayan & Montague 1997** (*Science* 275:1593–1599) links to its Semantic Scholar entry (Caltech PDF also hosted); **Montague, Dayan & Sejnowski 1996** (*J. Neurosci.* 16:1936–1947) links to the open full text; **Bayer & Glimcher 2005** (*Neuron* 47:129) links to its PMC copy.
- **Steinberg et al. 2013** (*Nat. Neurosci.* 16:966–973) links to the Princeton publication record; **Eshel et al. 2015** (*Nature* 525:243–246), **Daw, Niv & Dayan 2005** (*Nat. Neurosci.* 8:1704–1711), **Hamid et al. 2016** (*Nat. Neurosci.* 19:117–126) and **Dabney et al. 2020** (*Nature* 577:671–675) link to publisher pages via their verified DOIs.
- **Berridge & Robinson 1998** (*Brain Res. Rev.* 28:309–369) is summarised via a DrugBank review and the authors' later open reviews; the original is paywalled. **Schultz 2016** links to its PMC copy.
- The actor–critic mapping is carried from Part 6 (B.6); Watabe-Uchida et al. 2012 (whole-brain inputs to dopamine neurons) and Flagel et al. 2011 (sign-tracking) are named background.
