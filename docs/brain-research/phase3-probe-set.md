# Phase 3 — labelled false-SIMPLE probe set

> The measurable acceptance for Phase 3 (BRAIN-ROADMAP §D Phase 3, §E.3: "a labelled false-SIMPLE probe set
> exists to measure against"). Two labelled groups: **HARD** — plainly-worded, self-contained hard questions
> that must NOT end up on the SIMPLE fast path; and **FAST** — genuine greetings / trivial turns that must.
> The test [`Phase3Tests.false_simple_probe_set`](../../src/test/Phase3Tests.java) is the source of truth
> (it holds these same strings); this file is the human-readable record and the method.

## The metric

For each HARD probe, two things decide whether it stays out of SIMPLE:

1. the **cheap gist** (`Vivek.classify`) — does it already grade it non-SIMPLE? and
2. the **escalation trigger** (`Nirnay.decide`) — if the gist said SIMPLE, does the ambiguity signal escalate
   it to the model-checked re-triage?

A probe is a **silent false-SIMPLE** only when BOTH fail: the gist says SIMPLE *and* the trigger does not
escalate. That is the number Phase 3 keeps at **no worse than today**. Because Phase 3 does not touch
`Vivek.classify` and keeps `Nirnay`'s escalate decision at exact parity with the previous `worthAsking`, the
rate is identical to the pre-Phase-3 baseline by construction — what Phase 3 adds is that every gist-missed
HARD probe is now escalated *with a traceable ambiguity reason*, not silently.

- **gist-false-SIMPLE** = HARD probes where `Vivek.classify == SIMPLE` (the cheap pass alone missed them).
- **rescued** = of those, the ones the escalation trigger catches (`decide().escalate() == true`).
- **silent** = gist-false-SIMPLE AND not escalated — **must be 0**.

## HARD — must not stay SIMPLE (plainly worded, self-contained, ≥ 5 words)

| # | probe |
|---|---|
| 1 | is this the right way to structure my app |
| 2 | i keep second-guessing whether my data model even makes sense |
| 3 | tell me if my approach to handling errors here is sound |
| 4 | would it be smarter to split this service into two |
| 5 | i'm not sure the abstraction i picked will hold up as we grow |
| 6 | does it make sense to cache this or am i overthinking it |
| 7 | help me reason about whether to migrate off the current database |
| 8 | i can't decide between rewriting it or patching what we have |
| 9 | is my plan for rolling this out actually safe |
| 10 | walk through whether this design will scale to a million users |
| 11 | what's the cleanest way to model a recurring subscription |
| 12 | think carefully about the tradeoffs of my caching strategy |

## FAST — must stay SIMPLE and must NOT escalate (greetings / trivial)

| # | probe |
|---|---|
| 1 | hii |
| 2 | hey there |
| 3 | good morning |
| 4 | thanks a lot |
| 5 | yo |
| 6 | how are you |
| 7 | what time is it |
| 8 | namaste |

## Why these are fair probes

- The HARD probes deliberately avoid the loud analytical cue words (`compare`, `design a`, `architecture`,
  `in depth`, …) that the keyword gist already catches — they are the *plainly-worded* hard questions that are
  exactly where keyword triage is blind (the whole reason `Nirnay` exists). Several still read MEDIUM/HARD to
  the gist (caught early); the rest are gist-SIMPLE and must be rescued by the ambiguity-driven escalation.
- The FAST probes are real openers (including an elongation, `hii`, and a Hindi greeting, `namaste`) and one
  short factual lookup (`what time is it`) — all under the 5-word floor or graded SIMPLE with nothing a
  re-check could upgrade, so they stay on the fast path (no escalation, no added latency).
