import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * ONLINE FAST-FAIL (docs/latency-baseline.md §A1.1) — stop paying for dead cloud stages every turn.
 * Verify-first contract for the four quality-NEUTRAL fixes:
 *   1. a HARD failure (404/402/401) benches the model (skipped next turns); a 413 records a per-model SIZE
 *      ceiling only (a smaller prompt still fits) — never a bench;
 *   2. {@link AiRouter#anyAvailable} is the health-aware panel check Bodh/Samiksha use to SKIP a dead stage;
 *   3. everything is reversible: VYOM_ONLINE_FASTFAIL=0 restores the pre-fix behaviour (no bench, no ceiling,
 *      anyAvailable optimistically true).
 * All off-network: no live call is made — {@link CloudModel#noteHardStatusForTest} drives the status handling,
 * and availability is read directly. The live before/after per-stage times are in docs/latency-baseline.md §A1.2.
 */
public class OnlineFastFailTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static void fastFail(String v) {
        if (v == null) System.clearProperty("VYOM_ONLINE_FASTFAIL");
        else System.setProperty("VYOM_ONLINE_FASTFAIL", v);
    }

    /** a keyed CloudModel with a throwaway key, isolated to this test (property cleared by the caller). The public
     *  factories are the only way to build one (ctors are private); each maps to a distinct provider env key. */
    private static CloudModel keyed(String envKey) {
        System.setProperty(envKey, "test-key");
        switch (envKey) {
            case "MISTRAL_API_KEY":    return CloudModel.mistralOf("probe", "m");
            case "OPENROUTER_API_KEY": return CloudModel.orOf("probe", "m");
            default:                   return CloudModel.groqOf("probe", "m");   // GROQ_API_KEY
        }
    }

    static void hard_4xx_benches_the_model() {
        fastFail(null);
        CloudModel c = keyed("GROQ_API_KEY");
        try {
            check("hardfail: a fresh keyed model is available", c.available());
            c.noteHardStatusForTest(404, "plan this");
            check("hardfail: a 404 (model gone) benches it", !c.available());
            check("hardfail: the bench is long but bounded (> 1 min remaining)", c.cooldownRemainingMs() > 60_000);
        } finally { System.clearProperty("GROQ_API_KEY"); }
    }

    static void hard_402_and_401_bench_too() {
        fastFail(null);
        CloudModel c402 = keyed("MISTRAL_API_KEY");
        CloudModel c401 = keyed("OPENROUTER_API_KEY");
        try {
            c402.noteHardStatusForTest(402, "x");   // out of credits
            c401.noteHardStatusForTest(401, "x");   // bad/stale key
            check("hardfail: 402 out-of-credits benches", !c402.available());
            check("hardfail: 401 bad-key benches", !c401.available());
        } finally { System.clearProperty("MISTRAL_API_KEY"); System.clearProperty("OPENROUTER_API_KEY"); }
    }

    static void too_big_413_is_a_size_ceiling_not_a_bench() {
        fastFail(null);
        CloudModel c = keyed("GROQ_API_KEY");
        try {
            String big = "a".repeat(9000);
            c.noteHardStatusForTest(413, big);
            check("413: the model is NOT benched (a smaller prompt may fit)", c.available());
            check("413: a prompt at/over the ceiling is skipped", !c.fitsPrompt(9000));
            check("413: a prompt over the ceiling is skipped", !c.fitsPrompt(12000));
            check("413: a SMALLER prompt still goes through", c.fitsPrompt(2000));
            check("413: the ceiling is the observed size", c.tooBigChars() == 9000);
            c.noteHardStatusForTest(413, "a".repeat(5000));   // a smaller 413 tightens the ceiling
            check("413: a smaller 413 lowers the ceiling", c.tooBigChars() == 5000);
            c.noteHardStatusForTest(413, "a".repeat(8000));   // a larger 413 does NOT raise it
            check("413: a larger 413 does not loosen the ceiling", c.tooBigChars() == 5000);
        } finally { System.clearProperty("GROQ_API_KEY"); }
    }

    static void transient_5xx_does_not_bench() {
        fastFail(null);
        CloudModel c = keyed("GROQ_API_KEY");
        try {
            c.noteHardStatusForTest(503, "x");   // provider hiccup -> Prahari's 3-strike handles it, not a bench
            check("transient: a 503 does not bench the model", c.available());
            check("transient: a 503 sets no size ceiling", c.tooBigChars() == Integer.MAX_VALUE);
        } finally { System.clearProperty("GROQ_API_KEY"); }
    }

    static void fastfail_off_restores_old_behaviour() {
        fastFail("0");
        CloudModel c = keyed("GROQ_API_KEY");
        try {
            c.noteHardStatusForTest(404, "x");
            c.noteHardStatusForTest(413, "a".repeat(9000));
            check("off: a 404 does NOT bench when fast-fail is off", c.available());
            check("off: a 413 records no ceiling when fast-fail is off", c.tooBigChars() == Integer.MAX_VALUE);
            check("off: fitsPrompt is always true when fast-fail is off", c.fitsPrompt(99999));
        } finally { System.clearProperty("GROQ_API_KEY"); fastFail(null); }
    }

    private static AiRouter router(List<CloudModel> clouds) throws Exception {
        Path tmp = Files.createTempFile("brain", ".txt");   // test seam: never touch the real brain.txt
        AiRouter r = new AiRouter(tmp);
        for (CloudModel c : clouds) r.addCloud(c);
        return r;
    }

    static void anyAvailable_reports_a_live_panel() throws Exception {
        fastFail(null);
        System.setProperty("GROQ_API_KEY", "k1"); System.setProperty("MISTRAL_API_KEY", "k2");
        try {
            CloudModel a = CloudModel.groqOf("a", "m");
            CloudModel b = CloudModel.mistralOf("b", "m");
            AiRouter r = router(List.of(a, b));
            check("panel: a fully-keyed panel is available", r.anyAvailable(List.of("a", "b")));
            a.noteHardStatusForTest(404, "x");   // one dies
            check("panel: still available while ONE member is live", r.anyAvailable(List.of("a", "b")));
            b.noteHardStatusForTest(402, "x");   // the last one dies
            check("panel: a fully-dead panel is NOT available", !r.anyAvailable(List.of("a", "b")));
            check("panel: an unknown name is not available", !r.anyAvailable(List.of("nope")));
        } finally { System.clearProperty("GROQ_API_KEY"); System.clearProperty("MISTRAL_API_KEY"); }
    }

    static void anyAvailable_ignores_prahari_advisory_down() throws Exception {
        // QUALITY-NEUTRAL: the skip must match what the stage's call path actually tries. askClouds ignores Prahari
        // and askCloudsRace falls back past it, so a Prahari-DOWN-but-available model is still callable — the panel
        // check must NOT treat it as dead (that would skip a stage that could have answered). Only a benched model
        // (429/hard-4xx -> available()==false) counts as unavailable.
        fastFail(null);
        System.setProperty("GROQ_API_KEY", "k1");
        try {
            CloudModel a = CloudModel.groqOf("a", "m");
            AiRouter r = router(List.of(a));
            r.setHealth(new ModelHealth() {
                public boolean usable(String model) { return false; }       // Prahari advises DOWN...
                public void observe(String model, boolean ok, long ms) {}
            });
            check("panel: a Prahari-DOWN but AVAILABLE model still counts (askClouds would try it)",
                    r.anyAvailable(List.of("a")));
            a.noteHardStatusForTest(404, "x");   // ...now it's truly benched (available()==false)
            check("panel: a benched model does NOT count", !r.anyAvailable(List.of("a")));
        } finally { System.clearProperty("GROQ_API_KEY"); }
    }

    static void anyAvailable_optimistic_when_fastfail_off() throws Exception {
        fastFail("0");
        System.setProperty("GROQ_API_KEY", "k1");
        try {
            CloudModel a = CloudModel.groqOf("a", "m");
            AiRouter r = router(List.of(a));
            a.noteHardStatusForTest(404, "x");   // a no-op while fast-fail is off
            check("off: anyAvailable is optimistically true (no skipping)", r.anyAvailable(List.of("a")));
        } finally { System.clearProperty("GROQ_API_KEY"); fastFail(null); }
    }
}
