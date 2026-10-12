import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * VYOM_LOCAL_CHAIR_MODEL — the offline ANSWER roles (the local debate's chair in {@link Bodh#localBodh} and the offline
 * {@link Samiksha} judge) can run on a different local tag, meant for vyom-think:30b-chat: the SAME 30B weights with
 * Vyom's chat persona instead of the planning-engine prompt. The planner and Nirnay's triage stay on vyom-think:30b.
 * Unset must be byte-identical to the old path (same models, same prompts, same order, no extra HTTP).
 *
 * Two tags on one weights blob share ONE Ollama runner and /api/ps lists only the first tag's name, so residency and
 * the one-heavy hand-off compare weights ({@link OllamaModels#weightsOf}) — tested pure with a scripted weights map,
 * and end-to-end against a fake Ollama (/api/ps, /api/show, /api/generate). Off-network: VYOM_OLLAMA_URL is a dead
 * port or the fake. No lambdas / no zero-arg helpers (TestRunner invokes every static no-arg method as a test).
 */
public class LocalChairModelTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String HEAVY = "vyom-think:30b";
    private static final String CHAT = "vyom-think:30b-chat";
    private static final String OTHER_HEAVY = "qwen3:30b-a3b-q4";
    private static final String SEVEN = "qwen2.5:7b";
    private static final String EMBED = "nomic-embed-text:latest";
    private static final String DEAD = "http://127.0.0.1:9";
    private static final String BLOB = "sha256-e0019fd897448d818cb2a5f64356ee6317f6c0718ecf124e48af6c8ff9f2ef5a";
    private static final String BLOB2 = "sha256-1111111111111111111111111111111111111111111111111111111111111111";

    /** A router that records every local call; answers "<reply> [model]", or "" for a model in {@code failing}. */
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

    /** A scripted weights lookup that counts how often it is consulted. */
    static final class Weights implements java.util.function.Function<String, String> {
        final Map<String, String> blobs = new HashMap<>();
        int calls;
        Weights(Map<String, String> blobs) { this.blobs.putAll(blobs); }
        public String apply(String model) { calls++; return blobs.get(model); }
    }

    static Weights weights(String[] pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return new Weights(m);
    }

    // ---- the setting -------------------------------------------------------------------------------------------

    public static void setting_default_and_values() {
        String prev = set("VYOM_LOCAL_CHAIR_MODEL", null);
        try {
            check("chair setting: unset => vyom-think:30b (today's model)", HEAVY.equals(OllamaModels.localChairModel()));
            check("chair setting: default constant is the 30B", HEAVY.equals(OllamaModels.DEFAULT_LOCAL_CHAIR));
            check("chair setting: Bodh.LOCAL_CHAIR is still the 30B (Nirnay's heavy)", HEAVY.equals(Bodh.LOCAL_CHAIR));
            set("VYOM_LOCAL_CHAIR_MODEL", "   ");
            check("chair setting: blank => default", HEAVY.equals(OllamaModels.localChairModel()));
            set("VYOM_LOCAL_CHAIR_MODEL", "  " + CHAT + " ");
            check("chair setting: value is trimmed", CHAT.equals(OllamaModels.localChairModel()));
            check("chair setting: Bodh seats it", CHAT.equals(Bodh.localChair()));
            check("chair setting: Samiksha judges with it", CHAT.equals(Samiksha.judgeLocal()));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", prev); }
    }

    /** the new tag gets every heavy-model rule the 30B gets: offline-only, short keep_alive, long timeout, one-heavy. */
    public static void chat_tag_is_treated_as_heavy() {
        check("chat tag: isOfflineOnly (never online, one-heavy applies)", FastRouter.isOfflineOnly(CHAT));
        check("chat tag: same keep_alive as the 30B", FastRouter.keepAlive(CHAT).equals(FastRouter.keepAlive(HEAVY)));
        check("chat tag: same heavy timeout as the 30B", AiRouter.localTimeout(CHAT).equals(AiRouter.localTimeout(HEAVY)));
        String prev = set("VYOM_OFFLINE_ONE_HEAVY", "1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(SEVEN);
        try {
            check("chat tag: loading it releases our resident 7B first",
                    OllamaModels.toReleaseForHeavy(CHAT, false, List.of(EMBED, SEVEN), weights(new String[0])).equals(List.of(SEVEN)));
        } finally { set("VYOM_OFFLINE_ONE_HEAVY", prev); OllamaModels.forgetForTest(); }
    }

    // ---- Bodh.localBodh -------------------------------------------------------------------------------------------

    /** unset: exactly the old sequence — 7B proposes, vyom-think:30b chairs, old prompts byte-for-byte. */
    public static void off_bodh_is_byte_identical() {
        String pc = set("VYOM_LOCAL_CHAIR_MODEL", null), pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("draft");
            String q = "Compare B-tree and LSM-tree storage engines for a write-heavy time-series database";
            String out = new Bodh(r).localBodh(q, "flow");
            check("OFF bodh: models = [7B, vyom-think:30b]", r.models.equals(List.of(SEVEN, HEAVY)));
            check("OFF bodh: proposer prompt unchanged", r.prompts.get(0).equals(Bodh.proposePrompt(q, "flow", "")));
            check("OFF bodh: chair prompt unchanged",
                    r.prompts.get(1).equals(Bodh.judgePrompt(q, "draft [" + SEVEN + "]", "", "", "flow")));
            check("OFF bodh: verdict is the 30B's", ("draft [" + HEAVY + "]").equals(out));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", pc); set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** set: the SAME calls with the SAME prompts — only the chair's model name changes. */
    public static void on_bodh_seats_chat_chair_same_prompts() {
        String pc = set("VYOM_LOCAL_CHAIR_MODEL", null), pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "0"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            String q = "Explain how a write-ahead log gives crash recovery";
            Rec off = rec("draft");
            new Bodh(off).localBodh(q, "flow");
            set("VYOM_LOCAL_CHAIR_MODEL", CHAT);
            Rec on = rec("draft");
            String out = new Bodh(on).localBodh(q, "flow");
            check("ON bodh: models = [7B, chat chair]", on.models.equals(List.of(SEVEN, CHAT)));
            check("ON bodh: the proposer is untouched", on.models.get(0).equals(off.models.get(0)));
            check("ON bodh: prompts byte-identical to OFF (only the model differs)", on.prompts.equals(off.prompts));
            check("ON bodh: verdict is the chat chair's", ("draft [" + CHAT + "]").equals(out));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", pc); set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    /** with the one-heavy debate on, the seated chair drafts AND chairs (the 7B is never asked). */
    public static void on_bodh_one_heavy_debate_uses_seated_chair() {
        String pc = set("VYOM_LOCAL_CHAIR_MODEL", CHAT), pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            Rec r = rec("draft");
            new Bodh(r).localBodh("Walk through how TCP congestion control reacts to packet loss", "");
            check("ON + one-heavy debate: models = [chat, chat]", r.models.equals(List.of(CHAT, CHAT)));
            set("VYOM_LOCAL_CHAIR_MODEL", null);
            Rec o = rec("draft");
            new Bodh(o).localBodh("Walk through how TCP congestion control reacts to packet loss", "");
            check("OFF + one-heavy debate: models = [30B, 30B] (unchanged)", o.models.equals(List.of(HEAVY, HEAVY)));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", pc); set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    // ---- Samiksha -----------------------------------------------------------------------------------------------

    public static void samiksha_offline_judge_follows_setting() {
        String pc = set("VYOM_LOCAL_CHAIR_MODEL", null), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            String q = "What is the capital of Australia?", a = "Canberra.";
            Rec off = rec("AGREE");
            Samiksha.Check c = new Samiksha(off).verify(q, a);
            new Samiksha(off).faithful("SOURCE: Canberra is the capital. Q: capital?", a);
            check("OFF samiksha: verify + faithful judge on vyom-think:30b", off.models.equals(List.of(HEAVY, HEAVY)));
            check("OFF samiksha: verify prompt unchanged", off.prompts.get(0).equals(Samiksha.judgePrompt(q, a)));
            check("OFF samiksha: faithful prompt unchanged",
                    off.prompts.get(1).equals(Samiksha.faithfulPrompt("SOURCE: Canberra is the capital. Q: capital?", a)));
            check("OFF samiksha: verdict parsed", c.verdict == Samiksha.Verdict.AGREE);
            set("VYOM_LOCAL_CHAIR_MODEL", CHAT);
            Rec on = rec("AGREE");
            new Samiksha(on).verify(q, a);
            new Samiksha(on).faithful("SOURCE: Canberra is the capital. Q: capital?", a);
            check("ON samiksha: verify + faithful judge on the chat tag", on.models.equals(List.of(CHAT, CHAT)));
            check("ON samiksha: prompts byte-identical to OFF", on.prompts.equals(off.prompts));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", pc); set("VYOM_OLLAMA_URL", pu); }
    }

    // ---- what must NOT move -------------------------------------------------------------------------------------

    public static void planner_and_triage_stay_on_30b() {
        String pc = set("VYOM_LOCAL_CHAIR_MODEL", CHAT), pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pu = set("VYOM_OLLAMA_URL", DEAD);
        try {
            List<String> plan = OnlineRouting.plannerOrder(false, false, true, true);
            check("ON: the offline COMPLEX planner still leads with vyom-think:30b", !plan.isEmpty() && HEAVY.equals(plan.get(0)));
            check("ON: the chat tag is never in the planner order", !plan.contains(CHAT));
            check("ON: Nirnay's offline triage heavy is still vyom-think:30b",
                    HEAVY.equals(Nirnay.offlineTriageModel(Vivek.Level.MEDIUM)));
        } finally { set("VYOM_LOCAL_CHAIR_MODEL", pc); set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_OLLAMA_URL", pu); }
    }

    // ---- shared weights (pure) -------------------------------------------------------------------------------------

    public static void weights_from_modelfile() {
        String mf = "# Modelfile generated by \"ollama show\"\nFROM /Users/x/.ollama/models/blobs/" + BLOB
                  + "\nTEMPLATE \"\"\"x\"\"\"\nSYSTEM \"\"\"FROM is not a FROM line here\"\"\"\n";
        check("weightsFrom: reads the first FROM line's blob", BLOB.equals(OllamaModels.weightsFrom(mf)));
        check("weightsFrom: sha256: form accepted", BLOB.equals(OllamaModels.weightsFrom("from /b/sha256:" + BLOB.substring(7))));
        check("weightsFrom: a FROM without a blob => null", OllamaModels.weightsFrom("FROM qwen2.5:7b\n") == null);
        check("weightsFrom: null/empty safe", OllamaModels.weightsFrom(null) == null && OllamaModels.weightsFrom("") == null);
    }

    public static void shared_residency_counts_same_weights_only() {
        Weights w = weights(new String[] { HEAVY, BLOB, CHAT, BLOB, OTHER_HEAVY, BLOB2 });
        check("shared: chat tag counts as resident when the 30B (same blob) is listed",
                OllamaModels.isResidentShared(CHAT, List.of(EMBED, HEAVY), w));
        check("shared: and the other way round",
                OllamaModels.isResidentShared(HEAVY, List.of(EMBED, CHAT), w));
        check("shared: a different-weights heavy does not count",
                !OllamaModels.isResidentShared(CHAT, List.of(OTHER_HEAVY), w));
        Weights unknown = weights(new String[] { HEAVY, BLOB });
        check("shared: unknown weights => not resident (no guessing)",
                !OllamaModels.isResidentShared(CHAT, List.of(HEAVY), unknown));
        Weights count = weights(new String[] { HEAVY, BLOB, CHAT, BLOB });
        check("shared: a name hit needs no lookup", OllamaModels.isResidentShared(HEAVY, List.of(HEAVY), count) && count.calls == 0);
        check("shared: a small model never looks up", !OllamaModels.isResidentShared(SEVEN, List.of(HEAVY), count) && count.calls == 0);
        check("shared: only heavies are compared (7B/embed listed => no lookup)",
                !OllamaModels.isResidentShared(CHAT, List.of(SEVEN, EMBED), count) && count.calls == 0);
        check("shared: null-safe", !OllamaModels.isResidentShared(null, List.of(HEAVY), w)
                && !OllamaModels.isResidentShared(CHAT, null, w) && !OllamaModels.isResidentShared(CHAT, List.of(HEAVY), null));
    }

    public static void triage_counts_shared_runner_as_heavy() {
        Weights w = weights(new String[] { HEAVY, BLOB, CHAT, BLOB });
        check("triage: chat tag holds the runner → triage asks the 30B (rides the same runner)",
                HEAVY.equals(OllamaModels.triageModelFor(List.of(EMBED, CHAT), true, HEAVY, SEVEN, w)));
        Weights none = weights(new String[0]);
        check("triage: unknown weights → falls back to the resident name (still no load)",
                CHAT.equals(OllamaModels.triageModelFor(List.of(EMBED, CHAT), true, HEAVY, SEVEN, none)));
    }

    // ---- one-heavy hand-off (pure) --------------------------------------------------------------------------------

    public static void handoff_keeps_same_weights_heavy_releases_other() {
        String prev = set("VYOM_OFFLINE_ONE_HEAVY", "1");
        OllamaModels.forgetForTest();
        OllamaModels.noteOurs(HEAVY); OllamaModels.noteOurs(SEVEN);
        try {
            Weights same = weights(new String[] { HEAVY, BLOB, CHAT, BLOB });
            check("hand-off: planner → chat chair on the same blob releases nothing (one shared runner)",
                    OllamaModels.toReleaseForHeavy(CHAT, false, List.of(EMBED, HEAVY), same).isEmpty());
            check("hand-off: …but still releases our small model", OllamaModels.toReleaseForHeavy(
                    CHAT, false, List.of(EMBED, HEAVY, SEVEN), same).equals(List.of(SEVEN)));
            Weights diff = weights(new String[] { HEAVY, BLOB, OTHER_HEAVY, BLOB2 });
            check("hand-off: our heavy on DIFFERENT weights gives way before the incoming heavy",
                    OllamaModels.toReleaseForHeavy(OTHER_HEAVY, false, List.of(EMBED, HEAVY), diff).equals(List.of(HEAVY)));
            Weights unknown = weights(new String[] { HEAVY, BLOB });
            check("hand-off: unknown weights => the heavy is left alone",
                    OllamaModels.toReleaseForHeavy(OTHER_HEAVY, false, List.of(HEAVY), unknown).isEmpty());
            check("hand-off: someone else's heavy is never touched (and never looked up)",
                    OllamaModels.toReleaseForHeavy(HEAVY, false, List.of("their-14b:latest"), unknown).isEmpty());
            Weights count = weights(new String[] { HEAVY, BLOB });
            OllamaModels.toReleaseForHeavy(HEAVY, false, List.of(EMBED, HEAVY, SEVEN), count);
            check("hand-off: one heavy tag in use (the default) => zero weights lookups", count.calls == 0);
            check("hand-off: a heavy is never released for a SMALL incoming model",
                    OllamaModels.toReleaseForHeavy(SEVEN, false, List.of(HEAVY), diff).isEmpty());
            check("hand-off: online => nothing", OllamaModels.toReleaseForHeavy(OTHER_HEAVY, true, List.of(HEAVY), diff).isEmpty());
        } finally { set("VYOM_OFFLINE_ONE_HEAVY", prev); OllamaModels.forgetForTest(); }
    }

    // ---- end-to-end against a fake Ollama ---------------------------------------------------------------------------

    /** A fake Ollama: /api/ps lists {@code resident}; /api/show answers a modelfile per tag from {@code blobs} (404 when
     *  absent) and counts the calls; /api/generate records each body (unloads). */
    static com.sun.net.httpserver.HttpServer fake(final String[] resident, final Map<String, String> blobs,
                                                  final List<String> shows, final List<String> generates) throws Exception {
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String exp = java.time.OffsetDateTime.now().plusMinutes(5).toString();
        srv.createContext("/api/ps", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                StringBuilder js = new StringBuilder("{\"models\":[");
                for (int i = 0; i < resident.length; i++) {
                    if (i > 0) js.append(',');
                    js.append("{\"name\":\"").append(resident[i]).append("\",\"expires_at\":\"").append(exp)
                      .append("\",\"size_vram\":1000000000}");
                }
                byte[] b = js.append("]}").toString().getBytes();
                ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.createContext("/api/show", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                String req = new String(ex.getRequestBody().readAllBytes());
                String model = com.google.gson.JsonParser.parseString(req).getAsJsonObject().get("model").getAsString();
                shows.add(model);
                String blob = blobs.get(model);
                if (blob == null) { ex.sendResponseHeaders(404, -1); ex.close(); return; }
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("modelfile", "# generated\nFROM /m/blobs/" + blob + "\nSYSTEM \"\"\"x\"\"\"\n");
                byte[] b = o.toString().getBytes();
                ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.createContext("/api/generate", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                generates.add(new String(ex.getRequestBody().readAllBytes()));
                byte[] b = "{}".getBytes();
                ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.start();
        return srv;
    }

    static String url(com.sun.net.httpserver.HttpServer srv) { return "http://127.0.0.1:" + srv.getAddress().getPort(); }

    /** the real oneHeavyBefore: planner resident → chat chair incoming keeps the shared runner, drops the 7B. */
    public static void live_handoff_keeps_shared_runner() throws Exception {
        List<String> shows = Collections.synchronizedList(new ArrayList<>());
        List<String> gens = Collections.synchronizedList(new ArrayList<>());
        Map<String, String> blobs = new HashMap<>();
        blobs.put(HEAVY, BLOB); blobs.put(CHAT, BLOB);
        com.sun.net.httpserver.HttpServer srv = fake(new String[] { EMBED, HEAVY, SEVEN }, blobs, shows, gens);
        String pu = set("VYOM_OLLAMA_URL", url(srv)), pf = set("VYOM_OFFLINE_ONE_HEAVY", "1");
        OllamaModels.forgetForTest(); OllamaModels.forgetWeightsForTest();
        OllamaModels.noteOurs(HEAVY); OllamaModels.noteOurs(SEVEN);
        try {
            List<String> rel = OllamaModels.oneHeavyBefore(CHAT, false);
            check("live hand-off: only the 7B is released", rel.equals(List.of(SEVEN)));
            check("live hand-off: the 30B runner is NOT unloaded", gens.size() == 1 && gens.get(0).contains(SEVEN) && !gens.get(0).contains(HEAVY));
            check("live hand-off: weights looked up via /api/show", shows.contains(HEAVY) && shows.contains(CHAT));
            int before = shows.size();
            OllamaModels.oneHeavyBefore(CHAT, false);
            check("live hand-off: weights are cached (no second lookup)", shows.size() == before);
            check("live residency: chat chair counts as resident behind the 30B's name",
                    OllamaModels.isResidentShared(CHAT, OllamaModels.residentNames()));
        } finally {
            srv.stop(0); set("VYOM_OLLAMA_URL", pu); set("VYOM_OFFLINE_ONE_HEAVY", pf);
            OllamaModels.forgetForTest(); OllamaModels.forgetWeightsForTest();
        }
    }

    /** flag OFF over HTTP: the old hand-off exactly — no /api/show at all, the 7B released, the 30B kept. */
    public static void live_off_makes_no_extra_calls() throws Exception {
        List<String> shows = Collections.synchronizedList(new ArrayList<>());
        List<String> gens = Collections.synchronizedList(new ArrayList<>());
        Map<String, String> blobs = new HashMap<>();
        blobs.put(HEAVY, BLOB);
        com.sun.net.httpserver.HttpServer srv = fake(new String[] { EMBED, HEAVY, SEVEN }, blobs, shows, gens);
        String pu = set("VYOM_OLLAMA_URL", url(srv)), pf = set("VYOM_OFFLINE_ONE_HEAVY", "1"), pc = set("VYOM_LOCAL_CHAIR_MODEL", null);
        OllamaModels.forgetForTest(); OllamaModels.forgetWeightsForTest();
        OllamaModels.noteOurs(HEAVY); OllamaModels.noteOurs(SEVEN);
        try {
            List<String> rel = OllamaModels.oneHeavyBefore(Bodh.localChair(), false);
            check("live OFF: the 7B is released, as before", rel.equals(List.of(SEVEN)));
            check("live OFF: zero /api/show calls (no new HTTP on the default path)", shows.isEmpty());
            check("live OFF: one unload, for the 7B only", gens.size() == 1 && gens.get(0).contains(SEVEN));
        } finally {
            srv.stop(0); set("VYOM_OLLAMA_URL", pu); set("VYOM_OFFLINE_ONE_HEAVY", pf); set("VYOM_LOCAL_CHAIR_MODEL", pc);
            OllamaModels.forgetForTest(); OllamaModels.forgetWeightsForTest();
        }
    }

    /** one-heavy debate + chat chair that can't draft, while the 30B (same weights) is resident under its own name:
     *  the 7B must NOT be loaded next to it — the debate yields to the single-model answer. */
    public static void live_bodh_does_not_stack_7b_on_shared_runner() throws Exception {
        List<String> shows = Collections.synchronizedList(new ArrayList<>());
        List<String> gens = Collections.synchronizedList(new ArrayList<>());
        Map<String, String> blobs = new HashMap<>();
        blobs.put(HEAVY, BLOB); blobs.put(CHAT, BLOB);
        com.sun.net.httpserver.HttpServer srv = fake(new String[] { EMBED, HEAVY }, blobs, shows, gens);
        String pu = set("VYOM_OLLAMA_URL", url(srv)), pf = set("VYOM_LOCAL_DEBATE_ONE_HEAVY", "1"), pc = set("VYOM_LOCAL_CHAIR_MODEL", CHAT);
        OllamaModels.forgetWeightsForTest();
        try {
            Rec r = rec("draft");
            r.failing.add(CHAT);
            String out = new Bodh(r).localBodh("Explain how a write-ahead log gives crash recovery", "");
            check("live bodh: the chat chair was asked to draft", r.models.size() >= 1 && CHAT.equals(r.models.get(0)));
            check("live bodh: no 7B proposer next to the resident shared 30B runner", !r.models.contains(SEVEN));
            check("live bodh: yields (null) to the single-model answer", out == null);
        } finally {
            srv.stop(0); set("VYOM_OLLAMA_URL", pu); set("VYOM_LOCAL_DEBATE_ONE_HEAVY", pf); set("VYOM_LOCAL_CHAIR_MODEL", pc);
            OllamaModels.forgetWeightsForTest();
        }
    }
}
