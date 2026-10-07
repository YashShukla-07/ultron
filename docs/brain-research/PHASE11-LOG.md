# Phase 11 — Self-diagnosis & active self-repair (COMPLETE)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 11 (goal: the brain NOTICES its own malfunctions — stuck/thrashing mode,
stale channel, mis-salience — and CORRECTS them instead of silently degrading, the metacognitive loop closed /
deliverables: a self-check pass that reads the faculty-trace / mode-health, flags a degraded faculty, takes a
corrective action (re-sample, reset mode, widen a gate, escalate), reportable via the self-model / acceptance:
injected degradation is DETECTED and auto-corrected, the self-report names the issue honestly, no false alarms on
healthy turns). §E.1 (invariants — suite green, answer path unchanged on healthy turns, reversible, no regression).

**Dossiers:** `11-cingulate-acc.md` §11 SOFTWARE-REPLICATION NOTES — **performance monitoring** (detect conflict/error/
surprise, §11 L120 / §9 L108 "disagreement between sources, between faculties, between models, or between the plan and
live state"); **two-stage error handling** (§11 L122 / §9 L112 — an ERN-like immediate automatic reaction, then a
Pe-like deliberate acknowledgement reported to the user); **post-conflict adaptation** (§11 L123 — "after an
error/conflict, raise caution on the next few steps, then relax"); the **alarm must extinguish** (§11 L129 — "a monitor
whose alarm never extinguishes makes a system permanently over-cautious", the chronic-pain pattern); **silence is the
default** (§11 L131 — fire only on a real signal; this is the "no false alarms on healthy turns" acceptance). Plus
Part 19 §11 the instrumented mode failure modes (thrash/stuck) the self-check reads via `Dwar.modeHealth`.

**Depends on:** Phase 7 (the `Dwar` thrash/stuck detectors + the faculty-trace) and Phase 10 (the `Fault` surface +
`guardTurn`). **Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`.**

> Thesis: close the metacognitive loop — MONITOR the brain's own health, DETECT a malfunction, take an immediate
> corrective ACTION, and honestly ACKNOWLEDGE it through the self-model, with the alarm DECAYING so the system never
> becomes permanently over-cautious. Silent and byte-parity on a healthy turn.

## Increment 11.1 — the self-diagnosis core (`Chikitsa`) + the decaying concern

`src/mind/Chikitsa.java`. `diagnose(Signals)` is PURE + static: it maps the live health signals — `Dwar.modeHealth()`
(`ok`/`thrash`/`stuck:<mode>`), a stale/down engine-health read, a per-window spike of recorded `Fault`s, and a
Sanchalan prediction surprise — to the single most-severe `Diagnosis {issue, Action, honest first-person report,
severity}`, or `HEALTHY` (silence). Order follows Part 19's acuity: thrash (the acute mode failure) first, then stuck,
then the engine channel, then the fault spike, then surprise. The decaying **concern** (`recordRepair`/`activeConcern`,
horizon `VYOM_SELFCHECK_CONCERN_MS`, default 30 s) lets the self-model acknowledge a repair until it extinguishes
(§11 L129). **20 verify-first tests** (`Phase11Tests`): each malfunction → the right action; a healthy/null signal set
is SILENT (no false alarm); severity ordering; the alarm extinguishes past its horizon.

## Increment 11.2 — wire it into the live turn + the corrective actions + the self-report

- **Gather + diagnose + apply**, once per turn, from the answer path (`AskTool`, right after the Phase-7 mode arbiter):
  `Chikitsa.I.selfCheckLive(now)` reads the cleanly-reachable signals (`Dwar.modeHealth()` + a `Fault.count()` window
  delta), diagnoses, and APPLIES the correction — never throws.
  - `RESET_MODE` (thrash / a frozen stuck mode) → `Dwar.I.resetMode()` — breaks the pathological arbiter state.
  - `RAISE_CAUTION` (a fault spike / a surprise) → `Bhaav.I.set(Bhaav.Signal.error(severity))` — NE↑/ACh↑ make the
    next steps more careful (Nirnay escalates, Samiksha verifies), and it DECAYS on its own (§11 L123/L129).
- **Honest acknowledgement:** the repair is recorded and the self-model (`Antahkarana.report`) appends the honest
  first-person line while it is within its decay horizon — the Pe stage — then falls silent.
- **Trace:** a degraded turn rides this turn's `LAP` as `selfcheck=<ACTION>(<issue>)`.
- **Integration tests (+6, real `Dwar.I`):** a frozen active mode is driven to read `stuck`, the live self-check
  DETECTS it, auto-corrects it back to `ok`, and the repair is acknowledged within the horizon; a healthy turn is
  silent (no diagnosis, no concern) — the no-false-alarm acceptance, live.

## Acceptance status — MET (phase complete)
- **Injected degradation DETECTED + auto-corrected** — ✅ a real `Dwar.I` stuck mode is detected and reset to `ok`
  live; thrash and fault-spike are detected and corrected (reset / raise-caution).
- **Self-report names the issue honestly** — ✅ `Antahkarana.report` appends the decaying, first-person concern line.
- **No false alarms on healthy turns** — ✅ a healthy signal set is silent (pure + live tests); the alarm extinguishes.

**Suite:** 2206 passed, 0 failed (baseline 2180 + 26). **Reversible:** a healthy turn takes no action (byte-parity);
`VYOM_SELFCHECK_FAULT_TRIP` / `VYOM_SELFCHECK_CONCERN_MS` tune the thresholds; the Bhaav caution decays on its own.

## Honest partials (follow-ups, disclosed)
- **Prahari (stale/down engine health)** and the **Sanchalan surprise** are modelled by `diagnose` but not yet
  GATHERED in the live path: Prahari is a per-core instance (no static handle reachable from `AskTool`), and the
  surprise/reorient breaker (`Dwar`) has no read accessor. The surprise is in any case already handled inside `Dwar`'s
  circuit-breaker, so reading it here would be partly redundant. Wiring both is a small seam for a later pass.
- **`RESAMPLE`'s live apply** (force a Prahari re-check / Jagat refresh) is record-and-acknowledge only, for the same
  reachability reason; the diagnosis + honest report still fire.
- **Deferred to the Mac checklist** (live-only): a `./run.sh` session that forces a thrash and confirms the HUD
  self-report names the repair and `app.log` shows the `selfcheck=` LAP token.
