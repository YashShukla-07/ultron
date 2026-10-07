# Phase 2 dev log — Firing discipline: relevance-gated enrichment

> Proof that development tracks the science. Each deliverable → the research principle it honours → how it
> was verified → which regression turns changed and why. Anchors: principle numbers (P1–P13) point to
> [`00-synthesis.md`](00-synthesis.md) Part A; part numbers to [`NN-*.md`](.); the plan is
> [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md) §B.2 (the Firing Contract / gate rule / EVC), §C.1 (`Dwar.admit`),
> §D Phase 2 (goal / deliverables / acceptance), and §E.4 (the over-gating / false-silence risk).

**Goal (Roadmap §D Phase 2).** Each enrichment speaks only on a real precondition, scored by relevance; a
loud-but-irrelevant item is **suppressed** (the notification/keyword-hijack fix). **Unlike Phase 1 (a
behaviour-parity refactor), Phase 2 intentionally CHANGES behaviour** — so every changed turn is documented
below as an intended improvement, not a regression.

**Acceptance (Roadmap §D Phase 2).** (1) Jagat only on situational Qs, Hetu only on causal, Antara only with a
profile, Sankalp only on a live thread — trace-verified; (2) a loud-but-irrelevant item is `suppressed` in the
trace, not admitted; (3) a faculty with nothing relevant is silent, not empty-injecting; (4) no latency
regression. **All four pass** (below).

---

## Deliverable 1 — the one priority field is ACTIVE; the gate suppresses ([`Dwar.admit(…, budget, threshold)`](../../src/mind/Dwar.java), [`Dhyaan.priority`](../../src/mind/Dhyaan.java))

**Research principle.** **P5** "one priority field, read by all; relevance gates salience" ([00-synthesis §5](00-synthesis.md); **Part 15** — a single parietal priority map fuses bottom-up salience with top-down relevance, and *a salient-but-irrelevant item is actively suppressed*, salience alone is not enough). **Part 19** — the salience network is the steering wheel; the notification-hijack failure is "attention = loudest event" with no relevance gate. **Part 06** — basal-ganglia selection: default veto, *release one and inhibit the rest*; the thalamus (`Dwar`) carries that gate into the workspace. **Part 23** — the workspace admits few things (ignition).

**How it honours the science.** In Phase 1 `admit` recorded relevance/priority but admitted everything that fired + had content (the budget was a no-op). Phase 2 adds `admit(t, enrichments, budget, threshold)` that makes Dhyaan's field load-bearing:

