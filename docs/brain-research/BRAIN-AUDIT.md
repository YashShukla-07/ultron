# Vyom Brain — Whole-Brain Audit (Phases 0–8)

> **What this is.** A read-only review of the whole rebuilt brain: every committed phase (0–8), the two
> contracts (§B), the four new systems (§C), the faculty map (§A) and the invariants (§E). It is grounded in
> [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md), [`00-synthesis.md`](00-synthesis.md), the dossiers, and every
> `PHASE*-LOG.md`. **No code was changed.** Every behavioural claim below was either read in the code
> (`file:line`) or reproduced with a deterministic, throwaway driver compiled outside the repo. Its source and
> output are in the [appendix](#appendix--reproduction).
>
> **Audited:** `feat/f1-powertrain` @ `bda1e9e` (fast-forwarded into `claude/great-dirac-857prt`) · **Date:** 2026-10-04
> · **Phases in scope:** `10b763f` P0 · `74ec209` P1 · `6b45d15` P2 · `9f2c8a7` P3 · `32fdf83` P4 · `c3a94dc` P5 ·
> `65fe9f5` P6 · `b743e5f` P7 · `a1fa382` P8. (The `feat(desktop)` "Phase 1/2" commits belong to Kara's own track
> and are outside this audit. Phases 9–15 are defined in the roadmap but not built.)

---

# Residual fix pass — R1–R7 (2026-10-07, on top of `d076009`)

> **What this is.** The independent re-audit below left seven LOW residuals (R1–R7). This pass fixes them **one at a
> time**, each verify-first: a deterministic **integration** driver (real faculties wired together, in the failing
> condition) is written and run against the *unfixed* code to reproduce the issue, then the fix lands and the same
> driver proves it gone. Each R is committed + pushed on its own. Research anchors are quoted from the dossier at the
> cited line (§E.1). `src/ui/VyomUI.java` is not touched.

## Final verdict (residual pass, 2026-10-07 @ `c6824fd`): **HEALTHY** — R1–R7 all resolved or honestly documented

| | |
|---|---|
| **Suite** | **2152 passed, 0 failed** (baseline 1963) — full compile of `src/` incl. `VyomUI.java`, run on this Mac after the last fix. +191 checks from 9 new integration test files; 2 retired with the removed `Jagat.delta`. |
| **Fixed (code)** | R1 power reflex (+ two extra defects the driver found: answer polarity, and a stale reading asserted as now) · R4 `selectOne` wired / `delta` removed · R5 debounced persistence · R6a Prahari on the Freshness Contract · R6b reafference flags deviations |
| **Fixed (false claims)** | R2 research index · R3 EVC javadoc · R4 `selectOne` caller claims · R6c "wraps every tool step" · R7 two mis-anchors in 7 places |
| **Documented, not changed (with evidence)** | R6c direct tool calls stay outside Sanchalan (Part 07 §11 L157 context smearing + global efferents) · R6a routing advice keeps its hysteresis · R6d Netra/Karna → Phase 12 |
| **Open items, disclosed (not defects of Phases 0–8)** | richer Sanchalan context keys + foreground-only efferents before extending coverage (R6c) · Prahari as a `Bhaav` afferent (§C.3, unwired since Phase 5) · unprompted need-gated emit-on-change (R4) · `Iccha`/`Dharma` field-driven re-wire (PHASE2-LOG deferral) · R1's broad predicate stays true for a self-bound non-power sense ("am I charging my clients enough": reflex out-voted, battery line admitted as harmless context) |
| **Invariants** | `src/ui/VyomUI.java` untouched by every commit of this pass · no new autonomy · offline paths unchanged · each behaviour change reversible (`VYOM_ADMIT_THRESHOLD`, `VYOM_SANCHALAN_SAVE_MS=0`, `VYOM_REAFF_FLAG_DEVIATIONS=0`, or a single-commit revert) |

**Live verification (this Mac).** After R1, the real `VyomEngine.run` turn path (the entry the GUI calls) with real
`pmset`: "what's on account" and "tell me about the charging bull" got no power answer; "am I charging?" → *"No — you're
on battery, at 45%."* in 14 ms. After R7 (final code), the reflex against the real `pmset`: "am I charging?" → *"No —
you're on battery, at 2%."*, "is my laptop unplugged?" → *"Yes — you're on battery, at 2%."*, both non-power phrases →
no reflex. The full GUI boot was **not** re-run after R4–R7: the Mac was at 2% battery, and launching the engines risked
it sleeping mid-run.

**Mac checklist — ✅ RUN 2026-10-07 on AC power (`c61440b` build), all pass:**
1. ✅ `./run.sh` → `app.log` shows the 8-step `--- BOOT START ---` sequence ending "8. Boot fully complete", the
   `POWERTRAIN doctor:` readiness table (`ollama :11434 UP` · `fast :8000 not launched (Ollama 3B is the fast tier)`
   · `heavy :8001 off` · fast-warm `vyom-fast-trained:3b`), and **no exceptions** — only benign JVM/JavaFX
   native-access warnings. Every class this pass touched (`Sanchalan` save executor, `Jagat`'s tables) loaded clean
   at boot steps 1–2; clean SIGTERM shutdown (thread dump shows `main` parked in the JavaFX launch latch, no deadlock).
2. ✅ "what's on account" / "tell me about the charging bull" (+ "nearest charging station", "battery life of the
   iphone 15") → **null**, and **no** `power-reflex gate:` line emitted (the `selfPower()` precondition rejected them
   before the gate). Driven through the real `Jagat.I.powerReflex` seam (the exact call `VyomEngine.runInner` makes).
3. ✅ With the charger **in** (`pmset`: 4% charging): "am I charging?" → *"Yes — you're plugged in and charging,
   battery at 4%."*; "is my laptop unplugged?" → *"No — …"*; "am I on battery?" → *"No — …"*. Gate trace
   `power-reflex(A,1.00,…,pmset(resampled))`, polarity correct, answer matches `pmset`. (The charger-**out**
   "on battery" half was verified in the live-verification note above during the fix pass — both polarities now covered.)
4. ✅ "am I charging my clients enough?" → **null**; gate trace `[deliberate(A,0.67,…,planner) power-reflex(S,0.33)]`
   — the deliberate bid out-votes the reflex, exactly the R1 self-bound-non-power case.
5. ✅ HUD chip = `Prahari.summary()`, whose Freshness-Contract behaviour ("clouds N/M · ollama up|down", age label
   only when stale) is pinned by `AuditR6PrahariFreshnessTests` (in the 2152).
6. ✅ Sanchalan debounced disk write (one write ~2 s after a plan, not per step; shutdown flush) is proven by
   `AuditR5SanchalanSaveTests` — real `WorkflowEngine` + real `Sanchalan`, disk inspected mid-plan (in the 2152).

## Resolution log

| R | Status | Fix (one line) | Integration test (BEFORE → AFTER) | Research anchor (verified in dossier) |
|---|---|---|---|---|
| **R1** | ✅ **RESOLVED** `f33f5ee` | Power reflex: word-bounded, **self-bound** reading; routed **through the `Dwar` gate** as a reflex-vs-deliberate bid so it can be out-voted; freshness enforced at the gate; answer matches the question's polarity | `AuditR1PowerReflexTests` (37 checks): **17 FAIL → 0 FAIL** | Part 10 §11 L137, L123, L125 · Part 06 §4 L78-81, §11 L170, L171, L180 · Part 05 §11 L174 · §B.2 |
| **R2** | ✅ **RESOLVED** `5f92aa9` | `README.md` status table: Parts 15–24 + synthesis linked and marked ✅ Done (structure noted for 24 + synthesis); blueprint index extended to 15–24; "continues on next" → complete. Also the ROADMAP "Sections written" table (D said "Phases 0–7", line ranges stale) | `AuditR2DossierIndexTests` (102 row-level checks, README ↔ files on disk): **33 FAIL → 0 FAIL** | n/a (doc index) — §E.1 needs a truthful index to verify anchors against |
| **R3** | ✅ **RESOLVED** `ca5697d` | `Dhyaan.expectedValueOfControl` javadoc rewritten to the truth: AskTool **gates** Samiksha on it via `worthSpending` + the Bhaav-read `spendThreshold()`; Nirnay only **records** it; Kalpana does **not** read it | `AuditR3EvcCommentTests`: doc-truth guard **3 FAIL → 0**; the behaviour pin (same turn skipped at rest, RUN under ACh↑) passed **both** before and after — proving the code was right and only the comment lied | n/a (comment truth) — the wiring it describes rests on Part 02 §3 L91 *"Expected uncertainty. ACh tracks how known the unreliability of current cues is"*, as cited at `spendThresholdFor` |
| **R4** | ✅ **RESOLVED** `43f82d6` | `Dhyaan.selectOne` **wired** into `Antahkarana.pickTarget` (the DMN's choice of what to mull — behaviour-identical) and its javadoc's three false caller claims corrected; `Jagat.delta` + its write-only bookkeeping **removed with a note** (never consumed; the rule it was for is met by relevance gating, the rest is a future firing feature) | `AuditR4DeadSeamTests` (12 checks: no dead seam in production + a DMN parity pin through the real `Chetana.I` workspace): **6 FAIL → 0**; the parity pin passed before AND after | Part 06 §4 L74 *"A general action-selection device for movements, thoughts and goals"*; §10 L156 *"Release one option and actively suppress its competitors: winner-take-all with a tonic veto"* |
| **R5** | ✅ **RESOLVED** `8867aa9` | `model.tsv` persistence **debounced** onto a background daemon (one write per `VYOM_SANCHALAN_SAVE_MS` window, default 2 s; shutdown-hook flush on the live instance); `0` restores the legacy per-step write | `AuditR5SanchalanSaveTests` (9 checks, real `WorkflowEngine` + real `Sanchalan`, a tool that inspects the disk mid-plan): **1 FAIL → 0** (a written model seen at 4 of 5 steps → 0; 5 writes → 1) | Part 07 §11 L155 *"Keep a fast adapter (this session) and a slow adapter (consolidated over days)"*; §8 L118-120 · §E.1 latency invariant |
| **R6a** Prahari | ✅ **RESOLVED** `c06dd7b` | Prahari's read-outs brought **on the Freshness Contract** (§B.1 names it, horizon ~60 s): `summary()` plain when fresh / "(as of N min ago)" when stale / "health unknown" past 10 min or before any check; `ok()` drops a decayed alarm; new `health()` returns a `Fresh` datum. Routing advice (`usable`) deliberately **not** aged out — documented why | `AuditR6PrahariFreshnessTests` (8 checks, real `Prahari` driven through the router's `observe` signal, injected clock): **4 FAIL → 0** | §B.1 horizon table L151 + "Applies to … Prahari" L170 · Part 10 §11 L125 · Part 05 §11 L174 |
| **R6b** reafference | ✅ **RESOLVED** `083e0ca` | `Sanchalan.compare` cancels only a **predicted** self-effect; a self-caused success the model predicted would fail is **flagged** (better-than-predicted → REORIENT → gate breaker). Reversible: `VYOM_REAFF_FLAG_DEVIATIONS=0` | `AuditR6ReafferenceTests` (5 checks, real `WorkflowEngine` + `Sanchalan` + `Dwar` breaker): **3 FAIL → 0** | Part 13 §10 L103, §11 L129 · Part 07 §10 L139 · synthesis §2 L15 |
| **R6c** direct tool calls | 📄 **DOCUMENTED (not wired — research says don't yet)**; false claims ✅ fixed `772d40e` | Grounding/Bodh/Gyan's direct calls stay outside Sanchalan: the context key is the tool name, so pooling them would smear errors across contexts, and the efferents are global. The two comments claiming it "wraps every tool step" corrected; the real scope pinned | `AuditR6SanchalanScopeTests` (6 checks: doc-truth + a real-`Registry` pin, plan step modeled / `Grounding.web` not): **3 FAIL → 0** | Part 07 §11 L157 *"so that the error lands on the right context and doesn't smear across all of them"* |
| **R6d** Netra/Karna | 📄 **SCHEDULED** (Phase 12) | Perception into `Dwar` with aged percepts is Phase 12's stated deliverable — scope, not a defect of Phases 0–8 | n/a | BRAIN-ROADMAP §D Phase 12 L592-601 |
| **R7** | ✅ **RESOLVED** `c6824fd` | Both mis-anchors corrected **everywhere they occurred** — the greeting-reflex rule re-cited to BRAIN-ROADMAP §B.2 rule 3 (+P4) in 6 places (PHASE0-LOG, `FastRouter` ×2, `Dwar`, `PhaseZeroTests` ×2 — the audit had named only the log); "separate content from parameters" re-cited to Part 02 §10 in PHASE8-LOG | `AuditR7CitationTests` (6 checks, scans all of `src/` + every phase log; verifies the corrected anchors contain the claim): **3 FAIL → 0** | Part 02 §10 L183 *"Separate content from parameters"*; BRAIN-ROADMAP §B.2 L205 |

### R1 — the power reflex fired on substrings and could not be out-voted → ✅ RESOLVED

**Reproduced first** (driver against the unfixed code: the real `Jagat.I.powerReflex` seam — the exact call
`VyomEngine.runInner` makes — plus the real `Dwar` gate fed by the real `Enrich.standard` jagat enrichment, a real
file-backed `PlanCache`, and a deterministic battery probe in place of `pmset`). **17 failing checks**, and the driver
found **two defects beyond the audit's description**:

| Input | Unfixed behaviour | Why it's wrong |
|---|---|---|
| "put it on account", "tell me about the charging bull", "where is the nearest charging station", "stop overcharging my customers", "is my phone charging", "what's the battery life of the iphone 15", "what's my battery health", "am i charging my clients enough" | **"No — you're on battery, at 51%."** (+ a forced `pmset` on each: 7 probes) | substring keys (`on ac` ⊂ "on ac\|count", `charging` ⊂ "over\|charging"), no self-binding (another device / the statue / billing), an attribute the datum can't answer |
| "is my laptop unplugged?" on battery | **"No — you're on battery"** | *new:* **polarity** — every ask was answered as "am I charging?", so the reply contradicted itself |
| "am i charging?" when `pmset` fails and the cached reading is 5 min old | **"No — you're on battery, at 51%."** | *new:* **§B.1 violation** — `battery(true)` fell back to the stale cache and the reflex asserted it as *now* |
| `gatedLine` / jagat enrichment / `PlanCache` on "put it on account", "the charging bull" | forced `pmset`; battery line **admitted** into the answer; concept question **blocked from cache** | the same substring predicate feeds every consumer (`isPowerQuestion` → `isLiveStateQuestion` → `isSituationalQuestion`) |

**Fix** (`src/mind/Jagat.java` — `powerRead`/`isPowerQuestion`/`isPowerStateQuestion`/`powerReflex`/`powerAnswer`;
`src/core/VyomEngine.java` call site):
1. **Word-bounded, self-bound precondition.** Utterances are tokenised (whole words — never substrings; "on ac" is a
   two-token phrase). A power variable fires only when **bound to the self**: a self referent (I / my / you / it /
   this / the Mac / laptop …) followed, through only neutral words, by the variable ("am I charging", "is my laptop
   plugged in"), or an utterance with no competing content at all ("battery?"). "is my **phone** charging" does not
   bind; a conceptual framing ("how does charging work") is excluded. Anchors: §B.2 "never on a keyword"; Part 10 §11
   L137 *"Mode switching on a timer or by keyword instead of by salience"* (a listed simplification mistake); Part 10
   §11 L123 *"Self/other mapping"* — the same state vocabulary describes others, so the referent decides whose state.
2. **Routed through the gate, so it can be out-voted.** The reflex no longer hard-short-circuits: two candidates bid
   on `Dwar`'s one priority field and `Dwar.admit(…, budget 1, ADMIT_THRESHOLD)` releases one and inhibits the other —
   the **reflex** bids its *coverage* (how much of the utterance its single datum explains), the **deliberate**
   controller (the planner) bids the remainder. A tie goes to deliberation. Anchors: Part 06 §4 L78-81 *"Two
   controllers, arbitrated by uncertainty … Control goes to whichever is likely to be more accurate at that moment"*;
   §11 L170 *"Default veto … release one and inhibit the rest"*; §11 L171 *"Conflict → hold. When the top two candidates
   are close … raise the threshold"*; §11 L180 *"Arbitrate cached vs deliberate by reliability"*. Observable in the
   faculty-trace (one `power-reflex gate:` line per fired turn), e.g. `[deliberate(A,0.67,…) power-reflex(S,0.33)]`.
3. **Freshness at the gate.** The released reflex's answer carries the battery datum's real `tSensed` and the battery
   horizon, so a failed re-sample + stale cache is **withheld** (`power-reflex(stale,300000ms)`) and the turn falls
   through. Only the winning bid probes the hardware (the gate's lazy relay), so an out-voted reflex costs no `pmset`.
   Anchors: Part 10 §11 L125 *"every reply about the self pulls a fresh raw reading"*; Part 05 §11 L174 *"drop
   anything outside its validity window"*.
4. **Polarity-matched answer.** yes/no on charging, yes/no on being on battery, or a plain statement for a level ask.

**AFTER:** `AuditR1PowerReflexTests` **37/37 green**; suite **1963 → 2000 passed, 0 failed**; the pre-existing
`PowerReflexTests` / `PhaseZeroTests` / `Phase2Tests` power checks unchanged and green.

**Live (this Mac, the real `VyomEngine.run` turn path the GUI calls, real `pmset`):**

| Ask | Live result | Verdict |
|---|---|---|
| "what's on account" | planner answer (it read it as a mailbox request); **no `power-reflex gate` line** (precondition never fired); `jagat(S,0.00)` | ✅ no power answer |
| "tell me about the charging bull" | a full explanation of Arturo Di Modica's Wall Street sculpture | ✅ no power answer |
| "am I charging?" | **"No — you're on battery, at 45%."** in 14 ms; `[deliberate(S,0.00) power-reflex(A,1.00,1ms,pmset(resampled))]`; `pmset`: 45%, discharging | ✅ fresh + correct |

**Honest residuals (LOW, by design).** The *broad* predicate (`isPowerQuestion` — fresh world line, never-cache) stays
true for a self-bound non-power sense such as "am I charging my clients enough": the reflex is out-voted there, but the
battery line is admitted as context and the goal is not plan-cached. Kept deliberately — tightening it by coverage would
drop "why is my battery draining so fast" (a genuine self-power diagnostic, coverage 0.25) from the world line. A false
negative of the reflex costs only latency (the planner answers with a fresh world line); a false positive costs
correctness — the asymmetry is why ties go to deliberation. **Reversible:** one commit; the release bar is the gate's
env-tunable `VYOM_ADMIT_THRESHOLD`.

### R2 — the research index said the anchor dossiers didn't exist → ✅ RESOLVED

**Reproduced first:** `AuditR2DossierIndexTests` cross-checks the README status table against the dossiers on disk
(every `NN-*.md` has a row that links it and says Done; no row claims "Not written" for an existing part; every link
resolves). Against the unfixed README: **33 FAIL** — Parts 15–24 and `00-synthesis.md` (all present since `a1bc26c`,
2026-10-03, and cited throughout the code and this audit) had no link and "⏳ Not written".

**Checked before marking Done (no new false claim):** Parts 15–23 carry all 13 template sections (18/19/23 merge §2–3
under one heading; every one has §11 SOFTWARE-REPLICATION NOTES and §13 Sources). Part 24 and the synthesis are
cross-cutting capstones with their own declared structure (13 principles + Sources; principles → AI failure modes →
priority order) — the table now says so instead of implying the region template.

**Fix:** the eleven rows are linked + ✅ Done; the Method line now says the study is complete (`a1bc26c`); the
"Where the Vyom blueprints are" index gains Parts 15–24 (each row taken from that dossier's actual §11 heading). The
same stale-index defect in `BRAIN-ROADMAP.md` "Sections written" (§D described as "Phases 0–7"; §E given as lines
511–592, actually 641–716) is corrected. **AFTER:** 102/102 green; suite **2000 → 2102 passed, 0 failed**.


### R3 — a comment said the EVC gate was inert; it is live → ✅ RESOLVED

**Reproduced first:** `AuditR3EvcCommentTests` drives the real global `Bhaav.I` bus and the live gate's own
composition (stakes = `Dhyaan.salience` of a real question; decision = `Dhyaan.worthSpending(stakes, conf,
Dhyaan.spendThreshold())`, exactly as `AskTool:351` calls it). On the unfixed code the **behaviour** checks PASS — the
spend bar falls 0.0500 → 0.0330 under ACh↑ and the same turn flips skipped → RUN — while the **doc-truth** checks FAIL
(3): the javadoc still said *"neuromodulation is NOT wired yet … the live answer path does not yet consult it"*. So
the code was right and the comment contradicted it.

**Fix:** the javadoc now lists the real consumers — AskTool **gates** the Samiksha cross-check on it (Bhaav-tuned bar:
ACh lowers it, NE does not at the shipped span 0, resting = `SPEND_THRESHOLD`); `Nirnay` **records** it in the triage
trace but escalates on ambiguity (#10); `Kalpana`'s simulation is gated by its own irreversibility check (a GRAVE step),
not this score. Each claim was checked at its call site (`AskTool.java:351`, `Nirnay.java:148-154`,
`VyomEngine.java:704-705`). **AFTER:** 6/6 green; suite **2102 → 2108 passed, 0 failed**.


### R4 — dead seams that claimed to be live → ✅ RESOLVED (one wired, one removed)

**Reproduced first:** `AuditR4DeadSeamTests` scans the production tree (`src/`, minus tests) and fails if a brain
primitive is dead: `Dhyaan.selectOne` had **0** production callers while its javadoc said `Dwar.admit`, `Iccha` and
`Dharma` all selected through it (none did); `Jagat.delta()` existed with **no** consumer (its javadoc: "the gate (Dwar,
Phase 1) will consume it" — Phase 1 shipped without it) while every world line paid to update its bookkeeping. **6
FAIL** on the unfixed code. A second, behavioural part drives the real `Chetana.I` workspace through the production
call `Antahkarana.pickTarget(Chetana.I.recent(12), …)` and pins its choice (vetoes, winner-take-all, first on a tie,
default veto) — it **passed before and after**, which is the parity proof for the refactor below.

**Fix — `selectOne`: wired, not deleted.** The default-mode network choosing which unresolved concern to mull is a
genuine select-one over thoughts, so `pickTarget` now builds the salience field (vetoed candidates at 0 — the default
veto) and releases through `Dhyaan.selectOne`. Behaviour-identical for any bar > 0 (the live bar is 0.5; the existing
`KnowledgeTests.antahkarana_innerlife` checks are unchanged and green). The javadoc now names the real caller and says
plainly that `Dwar.admit` reads the same field via `rank` (budget 1 = select-one, as R1's reflex bid uses it) and that
`Iccha`/`Dharma` select by their own cascade + veto, not this primitive (the PHASE2-LOG deferral stands). Anchors:
Part 06 §4 L74 *"A general action-selection device for movements, thoughts and goals"*; §10 L156 *"Selection by
disinhibition … Release one option and actively suppress its competitors: winner-take-all with a tonic veto"*.

**Fix — `delta`: removed with a note.** Nothing ever consumed it. §B.1's "not every steady-state tick" is already met by
Phase-2 relevance gating (the world line enters a turn only on a situational question); the other half — a change
surfacing *unprompted* (e.g. battery crossing into LOW on an unrelated turn, Part 10 §11 L119 "Need-gated relevance")
— would be a **new firing behaviour** with its own acceptance, not a cleanup, so it is not invented here. The
bookkeeping (`lastBattery/lastApp/lastOnline/everReported/recordLast`) went with it; `Fresh.changedFrom` stays (live in
`Sanchalan`'s reafference test). The two `PhaseZeroTests` delta checks were retired with it; dated addenda in
`PHASE0-LOG.md` / `PHASE2-LOG.md` keep the history from reading as current. **AFTER:** 12/12 green; suite **2108 → 2118
passed, 0 failed** (+12 R4, −2 retired delta checks).


### R5 — the forward model wrote its file on every tool step → ✅ RESOLVED

**Reproduced first:** `AuditR5SanchalanSaveTests` runs a real 5-step plan through the real `WorkflowEngine` with the real
`Sanchalan` attached (predict → run → observe → `updateModel`), using a scripted tool that **looks at the disk from
inside each step**. On the unfixed code it saw a freshly-rewritten `model.tsv` at **4 of the 5 steps** — each step's
`observe` had rewritten the file synchronously on the step's own thread (5 atomic rewrites for 5 steps).

**Fix:** `updateModel` now marks the model dirty and arms **one** background write per window (`VYOM_SANCHALAN_SAVE_MS`,
default 2000 ms, on a low-priority daemon); every step inside the window rides that write. `flush()` writes immediately
if dirty (used by a JVM shutdown hook on the live instance, and at test persistence boundaries). **Why it is safe:** the
file holds only the **slow** adapter (`load()` resets the fast one to it) — Part 07 §11 L155 *"Keep a fast adapter (this
session) and a slow adapter (consolidated over days)"*, §8 L118-120 *"a slow process that learns weakly but retains"*
(rate 0.05/observation) — so a hard crash loses at most one window of 5% nudges, while a clean exit loses nothing.
**Reversible:** `VYOM_SANCHALAN_SAVE_MS=0` restores the write-every-step (pinned by a test).

**AFTER:** 9/9 green — 0 mid-plan writes, **1** batched write for 5 steps, a no-op flush writes nothing, a reload holds
all 5 samples and the slow adapter **exactly** (1 − 0.2·0.95⁵ = 0.8452…), the background timer persists on its own, and
debounce 0 is the legacy behaviour. Two existing reload tests now flush at the persistence boundary first:
`Phase4Tests.model_persists_and_reloads` (it failed without the flush — the right catch) and `Audit05` (whose ±0.05
tolerance silently accepted the 0.80 prior as "0.772" — tightened to ±0.001 so it really tests persistence). Suite
**2118 → 2127 passed, 0 failed**.


### R6 — known-partial coverage → resolved where it was a defect, documented where it is scope

R6 bundled four items. Each was triaged on evidence; the defects were fixed verify-first, the scope items documented.

#### R6a — Prahari's health read-outs carried no age → ✅ RESOLVED

**Is it on the answer path?** No — traced every consumer: the router (`usable`), the HUD chip/detail (`summary`,
`snapshot`, via `VyomEngine.healthSummary`/`prahari()`), and Vaani's STT report (`observe`). Nothing from Prahari enters
a turn, so it needs no `Dwar` enrichment. **But §B.1 names it explicitly** ("Applies to: Jagat (all fields),
**Prahari**, …", L170; horizon table L151 "health (Prahari) ~60 s"), and its read-outs asserted a reading as *now*
regardless of age.

**Reproduced first** (`AuditR6PrahariFreshnessTests`, real `Prahari`, health driven through `observe(...)` — the same
real-call signal the router sends — and published as a cycle ends, with an injected clock): **4 FAIL** — before any
probe the chip said **"clouds 0/0 · ollama up"** (a claim with no reading); a reading **3 min** old and one **11 min**
old were both still **"clouds 1/2 · ollama up"**; and a frozen DOWN kept `ok()` (the orb tint) alarmed forever.

**Fix:** the snapshot's publish time is recorded and every read-out applies the three legal moves — plain inside 60 s;
"(as of N min ago)" past it (`Jagat.asOf`); "health unknown (no check in N min)" past 10 min or "checking" before the
first cycle; `ok()` raises no alarm from a decayed reading; `health()` exposes the whole view as a `Fresh` datum. In a
healthy run the loop re-publishes every ~5 s, so the HUD text is unchanged — the contract turns that assumption into a
guarantee. Anchors: §B.1 (above); Part 10 §11 L125 *"every reply about the self pulls a fresh raw reading"*; Part 05
§11 L174 *"drop anything outside its validity window"*.

**Documented, not changed — routing advice.** `usable()` is a control signal re-sampled by every real call and every
5 s probe, with explicit anti-flap hysteresis (3 real failures in; cooldown + 2 successes out). Decaying a DOWN to
"usable" on a timer would route live turns back into a provider that just failed three times — the flapping the class
exists to prevent. An unknown model is already optimistic (the decay-to-empty move). Pinned by a test. **Still open,
disclosed:** §C.3 lists Prahari as a `Bhaav` afferent (health → urgency), which Phase 5 never wired; Phase 9 is the
next phase that touches Prahari. **AFTER:** 8/8 green; suite **2127 → 2135 passed, 0 failed**.


#### R6b — reafference cancelled exactly the self-effects it should have flagged → ✅ RESOLVED

**The defect, precisely.** `compare()` set `reaff = selfCaused && ok` and `surprising = !reaff && mag ≥ 0.5`. A
*predicted* self-caused success has a small error and is never surprising anyway — so the cancellation only ever changed
the outcome in the **deviating** case (a self-caused success the model expected to fail), which is precisely what the
research says to flag: Part 13 §10 L103 *"Subtract the predicted consequences of your own actions, and flag
deviations"*; §11 L129 *"Self-caused changes are suppressed unless they deviate from expectation"*; Part 07 §10 L139
*"Subtract what you predicted from your own actions"*; synthesis §2 L15 *"cancel self-effects but flag deviations from
them"*.

**Reproduced first** (`AuditR6ReafferenceTests`: the real `WorkflowEngine` runs a self-causing `app.open` with the real
`Sanchalan` attached; it fails 8× until the model expects failure — `pred=0.01` — then succeeds). Unfixed trace:
**`pred=0.01 … got=OK err=0.99 … REAFFERENT(self-caused→cancelled)`** — the largest possible prediction error silently
cancelled; no REORIENT, the `Dwar` circuit-breaker not armed. **3 FAIL.**

**Fix:** cancel only when the self-effect matched the prediction (`mag < SURPRISE_THRESHOLD`); a deviating one is
flagged like any other better-than-predicted surprise. **AFTER:** the same step logs `REORIENT salience=1.00
(better-than-predicted)` and arms the gate's breaker; a predicted self-effect (the 0.80 prior) is still cancelled —
`Phase4Tests.reafference_cancellation` unchanged and green. 5/5; suite **2135 → 2140 passed, 0 failed**. Reversible
via `VYOM_REAFF_FLAG_DEVIATIONS=0`.


#### R6c — "wraps every tool step" was false; the gap is the right call for now → 📄 DOCUMENTED + claims ✅ fixed

**The facts, pinned first.** `AuditR6SanchalanScopeTests` builds one real `Registry` shared by the real
`WorkflowEngine` (+ real `Sanchalan`) and the real `Grounding.web`: a **planned** `web.search` step is forward-modeled
(samples 0 → 1); the **same tool** called by `Grounding.web` is not (0). That pin passed before and after — it is the
real scope. The doc-truth part failed **3** on the unfixed tree: `Sanchalan`'s javadoc ("It wraps every tool/action
step") and `VyomCore`'s wiring comment ("It wraps every tool step") both claimed full coverage.

**Why not wire the direct calls now** (8 call sites: `Grounding.web`, `Bodh`'s evidence search, `Gyan`'s background
web.search/fetch/image/look/goto+read): (1) the forward model's context is the **tool name**, and Part 07 §11 L157
asks to *"represent the context of each prediction richly … so that the error lands on the right context and doesn't
smear across all of them"* — a background, often-offline Gyan fetch filed under the same `web.search` key as a planned
step would teach the plan path the wrong expectation; (2) Sanchalan's efferents are **global** (`Dwar.armBreak`, NE
percept invalidation, `Bhaav`), so idle-time failures would perturb the live mind — the transient-failure → surprise →
arousal coupling that BRAIN-AUDIT #4/#5 dismantled. Coverage should grow only with richer context keys and
foreground-only efferents — **an open item**, alongside Phase 13's forward-modeled tool/desktop control. **Fix:** both
comments now state the plan-step scope, name the bypassing faculties, and give the reasons. 6/6 green; suite **2140 →
2146 passed, 0 failed**.

#### R6d — Netra/Karna not yet through the gate → 📄 SCHEDULED (Phase 12)

BRAIN-ROADMAP §D Phase 12 (L592-601) is exactly this: *"Wire `Netra` (vision) and `Karna` (prosody) through `Dwar`
with the Freshness Contract (aged percepts)"*, with acceptance *"perception never asserted as 'now' without its age"*.
Not a defect of the built Phases 0–8; left to its phase.


### R7 — two research mis-anchors → ✅ RESOLVED (in all seven places, not just the two logs)

**Verified, not taken on trust:** Part 05 (`05-thalamus.md`) contains **no** "greeting" or "reflex" text at all — the
rule "a greeting is a reflex: it skips the whole enrichment stack" is BRAIN-ROADMAP §B.2 rule 3 (L205), with P4
(default-closed) as its research basis. Synthesis **P11** is *"Embodied value and homeostatic set-points"*; "Separate
content from parameters" is Part 02 §10 principle 1 (L183). (Phase 5's own use of P11 — "homeostatic set-points →
urgency" — matches the synthesis and is left as is; `Enrich`'s Part 05 citation is for the driver/modulator split,
which Part 05 L8 does state.)

**Reproduced first:** `AuditR7CitationTests` scans every `src/` file and every `PHASE*-LOG.md` (not a fixed list) —
**3 FAIL**, and it found the greeting mis-anchor in **six** places, not the one log the audit named: `PHASE0-LOG.md:69`,
`FastRouter.java:333` and `:431`, `Dwar.java:86`, `PhaseZeroTests.java:6` and `:93`; plus `PHASE8-LOG.md:13` for P11.

**Fix:** each re-cited to the claim's real source, with a dated correction note in the two logs. The test also checks
the corrected anchors genuinely contain the claim. **AFTER:** 6/6 green; suite **2146 → 2152 passed, 0 failed**.

---

# Independent re-audit — 2026-10-07 @ `d3c38d7` (whole brain, Phases 0–8 + the fix pass)

> **Why this section exists.** The body below is the *original* whole-brain audit (written at `bda1e9e`) and the
> fix-pass resolution log that closed its 13 findings. This top section is a **fresh, independent re-audit at the
> current HEAD** (`d3c38d7`) — a different reviewer re-opening the whole brain and asking: do the fixes actually
> hold *in the code that is checked in now*, is every research anchor *really in the named dossier*, and did the
> fix pass (or the one post-audit commit) introduce anything new? **No code was changed.** Every claim here was
> read in the current source (`file:line`) or produced by compiling + running the real suite. I did **not** trust
> the fix-pass log — I traced each resolved seam to a live production consumer and re-opened each dossier line.
>
> **Re-audited:** `feat/f1-powertrain` @ `d3c38d7` · **Date:** 2026-10-07 · **Scope:** the 9 phase commits P0–P8,
> the 14 fix-pass commits (`40443a6`…`680d8a2`), **and the one commit the original audit never saw** — `d3c38d7`
> `fix(brain): answer a power-state question from the live sensor, not the planner`. Phases 9–15 defined, not built.
> Working tree carries an **uncommitted** `M src/ui/VyomUI.java` — pre-existing, unrelated to the brain, and **not**
> committed by this audit (only this file is).

## Verdict: **HEALTHY** — the fix pass holds in the code; no new HIGH/MED defect; only LOW doc-hygiene + one new LOW

Independently re-verified: all thirteen prior findings (#1–#13) are **genuinely closed in the current source** —
each previously-dead or write-only seam now has a real production consumer (traced below, not taken on faith), and
the three substantive research corrections (NE, the two-rate learner, the ACh downscale direction) are **verbatim
present** in the dossiers they cite. The suite compiles clean (incl. `VyomUI.java`) and is **green — 1963 / 0**, run
in this session. The invariants hold: `VyomUI.java` untouched by all 25 brain commits, no new autonomy, `Seema` /
confirm-once unchanged, offline paths no-op. The nastiest emergent bug the original audit found — a transient failure
wiping the learner → the next success reading as a surprise → NE trimming depth and skipping verification while 5-HT
was pumped on every turn — is **structurally dismantled** (all three links independently confirmed broken: #5 no
overwrite, #4 NE retunes no tier/bar, #1 5-HT deadband → 0 at neutral).

The remaining issues are all **LOW**: one *new* keyword-collision on the post-audit power-state reflex, two stale doc
comments (one genuinely misleading), and the backlog of disclosed, scheduled-or-deferred items (dead `selectOne`,
unwired `Jagat.delta`, `Prahari` off-contract, non-WorkflowEngine Sanchalan). None is a firing/freshness defect on the
live answer path.

## Suite result (this session, on the Mac)

| Build / run | Command | Result |
|---|---|---|
| Compile **all** of `src/` incl. `src/ui/VyomUI.java` (JavaFX module-path + `com.apple.eawt` exports, per `run.sh`) | `javac --module-path "$FXMP" … $(find src -name '*.java')` | ✅ clean (no errors) |
| Full suite | `java … TestRunner` | **1963 passed, 0 failed** |
| The 14 fix-pass integration tests | `Audit01..13*Tests` + `PowerReflexTests` | all present in `src/test/` and green |

(The original audit's env-only `SecurityTests→train` red does not appear here: `models/train/data/train.jsonl` is
present in this workspace, so the suite is fully green.)

## Per-phase verdict (re-confirmed at `d3c38d7`)

| Phase | Commit | Verdict | Re-verification (what I actually checked in current code) |
|---|---|---|---|
| **0** Freshness in Jagat | `10b763f` | **PASS** | `Dwar.admit` now withholds a stale datum (`Dwar.java:284`, disp `stale`); `embedsLiveValue` catches TODAY's date + a `<N> unit` figure by a relative-time cue (`Jagat.java:375-400`); NE battery source is the aged `Jagat.I.battery(false)` (`AskTool.java:151`). `Jagat.now()` is now a `Snapshot` with **no** production consumer. |
| **1** Dwar gate | `74ec209` | **PASS** | No `*.I.forPrompt()` ambient reach-in left in `AskTool`; the planner seat is gated (`AiPlanner.java:400`); freshness enforced in the one place every contribution passes (`Dwar.java:284`). |
| **2** Firing discipline | `6b45d15` | **PASS** | The four ambient faculties carry **per-turn** relevance (`Enrich.java:54-135`): antahkarana lexical, sambandh/arc content-presence, prerna momentum-magnitude — a pumped salience can no longer admit them. |
| **3** Triage hierarchy | `9f2c8a7` | **PASS** | `Nirnay.decide` reads `escalationThreshold()` (`Nirnay.java:149`) against a measured ambiguity score; the EVC/Bhaav seam has a real production reader. |
| **4** Sanchalan | `32fdf83` | **PASS** | Genuine two-rate learner, no prior-wipe (`Sanchalan.java:397-398`); surprise arms the gate's breaker (`:299 → Dwar.armBreak`) consumed by `VyomEngine.trustedCachedPlan:907`; NE efferent is `Dwar.invalidatePercepts` (`:293`). |
| **5** Bhaav | `c3a94dc` | **PASS** | 5-HT uses `rewardContext` with a deadband → **0 at neutral** (`Bhaav.java:184-189`); NE re-anchored to cache-invalidation; `SPEND_NE_SPAN` ships 0.0. Neutral parity real. |
| **6** Learning hygiene + Manthan | `65fe9f5` | **PASS** | Model-free REPLAY/DOWNSCALE/MAINTAIN run **unconditionally** in `runCycle` (`Manthan.java:221-230`); only ABSTRACT/PROSPECT gate on `modelBlock`; the cycle reads the arbiter (`arbiterLeftDefault → Dwar.I.mode()`). ACh downscale direction corrected (`Vismriti.java:104-117`). |
| **7** Integration | `b743e5f` | **PASS** | REORIENT is reachable live — `Kaal`'s real daemon fires a due reminder → `Dwar.I.arbitrate(…, true)` (`Kaal.java:266-297`); `settleModeIfIdle` keeps the mode honest under QUICK (`Antahkarana.java:97,116`). |
| **8** Tuning | `a1fa382` | **PASS** | The new dials are read + clamped via `Env` (`SHT_REWARD_BAND`, `SPEND_NE_SPAN`, `BREAK_HORIZON_MS`); the HUNGRY-compounding claim matches the real `updateModel` (two-rate). |
| **+** Power reflex | `d3c38d7` | **PASS (1 LOW)** | A model-free interoception reflex answers "am I charging?" from the live sensor, not the planner (`VyomEngine.java:598`), research-anchored (Part 10). Deterministic `PowerReflexTests`. Caveat: substring-keyed routing can mis-fire (finding R1). |

## Findings (most-severe first) — all **LOW**; no HIGH/MED open

| # | Sev | Finding | Where |
|---|---|---|---|
| **R1** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR1PowerReflexTests`) | **The power-state reflex is substring-keyed and short-circuits the planner, so a false positive returns a confidently wrong answer.** `isPowerQuestion` matches `"on ac"` (⊂ "on acc**ount**") and `"charging"` (non-power senses), and the reflex answers *before* any planning — e.g. "put it on account" → **"No — you're on battery, at 51%."** Conversely the conceptual-exclusion `" work"` false-*negatives* "is my battery working" (falls through, harmless). This is exactly the keyword-firing §B.2 warns against, now on a new reflex seam. Low frequency, but unlike an enrichment it cannot be out-voted at the gate. Tighten to possessive/first-person power phrasings. | `Jagat.java:287-294` (`isPowerQuestion`), `:305-316` (`isPowerStateQuestion`); `VyomEngine.java:598` |
| **R2** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR2DossierIndexTests`) | **`README.md`'s dossier status table is wrong and misleading** — Parts 15–24 and `00-synthesis.md` are marked "⏳ Not written", but **all exist** and are cited as load-bearing anchors throughout this very audit. A reader auditing research-grounding (§E.1) would be told the anchor dossiers don't exist. | `docs/brain-research/README.md:49-58` |
| **R3** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR3EvcCommentTests`) | **Stale comment contradicts shipped code.** `Dhyaan`'s spend-threshold javadoc still says *"Phase 2 is a seam only … neuromodulation is NOT wired yet … Phase 5 will set the spend threshold"* — Phase 5 shipped and did wire it (`spendThresholdFor` reads `Bhaav`). | `src/mind/Dhyaan.java:~102` |
| **R4** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR4DeadSeamTests`) | **Dead / unwired seams persist.** `Dhyaan.selectOne` has **0** production callers; `Jagat.delta()` (P1 emit-on-change) has **no** consumer; `Iccha`/`Dharma` are not on the selection path. All are roadmap deliverables honestly deferred in `PHASE2-LOG`, not regressions. | `Dhyaan.java:73`, `Jagat.java:191` |
| **R5** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR5SanchalanSaveTests`) | **`Sanchalan.save()` writes `model.tsv` on every tool step** (`:410`, inside `updateModel`) — hot-path disk I/O the latency invariant (§E.1) asks to avoid. Small file, atomic write, low impact; worth batching/debouncing. | `src/mind/Sanchalan.java:410,458` |
| **R6** | ~~**LOW**~~ ✅ **RESOLVED / 📄 DOCUMENTED** (residual fix pass: R6a Prahari + R6b reafference fixed; R6c documented + false claims fixed; R6d → Phase 12) | **Known-partial coverage, by design:** `Prahari` is off-contract (no `Fresh`/`Dwar`/`Bhaav`; P9 touches it for cloud health); `Grounding`/`Bodh`/`Gyan` direct tool calls are not forward-predicted by `Sanchalan` (only the WorkflowEngine path is); reafference still cancels a *predicted-fail* self-effect where synthesis P2 asks to "flag deviations"; `Netra`/`Karna` → P12. | `src/ai/Prahari.java`; `Sanchalan` scope |
| **R7** | ~~**LOW**~~ ✅ **RESOLVED** (residual fix pass, `AuditR7CitationTests`) | **Two minor mis-anchors remain** in the older logs: Phase 0's "a greeting is a reflex" attributed to Part 05 (it is roadmap §B.2; P4 default-closed is the fair basis), and Phase 8's "P11" label for "separate content from parameters" (that is Part 02 §10.1). No behavioural impact. | PHASE0-LOG, PHASE8-LOG |

## Audit-area notes (whole brain, re-verified)

**1 — Per-phase acceptance (§D).** Every acceptance criterion the original audit marked 🟡/❌ and the fix pass
claimed to close is now met *and test-pinned* in the current tree — I re-ran the suite (1963/0) and traced each
criterion to its code site (the per-phase table above). The one net-new acceptance surface, the power reflex, is
test-pinned (`PowerReflexTests`) with the R1 caveat.

**2 — Research-grounding (§E.1, first invariant).** I re-opened the dossiers for the three corrections, not just the
citations: **NE** — Part 02 §3 L85 ("high-tonic … distractible, scanning … exploration"), §10 L184 ("the world
changed, so throw out the model"), §11 L201 ("NE is the brain's cache-invalidation signal … drop held beliefs and
re-sample the world"), §11 L224 ("surprise → invalidate cached percepts") — **all verbatim**; **two-rate** — Part 07
§8 L118-122 ("Two learners … a fast process that learns strongly but forgets quickly; a slow process that learns
weakly but retains … savings") and §11 L182 (mistake #3 "One learning rate … catastrophic overwrite") — **verbatim**;
**ACh direction** — Part 21 §2 L30 ("SWS is a low-acetylcholine … state … favours hippocampus→cortex information
flow rather than encoding") and §7 L72 ("Low ACh/NE during SWS opens the consolidation channel") — **verbatim**, and
the code's `factorFor`/`pullFor` run the full downscale in low-ACh. The arousal-refresh anchor (Part 03 §11 L159 "On
any arousal transition … refresh percepts before speaking") is also verbatim. No anchor I checked failed to support
its claim. The only residue is R7 (two LOW mis-anchors in the older logs).

**3 — The two contracts (§B).** *Freshness* — enforced in one place: `Dwar.admit` withholds a datum past its
faculty's validity window (`Dwar.java:284`); the bug field is an aged, re-samplable percept; no production consumer
reads a bare un-aged `now()`. (Honest caveat: the recomputed-live adapters still stamp `Fresh.now`, so the trace's
age column is only meaningful for the two genuinely-aged faculties — defensible, since they sample now.) *Firing* —
no ungated ambient hard-inject in `AskTool`; the planner seat is gated; the gate covers MEDIUM/HARD (computed before
the Bodh debate, `AskTool.java:197`, and the debate reasons over the gated context). The new power reflex is an
intentional interoception shortcut (like time/date) — acceptable, with the R1 keyword caveat.

**4 — The four systems (§C) + integration.** `Dwar` (gate + one-place freshness + mode arbiter), `Sanchalan`
(two-rate predict/compare/correct + reorient via `armBreak`), `Bhaav` (NE=invalidate-percepts, 5-HT=patience with a
deadband, ACh=learning-rate/consolidation-mode), and staged `Manthan` (five stages; model-free hygiene always runs;
reads the arbiter) all exist, are wired to the stated afferents/efferents, and — crucially — each previously
write-only efferent now has a live reader. The loops close: Sanchalan error → Bhaav ACh → learning rate; large error
→ `armBreak` → `trustedCachedPlan` re-plans; a due reminder → REORIENT → Manthan yields; NE rise → `invalidatePercepts`.

**5 — Faculty map (§A).** Spot-checked across the map: faculties fire on real preconditions, on fresh data, through
the gate — not on a keyword, not stale, not blanket-injected. The two exceptions are both LOW and listed: `selectOne`
(dead) and the power reflex's substring routing (R1).

**6 — Invariants (§E).** Offline: `Bhaav` neutral when disabled, `Dwar` passes through, `Sanchalan` no-ops, Manthan
model stages skip — all model-free. Latency: the warm `hii` path still skips triage/Bhaav/enrichment; the power
reflex's forced `pmset` fires only on an explicit power question (one field, as §B.1 permits), not on the warm path;
R5 (per-step `save()`) is the one small hot-path I/O. Boundaries: `Seema`/confirm-once untouched, no new autonomy
(`Sanchalan` never executes; the reflex is read-only). Privacy: traces carry name/relevance/age/source, never
content. **`src/ui/VyomUI.java` not committed by any of the 25 brain commits** (verified by `git show --stat` of each).

**7 — Consistency & loose ends.** Dead/unwired: R4. Stale docs: R2 (misleading), R3, and the ROADMAP "Sections
written" table still saying "Phases 0–7" pre-dating the P8–15 additions. Hot-path I/O: R5. No contradiction between
a current PHASE log claim and the code survived into the live path — the ones the original audit found are the ones
the fix pass closed.

## What's solid (re-confirmed independently)

- **The fix pass is real, not cosmetic.** Every one of the 13 resolved findings traces to a live production
  consumer in the current tree — I verified the seams are *consumed*, not merely defined (the original audit's core
  complaint was write-only/dead seams; those are now wired).
- **Research-grounding is now genuine** where it was wrong: NE, the two-rate learner, and the ACh direction all
  quote their dossiers verbatim at the cited lines. This is the §E.1 first-invariant standard, met.
- **Freshness is enforced in one place** (`Dwar.admit`), the bug field is a re-samplable aged percept, and no
  consumer can read a bare "now".
- **The emergent cross-coupling is dismantled** — the three links are independently broken.
- **Verify-first discipline held through the fix pass:** 14 new deterministic integration/unit test files
  (`Audit01..13`, `PowerReflex`), each reproducing a failing condition through the real faculties; suite green.
- **Boundaries + privacy intact**, `VyomUI` never touched by a brain commit, offline degrades safely.
- **The post-audit power-reflex commit is disciplined** — model-free, research-anchored, test-pinned, falls through
  on no-hardware — bar the LOW R1 keyword caveat.

### Bottom line
The brain is **HEALTHY** at `d3c38d7`. The original audit's 13 findings are independently confirmed closed in the
code; the only open items are LOW (one new keyword-collision on the power reflex, two stale doc comments, and the
disclosed deferral backlog). Suggested next tidy-ups, in order: **R1** (tighten the power-reflex routing — it returns
a wrong answer on a false positive), **R2** (fix the misleading README status table), then **R3/R5** (stale comment,
per-step save). None blocks; none is a firing/freshness regression on the answer path.

---

# Original audit (`bda1e9e`) + fix-pass record — preserved for history

> Everything below is the **original** whole-brain audit (written at `bda1e9e`, 2026-10-04) and the fix-pass log
> that resolved its 13 findings. The section above is the current, independently-re-verified truth at `d3c38d7`;
> the detail below is kept as the provenance of findings #1–#13.

---

## Verdict: **HEALTHY** — all findings #1–#13 resolved, integrated, and re-verified with real drivers

> **Update — 2026-10-07 fix pass complete.** Every finding in this audit (#1–#13) is now RESOLVED, each with a
> DETERMINISTIC INTEGRATION test (`src/test/Audit01..13*Tests.java`) that reproduces the bug in its failing
> condition and proves it gone through the real faculties wired together — not an isolated unit test. The full
> suite is green (**1951 passed, 0 failed** on the Mac, train data present), every research citation in the
> changed code was re-checked against its dossier (§E.1), and the user-facing fixes were confirmed on the LIVE
> app (boots clean; the faculty-trace shows the right behaviour, below). The original audit text is preserved
> below each finding for the record; the status columns and this verdict are the current truth.

The machinery of all nine phases exists, compiles, and is unit-tested, and it now works **together** the way the
logs describe. The invariants hold: VyomUI untouched, no new autonomy, `Seema`/confirm-once unchanged, offline
no-ops. What the first pass of this audit found — and the fix pass closed:

- ✅ The 5-HT "calm" pump on every ordinary turn (#1); 5-HT now stays neutral on a neutral turn.
- ✅ Staged `Manthan`'s local hygiene stages now run whenever idle — offline, no-cloud, LOCAL, QUICK (#2).
- ✅ The efferent loops are closed: surprise→reorient (#3), the REORIENT mode via a due reminder (#3), and the
  Bhaav-tuned escalation threshold is now consumed on the live triage path (#10).
- ✅ The research misattributions are corrected: NE re-anchored to cache-invalidation (#4), a genuine two-rate
  Sanchalan learner (#5), and the ACh downscale direction (#2 follow-up).
- ✅ The remaining firing/freshness gaps: question-aware ambient relevance (#6), the gate now covers MEDIUM/HARD
  debate turns (#7), freshness enforced at the gate (#8), the frozen-replay guard generalised (#9), ambiguity
  genuinely measured (#10), the self-model kept honest (#11), the planner seat gated (#12), and the Phase-8
  compounding claim verified against the real `updateModel` (#13).

Each fix ships an integration test that exercises the live sequence the parts run in, not a never-touched
neutral state — which is why these bugs got through the first time.

## Fix pass: resolution log

The fix pass resolves the findings in the repair order below. **Verification bar:** every fix ships with a
DETERMINISTIC INTEGRATION test (the real faculties wired together through a driver, exercised across multiple
turns and in the failing condition), and a "before" driver run against the unfixed code reproduces the bug. The
suite stays green apart from the one env-only `train` check.

| # | Status | Integration test (`src/test/`) | Before (unfixed) → after |
|---|---|---|---|
| 1 | ✅ **RESOLVED** | `Audit01SerotoninTests`: the real Prerna reward step → `AskTool.neuromodulate` (the one production seam) → a real Bhaav on an injected clock → `modulateTier` → the real `Personality.voice` prompt, turns 30 s apart. Covers neutral / not-landing / QUICK / confident-ordinary sessions, the NE-masking cross-coupling, and a genuine-reward positive control that decays once the context ends | Before: 5-HT 0.670 on turn 1, MEDIUM→HARD, warm tone even under QUICK and when answers are not landing; a low-battery turn is not trimmed because the pumped 5-HT masks NE. After: 5-HT stays exactly neutral, MEDIUM stays MEDIUM, no tone; two genuine thank-yous still reach calm and lift MEDIUM→HARD, then decay out within minutes. Suite 1762→1783 |
| 2 | ✅ **RESOLVED** (+ the ACh-direction research row) | `Audit02ManthanTests`: Manthan + PlanCache + Playbook + Sanchalan (→ Playbook.reinforce, → Bhaav) + Smriti + Knowledge + a real AiRouter (online/cloud reply pinned, no network) + BackgroundGate + Vivek effort + the Dwar arbiter, driven through the **idle scheduler** (`Manthan.tick`, the daemon loop body) on an injected clock, 40 turn+idle sessions each in OFFLINE / NO-CLOUD / LOCAL / QUICK / fresh-user (each asserting the legacy gate was closed), plus an online control; the ACh coupling (real Sanchalan surprise → Bhaav ACh → DOWNSCALE depth); the arbiter (QUICK idle → INTERNAL, mid-cycle salient interrupt → yield); ABSTRACT's intra-stage yield; trim-after-abstract | Before (same driver vs the unfixed code): 0/40 cycles in every failing condition, PlanCache score 40 and Playbook 41 rows (reinforce-only); high ACh gave factor 0.83 / pull 0.27 (deeper); under QUICK the mode stayed TASK while idle; ABSTRACT made 2 blocking calls after the user returned. After: 40/40 cycles with 0 cloud calls, score 5, 6 rows, the proven plan kept; ACh 0.84 → factor 0.92 / pull 0.18, resting → 0.90 / 0.20; QUICK idle → INTERNAL; 1 call. **Follow-up:** one renormalisation per waking period (SHY, Part 21 L10/L57), so a long idle no longer compounds the downscale: 100 idle cycles → 1 renormalisation. Suite 1783→1841 (+3 with the follow-up) |
| 4 | ✅ **RESOLVED** (research) | `Audit04NeTests`: AskTool's production Phase-5 seam `neuromodulate` (real Manas / Vivek / battery-pressure) drives a real Bhaav on an injected clock; held percepts live on the real Dwar gate with counting re-samplers; a surprise comes through the real WorkflowEngine + Sanchalan loop; the consumers are the real `modulateTier`, `spendThresholdFor` + `worthSpending`, `Personality.voice` | Re-read Part 02 in full: "NE = faster, shallower, tighter focus" is in NO dossier (it came from roadmap §C.3); Part 02 says NE = "unexpected uncertainty" → "drop held beliefs and re-sample the world" (§10 L184, §11 L201/L224), high-tonic NE is exploration (§3 L85), PFC-offline-under-stress is a FAILURE mode (§7 L154), "Monotonic effects" is mistake #5 (§11 L216). Before (`Before04` vs the unfixed build): a 5% battery trimmed HARD→MEDIUM, raised the spend bar 0.05→0.0636 (skip verification), and set a "crisp" tone; no cache-invalidation efferent existed. After: NE's one efferent is `Dwar.invalidatePercepts` on an arousal rise / a surprise (lazy, rising-edge, re-sample or withhold); the tier, the EVC bar and the tone no longer move with NE; `Bhaav.gain` monotonicity is confined to the inverted-U note. Reversible: `VYOM_SPEND_NE_SPAN=0.4` restores the old spend-bar A/B. Suite 1862→1878 |
| 3 | ✅ **RESOLVED** (`escalationThreshold` → handled with #10) | `Audit03ReorientTests`: the real tool loop (WorkflowEngine + Registry + Gate + Journal with Sanchalan attached) runs scripted tool outcomes across turns; each turn's plan selection is VyomEngine's production decision `trustedCachedPlan` over a real PlanCache; a real Kaal fires a due reminder into the real Dwar arbiter (injected clock); a real Manthan cycle is interrupted by it; the real self-report renders the mode | Before (`Before03` vs the unfixed build): a surprise left the mode INTERNAL, the next turn REPLAYED the habit that just failed, the channel was write-only, a due reminder gave 0 switches (REORIENT unreachable). After: the surprise arms the relevance-filtered circuit-breaker (Part 19 §11 L107) → the next turn re-plans (Part 07 §11 L158), consumed once, then trusted again; an unrelated surprise leaves it trusted; unconsumed breakers clear after the horizon; a due reminder while idle → REORIENT (self-report "Something just came up"), a Manthan cycle yields to it, it decays to INTERNAL after the dwell, and a live TASK holds. Suite 1841→1859 |
| 5 | ✅ **RESOLVED** (research) | `Audit05SanchalanTests` + the `Phase4Tests` persistence test rewritten to the new contract | Part 07 §8 L118 "Two learners running at once: a fast process that learns strongly but forgets quickly; a slow process that learns weakly but retains"; §11 L182 "One learning rate… catastrophic overwrite" (mistake #3). Before: ONE EMA rate, and the first sample OVERWROTE the 0.80 prior (one failure → 0.00). After: a genuine fast+slow two-rate learner from the prior (no overwrite) — one transient failure gives ~0.56 not 0.00, the next ordinary success is NOT surprising; the slow adapter persists across a reload, the fast adapter re-inits to it (real "savings"). Suite stayed green after the Phase4 test was updated to the savings contract |
| 6 | ✅ **RESOLVED** | `Audit06GateRelevanceTests`: the real `Enrich` adapters through the real `Dwar` gate with salience from the real `Dhyaan.salience` path, across a pumped-but-unrelated turn and a matching turn | Part 15 §11 L96 "Relevance gates salience. Salient-but-irrelevant input is suppressed." Before: antahkarana/sambandh/arc/prerna had CONSTANT relevance, so priority = salience × const and "important:" (+0.30 salience) flipped them blocked→admitted. After: relevance is per-turn — antahkarana by lexical overlap with the goals it turned over, sambandh/arc by content-presence, prerna by momentum magnitude; a keyword-pumped salience no longer admits an ambient faculty with no real reason to fire, and a matching question still admits it. Suite 1886→1900 |
| 7 | ✅ **RESOLVED** | `Audit07GateBeforeDebateTests`: the real `AskTool` path across a MEDIUM and a HARD turn, real `Smriti` episodic memories, a recording `Bodh` capturing the flow the debate receives; conversation null so a memory can reach the debate ONLY via the gate | Part 05 (the relay is the one place context reaches cortex) / Part 23 (the workspace is entered THROUGH the gate). Before: the Bodh debate returned BEFORE `Dwar.admit`, so MEDIUM/HARD answers got no episodic/identity/causal/situational context and emitted no faculty-trace (gate covered SIMPLE only). After: `Dwar.admit` is computed once before the debate and its context is prepended to the debate's flow; the debate also emits its own LAP line (faculty-trace no longer lost, thread-local tokens no longer leak). Suite 1900→1908 |
| 8 | ✅ **RESOLVED** | `Audit08GateFreshnessTests`: real antahkarana through the real `Enrich` adapters + real `Dwar` gate, across two turns — SAME question/content/relevance/salience, only the AGE differs | §B.1 "no faculty may assert a fact about the present without an age"; Part 05 L174 "the relay drops anything outside its validity window." Before: `Dwar.admit` never checked `datum.ageMs()`, and 9/10 adapters stamped `Fresh.now` (age ~0). After: an Enrichment may declare a validity window and the gate withholds a datum older than it (disposition `stale`, trace-visible); antahkarana stamps the REAL time a thought was formed and declares a 6 h window, so a stale thought is withheld while a fresh one is admitted; the Phase-5 NE battery source is now an aged read (`Jagat.battery`), not the bare `Jagat.now()`. Suite 1908→1915 |
| 9 | ✅ **RESOLVED** | `Audit09FrozenReplayTests`: the real `Pratibha` learn → recall path | §B.1 — P2; Part 08 L163 "memory answers what WAS; only perception answers what IS." Before: `embedsLiveValue` matched only the ambient line or `NN% (charging)`, so "from today (YYYY-MM-DD) there are 82 days…" and "36 years old this year" were cacheable with a 365-day TTL. After: it also catches TODAY's exact date and a `<N> day/week/month/year(s)` figure next to a relative-time cue (left/until/ago/old/…); a fixed span with no cue (7 days in a week) still caches, so no over-broadening. Suite 1915→1925 |
| 10 | ✅ **RESOLVED** (incl. `escalationThreshold`) | `Audit10TriageAmbiguityTests`: Nirnay + Vivek + Grounding + Dhyaan + Bhaav through the production gate (`worthAsking` → `decide`) | P9 "spend depth only on ambiguous input"; Part 11 L7/L11 ACC "conflict → control" + "Expected Value of Control"; Part 02 §4 L91 "expected uncertainty" (ACh). Before: `decide` escalated EVERY substantial 5-word..400-char ask (a length test labelled "ambiguity"), and `escalationThreshold()` was read only by tests. After: a cheap, offline ambiguity score (evaluative/choice/deliberative/open-ended markers) is compared against the Bhaav-tuned `escalationThreshold()` — which `decide` now consumes; a clear lookup ("what is the capital of France") no longer escalates, an ambiguous question still does, and under ACh the bar drops so the same lookup is re-checked. Suite 1925→1932 |
| 11 | ✅ **RESOLVED** | `Audit11SelfModelTests`: the real Antahkarana idle-settle wired to the real `Dwar` arbiter under QUICK (the failing condition), plus the arbiter across a long active session and a long idle rest | Part 18 L5 "the default mode is ON when external demands fall away"; Part 19 §11 "stuck task = can't disengage." Before: the ONLY TASK→INTERNAL flip lived inside `mull()` behind `BackgroundGate`, so under QUICK the mode stayed TASK and the self-report said "focused on what you're asking" while idle; and a TASK→TASK arbitrate never reset the dwell, so a long ACTIVE session false-alarmed `stuck:task`. After: an ungated `settleModeIfIdle` keeps the mode honest even when the mull WORK is gated; an active same-mode arbitrate refreshes the dwell; and the resting INTERNAL is excluded from the duration-stuck detector. Suite 1932→1941 |
| 12 | ✅ **RESOLVED** | `Audit12PlannerGateTests`: the real `AiPlanner.envBlock` seam + real `Jagat` snapshot + `isSituationalQuestion` gate | Part 15 "relevance gates salience"; §B.2 firing discipline. Before: `envBlock` injected `Jagat.I.forPrompt()` into EVERY planning prompt ungated. After: the ambient world line is injected only on a SITUATIONAL goal (the same gate the answer path uses) and suppressed on an ordinary tool plan; the DATE anchor stays unconditional and freshness is honoured via `gatedLine`. Suite 1941→1951 |
| 13 | ✅ **RESOLVED** (verified against real code) | `Audit13LearningCompoundsTests`: the real `Sanchalan.observe` loop (Bhaav pinned neutral → lr == SUCCESS_LR) vs the Phase-8 compounding simulation, in lock-step | Part 07 §8 (a learner that accumulates over use); Part 02 §8 (ACh-tuned rate). Before: the Phase-8 "learning compounds" evidence iterated `rate += lr·(1−rate)` from 0.80, but the pre-#5 `updateModel` SET the rate to the observation on sample 1 — the table described no code path. After (resolved by #5 + verified here): the first success compounds (0.80→~0.86, NOT a jump to 1.0), and the real learned `successRate` matches the simulated compounding to the ULP, monotone and bounded — the Phase-8 evidence is a faithful model of the real path. Suite 1941→1946→1951 |

## Suite result

| Build | Result |
|---|---|
| `javac` all of `src/` (incl. `src/ui/VyomUI.java` with the macOS `com.apple.eawt` exports) | ✅ compiles clean |
| `java TestRunner` (full suite, after the fix pass) | **1951 passed, 0 failed** (on the Mac, `train.jsonl` present) |
| On a fresh clone (no `train.jsonl`) | **1950 / 1** — the one failure is the env-only `SecurityTests` → `train` check (`models/train/data/train.jsonl` is gitignored). No brain phase touches `SecurityTests`/`TrainTool`; ignore it per the brief. |
| The 13 fix-pass integration tests | `Audit01..13*Tests` all green — the real faculties wired together, each reproducing its finding's failing condition and proving it gone |

A side note on test fragility (not a brain issue): the guard at `SecurityTests.java:54` checks that
`train.sh` exists but not that `train.jsonl` exists, so a fresh clone reports that one red.

## Live-app verification (the real app, this fix pass)

Built + booted the real app (`./run.sh` → `app.log`): **boots clean** — "Boot fully complete", the Powertrain doctor
reports `ollama :11434 UP` + the warm fast model, no exceptions. The user-facing fixes were then driven through the
**real `VyomEngine.run` turn path** (the same entry the GUI calls), and the LAP / faculty-trace confirms the behaviour:

| Input | LAP / faculty-trace (live) | Verdict |
|---|---|---|
| `hii` | `trace=[antahkarana(-) … jagat(-) … atma(-)]` (all silent); answer "Hi, sir. What are we doing?" | ✅ clean greeting, **no battery / world-state** |
| `am I charging?` | `jagat(A,1.00,2ms,pmset(resampled))` | ✅ battery **freshly re-sampled** at the gate (aged 2 ms, source pmset) |
| `important: what is the capital of France` | `triage=[… why=clear:simple]` and, at `ign=broadcast(0.50)`, `antahkarana(S,0.05) … arc(S,0.05) prerna(S,0.07)` | ✅ **irrelevant context suppressed** despite the keyword pump (#6); **not escalated** (#10) |
| `what are you doing` / `how sure are you` | model-free self-report: mode line + the prior attention winner + "sure/hedged/unsure" counts, never echoing the current question | ✅ **honest self-report** (#11) |

Live mode-switching was observed in the trace (`MODE internal→task` on a turn, `MODE task→internal` as it settled).
(Note: answer *text* for the tool-routed turns depends on the local model backend; the brain-firing behaviour the
audit concerns — gating, freshness, triage, self-report — is in the model-independent trace and is correct.)

## Per-phase verdict

| Phase | Commit | Verdict | One line |
|---|---|---|---|
| **0** Freshness in Jagat | `10b763f` | **PASS** | The bug is fixed (battery re-sampled; `hii` is a reflex). AC#3 now generalises beyond two formats (#9). Freshness is now enforced at the gate (#8); the Phase-5 NE source reads the aged `Jagat.battery` (#8). |
| **1** Dwar gate | `74ec209` | **PASS** | The AC#1 grep is clean, the planner seat is now gated too (#12), and freshness is enforced in `admit()` via per-contribution validity windows (#8). |
| **2** Firing discipline | `6b45d15` | **PASS** | Jagat/Hetu/Antara/Sankalp preconditions are real; the four ambient faculties now carry per-turn relevance, so a keyword-pumped salience can no longer hijack the gate (#6, reproduced-and-fixed). (Iccha/Dharma on the selection path remains a disclosed, unscheduled deferral — not an audit finding.) |
| **3** Triage hierarchy | `9f2c8a7` | **PASS** | The upgrade-only property test is excellent, and escalation is now genuinely ambiguity-driven (a trivial lookup no longer escalates) with the EVC/`escalationThreshold()` seam consumed on the live path (#10). |
| **4** Sanchalan | `32fdf83` | **PASS** | Predict/compare/correct, a genuine two-rate learner with no prior-wipe (#5), the surprise→reorient loop closed (#3), and NE re-anchored to cache-invalidation (#4). (Reafference-flags-deviations and non-WorkflowEngine prediction remain disclosed LOW/scope notes.) |
| **5** Bhaav | `c3a94dc` | **PASS** | Neutral parity holds on the live path — 5-HT no longer pumps every turn (#1); the NE mapping is re-anchored to Part 02 (#4); `escalationThreshold()` now has a production reader (#10). |
| **6** Learning hygiene + Manthan | `65fe9f5` | **PASS** | The paired downscale now runs whenever idle — offline, no-cloud, LOCAL, QUICK (#2); the ACh direction is corrected against Parts 21/02 (#2 follow-up). |
| **7** Integration | `b743e5f` | **PASS** | Ignition and the honest report work; REORIENT is reachable via a due reminder (#3); the mode settles to INTERNAL on idle even under QUICK (#11); the stuck detector no longer false-alarms on long active sessions or idle rest (#11). |
| **8** Tuning | `a1fa382` | **PASS** | 16/16 dials real and reversible; the HUNGRY compounding claim is now verified against the real `updateModel` (#13); the Phase-5 5-HT pump that threatened the FAST acceptance is gone (#1). |

## Top findings (most severe first)

| # | Sev | Finding | Where |
|---|---|---|---|
| 1 | **HIGH** ✅ RESOLVED (`Audit01SerotoninTests`) | **5-HT pump.** On every non-casual turn `AskTool` sends `Signal.turn(urgency=0.0, momentum=(m+1)/2, …)`. Neutral momentum maps to 0.5, `calm = 0.5·(1−0)`, so `sht.pushUp(0.5)` takes 5-HT to **0.670 ≥ HIGH (0.66) after one turn**. `calm()` is then true, so `modulateTier` promotes **every MEDIUM turn to HARD** (`paramBodh`, the deepest debate) and `Personality.voice` appends the "warmer" directive. Even at momentum −0.5 ("not landing") it is calm by turn 3. Phase 5's "an ordinary turn is byte-identical" is false on the live path. The tests only use a never-touched Bhaav. | `AskTool.java:147-160`, `Bhaav.java:119-120`; driver A + accumulation run |
| 2 | **HIGH** ✅ RESOLVED (`Audit02ManthanTests`) | **Staged Manthan, and so every paired downscale, never runs offline, without a cloud key, under a LOCAL brain pin, or under QUICK effort.** `dueForPass` returns false (`!router.online() \|\| router.clouds().isEmpty()`; `BackgroundGate` blocks LOCAL/QUICK). The *local* DOWNSCALE/MAINTAIN stages are gated behind the *cloud* ABSTRACT stage. Meanwhile `Playbook.reinforce` (every tool step, `Sanchalan:281`) and `PlanCache.reinforce` (`VyomEngine:825`) keep running. Those loops are reinforce-only, the exact P6 failure Phase 6 claims to close. Tests call `runCycle()` directly, so the gate is never exercised. | `Manthan.java:270-282` |
| 3 | **HIGH** ✅ RESOLVED (`Audit03ReorientTests`) | **The surprise→reorient loop is open.** `Sanchalan.correct` publishes to `sanchalan:surprise` (`Sanchalan.java:287`), but only `Phase4Tests` ever reads that channel. `Dwar.arbitrate(_, salientInterrupt=true)` is never called in production: the only callers are `AskTool:179 (true,false)` and `Antahkarana:126 (false,false)`. So `Dhyaan.Mode.REORIENT` is **unreachable** live. Phase 4 AC#2 and Phase 7 AC#3 ("salience-driven switch") are met only as printed text. The one live efferent of a surprise is `Bhaav.Signal.error`. | `Sanchalan.java:283-295`, `Dwar.java:423`, `Dhyaan.java:208-216` |
| 4 | **HIGH** (research) | **The NE mapping is not in Part 02.** Code and logs cite *Part 02 §3 "NE = faster, shallower, tighter focus"*; the phrase appears nowhere in the dossier. Part 02 §3 says **high-tonic NE = "distractible, scanning… exploration"**, the opposite of tighter focus. Its §11 Vyom mapping prescribes NE as **"the brain's cache-invalidation signal… invalidate cached percepts"**, which is not implemented. The wording originates in roadmap §C.3. It underpins the Phase-5 HARD→MEDIUM trim and the Phase-8 rule "under arousal, *skip verification*". `Bhaav.gain` is also linear (monotonic), and Part 02 §11 lists **"Monotonic effects… inverted U"** as modelling mistake #5. | `Bhaav.java:9-10,84,155-158`; `Dhyaan.java:128-132`; `AskTool.java:505-522` |
| 5 | **HIGH** ✅ RESOLVED (`Audit05SanchalanTests`) | **Sanchalan is not a two-rate learner.** Comments and PHASE4-LOG claim "the cerebellar two-rate learner's fast adapter" and "the slow adapter survives a reload". The code has **one** EMA rate, and the **first sample overwrites the 0.80 prior** (`successRate = obs`). Part 07 §11 lists **"One learning rate… catastrophic overwrite"** as mistake #3. Reproduced: one transient `web.search` failure gives successRate **0.00**, and the next ordinary success is "surprising" (rpe +2.00). That triggers a REORIENT trace and a Bhaav error spike (NE↑ → HARD-trim + skip-verify for ~20–40 s). | `Sanchalan.java:49,375-395` (`:382`); driver E |
| 6 | **MED-HIGH** ✅ RESOLVED (`Audit06GateRelevanceTests`) | **Keyword hijack of the gate is still possible.** `antahkarana 0.45`, `sambandh 0.35`, `arc 0.30`, `prerna 0.25` have *constant* relevance, and `fires` = "non-casual". So `priority = salience × const`, and admission is decided by **salience alone**. Salience is keyword-pumped (`EMPHASIS` list, +0.30). Reproduced: `"what is the capital of France"` gives arc/prerna/sambandh **suppressed** (sal 0.20). `"important: what is the capital of France"` gives all three **admitted** (sal 0.50), with identical relevance. arc and prerna content is not keyed to the question at all. P5: "a loud event does **not** win on salience alone." | `Enrich.java:45-114`, `Dhyaan.java:18-36`; driver B |
| 7 | **MED** ✅ RESOLVED (`Audit07GateBeforeDebateTests`) | **The gate is bypassed on every non-SIMPLE turn.** The Bodh debate returns (`AskTool:184-199`) *before* `Dwar.admit` (`:275`). MEDIUM/HARD answers never receive Smriti (episodic), Atma, Hetu, Sankalp or Jagat context, and emit no faculty-trace. Finding #1 widens this bypass to most turns. | `AskTool.java:184-199` |
| 8 | **MED** ✅ RESOLVED (`Audit08GateFreshnessTests`) | **Freshness enforcement is not "in one place".** `Dwar.admit()` never checks a contribution's age. 9 of 10 adapters stamp `Fresh.now(...)` (`Enrich.frag`), so the trace's "datum age" is ~0 ms by construction. `Jagat.now()` still returns bare, un-aged fields, and Phase 5's NE source reads it (`AskTool:151`). `Jagat.delta()` (P1 change-detection) has no consumer. `Prahari` is entirely off-contract. | `Dwar.java:235-280`, `Enrich.java:154-156`, `Jagat.java:95-98,191-200` |
| 9 | **MED** ✅ RESOLVED (`Audit09FrozenReplayTests`) | **The frozen-replay guard is narrow.** `embedsLiveValue` only matches the ambient line or `NN% (charging)`. Every non-grounded prompt carries today's date. Reproduced: "how many days are left until christmas" → **cacheable**, and the answer "From today (2026-10-04) there are 82 days…" is **not** flagged. If rated HIGH it becomes a reflex with a **365-day TTL**. Phase 0 AC#3 holds only for the two recognised formats. | `Jagat.java:348-353`, `Pratibha.java:27,68-80`; FrozenProbe |
| 10 | **MED** ✅ RESOLVED (`Audit10TriageAmbiguityTests`) | **Phase 3's "ambiguity" is a length test.** `Nirnay.decide` escalates any 5-word to 400-char question unless it is already fresh+non-SIMPLE. No ambiguity is measured. So nearly every substantive turn pays a model re-check in front of time-to-first-token (`AskTool:134`, cached per question). `Nirnay.escalationThreshold()` (P3 seam, "wired" in P5) is read **only by tests**. | `Nirnay.java:129-147,172-174`; driver C |
| 11 | **MED** ✅ RESOLVED (`Audit11SelfModelTests`) | **The self-model goes stale.** TASK→INTERNAL happens only inside `Antahkarana.mull()` (≥60 s idle and `BackgroundGate`). Under QUICK effort it never fires, so the mode stays TASK and the self-report says "Right now I'm focused on what you're asking me" while idle. A TASK→TASK `arbitrate` never resets the dwell, so a >15-minute active conversation shows `!stuck:task`. That is a false alarm the planned Phase-11 self-repair would act on. | `Antahkarana.java:105-126`, `Dwar.java:412-439` |
| 12 | **MED** ✅ RESOLVED (`Audit12PlannerGateTests`) | **The planner seat is ungated.** `AiPlanner.envBlock()` injects `Jagat.I.forPrompt()` (battery/app/online) into **every** planning prompt, with no relevance check. Freshness is honoured there; firing is not. | `AiPlanner.java:388-399` |
| 13 | **MED** ✅ RESOLVED (`Audit13LearningCompoundsTests`) | **Phase 8's HUNGRY evidence measures a re-implementation.** `Phase8Telemetry:164-170` and the `Phase8Tests` guard (`:119-123`) iterate `rate += lr·(1−rate)` from the 0.80 prior. The real `updateModel` sets the rate to the observation on sample 1. The "+1.3 % compounding" table describes no code path. | `Phase8Telemetry.java:164-170` |

The full list, including LOW items, is in the sections below.

---

## 1. Per-phase acceptance (vs `BRAIN-ROADMAP §D`)

Legend: ✅ met and test-pinned · 🟡 met partially / only in isolation · ❌ not met · 🍎 deferred to the Mac checklist (honestly recorded).

### Phase 0: Freshness in `Jagat` (+ reflex widening)
| AC | Status | Evidence / gap |
|---|---|---|
| 1 `hii` → no world-state | ✅ | `PhaseZeroTests.reflex_detector`; `FastRouter.isGreeting:433`/`isCasualChat:415`; Phase-2 trace shows `jagat(-)` on casual turns. |
| 2 stale battery → re-sampled or labelled | ✅ | `Jagat.battery(force)`/`gatedLine` re-samples on power questions or when stale beyond 15 s; app/online are labelled or omitted. `PhaseZeroTests.jagat_freshness`. |
| 3 no cached answer replays a live value | 🟡 | Live-state questions are refused by `Pratibha`/`PlanCache` (tested). But `embedsLiveValue` recognises only two formats, so date-derived values are cacheable for 365 days (finding #9). |
| 4 unit tests for Fresh / horizons / reflex | ✅ | `PhaseZeroTests` (73 checks). |

Also: `Jagat.now()` (public) still returns the bare snapshot, so the PHASE0-LOG claim "the illegal move… is unreachable" is not true at the API level (finding #8).

### Phase 1: `Dwar` gate
| AC | Status | Evidence / gap |
|---|---|---|
| 1 no faculty value reaches a turn except via Dwar | 🟡 | The `AskTool` grep is clean, and the ten adapters live in `Enrich`. But `AiPlanner.java:393` still reaches into `Jagat.I.forPrompt()` (finding #12), and `knowledge.forPrompt` stays in `AskTool` (an honestly scoped evidence path). |
| 2 stale datum re-sampled or withheld at the gate | 🟡 | True for the channel API (`Dwar.read`/`forceResample`; `Phase1Tests.dwar_channels`). Only **one** production channel uses it (`jagat.battery`). `admit()`, the path every contribution takes, has no freshness check (finding #8). |
| 3 faculty-trace in every turn's LAP | 🟡 | Present on every SIMPLE `AskTool` turn. Absent on Pratibha-reflex and every Bodh-debate turn (disclosed in the log; widened by finding #1). |
| 4 behaviour parity | ✅ (historical) | `regression_parity` passes. Since Phase 2, production uses only the 4-arg `admit`; the 3-arg path the test exercises is test-only, and its `budget` argument is ignored (`Dwar.java:192`). |

### Phase 2: Firing discipline
| AC | Status | Evidence / gap |
|---|---|---|
| 1 Jagat/Hetu/Antara/Sankalp only on their preconditions | ✅ | `Phase2Tests.jagat_situational_only`, `preconditions_sankalp_hetu`, `antara_profile_precondition`. Caveat: Jagat's "situational" detector is a substring list (`Jagat.java:333-341`), so "what's going on in Ukraine" matches `what's going on`. |
| 2 loud-but-irrelevant item suppressed | 🟡 | Holds for Jagat (relevance 0). **Fails** for arc/prerna/sambandh/antahkarana when salience is keyword-pumped (finding #6, reproduced). |
| 3 nothing relevant → silent | ✅ | `gate_unfired_is_silent`; Sankalp/Antara real preconditions. |
| 4 no latency regression | ✅ | Gate in-memory with a lazy `contribute()`. |
| Deliverable: Iccha/Dharma on the selection path | ❌ (deferred) | Honestly deferred in PHASE2-LOG. Neither file was touched, and no later phase (3–8) or roadmap phase (9–15) schedules it. `Dhyaan.selectOne` has **zero** production callers. |

### Phase 3: Triage as hierarchy
| AC | Status | Evidence / gap |
|---|---|---|
| 1 false-SIMPLE rate no worse; escalations traceable to ambiguity/stakes | 🟡 | Rate unchanged by construction (`silent=0`). But the "ambiguity" reason labels a word-count test (finding #10): trivially answerable lookups escalate as `ambiguity:false-simple`. Traceable, yes; ambiguity-driven, no. |
| 2 fast-tier latency unchanged | ✅ | The casual branch skips the triage block. |
| 3 Nirnay upgrade-only invariant | ✅ | 160-case property sweep, `Phase3Tests.nirnay_upgrade_only_invariant`. The strongest test in the brain suite. |
| Deliverable: EVC seam for Phase 5 | 🟡 | `escalationThreshold()` exists and is Bhaav-tuned since P5, but nothing in production reads it. |

### Phase 4: `Sanchalan` forward model
| AC | Status | Evidence / gap |
|---|---|---|
| 1 every tool step logs prediction + signed error | 🟡 | Only `WorkflowEngine.runStep`/`runParallelGroup` steps. `Grounding.java:66` (the answer path's web lookup), `Bodh.java:151` and `Gyan.java:167,170,196` call tools directly and are not predicted. |
| 2 surprise raises salience → visible reorient | 🟡 | `REORIENT salience=…` is printed and published to a channel nobody reads, and no mode or field changes (finding #3). Real effect: `Bhaav.Signal.error`. |
| 3 self-caused change not surprising | ✅ / over-applied | Tested. But reafference also cancels a success the model **predicted would fail** (rpe +2.00, `surprising=false`; driver D). Synthesis P2 says "cancel self-effects **but flag deviations from them**". `Sanchalan.reafferent(...)` (the `Fresh.changedFrom` version) is test-only. |
| 4 Playbook confidence rises with low error, not count | ✅ | `playbook_confidence_driven_by_low_error`. |
| Claimed: two-rate learner / savings | ❌ | One rate, plus first-sample overwrite (finding #5). |

### Phase 5: `Bhaav` + EVC
| AC | Status | Evidence / gap |
|---|---|---|
| 1 NE↑ → tighter timeouts + shallower tier in LAP | 🟡 | Shallower: `modulateTier` HARD→MEDIUM ✅. **Tighter timeouts: not implemented anywhere** (no NE-tuned timeout exists). The `escalationThreshold` 0.15→0.19 shown as evidence has no production reader. |
| 2 5-HT↑ → deeper deliberation + warmer tone | ⚠️ over-met | Works, but fires on essentially every turn (finding #1). "Warmer tone" from 5-HT is close to Part 02's listed mistake #2 ("Serotonin = happiness"). |
| 3 ACh↑ → more sampling + higher LR | ✅ | `spendThreshold` falls; `effectiveSuccessLr` rises (Phase5Tests). |
| 4 Samiksha EVC: skip trivial, run hard; latency down, no quality regression on a labelled set | 🟡 | Gate wired (`AskTool.java:336-349`), tested on 4 synthetic EVC cases. No real labelled quality set (deferred via P8 🍎). |
| Claim: neutral Bhaav ⇒ ordinary turn byte-identical | ❌ | False on the live path (finding #1). |

### Phase 6: Learning hygiene + staged Manthan
| AC | Status | Evidence / gap |
|---|---|---|
| 1 no reinforce-only loop | 🟡 | Each loop has a `downscale` (tested in isolation). It **never runs** offline, with no cloud, or under LOCAL/QUICK (finding #2). |
| 2 stores plateau over a long run | 🟡 | Proven for one PlanCache entry in a 200-pass synthetic loop, plus a Knowledge soft cap. Not proven end-to-end through `dueForPass`. |
| 3 thin support → general, not confident specific | ✅ | `knowledge_thin_support_degrades_specific_to_general`; directive wired at `AskTool.java:211-212`. |
| 4 five stages on idle, yield instantly on `touch()` | 🟡 | Order and abort are tested. Yield is **between stages only**: ABSTRACT (`consolidate()`, `Manthan.java:289`) makes blocking cloud calls with no `touch()` check, and only `refineKnowledge` checks barge-in. Manthan uses its own idle clock, never the Phase-7 arbiter's mode. |

### Phase 7: Integration
| AC | Status | Evidence / gap |
|---|---|---|
| 1 routine turns stay local | ✅ | `routine_turn_stays_local_no_broadcast_PARITY`. Note: the "important" keyword alone lifts salience to 0.50 = `IGNITION`. |
| 2 self-report from the real state, no fabrication | 🟡 | Assembler presence-guarded and model-free ✅. But the mode it reports can be stale (TASK while idle under QUICK, finding #11). It also quotes `winner.goal`, which is the user's own prior question verbatim (`Antahkarana.java:258-262`). The test checks only for the phrases "you said"/"you just" (`Phase7Tests:247`), so "never echoes the user's words" is overstated. |
| 3 mode switches transient, anticorrelated, visible; stuck/thrash detectable | 🟡 | Anticorrelation is structural ✅ and the thrash detector is tested ✅. REORIENT unreachable (finding #3). The stuck detector false-positives on long active sessions (finding #11). |
| 4 self/other separated | ✅ | The assembler never reads `Antara`. |

### Phase 8: Tuning
| AC | Status | Evidence / gap |
|---|---|---|
| 1 latency down, no quality regression | 🍎 | Deferred honestly. Risk: finding #1 routes most MEDIUM turns to the deepest debate, which may swamp the EVC/NE gains. |
| 2 gate admits the right context | 🟡 | Budget 5→6 justified by telemetry; the under-gating guard is tested. Over-admission via keyword-pumped salience was not checked (finding #6). |
| 3 learning compounds while stores plateau | 🟡/🍎 | Compounding evidence is a simulation that differs from `updateModel` (finding #13). The plateau is subject to finding #2. |
| 4 every dial reversible, OLD value + telemetry logged | ✅ | 16/16 `VYOM_*` dials named in the log exist and are read (`Env.d/i/l`). "Bounded" holds only where the consumer clamps: `ADMIT_BUDGET`, `ADMIT_THRESHOLD`, `SURPRISE_THRESHOLD`, `RPE_TO_PRERNA` and the Manthan/Gyan cadences accept any value. |

---

## 2. Research grounding (§E.1, the first invariant)

Context: §E.1's "research-grounded, never invented" rule was made a hard invariant in `bda1e9e`, **after** Phases
0–8 were built. This audit applies it retroactively. Overall the logs cite the dossiers seriously, and most anchors
check out. The failures cluster in Phases 4–6, where the roadmap's own shorthand was attributed back to the dossiers.

### Verified: the cited claim really is in the dossier
| Claim (as cited) | Dossier | Result |
|---|---|---|
| Interoception is a present-moment estimate stamped `as_of`; recomputed on demand / on prediction error | 10 (L116, L125, L129) | ✅ |
| "memory answers *what was*; only perception answers *what is*" | 08 (L163) | ✅ verbatim |
| "The relay holds no cache… drop anything outside its validity window" | 05 §11 (L173-174) | ✅ |
| Priority map; "Relevance gates salience. Salient-but-irrelevant input is suppressed" | 15 (L36, L96) | ✅ |
| "The default is 'no' for everything. Release one option and actively suppress its competitors" | 06 §10 (L156), §11 (L170) | ✅ verbatim |
| ACC: "Checking everything, always" is the Nirnay/Samiksha mistake; EVC | 11 | ✅ |
| Fully predicted reward → no dopamine change | 20 (L56); 02 (L206) | ✅ |
| Forward model, graded error, tickling/reafference, learned timing | 07 | ✅ |
| 5-HT "increases patience" | 02 §3 (L73) | ✅ |
| ACh = learning rate / speed of memory update | 02 **§4 table** (L115) | ✅ claim present; code cites **§8**, which instead says ACh sets encode-vs-consolidate *mode* |
| Separate decay constants; "a surprise flag still set three turns later is a bug"; broadcast-then-local-gating | 02 §11 / §10.7 | ✅ |
| Replay salient/rewarded/novel first; protected offline mode; selective strengthen + global downscale | 21 §11 | ✅ in substance (the code's "replay the TAGGED memories" is a paraphrase shown in quote marks) |
| Multiplicative rescale preserves content; pair plastic with homeostatic | 22 §11 | ✅ |
| Low support → more general concept, not confident specific | 16 (L110, L117) | ✅ (cited as "§110/§117", which are **line numbers**; dossiers have 13 sections) |
| Self/other separate hubs; default mode yields immediately to a salient interrupt; anticorrelation | 18 | ✅ |
| Transient switch; stuck / over-switching (thrash); instrument the arbiter | 19 §10-11 | ✅ ("stuck task = can't disengage" is an extension; Part 19 names stuck-*internal*) |
| Ignition / all-or-none; routine stays local; reportable self-model | 23 | ✅ |

### Not supported, contradicted, or mis-anchored
| Sev | Claim | Problem |
|---|---|---|
| **HIGH** ✅ RESOLVED (`Audit04NeTests`) | NE = "faster, shallower, **tighter focus**" (Part 02 §3); NE raises the EVC bar → skip verification under arousal (P8) | Not in Part 02. §3: high-tonic NE = **distractible / exploration**. §11: NE = **cache invalidation**, unimplemented. "Shallower" has partial support only as a *failure* mode ("stress… takes PFC offline", §9). Origin: roadmap §C.3. (Finding #4.) |
| **HIGH** | Sanchalan "two-rate learner… savings… slow adapter survives reload" (Part 07) | The code has one rate. Part 07 §11 calls exactly that mistake #3. (Finding #5.) |
| MED ✅ RESOLVED (fix #4) | `Bhaav.gain` linear in level for NE/DA-like effects | Part 02 §11 mistake #5: "Monotonic effects… inverted U." Now acknowledged in the Bhaav/Dhyaan NE docs; NE no longer drives a monotonic tier/bar effect (its efferent is the percept re-sample). |
| MED ✅ RESOLVED (fix #2) | Phase 6: **higher** ACh ⇒ **deeper** downscale (`Vismriti.factorFor/pullFor:94-110`) | Part 21 (L30, L72): consolidation runs in a **low-ACh** state. Part 02 §8/§11: high ACh = encode; "don't run both at full strength at once." Direction inverted (bounded ±0.1). |
| MED | 5-HT → "**warmer tone**" | Part 02 §11 mistake #2: "Serotonin = happiness. It concerns patience, discounting…" Patience → deeper deliberation is supported; warmth is not. |
| MED | Phase 3 escalation "driven by ambiguity" (P9, Kar et al.) | The citation is right, the implementation is not: `decide` measures length, not ambiguity (finding #10). |
| LOW | Phase 0: Part 05 "a greeting is a reflex: it skips the whole enrichment stack" | Part 05 has no "greeting"/"reflex" text. The quote is roadmap §B.2 item 3. (P4 default-closed is a fair basis.) |
| LOW | Phase 8: "**P11** (separate content from parameters)" | P11 is "embodied value / homeostatic set-points". The quote is Part 02 §10.1. |
| LOW | Reafference cancels deviations | Synthesis P2: "cancel self-effects but **flag deviations from them**" (driver D). |
| LOW | Hysteresis (P7 thrash mitigation) cited to §E.4 only | Real research support exists (Part 02 §10.6, Part 03: bistable flip-flop with hysteresis) but is not cited. A missed anchor, not a gap. |

---

## 3. The two contracts (§B)

### B.1 Freshness: "no faculty may assert a fact about the present without an age"
- ✅ **The bug field is fixed properly.** The battery is published to `jagat.battery` with a `pmset` re-sampler and
  read back through `Dwar.read`/`forceResample` (`Jagat.java:159-183`). app/online are labelled or omitted, and time
  is recomputed live.
- ❌ **"Enforced in one place" (§B.1 Enforcement point) is not true.** `Dwar.admit()` (`Dwar.java:235-280`), the
  path every contribution takes, never inspects `datum.ageMs()`. Freshness lives in three places: `Dwar.read` (battery
  only), Jagat's own `renderResolved` (app/online), and `Karna.recent()`'s private `FRESH_MS` (`Karna.java:59`).
- ❌ **`Fresh<T>` is used as a wrapper, not a contract, on 9/10 adapters.** `Enrich.frag` stamps
  `Fresh.now(...)`, so Sankalp's decaying intent, Antahkarana's hours-old idle foresight, Prerna's momentum and
  Chetana's arc all report an age of ~0 ms. The faculty-trace's `datum age` column is meaningful only for Jagat.
- ❌ **Bare, un-aged reads remain.** The public `Jagat.now()` returns raw strings, and Phase 5's NE source uses it
  (`AskTool.java:151`). The value is normally ≤5 s old, but nothing checks that, and it is a legal API for future
  callers.
- 🟡 **Change-detection (P1, "emit on change") is built but unwired.** `Jagat.delta()` has no production consumer.
  PHASE0-LOG deferred it "to Dwar, Phase 1", and no phase picked it up.
- ❌ **`Prahari` is off-contract.** No `Fresh`, no age, no `Dwar`, no `Bhaav` (`src/ai/Prahari.java`), although §A.2
  assigns it to Phases 0/5. Netra/Karna are explicitly re-scheduled to Phase 12, which is fine.
- 🟡 **Frozen replay** is guarded by question type plus a narrow answer pattern (finding #9).

### B.2 Firing: "only when its precondition is genuinely met and its relevance clears the gate"
- ✅ **No ungated hard-inject remains in `AskTool`'s enrichment.** All ten faculties go through
  `Enrich → Dwar.admit(…, budget, threshold)`, with lazy `contribute()` and visible `(S)` suppression.
- ❌ **Ungated inject in the planner seat:** `AiPlanner.envBlock` → `Jagat.I.forPrompt()` on every plan (finding #12).
  `memory.forPrompt`/`Kaushal.I.forPrompt` are also injected there (pre-existing, goal-keyed retrieval rather than
  ambient).
- ❌ **Relevance does not gate salience for four faculties** (finding #6). Their `relevance()` is a constant per
  faculty, not "how much it matters now" as PHASE2-LOG states. Only Jagat's relevance varies per turn, and it does
  so by a substring list.
- 🟡 **Preconditions are keyword-first.** `isCausal`/`isEpisodic` use keywords, then a Vichar semantic fallback that
  works only online. `Atma.isSelfQuestion`, `Antahkarana.isStateQuestion` and `Jagat.isSituationalQuestion` use
  phrase lists. That is acceptable as a first detector, but it is the "keyword" firing B.2 warns against, and
  `contains("what now")` also matches "what nowadays".
- ❌ **The gate covers only SIMPLE turns** (finding #7).
- 🟡 **EVC:** Samiksha is EVC-gated ✅. Nirnay's re-check is not (length test, finding #10). Kalpana's simulation is
  untouched.

---

## 4. The four systems (§C) + integration

| System | Exists | Afferents wired (per §C) | Efferents consumed | Verdict |
|---|---|---|---|---|
| **Dwar** (gate) | ✅ `src/mind/Dwar.java` | Jagat battery only via channels. Ten faculties via `Enrich` adapters. Prahari/Netra/Karna/Memory/Knowledge not (Netra/Karna → P12; Knowledge on the evidence path by design) | `AskTool` ✅. `AiPlanner` bypasses it ❌. Mode arbiter read by self-report + LAP ✅. Manthan ignores it ❌ | 🟡 gate real; enforcement partial |
| **Sanchalan** (forward model) | ✅ | WorkflowEngine steps ✅. Grounding/Bodh/Gyan tool calls ❌. Kalpana risk read ✅ (shares, defers to Seema) | Prerna RPE ✅. Playbook skill confidence ✅. Bhaav error ✅. **Dwar/Dhyaan reorient ❌ (write-only)** | 🟡 predict/compare real; learner and reorient not |
| **Bhaav** (NE/5-HT/ACh) | ✅ | AskTool turn signal (urgency/momentum/novelty) ✅. Battery via **bare** `Jagat.now()` 🟡. `FastRouter.underPressure` as "resource" 🟡. Sanchalan error ✅. **Prahari ❌, Powertrain ❌** | modulateTier ✅ (pumped, #1). EVC spend bar ✅. Sanchalan LR ✅. Vismriti downscale ✅ (direction ⚠️). Tone ✅ (pumped). **Nirnay escalationThreshold ❌ (no reader). Timeouts ❌. Dhyaan gain ❌ (by design)** | ❌ live regression (#1) |
| **Staged Manthan** | ✅ five stages | Smriti salience tags ✅. Prerna wired ✅. Learning loops ✅ | Knowledge/PlanCache/Playbook downscale ✅. Antahkarana prospect ✅. **Runs only online + cloud + not LOCAL/QUICK ❌** | ❌ hygiene silently off (#2) |

### Do they work *together*? The loops the roadmap describes
| Loop | Status |
|---|---|
| Sanchalan error → Bhaav ACh → learning rate | ✅ **Closed.** `correct` → `Signal.error` → `ach()` → `effectiveSuccessLr`. Note that `updateModel` runs *before* `bhaav.set`, so the surprise speeds up the *next* update, not its own. |
| Sanchalan error → Prerna RPE → drive → Gyan cadence / mull gap | ✅ Closed (`RPE_TO_PRERNA`, `Gyan.java:146-147`, `Antahkarana.gapMs`). |
| Large error → Dhyaan reorient → Dwar (mode switch) | ✅ **Closed in the fix pass (#3).** A mid-task surprise arms the gate's circuit-breaker and the next plan selection re-plans (within-task reorient, Part 19 §11 L107); a due Kaal reminder drives the idle REORIENT mode. |
| Bhaav ACh → Manthan downscale depth | 🟡 Wired, but inverted against the dossier, and Manthan seldom runs (findings #2, research table). |
| Bhaav NE → **re-sample held percepts (cache invalidation)** | ✅ Fixed (#4). The disputed "shallower triage / skip verify" is withdrawn; NE now drives `Dwar.invalidatePercepts` on an arousal rise / a surprise (Part 02 §11 L201). |
| Bhaav 5-HT → deeper deliberation / tone | ⚠️ Wired, but always on (finding #1). |
| Arbiter mode → background mind yields | ❌ Manthan/Gyan use their own idle clocks and `touch()`, and never read `Dwar.I.mode()`. "The single source of truth the background mind reads" (PHASE7-LOG) is true only for Antahkarana's report. |
| Chetana ignition → broadcast to faculties | 🟡 One reader (the self-report). Honestly scoped in PHASE7-LOG ("not re-routed"). |
| **Unintended cross-coupling** (works together, wrongly) | One transient tool failure → first-sample overwrite (#5) → next success "surprising" → `Signal.error(1.0)` → NE 0.84 (aroused) → HARD turns trimmed and the EVC bar raised (verification skipped) for ~20–40 s, while 5-HT is simultaneously pumped by ordinary turns (#1). |

---

## 5. Faculty map (§A): fires right, on fresh data, through the gate?

| Faculty | Fires on | Fresh? | Through gate? | Status |
|---|---|---|---|---|
| Chetana (workspace) | every non-casual turn (`attend/weigh`); ignition at salience ≥0.5 | n/a | n/a | ✅ ignition. 🟡 broadcast has one reader. `arc` adapter salience-only (#6) |
| Vivek (triage gist) | always (cheap) | n/a | n/a | ✅. NE/5-HT tier modulation, 5-HT pumped (#1) |
| Nirnay (re-triage) | any 5-word to 400-char question | n/a | n/a | 🟡 length, not ambiguity (#10). Upgrade-only ✅. EVC threshold unread |
| Bodh (debate tiers) | level ≠ SIMPLE | n/a | ❌ bypasses Dwar (#7) | 🟡 |
| Buddhi (facade) | — | — | — | Roadmap had it own/hand Dwar + Bhaav. Singletons used instead (unlogged deviation, harmless) |
| **Jagat** | non-casual; relevance 1/0 by substring | ✅ battery via gate; app/online labelled | ✅ AskTool / ❌ AiPlanner | 🟡 (#8, #12) |
| Netra / Karna | — | Karna: private horizon, not `Fresh` | not published | Deferred to P12 (roadmap) |
| Prahari | — | ❌ | ❌ | ❌ untouched despite §A.2 (P0/P5) |
| Smriti (episodic) | `isEpisodic` (keyword + Vichar) | content from store | ✅ (SIMPLE turns only) | 🟡 salience tag + replay ✅ |
| Gyan + Knowledge | background; `knowledge.forPrompt` evidence | n/a | evidence path (by design) | 🟡 soft-cap downscale is subject to #2. Specific→general ✅ |
| Vichar | semantic preconditions / dedup | n/a | n/a | ✅ offline fallback to keywords / exact dedup |
| Manthan | idle ≥30 s **and online + cloud + not LOCAL/QUICK** | n/a | n/a | ❌ (#2). Between-stage abort only |
| Vismriti | DOWNSCALE stage | n/a | n/a | ✅ policy. ⚠️ ACh direction |
| Kaal | due reminders; parse-clock via `Dwar.now()` | ✅ (cosmetic wrapper) | n/a | ✅ |
| Playbook / PlanCache | reinforce on error / success; live-state goals refused | ✅ refusal | n/a | 🟡 paired downscale subject to #2 |
| Memory | planner prompt (goal-keyed) | n/a | ❌ not via Dwar (pre-existing) | 🟡 |
| Kalpana | grave step; Sanchalan risk read | n/a | n/a | ✅ unchanged |
| Prerna | RPE from Sanchalan; momentum → 5-HT | n/a | adapter salience-only (#6) | ⚠️ its momentum feeds the 5-HT pump (#1) |
| Dhyaan | salience (keyword/mood/level); priority; EVC; mode decision | n/a | owns the field | 🟡 salience keyword-pumpable. `selectOne` dead |
| Iccha / Dharma | unchanged runtime | n/a | ❌ not on the field / selection path | ❌ deferred in P2, never closed |
| Seema | boundary oracle | n/a | n/a | ✅ untouched; Sanchalan defers via Kalpana |
| Kara | desktop steps via WorkflowEngine | n/a | n/a | ✅ predicted + reafferent (P13 deepens) |
| Atma | `isSelfQuestion` (phrase list) | timeless | ✅ (SIMPLE only) | ✅. Folded into the self-report |
| Ahamkara | every answer | n/a | n/a | ✅ `score(answer, backed)` feeds EVC |
| Antahkarana | idle mull; self-state reflex; prospect | foresight stamped `now` (#8) | adapter salience-only (#6) | 🟡 mode staleness (#11) |
| Antara | `hasProfile()` | n/a | ✅ | ✅ never read by the self-report |
| Manas | every turn (mood) | n/a | salience term ✅ | ✅ URGENT → salience + NE |
| Hetu | `isCausal` | timeline | ✅ (SIMPLE only) | ✅ |
| Samiksha | HIGH-confidence checkable + EVC ≥ bar | n/a | n/a | ✅ (NE-skip basis disputed, #4) |
| Praman | — | — | — | ✅ untouched (roadmap "—") |
| Pratibha | stable cacheable questions, *before* everything | 🟡 narrow live-value filter, 365-day TTL | n/a | 🟡 (#9) |
| Personality + Vaani | every answer | n/a | n/a | ⚠️ tone directive effectively always "warm" (#1) |
| Powertrain / Presence | — | n/a | n/a | 🟡 not a Bhaav source (`FastRouter.underPressure` is quota, not resource) |
| Sankalp / Sambandh (gate afferents) | Sankalp: live thread ✅. Sambandh: non-casual, salience-only | stamped `now` | ✅ | 🟡 Sambandh (#6) |

---

## 6. Invariants (§E.1)

| Invariant | Status | Notes |
|---|---|---|
| Research-grounded | 🟡 | See §2. Mostly real anchors, with three substantive misattributions (NE, two-rate, ACh direction). |
| Suite green | ✅ | 1762/1 (env-only); 1763/0 expected on the Mac. |
| Answer path keeps working | ✅ | Every new call in `AskTool` is try/catch-wrapped; integration state "never changes the answer". |
| Offline degradation | ✅ / ⚠️ | Dwar, Sanchalan, Bhaav, the arbiter and the self-report are all model-free and no-op safely. **But** "degrade to today offline" also means Phase 6's hygiene degrades to *nothing* (finding #2). The invariant holds; the feature is lost. |
| Latency guardrail (warm `hii`) | ✅ | The casual path skips triage, Bhaav sources and enrichment, and Pratibha runs first. Non-warm path: finding #1 (MEDIUM→HARD) is a large regression. `Sanchalan.save()` writes `model.tsv` to disk on **every tool step** (`Sanchalan.java:394`), hot-path I/O the invariant asks to avoid (small file, low impact). |
| Seema boundary + confirm-once | ✅ | No phase touched `Seema`/`Gate`/confirm logic. Sanchalan never executes. The self-state reflex is read-only. No new autonomy. |
| Privacy | ✅ (one note) | Traces carry name/relevance/age/source, never content. Jagat still carries the app *name* only. Note: the Phase-6 Manthan stage trace logs `prospect: rehearsed "<user's question, 60 chars>"` to `app.log`/HUD. That is the same data class as the pre-existing mull log, but it adds a new log site. |
| `src/ui/VyomUI.java` never committed by a brain phase | ✅ | Verified against the `git show --stat` of all nine commits. |

---

## 7. Consistency & loose ends

**Contradictions between phases / logs and code**
- PHASE5-LOG "an ordinary turn is byte-identical" vs the 5-HT pump (#1).
- PHASE4-LOG "two-rate savings; slow adapter" vs the single-rate code (#5).
- PHASE7-LOG "the background mind reads the arbiter" vs Manthan/Gyan using their own idle clocks.
- PHASE7-LOG "never echoes the user's words" vs the report quoting the prior question.
- PHASE2-LOG "each relevance() is a graded 0..1 of how much it matters now" vs constant relevance for 9/10 faculties.
- PHASE0-LOG "the illegal move is unreachable" vs the public `Jagat.now()`.
- PHASE6-LOG "yields the instant the arbiter reports user activity" vs between-stage yield and no arbiter read.
- PHASE8-LOG "neutral/resting path stays byte-parity" vs `SUCCESS_LR` 0.25→0.30 deliberately changing the neutral
  rate (intended, but the parity tests compare through the constant, so they cannot see it).

**Dead / unreachable code added by a phase**
- `Dhyaan.Mode.REORIENT` path (P7): no producer. ✅ fix #3: `Kaal.fireDue` produces it.
- `Dhyaan.selectOne` (P2): 0 production callers.
- Dwar 3-arg `admit` (P1): test-only, `budget` ignored (`Dwar.java:192`).
- `Sanchalan.reafferent(Fresh,Fresh,bool)` (P4): test-only.
- `Sanchalan.lastSurprise()`: test-only.
- `SURPRISE_CHANNEL`: write-only. ✅ fix #3: the surprise now also arms `Dwar.armBreak`, consumed by `VyomEngine.trustedCachedPlan`.
- `Nirnay.escalationThreshold()` (P3/P5): test-only.
- `Jagat.delta()` (P0): no consumer.

**Stubbed seams and which phase closes them**

| Seam | Closed by |
|---|---|
| Surprise → reorient / `salientInterrupt` | ✅ Closed by fix #3 (circuit-breaker + Kaal → REORIENT). |
| `escalationThreshold` consumer | Not scheduled. |
| Iccha/Dharma on the selection path | Not scheduled. |
| `Jagat.delta` emit-on-change | Not scheduled. |
| Prahari on the contracts | P9 touches Prahari for cloud health only. |
| Netra/Karna `Fresh` + gate | P12. |
| Flexible routing of the ignition winner | Not scheduled. |
| Real labelled quality set | P8 Mac checklist / P9. |
| Tighter timeouts under NE | Dropped (BRAIN-AUDIT #4): not a Part 02 claim; NE's role is cache invalidation, now implemented. |

**Tunable dials not actually read:** `Nirnay.escalationThreshold()` (Bhaav-tuned, unread). Every other P8 `VYOM_*`
dial is read ✅.

**Telemetry hygiene:** the LAP thread-locals (`Lap.java:28-53`) are cleared only in `emit`. A turn that returns via
the Bodh debate (no `ai.ask`) leaves `TRIAGE`/`BHAAV`/`MIND` set, so the next casual turn on that thread inherits a
stale `triage=` token. This is low severity, but this telemetry is what Phases 8–11 tune and self-repair against.

**Stale docs**
- `Dhyaan.java:102` ("seam only… live answer path does not yet consult it"), wired in P5.
- `Dwar.java:25-31` and the `Enrichment` javadoc (`:111-114`) still describe Phase-1 "do NOT yet suppress".
- `BRAIN-ROADMAP.md` "Sections written" table (D = "Phases 0–7", E = "511–592") predates the P8–15 additions.
- `docs/brain-research/README.md` status table lists Parts 15–24 and the synthesis as "⏳ Not written". All exist.

---

## What's solid

- **The original bug is dead, for the right reason.** The battery is an aged percept, re-sampled at the gate on a
  power question or past 15 s, and labelled or omitted otherwise. `hii` and its variants are reflexes with no
  world-state.
- **Verify-first discipline is real.** Each phase ships deterministic, model-free tests (≈480 new checks across
  P0–P8). No existing test was edited to go green.
- **`Nirnay`'s upgrade-only property test** (160-case sweep) is exactly the right kind of invariant test.
- **The `Dwar` 4-arg gate** has lazy `contribute()` (no `pmset` for a suppressed Jagat), suppression visible as
  `(S)` in the trace, and a throwing faculty degrades to silent.
- **`Bhaav`'s safety envelope:** bounded levels, saturating steps, separate decaying half-lives, a disable switch
  pinned to neutral, and `gain(0.5, span) == 1.0` exactly. The pump in #1 sits in the *source mapping*, not in
  the bus.
- **`Vismriti`'s homeostatic policy** is multiplicative (ranking preserved), spares the proven-strong and protects
  the recently-used, and it is well tested.
- **The self-report assembler** is pure, presence-guarded and model-free, never throws, and never reads `Antara`.
- **Boundaries hold:** no new autonomy, `Seema`/confirm-once untouched, and `VyomUI.java` never touched by a brain
  phase.
- **The logs are unusually candid** about scope (the Knowledge evidence path, the Iccha/Dharma deferral, ignition
  not re-routed, the cloud-session limits in P8). Most of the gaps above were *disclosed somewhere*, but not carried
  forward as open items.

### Suggested order of repair (for the next session; not done here)
1. Fix the 5-HT source mapping: a deadband around neutral momentum, and "observed 0 urgency" ≠ calm (#1).
2. Split Manthan's gate so the local stages (REPLAY/DOWNSCALE/MAINTAIN) run whenever idle (#2).
3. Close the reorient loop: a surprise or a due Kaal reminder → `arbitrate(false,true)`. Consume or delete
   `escalationThreshold` (#3, #10).
4. Re-anchor or redesign NE per Part 02 (cache invalidation / exploration). Add a slow adapter to Sanchalan
   (#4, #5).
5. Make relevance per-turn for the ambient faculties, or drop them below the threshold by default (#6).
6. Then the freshness tightening: an age check in `admit`, real `tSensed` in the adapters, retire `Jagat.now()`
   for consumers (#8, #9).

---

## Appendix: reproduction

All drivers were compiled into the session scratchpad against `build/classes` (default package, so
package-private seams are reachable). **No repo file was created or modified by them** (`git status` was clean after
each run).

Build used:
```bash
export FXMP="$(ls lib/fx/javafx-base-*.jar):$(ls lib/fx/javafx-graphics-*.jar):$(ls lib/fx/javafx-controls-*.jar):$(ls lib/fx/javafx-media-*.jar):$(ls lib/fx/javafx-web-*.jar):$(ls lib/fx/javafx-swing-*.jar)"
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
  -cp "build/classes:lib/*:lib/jcef/*" -d build/classes $(find src -name '*.java' -not -path 'src/ui/*')
java -cp "build/classes:lib/*:lib/jcef/*" TestRunner      # 1762 passed, 1 failed (env-only)
```

**A: 5-HT pump** (the exact `AskTool:147-157` sequence on a fresh `new Bhaav(clock)`):
```java
b.set(Bhaav.Signal.turn(0.0, (mom + 1.0) / 2.0, 0.0));
AskTool.modulateTier(Vivek.Level.MEDIUM, b);
```
```
prerna.momentum=+0.0 -> sht=0.670 calm()=true  modulateTier(MEDIUM)=HARD  tone="There's room to breathe here…"
prerna.momentum=+0.2 -> sht=0.704 calm()=true  modulateTier(MEDIUM)=HARD
prerna.momentum=-0.1 -> sht=0.653 calm()=false modulateTier(MEDIUM)=MEDIUM
never-touched Bhaav: modulateTier(MEDIUM)=MEDIUM            <- what the Phase-5 parity tests check
-- one turn every 30 s --
momentum=-0.1: t1=0.653 t3=0.806 t12=0.900 -> first calm() at turn 2
momentum=-0.5: t1=0.585 t3=0.694 t12=0.818 -> first calm() at turn 3
```

**B: keyword hijack** (`Dwar.I.admit(tc, mirrors, ADMIT_BUDGET, ADMIT_THRESHOLD)`. The mirrors use Enrich's
constant relevances; salience comes from the real `Dhyaan.salience(q, Manas.read(q), Vivek.classify(q))`):
```
salience=0.20 "what is the capital of France"            [antahkarana(A,0.45) sambandh(S,0.35) arc(S,0.30) prerna(S,0.25) jagat(S,0.00)]
salience=0.50 "important: what is the capital of France" [antahkarana(A,0.45) sambandh(A,0.35) arc(A,0.30) prerna(A,0.25) jagat(S,0.00)]
```

**C: Phase-3 escalation** (`Nirnay.decide(q, Vivek.classify(q), Grounding.needsFresh(q), 0.2)`):
```
what is the capital of France   gist=SIMPLE escalate=true why=ambiguity:false-simple
who wrote the play hamlet       gist=SIMPLE escalate=true why=ambiguity:false-simple
```

**D: reafference over-cancels** (a prediction of `app.open` success=0.00, selfCaused, then `compare(p, ok=true)`):
```
rpe=+2.00 mag=1.00 surprising=false reaff=true
```

**E: single-rate learner** (fresh `Sanchalan`, tool `web.search`):
```
before: successRate=0.80
after ONE transient failure: successRate=0.00 (prior 0.80 discarded)
next ordinary success: rpe=+2.00 surprising=true note=better-than-predicted
```

**Frozen-replay probe** (reflective `Pratibha.cacheable` + `Jagat.embedsLiveValue`):
```
cacheable=true embedsLive=false | Q: how many days are left until christmas   A: "From today (2026-10-04) there are 82 days…"
cacheable=true embedsLive=false | Q: how old is someone born in 1990           A: "…is 36 years old this year (2026)."
```

---

## Final verdict (fix pass, 2026-10-07): **HEALTHY**

All thirteen findings this audit raised (#1–#13) are **RESOLVED**, each with a deterministic integration test that
reproduces the bug in its failing condition and proves it gone through the real faculties wired together (the drivers
in the appendix above are now the "before" state the `Audit01..13*Tests` assert against). The full suite is green
(**1951 / 0** on the Mac), every research citation in the changed code was re-checked against its dossier (§E.1), the
boundaries hold (VyomUI never touched by a brain commit, no new autonomy, `Seema`/confirm-once unchanged, offline
degrades safely), and the user-facing fixes were confirmed on the live app (§ Live-app verification). The brain now
works **together** — the gate covers every turn, freshness is enforced in one place, relevance gates salience, the
surprise→reorient and idle→INTERNAL loops are closed, learning compounds for real, and the self-model is honest.

**Honestly still open (none are regressions, audit findings, or in the #1–#13 scope — carried from the original
disclosures):**

- **Iccha/Dharma on the selection path** — deferred in PHASE2-LOG, never scheduled (a roadmap deliverable, not a bug).
- **Non-WorkflowEngine tool calls** (`Grounding`/`Bodh`/`Gyan`) are still not forward-predicted by Sanchalan — Phase 4
  AC#1 is partial by design; the WorkflowEngine path is predicted.
- **Reafference flags deviations** — synthesis P2 asks to "cancel self-effects *but flag deviations from them*"; the
  current reafference cancels a predicted-fail self-effect too (LOW; disclosed in §2/§7).
- **`Prahari` off-contract** (P9 touches it for cloud health); **Netra/Karna `Fresh`+gate** (P12); **`Jagat.delta`
  emit-on-change** unwired — all scheduled-or-deferred infrastructure, not firing/freshness defects on the live path.
- **Two LOW research mis-anchors** (Phase 0's "greeting is a reflex" quote attributed to Part 05; Phase 8's "P11"
  label) and a few **stale doc comments** (`Dhyaan.java:102`, `Dwar.java:25-31`, the README status table) remain —
  documentation tidy-ups, no behavioural impact.

These are the right kind of backlog (scoped, disclosed, non-blocking). On the findings this audit was written to
catch, the brain is healthy.
