# Brain research study: part-by-part dossiers

A sourced, part-by-part study of the human brain, written to guide Vyom's faculty-by-faculty brain redevelopment (see [`../BRAIN.md`](../BRAIN.md)). Each part is a standalone dossier, and every claim links to its source.

## Method

- Live web research, using authoritative sources only: peer-reviewed papers and reviews, textbook-grade references (e.g. Purves *Neuroscience* on the NCBI Bookshelf, Scholarpedia), and NIH/NCBI.
- Each part works from small to large scale: molecular/cellular → microcircuit → systems/network.
- Markers used in the text:
  - ⚠️ marks a debated or contested claim, with both sides cited.
  - 🔬 marks a recent or cutting-edge finding.
- Each file ends with a **Caveats** note. It lists claims cited from abstracts, summaries or secondary sources rather than from the full text.
- The study was written **one part at a time**. It is **complete**: all 24 parts plus the synthesis (Parts 15–24 and the synthesis landed in `a1bc26c`, 2026-10-03).

## Dossier template (the same 13 sections in every part)

1. **Identity & location**: structure, anatomy, subdivisions
2. **Micro**: cell types, transmitters/receptors, microcircuit motifs
3. **Meso**: what the local circuit computes; how information is represented
4. **Macro**: role for the whole mind; large-scale network membership
5. **FIRING**: when and why it activates; baseline vs evoked; timescale
6. **WIRING**: inputs (afferents) and outputs (efferents)
7. **Neuromodulation & state-dependence**
8. **Plasticity & learning rule**
9. **Failure modes**: lesions and disorders, and what they reveal
10. **COMPUTATIONAL PRINCIPLE**
11. **SOFTWARE-REPLICATION NOTES**: freshness and timing, firing preconditions, common simplification mistakes, mapping to Vyom
12. **Open questions / novel findings**
13. **Sources**

## Status

| # | Part | File | Status |
|---|---|---|---|
| 01 | A.1 The neuron & synapse (+ glia) | [01-neuron-synapse-glia.md](01-neuron-synapse-glia.md) | ✅ Done |
| 02 | A.2 Neurotransmitter & neuromodulator systems | [02-neurotransmitters-neuromodulators.md](02-neurotransmitters-neuromodulators.md) | ✅ Done |
| 03 | B.3 Brainstem & Reticular Activating System | [03-brainstem-ras.md](03-brainstem-ras.md) | ✅ Done |
| 04 | B.4 Hypothalamus | [04-hypothalamus.md](04-hypothalamus.md) | ✅ Done |
| 05 | B.5 Thalamus | [05-thalamus.md](05-thalamus.md) | ✅ Done |
| 06 | B.6 Basal ganglia | [06-basal-ganglia.md](06-basal-ganglia.md) | ✅ Done |
| 07 | B.7 Cerebellum | [07-cerebellum.md](07-cerebellum.md) | ✅ Done |
| 08 | C.8 Hippocampus & medial temporal lobe | [08-hippocampus-mtl.md](08-hippocampus-mtl.md) | ✅ Done |
| 09 | C.9 Amygdala | [09-amygdala.md](09-amygdala.md) | ✅ Done |
| 10 | C.10 Insula | [10-insula.md](10-insula.md) | ✅ Done |
| 11 | C.11 Cingulate cortex / ACC | [11-cingulate-acc.md](11-cingulate-acc.md) | ✅ Done |
| 12 | D.12 Prefrontal cortex (dlPFC, vmPFC/OFC, vlPFC, frontopolar) | [12-prefrontal-cortex.md](12-prefrontal-cortex.md) | ✅ Done |
| 13 | D.13 Sensory cortices (visual, auditory, somatosensory, olfactory) | [13-sensory-cortices.md](13-sensory-cortices.md) | ✅ Done |
| 14 | D.14 Motor system (M1, premotor, SMA/pre-SMA) | [14-motor-system.md](14-motor-system.md) | ✅ Done |
| 15 | D.15 Parietal cortex (attention, spatial integration, TPJ / theory of mind) | [15-parietal-attention.md](15-parietal-attention.md) | ✅ Done |
| 16 | D.16 Temporal cortex & semantic memory (object/face recognition) | [16-temporal-semantic-memory.md](16-temporal-semantic-memory.md) | ✅ Done |
| 17 | D.17 Language network (Broca, Wernicke, arcuate fasciculus) | [17-language-areas.md](17-language-areas.md) | ✅ Done |
| 18 | E.18 Default Mode Network (self, autobiography, mind-wandering, prospection) | [18-default-mode-network.md](18-default-mode-network.md) | ✅ Done |
| 19 | E.19 Large-scale networks & their switching (Salience, Central-Executive, Dorsal/Ventral Attention) | [19-brain-networks-switching.md](19-brain-networks-switching.md) | ✅ Done |
| 20 | E.20 Reward circuit (VTA–nucleus accumbens–PFC) & reinforcement learning | [20-reward-system.md](20-reward-system.md) | ✅ Done |
| 21 | E.21 Sleep architecture & memory consolidation (replay, pruning) | [21-sleep-memory.md](21-sleep-memory.md) | ✅ Done |
| 22 | E.22 Neuroplasticity & learning rules (Hebbian, STDP, homeostatic, predictive coding) | [22-learning-plasticity.md](22-learning-plasticity.md) | ✅ Done |
| 23 | E.23 Consciousness & global integration (GWT, IIT, predictive processing / free energy) | [23-consciousness.md](23-consciousness.md) | ✅ Done |
| 24 | E.24 Cross-cutting principles (predictive brain, oscillations & binding, gain control & attention, freshness of representations) | [24-big-picture-principles.md](24-big-picture-principles.md) | ✅ Done (13 cross-cutting principles + Sources, not the region template) |
| — | **SYNTHESIS**: the 10–15 deepest cross-cutting design principles, plus the parts most often missing or mis-modelled in AI cognitive architectures | [00-synthesis.md](00-synthesis.md) | ✅ Done (principles → AI failure modes → priority order, not the region template) |

