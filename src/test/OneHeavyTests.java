import java.util.List;

/**
 * OFFLINE "one heavy at a time" — the pure decision {@link OllamaModels#toReleaseForHeavy} and the
 * {@code VYOM_OFFLINE_ONE_HEAVY} flag (default ON, reversible). A COMPLEX offline turn must never let a SMALL local
 * model (the 7B proposer / 7B triage) sit resident when the HEAVY 30B loads; this releases the small model first,
 * deterministically, and NEVER evicts a warm heavy before a small (L3: a cold heavy reload costs 5–20 s).
 *
 * No lambdas / no zero-arg helpers (TestRunner invokes every static no-arg method as a test): every helper takes a
 * parameter, and each test sets its own flag/OURS state and restores it.
 */
public class OneHeavyTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String HEAVY = "vyom-think:30b";
    private static final String SMALL = "qwen2.5:7b";
    private static final String SMALL2 = "vyom-fast-trained:3b";
    private static final String EMBED = "nomic-embed-text:latest";

    /** set the flag for the span of one test; returns the previous value so it can be restored. */
    static String setFlag(String v) {
        String prev = System.getProperty("VYOM_OFFLINE_ONE_HEAVY");
        if (v == null) System.clearProperty("VYOM_OFFLINE_ONE_HEAVY"); else System.setProperty("VYOM_OFFLINE_ONE_HEAVY", v);
        return prev;
    }
    static void restoreFlag(String prev) {
        if (prev == null) System.clearProperty("VYOM_OFFLINE_ONE_HEAVY"); else System.setProperty("VYOM_OFFLINE_ONE_HEAVY", prev);
    }

    public static void flag_default_on() {
        String prev = setFlag(null);
        try { check("one-heavy default ON", OllamaModels.oneHeavyEnabled()); }
        finally { restoreFlag(prev); }
    }

    public static void flag_off_values() {
        String prev = setFlag("0");
        try {
            check("one-heavy flag '0' => off", !OllamaModels.oneHeavyEnabled());
            setFlag("off");   check("one-heavy flag 'off' => off", !OllamaModels.oneHeavyEnabled());
            setFlag("false"); check("one-heavy flag 'false' => off", !OllamaModels.oneHeavyEnabled());
            setFlag("no");    check("one-heavy flag 'no' => off", !OllamaModels.oneHeavyEnabled());
            setFlag("1");     check("one-heavy flag '1' => on", OllamaModels.oneHeavyEnabled());
        } finally { restoreFlag(prev); }
    }

    /** the core case: incoming HEAVY, a resident SMALL that is OURS -> the small is released. */
    public static void heavy_evicts_resident_small() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SMALL);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(SMALL));
            check("heavy load releases our resident 7B", rel.contains(SMALL) && rel.size() == 1);
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** a SMALL incoming model never triggers a release (only a HEAVY load does). */
    public static void small_incoming_releases_nothing() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SMALL2);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(SMALL, false, List.of(SMALL2));
            check("small incoming => no release", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** ONE-DIRECTIONAL: a warm HEAVY is never evicted to make room for another heavy load. */
    public static void never_evicts_warm_heavy() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(HEAVY);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(HEAVY));
            check("warm heavy never evicted by a heavy load", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** embeddings stay (semantic recall needs them offline too). */
    public static void keeps_embeddings() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(EMBED);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(EMBED));
            check("embedding model kept when a heavy loads", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** a model someone else loaded into a shared server is never touched. */
    public static void never_touches_not_ours() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();   // SMALL is NOT noted as ours
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(SMALL));
            check("not-ours small never evicted", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** online (cloudPrimary) is a complete no-op — this never touches the cloud/online path. */
    public static void noop_online() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SMALL);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, true, List.of(SMALL));
            check("online => no release (cloud path untouched)", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** flag OFF is a complete no-op (reversible). */
    public static void noop_when_flag_off() {
        String prev = setFlag("off");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SMALL);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(SMALL));
            check("flag off => no release", rel.isEmpty());
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }

    /** the real COMPLEX-turn resident set: 7B proposer + an embedding, 30B chair incoming -> only the 7B is freed. */
    public static void complex_turn_handoff() {
        String prev = setFlag("1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SMALL);
        OllamaModels.noteOurs(EMBED);
        try {
            List<String> rel = OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(SMALL, EMBED));
            check("COMPLEX handoff frees 7B only, keeps embeddings", rel.equals(List.of(SMALL)));
        } finally { restoreFlag(prev); OllamaModels.forgetForTest(); }
    }
    // ---- the fast-tier warmer must not re-pin the 3B under a heavy turn (Powertrain.holdWarm) ----

    public static void warmer_holds_during_a_turn() {
        check("warmer holds while a user turn is in flight", Powertrain.holdWarm(true, true, List.of()));
    }

    public static void warmer_holds_while_heavy_resident() {
        check("warmer holds while the 30B is resident", Powertrain.holdWarm(true, false, List.of(EMBED, HEAVY)));
        check("warmer runs when only small/embedding models are resident", !Powertrain.holdWarm(true, false, List.of(EMBED, SMALL2)));
        check("warmer runs when nothing is resident", !Powertrain.holdWarm(true, false, List.of()));
        check("warmer null-safe", !Powertrain.holdWarm(true, false, null));
    }

    public static void warmer_flag_off_never_holds() {
        check("one-heavy OFF: warmer never holds (old behaviour) — busy", !Powertrain.holdWarm(false, true, List.of(HEAVY)));
        check("one-heavy OFF: warmer never holds — heavy resident", !Powertrain.holdWarm(false, false, List.of(HEAVY)));
    }
}
