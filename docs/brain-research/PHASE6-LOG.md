# Phase 6 — Learning hygiene + staged `Manthan` consolidation

**Roadmap:** docs/BRAIN-ROADMAP.md §C.4 (the five-stage sleep cycle), §D Phase 6 (goal / files / deps /
deliverables / acceptance / in-app verification), §E.1 (invariants), §E.4 (risks).
**Dossiers:** `21-sleep-memory.md` (§11 SOFTWARE-REPLICATION NOTES — "pair every strengthening with proportional
downscaling that SPARES the strongest; replay the tagged memories in a protected, interruptible state; fold
housekeeping into the same window"), `22-learning-plasticity.md` (§11 — "always pair plastic with homeostatic";
"multiplicative rescale preserves content — scale proportionally, don't clip or reset"), `08-hippocampus-mtl.md`
(replay → episodic→semantic handoff; dedupe on true identity), `16-temporal-semantic-memory.md` (§110/§117 —
graceful **specific → general** degradation; "low support → a more general concept, not a confident specific"),
`18-default-mode-network.md` (idle prospection), `00-synthesis.md` P6 ("pair every strengthening with homeostatic
downscaling / pruning or the system saturates and forgets") + P7 ("protected offline mode: replay → abstract →
prune → maintain → prospect").
**Depends on:** Phase 4 (`Sanchalan` RPE — PHASE4-LOG) and Phase 5 (`Bhaav` ACh learning-rate — PHASE5-LOG).
**Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`** (another session owns a change there).

> **Fix-pass correction — BRAIN-AUDIT #2 (RESOLVED) + the ACh-direction research row.** As first shipped, the whole
> five-stage cycle was gated by `dueForPass`, which returned false whenever the router was offline / had no cloud, under
> a LOCAL pin or QUICK effort (`BackgroundGate`), or when there was nothing for the cloud stage to churn. So the paired
> DOWNSCALE/MAINTAIN — the very thing this phase adds — **never ran** in those configurations while
> `Playbook.reinforce` / `PlanCache.reinforce` kept running: reinforce-only, the failure this phase claims to close.
> The tests called `runCycle()` directly, so the gate was never exercised. Fix: the cycle is scheduled by idle + sleep
> pressure ONLY (`Manthan.tick` → `dueForCycle`, BUSY via `BackgroundGate.allowedLocal`) — Part 21 §11 L108
> "scheduled by idle + 'sleep pressure'", L119 "**always** pairs selective strengthening with pruning", L129 "Never
> scheduling offline mode at all → the sleep-deprivation failure"; the MODEL-calling stages (ABSTRACT, PROSPECT) keep
> today's gate via `modelBlock()` and are traced `skipped (offline|no-cloud|local|quick|…)`. The Knowledge soft-cap
> trim now runs only after ABSTRACT merged the gist (Part 21 §11 L110). The cycle engages the arbiter's default mode
> (`Dwar.I.arbitrate(false,false)`; Part 18 §11 L99) and yields to a mid-cycle arbiter switch (Part 18 L109) as well as
> to `touch()`, and ABSTRACT yields between its blocking model calls.
> **ACh direction was inverted:** "higher ACh = more plasticity = deeper downscale" contradicts Part 02 §8 L163 "ACh
> sets the memory mode. High ACh means encode new input; low ACh means consolidate", §11 L208 "Don't run both at full
> strength at once", and Part 21 L30/L72 (consolidation is a low-ACh state). `Vismriti.factorFor/pullFor` now LIGHTEN
> the pass while ACh is raised by recent encoding and give the full pass at resting/low ACh (neutral parity kept);
> `Phase6Tests` pins the corrected direction. Proven by `Audit02ManthanTests` (the real idle scheduler, 40 turn+idle
> sessions offline / no-cloud / LOCAL / QUICK / fresh-user: 40/40 cycles, PlanCache score 5 not 40, Playbook 6 rows not
> 41, cloud stage 0 calls; a real Sanchalan surprise → ACh → a lighter downscale; QUICK idle → INTERNAL; mid-cycle
> yield; trim-after-abstract). **Follow-up — one renormalisation per waking period:** because the cycle now runs
> whenever idle, the PlanCache/Playbook downscale runs only when a user turn happened since the last one (SHY: strength
> "rises in waking and is globally, proportionally downscaled in sleep", Part 21 L10, ~18% "across sleep" L57), so a
> long idle renormalises once rather than compounding every 90 s (`a02_long_idle_renormalises_once_per_waking_period`:
> 100 idle cycles → 1 renormalisation). The rows below that say "higher ACh ⇒ deeper" and "yields when the arbiter reports user
> activity" are amended accordingly.

> The thesis of this phase: stop learning from running away. Every reinforce-only loop gets its paired
> SHY weakening (proportional, keep the strong), and `Manthan` becomes a real five-stage, interruptible sleep
> cycle instead of a single flat pass. The overriding risk the dossiers name — pruning that deletes value — is
> met head-on: downscaling is **homeostatic** (multiplicative, spares the proven-strong, protects the
> recently-used), so a store's SIZE/score curve flattens while nothing valuable is ever hard-deleted.

---

## What shipped

**`src/mind/Vismriti.java`** — the one shared homeostatic-downscaling policy (pure + static), so "the strong
survive, the weak fade" is defined in exactly one place and costs nothing:
```java
double  scale(double w, double factor);                 // multiplicative rescale — PRESERVES ranking (Part 22)
double  towardBaseline(double w, double baseline, pull); // synaptic scaling toward a set-point (Turrigiano)
boolean strong(double w, double max, double spareFrac);  // SHY: spare the large synapses (Part 21)
boolean faded(double w, double floor);                   // prunable when it carries no signal
double  factorFor(double base, double ach);              // ACh-gated (Phase 5); NEUTRAL 0.5 ⇒ base EXACTLY (parity)
double  pullFor(double base, double ach);                // ACh-gated pull; neutral ⇒ base exactly
```

**The three learning loops each gain a visible pruning counterpart** (no loop is reinforce-only):
| Loop | Reinforce (existing) | Paired weakening (new) |
|---|---|---|
| `PlanCache` | `reinforce(goal, plan)` (`wins++`) | `downscale(factor)` — proportionally shrinks win/loss counters so a plan's score can't saturate; SPARES the proven-strong, PROTECTS the recently-used (floored ≥1 win), FADES the weak+stale to zero and evicts them. Ranking preserved → `winners()` order unchanged. |
| `Playbook` | `reinforce(skill, error)` (confidence EMA) | `downscale(pull)` — pulls each skill's confidence back toward the neutral prior (un-rehearsed fades; re-use pushes it back), SPARES the high-confidence/well-sampled, PRUNES dead near-neutral rows so the table is bounded. |
| `Gyan`/`Knowledge` | `add(field, fact)` (add-only) | `downscale(field, softCap, keepFraction)` — once a field exceeds a SOFT cap (well below the hard FIFO ceiling) it is trimmed back toward it, dropping the oldest; the recent (freshest) are spared, and ABSTRACT has already merged the gist first. The field PLATEAUS at the soft cap. |

**`src/knowledge/Manthan.java`** — the single idle pass becomes the ordered, **interruptible** five-stage sleep
cycle (`runCycle()`), each stage yielding the instant the arbiter reports user activity:
```
Stage 1 REPLAY    — smriti.replayTagged() : revisit the Dhyaan-tagged episodes, salient-first
Stage 2 ABSTRACT  — consolidate() : distil Memory + churn Gyan raw→refined (now with a Vichar near-paraphrase
                    de-dup onto invariant concepts) + fold Bodh debates into Playbook + mature the soul
Stage 3 DOWNSCALE — the paired weakening for every loop (PlanCache + Playbook + Knowledge), ACh-gated
Stage 4 MAINTAIN  — smriti.maintain() : stale-horizon sweep / housekeeping
Stage 5 PROSPECT  — antahkarana.prospectOnce() : rehearse the last hard thing, seed Gyan
```

**`src/mind/Smriti.java`** — Dhyaan **salience tag** per episode (back-compatible 3rd column; legacy 2-col lines
load untagged), `replayTagged(n)` (prioritised, salient-first replay), `maintain()` (the MAINTAIN sweep).
**`src/mind/Antahkarana.java`** — `prospectOnce()` (on-demand single prospection for Stage 5).
**`src/knowledge/Knowledge.java`** — `downscale(...)` + the pure `thinSupport()` / `degradeDirective()` for the
specific→general degradation. **`src/tools/AskTool.java`** — appends the degradation directive only when support
is thin and nothing backs it (parity otherwise). **`src/core/VyomEngine.java`** — records episodes WITH their
Dhyaan tag. **`src/core/VyomCore.java`** — `setConsolidationOrgans(...)` wiring before the daemon starts.

---

## Each deliverable → research principle → how verified

| Deliverable (§D Phase 6) | Research anchor | How verified |
|---|---|---|
| **No reinforce-only loop** — each has a visible pruning counterpart | P6 / Part 22 §11 "always pair plastic with homeostatic"; Part 21 §11 SHY | `plancache_downscale_*` (3), `playbook_downscale_fades_unused_prunes_dead_spares_strong`, `knowledge_downscale_plateaus_a_field_at_the_soft_cap` — each paired prune proven in isolation. |
| **Homeostatic, proportional, spares the strong** — never a hard delete of value | Part 22 "multiplicative rescale preserves content"; Part 21 "spare the large synapses" | `vismriti_scale_is_proportional_and_preserves_ranking`, `vismriti_spares_the_strong_and_fades_the_weak`, `plancache_downscale_bounds_score_but_keeps_the_strong`, `plancache_recently_used_plan_is_protected_from_fading`, `…the proven-strong skill is spared`, `…the freshest fact is spared`. |
| **RPE-shaped, ACh-gated** (Phase 4/5 link) | Part 02 §8 L163 "ACh sets the memory mode … low ACh means consolidate"; Phase 4 RPE | Playbook skill confidence is already error-driven (Phase 4, unchanged); the DOWNSCALE magnitude is ACh-gated — `vismriti_factor_and_pull_are_ach_gated_with_neutral_parity` pins NEUTRAL ACh ⇒ the base factor/pull EXACTLY (parity); fix pass: raised ACh (encoding) ⇒ a LIGHTER pass, low ACh (consolidation) ⇒ the full/deeper pass (Part 02 §8 L163; Part 21 L30/L72). |
| **Episodic → semantic by replay; de-dup onto invariant concepts** | Part 8/21 replay handoff; Part 16 hub-and-spoke identity | REPLAY (`replayTagged`, salient-first) feeds ABSTRACT; `Manthan.semanticDedup` folds near-paraphrases via `Vichar` (degrades to exact-dedup offline). |
| **specific → general graceful degradation** under low support | Part 16 §110/§117 "low support → a more general concept, not a confident specific" | `knowledge_thin_support_degrades_specific_to_general` (pure decision + measured directive, rich/thin/none). |
| **Five-stage interruptible cycle** | §C.4; Part 21 "protected, interruptible offline mode"; Part 18 prospection | `manthan_runs_the_five_stages_in_order` (order pinned), `manthan_cycle_yields_the_instant_the_user_returns` (touch mid-cycle → ABORT, no completion). |
| **Bounded growth (plateau)** | P6 "or the system saturates"; §D acceptance #2 | `manthan_long_run_stores_plateau_not_grow_unbounded` — 200 reinforce+downscale passes: score settles at a low fixed point (≈5), not ~200, and the plan survives. |
| **Background-only, zero hot-path cost, degrade-to-today** | §E.1 invariants | The cycle runs only on the idle daemon; every organ is optional/null-safe (`consolidate()` is now null-safe on Memory/router too); neutral ACh and `pull==0`/`factor==1` reproduce today's behaviour (parity checks throughout). |

---

## Acceptance (§D Phase 6) — all met (in-path driver, real wired organs)

```
########  STAGED MANTHAN — one protected offline sleep cycle  ########
  cycle start
  replay: 3 episode(s) (2 Dhyaan-tagged)
  abstract: consolidated memory + refined knowledge (replayed 3)
  downscale: ach=0.50 factor=0.90 pull=0.20 plancache-pruned=0 playbook-pruned=0 knowledge-trimmed=0
  maintain: episodic-forgotten=0
  prospect: no inner life
  cycle done
########  INTERRUPTIBLE — the arbiter reports user activity mid-cycle (Mastak.touch)  ########
  cycle start
  replay: 3 episode(s) (2 Dhyaan-tagged)
  ABORT after replay (user active)
########  BOUNDED GROWTH — reinforce + downscale every pass → the score PLATEAUS  ########
  after pass   0: reinforce-only would be   1  ·  with paired downscale = 1
  after pass  10: reinforce-only would be  11  ·  with paired downscale = 5
  after pass  50: reinforce-only would be  51  ·  with paired downscale = 5
  after pass 199: reinforce-only would be 200  ·  with paired downscale = 5
########  GRACEFUL DEGRADATION — thin support → GENERAL, not a confident specific  ########
  RICH support ('how does photosynthesis work') → <none> (answer the specific)
  THIN support ('exact discharge rate of the Amazon') → GENERAL (stay general, don't fabricate a specific)
  NO support  ('qwerty zxcvb plugh') → <none> (no knowledge injected, nothing to over-commit to)
```

1. ✅ **No learning loop is reinforce-only** — PlanCache / Playbook / Knowledge each have a visible pruning
   counterpart (`downscale`), run by the DOWNSCALE stage.
2. ✅ **Stores stop growing unbounded** — the long-run plot flattens: a relentlessly reinforced plan's score
   settles at ≈5 (vs ~200 reinforce-only); a knowledge field plateaus at the soft cap; the skill table prunes dead rows.
3. ✅ **Under low support, answers degrade specific→general** — the directive fires on thin support, is empty on
   rich support and on no support (parity).
4. ✅ **The five stages run on idle and yield instantly on `touch()`** — the trace shows all five in order and an
   `ABORT` the moment the arbiter reports user activity.

---

## Suite + in-app proof

- **Suite:** baseline **1624 passed / 0 failed**; after Phase 6, **1674 passed / 0 failed** (50 new deterministic
  checks in `Phase6Tests`, **verify-first** — the homeostatic policy, each paired prune, the degradation decision
  and the five-stage/abort behaviour are pinned BEFORE the cycle is wired into the live daemon, §E.3). **No existing
  test was edited:** every new path is additive and null/parity-guarded, so the prior suite runs byte-identically
  (neutral ACh ⇒ base factors; `pull==0`/`factor==1` ⇒ no change; an unwired Manthan ⇒ today's single pass).
- **Bounded growth (§D #2):** proven by a 200-pass long run (plateau at a low fixed point, strong entries survive).
- **No value lost (§E.4):** downscaling is multiplicative (ranking preserved), spares the proven-strong, protects
  the recently-used, and only fades the weak **and** stale — pinned by `…survives downscaling`, `…never evicted`,
  `…recently-used is protected`, `…proven-strong skill is spared`, `…freshest fact is spared`.
- **Latency guardrail (§E.1):** the cycle runs ONLY on the idle daemon and adds ZERO hot-path cost; it aborts on
  the first `touch()`. The warm `hii` reflex path runs no cycle, so its ≈167 ms ftt / 416 ms done envelope is untouched.
- **In-app (`./run.sh`):** boots clean — `2. VyomEngine created` → `8. Boot fully complete`, POWERTRAIN doctor
  present, **zero exceptions / faults** in `app.log`. The new `setConsolidationOrgans` wiring and the staged cycle
  introduce no load-order or runtime fault.

---

## Note on research/roadmap alignment

**No contradiction found** between the dossiers and the roadmap — C.4's five stages map one-to-one onto Part 21/22's
"replay → abstract → downscale → maintain → prospect," and the SHY/homeostasis rules agree. Three shape nuances,
resolved and flagged inline:

1. **"Dhyaan-tagged episodes" (Stage 1).** The engine already Dhyaan-gates every Smriti write (only a turn clearing
   `Dhyaan.worthKeeping` is recorded), so everything in the timeline is already tagged; Phase 6 adds the salience
   as a persisted tag so replay can prioritise (salient-first), not to re-gate what is stored. Back-compatible.
2. **Downscale rounding (PlanCache).** Protected entries round (retain strength → a low plateau, not a collapse to
   1); unprotected entries floor (so they can actually reach zero and fade). Both are proportional (ranking preserved).
3. **The Knowledge "weight" (Stage 3).** Facts carry no per-fact usage weight, so recency is the available proxy for
   strength (consistent with Vismriti's episode horizon); the soft-cap trim runs AFTER ABSTRACT has merged the gist,
   so the durable content is preserved before any raw excess is dropped.

## Files touched

| File | Change |
|---|---|
| `src/mind/Vismriti.java` | **Extended** — the shared homeostatic policy: `scale`/`towardBaseline`/`strong`/`faded` + ACh-gated `factorFor`/`pullFor` (neutral-parity). |
| `src/knowledge/PlanCache.java` | `downscale(factor)` (+ test-seam `downscale(factor, now)`) — proportional, spare-strong, protect-recent, fade weak+stale. |
| `src/knowledge/Playbook.java` | `downscale(pull)` + `skillCount()` — homeostatic confidence pull toward prior; spare strong; prune dead rows. |
| `src/knowledge/Knowledge.java` | `downscale(field, softCap, keepFraction)`; `thinSupport`/`degradeDirective`/`GENERAL_DIRECTIVE` (specific→general). |
| `src/knowledge/Manthan.java` | **Staged** — `runCycle()` + five stage methods + `aborted()` abort seam + `setConsolidationOrgans`/`lastCycleTrace`/trace; `semanticDedup` (Vichar) in ABSTRACT; `consolidate()` made null-safe. |
| `src/mind/Smriti.java` | Dhyaan salience tag (back-compat persistence); `remember(what, salience)`; `replayTagged(n)`; `maintain()`; `taggedCount()`. |
| `src/mind/Antahkarana.java` | `prospectOnce()` — on-demand Stage-5 prospection. |
| `src/tools/AskTool.java` | appends the specific→general degradation directive under thin, unbacked support (parity otherwise). |
| `src/core/VyomEngine.java` | records episodes carrying their Dhyaan salience tag. |
| `src/core/VyomCore.java` | `setConsolidationOrgans(smriti, planCache, antahkarana, prerna)` before the daemon starts. |
| `src/test/Phase6Tests.java` | **New** — 50 deterministic checks (policy, each paired prune, degradation, the five-stage cycle, abort-on-touch, the bounded-growth plateau). |
