# Phase 10 — Robustness & failure-mode hardening (COMPLETE)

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

## Increment 10.2 — the answer path always returns (full-engine faculty-fault coverage)

**The gap.** `VyomEngine.run` wrapped `runInner` in try/**FINALLY** (no catch), and the deep answer path — `planner.plan`,
grounding, `Bodh`, `Gyan`, `Nirnay`, `Samiksha`, `Kalpana.foresee` — is largely unguarded, so an uncaught fault from
ANY of them propagated out of the turn as a raw exception (and two reflexes, `kaal.capture` and `selfModel.report`,
were called without the fall-through guard `powerReflex` already had). Driving the real `VyomEngine` in a test is
impractical (its constructor builds the whole stack + starts `Doot` network polling, and a real turn makes live model
calls), so coverage is provided as a **universal containment net** at the one turn entry, verified via its testable
contract rather than by constructing the engine.

**The fix (Part 03 §11 L169-177 — the OUTPUT axis is separate and must survive a failed content faculty).**
- `VyomEngine.guardTurn(goal, body)` wraps `runInner`: a thrown fault from any faculty is recorded (`Fault.note("turn")`
  → HUD feed + "what failed") and the turn **degrades to a brief honest reply** instead of propagating. A turn that
  does not throw is returned **verbatim** (byte-parity). A fatal `Error` (OOM/StackOverflow) is deliberately NOT
  swallowed. Package-private + static so the containment contract is unit-testable without the engine.
- Per-reflex **fall-through** guards added to `kaal.capture` and `selfModel.report` (matching `powerReflex`): a reflex
  hiccup falls through to normal planning instead of even degrading the turn.

**Tests (`Phase10ChaosTests`, +4).** A thrown faculty fault never propagates out of `guardTurn`; the faulted turn
degrades to a non-blank honest reply; a healthy turn is returned verbatim (parity); a fatal `Error` is NOT swallowed.
(Harness note: the throwing bodies are anonymous `TurnBody` classes, not no-arg lambdas — `TestRunner` reflects over
every static no-arg method and would otherwise mis-invoke a lambda as a test.)

**Suite:** 2177 passed, 0 failed (+4). **Reversible:** a non-throwing turn is unaffected; the net only engages on a
fault that would otherwise have crashed the turn.

## Increment 10.3 — degraded cloud falls to local, never throws

**What was reviewed + pinned.** The production cloud call `CloudModel.ask` already swallows every failure (429 →
cools down, non-200, any exception) to `""`, and `AiRouter.askClouds` then advances to the next provider and finally
returns `""` so the caller answers LOCALLY — the degraded-cloud path is already sound. A hypothetical THROWING cloud
(an impl that doesn't swallow) is backstopped by `guardTurn` (10.2); `CloudModel`'s **private constructors** mean a
failing cloud cannot be injected in a test, so no bespoke throwing-cloud hardening was added where it couldn't be
proven. **Lock-in test (`Phase10ChaosTests`, +3, deterministic + offline):** a real `AiRouter` with the cloud pinned
`LOCAL`, and with no cloud reachable under `AUTO`, both return the empty fall-to-local signal and never throw.

**Suite:** 2180 passed, 0 failed (+3).

## Acceptance status — MET (phase complete)
- **Fault in any faculty → the answer path still returns (degraded), no raw exception** — MET: `guardTurn` is the
  universal net at the turn entry (10.2), the `Dwar` gate contains throwing/absent/stale bids (10.1/10.1b), the
  semantic layer degrades on an unavailable OR throwing embedder (10.1), and the cloud degrades to local (10.3).
- **No hang** — the only blocking faculty (`Jagat` `pmset`) self-bounds at ~3 s; model tiers carry their own timeouts
  (F1 powertrain). **No leak** — the 500-turn long-run holds thread Δ = 0 (10.1).
- **Offline degradation preserved** — Vichar/`semanticDedup` and the cloud path fall back to keyword/local with zero
  data loss (10.1 / 10.3).

**Total:** 28 Phase-10 chaos/degradation checks, suite 2152 → 2180 / 0. One genuine fix (Vichar throwing-embedder
containment) + one architectural guarantee (the `guardTurn` answer-path net) + two per-reflex guards; the rest
lock-in proofs of already-sound robustness. `VyomUI.java` untouched. A gate-wide stall watchdog was prototyped and
reverted (see 10.1). **Deferred to the Mac checklist** (live-only): a `./run.sh` turn that forces a real faculty fault
and confirms the HUD shows the degraded reply + the fault in "what failed".
