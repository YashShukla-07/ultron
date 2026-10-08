# Phase 15 — Final integration audit & ship (CODE-COMPLETE; live ship = the remaining gate)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 15 (goal: prove the whole rebuilt+tuned+hardened brain end-to-end, then
ship it — every faculty fires right, on fresh data, wired right / deliverables: a complete faculty-trace audit across
a representative turn set; the full deferred-Mac checklist run and green; packaged `Vyom.app` on the real engine; a
final BRAIN.md/roadmap reconciliation / acceptance: the end-to-end Mac battery passes; `./package.sh` + a live
`hii` / `am I charging?` / self-report all correct; no open deferred checks; suite green; the roadmap marked COMPLETE).

> This is not a code-build phase — it is the final AUDIT + SHIP. The code/suite/docs half is done here; the live Mac
> battery + packaging is the one remaining gate (it needs the app booted on AC, and parts of it are user-driven —
> speaking to it, triggering a desktop action — so they cannot be run headless).

## The arc, closed (Phases 0–14)
Every phase shipped research-anchored (§E.1 — each deliverable traces to a specific `docs/brain-research/` dossier
claim), verify-first (a deterministic driver reproduced each issue on the UNFIXED code before the fix), suite green,
reversible, `VyomUI.java` untouched.

| Phase | Delivered | Log |
|---|---|---|
| 0 | Jagat freshness + purged stale answer caches (the battery-class bug) | PHASE0 |
| 1 | `Dwar` thalamic relay/gate — one place context reaches a turn (parity) | PHASE1 |
| 2 | Firing discipline — relevance-gated enrichment (`Dhyaan` priority) | PHASE2 |
| 3 | Triage as a hierarchy (`Nirnay`, ambiguity-driven escalation) | PHASE3 |
| 4 | `Sanchalan` cerebellar forward model on plan tool-steps | PHASE4 |
| 5 | `Bhaav` neuromodulation (NE/5-HT/ACh) + EVC gating | PHASE5 |
| 6 | Learning hygiene + the staged `Manthan` sleep cycle (SHY prune) | PHASE6 |
| 7 | Integration — ignition, the mode arbiter, the reportable self-model | PHASE7 |
| 8 | Tuning — faster output, better understanding, hungrier to learn | PHASE8 |
| 9 | Quality — the engine + the online/cloud path | PHASE9 |
| 10 | Robustness — chaos/degradation + the `guardTurn` answer-path net | PHASE10 |
| 11 | Self-diagnosis & active self-repair (`Chikitsa` metacognition) | PHASE11 |
| 12 | Perception depth — vision & hearing as aged percepts through the gate | PHASE12 |
| 13 | Action mastery — the forward model on Kara/cua desktop actions | PHASE13 |
| 14 | Long-horizon personalization — the consolidating user-model | PHASE14 |

Plus the whole-brain audit (13 findings fixed) + the R1–R7 residual pass (verdict HEALTHY) in `BRAIN-AUDIT.md`.

## Code/suite gate — ✅ MET
- **Clean from-scratch rebuild** (`rm -rf build/classes` → full `javac` → `TestRunner`): **2253 passed, 0 failed**
  (grown from 1284 at the start of the brain work), ~8 s, on this Mac, 2026-10-08. Includes `VyomUI.java` in the compile.
- Deterministic + environment-independent (the Audit02 embedder flake was fixed in `ef95c38`).

## The SHIP gate — ⏳ remaining (live, on AC; parts user-driven)
Run on mains power with the app booted (`./run.sh`). This consolidates every deferred live check:

1. **Boot** — `app.log` shows the 8-step boot + `POWERTRAIN doctor:` table, no exceptions (already verified once, `98182c7`).
2. **Interoception reflex (P0/R1)** — "am I charging?" flips correctly with the charger; "what's on account" / "the
   charging bull" get NO power answer; "am I charging my clients enough?" is out-voted (`power-reflex(S,…)`).
3. **Self-model (P7)** — "what are you doing / how sure are you?" → an honest state report from real faculties.
4. **Robustness (P10)** — force a faculty fault → an honest degraded reply, and the fault shows under "what failed".
5. **Self-repair (P11)** — drive a thrash → the HUD self-report names the repair; `app.log` shows the `selfcheck=` LAP token.
6. **Perception (P12)** — speak a stressed utterance → `app.log` shows `MODE …→reorient` + the heard-tone percept.
7. **Action mastery (P13)** — run a desktop action (cua daemon up) → `app.log` shows the `SANCHALAN …` predicted-vs-actual line.
8. **Personalization (P14)** — over sessions, `downscale: … usermodel-pruned=N`; the established set tracks real recent interests.
9. **Faculty-trace audit** — across a representative turn set, read the per-turn `LAP … trace=[…]` and confirm each
   faculty fires on its precondition (admitted / suppressed / stale / silent) — the "steering wheel", observable.
10. **Package** — `./package.sh` builds `Vyom.app`; launch it and confirm a warm `hii` is fast + in his voice.

When this battery is green and `Vyom.app` is packaged, the roadmap is marked COMPLETE.

## Status
Phases 0–14 are **code-complete and clean-green (2253/0)**. Phase 15's audit + reconciliation is done here; the live
Mac battery + `./package.sh` above is the final ship gate and is the only thing between this branch and "shipped".
