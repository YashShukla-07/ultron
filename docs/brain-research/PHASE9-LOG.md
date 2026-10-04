# Phase 9 — Quality: the engine + the online/cloud path (reliable cloud routing, completed)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 9 (goal / touched / deps / deliverables / acceptance / in-app
verification), §E.1 (the FIRST invariant — research-grounded, never invented — every deliverable traced to a
SPECIFIC dossier claim below), and the standing invariants: the suite stays green, the answer path keeps
working, **offline degradation preserved**, the latency envelope holds, boundaries + privacy unchanged.
**Dossiers (SOFTWARE-REPLICATION NOTES read before coding):** `11-cingulate-acc.md` §11 — whose header is
literally *"blueprint for `Nirnay`, `Samiksha`, `Bodh` and **Powertrain routing**"* — and `06-basal-ganglia.md`
§11, with `12-prefrontal-cortex.md` §11 and `03-brainstem-ras.md` §11 for the selection + hysteresis rules.
**Depends on:** Phases 0–8 complete — the brain is built (0–7) and tuned (8), so engine QUALITY can be judged
and hardened in isolation; the health watchdog (`Prahari`), the goal-aware order (`CloudPicker`) and the LAP
(Phase 7) all already exist to build on.
**Branch:** developed on `claude/relaxed-noether-uslgxd`, based on `feat/f1-powertrain` (which carries Phases
0–8). **Did NOT touch `src/ui/VyomUI.java`** (another session owns a change there).

> The thesis of this phase: **make the cloud path RELIABLE, not just fast.** The one lever wiring can't move is
> raw answer quality on a hard turn (that needs a better model / hardware / a solid cloud — see the roadmap's
> honest ceiling). The lever Phase 9 CAN move is routing: **route TO the best available brain, route AROUND a
> degraded/failing one, and never let a dead cloud be a SILENT fall-through to the slow local tier.** Before
> this, the router's only health signal was the binary `ModelHealth.usable` (DOWN or not), so a slow/degraded
> cloud read exactly like a fast healthy one and was raced flat; when every cloud was degraded the race just
> stalled and fell through to local with nothing logged — the exact anti-pattern the research names.

> **Cloud-session honesty.** This pass was done in a cloud session that can compile + run the full suite but
> **cannot run the live app** (no `./run.sh` / GUI / Ollama / cloud keys). So the live answer-QUALITY bar on a
> labelled hard-question set, and the per-turn LAP `route=` token read from a running Vyom, could not be
> exercised. Instead the routing DECISION that quality rests on is proven **deterministically**: the pure core
> (`CloudRoute`) + the health grade (`ModelHealth.Grade` / `Prahari.grade`) are unit-tested off the network,
> and `Phase9Telemetry` captures the FLAT (pre-Phase-9) vs HEALTH-TIERED race list side by side over a labelled
> hard-question set under a simulated cloud outage. The remaining acceptance that genuinely needs a running
> engine (measurably better answers; the live LAP reroute; latency within budget) is deferred to the **Mac
> checklist** at the foot of this log.

---

## How to reproduce the evidence

```bash
# build (cloud: throwaway com.apple.eawt stub on the classpath + DROP the two macOS --add-exports; see the
# build note at the foot of this log. On the Mac, use the roadmap's command verbatim — the stub is not needed.)
export FXMP="$(ls lib/fx/javafx-base-*.jar):$(ls lib/fx/javafx-graphics-*.jar):$(ls lib/fx/javafx-controls-*.jar):$(ls lib/fx/javafx-media-*.jar):$(ls lib/fx/javafx-web-*.jar):$(ls lib/fx/javafx-swing-*.jar)"
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
  --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED \
  -cp "build/classes:lib/*:lib/jcef/*" -d build/classes $(find src -name '*.java')
java -cp "build/classes:lib/*:lib/jcef/*" TestRunner          # the suite + the 38 Phase-9 guard checks
java -cp "build/classes:lib/*:lib/jcef/*" Phase9Telemetry     # the deterministic FLAT-vs-TIERED routing capture
```

