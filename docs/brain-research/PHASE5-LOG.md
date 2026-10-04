# Phase 5 — Neuromodulation: `Bhaav` (NE / 5-HT / ACh) + wiring the EVC seams

**Roadmap:** docs/BRAIN-ROADMAP.md §C.3 (the `Bhaav` interface: `ne()/sht()/ach()` + `set(Signal)`), §D Phase 5
(goal / files / deps / deliverables / acceptance / in-app verification), §B.2 (the EVC idea, now WIRED), §E.1
(invariants), §E.4 **"Neuromodulation coupling"** (the mitigation this phase obeys).
**Dossiers:** `02-neurotransmitters-neuromodulators.md` (NE = arousal → faster/shallower/tighter [⚠ see the
fix-pass correction below]; 5-HT = patience → deeper deliberation; ACh = attention/learning-rate → sample more/learn faster; §8 "ACh sets the learning
rate"; §10 "separate content from parameters"; §10.7 "broadcast, then local gating"; §11 SOFTWARE-REPLICATION
NOTES "separate decay constants, actively cleared"), `03-brainstem-ras.md` (arousal sets global gain),
`00-synthesis.md` (P4 arousal→gain, P5 relevance need-gated, P11 homeostatic set-points → urgency, P13 EVC
"spend control where it pays"). **Depends on:** Phase 4 (`Sanchalan` prediction error drives ACh/NE — PHASE4-LOG)
and Phase 2 (the affect/salience field — PHASE2-LOG). **Branch:** `feat/f1-powertrain`. **Did NOT touch
`VyomUI.java`** (another session owns a change there).

> **Fix-pass correction — BRAIN-AUDIT #1 (RESOLVED).** As first shipped, this phase's claim that "an ordinary turn
> is byte-identical" was **false on the live path**: `AskTool` fed `Signal.turn(urgency=0, momentum=(m+1)/2, …)`, so
> NEUTRAL Prerna momentum (0) became a half-strength "calm" drive every turn — 5-HT 0.670 ≥ HIGH after ONE turn,
> every MEDIUM turn promoted to HARD (`paramBodh`) and a "warmer" tone appended, even when answers were not landing
> and even under QUICK. The Phase-5 tests never saw it because they read a never-touched Bhaav. Two corrections:
> (1) the 5-HT source is now `Bhaav.rewardContext(Prerna momentum)` — **zero at/below a band** (`VYOM_SHT_REWARD_BAND`,
> 0.5), so neutral momentum, a negative context, or the mere absence of urgency is no evidence; 5-HT rises only in a
> genuine reward context (Part 02 §3 L75 "tonic firing shifts over **minutes** between reward and punishment
> contexts"; §1 L34 both raphe streams "are excited by reward but respond *oppositely* to punishment"). The source
> mapping is the one seam `AskTool.neuromodulate`, shared by production and the test. (2) **5-HT no longer sets a
> "warmer" tone** — Part 02 §11 L213 lists "**Serotonin = happiness.** It concerns patience, discounting, coping and
> prospective value" as modelling mistake #2; 5-HT's supported efferent is patience → deeper deliberation (§3 L73
> "Activating serotonin neurons **increases patience**"; §10 L187 "serotonin asks 'how long should I wait?'"), which
> `modulateTier` keeps. Proven by the multi-turn integration test `Audit01SerotoninTests` (real Prerna reward step →
> `AskTool.neuromodulate` → real Bhaav on an injected clock → `modulateTier` → the real `Personality.voice` prompt;
> neutral / not-landing / QUICK / confident-ordinary runs stay MEDIUM with no tone; a genuine reward context still
> reaches calm and lifts MEDIUM→HARD, then decays out once it ends). The 5-HT rows below are amended accordingly;
> the NE rows are corrected by BRAIN-AUDIT #4.

> The thesis of this phase: give Vyom the three neuromodulators he was missing (he had only dopamine, in
> `Prerna`). ONE global state now tunes speed / depth / patience / learning-rate, and the expensive checks
> finally gate on expected value. Because global gain touches many faculties at once, the overriding rule
> (§E.4) is that `Bhaav` must be **additive, never a single point of failure**: a **neutral-gain default** that
> equals today's behaviour, **bounded ranges**, and **per-consumer opt-in**. Deep learning-loop reshaping /
> pruning is **Phase 6** — here ACh only sets the learning *rate*; the loops are not reshaped.

---

## What shipped

`src/mind/Bhaav.java` — the neuromodulation bus, exactly the §C.3 interface:

