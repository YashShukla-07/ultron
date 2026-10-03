# Phase 1 dev log — `Dwar`, the thalamic relay + gate (wiring backbone)

> Proof that development tracks the science. Each deliverable → the research principle it honours →
> how it was verified. Anchors: principle numbers (P1–P13) point to
> [`00-synthesis.md`](00-synthesis.md) Part A; part numbers to [`NN-*.md`](.); the plan is
> [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md) §C.1 (the `Dwar` interface), §B.2 (the faculty-trace),
> and §D Phase 1 (goal / files / deps / deliverables / acceptance / in-app verification).

**Goal (Roadmap §D Phase 1).** One place that admits/denies context and enforces freshness; retire the
ad-hoc hard reach-ins in `AskTool`. **Phase 1 is a behaviour-parity refactor** (§E.1): it changes *how*
context reaches a turn, not *what* fires — firing discipline (relevance-gated suppression) is Phase 2.
Acceptance: (1) no faculty value reaches a turn except via `Dwar` (no `*.I.forPrompt()` inject left in
`AskTool`); (2) a stale datum is re-sampled/withheld at the gate; (3) faculty-trace in every turn's LAP;
(4) behaviour parity on the suite + the 11-turn regression set.

---

## Deliverable 1 — `Dwar`: the thalamic relay + gate  ([`src/mind/Dwar.java`](../../src/mind/Dwar.java))

**Research principle.** **P4** "gate everything; be default-closed" and **P2**'s single
freshness-enforcement point ([00-synthesis §4, §2](00-synthesis.md)); **Part 05 (thalamus)** — the relay +
gate, default-closed by TRN feedforward inhibition, opened by goal-directed bias, and **the relay holds no
cache**: it forwards live timestamped values and drops anything outside its validity window (§11
SOFTWARE-REPLICATION NOTES are the direct blueprint). **Part 23 (ignition)** — what enters the workspace
goes *through* the gate.

**How it honours the science.** `Dwar` is the one relay. Context faculties **publish** timestamped
`Fresh<T>` to channels; reasoning **reads** them through the gate; the answer path asks the gate what is
**admitted** this turn. Two mechanisms:

- **Freshness at the gate (`publish`/`read`/`forceResample`).** `read(channel, horizon)` enforces the
  Freshness Contract in *one* place (P2; Part 05 "the relay holds no cache"): a **fresh** datum passes; a
  **stale** datum is **re-sampled** if the channel has a probe (refresh-on-demand); a stale datum with **no**
  probe is **withheld at the gate** (default-closed). This replaces "caching inside the router", the Part-05
  §11 mistake that makes stale data "look fresh because it came from the gate".
- **The gate (`admit`).** Default-closed: a contribution enters the turn only if its precondition fired and
  it produced content — silence is the resting state. In brain terms this retires the **TRN-less thalamus**
  (`AskTool` was "every channel at full gain, all the time", Part 05 §11 "Mapping to Vyom").

**Phase-1 discipline.** `admit` records each faculty's **relevance** and **priority** (for the trace) but
does **not** suppress on them — the `budget` is a no-op this phase (`Integer.MAX_VALUE`) — so it admits
exactly what fired before. Relevance-based suppression of a loud-but-irrelevant item is **Phase 2** (§D).
A throwing enrichment is caught and treated as silent (offline-degradation, §E.1).

**Verification.** `Phase1Tests.dwar_channels` ✅ (fresh→pass, stale+probe→resampled w/ `pmset(resampled)`
source, stale+no-probe→`withheld@gate`, `forceResample`, unknown→absent). `Phase1Tests.dwar_gate` ✅
(default-closed: silent + fired-but-empty both withheld; admitted concatenates in order; a throwing
enrichment degrades to silent; the trace is a bracketed per-faculty list).

---

## Deliverable 2 — the Firing Contract interface + `Enrich` publish-adapters  ([`Dwar.Enrichment`](../../src/mind/Dwar.java), [`src/mind/Enrich.java`](../../src/mind/Enrich.java))

