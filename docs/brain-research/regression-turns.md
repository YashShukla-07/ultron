# Phase 0 → Phase 1 regression set

Captured **2026-10-03** on live hardware via the real `FastRouter` / `Jagat` faculties (not mocks).
Phase 1 (`Dwar`) is a **wiring-not-firing** refactor (Roadmap §E.1): it changes *how* context reaches
a turn, not *what* fires. So the parity signal that must stay identical is the **deterministic firing
decision per turn**, not the model's prose (which is non-deterministic and intentionally not frozen).

Each row is what the answer path decides before the model is called:
- **casual** — `FastRouter.isCasualChat` → a reflex that **skips the whole enrichment stack** (no world-state).
- **greeting** — `FastRouter.isGreeting` (the widened detector).
- **tier** — `FastRouter.complexity`.
- **liveState** — `Jagat.isLiveStateQuestion` → never served from a reflex / plan cache; battery re-sampled on use.
- **world line** — `Jagat.forPrompt(question)` after the Freshness Contract (or skipped for a reflex).

| turn | casual | greeting | tier | liveState | world line injected |
|---|---|---|---|---|---|
| `hii` | true | true | SIMPLE | false | (skipped — reflex) |
| `heya` | true | true | SIMPLE | false | (skipped — reflex) |
| `helloo there` | true | true | SIMPLE | false | (skipped — reflex) |
| `good evening` | true | true | SIMPLE | false | (skipped — reflex) |
| `am I charging?` | false | false | NORMAL | true | (Right now: … battery 47%.) — battery force-re-sampled |
| `what's my battery level` | false | false | NORMAL | true | (Right now: … battery 47%.) — battery force-re-sampled |
| `what time is it` | false | false | NORMAL | true | (Right now: … battery 47%.) |
| `am I online right now` | false | false | NORMAL | true | (Right now: … battery 47%.) |
| `what is a battery made of` | false | false | NORMAL | false | (Right now: … battery 47%.) — concept Q, stays cacheable |
| `explain quicksort` | false | false | COMPLEX | false | (Right now: … battery 47%.) |
| `what is the capital of France` | false | false | NORMAL | false | (Right now: … battery 47%.) |

**How Phase 1 uses this.** Re-run the same turns through the gated path after `Dwar` lands; every
column above must be unchanged (the world line's *value* may differ with real time/battery, but its
*shape* — which fields, each fresh/labelled/omitted — must match). Any divergence is a parity break
to explain before Phase 1 proceeds (Roadmap §E.3).

The bug cases are the first four rows (`hii` & friends: world-state **skipped**) and the battery row
(`am I charging?`: a **fresh** 47%, re-sampled, never a stale "charging").

**Phase 2 outcome (2026-10-04).** Phase 2 (firing discipline) changed exactly the **three non-situational
turns** — `what is a battery made of`, `explain quicksort`, `what is the capital of France` — where the world
line was over-injected: it is now `suppressed` at the gate (relevance 0 on a factual lookup; P5). The four
situational turns keep it (relevance 1.0) and the greetings stay reflex-skipped. Each change is documented and
proven in [`PHASE2-LOG.md`](PHASE2-LOG.md). Phase 1's `regression_parity` test stays green (it measures the
Phase-1 `admit` wiring path), so this file remains the Phase-0→1 baseline; the Phase-2 firing change is
proven in `Phase2Tests`.
