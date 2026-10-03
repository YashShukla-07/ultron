Part C.8: Hippocampus and medial temporal lobe (episodic memory, spatial maps, consolidation)

The core idea. The hippocampus doesn't store your memories the way a database stores rows. It stores an index: a sparse code that binds together the cortical pieces of one experience (what, where and when). Replaying that index later reactivates the whole experience (Teyler & DiScenna 1986; Teyler & Rudy 2007).

It learns fast and in one shot. It hands memories to the neocortex slowly, by interleaved replay during rest and sleep, so new learning doesn't overwrite old knowledge (McClelland, McNaughton & O'Reilly 1995).

Three details matter most for Vyom:

Every hippocampal memory is bound to its own time and context (time cells, place cells), so a recalled episode always means "this was true then".
Which experiences get kept is decided by a tag set right after the event (Yang & Buzsáki 2024).
Recalling a memory makes it editable again (Nader, Schafe & LeDoux 2000).
1. Identity and location

Where it is. The medial temporal lobe (MTL) contains:

the hippocampus proper: dentate gyrus (DG), CA3, CA2, CA1, subiculum;
the entorhinal cortex (EC): the gateway in and out;
the perirhinal cortex, which carries mainly "what" (objects);
the parahippocampal cortex, which carries mainly "where" (scenes and context).

Founding evidence. Bilateral MTL resection in patient H.M. and others produced a lasting inability to form new memories, while intellect and older memories were spared. Memory turned out to live in a specific system (Scoville & Milner 1957).

Episodic vs semantic memory. Children with early hippocampal damage have severe episodic amnesia but relatively preserved semantic knowledge. They can't remember their day, yet they learn facts at school (Vargha-Khadem et al. 1997).

2. Micro: cell types, transmitters, motifs

The circuit, in order

EC layer II feeds the DG.
DG granule cells are sparse-firing and perform pattern separation: similar inputs get turned into distinct codes.
DG projects to CA3, whose dense recurrent collaterals make it an autoassociative network that performs pattern completion: a partial cue retrieves the whole pattern.
CA3 projects to CA1. CA1 also receives a direct EC layer III input, so it can compare memory against the current input.
CA1 projects to the subiculum and deep EC, which send output back to neocortex.

(Leutgeb et al. 2007)

Pattern separation, demonstrated

Small changes to an environment substantially reshaped the correlated firing of DG granule cells.
Larger changes recruited entirely new CA3 cell populations.

(Leutgeb 2007)

Specialised cell types

Cell type	What it encodes	Source
Place cells	Location	O'Keefe
Grid cells (EC)	Hexagonal metric for space	Hafting et al. 2005
Time cells	Each successive moment of an experience	MacDonald et al. 2011
Human "concept cells"	A person or landmark, invariant across photos and even written names	Quiroga et al. 2005
Boundary and event cells (human MTL)	Fire at event boundaries and predict whether the event is encoded	Zheng, Schjetnan & Rutishauser 2022
3. Meso: what the local circuit computes
Indexing. The hippocampus captures the pattern of neocortical activity produced by an experience. Reactivating the index re-creates that pattern (Teyler & Rudy 2007).
Separate on write, complete on read.
DG keeps similar experiences distinct.
CA3 retrieves a whole memory from a fragment (Leutgeb 2007).
Event segmentation. Continuous experience is cut into episodes at cognitive boundaries. Boundary-cell responses predict whether something will be remembered, and boundary timepoints are reinstated during recall (Zheng 2022).
A predictive map. The hippocampus represents each state in terms of the states likely to follow it (the "successor representation"). Grid cells provide a compact, low-dimensional basis for that map (Stachenfeld, Botvinick & Gershman 2017). In this view the hippocampus stores transition statistics, not only items.
Replay and preplay.
During sharp-wave ripples (SWRs), place-cell sequences replay compressed forward and reverse, and are recombined into new possible trajectories (Buzsáki 2015).
Before a navigational choice, sequences depict future paths to remembered goals (Pfeiffer & Foster 2013).
The memory system is therefore also a planning simulator.
4. Macro: role for the whole mind
Episodic memory. The what, where and when of personal experience (Scoville & Milner; Vargha-Khadem 1997).
Imagination and prospection. Amnesic patients with hippocampal damage cannot imagine new experiences. What they produce is fragmented and lacks a coherent spatial scene (Hassabis et al. 2007). Remembering the past and constructing the future use the same machinery.
Complementary learning systems (McClelland 1995):
hippocampus: fast, sparse, pattern-separated;
neocortex: slow, distributed, extracts general structure from interleaved replay.
A cognitive map of space and of abstract task structure (Stachenfeld 2017).
Default-mode network membership. The hippocampus is a core node of the DMN, which handles self, autobiography and future thinking (Part 18). It is wired to the subcortical arousal network through the VTA (Edlow 2024).
5. FIRING: when and why
Activity	When	What it does	Timescale
Theta (~4–10 Hz) with place and time cell sequences	Active exploration, encoding (high ACh)	Online coding of position and time	Seconds per traversal
One-shot place field formation (BTSP)	A dendritic plateau during a novel experience	A new field forms in one trial from inputs active seconds before and after (Bittner 2017, A.1)	Seconds
Awake SWRs	Pauses, reward consumption	Tag experiences. Events followed by about 5–20 awake SWRs are replayed in sleep and consolidated; events with few or none are not (Yang et al. 2024)	~50–150 ms bursts
Sleep SWRs	NREM sleep	Compressed replay → consolidation. Suppressing them impairs memory (Girardeau 2009); prolonging them improves memory (Fernández-Ruiz 2019)	ms bursts across hours
Boundary cell firing	Event transitions	Segments episodes (Zheng 2022)	Per boundary
Representational drift	Across days	The cells coding a familiar place change daily. Only the ~15–25% overlap keeps stable fields, and that is enough to preserve the map (Ziv et al. 2013)	Days to weeks
6. WIRING: inputs and outputs

