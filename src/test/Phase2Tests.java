import java.util.List;

/**
 * Phase 2 — Firing discipline: relevance-gated enrichment (docs/BRAIN-ROADMAP.md §B.2, §D Phase 2) tests.
 *
 * <p>Research anchors: <b>P5</b> "one priority field, read by all; relevance gates salience" (00-synthesis §5;
 * Part 15 — a single parietal priority map fuses salience with relevance, and a salient-but-irrelevant item is
 * actively suppressed); <b>P4</b> default-closed; Part 19 (the salience network / notification-hijack failure);
 * Part 06 (basal-ganglia select-one-inhibit-rest, the default veto); <b>P13</b> spend-where-it-pays (the EVC
 * seam). Verify-first (§E.1): these deterministic checks ship with the new fires()/relevance() logic and the
 * admit threshold/budget BEFORE they gate the live answer path.
 *
 * <p>Phase 2 intentionally CHANGES behaviour (unlike Phase 1's parity refactor): a faculty with nothing
 * relevant is silent; a loud-but-irrelevant one that fires is SUPPRESSED (not admitted); the trace shows every
 * suppressed item so false silence (the over-gating risk, §E.4) is visible, not invisible.
 */
public class Phase2Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    // ---------------------------------------------------------------------------------------------------
    // 1. Dhyaan — the one priority field is ACTIVE, plus the basal-ganglia selection + EVC seam.
    // ---------------------------------------------------------------------------------------------------

    /** The priority field (P5): salience × relevance, and URGENT affect enters it as a salience term (Manas →
     *  Dhyaan, scope item 3) so a genuinely urgent moment raises the whole field. */
    public static void dhyaan_field_active() {
        // URGENT raises salience, which (× a fixed relevance) raises the priority of the SAME contribution —
        // affect rides the priority field, not just the tone directive.
        double calm   = Dhyaan.salience("please summarise this", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        double urgent = Dhyaan.salience("I need this right now, hurry", Manas.Mood.URGENT, Vivek.Level.SIMPLE);
        check("dhyaan: URGENT affect raises the moment's salience", urgent > calm);
        check("dhyaan: URGENT raises a contribution's priority at fixed relevance",
                Dhyaan.priority(urgent, 0.5) > Dhyaan.priority(calm, 0.5));
    }

    /** Basal-ganglia select-one-inhibit-rest (Part 06): release the single top candidate, inhibit the rest;
     *  nothing clears the default veto when every score is ≤ 0. */
    public static void dhyaan_select_one() {
        check("dhyaan.selectOne: releases the single highest-priority candidate",
                Dhyaan.selectOne(new double[]{0.2, 0.9, 0.5}) == 1);
        check("dhyaan.selectOne: ties resolve to the first (deterministic)",
                Dhyaan.selectOne(new double[]{0.7, 0.7}) == 0);
        check("dhyaan.selectOne: an all-zero set clears nothing (default veto)",
                Dhyaan.selectOne(new double[]{0.0, 0.0}) == -1);
        check("dhyaan.selectOne: an empty/null set selects nothing",
                Dhyaan.selectOne(new double[]{}) == -1 && Dhyaan.selectOne(null) == -1);
        // rank: the ranked read-out of the field, highest first, stable on ties
        List<Integer> order = Dhyaan.rank(new double[]{0.3, 0.9, 0.6});
        check("dhyaan.rank: orders indices by priority, highest first",
                order.get(0) == 1 && order.get(1) == 2 && order.get(2) == 0);
    }

    /** The EVC seam (P13) — Phase 2 provides the hook (pure + tested); it is NOT wired into the live path yet
     *  (neuromodulation is Phase 5). Value of a re-check rises with stakes and with DOUBT. */
    public static void dhyaan_evc_seam() {
        check("dhyaan.evc: high stakes + low confidence → high value (spend)",
                Dhyaan.expectedValueOfControl(0.9, 0.1) > 0.7);
        check("dhyaan.evc: high confidence → ~no value (skip the check)",
                Dhyaan.expectedValueOfControl(0.9, 1.0) < 1e-9);
        check("dhyaan.evc: trivial stakes → ~no value even if unsure",
                Dhyaan.expectedValueOfControl(0.0, 0.0) < 1e-9);
        check("dhyaan.evc: inputs clamp to 0..1", Dhyaan.expectedValueOfControl(2.0, -1.0) == 1.0);
    }

    // ---------------------------------------------------------------------------------------------------
    // 2. The gate — relevance threshold + top-N budget + suppression, with lazy contribute.
    // ---------------------------------------------------------------------------------------------------

    /** A loud-but-irrelevant item that FIRES is SUPPRESSED at the gate (below the salience threshold), not
     *  admitted — and its expensive contribute() is never run (the gate decides before relaying). Part 15/19. */
    public static void gate_suppresses_loud_irrelevant() {
        LOUD_CONTRIBUTED[0] = false;
        Dwar.TurnContext t = new Dwar.TurnContext("q", false, false, Vivek.Level.SIMPLE, Manas.read("q"), 0.5);
        // salience 0.5: loud rel 0.10 → priority 0.05 (< 0.08 threshold); relevant rel 0.80 → 0.40 (admitted)
        Dwar.Enrichment loud = Dwar.enrichment("loud", x -> true, x -> 0.10,
                x -> { LOUD_CONTRIBUTED[0] = true; return Fresh.now("NOISE", "loud", 1.0); });
        Dwar.Enrichment relevant = Dwar.enrichment("rel", x -> true, x -> 0.80,
                x -> Fresh.now("SIGNAL", "rel", 1.0));

        Dwar.Admit a = Dwar.I.admit(t, List.of(loud, relevant), 5, 0.08);
        check("gate: a loud-but-irrelevant fired item is NOT admitted", !admittedOf(a, "loud"));
        check("gate: it is dispositioned 'suppressed' (not silent, not empty)", dispOf(a, "loud").equals("suppressed"));
        check("gate: a suppressed item's contribute() is never run (decide before relay)", !LOUD_CONTRIBUTED[0]);
        check("gate: the genuinely relevant item IS admitted (guard vs over-gating, §E.4)", admittedOf(a, "rel"));
        check("gate: only the relevant content reaches the turn", a.context.equals("SIGNAL"));
        check("gate: a suppressed item shows 'loud(S,0.10)' in the trace (false silence is visible)",
                a.trace.contains("loud(S,0.10)"));
        check("gate: the admitted item shows 'rel(A,' in the trace", a.trace.contains("rel(A,"));
    }

    /** The top-N budget: when more fire than the budget allows, only the top-priority survivors are released;
     *  the rest are SUPPRESSED (not merely out-competed) — basal-ganglia select, Part 06; Part 23 ignition. */
    public static void gate_budget_top_n() {
        Dwar.TurnContext t = new Dwar.TurnContext("q", false, false, Vivek.Level.SIMPLE, Manas.read("q"), 0.5);
        Dwar.Enrichment a = Dwar.enrichment("a", x -> true, x -> 0.90, x -> Fresh.now("A", "a", 1.0));
        Dwar.Enrichment b = Dwar.enrichment("b", x -> true, x -> 0.80, x -> Fresh.now("B", "b", 1.0));
        Dwar.Enrichment c = Dwar.enrichment("c", x -> true, x -> 0.70, x -> Fresh.now("C", "c", 1.0));

        Dwar.Admit r = Dwar.I.admit(t, List.of(a, b, c), 2, 0.08);   // budget 2, all clear the threshold
        check("gate.budget: the top-2 by priority are admitted", admittedOf(r, "a") && admittedOf(r, "b"));
        check("gate.budget: the lowest-priority survivor is suppressed by the budget", !admittedOf(r, "c"));
        check("gate.budget: the budgeted-out item is 'suppressed'", dispOf(r, "c").equals("suppressed"));
        check("gate.budget: admitted content keeps ORIGINAL order (a before b), not priority order",
                r.context.equals("AB"));
    }

    /** Lazy contribute frees a budget slot: an admitted-rank item that produces no content is recorded
     *  fired-but-empty and does NOT consume the budget, so the next-ranked candidate is released instead. */
    public static void gate_empty_frees_budget() {
        Dwar.TurnContext t = new Dwar.TurnContext("q", false, false, Vivek.Level.SIMPLE, Manas.read("q"), 0.5);
        Dwar.Enrichment top  = Dwar.enrichment("top",  x -> true, x -> 0.90, x -> Fresh.<String>none("top"));   // empty
        Dwar.Enrichment next = Dwar.enrichment("next", x -> true, x -> 0.50, x -> Fresh.now("NEXT", "next", 1.0));

        Dwar.Admit r = Dwar.I.admit(t, List.of(top, next), 1, 0.08);   // budget 1
        check("gate.lazy: the highest-ranked but EMPTY item is 'empty', not admitted", dispOf(r, "top").equals("empty"));
        check("gate.lazy: an empty item frees its slot so the next candidate is admitted", admittedOf(r, "next"));
        check("gate.lazy: the admitted content is the next candidate's", r.context.equals("NEXT"));
    }

    /** A faculty whose precondition is not met is SILENT (fired=false), not empty-injecting (acceptance #3). */
    public static void gate_unfired_is_silent() {
        Dwar.TurnContext t = new Dwar.TurnContext("q", false, false, Vivek.Level.SIMPLE, Manas.read("q"), 0.5);
        Dwar.Enrichment off = Dwar.enrichment("off", x -> false, x -> 0.9, x -> Fresh.now("X", "off", 1.0));
        Dwar.Admit r = Dwar.I.admit(t, List.of(off), 5, 0.08);
        check("gate.silent: an unfired faculty is not admitted", !admittedOf(r, "off"));
        check("gate.silent: it is dispositioned 'silent'", dispOf(r, "off").equals("silent"));
        check("gate.silent: it shows 'off(-)' in the trace", r.trace.contains("off(-)"));
    }

    // ---------------------------------------------------------------------------------------------------
    // 3. The real faculties — genuine preconditions + relevance, through the gate (acceptance #1/#2/#3).
    // ---------------------------------------------------------------------------------------------------

    /** Jagat: its world line appears ONLY on a situational question. On a factual lookup the live state has
     *  zero relevance → priority 0 → SUPPRESSED at the gate (salience-independent); on "what should I do now?"
     *  it is admitted with fresh data (acceptance #1 & #2, the in-app verification turns). */
    public static void jagat_situational_only() {
        check("jagat: a live-state question is situational", Jagat.isSituationalQuestion("what time is it"));
        check("jagat: 'what should I do now?' is situational", Jagat.isSituationalQuestion("what should I do now?"));
        check("jagat: 'what's next?' is situational", Jagat.isSituationalQuestion("what's next?"));
        check("jagat: a factual lookup is NOT situational", !Jagat.isSituationalQuestion("what is the capital of France"));
        check("jagat: a battery CONCEPT question is NOT situational", !Jagat.isSituationalQuestion("what is a battery made of"));

        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "47%", null));
        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, null, null, null);

        // factual turn (salience moderate) → Jagat SUPPRESSED (loud-but-irrelevant world line)
        Dwar.TurnContext factual = new Dwar.TurnContext(
                "what is the capital of France", false, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.5);
        Dwar.Admit f = Dwar.I.admit(factual, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        check("jagat: on a factual turn the world line is NOT admitted", !admittedOf(f, "jagat"));
        check("jagat: on a factual turn it is 'suppressed', not silent", dispOf(f, "jagat").equals("suppressed"));
        check("jagat: a factual turn admits NO '(Right now:' line", !f.context.contains("(Right now:"));
        check("jagat: the suppressed world line is visible in the trace", f.trace.contains("jagat(S,"));

        // even a HIGH-salience factual turn keeps it suppressed (relevance 0 → priority 0, salience-independent)
        Dwar.TurnContext hardFactual = new Dwar.TurnContext(
                "explain quicksort in full detail", false, false, Vivek.Level.HARD, Manas.read("x"), 0.95);
        check("jagat: a HIGH-salience factual turn STILL suppresses the world line (relevance gates, not salience)",
                !admittedOf(Dwar.I.admit(hardFactual, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD), "jagat"));

        // situational turn → Jagat ADMITTED with the live line
        Dwar.TurnContext situ = new Dwar.TurnContext(
                "what should I do now?", false, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.3);
        Dwar.Admit s = Dwar.I.admit(situ, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        check("jagat: on a situational turn the world line IS admitted", admittedOf(s, "jagat"));
        check("jagat: the situational turn carries the live '(Right now:' line", s.context.contains("(Right now:"));
        check("jagat: the admitted world line is trace-visible", s.trace.contains("jagat(A,"));

        Jagat.I.injectForTest(null);
        Dwar.I.clearChannels();
    }

    /** Sankalp fires ONLY on a live thread; Hetu only on a causal question; both silent otherwise (acceptance
     *  #1 & #3). Antara fires only with a profile (null faculty here → silent — the profile precondition is
     *  unit-tested separately in antara_profile_precondition). */
    public static void preconditions_sankalp_hetu() {
        Sankalp.I.clear();
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "", null));
        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, null, null, null);

        Dwar.TurnContext causalNoThread = new Dwar.TurnContext(
                "what is the capital of France", false, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.5);
        Dwar.Admit a = Dwar.I.admit(causalNoThread, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        check("sankalp: with NO live thread it is silent (fired=false), not empty-injecting",
                a.trace.contains("sankalp(-)"));
        check("hetu: on a NON-causal question it is silent", a.trace.contains("hetu(-)"));

        // a live thread → Sankalp fires and (relevance 0.70) is admitted
        Sankalp.I.observe("plan the ISRO mars mission budget and timeline");
        if (!Sankalp.I.focus().isEmpty()) {
            Dwar.Admit b = Dwar.I.admit(causalNoThread, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
            check("sankalp: with a LIVE thread it fires and is admitted", admittedOf(b, "sankalp"));
            check("sankalp: the admitted thread is trace-visible", b.trace.contains("sankalp(A,"));
        }
        Sankalp.I.clear();
        Jagat.I.injectForTest(null);
        Dwar.I.clearChannels();
    }

    /** Antara's cheap precondition: no profile → silent (hasProfile() false, matching read()'s own gate);
     *  a built-up profile → it fires. Acceptance #1 "Antara only with a profile" (Part 15 user-model). */
    public static void antara_profile_precondition() throws Exception {
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("antara-phase2", ".txt");
        try {
            Antara a = new Antara(tmp);
            check("antara: a fresh profile has no model yet (hasProfile=false)", !a.hasProfile());
            // build three established topics (FAMILIAR_MIN is the per-topic threshold read() uses)
            for (int i = 0; i < 10; i++) { a.note("kubernetes helm charts"); a.note("rust borrow checker"); a.note("postgres query planner"); }
            check("antara: after repeated exposure a profile exists (hasProfile=true)", a.hasProfile());

            // through the gate: the adapter fires only with a profile
            Dwar.TurnContext t = new Dwar.TurnContext(
                    "how does the rust borrow checker work", false, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.5);
            List<Dwar.Enrichment> withProfile = Enrich.standard(null, null, a, null, null, null);
            boolean fired = firedOf(Dwar.I.admit(t, withProfile, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD), "antara");
            check("antara: with a profile the theory-of-mind adapter fires", fired);

            Antara empty = new Antara(java.nio.file.Files.createTempFile("antara-empty", ".txt"));
            List<Dwar.Enrichment> noProfile = Enrich.standard(null, null, empty, null, null, null);
            boolean firedEmpty = firedOf(Dwar.I.admit(t, noProfile, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD), "antara");
            check("antara: with NO profile it stays silent (not empty-injecting)", !firedEmpty);
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
            Dwar.I.clearChannels();
        }
    }

    // ---------------------------------------------------------------------------------------------------
    // 4. Kaal reads time through Dwar (scope item 3) + the always-fresh clock channel.
    // ---------------------------------------------------------------------------------------------------

    /** Dwar.now() is the one clock faculties read "now" from (BRAIN-ROADMAP §B.1), always fresh. Kaal.capture
     *  sources its parse clock through it, so the stored due-time tracks the gate's clock, not a private one. */
    public static void kaal_time_via_dwar() {
        Fresh<Long> nowA = Dwar.I.now();
        check("dwar.now: returns a present reading", nowA.present());
        check("dwar.now: is always fresh (age ~0, well within any horizon)", !nowA.stale(1_000));
        check("dwar.now: tracks the wall clock", Math.abs(nowA.value() - System.currentTimeMillis()) < 1_000);
        check("dwar.now: sourced as the clock", nowA.source().equals("clock"));

        // Kaal.capture now reads its clock through Dwar; a relative reminder still parses to a future due-time.
        java.nio.file.Path tmp;
        try { tmp = java.nio.file.Files.createTempFile("kaal-phase2", ".txt"); }
        catch (Exception e) { check("kaal: temp file", false); return; }
        try {
            Kaal k = new Kaal(tmp);
            String reply = k.capture("remind me to call mom in 10 minutes");
            check("kaal: a reminder captured via the Dwar clock confirms", reply != null && reply.contains("10 minute"));
            check("kaal: the captured intent is pending", k.pending() == 1);
            check("kaal: a non-reminder falls through (null)", k.capture("what is the capital of France") == null);
        } finally {
            try { java.nio.file.Files.deleteIfExists(tmp); } catch (Exception ignored) {}
        }
    }

    // ---- helpers (args, so TestRunner does not invoke them as test methods) ----

    private static final boolean[] LOUD_CONTRIBUTED = {false};

    private static boolean admittedOf(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c.admitted;
        return false;
    }

    private static boolean firedOf(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c.fired;
        return false;
    }

    private static String dispOf(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c.disposition;
        return "absent";
    }
}
