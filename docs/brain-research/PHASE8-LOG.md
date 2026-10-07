# Phase 8 — Tuning: fast output + better understanding + hungry to learn (calibration, completed)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 8 (goal / touched-dials / deps / deliverables / acceptance /
in-app verification), §E.1 (invariants — the suite stays green, the answer path keeps working, offline
degradation preserved, the latency envelope holds, boundaries + privacy unchanged), §E.4 (the cross-cutting
risks this phase is judged against — **over-gating / false silence**, **neuromodulation coupling**).
**Dossiers:** `02-neurotransmitters-neuromodulators.md` (§3 NE — ⚠ cited as "faster, shallower, tighter focus", a phrase NOT in the dossier; retired by BRAIN-AUDIT #4, dial 2 below / ACh =
"cue detection, sample more, learn faster" / §8 "ACh sets the learning rate / speed of memory update" / §10.7
"broadcast, then re-gate at the target"), `15-parietal-attention.md` (the one priority map — "relevance gates
salience; a salient-but-irrelevant item is actively suppressed"), `19-brain-networks-switching.md` (§11 the
instrumented failure modes), `16-temporal-semantic-memory.md` / `08-hippocampus-mtl.md` (recall by meaning /
episodic grounding), `20-reward-system.md` + `06-basal-ganglia.md` (RPE → drive; select-one-inhibit-rest),
`00-synthesis.md` **P5** (one priority field), **Part 02 §10** principle 1 (separate content from parameters — corrected by BRAIN-AUDIT R7 from a mislabelled
"P11", which is embodied value / homeostatic set-points), **P13** ("spend
control where it pays").
**Depends on:** Phases 0–7 complete — every dial this phase turns, and the telemetry to tune it against, was
built there: the gate (`Dwar`, P1), the firing/priority field (`Dhyaan`, P2), triage (P3), the `Sanchalan`
forward-model (P4), `Bhaav` neuromodulation (P5), staged `Manthan` + the stores' plateau (P6), integration +
LAP/faculty-trace (P7).
**Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`** (another session owns a change there).

> The thesis of this phase: **calibration, not architecture.** Turn the dials the Phase 0–7 systems already
> expose so three qualities are noticeably better — **FAST** output, better **UNDERSTANDING**, **HUNGRY** to
> learn — with every change *evidence-driven* (a deterministic before/after capture), *bounded + reversible*
> (a `VYOM_*` env dial with its OLD value documented, so any change is one `export` away from undone), and
> *guarded* against its own failure mode (over-fast / over-gating / over-learning). Nothing new is wired; the
> neutral/resting path stays byte-parity.

> **Cloud-session honesty.** This pass was done in a cloud session that can compile + run the full suite but
> **cannot run the live app** (no `./run.sh` / GUI / Ollama / MLX). So the per-turn LAP latency + faculty-trace
> could not be read from a running Vyom. Instead every dial is justified by a **deterministic capture of the
> same decisions** the live answer path makes — the EVC spend gate, the Dwar admit gate, the Bhaav-tuned
> learning rate, the Prerna drive curve — computed over a labelled turn set with each dial shown at its OLD and
> NEW value **side by side**, via `src/test/Phase8Telemetry.java`. The remaining acceptance that genuinely
> needs a running app (average LAP latency down, faculty-trace admitting the right context in-app, a live
> multi-session learning-accumulation run, the labelled quality set held) is deferred to the **Mac checklist**
> at the end of this log.

---

## How to reproduce the evidence

```bash
# build (cloud: drop the two macOS --add-exports; see note at the foot of this log)
export FXMP="$(ls lib/fx/javafx-base-*.jar):$(ls lib/fx/javafx-graphics-*.jar):$(ls lib/fx/javafx-controls-*.jar):$(ls lib/fx/javafx-media-*.jar):$(ls lib/fx/javafx-web-*.jar):$(ls lib/fx/javafx-swing-*.jar)"
javac --module-path "$FXMP" --add-modules javafx.controls,javafx.graphics,javafx.media,javafx.web,javafx.swing \
  --add-exports java.desktop/com.apple.eawt=ALL-UNNAMED --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED \
  -cp "build/classes:lib/*:lib/jcef/*" -d build/classes $(find src -name '*.java')
java -cp "build/classes:lib/*:lib/jcef/*" TestRunner          # the suite + the Phase-8 guard checks
java -cp "build/classes:lib/*:lib/jcef/*" Phase8Telemetry     # the deterministic OLD-vs-NEW capture
```

`Phase8Telemetry` is a `main` (not a `*Tests.java`), so `TestRunner` never auto-runs it; it is pure + read-only
(touches no store). `Phase8Tests.java` holds the registered guard checks that pin every value + invariant below.

---

## The dials — OLD → NEW, the telemetry, the guard

Every dial is `Env.d/i/l("VYOM_…", OLD)` — **the default IS the shipped value**, documented at the call site;
a user restores the old behaviour, or tunes further, with one env var (unset/blank/unparseable ⇒ the default).

### FAST — more turns fast, no quality drop

**1. EVC spend bar — `Dhyaan.SPEND_THRESHOLD` — HELD at `0.05`** (`VYOM_SPEND_THRESHOLD`).
The expensive post-answer cross-check (a forced web lookup + a judge call) runs only when
`expectedValueOfControl = stakes × (1 − confidence) ≥ bar`. The deterministic EVC sweep shows `0.05` is
*already* calibrated — it skips every trivial turn and runs every careful one:

```
turn                                       stakes  conf   evc  | gate
what is the capital of france               0.200  0.90  0.020 | SKIP  (trivial)
who wrote hamlet                            0.200  0.90  0.020 | SKIP  (trivial)
who is the ceo of openai                    0.200  0.60  0.080 | run   (careful, UNBACKED → hallucination risk)
analyse the trade-offs … justify carefully  0.600  0.90  0.060 | run   (careful, HARD)
summarise the key risks … now               0.800  0.90  0.080 | run   (careful)
```

The HARD turn lands at **evc ≈ 0.06**, so raising the bar to `0.07` would *skip* it — a quality drop the "no
quality drop" acceptance forbids. **Holding 0.05 with the evidence for why is the Phase-8 decision**; the FAST
win is taken on NE urgency instead (dial 2). *Guard* (`Phase8Tests.fast_spend_bar_held_and_ne_urgency`): the
HARD turn and the confident-but-UNBACKED claim both still RUN at the resting bar; the trivial quip is skipped.

**2. NE urgency → the spend bar — ⚠ WITHDRAWN by BRAIN-AUDIT #4 (`VYOM_SPEND_NE_SPAN` shipped `0.0`; was `0.4`).**
As first shipped, this dial made **NE arousal RAISE the spend bar** so Vyom skipped the cross-check under
urgency, citing *Part 02 §3 "NE = faster, shallower, tighter"* — **a phrase that is not in Part 02**. What the
dossier says points the other way: NE means "the world changed, so throw out the model" (§10 L184) and "drop held
beliefs and **re-sample the world**" (§11 L201). Having NE *skip verification* is exactly backwards, and the one
NE bus also carries the battery-critical alarm (Part 03 §11 L165), where spending fewer checks has no evidential
basis. So the span now ships at **0** (NE does not move the EVC bar), and NE's real efferent — re-sampling held
percepts — is implemented at the gate (`Dwar.invalidatePercepts`; see the fix-pass correction in PHASE5-LOG).
Reversible for a Mac A/B: `VYOM_SPEND_NE_SPAN=0.4` restores the withdrawn behaviour.

```
spendThreshold neutral NE+ACh:                 0.0500   (== base 0.05, parity)
spendThreshold aroused (low battery, NE=0.84): 0.0500   (shipped span 0 → arousal no longer skips verification)
```

*Guard* (`Phase8Tests.fast_spend_bar_held_and_ne_urgency`): neutral ⇒ bar `== SPEND_THRESHOLD`; **NE arousal now
leaves the bar unchanged**; the over-fast guard still proves every careful turn runs its check.
*(The companion NE lever `AskTool.modulateTier` HARD→MEDIUM was withdrawn by the same finding.)*

### UNDERSTANDING — the gate admits the *right* context (fix over- AND under-gating)

**3. Admit budget — `Dwar.ADMIT_BUDGET` — `5 → 6`** (`VYOM_ADMIT_BUDGET`).
The gate admits the top-N fired faculties by `priority = salience × relevance`. A flat top-**5** budget
*suppressed a sixth genuinely-relevant faculty purely by budget* on a salient turn — **false silence exactly
where context matters most** (§E.4 over-gating). The sweep (all 10 real-relevance faculties firing = max
contention) shows the extra slot only ever bites on an already-salient turn, releasing the next real driver,
and never changes a flat turn:

```
salience  situ?     OLD#adm  NEW#adm  newly-admitted-by-budget
0.12      factual     3        3       -        ← <6 clear the threshold: budget is moot (OLD==NEW)
0.17      factual     5        5       -
0.20      factual     5        6       antahkarana
0.50      factual     5        6       antahkarana
0.85      factual     5        6       antahkarana
0.85      situ        5        6       antara
```

*Guard* (`Phase8Tests.understanding_admit_budget_fixes_false_silence`): the newly-released item is a real
faculty (antahkarana, rel 0.45), **not** filler; a below-threshold item (jagat on a factual turn, relevance 0)
stays suppressed at the larger budget (no filler admitted — the under-gating guard); and a low-salience turn is
unchanged (the budget never bites when < 6 clear the threshold). The OLD value was 5.

**4. Admit threshold — `Dwar.ADMIT_THRESHOLD` — HELD at `0.08`** (`VYOM_ADMIT_THRESHOLD`, reversible).
The sweep shows `0.08` cleanly separates the genuine **drivers** (sankalp 0.70, hetu 0.80, atma 0.70, episodic
0.60, situational jagat 1.00 — all clear it even on a low-salience turn) from the low-relevance **ambient
fillers** (sambandh 0.35, arc 0.30, prerna 0.25). Raising it would silence genuine context (over-gating);
lowering it would admit filler noise (under-gating). The false-silence fix belongs on the budget (dial 3), so
the threshold is **held** and merely made reversible.

**5. Semantic recall floors — `AskTool.CTX_MIN` (`0.62`) + `Vichar.DEFAULT_MIN` (`0.60`) — HELD, now env**
(`VYOM_CTX_MIN`, `VYOM_VICHAR_MIN`). `CTX_MIN` is the meaning-floor a question must clear for Vichar to read it
as causal / episodic / self (→ Hetu / Smriti / Atma grounding fires — "admit the RIGHT context"). Lowering it a
little would catch more paraphrases (fix under-detection) **but** its effect is only real with **live
embeddings** (offline `Vichar.matches` returns false and the keyword path stands), and the deterministic
stub-embedder test pins a hard floor at ≈ 0.578 (an "ordinary question" scores ≈ 0.577, so a cloud default
below ~0.58 would start false-matching). **A blind cloud default change here risks episodic false-positives we
cannot measure**, so the recall tuning is exposed + reversible and left as a *measured Mac-side experiment*
(checklist below). OLD values 0.62 / 0.60.

### HUNGRY — learning that COMPOUNDS over use (the stores still plateau — the Phase-6 bound holds)

**6. Forward-model base learning rate — `Sanchalan.SUCCESS_LR` — `0.25 → 0.30`** (`VYOM_SUCCESS_LR`).
The cerebellar forward-model folds a larger share of each observation into its learned per-tool expectation, so
the loop "gets better at running plans" compounds over fewer uses (Part 02 §8; Part 22 error-based plasticity).

**7. ACh → learning-rate coupling span — `Sanchalan.ACH_LR_SPAN` — `0.6 → 0.8`** (`VYOM_ACH_LR_SPAN`).
A surprising prediction error (which raises ACh) now drives the model to learn even faster from the new evidence
— "sample more, learn faster on surprise" (Part 02 §3/§8). `effectiveSuccessLr = SUCCESS_LR × Bhaav.gain(ach,
span)`, neutral-parity by construction, bounded `[0.05, 0.6]`:

```
ACh level        OLD-lr   NEW-lr                 compounding (10 observed successes, ACh=0.80):
neutral (0.5)    0.250    0.300                    obs#   OLD-rate   NEW-rate
raised  (0.66)   0.298    0.377                    1      0.8680     0.8888
alert   (0.8)    0.340    0.444                    5      0.9750     0.9894
alert   (1.0)    0.400    0.540 (≤0.6, bounded)    10     0.9969     0.9994   → NEW closes +1.3% more of the gap
```

**8. Error → drive weighting — `Sanchalan.RPE_TO_PRERNA` — `0.05 → 0.08`** (`VYOM_RPE_TO_PRERNA`).
A surprising outcome moves Vyom's drive MORE (Part 20 RPE): a run of misses raises hunger-to-improve sooner, a
run of wins eases it sooner. Still small (momentum is an EMA, clamped to `[-1, 1]`), so it sharpens the response
without destabilising it. A surprising failure (signed rpe = −1.60) folds **−0.128/step** into momentum (was −0.080).

*Guard for 6–8* (`Phase8Tests.hungry_learning_compounds_bounded_and_monotone`): neutral ACh ⇒
`effectiveSuccessLr == SUCCESS_LR` exactly (parity); a surprise raises it; **over-learning guard** — the rate
stays bounded `≤ 0.6` under a maximal surprise and convergence is **monotone** toward 1.0 (an EMA with rate < 1
never overshoots/oscillates); the tuned rate closes more of the prior→1.0 gap over the same uses.
`SURPRISE_THRESHOLD` is exposed (`VYOM_SURPRISE_THRESHOLD`) but **held** at 0.50 — lowering it would reorient on
ordinary noise (over-learning). The Prerna `drive()` curve shape is unchanged; what is turned up is how hard it
shortens the idle-gathering gap (dial 9).

**9. Prerna drive → Gyan cadence + Gyan/Manthan idle cadence — env, modestly turned up.**
These are *background daemons* that need network / cloud / Ollama, so they **cannot run live in this cloud
session**; the changes are modest, reversible, and their live effect is a deferred Mac check. Each is now a
`VYOM_*` dial:
- **Prerna-drive → Gyan gap span `0.6 → 0.8`** (`VYOM_GYAN_DRIVE_SPAN`; also `VYOM_GYAN_GAP_BASE`): the idle gap
  is `gap × (1.3 − span × drive)`, so when Vyom isn't landing (drive→1) he now grinds **~2× faster** to improve
  (factor 0.7 → 0.5), and still eases off on a roll (drive→0 ⇒ ×1.3, unchanged). Drive curve (unchanged):
  `momentum −1.0/−0.5/0/+0.5/+1.0 → drive 1.0/0.75/0.5/0.25/0.0`.
- **Gyan curiosity**: `IDLE_MS 25s → 20s` (`VYOM_GYAN_IDLE_MS` — grind sooner), `PAGES_PER_TOPIC 3 → 4`
  (`VYOM_GYAN_PAGES` — deeper raw material per topic); `CHECK_INTERVAL`/`MIN_GAP`/`MAX_GAP`/interest+frontier
  caps all exposed. The **429 self-throttle** (`adjustPace → MAX_GAP_MS`) is unchanged, so API load is still
  capped; it stays a no-op while the user is active / offline.
- **Manthan cadence**: `IDLE_MS 45s → 30s` (`VYOM_MANTHAN_IDLE_MS`), `MIN_GAP_MS 120s → 90s`
  (`VYOM_MANTHAN_MIN_GAP_MS`) — consolidate sooner / churn more often, so what Gyan gathers is refined faster.
  The Phase-6 store **plateau is untouched** (the DOWNSCALE stage is unchanged), so stores still plateau — only
  the *cadence* of consolidation is turned up, not the retention.

### Infrastructure

**`src/core/Env.java`** gained typed, defaulted readers `Env.d(name, def)` / `Env.i(name, def)` / `Env.l(name,
def)` (and `get` now also reads a `-D` system property first, as a test seam). Unset/blank/unparseable ⇒ the
default, so a bad override degrades to the shipped value rather than crashing a hot path; never throws. This is
what makes every Phase-8 dial bounded + reversible with its OLD value as the default.

---

## No-regression — the suite stays green

- **Baseline (this cloud checkout):** `1740 passed, 1 failed`. The one failure —
  `train: real in-boundary pipeline + enough rows -> clear to run` (`SecurityTests`) — is **environment-only**:
  it is guarded by `if (Files.exists(models/train/train.sh))`, which *is* present, but
  `models/train/data/train.jsonl` is **not committed / not in the cloud checkout**, so `TrainTool.preflight`
  blocks and the check (which expects "clear to run") fails. On the user's Mac, where the data exists, this is
  green (→ the 1743 the roadmap cites). **It is unrelated to Phase 8** and predates this pass.
- **After Phase 8:** `1762 passed, 1 failed` — the same single environment-only failure, **+22 new Phase-8
  guard checks**, zero new failures. Every parity check across Phases 2/4/5 (neutral Bhaav ⇒ old constant,
  gate dispositions, EVC run/skip set) still passes because the neutral/resting path is byte-identical and the
  tuned defaults are compared through their constants.

---

## Deferred — the Mac in-app checklist (what a cloud session could not verify)

Run these on the Mac with `./run.sh` (GUI + Ollama/MLX up). Each maps to a Phase-8 acceptance clause the cloud
could not exercise. The `tail -f` targets `~/vyom-workspace/app.log` (or wherever `run.sh` tees stdout).

- [ ] **FAST — latency, no quality drop (acceptance #1).** Run the Phase-7 regression turn-set
      (`docs/brain-research/regression-turns.md`) and the labelled quality probes
      (`phase3-probe-set.md`). In `app.log`, compare the `LAP … done=…ms` numbers to a pre-Phase-8 run:
      average `done` should be flat-or-down and the warm-`hii` fast path unchanged, with **no labelled answer
      regressing**. Confirm every trivial turn shows `EVC samiksha=skipped(EVC)` and every careful/HARD/UNBACKED
      turn shows `EVC samiksha=ran`.
- [ ] **FAST — NE urgency (WITHDRAWN, BRAIN-AUDIT #4; the shipped span is 0, so this is only a restore-and-compare A/B).** Unplug / drop to a low battery (or `export VYOM_SPEND_NE_SPAN` higher to force it)
      and ask a borderline-confident factual question; confirm the LAP `bhaav=` shows raised `ne=` and the EVC
      line flips to `skipped(EVC)` where at neutral it ran — and that plugging back in restores the check.
      Sanity: `export VYOM_SPEND_NE_SPAN=0` restores pre-Phase-8 behaviour.
- [ ] **UNDERSTANDING — the gate admits the right context (acceptance #2).** On a genuinely salient turn with
      several faculties live (a live Sankalp thread + an episodic/causal question), confirm the LAP `trace=[…]`
      now admits a **6th** faculty (`…(A,…)`) that a pre-Phase-8 run suppressed (`…(S,…)`) — and that on a flat
      factual turn the trace is unchanged (jagat still `(S,…)`, no filler). Toggle `VYOM_ADMIT_BUDGET=5` to see
      the 6th drop back to suppressed.
- [ ] **UNDERSTANDING — recall floor experiment (dial 5, the one left for the Mac).** With embeddings up, try
      `export VYOM_CTX_MIN=0.58` and run the causal/episodic paraphrase probes in `KnowledgeTests` + a handful
      of real paraphrased "what led to…/remember when…" questions. Confirm MORE true paraphrases route to
      Hetu/Smriti (`trace` shows `hetu(A…)`/`smriti`) **without** an ordinary factual question falsely matching.
      Keep the lowest floor that gains recall with **zero** false episodic/causal matches; otherwise leave 0.62.
      (Same experiment for `VYOM_VICHAR_MIN`.)
- [ ] **HUNGRY — learning compounds over a multi-session run (acceptance #3).** Over several sessions, drive the
      same real tools repeatedly and watch the `SANCHALAN … pred=…(c…)` line: the learned success estimate +
      confidence for a reliable tool should climb toward 1.0 **faster** than a pre-Phase-8 run, and a surprising
      failure should visibly move Prerna (`prerna: … drive …`) more. Confirm the stores still **plateau** (the
      Phase-6 bound): `sanchalan/model.tsv`, each `knowledge/<field>` and the Playbook should stop growing —
      compounding is in the *rates*, not unbounded accumulation.
- [ ] **HUNGRY — daemon cadence (dial 9).** Leave Vyom idle and confirm Gyan starts gathering ~20s in and reads
      ~4 pages/topic, and Manthan consolidates ~30s idle / ~90s cadence (HUD activity feed + `app.log`
      `gyan:`/`manthan:` lines). Confirm the 429 self-throttle still backs off under rate-limiting. Revert any
      dial with its `VYOM_*` env var if the cadence is too aggressive on the real machine.

---

### Build note (cloud vs Mac)

The macOS fullscreen calls in `VyomUI.java` use `com.apple.eawt`, a package that exists only in the Mac JDK's
`java.desktop`. On the Mac the roadmap's build command (with `--add-exports java.desktop/com.apple.eawt…`) is
correct and unchanged. In a **Linux cloud** session that package is absent, so this pass compiled against a
tiny build-only `com.apple.eawt` stub (5 no-op classes mirroring the API surface `VyomUI` references) placed on
the classpath, and **dropped the two `--add-exports` flags** (they would bind the package to the `java.desktop`
module and hide the classpath stub). The stub is **not committed** — it is a throwaway cloud build aid;
`VyomUI.java` itself was **not touched**. Nothing in `src/` depends on the stub at runtime on the Mac.

**The file is `docs/brain-research/PHASE8-LOG.md`.**