Inputs

Neocortex via EC. Perirhinal ("what") and parahippocampal ("where") streams, from all association cortex.
Medial septum. ACh and GABA; paces theta.
VTA dopamine. Novelty triggers a polysynaptic hippocampus → VTA path, and dopamine released back into the hippocampus enhances LTP. This hippocampal–VTA loop controls entry into long-term memory (Lisman & Grace 2005).
Locus coeruleus. LC neurons co-release dopamine in the hippocampus to consolidate everyday memories after a novel event (Takeuchi et al. 2016).
Amygdala. Emotional tagging (Part 9).

Outputs

CA1 → subiculum → EC → neocortex, which reinstates the content (Teyler & Rudy 2007).
Prefrontal cortex. The hippocampus drives an immature PFC engram at the moment of learning and supports its maturation over weeks (Kitamura et al. 2017).
Fornix → mammillary bodies → anterior thalamus (the Papez circuit), plus outputs to nucleus accumbens and hypothalamus.
During SWRs, its output reaches a wide area of cortex and subcortex (Buzsáki 2015).
7. Neuromodulation and state dependence
ACh switches mode. High ACh (waking, theta) favours encoding; low ACh (NREM, SWRs) favours retrieval and consolidation (A.2; Hasselmo 2006).
Dopamine gates long-term memory by novelty (Lisman & Grace 2005; Takeuchi 2016).
Brain state decides what happens. SWRs occur in "offline" states (consummatory behaviour and NREM) and are shaped by many neuromodulators (Buzsáki 2015). NE oscillations structure the NREM window in which consolidation happens (A.2; Kjaerby 2022).
8. Plasticity and learning rule
LTP was discovered here (Bliss & Lømo 1973, A.1).
BTSP gives one-shot, non-Hebbian learning over seconds-wide windows (Bittner 2017).
Synaptic tagging and capture. Weak memories survive if a strong or novel event happens nearby in time (Frey & Morris 1997, A.1).
Memory allocation by excitability.
Memories encoded close in time (within a day, not across a week) share a neural ensemble, so recalling one makes recalling the other more likely (Cai et al. 2016).
A delayed CCR5 increase 12–24 h after encoding closes that linking window (Nature 2022).
Tag, then replay. Awake SWRs select which experiences get replayed in sleep (Yang 2024).
Systems consolidation. Memory is encoded in the hippocampus and immediately (but silently) in PFC. Over weeks the PFC engram matures and the hippocampal engram loses its role (Kitamura 2017).
Interleaving prevents catastrophic interference in neocortex (McClelland 1995).
Reconsolidation. A retrieved memory becomes labile and must be re-stabilised (needs new protein synthesis). Blocking that window erases it; blocking without retrieval doesn't (Nader, Schafe & LeDoux 2000). Every recall is a rewrite opportunity.
⚠️ Adult neurogenesis is contested.
Undetectable in adults: Sorrells et al. 2018.
Proliferating progenitors found up to age 78 by single-nucleus sequencing: Dumitru et al. 2025, Science.
9. Failure modes
Condition	What breaks	What it reveals
H.M. / bilateral MTL lesion	No new episodic memories; old memories, intellect and skills spared (Scoville & Milner 1957)	The hippocampus is the writer, not the long-term warehouse
Developmental amnesia	Episodic memory severely impaired; semantic learning largely preserved (Vargha-Khadem 1997)	Facts can be learned slowly by cortex without an episodic index
Hippocampal amnesia and imagination	Imagined scenes are fragmented (Hassabis 2007)	The same machinery constructs futures
Ripple disruption	Consolidation fails (Girardeau 2009)	Offline replay is necessary, not a side effect
Alzheimer's risk (APOE-ε4)	Grid-like EC representations reduced decades before onset (Kunz et al. 2015); EC is among the earliest sites of tau (A.2, Braak)	The gateway fails first, starting with spatial and contextual binding
Reconsolidation disruption	A retrieved memory can be erased (Nader 2000)	Memories aren't read-only; recall reopens them
10. COMPUTATIONAL PRINCIPLE
Content-addressable index. A sparse key binds distributed content: separate on write (DG), complete on read (CA3).
Complementary learning systems. Fast one-shot episodic store plus slow interleaved semantic learner, linked by offline replay.
Tag at encoding, consolidate selectively. Novelty and salience (dopamine/LC, awake SWRs) decide what gets replayed and kept.
Episodes segmented at boundaries and bound to time and context.
Predictive map. Successor representations support planning; replay and preplay simulate futures.
Reconsolidation. Retrieval reopens memory for update.
Drifting codes, stable memories. The population code changes while the information persists.
11. SOFTWARE-REPLICATION NOTES (blueprint for Smriti, Manthan and Sadhana)
Brain mechanism	Vyom design rule
Index, not copy	Store an episode as a pointer bundle: source message IDs, tool outputs, timestamp, context, and who/what/where. Don't store a free-floating "fact" detached from its source. Re-derive from the source when needed.
Time and context binding	Every episodic record carries t_encoded and context intrinsically. Recall returns "on 29 Sep at 14:02, while X, the battery read 12% (charging)", never "battery is 12%".
Pattern separation on write	Don't merge near-duplicates that differ in time or context ("battery 9am" vs "battery 3pm"). Dedupe only on true identity.
Pattern completion on read, then verify	A partial cue may return a full episode, but completion is where false memories come from. Treat completed recall as a hypothesis to check against source or present state.
Event boundaries	Split episodes at topic or context shifts (new task, long gap, place or device change). Boundaries become retrieval anchors (Zheng 2022).
Write gate = novelty × salience	One-shot encoding only for novel or important events (the dopamine/LC/BTSP analogue). Routine repeats update statistics, not new episodes.
Tag now, consolidate later	At encoding time, mark which episodes deserve consolidation (the awake-SWR tag). Manthan replays only tagged items during idle time (Yang 2024).
Interleaved consolidation	When Sadhana builds fine-tune or self-training data, interleave old with new to avoid catastrophic forgetting (McClelland 1995).
Temporal linking window	Link episodes encoded within roughly a day; close the window afterwards (Cai 2016; CCR5 2022).
Reconsolidation	When a memory is recalled and the present contradicts it, update it with provenance and keep the old version. Don't silently re-assert it, and don't silently overwrite it.
Predictive map	Learn transition statistics ("after X the user usually asks Y") so planners and Kalpana can simulate likely next states, the way preplay does (Pfeiffer & Foster 2013).
Drift tolerance	Embedding models and representations will change. Keep a stable core (IDs, sources, timestamps) and re-embed rather than trusting old vectors forever (Ziv 2013).

