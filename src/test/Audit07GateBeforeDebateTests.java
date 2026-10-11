import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * BRAIN-AUDIT finding #7 (MED) — <b>the gate was bypassed on every non-SIMPLE turn</b>. The Bodh debate
 * (AskTool) returned its verdict BEFORE {@code Dwar.admit} ever ran, so a MEDIUM/HARD answer never received
 * the gated faculty context — episodic memory (Smriti), identity (Atma), causal lead-up (Hetu), the active
 * thread (Sankalp) or situational Jagat — and emitted no faculty-trace. The gate covered SIMPLE turns only.
 *
 * <p><b>Research.</b> Part 05 (the thalamic relay is the ONE place context reaches cortex) / Part 23 (what
 * enters the workspace goes THROUGH the gate): the deepest answers deserve the SAME gated context as the
 * shallowest, not less.
 *
 * <p><b>The fix.</b> {@code Dwar.admit} is now computed ONCE, BEFORE the debate, and the admitted context is
 * prepended to the conversation flow the debate reasons over (and the debate emits its own LAP line so the
 * faculty-trace is no longer lost and the thread-local trace tokens no longer leak onto the next turn).
 *
 * <p>A DETERMINISTIC INTEGRATION test: the REAL {@link AskTool} answer path driven across a MEDIUM and a HARD
 * turn, with a REAL {@link Smriti} holding episodic memories and a recording {@link Bodh} that captures the
 * flow the debate is handed. Conversation is null (flow is empty), so the ONLY way a memory can reach the
 * debate is through the gate — before the fix the debate's flow was empty and carried no memory; after it
 * carries the admitted episodic context. Bhaav is pinned neutral and effort AUTO so the tier is deterministic.
 */
public class Audit07GateBeforeDebateTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** A Bodh that records the flow/context each debate tier is handed, and returns a verdict so the debate
     *  path "wins" (returns before the single-model fallback) — the seam the fix routes the gated context into. */
    static final class RecordingBodh extends Bodh {
        volatile String uuchFlow = null, paramFlow = null;
        RecordingBodh(AiRouter r) { super(r); }
        @Override public String uuchBodh(String q, String flow)  { uuchFlow = flow;  return "MEDIUM debate verdict."; }
        @Override public String paramBodh(String q, String flow) { paramFlow = flow; return "HARD debate verdict."; }
        @Override public String localBodh(String q, String flow) { return null; }
    }

    private static void inject(AskTool t, String field, Object val) throws Exception {
        Field f = AskTool.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(t, val);
    }

    public static void a07_medium_and_hard_debate_turns_receive_gated_context() throws Exception {
        boolean bhaavWas = Bhaav.I.enabled();
        Vivek.Effort effortWas = Vivek.effort();
        Bhaav.I.setEnabled(false);          // pin neutral: no 5-HT MEDIUM→HARD promotion, tier is deterministic
        Vivek.setEffort(Vivek.Effort.AUTO); // AUTO: the tier is Vivek.classify, not a persisted DEEP/MAX/QUICK
        Chetana.I.clear();
        // Unit test, not a live check: AskTool.run's pre-answer cross-check (Nirnay.check -> AiRouter.askModel) would
        // otherwise send a real qwen2.5:7b generate to the SHARED Ollama and load ~4.7 GB. Nothing here asserts on it
        // (the debate is stubbed), so point Ollama at a dead private port — every check below is unchanged.
        String ollamaWas = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:9");
        try {
            Path dir = Files.createTempDirectory("vyom-a07");
            Smriti smriti = new Smriti(dir.resolve("smriti"));
            smriti.remember("We agreed the kubernetes rollout would use a canary with a 30 minute soak before full promotion.");
            smriti.remember("We decided the deployment architecture would be a modular monolith, not microservices.");

            RecordingBodh bodh = new RecordingBodh(new AiRouter());
            AskTool tool = new AskTool(new AiRouter());   // bare: conversation/registry/knowledge all null (flow == "")
            inject(tool, "bodh", bodh);
            inject(tool, "smriti", smriti);

            // ---- MEDIUM, episodic → uuchBodh. The debate must receive the admitted episodic memory. ----
            String mediumQ = "earlier we discussed the kubernetes rollout — what did we settle on and why";
            check("a07: the MEDIUM question is episodic (the Smriti adapter fires)", AskTool.isEpisodic(mediumQ));
            check("a07: the MEDIUM question classifies MEDIUM under AUTO", Vivek.effective(mediumQ) == Vivek.Level.MEDIUM);
            ToolResult rM = tool.run(Map.of("question", mediumQ));
            check("a07: the MEDIUM turn took the DEBATE path (uuchBodh ran, not the single-model fallback)",
                    bodh.uuchFlow != null && rM.ok() && rM.output().contains("MEDIUM debate verdict"));
            // conversation is null, so flow is empty — the memory can ONLY be here if it came through the gate.
            check("a07 AFTER: the MEDIUM debate RECEIVED the gated episodic context (which before the fix it never saw)",
                    bodh.uuchFlow != null && bodh.uuchFlow.contains("kubernetes rollout") && bodh.uuchFlow.contains("canary"));

            // ---- HARD, episodic → paramBodh. The deep debate must likewise receive the gated episodic context. ----
            String hardQ = "what did we decide about the deployment architecture and why";
            check("a07: the HARD question is episodic", AskTool.isEpisodic(hardQ));
            check("a07: the HARD question classifies HARD under AUTO", Vivek.effective(hardQ) == Vivek.Level.HARD);
            ToolResult rH = tool.run(Map.of("question", hardQ));
            check("a07: the HARD turn took the DEEP debate path (paramBodh ran)",
                    bodh.paramFlow != null && rH.ok() && rH.output().contains("HARD debate verdict"));
            check("a07 AFTER: the HARD debate RECEIVED the gated episodic context (deployment-architecture memory)",
                    bodh.paramFlow != null && bodh.paramFlow.contains("deployment architecture")
                            && bodh.paramFlow.contains("modular monolith"));
        } finally {
            if (ollamaWas == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", ollamaWas);
            Bhaav.I.setEnabled(bhaavWas);
            Vivek.setEffort(effortWas);
            Chetana.I.clear();
        }
    }
}
