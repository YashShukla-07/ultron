# Phase 7 — Integration: one global state + honest self-report + the mode switch (the steering wheel, completed)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 7 (goal / files / deps / deliverables / acceptance / in-app verification),
§E.1 (invariants), §E.3 (pre-phase proof: "a stuck/thrash detector defined so the mode switch is observable, not
just asserted"), §E.4 (the cross-cutting risk: "thrash in the mode switch → transient switching with hysteresis +
an instrumented thrash detector").
**Dossiers:** `23-consciousness.md` (§2/§10/§11 — the **ignition** threshold: "only strong/relevant/consistent
content becomes globally available; the rest stays local"; "one global state broadcasts the single winner"; "a
reportable self-model, and report ≠ state"), `18-default-mode-network.md` (§11 — the **internal** mode / the
**self-hub** kept "DISTINCT from the user-model"; the "explicit internal/external toggle, **anticorrelated**";
"yields immediately to a salient interrupt"), `19-brain-networks-switching.md` (§10/§11 — the salience switch:
"one component owns which mode drives, fed by salience, emitting a **transient** switch"; "detect vs execute
split"; the **stuck / over-switching (thrash) / mis-salience** failures, "instrument the arbiter"),
`00-synthesis.md` P10 ("one global state broadcasts the single winner; ignition keeps routine local; a reportable
self-model") + P13 (self-monitor) + P12 (self/other wall — "a dedicated model of other held apart from the
self-model").
**Depends on:** Phases 1–6 — the gate (`Dwar`, P1), the firing/priority field (`Dhyaan`, P2), triage-as-hierarchy
(P3), the `Sanchalan` forward-model (P4), `Bhaav` neuromodulation (P5), staged `Manthan` consolidation (P6) — all
feed the integration layer this phase closes.
**Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`** (another session owns a change there).

> **Fix-pass correction — BRAIN-AUDIT #3 (RESOLVED).** As first shipped, nothing in production ever called
> `Dwar.arbitrate(_, salientInterrupt=true)` (the only callers were `AskTool` `(true,false)` and `Antahkarana`
> `(false,false)`), so REORIENT was **unreachable live** and acceptance #3's "salience-driven switch" was met only in
> tests. The producer the arbiter was designed for — "a reminder came due" (`Dhyaan.nextMode`) — now exists:
> `Kaal.fireDue` drives `Dwar.I.arbitrate(BackgroundGate.busy(), true)`, so a due reminder while idle REORIENTs (the
> default mode yields at once, Part 18 §11 L109 — an in-flight Manthan cycle aborts; the self-report says "Something
> just came up"), decays back to INTERNAL after the dwell (transient), and leaves a live TASK in control. The mid-task
> surprise reorients WITHIN task execution via the circuit-breaker (PHASE4-LOG correction). Proven by
> `Audit03ReorientTests`.

> The thesis of this phase: give the strong engine its **steering wheel**, and make the mind able to say — honestly
> — what it is doing and how sure it is. One global state with an **ignition threshold** so routine work stays local
> and only a bottleneck winner goes global; a **reportable self-model** assembled from the real state with no
> fabrication; and a salience-driven **mode switch** (task / internal / reorient) that is anticorrelated, transient,
> and — the risk the research names head-on — protected from thrash by **hysteresis** and made **observable** by an
> instrumented stuck/thrash detector. The common path is behaviour-parity: a greeting never ignites, never broadcasts,
> and the warm answer path is byte-identical.

---

## What shipped

**`src/mind/Chetana.java` — the ignition threshold + single-winner broadcast (Part 23 / P10).**
```java
public static final double IGNITION = 0.5;            // all-or-none threshold (anchored to Dhyaan.worthKeeping)
public static boolean ignites(double salience);        // pure — below it stays LOCAL, at/above it crosses
public synchronized boolean igniteNow();               // routine → false (bus quiet, parity); salient → single winner
public Focus broadcast();                              // the ONE coherent global winner (null = nothing ignited)
public long ignitionCount();  public synchronized String ignitionTrace();   // observability: "local" | "broadcast(0.72)"
```
Routine (sub-threshold) content is handled locally and **never** posted to the global winner — the fix for "everything
is global → the bus thrashes" (00-synthesis Part B.5). A salient turn ignites as the **single** coherent winner,
replacing any prior (integration + differentiation, Part 23 §10.4 — never two winners at once). Nothing on the warm
path reads the winner, so answers are unchanged; the winner is the honest, reportable "what has my attention".

**`src/mind/Dhyaan.java` — the mode-switch DECISION logic (pure + static; Part 18/19).** Dhyaan owns the salience→mode
rule so the switch is unit-testable without state:
```java
public enum Mode { TASK, INTERNAL, REORIENT }
public static final long MIN_DWELL_MS = 2_000;         // the hysteresis dwell
public static Mode nextMode(Mode cur, boolean userActive, boolean salientInterrupt, long dwellMs);  // engage fast / disengage slow
public static boolean anticorrelated(Mode a, Mode b);  // TASK ⟂ INTERNAL (DMN↔CEN, Fox 2005)
public static boolean thrashing(long[] switchTimes, long now, long windowMs, int maxSwitches);      // over-switching
public static boolean stuck(long dwellMs, long maxDwellMs);                                          // frozen mode
```
The asymmetry **is** the hysteresis (the thrash mitigation, §E.4): **engage fast** (user active → TASK immediately,
from any mode — the direct INTERNAL→TASK flip the acceptance wants), **disengage slow** (idle + quiet → the default
mode re-engages only after `MIN_DWELL_MS`, so a turn ending doesn't dive into consolidation before a follow-up lands).
A salient idle event grabs attention at once (INTERNAL→REORIENT, bypassing the dwell — Part 18 "yields immediately").

**`src/mind/Dwar.java` — the STATEFUL mode arbiter on `Dwar.I` (the steering wheel, Part 19).** The gate and the
switch belong together (19 §11 "one component owns which mode drives, fed by salience"); Dwar.I is the single source
of truth the self-report, the background mind and the LAP line all read:
```java
public synchronized Dhyaan.Mode arbitrate(boolean userActive, boolean salientInterrupt);   // fires at change points only
public Dhyaan.Mode mode();  public long dwellMs();  public long switchCount();
public boolean modeThrashing();  public boolean modeStuck();  public String modeHealth();   // "ok" | "thrash" | "stuck:<mode>"
public String modeTrace();                                                                   // "task@1200ms" (+ "!thrash"/"!stuck" when unhealthy)
void setClock(LongSupplier);  void resetMode();                                              // verify-first test seams
```
Transient switching: `arbitrate` fires only at change points (a turn starts, idle onset, a salient event), never per
token (§E.4), logs every real transition to app.log (`MODE internal→task …`), and resets the dwell + records the
switch in a ring buffer the thrash detector reads. The resting state is INTERNAL — the default mode is ON when
external demands fall away (Part 18).

**`src/mind/Antahkarana.java` — the reportable self-model (Part 23/P10 · P13; Part 18 self-hub).**
```java
public static boolean isStateQuestion(String goal);    // "what are you doing / how sure are you" (NOT "who are you" — Atma owns that)
static String assembleReport(essence, mode, winner, selfSummary, gapCount, mullTarget);     // PURE — unit-testable
public synchronized String report();                   // from the REAL state; swallow-safe; never throws/invents
public void setAtma(Atma a);                           // fold identity into the report
```
The report is assembled **here** (the inner life / self-hub, Part 18) from the real state only — Atma (identity),
`Dwar.I.mode()` (the mode now driving), `Chetana.broadcast()` (the global winner — Vyom's **own** attention), and
Ahamkara (calibration + open gaps, honest uncertainty). Every clause is presence-guarded (never invent, P12). The
**self/other wall** (P12; Part 18 "self and other are separate hubs") is structural: the assembler takes **only**
self-state — it has no parameter through which `Antara` (the user-model) or the user's words could enter, so it never
tells the user what they said and never assumes they see what only Vyom sees. It reports the **winner** (Vyom's
attention), not the incoming question.

**Wiring (null-safe, parity-guarded).**
- `src/tools/AskTool.java` — after `Chetana.attend`/`weigh`, a live turn engages the switch (`Dwar.I.arbitrate(true,
  false)` → TASK; anticorrelation: the internal mode stands down) and considers the focus for ignition
  (`Chetana.igniteNow()`); the mode + ignition read-out rides THIS turn's LAP line via the new `Lap.mind(...)` seam.
  All behind a try/catch — integration state is observability and never changes the answer. (The self-state reflex
  is handled upstream, model-free, so it never reaches the planner/AskTool.)
- `src/core/VyomEngine.java` — the self-state reflex as a **built-in** in `runInner` (alongside `memory`/`faults`/
  `kaal`): a self-STATE question is answered instantly from `Antahkarana.report()`, model-free, before planning.
- `src/core/VyomCore.java` — `buddhi.antahkarana.setAtma(buddhi.atma)` so the self-report can fold in identity.
- `src/mind/Antahkarana.java` (daemon) — a mull engages INTERNAL mode (`Dwar.I.arbitrate(false,false)`): the
  anticorrelated counterpart to a live turn engaging TASK (consolidation runs only when task-execution is not).
- `src/ai/Lap.java` — the `mind` thread-local seam (same pattern as `trace`/`triage`/`bhaav`): the LAP line now shows
  `mind=mode=<modeTrace> ign=<ignitionTrace>` (mode transitions + ignition events, acceptance #1/#3).
- `src/core/Main.java` — the dev-CLI mirrors the self-state reflex (parity with the GUI path) for live demonstration.

---

## Each deliverable → research principle → how verified

| Deliverable (§D Phase 7) | Research anchor | How verified |
|---|---|---|
| **Ignition threshold; routine stays local; one broadcast of the current winner** | Part 23 §2/§10 all-or-none ignition; P10 "ignition keeps routine local; broadcasts the single winner"; §10.4 integration+differentiation | `ignition_is_all_or_none_at_the_threshold`, `routine_turn_stays_local_no_broadcast_PARITY`, `salient_turn_ignites_as_the_single_winner`, `broadcast_holds_ONE_coherent_winner` — a greeting never ignites (parity, bus quiet), a salient turn becomes the single winner, a new ignition replaces the prior (one coherent winner). |
| **A reportable self-model giving honest status + uncertainty, no fabrication** | Part 23 §11 "reportable self-model, report ≠ state"; P13; Personality never-invent (P12) | `report_is_assembled_honestly_from_real_state` (every clause present from real inputs), `report_never_fabricates_absent_state` (null state → honest emptiness, no invented winner/gaps/calibration; singular/plural honest), `report_degrades_safely_when_mode_is_null`. **Live:** the CLI returns identity + honest mode + the REAL calibration (`sure 381 · hedged 34 · unsure 12`) read from the live store, model-free. |
| **A mode arbiter: anticorrelated, transient, salience-driven, with hysteresis** | Part 18 toggle + anticorrelation (Fox 2005); Part 19 §10 transient switch, detect/execute split | `modeswitch_engages_task_fast_from_any_mode` (INTERNAL→TASK flip), `modeswitch_disengages_slow_HYSTERESIS` (held below the dwell), `modeswitch_reorients_instantly_on_a_salient_interrupt`, `modes_are_anticorrelated`, `arbiter_flips_internal_to_task_and_back_with_hysteresis` (stateful, deterministic clock). **Live:** `MODE internal→task` in app.log. |
| **Instrumented for stuck/thrash/mis-salience (observable, not asserted)** | Part 19 §11 "instrument the arbiter — stuck / over-switching / mis-salience"; §E.4 | `thrash_and_stuck_detectors_are_observable` (pure), `arbiter_surfaces_thrash_and_is_healthy_by_default` (a forced oscillation trips `modeThrashing()`/`modeHealth()=="thrash"` and shows `!thrash` in `modeTrace`). Health rides the LAP line. |
| **Self/other stays separated (Antahkarana/Atma vs Antara)** | P12; Part 18 "self and other are separate hubs" | `report_keeps_self_and_other_separated` — the assembler takes only self-state; the report speaks first-person, never "you said"/"you just", never "as you can see". `Antara` is never read by the report. |
| **LAP shows mode transitions + ignition events** | §D in-app verification | **Live:** `LAP … mind=mode=task@1ms ign=local …` (routine turn: mode flip visible, stayed local). `Lap.mind` seam + `modeTrace`/`ignitionTrace`. |

---

## Acceptance (§D Phase 7) — all met

1. ✅ **Routine turns stay local** — a greeting is sub-threshold: `igniteNow()` returns false, no winner is posted,
   the bus stays quiet (`routine_turn_stays_local_no_broadcast_PARITY`). Only bottleneck content (salient/hard/urgent)
   crosses ignition and goes global as the single winner. **Live:** `ign=local` on the warm `hii` turn.
2. ✅ **"What are you doing / how sure are you?" is answered from the real self-model, no fabrication** — a built-in
   reflex returns `Antahkarana.report()`, assembled from Atma + the arbiter mode + the Chetana winner + Ahamkara, with
   every clause presence-guarded. **Live:** identity + honest "idle, ticking over in the background" + the real
   calibration counts, model-free, instantly.
3. ✅ **Mode switches are transient + anticorrelated, visible in the trace; a stuck/thrash mode is detectable in LAP**
   — the arbiter fires at change points only, modes are mutually exclusive (one enum), transitions log to app.log and
   ride the LAP `mind=` field, and `modeHealth()`/`modeTrace()` surface `thrash`/`stuck:<mode>` (proven by the forced
   oscillation test and the `!thrash` flag in `modeTrace`).
4. ✅ **Self/other stays separated** — the report is assembled from self-state only; it never reads `Antara`, never
   echoes the user's words, never assumes shared view (`report_keeps_self_and_other_separated`).

---

## Suite + in-app proof

- **Suite:** baseline **1674 passed / 0 failed**; after Phase 7, **1743 passed / 0 failed** (69 new deterministic
  checks in `Phase7Tests`, **verify-first** — the ignition threshold, the self-report assembler, and the whole mode
  switch incl. hysteresis + the thrash/stuck detectors are pinned with a controllable clock BEFORE anything is wired
  live, §E.3). **No existing test was edited:** every new path is additive and parity-guarded, so the prior suite
  runs unchanged (a sub-threshold turn never ignites; the arbiter read is cheap/in-memory; an unwired Atma/Antahkarana
  degrades to a null-safe no-op).
- **Latency guardrail (§E.1):** ignition and the mode-switch reads are cheap, in-memory, and off the answer's critical
  path (ignition is considered after the focus is already set; the self-report reflex is model-FREE and returns before
  planning). The warm `hii` fast path is unchanged — **live:** `LAP goal=SIMPLE path=ollama:vyom-fast-trained:3b …
  mind=mode=task@1ms ign=local`.
- **In-app (`./run.sh`):** boots clean — `POWERTRAIN doctor` → `2. VyomEngine created` → `8. Boot fully complete`,
  **zero exceptions / faults** (the only stack at shutdown is the GUI toolkit parking for a display this headless
  environment lacks). The new `setAtma` wiring and arbiter/ignition reads introduce no load-order or runtime fault.
- **In-app (CLI driver):** a live turn logs `MODE internal→task (active=true salient=false)` and the LAP `mind=mode=
  task@1ms ign=local` (routine stayed local); "what are you doing / how sure are you?" returns the honest self-report
  from the real state, model-free, matching the trace. (A salient HARD turn routed to the 30B local tier and did not
  complete in the window because every cloud model was DEGRADED in this environment; ignition broadcast is
  deterministically pinned by the suite.)

---

## Note on research/roadmap alignment

**No contradiction found** between the dossiers and the roadmap. Three shape decisions, resolved and flagged inline:

1. **Where the arbiter lives.** The roadmap says "`Dhyaan`/`Dwar` own the mode switch." Resolved by splitting it the
   way the brain does (Part 19 "detect vs execute"): the **decision** (salience→mode, hysteresis, the detectors) is
   pure + static in **Dhyaan** (testable without state); the **stateful switch** (current mode, dwell, switch history)
   lives on **Dwar.I**, the gate singleton — so the gate and the switch are one source of truth, as the salience
   system both gates cortical input and drives the mode switch in the brain. No new top-level faculty was introduced.
2. **REORIENT as a real but transient mode.** The roadmap/Part 19 list three selectable modes (task / internal /
   reorient). REORIENT is reserved for the salient-idle grab (a reminder/inbound event while idle) — the VAN
   circuit-breaker — entered instantly (bypassing the dwell) and transient; a live user turn flips straight
   INTERNAL→TASK (the acceptance's "idle→active" flip), not through a sticky reorient.
3. **Ignition as observable integration, not a forced rewire.** Part 23 §11 describes flexible routing (any faculty
   may read the winner). Phase 7 makes the single coherent winner real and **reportable** and exposes `broadcast()`
   for faculties to read, but does **not** re-route every faculty's input through it — that would risk the latency
   envelope and parity (§E.1). This is the honest, low-risk realisation of "one global state broadcasts the single
   winner": the winner is posted, coherent, reportable, and visible in LAP, with routine work kept local.

## Files touched

| File | Change |
|---|---|
| `src/mind/Chetana.java` | **Extended** — the ignition threshold (`IGNITION`, `ignites`), `igniteNow()` single-winner broadcast, `broadcast()`/`ignitionCount()`/`ignitionTrace()`; `clear()` resets them. |
| `src/mind/Dhyaan.java` | **Extended** — `Mode` enum + the pure switch logic: `nextMode` (hysteresis), `anticorrelated`, `thrashing`, `stuck`. |
| `src/mind/Dwar.java` | **Extended** — the stateful mode arbiter on `Dwar.I`: `arbitrate`/`mode`/`dwellMs`/`switchCount`/`modeThrashing`/`modeStuck`/`modeHealth`/`modeTrace` + the `setClock`/`resetMode` test seams. |
| `src/mind/Antahkarana.java` | **Extended** — the reportable self-model: `isStateQuestion`, the pure `assembleReport`, `report()`, `setAtma`; a mull engages INTERNAL mode. |
| `src/ai/Lap.java` | `mind` thread-local seam → the LAP line shows `mind=mode=… ign=…`. |
| `src/tools/AskTool.java` | A live turn arbitrates to TASK + considers ignition + sets `Lap.mind`; self-state reflex moved upstream. |
| `src/core/VyomEngine.java` | The self-state reflex as a built-in in `runInner` (model-free, before planning). |
| `src/core/VyomCore.java` | `buddhi.antahkarana.setAtma(buddhi.atma)` — fold identity into the self-report. |
| `src/core/Main.java` | The dev CLI mirrors the self-state reflex (parity with the GUI path). |
| `src/test/Phase7Tests.java` | **New** — 69 deterministic checks (ignition + single-winner, the mode switch incl. hysteresis + thrash/stuck on a controllable clock, the self-report assembler, self/other separation). |