The freshness lesson. In brain terms, the "battery 12%, charging" bug is recalling an episode and presenting it as a perception. The hippocampus prevents this by design: episodes are intrinsically bound to their time and context. Present state comes from perception (Jagat) plus forward models (B.7), never from memory. Rule for Smriti: memory answers "what was"; only perception answers "what is". When memory is used as a prior for the present, label it with its age and treat it as a prediction to verify.

Firing preconditions

Encode on novelty, salience or a boundary.
Consolidate offline, on tagged items only.
Retrieve on a cue, and then reconsolidate if the present disagrees.

Common simplification mistakes

Memory as an append-only log or a vector DB with no consolidation. Nothing gets distilled, and old knowledge can be overwritten.
Storing derived facts without time or context. This produces stale assertions later.
Replaying everything. The brain selects (Yang 2024).
Treating retrieval as ground truth. Pattern completion confabulates.
A single learning rate. Without fast-episodic and slow-semantic systems you get either rigidity or catastrophic forgetting.
No forgetting or decay. Untagged episodes should fade.
12. Open questions and new findings
⚠️ What does consolidation actually do? The standard model says hippocampal dependence is temporary. Multiple-trace and trace-transformation views argue that vivid episodic detail stays hippocampus-dependent. The silent-PFC-engram result (Kitamura 2017) partly reconciles the two.
⚠️ Adult human neurogenesis (Sorrells 2018 vs Dumitru 2025).
🔬 Selecting what to keep. Awake ripple tagging (Yang 2024), and the finding that longer ripples improve memory (Fernández-Ruiz 2019).
🔬 Human episodic neurons and ripples.
Hippocampal neurons code individual episodic memories in humans (2023)
Ripples linked to visual recollection in humans
Ripple content in human memory, review 2025
🔬 Replay composes maps from cortical building blocks (2025), a compositional view of memory.
⚠️ Is representational drift a bug or a feature? Continual-learning accounts are emerging (e.g. arXiv 2026).
Successor representation vs the Tolman–Eichenbaum machine as the "right" cognitive-map algorithm is still open (Stachenfeld 2017).
13. Sources