**Research principle.** The Firing Contract (Roadmap §B.2) — a uniform `Enrichment` shape so the answer path
stops hand-rolling an `if` per faculty: `fires()` (precondition / relevance signal), `relevance()` (0..1,
feeds Dhyaan's field), `contribute()` (the aged line). Brain basis: **Part 05** driver/modulator split —
context faculties are *drivers* that publish content; the gate decides admission.

**How it honours the science.** The ten context faculties that used to hard-inject into every turn — Atma,
Smriti(episodic), Hetu, Prerna, Chetana.arc, Antara, Jagat, Sankalp, Sambandh, Antahkarana — now each have a
publish-adapter in `Enrich` and go through the gate. **Parity by construction:** each adapter's `fires()`
mirrors the old inline precondition *exactly* (grounding-gated; the ambient set also casual-gated;
Atma/Smriti are grounding-only, so they still run on a casual turn as before), and each `contribute()`
returns the *exact* fragment (prefix + value + trailing separator) the old code prepended, in the exact
top-to-bottom order the old successive-prepends produced. So the assembled prompt is **byte-for-byte**
unchanged. `relevance()` is observability-only this phase (populates the trace; does not suppress).

**Why `Enrich`, not `AskTool`.** Acceptance #1 requires faculties to *publish* and `AskTool` to read only
admitted contributions — so the `forPrompt`/`recall`/`explain` calls moved **out** of `AskTool` into the
adapters. `grep '\.I\.forPrompt(' src/tools/AskTool.java` now returns nothing; the only `forPrompt` left in
`AskTool` is `knowledge.forPrompt` (semantic-RAG **evidence** that feeds the `backed`/calibration flag — the
evidence pipeline, not an ambient context inject), which is deliberately out of scope for this phase (see
the alignment note).

**Verification.** `Phase1Tests.enrich_wiring` ✅ (the standard set is the ten faculties; on a NORMAL turn
Jagat's world line is admitted and the trace names all ten; a CASUAL greeting admits **no** world line
(`jagat(-)`) — the reflex fix; a GROUNDED turn admits nothing; **PARITY** — Sankalp sits directly above
Jagat with the exact old `"\n"` separator).

---

## Deliverable 3 — freshness enforced at the gate for the battery (bug field)  ([`Jagat.gatedLine`](../../src/mind/Jagat.java))

**Research principle.** **P2** single enforcement point; **Part 05** "the relay holds no cache … drops
anything outside its validity window"; **Part 10/08** (the battery is a *percept*, "what IS", stamped with
its age). The battery is "the bug field" (the original `hii → Battery 12%, charging` defect).

**How it honours the science.** `Jagat.gatedLine(question)` **publishes** the battery percept to the
`jagat.battery` channel with a blocking `pmset` re-sampler, then **reads it back through `Dwar`** — so the
battery's freshness is enforced in the gate, the single point. It is provably byte-identical to Phase 0's
`forPrompt(question)`: a power question `forceResample`s (refresh-on-demand), else the gate re-samples only
when the cached battery is `stale(15 s)` — exactly `battery(force)`'s old contract — and app/online/time keep
their richer label/omit resolution in `renderResolved`. This changes *how* the battery's freshness is
enforced (now via the gate), not *what* the line says.

**Scope note (honest).** The binary refresh-or-withhold gate suits the battery (which always re-samples when
stale, so it never reaches the "label" tier). `app`/`online` use the label-vs-omit tier (Phase 0) that a
binary gate cannot express without losing the "(as of …)" move, so they keep their Phase-0 resolution and
are admitted as part of the gated Jagat line; the battery is the field routed through `Dwar.read`. The
faculty-trace reports the battery channel's resolved age/source via `Jagat.lastGateBattery()`.

**Verification.** `Phase1Tests.jagat_gated_line` ✅ (a fresh cached battery passes the gate unchanged — no
`pmset` shell-out on a non-power question — disposition `fresh`; the line keeps its Phase-0 shape; the trace
can read the resolved battery datum). The re-sample / withhold moves are proven on stub channels in
`dwar_channels`, keeping this test deterministic.

---

## Deliverable 4 — the faculty-trace on every turn's LAP  ([`Dwar.admit`](../../src/mind/Dwar.java) → [`src/ai/Lap.java`](../../src/ai/Lap.java))

**Research principle.** Roadmap §B.2 instrumentation — per turn, for each faculty
`{fired?, relevance, datum age, source, admitted/suppressed}`. This is what makes "works" mean *observably
fired-right, on fresh data*, and is the raw material Phase 2+ are judged against. Cheap + in-memory so
instrumentation never becomes the latency it measures (§E.4).

