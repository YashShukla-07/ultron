/**
 * Phase 3 — Triage as hierarchy: fast gist, escalate only hard cases (docs/BRAIN-ROADMAP.md §D Phase 3, §B.2,
 * §E.2/§E.3).
 *
 * <p>Research anchors: <b>P9</b> "fast gist then recurrent refinement — spend depth only on ambiguous input"
 * (00-synthesis §9; Part 12 PFC hierarchy of control); <b>P13</b> / Part 11 ACC — conflict-triggered control
 * and the Expected Value of Control ("spend control where it pays", never wrap every answer). Verify-first
 * (§E.1): these deterministic checks ship with the escalation-trigger + upgrade-only logic BEFORE it gates the
 * live answer path.
 *
 * <p>What Phase 3 adds, and what these tests pin:
 * <ol>
 *   <li>the escalation from the cheap gist (Vivek) to the model-checked re-triage (Nirnay) is EXPLICIT and
 *       AMBIGUITY-driven ({@code Nirnay.decide}), never a keyword — and TRACEABLE (reason + EVC);</li>
 *   <li>the decision is at exact parity with the previous {@code worthAsking}, so behaviour is unchanged;</li>
 *   <li>Nirnay's re-triage is upgrade-only (never shallower / less grounded) — the safety invariant;</li>
 *   <li>a clean EVC seam ({@code Nirnay.escalationThreshold}) exists but is unwired: stakes change the recorded
 *       EVC, never WHETHER a turn escalates;</li>
 *   <li>a labelled false-SIMPLE probe set measures the acceptance (no silent false-SIMPLE; fast tier intact).</li>
 * </ol>
 */
