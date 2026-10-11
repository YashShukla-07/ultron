import java.util.ArrayList;
import java.util.List;

/**
 * VYOM_LOCAL_DEBATE_ONE_HEAVY — an offline DEBATED turn runs on ONE big local model: the heavy chair (30B) also writes
 * the proposal, and Nirnay's offline triage uses a model that is already resident, so a COMPLEX offline turn never
 * loads the 7B. Flag OFF must be byte-identical to the old path (same models, same prompts, same order).
 *
 * Off-network: a recording AiRouter subclass stands in for Ollama, and VYOM_OLLAMA_URL points at a dead port so the
 * /api/ps residency probe sees nothing. No lambdas / no zero-arg helpers (TestRunner invokes every static no-arg
 * method as a test): every helper takes a parameter and each test restores the properties it sets.
 */
public class LocalDebateOneHeavyTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String HEAVY = "vyom-think:30b";
    private static final String SEVEN = "qwen2.5:7b";
    private static final String THREE = "vyom-fast-trained:3b";
    private static final String EMBED = "nomic-embed-text:latest";
    private static final String DEAD = "http://127.0.0.1:9";

    /** A router that records every local call and answers from a script: "" for any model in {@code failing}. */
    static final class Rec extends AiRouter {
        final List<String> models = new ArrayList<>();
        final List<String> prompts = new ArrayList<>();
        final List<String> failing = new ArrayList<>();
        final String reply;
        Rec(java.nio.file.Path brain, String reply) { super(brain); this.reply = reply; }
        @Override public String askModel(String model, String prompt) {
            models.add(model); prompts.add(prompt);
            return failing.contains(model) ? "" : reply + " [" + model + "]";
        }
        @Override public boolean online() { return false; }
    }

    static Rec rec(String reply) {
        try { return new Rec(java.nio.file.Files.createTempFile("vyom-brain", ".txt"), reply); }
        catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    /** set a system property for one test; returns the previous value. */
    static String set(String key, String v) {
        String prev = System.getProperty(key);
        if (v == null) System.clearProperty(key); else System.setProperty(key, v);
        return prev;
    }

    // ---- the flag --------------------------------------------------------------------------------------------

    public static void flag_default_and_values() {
        String prev = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", null);
        try {
            check("local-debate one-heavy: unset => shipped default",
                    OllamaModels.localDebateOneHeavy() == OllamaModels.LOCAL_DEBATE_ONE_HEAVY_DEFAULT);
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0");     check("one-heavy debate '0' => off", !OllamaModels.localDebateOneHeavy());
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "off");   check("one-heavy debate 'off' => off", !OllamaModels.localDebateOneHeavy());
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "false"); check("one-heavy debate 'false' => off", !OllamaModels.localDebateOneHeavy());
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "no");    check("one-heavy debate 'no' => off", !OllamaModels.localDebateOneHeavy());
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1");     check("one-heavy debate '1' => on", OllamaModels.localDebateOneHeavy());
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", prev); }
    }

    // ---- Bodh.localBodh ----------------------------------------------------------------------------------------

    /** flag OFF: exactly the old sequence — the 7B proposes, the 30B chairs, with the old prompts byte-for-byte. */
    public static void off_is_byte_identical_old_debate() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("draft");
            String q = "Compare B-tree and LSM-tree storage engines for a write-heavy time-series database";
            String out = new Bodh(r).localBodh(q, "");
            String proposal = "draft [" + SEVEN + "]";
            check("OFF: models = [7B proposer, 30B chair]", r.models.equals(List.of(SEVEN, HEAVY)));
            check("OFF: proposer prompt is the old proposePrompt", r.prompts.get(0).equals(Bodh.proposePrompt(q, "", "")));
            check("OFF: chair prompt is the old judgePrompt over the 7B draft",
                    r.prompts.get(1).equals(Bodh.judgePrompt(q, proposal, "", "", "")));
            check("OFF: verdict is the chair's", ("draft [" + HEAVY + "]").equals(out));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** flag ON: the 30B drafts AND chairs — the 7B is never asked; prompts are the same builders. */
    public static void on_heavy_drafts_and_chairs() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("draft");
            String q = "Walk through how TCP congestion control reacts to packet loss";
            String out = new Bodh(r).localBodh(q, "flow");
            check("ON: models = [30B, 30B] (no 7B)", r.models.equals(List.of(HEAVY, HEAVY)));
            check("ON: the 30B's draft uses the same proposePrompt", r.prompts.get(0).equals(Bodh.proposePrompt(q, "flow", "")));
            check("ON: the chair reviews the 30B's draft",
                    r.prompts.get(1).equals(Bodh.judgePrompt(q, "draft [" + HEAVY + "]", "", "", "flow")));
            check("ON: verdict returned", out != null && out.startsWith("draft"));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** flag ON, the heavy can't draft and is NOT resident (missing/unreachable) → the old small proposers still run. */
    public static void on_heavy_missing_falls_back_to_small_proposers() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("draft");
            r.failing.add(HEAVY);
            String out = new Bodh(r).localBodh("Explain how a write-ahead log gives crash recovery", "");
            check("ON + heavy missing: falls back to the 7B proposer", r.models.size() >= 2 && r.models.get(1).equals(SEVEN));
            check("ON + heavy missing: answer is the 7B draft (chair failed too)", ("draft [" + SEVEN + "]").equals(out));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** the residency check the fallback relies on: canonical names, embeddings irrelevant, null-safe. */
    public static void residency_compare_is_canonical() {
        check("isResident: exact tag", OllamaModels.isResident(HEAVY, List.of(EMBED, HEAVY)));
        check("isResident: untagged ↔ :latest", OllamaModels.isResident("vyom", List.of("vyom:latest")));
        check("isResident: absent", !OllamaModels.isResident(HEAVY, List.of(EMBED, SEVEN)));
        check("isResident: null-safe", !OllamaModels.isResident(HEAVY, null) && !OllamaModels.isResident(null, List.of(HEAVY)));
    }

    // ---- Nirnay's offline triage model -------------------------------------------------------------------------

    public static void triage_prefers_already_resident() {
        check("triage: heavy resident → heavy", HEAVY.equals(OllamaModels.triageModelFor(List.of(EMBED, HEAVY), true, HEAVY, SEVEN)));
        check("triage: heavy resident wins even on a SIMPLE verdict",
                HEAVY.equals(OllamaModels.triageModelFor(List.of(SEVEN, HEAVY), false, HEAVY, SEVEN)));
        check("triage: 7B resident → 7B", SEVEN.equals(OllamaModels.triageModelFor(List.of(EMBED, SEVEN), true, HEAVY, SEVEN)));
        check("triage: only the 3B resident → 3B (no load)",
                THREE.equals(OllamaModels.triageModelFor(List.of(EMBED, THREE), true, HEAVY, SEVEN)));
        check("triage: vision model is never the triage", HEAVY.equals(
                OllamaModels.triageModelFor(List.of(EMBED, "qwen3-vl:4b"), true, HEAVY, SEVEN)));
        check("triage: nothing resident + non-SIMPLE → heavy (the debate loads it anyway)",
                HEAVY.equals(OllamaModels.triageModelFor(List.of(EMBED), true, HEAVY, SEVEN)));
        check("triage: nothing resident + SIMPLE → the usual 7B (never load the 30B for a maybe-greeting)",
                SEVEN.equals(OllamaModels.triageModelFor(List.of(), false, HEAVY, SEVEN)));
        check("triage: null resident list is safe", SEVEN.equals(OllamaModels.triageModelFor(null, false, HEAVY, SEVEN)));
    }

    public static void nirnay_offline_model_respects_flag() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            check("Nirnay OFF: offline triage is the 7B (unchanged)", SEVEN.equals(Nirnay.offlineTriageModel(Vivek.Level.MEDIUM)));
            check("Nirnay OFF: SIMPLE verdict → 7B (unchanged)", SEVEN.equals(Nirnay.offlineTriageModel(Vivek.Level.SIMPLE)));
            set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1");
            check("Nirnay ON, nothing resident, MEDIUM → heavy", HEAVY.equals(Nirnay.offlineTriageModel(Vivek.Level.MEDIUM)));
            check("Nirnay ON, nothing resident, SIMPLE → 7B", SEVEN.equals(Nirnay.offlineTriageModel(Vivek.Level.SIMPLE)));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** flag OFF end-to-end through Nirnay.check: the 7B is asked with the old prompt (byte-identical). */
    public static void nirnay_check_off_asks_7b_with_old_prompt() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("LEVEL=HARD FRESH=NO");
            r.setBrain(AiRouter.Brain.LOCAL);
            String goal = pickEscalating("ldoh-off");
            check("found an escalating goal for the triage test", goal != null);
            if (goal == null) return;
            Nirnay.check(goal, Vivek.Level.SIMPLE, false, r);
            check("Nirnay.check OFF → exactly one 7B call", r.models.equals(List.of(SEVEN)));
            check("Nirnay.check OFF → the old prompt", r.prompts.get(0).equals(Nirnay.prompt(goal)));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** flag ON end-to-end: nothing resident, keyword MEDIUM → the heavy reads it; the 7B is never asked. */
    public static void nirnay_check_on_never_asks_7b_on_debate_turn() {
        String pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("LEVEL=HARD FRESH=NO");
            r.setBrain(AiRouter.Brain.LOCAL);
            String goal = null;
            String[] tails = {"should my team pick this design or the other one for scale", "is this approach to caching sound for our service",
                              "how would you weigh these two options for the rollout", "what would be the better structure for this module"};
            for (String t : tails)
                if (Nirnay.worthAsking(t + " (ldoh-on)", Vivek.Level.MEDIUM, false)) { goal = t + " (ldoh-on)"; break; }
            check("found a MEDIUM goal Nirnay escalates", goal != null);
            if (goal == null) return;
            Nirnay.check(goal, Vivek.Level.MEDIUM, false, r);
            check("Nirnay.check ON (debate turn, nothing resident) → the heavy, never the 7B",
                    r.models.equals(List.of(HEAVY)));
        } finally { set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** a SIMPLE-keyword goal Nirnay would spend a check on (unique per test via {@code tag}: Nirnay caches by goal). */
    static String pickEscalating(String tag) {
        String[] cands = {"is this the right way to structure my app", "should i rewrite this in rust or keep it",
                          "what do you think about my plan for the launch", "is it worth migrating our database now"};
        for (String c : cands) {
            String g = c + " (" + tag + ")";
            if (Nirnay.worthAsking(g, Vivek.Level.SIMPLE, false)) return g;
        }
        return null;
    }
}
