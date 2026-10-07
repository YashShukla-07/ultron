# Phase 10 — Robustness & failure-mode hardening (IN PROGRESS)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 10 (goal: the integrated brain stays correct and BOUNDED under stress —
offline, degraded clouds, errors, resource pressure, long runs; no deadlocks, no leaks, no runaway, always graceful
degradation / deliverables: a stress/chaos suite — each faculty forced to fail/stall/return stale → the turn still
completes, degraded not broken; bounded resource use proven over a long run; every model-backed path degrades to
today's behaviour offline / acceptance: fault injected into any faculty → the answer path still returns (degraded),
no hang/leak; long-run thread/handle counts flat; suite green incl. the new chaos checks). §E.1 (invariants — suite
stays green, answer path keeps working, offline degradation preserved, latency envelope holds, reversible, no regression).

**Dossiers:** `03-brainstem-ras.md` §11 L169-177 — the THREE AXES: *"Arousal (level), Awareness (content), Output (the
ability to respond) … each can fail on its own"* and *"A system can be 'running' yet not attending, or attending yet
unable to act, and each case needs its own detection and handling"* (the basis for: a content faculty that fails/errors
must be CONTAINED so the output axis survives — the turn still speaks, degraded); §11 L165 the bounded operating point
(*"privileged, fast, non-negotiable"* survival of the system under insult); §11 L167 habituation (*"repeated identical
alarms should decay in salience"*). `00-synthesis.md` **P11** (graceful degradation / homeostasis).

**Depends on:** Phases 0–9 complete. **Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`.**

> Thesis: **prove the brain is bounded under stress, and close the real gaps that proof exposes** — without adding
> hot-path machinery to defend conditions that can't occur. Verify-first per the §E.1 lesson: reproduce each fault
> with a deterministic INTEGRATION driver on the UNFIXED code before changing anything.

---

## What was MAPPED first (so the fix stays narrow and honest)

A reconnaissance of the real fault surface, before writing any fix:

- **The `Dwar` gate already contains a THROWING faculty.** Each enrichment is evaluated behind a try/catch
  (`Dwar.admit`, both overloads) → a bid that throws degrades to silent; the turn returns with the rest. (BRAIN-AUDIT
  #8 era work; now regression-guarded here.)
- **The one blocking I/O faculty self-bounds.** `Jagat`'s battery percept is the only faculty that shells out
  (`pmset`); the real probe caps its subprocess at ~3 s (`Jagat.java` "blocking pmset probe (cap 3s)"), so the worst
  case at the gate is a bounded ~3 s, not an unbounded hang. A general per-bid watchdog was prototyped and **reverted**:
  its budget sat *below* that legitimate 3 s cap and a per-bid cross-thread `Future.get` on the hot path is
  load-sensitive — it defended a condition no production bid creates while risking parity. The gate's contract is that
  bids are non-blocking; the only blocking one already bounds itself.
- **`Embeddings.embed` never throws.** It catches every failure (non-200, empty, exception) → returns `null` and marks
  the model down. So the production embedder degrades cleanly; the semantic layer's null-guards do the rest.

## Increment 10.1 — contain a throwing embedder; lock in the degradation + long-run bounds

**The one real fix (defense-in-depth gap).** `Vichar.similarity`/`classify`/`nearest`/`matches` called
`embedder.apply(...)` with no guard of their own — they *trusted* `Embeddings::embed` to never throw. An embedder that
ERRORS mid-call (an alternate/future impl, or an unexpected runtime error) therefore propagated straight through
`Manthan.semanticDedup` and would break the idle cycle / any turn that runs a meaning-gate. **Reproduced** on the
unfixed `Vichar` (throwing embedder → every method threw, incl. `semanticDedup`). **Fixed** by a single chokepoint
`Vichar.safeEmbed` (try/catch → `null`), so a throwing embedder is contained exactly like an unavailable one: every
caller keeps its keyword fallback. Research anchor: Part 03 §11 L169-177 (a content faculty that errors must not break
the OUTPUT axis). Transparent to a well-behaved embedder; no behaviour change otherwise.

**The chaos/degradation suite (`src/test/Phase10ChaosTests.java`, 21 checks) — the fail / stall / stale triad.**
- **Gate fault-tolerance (real `Dwar`):** a THROWING bid → the turn still returns, the healthy context is admitted, the
  faulted bid contributes nothing; an absent (empty) contribution frees its slot without a crash.
- **Gate STALE-input (real `Dwar`, BRAIN-AUDIT #8 / §B.1):** a datum older than its freshness horizon is WITHHELD
  (disposition `stale`, not `admitted`) — never asserted as current — while the fresh context still passes.
- **Offline degradation (real `Vichar`, §E.1):** with the embedder unavailable, `similarity`→−1, `matches`→false,
  `classify`/`nearest`→null, and `Manthan.semanticDedup` is a no-op (no fold, no data loss) — callers keep keyword.
- **Error containment (the fix):** with the embedder THROWING, all of the above still hold and nothing propagates.
- **Long-run bound:** 500 turns of real gate `admit` + real `Sanchalan` predict→compare→correct complete with no
  fault and **thread Δ = 0** (one-time daemons warmed first, then counted), proving no leak over a long run.

**Suite:** 2173 passed, 0 failed (baseline 2152 + 21). **Reversible:** the fix is a pure containment wrapper (a
well-behaved embedder is unaffected); no env dial needed.

## Still open in Phase 10 (next increments)
- Broader **faculty-fault coverage**: drive more faculties (grounding, planning, Bodh, Gyan, Nirnay, Samiksha, Prahari)
  to throw/stall/return-stale through the real answer path and assert the turn still returns degraded.
- **Degraded-cloud** proof: clouds timing out / empty / rate-limited → local/skip without error (some already pinned by
  Audit02; prove it as an explicit chaos case).
- **Full-engine faculty-fault coverage**: drive the real `VyomEngine.run` turn path with grounding / planning / Bodh /
  Gyan / Nirnay / Samiksha / Prahari forced to fault, asserting the turn still returns degraded (the gate + semantic +
  forward-model seams are covered; this extends to the faculties called directly in the answer path).
- Then the Phase 10 acceptance is met in full and the phase is marked complete here.
