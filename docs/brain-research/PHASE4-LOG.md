# Phase 4 — Prediction: `Sanchalan`, the cerebellar forward model

**Roadmap:** docs/BRAIN-ROADMAP.md §C.2 (the interface), §D Phase 4 (goal / files / deps / deliverables /
acceptance / in-app verification), §E.1 (invariants), §E.3 (pre-phase proofs), §E.4 (risks).
**Dossiers:** `07-cerebellum.md` (forward model; reafference; learned timing; §11 SOFTWARE-REPLICATION NOTES),
`20-reward-system.md` (the prediction error *is* the reward-prediction-error), `06-basal-ganglia.md` (skill
automation), `22-learning-plasticity.md` (error-based learning), `00-synthesis.md` P1 "predict → compare →
send only the error".
**Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`** (another session owns a change there).

> **Fix-pass correction — BRAIN-AUDIT #3 (RESOLVED).** As first shipped, the "visible reorient" below was print-only:
> `correct()` published the surprise to `sanchalan:surprise`, a channel no production code read, and nothing ever
> called `Dwar.arbitrate(_, salientInterrupt=true)`, so AC#2 changed no mode, field or decision. The research places a
> mid-task surprise's reorient INSIDE task execution (Part 19 §4 L51 "Relevant surprise during a task | VAN
> circuit-breaker reorients within external mode"; §11 L107 "a relevance-filtered circuit-breaker to reorient without
> a full mode switch"), with the efferent Part 07 §11 L158 "If the prediction fails mid-plan, correct or re-plan; don't
> keep executing blind" (and Part 06 §11: a PlanCache entry "must be re-validated when … prediction errors start
> rising"). So `correct()` now also ARMS `Dwar.armBreak(tool)`, and VyomEngine's plan selection
> (`VyomEngine.trustedCachedPlan`) consumes it once and RE-PLANS instead of replaying a remembered plan that uses the
> surprised tool — relevance-filtered (Part 15 §11 L109) and cleared after `VYOM_BREAK_HORIZON_MS` (Part 02 §11 L200).
> Proven by `Audit03ReorientTests` through the real WorkflowEngine + Sanchalan + PlanCache loop. (The REORIENT
> *mode*, the idle case, is now produced by a due Kaal reminder — see PHASE7-LOG.)

> The thesis of this phase: turn reactive tool execution ("run the plan") into execution that **learns** ("get
> better at running plans"), by producing a **genuine, signed prediction error** around every tool step and
> routing it. Phase 4 *produces* the error and wires it to Prerna (RPE) and Playbook (skill confidence); the
> deep RPE-reshaping of *all* learning loops + pruning-pairing is **Phase 6** and is deliberately untouched here.

---

## What shipped

`src/mind/Sanchalan.java` — the forward model, as §C.2 specifies:

```java
Prediction predict(Step s, Dwar.TurnContext t);   // expected result + confidence, BEFORE the step (cheap, deterministic)
Error      compare(Prediction p, boolean ok, long latencyMs);  // actual vs predicted → signed, graded error
void       correct(Error e);                        // routes the error: Prerna (RPE) + Playbook (skill) + Dwar (reorient)
Error      observe(Prediction p, int n, boolean ok, String err);  // the engine's one call: compare+correct+trace
```

Wired into the **single tool-step choke point** — `WorkflowEngine.runStep` (and `runParallelGroup`) — so it
wraps *every* step on every path (classic + agentic), predict → (run) → compare/correct, at every terminal
outcome (ok, retry-recovered, recovery-via-alt, plain fail, verify-fail). Constructed once in `VyomCore` with
the engine's real `Prerna` + `Playbook`. Optional (null ⇒ the classic path and the unit tests execute exactly
as before). Supporting: `Playbook.reinforce/confidence` + a `skill_confidence` DB table (`Db.java`).

---

## Each deliverable → research principle → how verified

| Deliverable (§D Phase 4) | Research anchor | How verified |
|---|---|---|
| **predict()** is cheap, deterministic, in-memory — a learned per-context expectation, **never** an LLM call per step | P1 "predict → compare" + Part 07 §11 "prediction runs continuously (Purkinje tonic) but is cheap" | `Phase4Tests.predict_prior_and_degradation`; a HashMap read + `Kalpana.foresee` word-scan — µs. The warm-`hii` reflex path executes **no** tool step, so the fast path is untouched (confirmed: `./run.sh` POWERTRAIN doctor UP, no step on a greeting). |
| graceful degradation — can't predict ⇒ **no-op**, never blocks/errors a step | §E.1 "`Sanchalan` no-ops its prediction; a classifier outage degrades to current behaviour, never worse" | `predict(null)`, `predict(blank)`, `setEnabled(false)` → `Prediction.none()`; `observe(none)`/`observe(null)` → no-op (`observe_is_a_safe_noop_when_unpredicted`). `sense()` in the engine is `try/catch` + null-guarded. |
| **compare()** → a **signed, graded** error, not pass/fail | Part 07 "climbing-fibre error is graded"; Part 20 "the error *is* the RPE" | `compare_signed_graded_rpe`: predicted-success→failure = large −rpe (surprising); at-prior success = small +rpe; a **fully-predicted** success ≈ 0 rpe (dopamine habituates to a predicted reward, RW); an **expected** failure is not surprising (self-correcting). |
| **reafference cancellation** — a self-caused, expected change is NOT surprising | Part 07/13 "tag self-caused changes; don't react to your own action (tickling yourself)" | `reafference_cancellation`: `app.open` success ⇒ `reafferenceCancelled`, not surprising; `Sanchalan.reafferent(before, after, selfCaused)` over **`Fresh.changedFrom`** — a self-caused front-app change is cancelled, the *same* change not caused by us is exafferent (news). Live: driver step n=2 `app.open` → `REAFFERENT(self-caused→cancelled)`, **no** reorient. |
| error → **Prerna** as the reward-prediction-error | Part 20 | `error_routes_to_prerna_as_rpe`: surprising failures push momentum negative; a fully-predicted success does not inflate it (noise floor — learning fires on error, Part 07 §11). |
| error → **Playbook** skill confidence, driven by **low error, not raw count** | Part 06 "automate a skill as it proves reliable" | `playbook_confidence_driven_by_low_error`: 10 low-error reps → conf > 0.9; one high-error rep pulls it back **despite** the long history; a different skill reinforced the *same count* with high error stays < 0.3. EMA toward `(1 − error)`, never count-based. |
| a **large** error → raised salience, a visible **reorient**, via **Dwar** | §C.2 efferent; Part 15 "a salient item reorients the priority field" | `large_error_raises_salient_reorient`: `surpriseSalience` monotone in magnitude = `Dhyaan.priority(base+mag, 1.0)`; `correct()` on a surprise publishes to the `sanchalan:surprise` Dwar channel + sets `lastSurprise`; an as-predicted outcome publishes nothing. Live: driver n=3 `REORIENT salience=1.00`. ⚠ Fix pass (BRAIN-AUDIT #3): the publish alone had no reader; the surprise now arms `Dwar.armBreak`, consumed by `VyomEngine.trustedCachedPlan` (re-plan). |
| the model **learns** (two-rate savings; persists) | Part 07 "two-rate learner; memory of errors; savings" | `model_learns_from_error` (first miss surprising → repeated misses stop being surprising as the estimate falls → a success raises it) + `model_persists_and_reloads` (the slow adapter survives a reload). |
| every predicted/executed step **defers to Seema** — no new autonomy | §E.1 "boundaries stay intact; `Sanchalan` defers to Seema; outward actions keep confirm-once" | `predict()` carries `Kalpana.foresee(...).risk` (Kalpana defers to Seema); `predict_prior_and_degradation` asserts a grave step's prediction is `Risk.GRAVE`. Sanchalan never executes anything — the Gate's confirm-once is unchanged. |

---

## Acceptance (§D Phase 4) — all met

1. ✅ **Every tool step logs a prediction + signed error in the trace.** Live driver (the real wired
   `runStep`): `SANCHALAN n=1 tool=web.search pred=0.80(c0.15) got=OK rpe=+0.40 err=0.20 lat=12ms` … one line
   per step.
2. ✅ **A surprising result (predicted success → failure) raises salience and is a visible reorient.**
   `SANCHALAN n=3 tool=fs.read … got=FAIL rpe=-1.60 err=0.80 lat=10ms REORIENT salience=1.00` + published to
   the `sanchalan:surprise` Dwar channel.
3. ✅ **A self-caused, expected change is not flagged surprising (reafference).** `SANCHALAN n=2 tool=app.open
   … got=OK … REAFFERENT(self-caused→cancelled)` — no reorient.
4. ✅ **Repeated successful sequences show rising Playbook confidence driven by low error, not raw count.**
   Proven in `playbook_confidence_driven_by_low_error` (a high-error skill stays low no matter the rep count);
   and the live learning run shows a learned `fs.read` success-rate → 0.00, after which the same miss produces
   `rpe=+0.00 err=0.00` — the error, not the count, is what moves the signals.

---

## Suite + in-app proof

- **Suite:** baseline **1524 passed / 0 failed**; after Phase 4, **1563 passed / 0 failed** (39 new
  deterministic checks in `Phase4Tests`, **verify-first** — written and green *before* `Sanchalan` was wired
  into the live loop, §E.3). **No existing test was edited**; the classic `WorkflowEngine` path and all
  tool/knowledge tests stay green because an engine without a `Sanchalan` set executes byte-identically to
  before (null ⇒ no predict, no observe).
- **In-path driver** (the real wired `WorkflowEngine.runStep` + `Sanchalan`, exactly as `VyomCore` wires it):

  ```
  ########  MULTI-STEP TASK — per-step predict → compare → correct  ########
  SANCHALAN n=1 tool=web.search risk=SAFE pred=0.80(c0.15) got=OK   rpe=+0.40 err=0.20 lat=12ms
  SANCHALAN n=2 tool=app.open   risk=SAFE pred=0.80(c0.15) got=OK   rpe=+0.40 err=0.20 lat=4ms  REAFFERENT(self-caused→cancelled)
  SANCHALAN n=3 tool=fs.read    risk=SAFE pred=0.80(c0.15) got=FAIL rpe=-1.60 err=0.80 lat=10ms REORIENT salience=1.00 (predicted-success→got-failure)
  ########  LEARNING: the same miss, repeated — surprise fades  ########
  SANCHALAN n=4..7 tool=fs.read pred=0.00 got=FAIL rpe=+0.00 err=0.00   ← learned; the miss is no longer news
  Dwar surprise channel = surprise on fs.read (predicted-success→got-failure)
  ```
- **In-app (`./run.sh`):** boots clean through engine + mind construction — `2. VyomEngine created` →
  `8. Boot fully complete`, POWERTRAIN doctor `ollama :11434 UP`, **zero exceptions / faults** in `app.log`
  (only the standard JVM restricted-method/`Unsafe` warnings present in every prior phase). The new
  `Sanchalan` construction + `engine.setSanchalan` wiring introduces no load-order or runtime fault.

---

## Latency guardrail (§E.1)

Per-step `predict`/`compare`/`correct` are in-memory: a `ConcurrentHashMap` lookup, a word-bounded
`Kalpana.foresee`, and an EMA update + a tiny atomic model write — **no per-step model call**. The warm
fast path (greeting/reflex) runs **no** tool step, so its ≈167 ms ftt / 416 ms done envelope is untouched; a
normal tool turn gains only the µs of the predict/observe pair per step. Confirmed no LAP regression on boot.

## Note on research/roadmap alignment

No contradiction found between the dossiers and the roadmap. Two shape nuances, resolved and flagged:

1. **`compare(Prediction, Result)` signature.** §C.2 sketches `Result`. A tool step's result is a
   `ToolResult` (ok/err) plus a measured latency; the primitive is `compare(Prediction, boolean ok, long
   latencyMs)` with a `ToolResult` convenience overload. Faithful to "actual vs predicted → signed error".
2. **"raises salience on Dhyaan's field."** `Dhyaan` is stateless/pure (no live field instance, per the Phase 1
   note), so a surprise raises salience by (a) computing it via `Dhyaan.priority(base+magnitude, 1.0)` and
   recording it on the `Error` + the trace (`REORIENT salience=…`), and (b) publishing a reorient to the
   **Dwar** `sanchalan:surprise` channel — the efferent the roadmap names. It is deliberately **not** added to
   `AskTool`'s enrichment set this phase (that would change answer-path behaviour); the channel is the
   forward-looking seam Phase 5 (`Bhaav`/ACh) reads from. Behaviour parity of the answer path is preserved.