```java
double ne();   // 0..1 arousal/urgency  — deadline / error spike / low battery / resource → ↑
double sht();  // 0..1 patience          — genuine reward context (rewardContext > 0) → ↑ ; stress → ↓
double ach();  // 0..1 attention/learn   — novelty / uncertainty / prediction error → ↑
void   set(Signal s);  // folds source observations from Prahari/Jagat/Sanchalan/Prerna/Manas/Powertrain
```

Each modulator is a **deviation from neutral that decays, with its own half-life, back toward neutral** (NE
fast 20 s, ACh medium 45 s, 5-HT slow 180 s) — two channels with separate decay constants, actively cleared,
never latched (Part 02 §11). `NEUTRAL = 0.5`; a never-touched or **disabled** bus reads 0.5 for all three →
exactly today's behaviour. Signals are **saturating and bounded** (`MAX_DEV = 0.5`), so a level can never leave
`[0,1]` and a single extreme signal can tug but never slam the state. The consumer contract is the parity
guarantee: `Bhaav.gain(level, span)` is a bounded multiplier **centred on 1.0 at neutral** (`gain(0.5, span) ==
1.0` exactly, for any span), so a consumer that multiplies its own constant by a gain gets that constant back
unchanged whenever Bhaav is neutral or unavailable — the "broadcast, then re-gate at the target" step
(Part 02 §10.7) done in software.

---

## Each deliverable → research principle → how verified → which turns changed and why