**How it honours the science.** `admit` builds a compact trace — `name(A,rel,ageMs,src)` admitted ·
`name(E)` fired-but-empty · `name(-)` silent — and hands it to the per-turn `Lap`. The `Lap` is created
inside `Ai.ask` while the gate runs in `AskTool`; a thread-local seam (`Lap.trace(...)` set before
`ai.ask`, consumed once in `Lap.emit`) carries it across with zero coupling. Every answer-path turn's LAP
line now ends with `trace=[…]`. (The Pratibha reflex and the Bodh debate tiers return *before* the
enrichment stack — they never injected context and emit no LAP — so there is nothing to trace for them,
which is itself parity-preserving.)

**Verification.** In-app driver over the **real** `AskTool → Ai.ask → Lap` path (offline, so `ai.ask`
returns empty but `Lap.emit` still fires in `finally`):

```
>>> "hii"                          LAP goal=SIMPLE … trace=[antahkarana(-) … jagat(-) … atma(-)]   (reflex: all silent)
>>> "what time is it"              LAP goal=NORMAL … trace=[… jagat(A,1.00,0ms,jagat) …]            (live-state: rel 1.00)
>>> "what is the capital of France" LAP goal=NORMAL … trace=[… jagat(A,0.30,1ms,jagat) …]           (ordinary: rel 0.30)
```

The `jagat` relevance difference (1.00 on a live-state question vs 0.30 on an ordinary one) is exactly the
signal Phase 2 will gate on — visible now, acting never (parity).

---

## Suite + in-app proof

- **Suite:** baseline 1357 passed / 0 failed; after Phase 1, **1449 passed / 0 failed** (92 new
  deterministic checks), including `ToolTests`/`KnowledgeTests`/`AiTests` (the `AskTool`, `Jagat`, `Sankalp`,
  `Sambandh` behaviours), still green after a real `./run.sh`.
- **Acceptance (Roadmap §D Phase 1):**
  1. ✅ No faculty value reaches a turn except via `Dwar` — `grep '\.I\.forPrompt(' src/tools/AskTool.java`
     is empty; the ten context faculties publish through `Enrich` and are read via `Dwar.admit`.
  2. ✅ A stale datum is re-sampled or withheld at the gate — `read` re-samples the battery channel and
     withholds a probe-less stale channel; proven in `dwar_channels` and live (`demo.stale → withheld@gate`).
  3. ✅ Faculty-trace in every answer-path turn's LAP — live driver above; `trace=[…]` on every line.
  4. ✅ Behaviour parity — the assembled prompt is byte-identical by construction (same preconditions, order,
     fragments); `Phase1Tests.regression_parity` re-runs all **11** turns from
     [`regression-turns.md`](regression-turns.md) and confirms every column (casual / greeting / tier /
     liveState / world-line-via-the-gate) matches the Phase-0 baseline.
- **In-app (`./run.sh`):** GUI booted clean — "Boot fully complete", Powertrain `fast:8000` + Ollama
  `:11434` UP, **zero exceptions** in `app.log` (the new `Dwar`/`Enrich` static wiring and `Jagat`→`Dwar`
  coupling introduce no load-order or runtime fault).

## Note on research/roadmap alignment

No contradiction found between the dossiers and the roadmap. Two shape nuances, resolved and flagged here:

1. **`admit` signature.** Roadmap §C.1 sketches `admit(TurnContext, Dhyaan field, int budget)`. `Dhyaan` is a
   stateless pure/static faculty (no instance field to pass), so the implemented signature is
   `admit(TurnContext, List<Enrichment>, int budget)` and the "one priority field" is computed via the new
   pure `Dhyaan.priority(salience, relevance)` (P5, Part 15). This is faithful to the principle (Dhyaan owns
   the field; the gate reads it) — the illustrative Java shape differed from the stateless-static reality.
2. **`Knowledge` as a `Dwar` afferent.** §C.1 lists `Knowledge` among the gate's afferents. In Phase 1,
   `knowledge.forPrompt` (semantic-RAG) stays on the **evidence** path in `AskTool` because it feeds the
   `backed` calibration flag (evidence-aware confidence), not the ambient-context class the acceptance
   targets ("`Jagat.I.forPrompt()`, `Sankalp.I.forPrompt()`, …"). Routing evidence through the gate is a
   semantic change (it would alter `backed`) and belongs with the firing/learning phases, not this
   wiring-parity phase. The ten ambient/grounding context faculties — the ungated hard-injects the roadmap
   calls out — are all now gated.