`Phase9Telemetry` is a `main` (not a `*Tests.java`), so `TestRunner` never auto-runs it; it is pure + read-only
(no store, no network). `Phase9Tests.java` holds the 38 registered guard checks that pin every claim below.

---

## The deliverables — each traced to a SPECIFIC dossier claim (§E.1)

Every change is bounded + reversible: the one tuning knob is `VYOM_ROUTE_HEALTH_TIERS` (default `1` = the shipped
Phase-9 behaviour; `=0` restores the pre-Phase-9 flat routing even with a watchdog present). Unset/blank ⇒ the
default, so a bad override degrades to shipped behaviour rather than breaking the hot path.

### 1. A richer routing grade — `ModelHealth.Grade` + `ModelHealth.grade()` (default) + `Prahari.grade()`

- **Deliverable.** `usable()` is binary (DOWN or not), so the router could not PREFER a healthy brain over a
  merely slow one. A 4-way grade `UP < UNKNOWN < DEGRADED < DOWN` (ordinal = routing priority) lets it. The
  **default** `grade()` derives from `usable()` (usable ⇒ UNKNOWN, else DOWN) so every existing watchdog keeps
  working and an **absent watchdog degrades the whole path to today's flat behaviour**; `Prahari` **overrides**
  it, mapping its own tri-state (UP/DEGRADED/DOWN) straight through. UNKNOWN (never-observed) ranks optimistically
  just after UP — Prahari's safe-start contract.
- **Research.** `06-basal-ganglia.md` §11: *"Arbitrate cached vs deliberate **by reliability** (Daw 2005). **Use
  the cache only while it has recently been right in this context.**"* The grade is that reliability signal; its
  DEGRADED/DOWN hysteresis is the *"accumulate evidence that the current approach is failing"* of
  `11-cingulate-acc.md` §11 (Hayden 2011).
- **Verified.** `Phase9Tests.default_grade_derives_from_usable` (a binary watchdog never fabricates UP/DEGRADED,
  still routes around its DOWN model) + `Phase9Tests.prahari_grade_maps_tristate_health` (a fast success → UP; a
  30 s success → DEGRADED but still usable; 3 real fails → DOWN and not usable — grade/usable consistent; two
  fails is **not** yet DOWN = the anti-flap `FAIL_THRESHOLD`).

### 2. Health-aware, goal-aware selection — the pure core `CloudRoute` (NEW) + `AiRouter.resolveCands`

- **Deliverable.** `CloudRoute.tier(order, grade)` stable-partitions the goal-ranked order (from `CloudPicker`)
  into UP, then UNKNOWN, then DEGRADED, then DOWN, **preserving goal rank WITHIN each tier** — quality and
  reliability composed, not one overriding the other. `AiRouter.resolveCands` now tiers the order, selects the
  available non-DOWN models (capped at `RACE_LIMIT`), and only if that leaves NOTHING does a last-resort pass
  include DOWN — so the router **never blocks** (the safe-default contract). The same tiering is applied to the
  SEQUENTIAL paths (`askClouds` / `askCloudsStream`) via `AiRouter.tiered(...)`, so a **planner** call and
  **Bodh**'s debate seats route around a slow/failing provider too (the "Bodh debate quality" touch-point).
- **Research.** `11-cingulate-acc.md` §11: *"Abandon [the current approach] at a threshold that rises with
  switching cost ... **This replaces fixed retry counts.**"* — the DOWN/DEGRADED grade IS the accumulated
  evidence, tiering is the abandon-by-threshold. `06-basal-ganglia.md` §11: *"Selection should **release one and
  inhibit the rest**."* `12-prefrontal-cortex.md` §11: *"Selection among competitors (left IFG) — run an
  **explicit selection step**. Don't concatenate everything"* and *"Value in a common currency — score candidate
  actions on **one comparable scale**."*
- **Verified.** `Phase9Tests.tier_prefers_healthy_then_degrades_then_dead` (a worst-first goal order
  `[dead,slow,fast,fresh]` → `[fast,fresh,slow,dead]`; a degraded model is **de-ranked, not dropped**; goal order
  preserved within a tier) + `Phase9Telemetry` (on a labelled HARD set with `groq` DOWN + `or-deepseek` DEGRADED,
  the healthy-lead count goes **3/4 → 4/4**; same candidate SET, better ORDER).

