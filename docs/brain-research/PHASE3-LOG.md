# Phase 3 dev log — Triage as hierarchy: fast gist, escalate only hard cases

> Proof that development tracks the science. Each deliverable → the research principle it honours → how it was
> verified. Anchors: principle numbers (P1–P13) point to [`00-synthesis.md`](00-synthesis.md) Part A; part
> numbers to [`NN-*.md`](.); the plan is [`../BRAIN-ROADMAP.md`](../BRAIN-ROADMAP.md) §D Phase 3 (goal /
> deliverables / acceptance), §B.2 (the EVC idea / the seam), §E.2 (why Phase 3 is the *movable piece*), §E.3
> (prove a labelled false-SIMPLE probe set exists). The gated context Phase 3 reads is
> [`PHASE2-LOG.md`](PHASE2-LOG.md).

**Goal (Roadmap §D Phase 3).** Make depth-spending EXPLICIT and AMBIGUITY-driven (P9): a cheap gist pass always
runs; recurrence/debate escalates ONLY on an ambiguity/high-stakes signal, never a keyword; the escalation
trigger is traceable (what ambiguity/stakes caused it); Nirnay's upgrade-only invariant is preserved; and a
clean EVC seam is left where Phase 5 will plug neuromodulation to drive the escalation threshold.

**Acceptance (Roadmap §D Phase 3).** (1) false-SIMPLE rate on the labelled probe set no worse than today,
escalations traceable to an ambiguity/stakes signal; (2) fast-tier latency unchanged; (3) Nirnay upgrade-only
invariant test holds. **All three pass** (below).

**Nature of the phase.** Like Phase 1 (and unlike Phase 2), this is a **behaviour-parity + instrumentation +
seam** phase for the *escalation* decision. The research says the fast→escalate contract already lived in the
code — implicitly, as `Nirnay.worthAsking` ("substantial AND room to upgrade"). Phase 3 does not change *which*
turns escalate; it makes the trigger an explicit, named, ambiguity-framed decision with a recorded reason and an
EVC, so "spend depth only on ambiguous input" is observably true, not asserted. This is exactly the low-risk,
movable sequencing the roadmap calls for (§E.2).

---

## Deliverable 1 — the explicit, traceable fast→escalate contract ([`Nirnay.decide`](../../src/mind/Nirnay.java), [`Nirnay.traceLine`](../../src/mind/Nirnay.java), [`Lap.triage`](../../src/ai/Lap.java))

