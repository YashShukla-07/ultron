import java.util.List;

/**
 * Phase 1 — Dwar thalamic relay + gate (docs/BRAIN-ROADMAP.md §C.1, §D Phase 1) tests.
 *
 * Research anchors: P4 "gate everything; be default-closed" and P2's single freshness-enforcement point
 * (00-synthesis §4, §2); Part 05 (thalamus — relay + gate, the relay holds no cache); Part 23 (ignition —
 * what enters the workspace goes through the gate); P5 "one priority field; relevance gates salience"
 * (Dhyaan.priority, Part 15). Verify-first (§E.1): these deterministic checks ship with the contract, before
 * it is trusted in the answer path. Phase 1 is wiring-not-firing, so the gate admits exactly what fired before.
 */
public class Phase1Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    /** The channel freshness mechanism — the single enforcement point (P2; Part 05: the relay drops a stale
     *  datum). A fresh datum passes; a stale one is re-sampled if it has a probe, or WITHHELD at the gate. */
    public static void dwar_channels() {
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();

        // fresh within horizon -> passes through unchanged
        Dwar.I.publish("t.fresh", Fresh.now("hi", "src", 1.0));
        Fresh<String> f = Dwar.I.read("t.fresh", 60_000);
        check("dwar: a fresh datum passes the gate", f.present() && "hi".equals(f.value()));
        check("dwar: a fresh read is dispositioned 'fresh'", Dwar.I.disposition("t.fresh").equals("fresh"));

        // stale + re-sampler -> re-sampled at the gate (refresh-on-demand)
        Dwar.I.publish("t.bat", Fresh.at("50%", now - 100_000, "pmset", 0.9),
                () -> Fresh.now("90%", "pmset(resampled)", 0.95));
        Fresh<String> r = Dwar.I.read("t.bat", 15_000);
        check("dwar: a stale datum with a probe is re-sampled", r.present() && "90%".equals(r.value()));
        check("dwar: the re-sampled datum carries the resampled source", "pmset(resampled)".equals(r.source()));
        check("dwar: a re-sampled read is dispositioned 'resampled'", Dwar.I.disposition("t.bat").equals("resampled"));

        // stale + NO re-sampler -> WITHHELD at the gate (default-closed — the deliberately-stale channel demo)
        Dwar.I.publish("t.stale", Fresh.at("x", now - 100_000, "demo", 0.5));
        Fresh<String> w = Dwar.I.read("t.stale", 15_000);
        check("dwar: a stale datum with no probe is WITHHELD at the gate", !w.present());
        check("dwar: a withheld read is dispositioned 'withheld@gate'", Dwar.I.disposition("t.stale").equals("withheld@gate"));

        // forceResample refreshes regardless of staleness (acute relevance, e.g. a power question)
        Dwar.I.publish("t.force", Fresh.now("old", "s", 1.0), () -> Fresh.now("new", "s2", 1.0));
        Fresh<String> fr = Dwar.I.forceResample("t.force");
        check("dwar: forceResample refreshes even a fresh datum", fr.present() && "new".equals(fr.value()));

        // an unpublished channel reads as absent (no reading invented)
        check("dwar: an unknown channel reads absent", !Dwar.I.read("t.none", 1_000).present());
        Dwar.I.clearChannels();
    }

    /** The gate — default-closed, PARITY-tuned (Phase 1). Admits only a fired, content-bearing contribution;
     *  a silent faculty and a fired-but-empty one are both withheld; order is preserved; a throwing enrichment
     *  degrades to silent (offline-degradation, §E.1); the faculty-trace carries every faculty. */
    public static void dwar_gate() {
        Dwar.TurnContext t = new Dwar.TurnContext("q", false, false, Vivek.Level.SIMPLE, Manas.read("q"), 0.5);

        Dwar.Enrichment silent  = Dwar.enrichment("sil", x -> false, x -> 0.9, x -> Fresh.now("NO", "sil", 1.0));
        Dwar.Enrichment empty   = Dwar.enrichment("emp", x -> true,  x -> 0.5, x -> Fresh.<String>none("emp"));
        Dwar.Enrichment first   = Dwar.enrichment("one", x -> true,  x -> 0.8, x -> Fresh.now("AAA", "one", 1.0));
        Dwar.Enrichment second  = Dwar.enrichment("two", x -> true,  x -> 0.4, x -> Fresh.now("BBB", "two", 1.0));
        Dwar.Enrichment boom    = Dwar.enrichment("bad", x -> true,  x -> 0.5, x -> { throw new RuntimeException("x"); });

        Dwar.Admit a = Dwar.I.admit(t, List.of(silent, empty, first, second, boom), Integer.MAX_VALUE);

        check("dwar.admit: default-closed — a silent faculty is not admitted", !admittedOf(a, "sil"));
        check("dwar.admit: a fired-but-empty faculty is not admitted", !admittedOf(a, "emp"));
        check("dwar.admit: a fired, content-bearing faculty is admitted", admittedOf(a, "one") && admittedOf(a, "two"));
        check("dwar.admit: a throwing enrichment degrades to silent (no crash)", !admittedOf(a, "bad"));
        check("dwar.admit: admitted content concatenates in order", a.context.equals("AAABBB"));
        check("dwar.admit: silent shows '-' in the trace", a.trace.contains("sil(-)"));
        check("dwar.admit: fired-but-empty shows '(E)' in the trace", a.trace.contains("emp(E)"));
        check("dwar.admit: admitted shows '(A,...)' in the trace", a.trace.contains("one(A,"));
        check("dwar.admit: the trace is a bracketed list", a.trace.startsWith("[") && a.trace.endsWith("]"));
    }

    /** Dhyaan owns the one priority field (P5): salience × relevance, clamped. Phase 1 records it for the
     *  trace; it does not suppress yet. */
    public static void dhyaan_priority() {
        check("dhyaan: priority = salience × relevance", Math.abs(Dhyaan.priority(0.8, 0.5) - 0.40) < 1e-9);
        check("dhyaan: a zero term zeroes the field", Dhyaan.priority(0.0, 0.9) == 0.0);
        check("dhyaan: inputs clamp to 0..1 (no overflow)", Math.abs(Dhyaan.priority(2.0, 2.0) - 1.0) < 1e-9);
        check("dhyaan: negative inputs clamp to 0", Dhyaan.priority(-1.0, 0.5) == 0.0);
    }

    /** Jagat routes the battery (the bug field) through the gate — the single freshness-enforcement point.
     *  A fresh cached battery passes the gate unchanged (no pmset re-sample on a non-power question), and the
     *  line keeps its Phase-0 shape. (The re-sample / withhold moves are proven on stub channels above, so this
     *  stays deterministic and never shells out to pmset.) */
    public static void jagat_gated_line() {
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        // a FRESH cached battery (sensed now) + a non-power question -> the gate passes it without re-sampling
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "47%", null));
        String line = Jagat.I.gatedLine("what is the capital of France");
        check("jagat.gatedLine: produces the ambient line", line.startsWith("(Right now:"));
        check("jagat.gatedLine: carries the fresh battery value", line.contains("battery 47%"));
        check("jagat.gatedLine: a fresh battery is NOT age-labelled", !line.contains("(as of"));
        check("jagat.gatedLine: battery freshness was enforced AT THE GATE (fresh)",
                Dwar.I.disposition(Jagat.BAT_CHANNEL).equals("fresh"));
        check("jagat.gatedLine: the trace can read the resolved battery datum",
                Jagat.I.lastGateBattery() != null && "47%".equals(Jagat.I.lastGateBattery().value()));
        Jagat.I.injectForTest(null);
        Dwar.I.clearChannels();
    }

    /** The AskTool wiring via Enrich: the ambient set fires only on a non-casual, non-grounded turn; a greeting
     *  reflex (casual) and a grounded synthesis both leave the gate closed for the ambient faculties. The
     *  faculty-trace names every one of the ten faculties every turn (so a should-have-fired silence is visible). */
    public static void enrich_wiring() {
        Sankalp.I.clear();
        Chetana.I.clear();
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        // battery "" -> cached absent -> no pmset shell-out; the Jagat line is still non-blank (time only)
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "", null));
        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, null, null, null);
        check("enrich: the standard set is twelve context faculties (ten + Phase 12 Karna hearing + Netra vision)", ens.size() == 12);

        // NORMAL turn: Jagat fires (ambient, non-casual), its line enters the turn
        Dwar.TurnContext normal = new Dwar.TurnContext(
                "what is the capital of France", false, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.5);
        Dwar.Admit a = Dwar.I.admit(normal, ens, Integer.MAX_VALUE);
        check("enrich: on a normal turn Jagat's world line is admitted", a.context.contains("(Right now:"));
        check("enrich: Jagat shows admitted in the trace", a.trace.contains("jagat(A,"));
        check("enrich: the trace names all ten faculties", tenNamed(a.trace));

        // PARITY — order + separator. With a live Sankalp thread, Sankalp (#3) must sit ABOVE Jagat (#4) with
        // the exact "\n" separator the old successive-prepends produced (intent + "\n" + world + "\n" + task).
        Sankalp.I.observe("plan the ISRO mars mission budget and timeline");
        String intent = Sankalp.I.forPrompt();
        if (!intent.isBlank()) {
            Dwar.Admit p = Dwar.I.admit(normal, ens, Integer.MAX_VALUE);
            // Sankalp (#3) sits DIRECTLY above Jagat (#4) with the exact "\n" separator the old prepends gave
            // (intent + "\n" + world). Other faculties above Sankalp (e.g. a real Sambandh edge) are fine — the
            // claim is the adjacency, which is what the old successive-prepend order produced.
            check("enrich: PARITY — Sankalp sits directly above Jagat with the old separator",
                    p.context.contains(intent + "\n(Right now:"));
            check("enrich: PARITY — the context block ends with a trailing newline (as the old frags did)",
                    p.context.endsWith("\n"));
        }
        Sankalp.I.clear();

        // CASUAL reflex: the ambient faculties are gated out (the greeting fix) — no world line
        Dwar.TurnContext casual = new Dwar.TurnContext(
                "hii", false, true, Vivek.Level.SIMPLE, Manas.read("hii"), 0.2);
        Dwar.Admit c = Dwar.I.admit(casual, ens, Integer.MAX_VALUE);
        check("enrich: a casual greeting admits NO world line", !c.context.contains("(Right now:"));
        check("enrich: Jagat is silent on a casual turn", c.trace.contains("jagat(-)"));

        // GROUNDED synthesis: every mind faculty stays closed (answer strictly from data)
        Dwar.TurnContext grounded = new Dwar.TurnContext(
                "SEARCH RESULTS: ...", true, false, Vivek.Level.SIMPLE, Manas.read("x"), 0.5);
        Dwar.Admit g = Dwar.I.admit(grounded, ens, Integer.MAX_VALUE);
        check("enrich: a grounded turn admits no context", g.context.isEmpty());
        check("enrich: Jagat is silent on a grounded turn", g.trace.contains("jagat(-)"));

        Jagat.I.injectForTest(null);
        Sankalp.I.clear();
        Chetana.I.clear();
        Dwar.I.clearChannels();
    }

    /**
     * BEHAVIOUR PARITY on the 11-turn regression set (docs/brain-research/regression-turns.md; Roadmap §E.3).
     * Phase 1 changed HOW context reaches a turn, not WHAT fires — so every deterministic firing decision per
     * turn must be unchanged: casual (reflex → skips enrichment), greeting, tier, liveState, and the world line
     * (now admitted through the gate instead of hard-injected — skipped for a reflex, present otherwise). The
     * Jagat-admitted column IS the "world line injected" column, decided by the gate.
     */
    public static void regression_parity() {
        Sankalp.I.clear();
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "", null));
        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, null, null, null);

        // {question, casual, greeting, tier, liveState, worldLineAdmitted}
        Object[][] rows = {
            {"hii",                      true,  true,  "SIMPLE",  false, false},
            {"heya",                     true,  true,  "SIMPLE",  false, false},
            {"helloo there",             true,  true,  "SIMPLE",  false, false},
            {"good evening",             true,  true,  "SIMPLE",  false, false},
            {"am I charging?",           false, false, "NORMAL",  true,  true },
            {"what's my battery level",  false, false, "NORMAL",  true,  true },
            {"what time is it",          false, false, "NORMAL",  true,  true },
            {"am I online right now",    false, false, "NORMAL",  true,  true },
            {"what is a battery made of",false, false, "NORMAL",  false, true },
            {"explain quicksort",        false, false, "COMPLEX", false, true },
            {"what is the capital of France", false, false, "NORMAL", false, true},
        };
        for (Object[] r : rows) {
            String q = (String) r[0];
            boolean grounded = AskTool.looksGrounded(q);
            boolean casual   = !grounded && FastRouter.isCasualChat(q);
            check("parity[" + q + "]: casual",    casual == (Boolean) r[1]);
            check("parity[" + q + "]: greeting",  FastRouter.isGreeting(q) == (Boolean) r[2]);
            check("parity[" + q + "]: tier",      FastRouter.complexity(q).name().equals(r[3]));
            check("parity[" + q + "]: liveState", Jagat.isLiveStateQuestion(q) == (Boolean) r[4]);
            Dwar.TurnContext tc = new Dwar.TurnContext(q, grounded, casual, Vivek.Level.SIMPLE, Manas.read(q), 0.3);
            boolean worldAdmitted = admittedOf(Dwar.I.admit(tc, ens, Integer.MAX_VALUE), "jagat");
            check("parity[" + q + "]: world line via the gate", worldAdmitted == (Boolean) r[5]);
        }
        Jagat.I.injectForTest(null);
        Dwar.I.clearChannels();
    }

    // ---- helpers (args, so TestRunner does not invoke them as test methods) ----

    private static boolean admittedOf(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c.admitted;
        return false;
    }

    private static boolean tenNamed(String trace) {
        for (String n : new String[]{"antahkarana", "sambandh", "sankalp", "jagat", "antara",
                                      "arc", "prerna", "hetu", "episodic", "atma"})
            if (!trace.contains(n + "(")) return false;
        return true;
    }
}