## Where the Vyom blueprints are

Most parts end §11 with a table mapping brain mechanisms to a Vyom module.

| Vyom module / concept | Blueprint |
|---|---|
| Freshness Contract (timestamped percepts; extrapolate or re-sample, never serve stale data as "now") | [01](01-neuron-synapse-glia.md), [04](04-hypothalamus.md), [07](07-cerebellum.md), [10](10-insula.md), [13](13-sensory-cortices.md) (§11 in each) |
| Firing Contract (salience-gated, default-closed) | [01](01-neuron-synapse-glia.md), [05](05-thalamus.md), [11](11-cingulate-acc.md) (§11) |
| `Dwar` (thalamic gate, Phase 1) | [05 §11](05-thalamus.md) |
| `Bhaav` (neuromodulation layer: NE / ACh / 5-HT / arousal) | [02 §11](02-neurotransmitters-neuromodulators.md) |
| Arousal / state layer (wake, idle, consolidation; alarm bypass) | [03 §11](03-brainstem-ras.md) |
| Needs / homeostatic controller (measured vs predicted state) | [04 §11](04-hypothalamus.md) |
| Selection, habits, PlanCache, Playbook, stop path | [06 §11](06-basal-ganglia.md) |
| `Sanchalan` (cerebellar predict–compare–correct loop) | [07 §11](07-cerebellum.md) |
| `Smriti` / `Manthan` / `Sadhana` (memory, consolidation, self-training) | [08 §11](08-hippocampus-mtl.md) |
| `Dhyaan` + `Kavach` (relevance, valence, threat) | [09 §11](09-amygdala.md) |
| `Jagat` + `Dhyaan` (interoception, mode switch, error awareness) | [10 §11](10-insula.md) |
| `Nirnay` / `Samiksha` / `Bodh` / Powertrain (expected value of control) | [11 §11](11-cingulate-acc.md) |
| Planner, working memory, `Dharma`, metacognition | [12 §11](12-prefrontal-cortex.md) |
| `Jagat` / `Netra` / `Vaani` (perception) | [13 §11](13-sensory-cortices.md) |
| `Kara` (desktop automation via cua) | [14 §11](14-motor-system.md) |
| `Dhyaan` (priority map: salience × relevance), user-model / theory of mind | [15 §11](15-parietal-attention.md) |
| `Gyan` / `Smriti` / `Netra` (semantic memory, recognition) | [16 §11](16-temporal-semantic-memory.md) |
| `Vaani` (generation, self-check; fluency ≠ truth) | [17 §11](17-language-areas.md) |
| `Antahkarana` / `Manthan` / `Kaal` / self-model (internal mode, prospection) | [18 §11](18-default-mode-network.md) |
| Mode switch / the steering wheel (`Dhyaan`/`Kavach` salience network, Powertrain `Route`, planner CEN) | [19 §11](19-brain-networks-switching.md) |
| Reinforced PlanCache, Playbook, `Sadhana`, `Iccha` (reward prediction error) | [20 §11](20-reward-system.md) |
| `Manthan` staged consolidation, `Smriti`→`Gyan`, pruning | [21 §11](21-sleep-memory.md) |
| Every learning loop (error-driven, gated, paired with pruning) | [22 §11](22-learning-plasticity.md) |
| Integration layer / one global state / honest self-report | [23 §11](23-consciousness.md) |
| System-wide principles (predict, freshness, gating, arbitration, degradation) | [24](24-big-picture-principles.md), [synthesis](00-synthesis.md) |
