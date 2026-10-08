# Phase 14 — Long-horizon personalization (COMPLETE)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 14 (goal: `Antara` + `Smriti` + staged `Manthan` + `Gyan` compound a
persistent, evolving user-model over weeks — Vyom genuinely learns Yash's patterns/preferences/context and adapts,
without losing the self/other wall / deliverables: a durable user-model that consolidation grows + prunes;
preferences/patterns feed depth + tone + proactivity; strictly separate from the self-model (`Antahkarana`/`Atma`),
never echoing the user / acceptance: over a simulated multi-week run the user-model measurably sharpens (better
anticipation) while staying bounded + accurate; self/other separation tests still hold; no confident fabrication).
§E.1 (invariants — suite green, reversible, no regression).

**Dossiers:** `15-parietal-attention.md` / `18-default-mode-network.md` (theory of mind — the dedicated user-model,
separate from the self-hub); `08-hippocampus-mtl.md` (complementary learning systems — fast episodic capture, slow
consolidation); `21-sleep-consolidation.md` / `22-homeostasis.md` (SHY / Turrigiano — "selective strengthen + global
downscale that spares the strongest", "multiplicative rescale preserves content").

**Depends on:** Phase 6 (consolidation / the SHY `Vismriti` math + the Manthan DOWNSCALE stage), 8 (learning turned up),
11 (self-repair keeps the model clean). **Branch:** `feat/f1-powertrain`. **Did NOT touch `VyomUI.java`.**

> Thesis: the user-model stops being a monotonic all-time accumulation and becomes a LIVING model of Yash — it grows
> from what he keeps engaging and is PRUNED in the sleep cycle so abandoned interests fade, so over weeks it sharpens
> onto his current patterns while staying bounded + accurate. It stays firmly on the OTHER side of the self/other wall.

## What was built
- **`Antara.downscale(factor)`** — SHY consolidation of the topic profile (the same `Vismriti` contract the other
  stores use): a gentle proportional decay that SPARES the strongest (recurring) interests and PRUNES a topic that has
  decayed away. An interest Yash returns to is re-noted in waking and stays established; one he abandons fades below
  `FAMILIAR_MIN` and out. Atomic + persisted, like `note`. (`note` already grows + caps the profile — the grow side.)
- **Wired into the sleep cycle:** `Manthan` gains an `Antara` organ (`setAntara`, set in `VyomCore` beside the other
  consolidation organs) and calls `antara.downscale(factor)` in `stageDownscale`, alongside the PlanCache/Playbook
  renormalisation — gated the same way (once per waking period, ACh-tuned factor). The trace gains `usermodel-pruned=N`.

## Acceptance status — MET (phase complete)
- **Multi-week run sharpens + stays bounded + accurate** — ✅ a 6-"week" simulation (recurring interests re-noted each
  week, a different one-off each week, a consolidation pass per week) leaves the recurring interests sharply
  established (better anticipation: an established area gets the "be concise" depth directive, a genuinely new one gets
  "explain from the ground up"), while early one-offs have faded out of the profile — bounded, not accreted.
- **Self/other separation holds** — ✅ the user-model holds Yash's topics (OTHER); the self-model (`Antahkarana.report`)
  never echoes them — the wall from Phase 7 (the report reads only self-state) is intact.
- **No confident fabrication** — ✅ a thin profile stays silent (`read` returns ""), never inventing a specific.

**Suite:** 2253 passed, 0 failed (baseline 2237 + 16). **Reversible:** `factor >= 1` is a no-op; the SHY dials are the
Phase-6 ones (`Vismriti.DOWNSCALE_FACTOR`, ACh-tuned); the grow side (`note`) is unchanged.

## Honest follow-ups (disclosed)
- **Feeds depth today; tone + proactivity are a lighter touch.** The user-model drives answer DEPTH (the `antara`
  gate: concise on an established area, ground-up on a new one) and, indirectly, Gyan's gap-research priority. A
  DIRECT feed into tone (a learned style preference) and proactivity (offering on an established interest) is a
  disclosed follow-up — the durable, consolidating model those would read from is what Phase 14 delivers.
- **Topic-level model.** `Antara` models Yash by TOPIC frequency (what he engages, how much). Richer pattern/
  preference structure (time-of-day, answer-length preference) would build on the same grow+prune spine.
- **Deferred to the Mac checklist** (live-only): over real sessions, confirm `app.log`'s `downscale: … usermodel-pruned=N`
  and that the established set tracks real recent interests.
