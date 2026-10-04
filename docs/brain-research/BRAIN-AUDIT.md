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

## Verdict: **ISSUES**: structurally complete and green, but not yet integrated as claimed

The machinery of all nine phases exists, compiles, and is unit-tested. The suite is green apart from one
pre-existing failure that depends on the environment. The original stale-battery bug is fixed, and the
invariants are largely intact: VyomUI untouched, no new autonomy, `Seema`/confirm-once unchanged, offline no-ops.
**But the brain does not yet work *together* the way the logs say it does.**

- One live behaviour regression: a 5-HT "calm" pump on every ordinary turn.
- One learning-hygiene guarantee silently disabled in common configurations: staged `Manthan` never runs
  offline, without a cloud, or under LOCAL/QUICK.
- Several loops are open on the efferent side: the surprise→reorient path, the REORIENT mode, and the
  Bhaav-tuned escalation threshold.
- Several design decisions rest on research claims the cited dossier does not make, or contradicts: NE
  "tighter focus", Sanchalan's "two-rate learner", and the direction of the ACh downscale.

The tests pass because most of them pin each part in isolation, often against a never-touched (neutral) state,
rather than the live sequence the parts run in.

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

## Suite result

| Build | Result |
|---|---|
| `javac` all of `src/` except `src/ui/*` (`VyomUI.java` needs the macOS-only `com.apple.eawt`; nothing outside `src/ui` depends on UI classes) | ✅ compiles clean |
| `java TestRunner` (full suite) | **1762 passed, 1 failed** |
| The 1 failure | `SecurityTests` → `train: real in-boundary pipeline + enough rows -> clear to run`. **Environment-only:** `models/train/data/train.jsonl` is gitignored, so a fresh clone lacks it. With the file present, the check passes (9/9 train checks). No brain phase touches `SecurityTests`/`TrainTool`. This matches PHASE8-LOG's own "1762 / 1". On the Mac (data present) the expected result is **1763 / 0**. |
| `java Phase8Telemetry` | ✅ runs, output matches PHASE8-LOG |

A side note on test fragility (not a brain issue): the guard at `SecurityTests.java:54` checks that
`train.sh` exists but not that `train.jsonl` exists, so every fresh clone reports red.

## Per-phase verdict

| Phase | Commit | Verdict | One line |
|---|---|---|---|
| **0** Freshness in Jagat | `10b763f` | **PASS (minor issues)** | The bug is fixed (battery re-sampled; `hii` is a reflex). AC#3 only holds for the two patterns `embedsLiveValue` knows. `Jagat.now()` still hands out un-aged values. The reflex quote is attributed to Part 05, which doesn't contain it. |
| **1** Dwar gate | `74ec209` | **PASS (caveats)** | The AC#1 grep is clean in `AskTool`, but `AiPlanner` still injects Jagat without the gate. Freshness is enforced at the gate only for the battery channel, not in `admit()`. The parity test now guards a path that never runs in production. |
| **2** Firing discipline | `6b45d15` | **ISSUE** | Jagat/Hetu/Antara/Sankalp preconditions are real. Four ambient faculties have *constant* relevance, so their admission is decided by keyword-pumpable salience (a hijack, reproduced). The Iccha/Dharma re-wire was deferred and never closed. |
| **3** Triage hierarchy | `9f2c8a7` | **ISSUE** | The upgrade-only property test is excellent. The "ambiguity-driven" escalation is a length test ("what is the capital of France" → `ambiguity:false-simple`). The EVC seam has never been consumed. |
| **4** Sanchalan | `32fdf83` | **ISSUE** | Predict/compare/correct exists, but a surprise "reorient" changes no mode or field: the channel is write-only. The claimed two-rate learner is one rate plus first-sample overwrite. Reafference cancels genuine deviations. Steps outside the WorkflowEngine are not predicted. |
| **5** Bhaav | `c3a94dc` | **ISSUE (high)** | The neutral-parity claim breaks on the live path: 5-HT is pumped to "calm" every turn, so MEDIUM→HARD plus a warm tone. "Tighter timeouts" are not implemented. `Nirnay.escalationThreshold()` has no production reader. The NE mapping is not supported by Part 02. |
| **6** Learning hygiene + Manthan | `65fe9f5` | **ISSUE (high)** | The paired downscale exists and is well tested, but the cycle never runs offline, without a cloud, or under LOCAL/QUICK, while reinforcement continues. Yield happens only between stages. The ACh direction is inverted against Parts 21/02. |
| **7** Integration | `b743e5f` | **ISSUE (high)** | Ignition and the honest report work. Nothing ever drives `salientInterrupt`, so REORIENT is unreachable. The mode stays TASK indefinitely under QUICK, so the self-report says "focused on what you're asking" while idle. The stuck detector false-alarms on long sessions. |
| **8** Tuning | `a1fa382` | **ISSUE** | 16/16 dials are real and reversible. The HUNGRY evidence simulates a formula the code doesn't run. The FAST acceptance is deferred to the Mac and is likely undercut by the Phase-5 5-HT pump. The NE spend-bar rationale rests on the unsupported NE claim. |

