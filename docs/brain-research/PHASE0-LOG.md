# Phase 0 dev log — Freshness in `Jagat` (+ reflex widening)

> Proof that development tracks the science. Each deliverable → the research principle it honours →
> how it was verified. Anchors: principle numbers (P1–P13) point to
> [`00-synthesis.md`](00-synthesis.md) Part A; part numbers to [`NN-*.md`](.); the plan is
> [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md) §B.1 + §D Phase 0.

**Goal (Roadmap §D Phase 0).** Kill the stale-percept / frozen-replay class of bug (the "type `hii`
→ *Battery 12%, charging*" bug) with no architectural change. Four acceptance criteria:
1. `hii` → a greeting with **no** world-state injected.
2. A situational question with a stale battery → re-sampled or `(as of …)`-labelled, never a bare
   stale "now".
3. No cached answer replays an embedded live value.
4. New unit tests for `Fresh.ageMs/stale`, per-field horizons, and the reflex detector.

---

## Deliverable 1 — the `Fresh<T>` datum  ([`src/mind/Fresh.java`](../../src/mind/Fresh.java))

**Research principle.** Freshness Contract — **P2** "never serve a stale percept as 'now'"
([00-synthesis §2](00-synthesis.md)); the datum shape `(value, tSensed, tReceived, source,
reliability)` is taken verbatim from Roadmap §B.1, which derives it from **Part 10** (interoception
is a present-moment estimate stamped `as_of`, not a cached snapshot) and **Part 08** ("memory
answers *what WAS*; only perception answers *what IS*"). The `changedFrom` primitive implements the
change-detection half of **P1** (emit on change, not steady state).

**How it honours the science.** A reading is born with its timestamp; `ageMs()`/`stale(hz)` make age
explicit at every use. The record carries *no* method to print a value without its age, so the
illegal fourth move of §B.1 (a bare stale "now") is inexpressible — the type, not a convention,
enforces P2.

**Verification.** `PhaseZeroTests.fresh_contract` ✅ — `ageMs`/`stale(hz)` against a known 15 s/60 s
horizon, `present`/`none`, `now`/`at` stamping, `changedFrom` null-safety (14 checks).

---

## Deliverable 2 — `Jagat` returns per-field aged data  ([`src/mind/Jagat.java`](../../src/mind/Jagat.java))

**Research principle.** **P2** + **Part 10** firing preconditions ("the summary is recomputed on
demand and whenever a prediction error crosses a threshold"), with the per-field horizons from
Roadmap §B.1 (battery ~15 s, app/online ~30 s, time-of-day ~5 min, day/date hours). The three legal
moves at a use site — **refresh-on-demand**, **label with age**, **omit/decay** — are §B.1's, and
the illegal one (bare stale "now") is removed. Change-detection primitive from **P1**.

**How it honours the science.** Each field is a `Fresh<T>` built from the daemon snapshot with that
snapshot's sample time as `tSensed`. `forPrompt(question)` resolves each field through `fieldDisplay`
(string fields) / `onlineDisplay` (the online flag), which apply **exactly one** of the three legal
moves: current (inside horizon) → value as-is; stale-but-usable → value + `(as of N … ago)`; absent
or past the `HARD` horizon → omitted. The **battery** ("the bug field") additionally gets
refresh-on-demand: `battery(force)` re-samples `pmset` when the cache is stale(15 s) *or* the question
is a power question, stamping `source=pmset(resampled)`. Time is recomputed live every call. The
illegal move — a bare value with no age — is unreachable: every field goes through the resolvers, and
`Fresh` has no "print without age" method. `delta()` is the P1 change-detection mechanism (report on
change, not steady tick); per Roadmap §E.1 the *gating of emission* on change lands with `Dwar`
(Phase 1), so Phase 0 ships the tested mechanism and keeps the ambient line itself at parity.

**Verification.** `PhaseZeroTests.jagat_freshness` ✅ (22 checks): `fieldDisplay`/`onlineDisplay`
current-vs-labelled-vs-omitted, `asOf` labels, `isPowerQuestion`, `renderResolved` labels a stale
battery / omits an ancient one / keeps the live-time frame, and `delta()` steady→no-change /
changed→news via the `injectForTest` seam. The legacy `render(Snapshot)` + pure helpers stay
byte-identical, so `ToolTests` still passes. **Live-hardware proof:** `Jagat.battery(true)` re-sampled
to the OS ground truth (47%, `source=pmset(resampled)`, `ageMs=0`); `forPrompt("am I charging?")`
returned the fresh 47%, never a stale "charging".

---

## Deliverable 3 — widened reflex / greeting detector  ([`src/ai/FastRouter.java`](../../src/ai/FastRouter.java))

**Research principle.** **P4** default-closed gating / BRAIN-ROADMAP **§B.2 rule 3** "a greeting is a reflex: it
skips the whole enrichment stack". *(Corrected by BRAIN-AUDIT R7, 2026-10-07: this was attributed to Part 05,
which contains no greeting/reflex text.)* The exact-match `GREET` list missed `hii`/`heya`/elongations, so a
greeting fell through to the enrichment path that hard-injected world-state — half of why the
battery line survived.

**How it honours the science.** New public `FastRouter.isGreeting` matches exact GREET phrases **and**
loosely: it collapses letter-elongation (`collapseRuns`: "hiii"→"hi", "heyy"→"hey") and compares the
first token to a greeting stem, so `hii`/`heya`/`helloo`/`yooo`/`hi!` all read as greetings while real
words that merely start with those letters (`history`, `his`, `hidden`, `supper`, `yoga`) do not. The
widened detector drives three gates consistently: `isCasualChat` (→ `AskTool` skips the whole
enrichment block, so a greeting gets **no** world-state), `isDirectAsk`, and `complexity` (→ the
SIMPLE fast tier). A greeting carrying a real lookup ("hii what's the latest news") is still *not*
casual — correctness over speed.

**Verification.** `PhaseZeroTests.reflex_detector` ✅ (21 checks): the elongation/typo positives, the
look-alike negatives, `collapseRuns`, and that `hii` is now casual + SIMPLE while a lookup-bearing
greeting is not. **Live-hardware proof:** `isCasualChat` = true for `hii`/`heya`/`helloo`/`hello`,
false for `what's my battery level`.

---

## Deliverable 4 — strip live values from cached answers  (`Pratibha`, `PlanCache`)

**Research principle.** **Part 08** "memory answers *what WAS*; only perception answers *what IS*"
— a reflex (episodic recall) must never serve a perception/self-state question; **P2** frozen-replay
rule (cache the approach, regenerate any time-sensitive value); Roadmap §B.1 "cache the plan,
regenerate any time-sensitive words."

**How it honours the science.** A new pure predicate `Jagat.isLiveStateQuestion` recognises "what IS"
questions (power, connectivity, the clock/date, the current app) — deliberately scoped to
present-state phrasings so a stable concept ("how does the internet work", "what is a battery made
of") stays cacheable. `Pratibha.cacheable()` returns false for these (so a perception question is
never recalled *or* learned as a reflex), and `Pratibha.learn()` additionally refuses any answer that
embeds a live value (`Jagat.embedsLiveValue`: the ambient "(Right now: …)" line or a "NN% (charging)"
reading) — belt-and-suspenders so a parroted live value can't be frozen even behind a stable-looking
question. `PlanCache.get/put/reinforce` refuse a live-state goal, so a perception query is answered by
perception now, never replayed from a remembered approach. The plan cache still stores the *approach*
(its `List<Step>` is re-executed live) — only the live-state goals are excluded.

**Verification.** `PhaseZeroTests.frozen_replay` ✅ (16 checks): the predicate's positives/negatives,
`embedsLiveValue`, and that Pratibha/PlanCache refuse a live-state question yet still cache a genuinely
stable Q&A / task (regression guards).

---

## Suite + in-app proof

- **Suite:** baseline 1284 passed / 0 failed; after Phase 0, **1357 passed / 0 failed** (73 new
  deterministic checks), still green after a real `./run.sh` populated the workspace stores.
- **In-app (`./run.sh`):** GUI booted clean — "Boot fully complete", Powertrain `fast:8000` + Ollama
  `:11434` UP, no exceptions in `app.log`. Faculty behaviour proven on live hardware (driver over the
  real `FastRouter`/`Jagat`): `hii`/`heya`/`helloo` → casual (enrichment skipped); `am I charging?` →
  battery force-re-sampled to the true 47% (`source=pmset(resampled)`), never a stale "charging".
- **Acceptance criteria (Roadmap §D Phase 0):** 1 ✅ (`hii` reflex, no world-state) · 2 ✅ (power
  question re-sampled/labelled, never a bare stale "now") · 3 ✅ (no cache replays a live value) ·
  4 ✅ (unit tests for `Fresh.ageMs/stale`, per-field horizons, reflex detector).
- **Regression set:** [`regression-turns.md`](regression-turns.md) — 11 real turns captured as the
  Phase-1 behaviour-parity baseline.

## Note on research/roadmap alignment

No contradiction found between the dossiers and the roadmap. One sequencing nuance, resolved in the
roadmap's favour and flagged here: the task lists change-detection under Phase 0, while §E.1 says
"firing changes land only in Phase 2, behind the trace." Resolution — Phase 0 ships the
change-detection **mechanism** (`Fresh.changedFrom`, `Jagat.delta()`, tested) but does **not** yet gate
the ambient line's emission on change (that is a firing change, owned by `Dwar`/Phase 1–2). This keeps
Phase 0 a freshness fix with parity preserved, exactly as §E.1 requires.

> **Addendum (BRAIN-AUDIT R4, 2026-10-07).** `Jagat.delta()` and its last-reported bookkeeping were later
> **removed**: no phase ever consumed them. The "not every steady-state tick" half of change-detection is delivered by
> Phase-2 relevance gating (the world line reaches a turn only on a situational question); unprompted emit-on-change
> is a future firing behaviour. `Fresh.changedFrom` remains (used by `Sanchalan`'s reafference test). See
> [`BRAIN-AUDIT.md`](BRAIN-AUDIT.md) §R4.