### 3. No silent failure — explicit classification (`CloudRoute.Cloud`) + LAP visibility (`Lap.route` seam)

- **Deliverable.** `CloudRoute.classify(gradesOfSelected)` labels the cloud path **HEALTHY** (a trustworthy brain
  is racing), **DEGRADED** (the only brains left are slow — answered, but logged), or **DOWN** (nothing
  selectable / all dead — the one case where the local fall-through MUST be reported). `AiRouter.recordRoute`
  computes it on every cloud routing, exposes it as `AiRouter.lastRouteReason()`, and rides it onto the per-turn
  LAP line via a new `Lap.route` thread-local seam (exactly like the Phase-1/3/5/7 trace seams), so a degraded or
  dead path is **visible in LAP** — `route=cloud=DEGRADED all-slow …` / `route=cloud=DOWN 3 keyed/0 usable ->
  local`. The token is omitted only when NO cloud is keyed at all (a benign local-by-config box → LAP unchanged).
- **Research.** `11-cingulate-acc.md` §11 "Common mistakes when simplifying" **#2**: *"**Checking nothing. No
  conflict/error monitor → silent failures.**"* — the anti-pattern Phase 9 exists to kill. And the two-stage
  error rule: *"Pe-like: **deliberate acknowledgement, a report**"* — the dead-cloud case is acknowledged, not
  swallowed.
