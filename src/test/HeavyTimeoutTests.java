/**
 * The offline HEAVY local model (the 30B) must get a request budget that outlasts its measured work. Measured live
 * (docs/latency-baseline.md "Offline RAM diet"): the 30B planner took 193 s and the 30B chair 158 s on the M3/16 GB,
 * and the old fixed 3-minute client timeout abandoned both at 180.1 s / 180.2 s — Ollama aborted the generation and
 * the turn shipped the 7B draft (factually wrong on the B-tree/LSM question) after burning ~6 minutes of 30B compute.
 * Pure, off-network. No lambdas / no zero-arg helpers.
 */
public class HeavyTimeoutTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String HEAVY = "vyom-think:30b";
    private static final String SEVEN = "qwen2.5:7b";
    private static final String THREE = "vyom-fast-trained:3b";

    static String set(String key, String v) {
        String prev = System.getProperty(key);
        if (v == null) System.clearProperty(key); else System.setProperty(key, v);
        return prev;
    }

    public static void heavy_local_timeout_outlasts_measured_chair() {
        String prev = set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", null);
        try {
            check("small local model keeps the 3 min timeout", AiRouter.localTimeout(SEVEN).toMinutes() == 3);
            check("3B keeps the 3 min timeout", AiRouter.localTimeout(THREE).toMinutes() == 3);
            check("heavy 30B timeout > the measured 223 s chair (8 min)", AiRouter.localTimeout(HEAVY).toMinutes() == 8
                    && AiRouter.localTimeout(HEAVY).toSeconds() > 223);
            set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", "180000");
            check("VYOM_OLLAMA_HEAVY_TIMEOUT_MS overrides the heavy budget", AiRouter.localTimeout(HEAVY).toMillis() == 180000);
            check("...and never touches a small model", AiRouter.localTimeout(SEVEN).toMinutes() == 3);
            set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", "junk");
            check("unparseable override → the 8 min default", AiRouter.localTimeout(HEAVY).toMinutes() == 8);
        } finally { set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", prev); }
    }
}