**Research principle.** **P9** "fast gist then recurrent refinement — spend depth only on ambiguous input"
([00-synthesis §9](00-synthesis.md); **Part 12** PFC hierarchy of cognitive control — abstract control is
engaged only when the task needs it). **Part 11 / P13** — the ACC fires control on *conflict/surprise*, not on
a cue word, and spends it by expected value, not uniformly ("Checking everything, always … is the current
Nirnay/Samiksha pattern" is named there as the mistake to avoid).

**How it honours the science.**
- **The cheap gist always runs, free.** [`Vivek.classify`](../../src/mind/Vivek.java) is the fast,
  deterministic, no-model gist pass (annotated as such). It is never skipped.
- **Escalation is ambiguity-driven, never a keyword.** New `Nirnay.decide(goal, kwLevel, kwFresh, stakes)`
  returns an `Escalation(escalate, reason, evc)`. It escalates ONLY when the cheap pass returned an easy /
  under-read verdict on a substantial, self-contained ask — the FALSE-SIMPLE quadrant — with an explicit reason:
  `ambiguity:false-simple` (gist graded a substantial ask SIMPLE) or `ambiguity:under-read` (graded some depth
  but freshness/exact depth still open). No-escalate reasons are named too: `trivial` (greeting / too short),
  `payload` (too long), `settled` (already deep+grounded — nothing an upgrade-only check can add). **None of
  these reads a HARD_WORD/MEDIUM_WORD cue** — the decision is structural (did the cheap pass have confidence
  here?), which is the P9 point.
- **Traceable.** `Nirnay.traceLine(gist, finalLevel, esc)` renders one LAP token
  `triage=[gist=SIMPLE→HARD escalate=true why=ambiguity:false-simple evc=0.16]`, carried onto *this* turn's LAP
  via a new `Lap.triage(...)` thread-local (same seam pattern as the Phase-1 faculty-trace). A greeting (the
  casual reflex branch) emits **no** `triage=` token at all — it never enters the triage block.

**Verification.** `Phase3Tests.escalation_reasons_are_explicit` ✅ (each reason, escalate vs not).
`escalation_is_not_keyword_driven` ✅ (three plainly-worded hard questions carrying no analytical cue still
escalate, all with an `ambiguity:*` reason). `triage_trace_line` ✅ (the escalated line shows the `gist→final`
step + reason + evc; the non-escalated line shows no step and `escalate=false`).

---

## Deliverable 2 — behaviour parity (the escalation decision is unchanged) ([`Nirnay.worthAsking`](../../src/mind/Nirnay.java))

**Research principle.** §E.1 invariants: a phase changes *how* a decision is expressed, not *what* fires, unless
the phase is explicitly a behaviour change (Phase 2 was; Phase 3 is not — it is the movable, low-risk piece,
§E.2).

**How it honours the science.** `worthAsking` is now a one-line delegate to `decide(...).escalate()`, so the
escalate decision has ONE source of truth. The `stakes` argument feeds only the recorded `evc`; it is passed
`0.0` by `worthAsking` and **never affects `escalate`** — so every existing caller and every existing
`KnowledgeTests` assertion about `worthAsking` is unchanged. The live answer path
([`AskTool`](../../src/tools/AskTool.java)) still calls `Nirnay.check` exactly as before; it merely *also*
computes the `Escalation` for the trace.

**Verification.** `Phase3Tests.escalation_parity_with_worthAsking` ✅ (over 9 representative cases
`decide().escalate() == worthAsking()`, and `escalate` is identical at stakes 0.0 vs 0.9 — the EVC seam does not
gate). The full suite's existing `KnowledgeTests` `nirnay:` block stays green with no edits.

---

## Deliverable 3 — the Nirnay upgrade-only invariant, pinned ([`Nirnay.parse`](../../src/mind/Nirnay.java))

**Research principle.** The dlPFC re-appraisal (**Part 12**) raises control; it must never *lower* the safe
default. This is what makes a re-triage safe to put in front of everything (the module's own contract: "It can
only ever UPGRADE … it can NEVER make an answer shallower or less grounded").

**How it honours the science.** `parse` was already upgrade-only (a model `SIMPLE` can't pull a keyword-`HARD`
down; `FRESH=NO` can't turn grounding off). Phase 3 adds the *property test* that proves it across the whole
input matrix, so a future edit can't silently break it.

**Verification.** `Phase3Tests.nirnay_upgrade_only_invariant` ✅ — sweeps every base level × {fresh, not} ×
{SIMPLE, MEDIUM, HARD, garbage, empty} level token × {YES, NO, MAYBE, empty} fresh token (4×2×5×4 = 160 cases)
and asserts `rank(result) ≥ rank(base)` (never shallower) and `base-fresh ⇒ result-fresh` (never less grounded);
plus a positive check that it *does* upgrade a gist-SIMPLE turn to HARD.

---

## Deliverable 4 — the EVC seam, clean and unwired ([`Nirnay.escalationThreshold`](../../src/mind/Nirnay.java))

**Research principle.** **P13** / **Part 11** Expected Value of Control: spend the re-check when stakes are high
or confidence is low; its magnitude should be set by a global state (neuromodulation), not a magic number. The
roadmap (§B.2) says Phase 3 leaves the SEAM; Phase 5 (`Bhaav`) wires it.

**How it honours the science.** `decide` records `evc = Dhyaan.expectedValueOfControl(stakes, cheapConfidence)`
— stakes × the cheap pass's doubt (cheap confidence is `0.20` in the false-SIMPLE quadrant, `0.50` when merely
under-read). `Nirnay.escalationThreshold()` is the single, well-named hook returning a neutral constant
(`0.15`). **It is not consulted in Phase 3**: the live escalation is the ambiguity signal (parity), and the EVC
is the raw material the threshold will one day gate. This is the same honest discipline Phase 2 used for its EVC
seam — the hook exists, is tested, and does nothing live yet.

**Verification.** `Phase3Tests.evc_seam_present_but_unwired` ✅ (`escalationThreshold()` returns the constant;
the recorded EVC rises with stakes; both low- and high-stakes turns still escalate — stakes feed the EVC, not
the decision).

---

## Deliverable 5 — the labelled false-SIMPLE probe set ([`phase3-probe-set.md`](phase3-probe-set.md), [`Phase3Tests.false_simple_probe_set`](../../src/test/Phase3Tests.java))

**Research principle.** §E.3: "a labelled false-SIMPLE probe set exists to measure against." Acceptance #1: the
rate is no worse than today and escalations are traceable.

**How it honours the science.** 12 plainly-worded, self-contained hard questions (deliberately avoiding the loud
analytical cue words the gist already catches) + 8 genuine greetings/trivial turns, saved under
`docs/brain-research/` and mirrored in the test. The metric: a HARD probe is a **silent false-SIMPLE** only when
the gist grades it SIMPLE **and** the escalation trigger does not fire. Because Phase 3 preserves the gist and
the escalate decision at exact parity, this rate is identical to the pre-Phase-3 baseline by construction — what
Phase 3 adds is that every gist-missed probe is escalated with a *traceable* ambiguity reason.

**Measured result (from the test run):**

```
PHASE3 probe set — HARD=12 gist-false-SIMPLE=1 rescued-by-escalation=1 silent=0 | FAST=8 stayed-fast=8
```

**Honest reading.** The keyword gist is already decent: it keeps 11/12 plainly-worded hard questions out of
SIMPLE on its own (via the NORMAL-complexity + length read and the semantic residual), so the true false-SIMPLE
residue is narrow. The one probe the gist alone mis-graded SIMPLE is rescued by the escalation (silent = 0), and
all 8 fast probes stay on the fast tier (SIMPLE, no escalation). Phase 3's value is making that narrow rescue
*explicit and observable*, not inflating a rate that was never the real problem.

**Verification.** `Phase3Tests.false_simple_probe_set` ✅ (no silent false-SIMPLE; every FAST probe stays fast).

---

## Suite + in-app proof

- **Suite:** Phase-2 baseline **1505 passed / 0 failed**; after Phase 3, **1524 passed / 0 failed** (19 new
  deterministic checks in `Phase3Tests`). **No existing test was edited** — the `worthAsking` delegation keeps
  the `KnowledgeTests` `nirnay:` block and the `AiTests` `vivek:` block green unchanged. (Nothing was in doubt
  enough to need flagging; the roadmap and the PFC/ACC dossiers agree on P9/P13, so no STOP-and-flag was
  triggered.)
- **Acceptance (Roadmap §D Phase 3):**
  1. ✅ false-SIMPLE rate no worse than today (identical by parity; `silent=0` on the probe set), escalations
     traceable to an ambiguity/stakes signal (`why=ambiguity:*` + `evc=` on the LAP `triage=` token).
  2. ✅ fast-tier latency unchanged — the warm-`hii` reflex path is literally untouched (the casual branch skips
     the whole triage block; `turnMood` was already computed every turn and is only *moved earlier*, not added).
     The only hot-path additions are on non-casual turns: `Nirnay.decide` + `Dhyaan.salience` + `Lap.triage`,
     all pure/in-memory (microseconds). Guardrail confirmed in the driver: `hii → path=fast:reflex, no triage=`.
  3. ✅ Nirnay upgrade-only invariant test holds (160-case property sweep).
- **In-app driver** (the real `Vivek.effective → Nirnay.decide → Nirnay.traceLine → Lap` path, offline):

  ```
  >>> 'hii'                                        LAP goal=SIMPLE path=fast:reflex … (no triage= → stayed fast-tier)
  >>> 'what is the capital of France'              triage=[gist=SIMPLE escalate=true why=ambiguity:false-simple evc=0.16]
  >>> 'is this the right way to structure my app'  triage=[gist=MEDIUM escalate=true why=ambiguity:under-read evc=0.18]
  >>> 'tell me if my approach to handling errors…' triage=[gist=MEDIUM escalate=true why=ambiguity:under-read evc=0.18]
  >>> 'would it be smarter to split this service…'  triage=[gist=MEDIUM escalate=true why=ambiguity:under-read evc=0.18]
  ```

  The plainly-worded hard questions escalate in the trace with the ambiguity reason; the greeting stays fast-tier
  with no triage token — exactly the Roadmap §D Phase 3 in-app verification.
- **In-app (`./run.sh`):** boots clean through engine + mind-faculty construction (`2. VyomEngine created`),
  **zero exceptions / faults** in `app.log`. Did NOT touch `VyomUI.java` — another session owns a change there.

## Files touched

| File | Change |
|---|---|
| [`src/mind/Nirnay.java`](../../src/mind/Nirnay.java) | `Escalation` record; `decide` (explicit ambiguity trigger); `worthAsking` → delegates to `decide`; `escalationThreshold()` EVC seam; `traceLine`. |
| [`src/ai/Lap.java`](../../src/ai/Lap.java) | `Lap.triage(...)` thread-local + `triage=` token on the LAP line. |
| [`src/tools/AskTool.java`](../../src/tools/AskTool.java) | Compute the `Escalation` + emit the triage trace in the triage block; `turnMood` moved up one read (no behaviour change). |
| [`src/mind/Vivek.java`](../../src/mind/Vivek.java), [`src/knowledge/Bodh.java`](../../src/knowledge/Bodh.java), [`src/ai/Route.java`](../../src/ai/Route.java) | Phase-3 anchor comments only (the gist / debate-tier / engine-tier roles in the hierarchy). No logic change. |
| [`src/test/Phase3Tests.java`](../../src/test/Phase3Tests.java) | 19 deterministic checks (trigger, parity, upgrade-only, EVC seam, probe set). |
| [`docs/brain-research/phase3-probe-set.md`](phase3-probe-set.md) | The labelled false-SIMPLE probe set + method. |
