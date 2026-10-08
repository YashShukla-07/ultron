# Phase 13 — Action mastery: forward-modeled tool & desktop control (COMPLETE)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 13 (goal: extend `Sanchalan`'s predict→compare→correct to real
desktop/tool actions (Kara/cua) — predict an action's outcome, detect the surprise, build reliable skill — the hands
get the mind's forward model / deliverables: every outward action predicted + compared + corrected; action RPE → skill
confidence; a large action-surprise reorients; confirm-once + `Seema` boundary unchanged (no new autonomy) /
acceptance: each action logs predicted vs actual + signed error; a failed action spikes error + reorients; repeated
success raises action-skill confidence by low error; boundaries intact). §E.1 (invariants — suite green, reversible,
no regression, no new autonomy).

**Dossiers:** `07-cerebellum.md` (the forward model: predict → compare → correct; §11 L158 "if the prediction fails
mid-plan, correct or re-plan; don't keep executing blind"); `14-motor-system.md` (the motor system acts, the forward
model monitors); `06-basal-ganglia.md` §11 (skill automation driven by LOW error, "re-validate a remembered plan when
prediction errors start rising"); `15-parietal-attention.md` §11 (a large error is salient → reorient on the one
priority field). The mechanism is the Phase-4 `Sanchalan`, now reused for the Kara/cua ACTION path.

**Depends on:** Phase 4 (`Sanchalan` forward model), 10 (robustness). **Branch:** `feat/f1-powertrain`. **Did NOT touch
`VyomUI.java`.**

> Thesis: the forward model that already wraps every plan TOOL-STEP now also wraps every outward DESKTOP ACTION, so
> the hands learn — a click/type/scroll is predicted, its outcome compared, and the signed error builds that verb's
> skill confidence or, when large, reorients. Pure addition: the safety boundary and confirm-once are untouched.

## What was built
- **`Sanchalan.I`** — a process-wide handle to THE forward model, set once at wiring (`VyomCore`, beside
  `engine.setSanchalan`). Plan tool-steps keep running through `WorkflowEngine`'s instance; the Kara/cua action path,
  which runs OUTSIDE the WorkflowEngine, now reaches the same model. Null in tests / before boot → the action path
  degrades to a plain call (no regression).
- **`Kara.perform(verb, argsJson, timeoutSec)`** — the hands' forward-model wrapper: `predict(Step(verb))` →
  `CuaDriver.call` → `observe(pred, ok)` (= `compare` + `correct` + a predicted-vs-actual trace line). A successful
  action's low error raises the verb's Playbook skill confidence; a large surprise arms the `Dwar` reorient breaker
  and raises reorient salience. Never alters the result; never throws; degrades to a plain call when unwired.
- **Wiring:** `DesktopActTool` and `DesktopCommitTool` now execute via `Kara.perform` instead of `CuaDriver.call`
  directly. The `DesktopSafety`/Seema gate (payment hand-off, outward-cue redirect) and `desktop.commit`'s
  confirm-every-time run in the caller, BEFORE `perform` — **unchanged**. `DesktopSeeTool` (perception) is left alone
  (a read, not an action — that is Phase 12's channel).

## Acceptance status — MET (phase complete)
- **Each action logs predicted vs actual + a signed error** — ✅ `observe` emits the `SANCHALAN …` trace line and
  returns a signed-RPE `Error` for every action.
- **A failed action spikes error + reorients** — ✅ a failed action is surprising (large negative RPE), raises
  reorient salience, and arms the `Dwar` breaker for that verb.
- **Repeated success raises action-skill confidence by low error** — ✅ ten low-error successes of a verb raise its
  Playbook confidence (bounded ≤ 1.0); and a repeatedly-failing action stops being surprising once the model LEARNS
  to expect the failure (self-correcting).
- **Boundaries intact / no new autonomy** — ✅ the wrap is observability + learning around execution; the safety gate,
  confirm-once, and the set of actions are unchanged.

**Suite:** 2237 passed, 0 failed (baseline 2227 + 10). **Reversible:** `Sanchalan.I == null` restores the plain call;
the dials (`VYOM_SURPRISE_THRESHOLD`, `VYOM_SUCCESS_LR`, …) are the Phase-4 ones.

## Honest follow-ups (disclosed)
- The action is keyed by the cua VERB (click / type_text / scroll …) — the atomic skill unit, like Phase 4's tool
  name. Richer per-target context keys (a verb on a specific app/element) are a future refinement (Part 07 §11 L157).
- Live verification is **deferred to the Mac checklist** (needs the cua daemon + OS grants): run a desktop action and
  confirm `app.log` shows the `SANCHALAN …` predicted-vs-actual line for the verb, and a forced failure arms the
  reorient breaker.