- **Verified.** `Phase9Tests.classify_is_explicit_never_silent` (UP/UNKNOWN → HEALTHY; only-DEGRADED → DEGRADED;
  empty/all-DOWN → DOWN; reason strings distinguish a real outage `"N keyed/0 usable -> local"` from a benign
  `"no-cloud-keyed -> local"`) + `Phase9Tests.router_records_route_and_falls_back_cleanly` (a cloudless router
  RECORDS the no-cloud decision and still returns `""`; a LOCAL pin short-circuits before routing and leaves the
  decision untouched — no false alarm) + `Phase9Tests.lap_shows_route_token_consumed_once` (the LAP line carries
  `route=…`, consumed ONCE so a later same-thread turn doesn't re-emit it).

---

## No-regression — the suite stays green

- **Baseline (this cloud checkout, pre-Phase-9):** `1762 passed, 1 failed`. The one failure —
  `train: real in-boundary pipeline + enough rows -> clear to run` (`SecurityTests`) — is the SAME
  **environment-only** failure the Phase-8 log documents: `models/train/data/train.jsonl` is not committed / not
  in the cloud checkout, so `TrainTool.preflight` blocks and the check (which expects "clear to run") fails. On
  the Mac, where the data exists, it is green. **Unrelated to Phase 9; it predates this pass.**
- **After Phase 9:** `1800 passed, 1 failed` — the same single environment-only failure, **+38 new Phase-9 guard
  checks, zero new failures.**
- **Parity is proven, not asserted.** With no watchdog (`health == null`, the offline / un-instrumented case)
  the grade is uniformly UNKNOWN, `CloudRoute.tier` returns its input **by identity**, the DOWN-skip is a no-op,
  and `resolveCands` reduces EXACTLY to the pre-Phase-9 selection (goal order, available models, capped). Pinned
  by `Phase9Tests.tier_parity_when_no_health_signal` (null grade / all-UNKNOWN / grade→null all return the
  identity list) and demonstrated end-to-end by the `Phase9Telemetry` parity block (NEW race list == OLD race
  list on every hard turn when every grade is UNKNOWN). This is why the whole existing suite stays green: nothing
  in the unit tests sets a `ModelHealth` on the router, so every router path is byte-identical to before.
- **Offline degradation preserved + latency:** the tiering reads are pure in-memory enum comparisons (no new
  hot-path I/O); an absent/erroring watchdog degrades to today's flat race; the LOCAL pin still short-circuits
  before any routing; `online()` probing is unchanged.
- **Boundaries + privacy unchanged:** no new autonomy, no outward action, no new data published; `lastRouteReason`
  logs only a model NAME + a health tier, never prompt/answer content.

---

## Deferred — the Mac in-app checklist (what a cloud session could not verify)

Run these on the Mac with `./run.sh` (GUI + cloud keys + Ollama up). Each maps to a Phase-9 acceptance clause the
cloud could not exercise. The `tail -f` targets `~/vyom-workspace/app.log` (or wherever `run.sh` tees stdout).

- [ ] **Measurably better answers on a labelled hard set (acceptance #1).** Run the hard probes
      (`docs/brain-research/phase3-probe-set.md` + the HARD turns in `regression-turns.md`) and compare answers to
      a pre-Phase-9 run. With a healthy cloud the ANSWERS should be at least as good (same candidate set) and the
      LAP should show the race led by a strong reasoner, not a degraded one. (The honest ceiling: offline on
      16 GB the local model caps quality — this check is about the cloud path being reliable, not about beating
      the model's own ceiling.)
- [ ] **A degraded cloud is detected + routed around, visible in LAP (acceptance #2).** With `Prahari` running,
      induce a partial outage — block one provider's host, or revoke/clear one key so its real calls fail — ask a
      hard question, and confirm: (a) the watchdog logs `prahari: <model> UP -> DEGRADED` / `-> DOWN`; (b) the LAP
      line shows `route=cloud=HEALTHY racing=…` led by a DIFFERENT, healthy model (routed around the degraded
      one); (c) the answer still lands within the latency budget — NOT a silent 75 s local stall.
- [ ] **No silent all-DEGRADED fall-through (acceptance #2, the core fix).** Degrade/kill EVERY keyed cloud
      (airplane-mode the providers or clear all keys) and ask a hard question. Confirm the LAP shows
      `route=cloud=DOWN … -> local` (the fall-through is REPORTED), the local tier then answers, and `app.log`
      names the real faults (`Fault.note("cloud:…")`) — the degraded path is detected, not swallowed.
- [ ] **Latency within budget + warm-`hii` unchanged (latency invariant).** Re-run the warm-`hii` fast path and a
      few NORMAL turns; confirm `LAP … done=…ms` is flat vs a pre-Phase-9 run (the tiering is in-memory, so it
      must not move the envelope).
- [ ] **Reversibility.** `export VYOM_ROUTE_HEALTH_TIERS=0` and repeat the degraded-cloud test; confirm routing
      falls back to the pre-Phase-9 flat behaviour (DOWN still excluded via `usable`, but no UP-over-DEGRADED
      preference) and the `route=` token reflects it. Unset to restore the shipped Phase-9 behaviour.
- [ ] **Bodh debate seats route around a degraded model.** On a HARD turn that triggers `paramBodh`, with one
      debate-seat model DEGRADED, confirm (via `app.log`) the seat is filled by the next healthy model in its
      order rather than stalling on the slow one — the sequential `askClouds`/`askCloudsStream` tiering.

---

### Build note (cloud vs Mac)

Identical to the Phase-8 log's note. The macOS fullscreen calls in `VyomUI.java` use `com.apple.eawt`, a package
present only in the Mac JDK's `java.desktop`. On the Mac the roadmap's build command (with
`--add-exports java.desktop/com.apple.eawt…`) is correct and unchanged. In this **Linux cloud** session that
package is absent, so this pass compiled against a tiny build-only `com.apple.eawt` stub (5 no-op classes
mirroring the API surface `VyomUI` references — `Application`, `FullScreenUtilities`, `FullScreenListener`,
`FullScreenAdapter`, `event.FullScreenEvent`) placed on the classpath, and **dropped the two `--add-exports`
flags** (they would bind the package to the `java.desktop` module and hide the classpath stub). The stub is
**not committed** — it is a throwaway cloud build aid; `VyomUI.java` itself was **not touched**, and nothing in
`src/` depends on the stub at runtime on the Mac.

**The file is `docs/brain-research/PHASE9-LOG.md`.**