## Top findings (most severe first)

| # | Sev | Finding | Where |
|---|---|---|---|
| 1 | **HIGH** ✅ RESOLVED (`Audit01SerotoninTests`) | **5-HT pump.** On every non-casual turn `AskTool` sends `Signal.turn(urgency=0.0, momentum=(m+1)/2, …)`. Neutral momentum maps to 0.5, `calm = 0.5·(1−0)`, so `sht.pushUp(0.5)` takes 5-HT to **0.670 ≥ HIGH (0.66) after one turn**. `calm()` is then true, so `modulateTier` promotes **every MEDIUM turn to HARD** (`paramBodh`, the deepest debate) and `Personality.voice` appends the "warmer" directive. Even at momentum −0.5 ("not landing") it is calm by turn 3. Phase 5's "an ordinary turn is byte-identical" is false on the live path. The tests only use a never-touched Bhaav. | `AskTool.java:147-160`, `Bhaav.java:119-120`; driver A + accumulation run |
| 2 | **HIGH** ✅ RESOLVED (`Audit02ManthanTests`) | **Staged Manthan, and so every paired downscale, never runs offline, without a cloud key, under a LOCAL brain pin, or under QUICK effort.** `dueForPass` returns false (`!router.online() \|\| router.clouds().isEmpty()`; `BackgroundGate` blocks LOCAL/QUICK). The *local* DOWNSCALE/MAINTAIN stages are gated behind the *cloud* ABSTRACT stage. Meanwhile `Playbook.reinforce` (every tool step, `Sanchalan:281`) and `PlanCache.reinforce` (`VyomEngine:825`) keep running. Those loops are reinforce-only, the exact P6 failure Phase 6 claims to close. Tests call `runCycle()` directly, so the gate is never exercised. | `Manthan.java:270-282` |
| 3 | **HIGH** ✅ RESOLVED (`Audit03ReorientTests`) | **The surprise→reorient loop is open.** `Sanchalan.correct` publishes to `sanchalan:surprise` (`Sanchalan.java:287`), but only `Phase4Tests` ever reads that channel. `Dwar.arbitrate(_, salientInterrupt=true)` is never called in production: the only callers are `AskTool:179 (true,false)` and `Antahkarana:126 (false,false)`. So `Dhyaan.Mode.REORIENT` is **unreachable** live. Phase 4 AC#2 and Phase 7 AC#3 ("salience-driven switch") are met only as printed text. The one live efferent of a surprise is `Bhaav.Signal.error`. | `Sanchalan.java:283-295`, `Dwar.java:423`, `Dhyaan.java:208-216` |
| 4 | **HIGH** (research) | **The NE mapping is not in Part 02.** Code and logs cite *Part 02 §3 "NE = faster, shallower, tighter focus"*; the phrase appears nowhere in the dossier. Part 02 §3 says **high-tonic NE = "distractible, scanning… exploration"**, the opposite of tighter focus. Its §11 Vyom mapping prescribes NE as **"the brain's cache-invalidation signal… invalidate cached percepts"**, which is not implemented. The wording originates in roadmap §C.3. It underpins the Phase-5 HARD→MEDIUM trim and the Phase-8 rule "under arousal, *skip verification*". `Bhaav.gain` is also linear (monotonic), and Part 02 §11 lists **"Monotonic effects… inverted U"** as modelling mistake #5. | `Bhaav.java:9-10,84,155-158`; `Dhyaan.java:128-132`; `AskTool.java:505-522` |
| 5 | **HIGH** (research) | **Sanchalan is not a two-rate learner.** Comments and PHASE4-LOG claim "the cerebellar two-rate learner's fast adapter" and "the slow adapter survives a reload". The code has **one** EMA rate, and the **first sample overwrites the 0.80 prior** (`successRate = obs`). Part 07 §11 lists **"One learning rate… catastrophic overwrite"** as mistake #3. Reproduced: one transient `web.search` failure gives successRate **0.00**, and the next ordinary success is "surprising" (rpe +2.00). That triggers a REORIENT trace and a Bhaav error spike (NE↑ → HARD-trim + skip-verify for ~20–40 s). | `Sanchalan.java:49,375-395` (`:382`); driver E |
| 6 | **MED-HIGH** | **Keyword hijack of the gate is still possible.** `antahkarana 0.45`, `sambandh 0.35`, `arc 0.30`, `prerna 0.25` have *constant* relevance, and `fires` = "non-casual". So `priority = salience × const`, and admission is decided by **salience alone**. Salience is keyword-pumped (`EMPHASIS` list, +0.30). Reproduced: `"what is the capital of France"` gives arc/prerna/sambandh **suppressed** (sal 0.20). `"important: what is the capital of France"` gives all three **admitted** (sal 0.50), with identical relevance. arc and prerna content is not keyed to the question at all. P5: "a loud event does **not** win on salience alone." | `Enrich.java:45-114`, `Dhyaan.java:18-36`; driver B |
| 7 | **MED** | **The gate is bypassed on every non-SIMPLE turn.** The Bodh debate returns (`AskTool:184-199`) *before* `Dwar.admit` (`:275`). MEDIUM/HARD answers never receive Smriti (episodic), Atma, Hetu, Sankalp or Jagat context, and emit no faculty-trace. Finding #1 widens this bypass to most turns. | `AskTool.java:184-199` |
| 8 | **MED** | **Freshness enforcement is not "in one place".** `Dwar.admit()` never checks a contribution's age. 9 of 10 adapters stamp `Fresh.now(...)` (`Enrich.frag`), so the trace's "datum age" is ~0 ms by construction. `Jagat.now()` still returns bare, un-aged fields, and Phase 5's NE source reads it (`AskTool:151`). `Jagat.delta()` (P1 change-detection) has no consumer. `Prahari` is entirely off-contract. | `Dwar.java:235-280`, `Enrich.java:154-156`, `Jagat.java:95-98,191-200` |
| 9 | **MED** | **The frozen-replay guard is narrow.** `embedsLiveValue` only matches the ambient line or `NN% (charging)`. Every non-grounded prompt carries today's date. Reproduced: "how many days are left until christmas" → **cacheable**, and the answer "From today (2026-10-04) there are 82 days…" is **not** flagged. If rated HIGH it becomes a reflex with a **365-day TTL**. Phase 0 AC#3 holds only for the two recognised formats. | `Jagat.java:348-353`, `Pratibha.java:27,68-80`; FrozenProbe |
| 10 | **MED** | **Phase 3's "ambiguity" is a length test.** `Nirnay.decide` escalates any 5-word to 400-char question unless it is already fresh+non-SIMPLE. No ambiguity is measured. So nearly every substantive turn pays a model re-check in front of time-to-first-token (`AskTool:134`, cached per question). `Nirnay.escalationThreshold()` (P3 seam, "wired" in P5) is read **only by tests**. | `Nirnay.java:129-147,172-174`; driver C |
| 11 | **MED** | **The self-model goes stale.** TASK→INTERNAL happens only inside `Antahkarana.mull()` (≥60 s idle and `BackgroundGate`). Under QUICK effort it never fires, so the mode stays TASK and the self-report says "Right now I'm focused on what you're asking me" while idle. A TASK→TASK `arbitrate` never resets the dwell, so a >15-minute active conversation shows `!stuck:task`. That is a false alarm the planned Phase-11 self-repair would act on. | `Antahkarana.java:105-126`, `Dwar.java:412-439` |
| 12 | **MED** | **The planner seat is ungated.** `AiPlanner.envBlock()` injects `Jagat.I.forPrompt()` (battery/app/online) into **every** planning prompt, with no relevance check. Freshness is honoured there; firing is not. | `AiPlanner.java:388-399` |
| 13 | **MED** | **Phase 8's HUNGRY evidence measures a re-implementation.** `Phase8Telemetry:164-170` and the `Phase8Tests` guard (`:119-123`) iterate `rate += lr·(1−rate)` from the 0.80 prior. The real `updateModel` sets the rate to the observation on sample 1. The "+1.3 % compounding" table describes no code path. | `Phase8Telemetry.java:164-170` |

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
