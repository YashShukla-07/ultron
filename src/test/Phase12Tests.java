/**
 * Phase 12 — Perception depth: vision & hearing into the gate (BRAIN-ROADMAP §D Phase 12). Perceptual channels
 * (Karna hearing, Netra vision) publish {@code Fresh<T>} percepts to {@link Dwar} carrying their CAPTURE-TIME age,
 * so the ONE Freshness Contract withholds a stale frame and a percept is never asserted as "now" without its age.
 *
 * <p><b>Brain basis.</b> Sensory cortices + the ventral ("what", recognition) / dorsal ("where/how", action-guidance)
 * streams, Part 13; salience-driven reorienting, Part 19. The gate's freshness withholding is the Phase-1/§B.1
 * contract (BRAIN-AUDIT #8), here exercised by real exteroceptive percepts.
 */
public class Phase12Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static Dwar.TurnContext turn(String q) {
        return new Dwar.TurnContext(q, false, false, Vivek.classify(q), Manas.read(q),
                                    Dhyaan.salience(q, Manas.read(q), Vivek.classify(q)));
    }
    private static Dwar.Contribution of(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c;
        return null;
    }
    private static Dwar.Admit admit(String q) {
        return Dwar.I.admit(turn(q), Enrich.standard(null, null, null, null, null, null), 6, Dwar.ADMIT_THRESHOLD);
    }

    // ---- a freshly-heard tone is admitted as a percept, carrying its capture age (never asserted as "now") ----
    static void heardTone_freshPerceptAdmittedWithCaptureAge() {
        Karna.clearForTest();
        long now = System.currentTimeMillis();
        Karna.heardAtForTest(Karna.Tone.STRESSED, now);          // just heard this instant
        Dwar.Admit a = admit("i really need this working");
        Dwar.Contribution k = of(a, "karna");
        check("p12 hear: a fresh heard tone fires + is admitted", k != null && k.fired && k.admitted);
        check("p12 hear: it reaches the turn as a percept", a.context.toLowerCase().contains("heard tone: stressed"));
        check("p12 hear: the percept carries its real CAPTURE time (tSensed), not 'now'",
              k != null && k.datum != null && k.datum.tSensed() == now);
        Karna.clearForTest();
    }

    // ---- a stale frame is WITHHELD at the gate, never asserted as current ----
    static void heardTone_staleFrameWithheldAtGate() {
        Karna.clearForTest();
        long old = System.currentTimeMillis() - 60_000;         // heard a minute ago — past KARNA_HZ
        Karna.heardAtForTest(Karna.Tone.STRESSED, old);
        Dwar.Admit a = admit("hello");
        Dwar.Contribution k = of(a, "karna");
        check("p12 hear: a stale tone still FIRED (it was heard)...", k != null && k.fired);
        check("p12 hear: ...but is WITHHELD at the gate (disposition 'stale')", k != null && "stale".equals(k.disposition) && !k.admitted);
        check("p12 hear: a stale percept never reaches the turn as current", !a.context.toLowerCase().contains("heard tone"));
        Karna.clearForTest();
    }

    // ---- no tone heard (a text turn) → the perceptual channel is silent (no false percept) ----
    static void heardTone_neutralIsSilent() {
        Karna.clearForTest();                                    // NEUTRAL, nothing heard
        Dwar.Admit a = admit("hello");
        Dwar.Contribution k = of(a, "karna");
        check("p12 hear: no tone heard → the channel does not fire (silent)", k != null && !k.fired && "silent".equals(k.disposition));
        check("p12 hear: nothing perceptual reaches a text turn", !a.context.toLowerCase().contains("heard tone"));
    }

    // ---- a salient tone outranks a steady one (salience-weighting for Part 19 reorienting) ----
    static void heardTone_salientOutranksSteady() {
        Karna.clearForTest();
        long now = System.currentTimeMillis();
        Karna.heardAtForTest(Karna.Tone.EXCITED, now);
        double salient = of(admit("tell me about it"), "karna").relevance;
        Karna.clearForTest();
        Karna.heardAtForTest(Karna.Tone.CALM, now);
        double steady = of(admit("tell me about it"), "karna").relevance;
        check("p12 hear: a salient tone (EXCITED) outranks a steady one (CALM) in relevance", salient > steady);
        Karna.clearForTest();
    }
}
