import java.util.List;

/**
 * VYOM_FAST_OLLAMA_MODEL — the opt-in lighter fast brain (e.g. vyom-fast-trained:3b-q4). Unset must be
 * byte-identical to the old SIMPLE roster; set, the opt-in model answers first and today's list stays behind it.
 * Pure, off-network. No lambdas / no zero-arg helpers.
 */
public class FastModelSettingTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static String set(String v) {
        String prev = System.getProperty("VYOM_FAST_OLLAMA_MODEL");
        if (v == null) System.clearProperty("VYOM_FAST_OLLAMA_MODEL"); else System.setProperty("VYOM_FAST_OLLAMA_MODEL", v);
        return prev;
    }

    public static void unset_is_the_old_roster() {
        String prev = set(null);
        try {
            check("fast model unset → vyom-fast-trained:3b", "vyom-fast-trained:3b".equals(Ai.fastModel()));
            check("fast model unset → the old SIMPLE roster, byte-identical",
                    Ai.simpleRoster().equals(List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b")));
            set("  ");
            check("blank setting → the old roster", Ai.simpleRoster().equals(List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b")));
            set("vyom-fast-trained:3b");
            check("setting = the default tag → the old roster (no duplicate)",
                    Ai.simpleRoster().equals(List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b")));
        } finally { set(prev); }
    }

    public static void opt_in_model_leads_with_old_fallbacks() {
        String prev = set(" vyom-fast-trained:3b-q4 ");
        try {
            check("opt-in fast model is trimmed", "vyom-fast-trained:3b-q4".equals(Ai.fastModel()));
            check("opt-in fast model leads, today's roster behind it",
                    Ai.simpleRoster().equals(List.of("vyom-fast-trained:3b-q4", "vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b")));
            set("qwen2.5:7b");
            check("an opt-in already in the roster is not duplicated",
                    Ai.simpleRoster().equals(List.of("qwen2.5:7b", "vyom-fast-trained:3b", "vyom-fast:3b")));
        } finally { set(prev); }
    }
}