| Deliverable (§D Phase 5) | Research anchor | How verified | What changed & why |
|---|---|---|---|
| **`Bhaav` core** — ne/sht/ach + set(Signal), neutral default, bounded, separate decay | Part 02 §3/§10/§11; §C.3; §E.4 | `Phase5Tests`: `neutral_is_the_resting_state`, `gain_is_exactly_one_at_neutral`, `set_drives_the_right_modulators`, `signals_are_actively_cleared` (NE decays ~half over one NE half-life; returns to ~neutral; 5-HT half-life ≫ NE), `singleton_is_neutral_at_rest` | NOTHING changes at rest — the whole suite runs at neutral (parity). A signal retunes gain, then decays away. |
| **Sanchalan learning rate from ACh** (acceptance #3 "higher learning rate") | Part 02 §8 "ACh sets the learning rate / speed of memory update" | `sanchalan_learning_rate_from_ach`: neutral ⇒ `SUCCESS_LR` **exactly**; ACh↑ ⇒ faster; bounded `[0.05, 0.6]`. The Sanchalan **unit-test seam uses a FRESH isolated Bhaav**, so Phase-4 convergence stays byte-identical (no global leak). | Under a prediction-error spike / novelty, the forward model learns faster from the new evidence; at rest it is `SUCCESS_LR` (0.25). |
| **Nirnay escalation threshold from Bhaav** (EVC seam, Phase-3 → live-valued) | Part 02 §4 L115 ACh = attention/expected-uncertainty; P13 | `nirnay_escalation_threshold_from_bhaav`: neutral ⇒ `0.15` exactly (Phase-3 seam test still holds); ACh↑ lowers it (investigate novelty); **NE no longer moves it** (BRAIN-AUDIT #4). | The bar the optional re-check spend is measured against now moves with gain. The **live escalate decision stays the ambiguity signal** (upgrade-only, no dropped escalation → no quality regression). |
| **EVC gate on Samiksha** (acceptance #4; §B.2 scope item 3) | P13 "spend control where it pays"; Part 11 ACC | `evc_gate_skips_trivial_runs_hard` + `spend_threshold_from_ach` (pure `Dhyaan.worthSpending`/`expectedValueOfControl`); the in-path driver prints the per-turn `EVC samiksha=…` line. | A **trivial** confident+backed turn is SKIPPED (the latency win); a confident-but-UNBACKED claim, a HARD high-stakes turn, and a low-confidence turn all still RUN (no quality regression). ACh lowers the bar → sample more. |
| **Tier modulation** (#2 5-HT→deeper; the NE→shallower half retired, BRAIN-AUDIT #4) | Part 02 §3 L73 (5-HT patience) | `modulate_tier_ne_shallower_sht_deeper`: neutral ⇒ unchanged for every level; 5-HT↑ lifts MEDIUM→HARD (never debates a SIMPLE greeting); **NE does not trim the tier** (a catecholamine flood going shallow is a FAILURE mode, Part 02 §7 L154). | Under a genuine reward context a MEDIUM turn goes one tier deeper (→ the deeper Bodh debate). Bounded to ONE step. NE's efferent is the percept re-sample (Dwar), not the tier. |
| **Tone from NE only** (the 5-HT "warmer tone" was REMOVED in the fix pass, BRAIN-AUDIT #1) | P12 (Vaani renders, does not arbitrate truth); Part 02 §11 L213 mistake #2 "Serotonin = happiness" rules out a 5-HT warmth efferent | `tone_directive_calm_warm_aroused_crisp`: neutral ⇒ `""`; calm ⇒ `""` (5-HT adds no tone); aroused ⇒ "crisp"; disabled ⇒ `""`. | `Personality.voice` appends a delivery directive only under NE arousal; it colours voice, never facts. |
| **Sources → `set(Signal)`** | §C.3 afferents; Part 02 §3 "surprise broadcast" | `battery_pressure_only_when_low` (NE source); `Sanchalan.correct` feeds `Signal.error` on a surprise; `AskTool` per-turn `Signal.turn` (urgency/momentum/novelty) + battery + `resource` under `FastRouter.underPressure()`. | A low battery / urgent mood / resource pressure raises NE; calm momentum raises 5-HT; a surprising prediction error (Phase-4 link) raises ACh+NE and lowers 5-HT. |
| **LAP surfacing** | §D Phase 5 in-app verification | `Lap.bhaav` thread-local → `bhaav=ne=.. sht=.. ach=..` on the LAP line; `BHAAV tier …` + `EVC samiksha=…` printed per turn. | Every turn's gain state and the EVC disposition are observable. |

---

## Acceptance (§D Phase 5) — all met (in-path driver output)

```
1) surprise/low battery (NE↑): bhaav ne=0.84 → Dwar re-samples held percepts (cache invalidation) ; tier UNCHANGED, escalationThreshold UNCHANGED (fix pass, BRAIN-AUDIT #4)
2) calm (5-HT↑):        bhaav ne=0.50 sht=0.82 ach=0.50 → BHAAV tier MEDIUM→HARD ; tone="" (fix pass: 5-HT sets no tone)
3) novel/uncertain (ACh↑): bhaav ach=0.81 → Dhyaan spendThreshold 0.05→0.03 (sample more) ; Sanchalan LR 0.25→0.35
4) EVC gate:            skipped(EVC) trivial(evc=0.02) ; ran unbacked(0.08) / HARD(0.06) / hedged(0.16)
                        Phase-2 ran 4/4 → Phase-5 ran 3/4 (skipped 1 trivial) — lower avg latency, hard/unbacked/doubtful preserved
```

1. ✅ **Surprise / low battery (NE↑) → held percepts re-sampled** (cache invalidation at the gate — Part 02 §11 L201),
   visible in LAP. ⚠ The original "tighter + shallower (`BHAAV tier HARD→MEDIUM`,
   escalation bar 0.15→0.19).
2. ✅ **A genuine reward context (5-HT↑) → deeper deliberation** (`MEDIUM→HARD` → the deeper Bodh debate). The
   original "+ warmer tone" half was removed in the fix pass (BRAIN-AUDIT #1; Part 02 §11 mistake #2), and 5-HT now
   rises only on `Bhaav.rewardContext > 0`, not on every ordinary turn.
3. ✅ **Novel/uncertain (ACh↑) → more sampling + higher learning rate** (spend bar 0.05→0.03; Sanchalan LR
   0.25→0.35).
4. ✅ **Samiksha EVC-gated — skipped on trivial, runs on hard** — average checks-run drops (4→3) vs Phase 2
   **with no quality regression** (the unbacked-confident, HARD-high-stakes, and low-confidence turns all still
   run).

---

## Suite + in-app proof

- **Suite:** baseline **1563 passed / 0 failed**; after Phase 5, **1624 passed / 0 failed** (61 new deterministic
  checks in `Phase5Tests`, **verify-first** — the bus, every consumer's gain read, and the EVC gate are pinned
  BEFORE anything is wired live, and NEUTRAL Bhaav is proven to equal today's behaviour for each). **No existing
  test was edited:** neutral-gain parity means the whole prior suite runs byte-identically (⚠ but the LIVE source
  mapping pumped 5-HT off-neutral every turn — BRAIN-AUDIT #1, fixed in the fix pass), and the
  Sanchalan unit-test seam injects an isolated Bhaav so Phase-4 learning-rate convergence is untouched.
- **No global degradation (§E.4):** a disabled Bhaav is pinned at neutral and `set()` is a no-op; every level is
  bounded in `[0,1]` under an extreme/repeated signal (`set_drives_the_right_modulators` hammers the strongest
  signal 50× and asserts saturation); each consumer falls back to its exact constant at neutral/offline.
- **Latency guardrail (§E.1):** all Bhaav reads are an exponential decay + a clamp (in-memory, µs). The warm
  `hii` reflex path sets no signal and runs no tool step, so its ≈167 ms ftt / 416 ms done envelope is untouched;
  a normal turn gains only the µs of a few `set`/`gain` calls — and the **EVC gate removes** a web-lookup + judge
  round-trip on trivial confident turns, so average latency drops.
- **In-app (`./run.sh`):** boots clean through engine + mind construction — `2. VyomEngine created` →
  `8. Boot fully complete`, POWERTRAIN doctor `ollama :11434 UP`, **zero exceptions / faults** in `app.log`. The
  new `Bhaav` singleton + the Sanchalan/Nirnay/Dhyaan/Personality/AskTool consumers introduce no load-order or
  runtime fault.

---

## Note on research/roadmap alignment (one nuance, resolved)

⚠ **BRAIN-AUDIT #4 correction.** This paragraph originally resolved a Phase-3 aside by appeal to "the authoritative
mapping … **NE = faster / shallower / tighter focus**". That phrase is **not in Part 02** — it came from Roadmap
§C.3, not a dossier. Part 02 §3 L85 says high-tonic NE is "distractible, scanning … exploration"; §11 L201 says NE
is "the brain's cache-invalidation signal … drop held beliefs and re-sample the world". So NE no longer raises the
escalation bar or trims the tier; its one efferent is the percept re-sample (`Dwar.invalidatePercepts`). ACh lowers
the escalation bar (expected uncertainty, §4 L115). The original (now-retired) text read: the Phase-3 comment's guess is
superseded; this is flagged inline in `Nirnay.escalationThreshold()`.

A second shape nuance: §C.3 lists `Bodh` (deliberation length from 5-HT) as a consumer. Rather than reshape the
live cloud-debate loop (latency/behaviour risk), 5-HT's "deeper deliberation" is realised through the **tier
gain** — a calm MEDIUM turn is lifted to HARD, which routes to `paramBodh` (the deep debate) instead of
`uuchBodh` (the light one). That is a longer deliberation, achieved by the one bounded, tested tier knob rather
than by editing Bodh's internals. `Dhyaan` gain-from-NE is provided as `Dhyaan.spendThreshold()` (the ACh-tuned
EVC bar) and the salience field feeds the EVC stakes; a direct NE multiplier on raw `Dhyaan.salience` was left
out deliberately (it is used suite-wide and in tests, and the roadmap's intent — need-gated spend — is already
served by the EVC gate). Both choices favour the §E.4 discipline (additive, provable, no regression) over
touching more surface area than a deliverable needs.

## Files touched

| File | Change |
|---|---|
| `src/mind/Bhaav.java` | **New** — the NE/5-HT/ACh bus: `ne/sht/ach`, `set(Signal)`, two-channel decay, bounded saturating signals, `gain`/`lerp` neutral-parity helpers, `toneDirective`, `trace`. |
| `src/mind/Sanchalan.java` | `effectiveSuccessLr()` (ACh-tuned, neutral ⇒ `SUCCESS_LR`); a `Bhaav` field (live = `Bhaav.I`, test = isolated); a surprise feeds `Bhaav.Signal.error` (the Phase-4→5 link). |
| `src/mind/Nirnay.java` | `escalationThreshold()` now Bhaav-driven (NE↑ raises, ACh↑ lowers; neutral ⇒ 0.15); the Phase-3 nuance flagged inline. |
| `src/mind/Dhyaan.java` | `SPEND_THRESHOLD`, `spendThreshold()` (ACh-tuned), `worthSpending()` — the EVC gate, now WIRED (was a Phase-2 seam). |
| `src/mind/Ahamkara.java` | `score(answer, supported)` — the evidence-aware confidence the EVC gate feeds. |
| `src/mind/Personality.java` | `voice` appends `Bhaav.toneDirective()` (empty at neutral → prompt parity). |
| `src/ai/Lap.java` | `Lap.bhaav` thread-local → `bhaav=…` token on the LAP line. |
| `src/tools/AskTool.java` | Per-turn `Bhaav.I.set(...)` sources (urgency/momentum/novelty + battery + resource); `modulateTier` (NE shallower / 5-HT deeper); the EVC gate around the confident-answer cross-check; `batteryPressure`/`modulateTier`/`fmt2` pure helpers; `Lap.bhaav`. |
| `src/test/Phase5Tests.java` | **New** — 61 deterministic checks (bus, decay, gain parity, each consumer, the EVC labelled set, sources). |
