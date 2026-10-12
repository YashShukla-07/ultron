/**
 * The user's order — keep pressure on the laptop low: a HEAVY local model is never STARTED loading while memory
 * pressure is already critical (measured: loading the ~13 GB 30B on 16 GB drives pressure critical; starting it when
 * another app already holds the memory freezes the Mac). Offline + heavy + not resident + critical twice ⇒ refuse
 * (the caller falls back to its lighter path). Everything else is admitted unchanged. Probe injected; no lambdas.
 */
public class HeavyAdmissionTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static java.util.function.IntSupplier fixed(final int level) {
        return new java.util.function.IntSupplier() { public int getAsInt() { return level; } };
    }

    public static void heavy_is_refused_only_under_critical_pressure() {
        java.util.function.IntSupplier prev = OllamaModels.pressureProbe;
        String prevUrl = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:9");   // no resident models (dead port) — never the shared ollama
        try {
            OllamaModels.pressureProbe = fixed(4);
            check("admission: OFFLINE + heavy + critical pressure → refused", !OllamaModels.admitHeavy("vyom-think:30b", false));
            check("admission: a small model is always admitted, even under critical pressure", OllamaModels.admitHeavy("qwen2.5:7b", false));
            check("admission: ONLINE (cloud is the brain) → never blocks a local call", OllamaModels.admitHeavy("vyom-think:30b", true));
            OllamaModels.pressureProbe = fixed(2);
            check("admission: warn pressure → admitted (only critical blocks)", OllamaModels.admitHeavy("vyom-think:30b", false));
            OllamaModels.pressureProbe = fixed(1);
            check("admission: normal pressure → admitted", OllamaModels.admitHeavy("vyom-think:30b", false));
            OllamaModels.pressureProbe = fixed(4);
            System.setProperty("VYOM_HEAVY_ADMISSION", "0");
            check("admission: VYOM_HEAVY_ADMISSION=0 → old behaviour (always admitted)", OllamaModels.admitHeavy("vyom-think:30b", false));
        } finally {
            System.clearProperty("VYOM_HEAVY_ADMISSION");
            OllamaModels.pressureProbe = prev;
            if (prevUrl == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prevUrl);
        }
    }
}
