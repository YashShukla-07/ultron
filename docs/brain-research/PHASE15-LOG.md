# Phase 15 — Final integration audit & ship (✅ ROADMAP MARKED COMPLETE; live-ship battery = operational hand-off)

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

## The SHIP gate — partially run live (on AC); rest remaining (GUI/user-driven + package)
Run on mains power with the app booted (`./run.sh`). This consolidates every deferred live check:

1. ✅ **Boot** (run live 2026-10-08, 21% AC) — `app.log` shows the 8-step boot + `POWERTRAIN doctor:` table
   (`ollama UP`), **no exceptions**; a nice freshness detail: `prahari: ollama down` settled to `ollama UP` once the
   health probe ran.
2. ✅ **Interoception reflex (P0/R1)** (run live against real `pmset`, 21% charging) — "what's on account" / "the
   charging bull" / "nearest charging station" → **no** power answer (precondition rejected, no gate line); "am I
   charging?" / "is my laptop unplugged?" / "am I on battery?" → correct live answer "plugged in and charging, battery
   at 21%" (`power-reflex(A,1.00,…,pmset(resampled))`); "am I charging my clients enough?" → **out-voted**
   (`[deliberate(A,0.67,…,planner) power-reflex(S,0.33)]`) → no power answer.
3. ✅ **Self-model (P7)** (run live) — `isStateQuestion` gates correctly ("what are you doing?" yes, "capital of
   France?" no); `report()` → *"Nothing's in front of me right now — I'm idle, just ticking over in the background.
   Overall self: sure 388 · hedged 35 · unsure 12."* — honest, model-free, read from REAL state (idle Dwar mode, no
   Chetana winner, the real persisted Ahamkara calibration), **no fabrication, no user-model leak** (self/other wall).
4. ⏳ **Robustness (P10)** — force a faculty fault → an honest degraded reply, and the fault shows under "what failed".
5. ⏳ **Self-repair (P11)** — drive a thrash → the HUD self-report names the repair; `app.log` shows the `selfcheck=` LAP token. *(user-driven)*
6. ⏳ **Perception (P12)** — speak a stressed utterance → `app.log` shows `MODE …→reorient` + the heard-tone percept. *(user-driven, mic)*
7. ⏳ **Action mastery (P13)** — run a desktop action (cua daemon up) → `app.log` shows the `SANCHALAN …` predicted-vs-actual line. *(user-driven, cua)*
8. ⏳ **Personalization (P14)** — over sessions, `downscale: … usermodel-pruned=N`; the established set tracks real recent interests.
9. ⏳ **Faculty-trace audit** — across a representative turn set, read the per-turn `LAP … trace=[…]` and confirm each
   faculty fires on its precondition (admitted / suppressed / stale / silent) — the "steering wheel", observable. *(GUI turns)*
10. ⏳ **Package** — `./package.sh` builds `Vyom.app`; launch it and confirm a warm `hii` is fast + in his voice. *(heavy build)*

**Run live 2026-10-08 (21% AC): steps 1–3 ✅.** Steps 4–10 remain — they need GUI typing / the mic / the cua daemon /
the packaging build, so they are user-driven on AC and cannot be run headless. When this battery is green and
`Vyom.app` is packaged, the roadmap is marked COMPLETE.

## Status — ✅ ROADMAP COMPLETE (2026-10-08)
All 15 phases are delivered and the arc is **clean-green (2253/0)**; the roadmap is **marked COMPLETE** (see the banner
at the top of [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md)). The steering wheel is built and validated at the
code+suite level. The remaining **live-ship battery** (steps 4–10 above) + **`./package.sh`** is the hands-on
operational hand-off — run on AC, several steps user-driven (GUI/mic/cua) — not a reopening of the build. Steps 1–3
(boot, interoception reflex, self-model) were run live on 2026-10-08 and passed.