1. **Pass 1 (cheap):** for each enrichment compute `fires()` then `relevance()` → `priority = Dhyaan.priority(salience, relevance)` (`salience × relevance`, P5). No `contribute()` yet.
2. **Salience threshold:** a fired contribution whose `priority < threshold` is **suppressed** — default-closed below the line (P4).
3. **Top-N budget:** survivors are ranked by priority (`Dhyaan.rank`) and only the top `budget` are released; the rest are **suppressed** — *select one and inhibit the rest* (Part 06), the workspace admits few (Part 23). A loud-but-irrelevant item is thus `suppressed`, not merely out-competed (Part 19 P5).
4. **Lazy relay (spend where it pays):** `contribute()` is called **only** for a contribution that clears the gate — so an expensive probe (Jagat's `pmset`) never runs for an item that will be suppressed. An admitted-rank item that returns empty is recorded `(E)` and frees its budget slot for the next candidate.
5. **Parity of layout:** admitted fragments concatenate in the enrichments' **original order** (adjacency/separators preserved); only *selection* uses priority order.

`Dhyaan.selectOne` (release the single top candidate; the all-zero set clears nothing — the default veto) and `Dhyaan.rank` are the pure basal-ganglia primitives the gate reads (Part 06 §10/§11). Defaults: `ADMIT_THRESHOLD = 0.08`, `ADMIT_BUDGET = 5` — deliberately low and **tunable against the trace**, not guessed (§E.4).

**Verification.** `Phase2Tests.gate_suppresses_loud_irrelevant` ✅ (a fired rel-0.10 item is suppressed; its `contribute()` is never run; the genuinely-relevant rel-0.80 item is admitted; trace shows `loud(S,0.10)` + `rel(A,…)`). `gate_budget_top_n` ✅ (budget 2 of 3 → lowest-priority suppressed; admitted content keeps original order "AB", not priority order). `gate_empty_frees_budget` ✅ (an empty top-ranked item frees its slot → the next candidate is admitted). `dhyaan_select_one` / `dhyaan_field_active` ✅.

---

## Deliverable 2 — genuine preconditions + graded relevance per faculty ([`Enrich.standard`](../../src/mind/Enrich.java))

**Research principle.** The Firing Contract (§B.2): `fires()` is a genuine precondition (default-closed, P4), `relevance()` grades how much it matters now (P5). Part 05 driver/modulator split: a context faculty is a *driver* that publishes content; the gate decides admission on the modulator (relevance) signal.

**How it honours the science (what changed from Phase 1's parity stubs).**

| Faculty | Phase-1 fires() | Phase-2 fires() (precondition) | relevance() | effect |
|---|---|---|---|---|
| **Jagat** | `!grounded && !casual` | *unchanged* (it always has a world line — a driver) | **`isSituational ? 1.00 : 0.00`** | world line **suppressed** on a factual turn (priority 0, salience-independent), **admitted** on "what should I do now?" |
| **Sankalp** | `!grounded && !casual` | **+ `!focus().isEmpty()`** (a live thread) | `0.70` | **silent** with no thread (not empty-injecting) |
| **Antara** | `… && antara != null` | **+ `antara.hasProfile()`** (≥3 established topics) | `0.50` | **silent** until a user-model exists (Part 15 user-model) |
| **Hetu** | causal precondition (already real) | *unchanged* | `0.80` | silent on a non-causal question |
| **Sambandh / arc / Prerna** | ambient | *unchanged* (content-gated) | `0.35 / 0.30 / 0.25` | **suppressed** on an ordinary turn unless the moment is salient enough |
| **Smriti / Atma** | episodic / self precondition (already real) | *unchanged* | `0.60 / 0.70` | silent otherwise |

**Jagat — the design choice (honest).** The roadmap §B.2 phrases Jagat as "fires only on a situational
question." We realise that outcome through **relevance = 0 on a non-situational lookup** rather than
`fires() = false`, for two reasons: (a) the world line is a genuine *driver* with live content every turn
(Part 05), so "I have something" is true — what varies is whether it *matters* (P5: relevance gates salience);
(b) it keeps Phase 1 (`admit` 3-arg) a frozen behaviour-parity record (that path ignores relevance), while the
Phase-2 gate (4-arg) suppresses the line salience-independently (priority = salience × 0 = 0, so even a
HIGH-salience hard factual turn keeps it out). This doubles as the canonical **loud-but-irrelevant → suppressed**
demonstration (acceptance #2). `Jagat.isSituationalQuestion` = `isLiveStateQuestion` ∪ "what should I do now /
what's next / …". `Antara.hasProfile()` mirrors `read()`'s own ≥3-established-topics gate, so firing never
empty-injects (acceptance #3).

**Verification.** `Phase2Tests.jagat_situational_only` ✅ (factual → `jagat(S,…)` suppressed, no `(Right now:`;
HIGH-salience factual → still suppressed; situational → `jagat(A,1.00,…)` admitted with the live line).
`preconditions_sankalp_hetu` ✅ (no thread → `sankalp(-)`; non-causal → `hetu(-)`; live thread → `sankalp(A,…)`).
`antara_profile_precondition` ✅ (fresh profile `hasProfile=false` → silent; after exposure → fires).

---

## Deliverable 3 — Manas URGENT in the field; Kaal time via Dwar; Iccha/Dharma on the selection path

**Research principle.** §B.2 scope item 3: URGENT affect enters the priority field as a *salience term* (not
just a tone directive); Kaal reads time via the Freshness Contract (§B.1), not a private clock; Iccha/Dharma
draw their one offer / veto from the selection path (basal-ganglia select-one-inhibit-rest, Part 06).

**How it honours the science.**
- **Manas → field.** `Dhyaan.salience` already folds `Mood.URGENT/FRUSTRATED/ANXIOUS/SAD` into the moment's
  salience (+0.35); the gate reads that salience, so an urgent moment raises the whole priority field — affect
  rides the field, not only `Personality.voice`. Verified: `Phase2Tests.dhyaan_field_active` (URGENT salience >
  calm; and so the same contribution's priority is higher). *(NE-driven narrowing of focus under arousal is
  Phase 5 `Bhaav`; Phase 2 only routes the salience term, faithfully, with the budget as the cap.)*
- **Kaal via Dwar.** Added [`Dwar.now()`](../../src/mind/Dwar.java) — the always-fresh clock channel (source
  `clock`, reliability 1.0) faculties read "now" from. `Kaal.capture` now sources its one parse-clock read
  through it, so the stored due-time tracks the gate's clock (§B.1: time is read via the relay, Part 05).
  Verified: `Phase2Tests.kaal_time_via_dwar` (a relative reminder parses to a future due-time; `Dwar.now()` is
  present, fresh, tracks the wall clock, sourced `clock`).
- **Iccha/Dharma (scoped).** The *selection path* is realised in the gate's rank/budget/suppress
  (`Dhyaan.selectOne`/`rank` — release one, inhibit the rest, Part 06). `Iccha` already releases exactly one
  ask-first offer and `Dharma.conflicts` is already the **NoGo veto** consulted on that release
  ([`Iccha.offer`](../../src/mind/Iccha.java) line "conscience vet"). These are now **anchored** to the shared
  primitive; their proven runtime in `VyomEngine` is left untouched — a full field-driven re-wire is not
  required by the acceptance criteria and would risk regressing working behaviour, so (per §E discipline) it is
  flagged and deferred rather than forced.
  > **Addendum (BRAIN-AUDIT R4, 2026-10-07).** "Anchored" above meant *documented against*, not *calling*:
  > `Dhyaan.selectOne` had no production caller, and `Iccha`/`Dharma` still select by their own cascade + veto. R4
  > wired `selectOne` into `Antahkarana.pickTarget` (the DMN's choice of what to mull) and corrected its javadoc;
  > `Dwar.admit` reads the same field via `Dhyaan.rank`. See [`BRAIN-AUDIT.md`](BRAIN-AUDIT.md) §R4.

---

## Deliverable 4 — the EVC seam (P13), left clean and unwired

**Research principle.** **P13** "spend control where it pays" (§B.2 EVC): the expensive checks
(`Nirnay`/`Samiksha`/`Kalpana`) should gate on expected value — run when stakes are high or confidence low,
skip on trivial turns; `Ahamkara` confidence × `Dhyaan` stakes are the inputs.

**How it honours the science.** Added [`Dhyaan.expectedValueOfControl(stakes, confidence)`](../../src/mind/Dhyaan.java)
= `stakes × (1 − confidence)` (pure, clamped). **Phase 2 is a seam only** (scope item 4): it is *not* consulted
by the live answer path — Phase 5 (`Bhaav`) will set the spend threshold from NE/ACh and route the checks
through it. Kept here, tested, so the hook exists and is honest about doing nothing live yet.

**Verification.** `Phase2Tests.dhyaan_evc_seam` ✅ (high-stakes/low-confidence → high; confident → ~0; trivial
stakes → ~0; clamps 0..1).

---

## Suite + in-app proof

- **Suite:** Phase-1 baseline **1449 passed / 0 failed**; after Phase 2, **1505 passed / 0 failed** (56 new
  deterministic checks in `Phase2Tests`). **No existing test was edited** — Phase 1's `regression_parity` stays
  green because it exercises the Phase-1 `admit` 3-arg path (which, by design, does not apply the relevance
  gate), so it remains a valid behaviour-parity record; the Phase-2 behaviour change is proven in its own
  suite. (No test was changed to go green; nothing was in doubt enough to need flagging.)
- **Acceptance (Roadmap §D Phase 2):**
  1. ✅ Jagat only on situational Qs, Hetu only on causal, Antara only with a profile, Sankalp only on a live
     thread — all trace-verified (`jagat_situational_only`, `preconditions_sankalp_hetu`, `antara_profile_precondition`).
  2. ✅ A loud-but-irrelevant item is `suppressed` in the trace, not admitted — `gate_suppresses_loud_irrelevant`
     + the live driver (`jagat(S,0.00)` on a factual turn while live world-state is present).
  3. ✅ A faculty with nothing relevant is silent (`fired=false`), not empty-injecting — `gate_unfired_is_silent`,
     and the real preconditions above.
  4. ✅ No latency regression — the gate is in-memory (`13 µs/turn` over 20k iters in the driver), and the
     expensive `contribute()` (`pmset`) is **skipped** for a suppressed Jagat (lazy relay), so a factual turn is
     *cheaper* than Phase 1, not slower. The warm-`hii` reflex path is unchanged (casual → all silent).
- **In-app driver** (the real `Enrich.standard → Dwar.admit` path AskTool runs):

  ```
  >>> GREETING  'hii'            trace=[antahkarana(-) … jagat(-) … atma(-)]          context=(none)        ← all silent
  >>> FACTUAL   'capital of France'  trace=[… jagat(S,0.00) … arc(E) …]               no '(Right now:' line ← world line SUPPRESSED (no pmset)
  >>> SITUATION 'what should I do now?' trace=[… jagat(A,1.00,221ms,pmset) …]         (Right now: … battery 63%.) ← ADMITTED, fresh re-sample
  ```
- **In-app (`./run.sh`):** boots clean through engine + mind-faculty construction (`2. VyomEngine created`),
  **zero exceptions / faults** in `app.log` — the new `Dwar`/`Dhyaan`/`Enrich`/`Jagat`/`Kaal`/`Antara` wiring
  introduces no load-order or runtime fault. (Did not touch `VyomUI.java` — another session owns a change there.)

## Regression turns changed vs the Phase-1 baseline ([`regression-turns.md`](regression-turns.md))

The 11-turn set's **world-line-injected** column changes on exactly the **three non-situational turns** where
Phase 1 over-injected the live world state. Every change is intended (P5: the clock/battery have no bearing on a
factual lookup) and visible in the trace as `jagat(S,0.00)` (suppressed), not silent.

| turn | Phase 1 world line | Phase 2 | why (intended) |
|---|---|---|---|
| `hii` / `heya` / `helloo there` / `good evening` | skipped (reflex) | skipped (reflex) | unchanged — casual reflex |
| `am I charging?` | injected | **injected** (rel 1.00) | unchanged — power = situational |
| `what's my battery level` | injected | **injected** (rel 1.00) | unchanged — situational |
| `what time is it` | injected | **injected** (rel 1.00) | unchanged — situational |
| `am I online right now` | injected | **injected** (rel 1.00) | unchanged — situational |
| `what is a battery made of` | injected | **suppressed** `jagat(S,0.00)` | **CHANGED** — a concept Q; live state is irrelevant (P5) |
| `explain quicksort` | injected | **suppressed** `jagat(S,0.00)` | **CHANGED** — a factual/explain Q; live state irrelevant (P5) |
| `what is the capital of France` | injected | **suppressed** `jagat(S,0.00)` | **CHANGED** — a factual lookup; live state irrelevant (P5) |

The four situational turns keep the world line (now with explicit relevance 1.0); the three factual/concept
turns drop it — this *is* acceptance #1 ("Jagat appears only on situational questions"). The greeting turns are
unchanged (reflex). No situational turn lost its world line (guard against over-gating, §E.4 — verified by
`jagat_situational_only` admitting the live line on "what should I do now?").