### Verified links (landmark references)
- Scoville & Milner 1957, *Loss of recent memory after bilateral hippocampal lesions* — https://pubmed.ncbi.nlm.nih.gov/13406589/ (DOI 10.1136/jnnp.20.1.11)
- O'Keefe & Dostrovsky 1971 (place cells), via O'Keefe Nobel Lecture 2014 — https://www.nobelprize.org/uploads/2018/06/okeefe-lecture.pdf
- Hafting et al. 2005, *Microstructure of a spatial map in the entorhinal cortex* (grid cells), Nature — https://www.nature.com/articles/nature03721
- McClelland, McNaughton & O'Reilly 1995, *Why there are complementary learning systems…*, Psych Review — https://stanford.edu/~jlmcc/papers/McCMcNaughtonOReilly95.pdf
- Nader, Schafe & LeDoux 2000, *Fear memories require protein synthesis… for reconsolidation*, Nature — https://www.nature.com/articles/35021052
- Stachenfeld, Botvinick & Gershman 2017, *The hippocampus as a predictive map*, Nat Neurosci — https://gershmanlab.com/pubs/Stachenfeld17.pdf
- Kitamura et al. 2017, *Engrams and circuits crucial for systems consolidation*, Science — https://www.science.org/doi/10.1126/science.aam6808
- Buzsáki 2015, *Hippocampal sharp wave-ripple: a cognitive biomarker…*, Hippocampus — http://buzsakilab.com/content/PDFs/Buzsaki2015Hippo.pdf
- Lisman & Grace 2005, *The hippocampal-VTA loop*, Neuron — https://www.cell.com/neuron/pdf/S0896-6273(05)00397-1.pdf
- Sorrells et al. 2018, *Human hippocampal neurogenesis drops sharply…*, Nature — https://www.nature.com/articles/nature25975 (PMID 29513649)

### Additional references (author–year — from the original dossier)

Foundations

Scoville & Milner 1957
Vargha-Khadem 1997
Teyler & DiScenna 1986
Teyler & Rudy 2007
McClelland et al. 1995

Circuit and coding

Leutgeb 2007
Hafting 2005
MacDonald 2011
Quiroga 2005
Zheng 2022
Stachenfeld 2017
Ziv 2013

Replay and consolidation

Buzsáki 2015
Girardeau 2009
Fernández-Ruiz 2019
Yang 2024
Pfeiffer & Foster 2013
Kitamura 2017
Nader 2000

Modulation and allocation

Lisman & Grace 2005
Takeuchi 2016
Cai 2016
CCR5 2022

Imagination and disease

Hassabis 2007
Kunz 2015

Neurogenesis

Sorrells 2018
Dumitru 2025 (KI release)

Citation caveats. The trisynaptic-circuit anatomy (EC→DG→CA3→CA1) is standard textbook material, cited here through Leutgeb 2007 rather than an anatomy primary source. Place cells are attributed to O'Keefe without a direct citation, because I didn't retrieve the 1971 paper this round. Dumitru 2025 is cited via the Karolinska press release and summaries, not the full text.
