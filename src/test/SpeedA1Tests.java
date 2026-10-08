import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.util.Map;

/**
 * SPEED-AND-MULTIMODAL-ROADMAP A1 — prefix-stable prompts + prompt caching. Verify-first contract:
 *  (a) the assembled answer prompt is PREFIX-STABLE: one byte-identical block (persona CORE + preamble) leads every
 *      turn regardless of question/mood, and everything volatile comes after it;
 *  (b) the Anthropic request carries cache_control on exactly that block, and its text blocks concatenate back to
 *      the exact prompt (caching never changes what the model reads);
 *  (c) VYOM_PROMPT_CACHE=0 restores the pre-A1 prompt order, window and request shape.
 * The live before/after peval (Ollama KV reuse) is in docs/latency-baseline.md § A1.
 */
public class SpeedA1Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** An Ai that records the prompt it was asked and answers instantly — no model, no network. */
    static final class RecordingAi extends Ai {
        volatile String prompt = null;
        @Override public String ask(String prompt, String goalHint, java.util.function.Consumer<String> onPartial) {
            this.prompt = prompt;
            return "Hello, sir.";
        }
    }

    private static void inject(AskTool t, String field, Object val) throws Exception {
        Field f = AskTool.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(t, val);
    }

    private static void flag(String v) {
        if (v == null) System.clearProperty("VYOM_PROMPT_CACHE"); else System.setProperty("VYOM_PROMPT_CACHE", v);
    }

    private static Conversation conversation(int turns) {
        Conversation c = new Conversation();
        for (int i = 1; i <= turns; i++) c.add("question number " + i, "answer number " + i);
        return c;
    }

    /** Run one turn through the REAL AskTool assembly and return the prompt it handed the model. */
    private static String promptFor(String question, Conversation conv) throws Exception {
        AskTool tool = new AskTool(null, conv, null, null, null);
        RecordingAi ai = new RecordingAi();
        inject(tool, "ai", ai);
        tool.run(Map.of("question", question));
        return ai.prompt;
    }

    static void a1_prompt_is_prefix_stable_across_turns() {
        boolean bhaavWas = Bhaav.I.enabled();
        Vivek.Effort effortWas = Vivek.effort();
        Bhaav.I.setEnabled(false);
        Vivek.setEffort(Vivek.Effort.AUTO);
        flag("1");
        try {
            Conversation conv = conversation(AskTool.casualFlowTurns() + 4);   // longer than the casual window
            String stable = AskTool.stablePrefix(false);
            String p1 = promptFor("hii", conv);
            String p2 = promptFor("thanks bro", conv);
            String p3 = promptFor("explain what recursion is in programming", conv);
            check("a1 stable: the turn reached the model (a prompt was assembled)", p1 != null && p2 != null && p3 != null);
            check("a1 stable: a greeting starts with the stable block", p1 != null && p1.startsWith(stable));
            check("a1 stable: a thanks (different mood) starts with the SAME bytes", p2 != null && p2.startsWith(stable));
            check("a1 stable: a NORMAL question starts with the SAME bytes", p3 != null && p3.startsWith(stable));
            check("a1 stable: the stable block is the persona CORE first", stable.startsWith(Personality.CORE));
            check("a1 stable: the stable block holds no question and no mood",
                    !stable.contains("Question:") && !stable.contains("RIGHT NOW") && !stable.contains("hii"));
            check("a1 stable: the stable block is big enough to be worth caching (> 1k chars)", stable.length() > PromptCache.MIN_CHARS);
            check("a1 volatile: the mood comes right AFTER the stable block",
                    p1 != null && p1.substring(stable.length()).startsWith("\n\nRIGHT NOW: "));
            check("a1 volatile: the question is the very end", p1 != null && p1.endsWith("\n\nQuestion: hii")
                    && p3.endsWith("\n\nQuestion: explain what recursion is in programming"));
            check("a1 volatile: the tails differ while the prefixes match",
                    p1 != null && p2 != null && !p1.substring(stable.length()).equals(p2.substring(stable.length())));
            check("a1 registry: the transports see that block as the cacheable prefix",
                    p1 != null && PromptCache.stableLength(p1) == stable.length());
            // casual turns carry only the recent thread; a NORMAL turn keeps the full flow (unchanged)
            check("a1 casual: a greeting carries just the last few exchanges",
                    p1 != null && p1.endsWith(conv.recentFlow(AskTool.casualFlowTurns()) + "\n\nQuestion: hii")
                    && !p1.contains("question number 1\n"));
            check("a1 normal: a NORMAL question keeps the full conversation flow",
                    p3 != null && p3.endsWith(conv.flowContext() + "\n\nQuestion: explain what recursion is in programming"));
        } catch (Exception e) {
            check("a1 stable: no exception (" + e + ")", false);
        } finally {
            flag(null);
            Bhaav.I.setEnabled(bhaavWas);
            Vivek.setEffort(effortWas);
            Chetana.I.clear();
        }
    }

    static void a1_flag_off_restores_the_pre_A1_order() {
        boolean bhaavWas = Bhaav.I.enabled();
        Vivek.Effort effortWas = Vivek.effort();
        Bhaav.I.setEnabled(false);
        Vivek.setEffort(Vivek.Effort.AUTO);
        flag("0");
        try {
            Conversation conv = conversation(10);
            String today = java.time.LocalDate.now().toString();
            String p = promptFor("hii", conv);
            check("a1 off: the prompt opens with CORE then the mood (old order)",
                    p != null && p.startsWith(Personality.CORE + "\n\nRIGHT NOW: "));
            check("a1 off: preamble → full flow → question at the end (old order, full flow)",
                    p != null && p.endsWith(AskTool.answerPreamble(today) + conv.flowContext() + "\n\nQuestion: hii"));
            check("a1 off: no stable prefix is reported to the transports", p != null && PromptCache.stableLength(p) == 0);
            check("a1 off: the casual window is the old 2048", FastRouter.numCtx("hii") == 2048);
        } catch (Exception e) {
            check("a1 off: no exception (" + e + ")", false);
        } finally {
            flag(null);
            Bhaav.I.setEnabled(bhaavWas);
            Vivek.setEffort(effortWas);
            Chetana.I.clear();
        }
    }

    static void a1_one_local_window_for_every_tier() {
        flag("1");
        try {
            check("a1 window: a greeting gets the full 8192 window (no truncation, no runner reload)", FastRouter.numCtx("hii") == 8192);
            check("a1 window: a normal ask is unchanged at 8192", FastRouter.numCtx("explain what recursion is in programming") == 8192);
            System.setProperty("VYOM_OLLAMA_CTX", "4096");
            check("a1 window: VYOM_OLLAMA_CTX still overrides", FastRouter.numCtx("hii") == 4096);
        } finally {
            System.clearProperty("VYOM_OLLAMA_CTX");
            flag(null);
        }
    }

    static void a1_anthropic_request_marks_the_stable_block() {
        flag("1");
        try {
            String stable = PromptCache.register(Personality.stableBlock(AskTool.answerPreamble("2026-10-09")));
            String tail = "\n\nRIGHT NOW: be warm.\n\nQuestion: hii";
            String prompt = stable + tail;
            JsonObject body = CloudModel.anthropicBody("claude-opus-5", prompt);
            JsonObject msg = body.getAsJsonArray("messages").get(0).getAsJsonObject();
            check("a1 cloud: user content is an array of blocks", msg.get("content").isJsonArray());
            JsonArray c = msg.getAsJsonArray("content");
            check("a1 cloud: exactly two text blocks", c.size() == 2);
            JsonObject b0 = c.get(0).getAsJsonObject(), b1 = c.get(1).getAsJsonObject();
            check("a1 cloud: block 0 is the stable block", stable.equals(b0.get("text").getAsString()));
            check("a1 cloud: block 0 carries cache_control ephemeral",
                    b0.has("cache_control") && "ephemeral".equals(b0.getAsJsonObject("cache_control").get("type").getAsString()));
            check("a1 cloud: block 1 is the volatile tail, uncached", tail.equals(b1.get("text").getAsString()) && !b1.has("cache_control"));
            check("a1 cloud: the blocks concatenate back to the exact prompt (caching changes nothing the model reads)",
                    (b0.get("text").getAsString() + b1.get("text").getAsString()).equals(prompt));
            check("a1 cloud: model/max_tokens/effort unchanged",
                    "claude-opus-5".equals(body.get("model").getAsString()) && body.get("max_tokens").getAsInt() == 4096
                    && "low".equals(body.getAsJsonObject("output_config").get("effort").getAsString()));
            String other = "You fix ONE failed step. " + "x".repeat(2000);
            check("a1 cloud: an unregistered prompt is the plain string, as before",
                    CloudModel.anthropicBody("claude-opus-5", other).getAsJsonArray("messages").get(0)
                            .getAsJsonObject().get("content").getAsString().equals(other));
            check("a1 cloud: a prompt that IS only the stable block isn't split", PromptCache.anthropicContent(stable) == null);
            flag("0");
            JsonObject off = CloudModel.anthropicBody("claude-opus-5", prompt).getAsJsonArray("messages").get(0).getAsJsonObject();
            check("a1 cloud off: VYOM_PROMPT_CACHE=0 sends the plain string (old shape)",
                    off.get("content").isJsonPrimitive() && off.get("content").getAsString().equals(prompt));
        } finally {
            flag(null);
        }
    }

    static void a1_cache_usage_is_reported() {
        JsonObject hit = JsonParser.parseString(
                "{\"usage\":{\"input_tokens\":40,\"cache_read_input_tokens\":2100,\"cache_creation_input_tokens\":0}}").getAsJsonObject();
        check("a1 usage: a cache read is reported", "read=2100 write=0 in=40".equals(CloudModel.cacheUsage(hit)));
        JsonObject none = JsonParser.parseString("{\"usage\":{\"input_tokens\":40}}").getAsJsonObject();
        check("a1 usage: no cache fields → silent", CloudModel.cacheUsage(none).isEmpty());
        check("a1 usage: malformed → silent, never throws", CloudModel.cacheUsage(new JsonObject()).isEmpty());
    }

    static void a1_registry_is_safe_and_bounded() {
        flag("1");
        try {
            check("a1 registry: a short block is not registered", PromptCache.stableLength("tiny" + "tail") == 0);
            for (int i = 0; i < 40; i++) PromptCache.register(i + "-" + "s".repeat(2000));
            check("a1 registry: old entries are evicted (bounded)", PromptCache.stableLength("0-" + "s".repeat(2000) + "tail") == 0);
            check("a1 registry: recent entries survive", PromptCache.stableLength("39-" + "s".repeat(2000) + "tail") > 0);
            check("a1 registry: null-safe", PromptCache.stableLength(null) == 0 && PromptCache.anthropicContent(null) == null);
        } finally {
            PromptCache.clear();
            flag(null);
        }
    }

    static void a1_casual_view_helpers() {
        Conversation c = conversation(10);
        String r = c.recentFlow(3);
        check("a1 flow: recentFlow keeps the last n exchanges", r.contains("question number 10") && r.contains("question number 8")
                && !r.contains("question number 7"));
        check("a1 flow: recentFlow(0) and an empty conversation are empty", c.recentFlow(0).isEmpty() && new Conversation().recentFlow(5).isEmpty());
        String ctx = "line one\nline two\nline three\n";
        check("a1 context: headOf keeps whole leading lines", "line one\n".equals(AskTool.headOf(ctx, 12)));
        check("a1 context: headOf leaves a short context untouched", ctx.equals(AskTool.headOf(ctx, 1000)));
        check("a1 context: headOf is null-safe", "".equals(AskTool.headOf(null, 10)));
    }
}
