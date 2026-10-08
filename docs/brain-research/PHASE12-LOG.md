# Phase 12 — Perception depth: vision & hearing into the gate (COMPLETE)

**Roadmap:** docs/BRAIN-ROADMAP.md §D Phase 12 (goal: wire `Netra` (vision) and `Karna` (prosody) through `Dwar` with
the Freshness Contract (aged percepts), and let a salient perceptual event reorient (the Phase-7 mode switch) — real
exteroception, gated / deliverables: perceptual channels publish `Fresh<T>` to `Dwar`; recognition vs action-guidance
split; a salient visual/audio event raises salience and can reorient; percepts carry capture-time age / acceptance: a
stale frame is re-captured/withheld at the gate; a salient perceptual event is a visible reorient in the trace;
perception never asserted as "now" without its age). §E.1 (invariants — suite green, reversible, no regression).

**Dossiers:** `13-sensory-cortices.md` — the **ventral "what" (recognition)** vs **dorsal "where/how" (action-guidance)**
streams; `19-brain-networks-switching.md` §10 — "a dedicated, transient switch that reassigns control on salient
change" (salience-driven reorienting). The gate's freshness-withholding is the Phase-1/§B.1 Freshness Contract
(BRAIN-AUDIT #8), here driven by real exteroceptive percepts.

**Depends on:** Phases 1–2 (the gate + firing discipline), 7 (the mode arbiter / reorient). **Branch:**
`feat/f1-powertrain`. **Did NOT touch `VyomUI.java`.**

> Thesis: hearing and sight become first-class PERCEPTS that flow through the one gate with their capture-time age —
> admitted while fresh, withheld when stale, never asserted as "now" — and a salient perceptual change reorients
> attention. Silent/parity on a text turn with no percept.

## Increment 12.1 — hearing (`Karna`) as an aged percept
`Karna` gains `lastHeardTone()`/`lastHeardAt()` (the raw percept + its capture time) + test seams; the existing Manas
mood-blend path is untouched. `Enrich` adds a **`karna`** channel: a non-neutral tone heard in the user's last
utterance is contributed with `tSensed = lastHeardAt`, horizon `VYOM_KARNA_HZ` (15 s). The gate admits a freshly-heard
tone (carrying its age), WITHHOLDS a stale one (disposition `stale`), and is silent on a text turn (NEUTRAL). A salient
tone (STRESSED/EXCITED) scores higher relevance (auditory "what" stream, Part 13). **9 tests.**

## Increment 12.2 — vision (`Netra`) as an aged percept
`Netra` retains its last visual percept (the recognition "what" / ventral stream) with a capture time, set when
`see()` returns. `Enrich` adds a **`netra`** channel with QUESTION-AWARE relevance (Part 15 §11 "relevance gates
salience"): `0.80` only when the turn refers to vision/the screen, a sub-threshold `0.05` floor otherwise (priority =
salience × relevance, so a recent screenshot never leaks into an unrelated turn), horizon `VYOM_NETRA_HZ` (60 s). A
fresh frame on a visual turn is admitted carrying its capture age; on an unrelated turn it is SUPPRESSED (fired, below
the admit line); past `NETRA_HZ` it is WITHHELD (stale) and re-captured. The dorsal "where/how" action-guidance stream
is a documented follow-up — the current Q&A vision produces recognition only. **8 tests.**

## Increment 12.3 — a salient perceptual event reorients (visible in the trace)
The ONSET of a salient tone (`Karna.heard(STRESSED|EXCITED)` — a sharp change in HOW the user sounds) fires the
Phase-7 arbiter as a salient external interrupt (`Dwar.I.arbitrate(idle, salient=true)` → **REORIENT**, logged `MODE
…→reorient` and shown in `modeTrace`). **Edge-triggered** (only on the transition INTO salience) so a sustained
stressed voice reorients ONCE, not a thrash; a steady tone (CALM/TIRED/NEUTRAL) never reorients. Wired at the real
perception point (`Karna.heard`, called by `VaaniEar`), so a voice turn that sounds stressed shows a visible transient
reorient before the turn engages — the way a sudden sight or sound grabs attention. **4 tests** (reorient on a salient
tone; trace shows it; steady tone silent; sustained tone fires once).

## Acceptance status — MET (phase complete)
- **A stale frame is re-captured/withheld at the gate** — ✅ both `karna` and `netra` percepts past their horizon are
  withheld (disposition `stale`), never admitted.
- **A salient perceptual event is a visible reorient in the trace** — ✅ a salient heard tone → REORIENT in
  `modeTrace`/`app.log`.
- **Perception never asserted as "now" without its age** — ✅ every percept carries its real `tSensed` (capture time).

**Suite:** 2227 passed, 0 failed (baseline 2206 + 21). **Reversible:** `VYOM_KARNA_HZ` / `VYOM_NETRA_HZ` tune the
horizons; a text turn with no percept is silent (parity); the reorient only fires on the onset of a salient tone.

## Honest follow-ups (disclosed)
- The **dorsal "where/how" action-guidance** vision stream (live coordinates/affordances) is not produced by the
  current Q&A vision — recognition only. A future seam when vision gains spatial output.
- A salient **visual** change (not just audio) reorienting is not wired — Netra is on-demand Q&A, with no continuous
  frame diff to detect a salient visual event; audio (prosody onset) is the live salient-percept trigger for now.
- **Deferred to the Mac checklist** (live-only): speak a stressed utterance and confirm `app.log` shows `MODE
  …→reorient` + the heard-tone percept in the turn.