public class Phase3Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    // ---------------------------------------------------------------------------------------------------
    // 1. The escalation trigger is explicit, ambiguity-driven (not a keyword), and traceable.
    // ---------------------------------------------------------------------------------------------------

    /** P9 / Part 11: escalate only on ambiguity (the cheap pass couldn't confidently place a substantial ask);
     *  a greeting, a payload, or an already-settled deep+fresh verdict never escalate. The REASON is explicit. */
    public static void escalation_reasons_are_explicit() {
        // false-SIMPLE: substantial ask the gist graded SIMPLE -> escalate, reason names the ambiguity.
        Nirnay.Escalation fs = Nirnay.decide("is this the right way to structure my app",
                Vivek.Level.SIMPLE, false, 0.5);
        check("phase3: false-SIMPLE escalates with the ambiguity reason",
                fs.escalate() && "ambiguity:false-simple".equals(fs.reason()));
        // under-read: graded some depth but freshness/exact depth still open -> escalate, different reason.
        Nirnay.Escalation ur = Nirnay.decide("tell me if my approach to handling errors here is sound",
                Vivek.Level.MEDIUM, false, 0.5);
        check("phase3: under-read escalates with its own ambiguity reason",
                ur.escalate() && "ambiguity:under-read".equals(ur.reason()));
        // no-escalate reasons
        check("phase3: a greeting is trivial (no escalation)",
                !Nirnay.decide("hey there", Vivek.Level.SIMPLE, false, 0.0).escalate()
             && "trivial".equals(Nirnay.decide("hey there", Vivek.Level.SIMPLE, false, 0.0).reason()));
        check("phase3: a null/blank goal is trivial",
                "trivial".equals(Nirnay.decide(null, Vivek.Level.SIMPLE, false, 0.0).reason())
             && "trivial".equals(Nirnay.decide("   ", Vivek.Level.SIMPLE, false, 0.0).reason()));
        check("phase3: an over-long payload does not escalate",
                "payload".equals(Nirnay.decide("x".repeat(Nirnay.MAX_CHARS + 1), Vivek.Level.SIMPLE, false, 0.9).reason()));
        check("phase3: an already deep+grounded verdict is settled (nothing to upgrade)",
                "settled".equals(Nirnay.decide("compare options", Vivek.Level.HARD, true, 0.9).reason())
             && !Nirnay.decide("compare options", Vivek.Level.HARD, true, 0.9).escalate());
    }

    /** The trigger is NOT a keyword table: an ambiguity reason, not any HARD_WORD cue, is what escalates a
     *  plainly-worded hard question (none of these carry compare/design/architecture/in-depth). */
    public static void escalation_is_not_keyword_driven() {
        String[] plain = {
            "is my plan for rolling this out actually safe",
            "would it be smarter to split this service into two",
            "i can't decide between rewriting it or patching what we have"
        };
        boolean allAmbiguity = true;
        for (String p : plain) {
            Nirnay.Escalation e = Nirnay.decide(p, Vivek.classify(p), Grounding.needsFresh(p), 0.5);
            if (!e.escalate() || !e.reason().startsWith("ambiguity")) allAmbiguity = false;
        }
        check("phase3: plainly-worded hard questions escalate on an ambiguity signal (no keyword cue)", allAmbiguity);
    }

    /** The one LAP triage token (in-app verification): shows the gist, the final level, escalate?, why, evc. */
    public static void triage_trace_line() {
        Nirnay.Escalation e = Nirnay.decide("is this the right way to structure my app",
                Vivek.Level.SIMPLE, false, 0.5);
        String up = Nirnay.traceLine(Vivek.Level.SIMPLE, Vivek.Level.HARD, e);
        check("phase3: triage line shows the gist->final escalation with its reason + evc",
                up.contains("gist=SIMPLE") && up.contains("HARD") && up.contains("escalate=true")
             && up.contains("ambiguity:false-simple") && up.contains("evc="));
        Nirnay.Escalation ne = Nirnay.decide("hey there", Vivek.Level.SIMPLE, false, 0.0);
        String flat = Nirnay.traceLine(Vivek.Level.SIMPLE, Vivek.Level.SIMPLE, ne);
        check("phase3: a non-escalated turn's triage line shows no level step and escalate=false",
                flat.contains("escalate=false") && flat.contains("trivial") && !flat.contains("→"));
    }

    // ---------------------------------------------------------------------------------------------------
    // 2. Parity: the explicit decision reproduces the previous worthAsking exactly (behaviour unchanged).
    // ---------------------------------------------------------------------------------------------------

    public static void escalation_parity_with_worthAsking() {
        Object[][] cases = {
            {"hey there", Vivek.Level.SIMPLE, false},
            {"thanks", Vivek.Level.SIMPLE, false},
            {"is this the right way to structure my app", Vivek.Level.SIMPLE, false},
            {"compare the latest framework options in depth", Vivek.Level.HARD, true},
            {null, Vivek.Level.SIMPLE, false},
            {"   ", Vivek.Level.SIMPLE, false},
            {"x".repeat(Nirnay.MAX_CHARS + 1), Vivek.Level.SIMPLE, false},
            {"tell me if my approach to handling errors here is sound", Vivek.Level.MEDIUM, false},
            {"would it be smarter to split this service into two", Vivek.Level.SIMPLE, true},
        };
        boolean parity = true, stakesIndependent = true;
        for (Object[] c : cases) {
            String g = (String) c[0];
            Vivek.Level lv = (Vivek.Level) c[1];
            boolean fr = (boolean) c[2];
            boolean want = Nirnay.worthAsking(g, lv, fr);
            if (Nirnay.decide(g, lv, fr, 0.0).escalate() != want) parity = false;
            // the EVC seam must not gate: stakes 0.0 vs 0.9 never change WHETHER it escalates.
            if (Nirnay.decide(g, lv, fr, 0.9).escalate() != Nirnay.decide(g, lv, fr, 0.0).escalate())
                stakesIndependent = false;
        }
        check("phase3: decide().escalate() is at exact parity with worthAsking (behaviour unchanged)", parity);
        check("phase3: stakes never change WHETHER a turn escalates (EVC seam unwired)", stakesIndependent);
    }

    // ---------------------------------------------------------------------------------------------------
    // 3. The safety invariant: Nirnay's re-triage is UPGRADE-ONLY (never shallower / never less grounded).
    // ---------------------------------------------------------------------------------------------------

    public static void nirnay_upgrade_only_invariant() {
        Vivek.Level[] bases = Vivek.Level.values();                 // SIMPLE, MEDIUM, HARD, GOD_TIER
        String[] saidLv = {"SIMPLE", "MEDIUM", "HARD", "WHATEVER", ""};
        String[] saidFr = {"YES", "NO", "MAYBE", ""};
        boolean neverShallower = true, neverUngrounded = true;
        for (Vivek.Level base : bases) {
            for (boolean f : new boolean[]{false, true}) {
                for (String lv : saidLv) {
                    for (String fr : saidFr) {
                        Nirnay.Read r = Nirnay.parse("LEVEL=" + lv + " FRESH=" + fr, base, f);
                        if (Nirnay.rank(r.level()) < Nirnay.rank(base)) neverShallower = false; // never lower the tier
                        if (f && !r.fresh()) neverUngrounded = false;                            // never turn fresh off
                    }
                }
            }
        }
        check("phase3: re-triage never makes an answer shallower than the gist", neverShallower);
        check("phase3: re-triage never turns grounding off", neverUngrounded);
        // and it CAN upgrade (the point of the whole thing)
        check("phase3: a model HARD verdict upgrades a gist-SIMPLE turn",
                Nirnay.parse("LEVEL=HARD FRESH=YES", Vivek.Level.SIMPLE, false).level() == Vivek.Level.HARD
             && Nirnay.parse("LEVEL=HARD FRESH=YES", Vivek.Level.SIMPLE, false).fresh());
    }

    // ---------------------------------------------------------------------------------------------------
    // 4. The EVC seam (deliverable 3): present, pure, tested — but unwired (recorded, not gating).
    // ---------------------------------------------------------------------------------------------------

    public static void evc_seam_present_but_unwired() {
        check("phase3: the escalation threshold is the neutral seam constant",
                Nirnay.escalationThreshold() == Nirnay.ESCALATION_THRESHOLD);
        String q = "is my plan for rolling this out actually safe";
        Nirnay.Escalation lo = Nirnay.decide(q, Vivek.Level.SIMPLE, false, 0.1);
        Nirnay.Escalation hi = Nirnay.decide(q, Vivek.Level.SIMPLE, false, 0.9);
        check("phase3: the recorded EVC rises with stakes (the Phase-5 plug point)", hi.evc() > lo.evc());
        check("phase3: both still escalate — stakes feed the EVC, not the decision",
                lo.escalate() && hi.escalate());
    }

    // ---------------------------------------------------------------------------------------------------
    // 5. The labelled false-SIMPLE probe set — the measurable acceptance (docs/.../phase3-probe-set.md).
    // ---------------------------------------------------------------------------------------------------

    /** Plainly-worded, self-contained hard questions that must NOT stay on the SIMPLE fast path. Kept in sync
     *  with docs/brain-research/phase3-probe-set.md (this test is the source of truth). */
    private static final String[] HARD_PROBES = {
        "is this the right way to structure my app",
        "i keep second-guessing whether my data model even makes sense",
        "tell me if my approach to handling errors here is sound",
        "would it be smarter to split this service into two",
        "i'm not sure the abstraction i picked will hold up as we grow",
        "does it make sense to cache this or am i overthinking it",
        "help me reason about whether to migrate off the current database",
        "i can't decide between rewriting it or patching what we have",
        "is my plan for rolling this out actually safe",
        "walk through whether this design will scale to a million users",
        "what's the cleanest way to model a recurring subscription",
        "think carefully about the tradeoffs of my caching strategy",
    };
    /** genuine greetings / trivial turns that must stay SIMPLE and must NOT escalate. */
    private static final String[] FAST_PROBES = {
        "hii", "hey there", "good morning", "thanks a lot", "yo", "how are you", "what time is it", "namaste",
    };

    public static void false_simple_probe_set() {
        int gistSimple = 0, silent = 0;
        for (String p : HARD_PROBES) {
            Vivek.Level g = Vivek.classify(p);
            boolean esc = Nirnay.decide(p, g, Grounding.needsFresh(p), 0.5).escalate();
            boolean keptOut = (g != Vivek.Level.SIMPLE) || esc;   // caught by the gist, or rescued by escalation
            if (g == Vivek.Level.SIMPLE) gistSimple++;
            if (!keptOut) silent++;
        }
        int fastBad = 0;
        for (String p : FAST_PROBES) {
            Vivek.Level g = Vivek.classify(p);
            boolean esc = Nirnay.decide(p, g, Grounding.needsFresh(p), 0.5).escalate();
            if (g != Vivek.Level.SIMPLE || esc) fastBad++;
        }
        check("phase3: no HARD probe is a silent false-SIMPLE (rate no worse than today)", silent == 0);
        check("phase3: every FAST probe stays on the fast tier (SIMPLE, no escalation)", fastBad == 0);
        System.out.println("PHASE3 probe set — HARD=" + HARD_PROBES.length
                + " gist-false-SIMPLE=" + gistSimple
                + " rescued-by-escalation=" + (gistSimple - silent)
                + " silent=" + silent
                + " | FAST=" + FAST_PROBES.length + " stayed-fast=" + (FAST_PROBES.length - fastBad));
    }
}
