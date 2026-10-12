/**
 * The offline HEAVY local model (the 30B) must never be abandoned while it is still producing tokens. Measured live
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

    public static void heavy_local_budget_outlasts_measured_chair() {
        String prev = set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", null);
        try {
            // The budgets are now FIRST-TOKEN + STALL (OllamaCall): a model still producing tokens is never cut off, so
            // the measured 199–223 s chair can't be abandoned by a total timeout any more.
            check("small local model: 3 min to its first token", AiRouter.localBudget(SEVEN).firstTokenMs() == 180_000);
            check("3B: 3 min to its first token", AiRouter.localBudget(THREE).firstTokenMs() == 180_000);
            check("heavy 30B: 6 min to its first token (cold load + prompt eval under pressure)",
                    AiRouter.localBudget(HEAVY).firstTokenMs() == 360_000);
            check("a stall (no token) is bounded separately (90 s default)", AiRouter.localBudget(HEAVY).stallMs() == 90_000);
            check("heavy: a runaway ceiling far above its slowest healthy answer (20 min)", AiRouter.localBudget(HEAVY).ceilingMs() == 1_200_000);
            check("small: a runaway ceiling of 4 min (a healthy 3B/7B always finishes well inside it)",
                    AiRouter.localBudget(SEVEN).ceilingMs() == 240_000 && AiRouter.localBudget(THREE).ceilingMs() == 240_000);
            check("router local calls cap their output (a looping model is stopped by Ollama itself)", AiRouter.routerNumPredict() == 2048);
            set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", "200000");
            check("VYOM_OLLAMA_HEAVY_TIMEOUT_MS tunes the heavy first-token budget", AiRouter.localBudget(HEAVY).firstTokenMs() == 200_000);
            check("...and never a small model's", AiRouter.localBudget(SEVEN).firstTokenMs() == 180_000);
            set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", "junk");
            check("unparseable override → the 6 min default", AiRouter.localBudget(HEAVY).firstTokenMs() == 360_000);
        } finally { set("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", prev); }
    }
}
