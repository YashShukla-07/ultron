# Part 08 · C.8: Hippocampus & medial temporal lobe (episodic memory, spatial maps, consolidation)

> Brain-research study for Vyom's brain redevelopment. This is Part 8 of 24. The method and the 13-section template are described in [README.md](README.md). This part is the source for Vyom's `Smriti` (episodic + semantic memory), `Manthan` (idle consolidation) and `Sadhana` (self-training) subsystems.

**The core idea.** The hippocampus doesn't store your memories the way a database stores rows. It stores an **index**: a sparse code that binds together the cortical pieces of one experience (what, where and when). Replaying that index later reactivates the whole experience (Teyler & DiScenna 1986; [Teyler & Rudy 2007](https://onlinelibrary.wiley.com/doi/abs/10.1002/hipo.20350)).

It learns **fast and in one shot**. It hands memories to the neocortex **slowly**, by interleaved replay during rest and sleep, so new learning doesn't overwrite old knowledge ([McClelland, McNaughton & O'Reilly 1995](https://www.semanticscholar.org/paper/Why-there-are-complementary-learning-systems-in-the-McClelland-McNaughton/2ebf18e7892e660a833152ddc6cf8f1d21a7b881)).

Three details matter most for Vyom:

- Every hippocampal memory is **bound to its own time and context** (time cells, place cells), so a recalled episode always means "this was true *then*".
- Which experiences get kept is decided by a **tag set right after the event** ([Yang & Buzsáki 2024](https://www.science.org/doi/10.1126/science.adk8261)).
- **Recalling a memory makes it editable again** ([Nader, Schafe & LeDoux 2000](https://www.nature.com/articles/35021052)).

---

## 1. Identity & location

**Where it is.** The medial temporal lobe (MTL) contains:

- the **hippocampus proper**: dentate gyrus (DG), CA3, CA2, CA1, subiculum;
- the **entorhinal cortex (EC)**: the gateway in and out;
- the **perirhinal cortex**, which carries mainly "what" (objects);
- the **parahippocampal cortex**, which carries mainly "where" (scenes and context).

**Founding evidence.** Bilateral MTL resection in patient H.M. and others produced a lasting inability to form new memories, while intellect and older memories were spared. Memory turned out to live in a **specific system** ([Scoville & Milner 1957](https://www.semanticscholar.org/paper/LOSS-OF-RECENT-MEMORY-AFTER-BILATERAL-HIPPOCAMPAL-Scoville-Milner/2f8076fc67dc88bb34df176b1e01d7482cc8a782)).

**Episodic vs semantic memory.** Children with early hippocampal damage have severe **episodic** amnesia but relatively **preserved semantic** knowledge. They can't remember their day, yet they learn facts at school ([Vargha-Khadem et al. 1997](https://www.science.org/doi/10.1126/science.277.5324.376)).

## 2. Micro: cell types, transmitters, motifs

**The circuit, in order** ([Leutgeb et al. 2007](https://www.science.org/doi/10.1126/science.1135801)):

- **EC layer II → DG.**
- **DG granule cells** are sparse-firing and perform **pattern separation**: similar inputs get turned into distinct codes.
- **DG → CA3.** CA3's dense recurrent collaterals make it an **autoassociative network** that performs **pattern completion**: a partial cue retrieves the whole pattern.
- **CA3 → CA1.** CA1 also receives a **direct EC layer III input**, so it can compare memory against the current input.
- **CA1 → subiculum → deep EC**, which sends output back to neocortex.

**Pattern separation, demonstrated** ([Leutgeb 2007](https://www.science.org/doi/10.1126/science.1135801)):
- Small changes to an environment substantially reshaped the correlated firing of **DG** granule cells.
- Larger changes recruited entirely **new CA3 cell populations**.

**Specialised cell types**

| Cell type | What it encodes | Source |
|---|---|---|
| **Place cells** | Location | O'Keefe & Dostrovsky 1971 |
| **Grid cells (EC)** | Hexagonal metric for space | [Hafting et al. 2005](https://www.nature.com/articles/nature03721) |
| **Time cells** | Each successive moment of an experience | [MacDonald et al. 2011](https://www.semanticscholar.org/paper/Hippocampal-%E2%80%9CTime-Cells%E2%80%9D-Bridge-the-Gap-in-Memory-MacDonald-Lepage/074650ae53bbaef3b017b6ec871f74885283d521) |
| **Human "concept cells"** | A person or landmark, invariant across photos and even written names | [Quiroga et al. 2005](https://www.nature.com/articles/nature03687) |
| **Boundary / event cells** (human MTL) | Fire at event boundaries; predict whether the event is encoded | [Zheng, Schjetnan & Rutishauser 2022](https://www.nature.com/articles/s41593-022-01020-w) |

## 3. Meso: what the local circuit computes

**1. Indexing.** The hippocampus captures the pattern of neocortical activity produced by an experience. Reactivating the index re-creates that pattern ([Teyler & Rudy 2007](https://onlinelibrary.wiley.com/doi/abs/10.1002/hipo.20350)).

**2. Separate on write, complete on read.**
- DG keeps similar experiences distinct.
- CA3 retrieves a whole memory from a fragment ([Leutgeb 2007](https://www.science.org/doi/10.1126/science.1135801)).

**3. Event segmentation.** Continuous experience is cut into episodes at cognitive boundaries. Boundary-cell responses **predict whether something will be remembered**, and boundary timepoints are **reinstated during recall** ([Zheng 2022](https://www.nature.com/articles/s41593-022-01020-w)).

**4. A predictive map.** The hippocampus represents each state in terms of the states likely to **follow** it (the **successor representation**). Grid cells provide a compact, low-dimensional basis for that map ([Stachenfeld, Botvinick & Gershman 2017](https://www.semanticscholar.org/paper/The-hippocampus-as-a-predictive-map-Stachenfeld-Botvinick/1fe70364ca7c7cf3b5008969518fd3257e62a232)). In this view the hippocampus stores **transition statistics**, not only items.

**5. Replay and preplay.**
- During **sharp-wave ripples (SWRs)**, place-cell sequences replay compressed forward and reverse, and are recombined into new possible trajectories ([Buzsáki 2015](https://onlinelibrary.wiley.com/doi/full/10.1002/hipo.22488)).
- Before a navigational choice, sequences **depict future paths** to remembered goals ([Pfeiffer & Foster 2013](https://www.nature.com/articles/nature12112)).
- The memory system is therefore also a **planning simulator**.

## 4. Macro: role for the whole mind

- **Episodic memory.** The what, where and when of personal experience ([Scoville & Milner 1957](https://www.semanticscholar.org/paper/LOSS-OF-RECENT-MEMORY-AFTER-BILATERAL-HIPPOCAMPAL-Scoville-Milner/2f8076fc67dc88bb34df176b1e01d7482cc8a782); [Vargha-Khadem 1997](https://www.science.org/doi/10.1126/science.277.5324.376)).
- **Imagination and prospection.** Amnesic patients with hippocampal damage **cannot imagine new experiences**. What they produce is fragmented and lacks a coherent spatial scene ([Hassabis et al. 2007](https://www.pnas.org/doi/10.1073/pnas.0610561104)). Remembering the past and constructing the future use the **same machinery**.
- **Complementary learning systems** ([McClelland 1995](https://www.semanticscholar.org/paper/Why-there-are-complementary-learning-systems-in-the-McClelland-McNaughton/2ebf18e7892e660a833152ddc6cf8f1d21a7b881)): hippocampus = fast, sparse, pattern-separated; neocortex = slow, distributed, extracts general structure from interleaved replay.
- **A cognitive map** of space and of abstract task structure ([Stachenfeld 2017](https://www.semanticscholar.org/paper/The-hippocampus-as-a-predictive-map-Stachenfeld-Botvinick/1fe70364ca7c7cf3b5008969518fd3257e62a232)).
- **Default-mode network membership.** The hippocampus is a core DMN node (self, autobiography, future thinking — Part 18), wired to the subcortical arousal network through the VTA (Edlow 2024, cross-ref B.3).

## 5. FIRING: when and why

| Activity | When | What it does | Timescale |
|---|---|---|---|
| **Theta (~4–10 Hz)** with place/time-cell sequences | Active exploration, encoding (high ACh) | Online coding of position and time | Seconds per traversal |
| **One-shot place-field formation (BTSP)** | A dendritic plateau during a novel experience | A new field forms in one trial from inputs active seconds before and after ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846), A.1) | Seconds |
| **Awake SWRs** | Pauses, reward consumption | **Tag** experiences. Events followed by ~5–20 awake SWRs are replayed in sleep and consolidated; events with few or none are not ([Yang et al. 2024](https://www.science.org/doi/10.1126/science.adk8261)) | ~50–150 ms bursts |
| **Sleep SWRs** | NREM sleep | Compressed replay → consolidation. Suppressing them impairs memory ([Girardeau 2009](https://www.nature.com/articles/nn.2384)); prolonging them improves memory ([Fernández-Ruiz 2019](https://www.science.org/doi/10.1126/science.aax0758)) | ms bursts across hours |
| **Boundary-cell firing** | Event transitions | Segments episodes ([Zheng 2022](https://www.nature.com/articles/s41593-022-01020-w)) | Per boundary |
| **Representational drift** | Across days | The cells coding a familiar place change daily. Only the ~15–25% overlap keeps stable fields, and that is enough to preserve the map ([Ziv et al. 2013](https://www.nature.com/articles/nn.3329)) | Days to weeks |

## 6. WIRING: inputs and outputs

**Inputs**
- **Neocortex via EC.** Perirhinal ("what") and parahippocampal ("where") streams, from all association cortex.
- **Medial septum.** ACh and GABA; paces theta.
- **VTA dopamine.** Novelty triggers a polysynaptic hippocampus → VTA path, and dopamine released back into the hippocampus enhances LTP. This **hippocampal–VTA loop** controls entry into long-term memory ([Lisman & Grace 2005](https://www.sciencedirect.com/science/article/pii/S0896627305003971)).
- **Locus coeruleus.** LC neurons co-release **dopamine** in the hippocampus to consolidate everyday memories after a novel event ([Takeuchi et al. 2016](https://www.nature.com/articles/nature19325)).
- **Amygdala.** Emotional tagging (Part 9).

**Outputs**
- CA1 → subiculum → EC → neocortex, which **reinstates the content** ([Teyler & Rudy 2007](https://onlinelibrary.wiley.com/doi/abs/10.1002/hipo.20350)).
- **Prefrontal cortex.** The hippocampus drives an immature PFC engram at the moment of learning and supports its maturation over weeks ([Kitamura et al. 2017](https://www.science.org/doi/abs/10.1126/science.aam6808)).
- **Fornix → mammillary bodies → anterior thalamus** (the Papez circuit), plus outputs to nucleus accumbens and hypothalamus.
- During SWRs, its output reaches a **wide area** of cortex and subcortex ([Buzsáki 2015](https://onlinelibrary.wiley.com/doi/full/10.1002/hipo.22488)).

## 7. Neuromodulation & state dependence

- **ACh switches mode.** High ACh (waking, theta) favours **encoding**; low ACh (NREM, SWRs) favours **retrieval and consolidation** ([Hasselmo 2006](https://www.semanticscholar.org/paper/The-role-of-acetylcholine-in-learning-and-memory-Hasselmo/31a3d918b2d83daba061eebea977852d8ad5360d); A.2).
- **Dopamine gates long-term memory by novelty** ([Lisman & Grace 2005](https://www.sciencedirect.com/science/article/pii/S0896627305003971); [Takeuchi 2016](https://www.nature.com/articles/nature19325)).
- **Brain state decides what happens.** SWRs occur in "offline" states (consummatory behaviour and NREM) and are shaped by many neuromodulators ([Buzsáki 2015](https://onlinelibrary.wiley.com/doi/full/10.1002/hipo.22488)). **NE oscillations** structure the NREM window in which consolidation happens ([Kjaerby et al. 2022](https://www.nature.com/articles/s41593-022-01102-9); A.2).

## 8. Plasticity & learning rule

- **LTP was discovered here** (Bliss & Lømo 1973, A.1).
- **BTSP** gives one-shot, non-Hebbian learning over seconds-wide windows ([Bittner 2017](https://www.science.org/doi/10.1126/science.aan3846)).
- **Synaptic tagging and capture.** Weak memories survive if a strong or novel event happens nearby in time ([Frey & Morris 1997](https://www.nature.com/articles/385533a0), A.1).
- **Memory allocation by excitability.**
  - Memories encoded close in time (within a day, not across a week) share a neural ensemble, so recalling one makes recalling the other more likely ([Cai et al. 2016](https://www.nature.com/articles/nature17955)).
  - A delayed **CCR5** increase 12–24 h after encoding **closes** that linking window ([CCR5 2022](https://www.nature.com/articles/s41586-022-04783-1)).
- **Tag, then replay.** Awake SWRs select which experiences get replayed in sleep ([Yang 2024](https://www.science.org/doi/10.1126/science.adk8261)).
- **Systems consolidation.** Memory is encoded in the hippocampus and **immediately (but silently) in PFC**. Over weeks the PFC engram matures and the hippocampal engram loses its role ([Kitamura 2017](https://www.science.org/doi/abs/10.1126/science.aam6808)).
- **Interleaving prevents catastrophic interference** in neocortex ([McClelland 1995](https://www.semanticscholar.org/paper/Why-there-are-complementary-learning-systems-in-the-McClelland-McNaughton/2ebf18e7892e660a833152ddc6cf8f1d21a7b881)).
- **Reconsolidation.** A retrieved memory becomes **labile** and must be re-stabilised (needs new protein synthesis). Blocking that window erases it; blocking without retrieval doesn't ([Nader, Schafe & LeDoux 2000](https://www.nature.com/articles/35021052)). **Every recall is a rewrite opportunity.**
- ⚠️ **Adult neurogenesis is contested.** Undetectable in adults ([Sorrells et al. 2018](https://www.nature.com/articles/nature25975)); proliferating progenitors found up to age 78 by single-nucleus sequencing ([Dumitru et al. 2025, *Science*](https://www.science.org/doi/10.1126/science.adu9575)).

## 9. Failure modes

| Condition | What breaks | What it reveals |
|---|---|---|
| **H.M. / bilateral MTL lesion** | No new episodic memories; old memories, intellect and skills spared ([Scoville & Milner 1957](https://www.semanticscholar.org/paper/LOSS-OF-RECENT-MEMORY-AFTER-BILATERAL-HIPPOCAMPAL-Scoville-Milner/2f8076fc67dc88bb34df176b1e01d7482cc8a782)) | The hippocampus is the **writer**, not the long-term warehouse |
| **Developmental amnesia** | Episodic memory severely impaired; semantic learning largely preserved ([Vargha-Khadem 1997](https://www.science.org/doi/10.1126/science.277.5324.376)) | Facts can be learned slowly by cortex without an episodic index |
| **Hippocampal amnesia & imagination** | Imagined scenes are fragmented ([Hassabis 2007](https://www.pnas.org/doi/10.1073/pnas.0610561104)) | The same machinery constructs futures |
| **Ripple disruption** | Consolidation fails ([Girardeau 2009](https://www.nature.com/articles/nn.2384)) | Offline replay is necessary, not a side effect |
| **Alzheimer's risk (APOE-ε4)** | Grid-like EC representations reduced decades before onset ([Kunz et al. 2015](https://www.science.org/doi/10.1126/science.aac8128)); EC is among the earliest tau sites (A.2, Braak) | The **gateway** fails first, starting with spatial and contextual binding |
| **Reconsolidation disruption** | A retrieved memory can be erased ([Nader 2000](https://www.nature.com/articles/35021052)) | Memories aren't read-only; recall reopens them |

## 10. COMPUTATIONAL PRINCIPLE

1. **Content-addressable index.** A sparse key binds distributed content: separate on write (DG), complete on read (CA3).
2. **Complementary learning systems.** Fast one-shot episodic store + slow interleaved semantic learner, linked by offline replay.
3. **Tag at encoding, consolidate selectively.** Novelty and salience (dopamine/LC, awake SWRs) decide what gets replayed and kept.
4. **Episodes segmented at boundaries** and bound to time and context.
5. **Predictive map.** Successor representations support planning; replay and preplay simulate futures.
6. **Reconsolidation.** Retrieval reopens memory for update.
7. **Drifting codes, stable memories.** The population code changes while the information persists.

## 11. SOFTWARE-REPLICATION NOTES (blueprint for `Smriti`, `Manthan`, `Sadhana`)

| Brain mechanism | Vyom design rule |
|---|---|
| **Index, not copy** | Store an episode as a **pointer bundle**: source message IDs, tool outputs, timestamp, context, who/what/where. Don't store a free-floating "fact" detached from its source. Re-derive from the source when needed. |
| **Time & context binding** | Every episodic record carries `t_encoded` and context intrinsically. Recall returns "on 29 Sep at 14:02, while X, the battery read 12% (charging)", **never** "battery is 12%". |
| **Pattern separation on write** | Don't merge near-duplicates that differ in time or context ("battery 9am" vs "battery 3pm"). Dedupe only on **true identity**. |
| **Pattern completion on read, then verify** | A partial cue may return a full episode, but completion is where **false memories** come from. Treat completed recall as a **hypothesis** to check against source or present state. |
| **Event boundaries** | Split episodes at topic/context shifts (new task, long gap, place or device change). Boundaries become retrieval anchors ([Zheng 2022](https://www.nature.com/articles/s41593-022-01020-w)). |
| **Write gate = novelty × salience** | One-shot encoding only for **novel or important** events (the dopamine/LC/BTSP analogue). Routine repeats update statistics, not new episodes. |
| **Tag now, consolidate later** | At encoding time, mark which episodes deserve consolidation (the awake-SWR tag). `Manthan` replays only **tagged** items during idle time ([Yang 2024](https://www.science.org/doi/10.1126/science.adk8261)). |
| **Interleaved consolidation** | When `Sadhana` builds fine-tune/self-training data, **interleave old with new** to avoid catastrophic forgetting ([McClelland 1995](https://www.semanticscholar.org/paper/Why-there-are-complementary-learning-systems-in-the-McClelland-McNaughton/2ebf18e7892e660a833152ddc6cf8f1d21a7b881)). |
| **Temporal linking window** | Link episodes encoded within roughly a day; close the window afterwards ([Cai 2016](https://www.nature.com/articles/nature17955); [CCR5 2022](https://www.nature.com/articles/s41586-022-04783-1)). |
| **Reconsolidation** | When a memory is recalled and the present contradicts it, **update it with provenance and keep the old version**. Don't silently re-assert it, and don't silently overwrite it ([Nader 2000](https://www.nature.com/articles/35021052)). |
| **Predictive map** | Learn transition statistics ("after X the user usually asks Y") so planners and `Kalpana` can simulate likely next states, the way preplay does ([Pfeiffer & Foster 2013](https://www.nature.com/articles/nature12112)). |
| **Drift tolerance** | Embedding models and representations will change. Keep a **stable core** (IDs, sources, timestamps) and re-embed rather than trusting old vectors forever ([Ziv 2013](https://www.nature.com/articles/nn.3329)). |

**The freshness lesson.** In brain terms, the "battery 12%, charging" bug is **recalling an episode and presenting it as a perception**. The hippocampus prevents this by design: episodes are intrinsically bound to their time and context. Present state comes from perception (`Jagat`) plus forward models (B.7), **never** from memory. Rule for `Smriti`: **memory answers "what *was*"; only perception answers "what *is*".** When memory is used as a prior for the present, label it with its age and treat it as a prediction to verify.

**Firing preconditions**
- Encode on **novelty, salience or a boundary**.
- Consolidate **offline, on tagged items only**.
- Retrieve on a cue, and then **reconsolidate** if the present disagrees.

**Common simplification mistakes**
1. Memory as an **append-only log** or a vector DB with no consolidation. Nothing gets distilled, and old knowledge can be overwritten.
2. Storing **derived facts without time or context**. This produces stale assertions later.
3. **Replaying everything.** The brain selects ([Yang 2024](https://www.science.org/doi/10.1126/science.adk8261)).
4. Treating **retrieval as ground truth.** Pattern completion confabulates.
5. A **single learning rate.** Without fast-episodic and slow-semantic systems you get either rigidity or catastrophic forgetting.
6. **No forgetting or decay.** Untagged episodes should fade.

## 12. Open questions & novel findings

- ⚠️ **What does consolidation actually do?** The standard model says hippocampal dependence is temporary. Multiple-trace and trace-transformation views argue that vivid episodic detail stays hippocampus-dependent. The silent-PFC-engram result ([Kitamura 2017](https://www.science.org/doi/abs/10.1126/science.aam6808)) partly reconciles the two.
- ⚠️ **Adult human neurogenesis** ([Sorrells 2018](https://www.nature.com/articles/nature25975) vs [Dumitru 2025](https://www.science.org/doi/10.1126/science.adu9575)).
- 🔬 **Selecting what to keep.** Awake-ripple tagging ([Yang 2024](https://www.science.org/doi/10.1126/science.adk8261)), and the finding that **longer ripples improve memory** ([Fernández-Ruiz 2019](https://www.science.org/doi/10.1126/science.aax0758)).
- 🔬 **Human episodic neurons and ripples.** The human brain reactivates context-specific past information at event boundaries ([Nat Neurosci 2023](https://www.nature.com/articles/s41593-023-01331-6)); replay and ripples in humans, review ([Annual Reviews 2025](https://www.annualreviews.org/content/journals/10.1146/annurev-neuro-112723-024516)).
- ⚠️ **Is representational drift a bug or a feature?** Continual-learning accounts are emerging ([Ziv 2013](https://www.nature.com/articles/nn.3329); recent continual-learning modelling).
- Successor representation vs the Tolman–Eichenbaum machine as the "right" cognitive-map algorithm is still open ([Stachenfeld 2017](https://www.semanticscholar.org/paper/The-hippocampus-as-a-predictive-map-Stachenfeld-Botvinick/1fe70364ca7c7cf3b5008969518fd3257e62a232)).

## 13. Sources

**Foundations**
- [Scoville & Milner 1957](https://www.semanticscholar.org/paper/LOSS-OF-RECENT-MEMORY-AFTER-BILATERAL-HIPPOCAMPAL-Scoville-Milner/2f8076fc67dc88bb34df176b1e01d7482cc8a782)
- [Vargha-Khadem 1997](https://www.science.org/doi/10.1126/science.277.5324.376)
- [Teyler & Rudy 2007 (indexing theory, updated)](https://onlinelibrary.wiley.com/doi/abs/10.1002/hipo.20350)
- [McClelland, McNaughton & O'Reilly 1995](https://www.semanticscholar.org/paper/Why-there-are-complementary-learning-systems-in-the-McClelland-McNaughton/2ebf18e7892e660a833152ddc6cf8f1d21a7b881)

**Circuit & coding**
- [Leutgeb 2007](https://www.science.org/doi/10.1126/science.1135801)
- [Hafting 2005](https://www.nature.com/articles/nature03721)
- [MacDonald 2011](https://www.semanticscholar.org/paper/Hippocampal-%E2%80%9CTime-Cells%E2%80%9D-Bridge-the-Gap-in-Memory-MacDonald-Lepage/074650ae53bbaef3b017b6ec871f74885283d521)
- [Quiroga 2005](https://www.nature.com/articles/nature03687)
- [Zheng 2022](https://www.nature.com/articles/s41593-022-01020-w)
- [Stachenfeld 2017](https://www.semanticscholar.org/paper/The-hippocampus-as-a-predictive-map-Stachenfeld-Botvinick/1fe70364ca7c7cf3b5008969518fd3257e62a232)
- [Ziv 2013](https://www.nature.com/articles/nn.3329)

**Replay & consolidation**
- [Buzsáki 2015](https://onlinelibrary.wiley.com/doi/full/10.1002/hipo.22488)
- [Girardeau 2009](https://www.nature.com/articles/nn.2384)
- [Fernández-Ruiz 2019](https://www.science.org/doi/10.1126/science.aax0758)
- [Yang & Buzsáki 2024](https://www.science.org/doi/10.1126/science.adk8261)
- [Pfeiffer & Foster 2013](https://www.nature.com/articles/nature12112)
- [Kitamura 2017](https://www.science.org/doi/abs/10.1126/science.aam6808)
- [Nader 2000](https://www.nature.com/articles/35021052)

**Modulation & allocation**
- [Lisman & Grace 2005](https://www.sciencedirect.com/science/article/pii/S0896627305003971)
- [Takeuchi 2016](https://www.nature.com/articles/nature19325)
- [Hasselmo 2006](https://www.semanticscholar.org/paper/The-role-of-acetylcholine-in-learning-and-memory-Hasselmo/31a3d918b2d83daba061eebea977852d8ad5360d)
- [Kjaerby 2022](https://www.nature.com/articles/s41593-022-01102-9)
- [Frey & Morris 1997](https://www.nature.com/articles/385533a0)
- [Cai 2016](https://www.nature.com/articles/nature17955)
- [CCR5 2022](https://www.nature.com/articles/s41586-022-04783-1)
- [Bittner 2017 (BTSP)](https://www.science.org/doi/10.1126/science.aan3846)

**Imagination & disease**
- [Hassabis 2007](https://www.pnas.org/doi/10.1073/pnas.0610561104)
- [Kunz 2015](https://www.science.org/doi/10.1126/science.aac8128)

**Neurogenesis**
- [Sorrells 2018](https://www.nature.com/articles/nature25975)
- [Dumitru 2025](https://www.science.org/doi/10.1126/science.adu9575)

---

**Citation caveats.**
- **Place cells** are attributed to O'Keefe & Dostrovsky 1971 (*Brain Research*) and **LTP** to Bliss & Lømo 1973 (*J. Physiol.*) as standard landmark references; I did not re-retrieve those two original papers this round, so they are named without links.
- **Teyler & DiScenna 1986** (the original indexing theory) is cited through the 2007 update, which is the linked source.
- **Stachenfeld 2017** and **MacDonald 2011** link to Semantic Scholar entries (publisher pages behind paywalls); the DOIs are 10.1038/nn.4650 and 10.1016/j.neuron.2011.07.012 respectively.
- **Edlow 2024** (hippocampus–VTA / ascending-arousal connectivity) is a cross-reference to Part B.3 and is named without a link here.
- The trisynaptic-circuit anatomy (EC→DG→CA3→CA1) is textbook material, cited through [Leutgeb 2007](https://www.science.org/doi/10.1126/science.1135801).
