import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * PromptCache — prefix-stable prompts + provider prompt caching (SPEED-AND-MULTIMODAL-ROADMAP A1).
 *
 * An agent re-sends the same long persona/preamble every turn; re-ingesting it is the single biggest per-turn cost
 * (A0.2 measured local prompt-eval as the whole warm-local "overhead"). Caching only works on a PREFIX that is
 * byte-identical across turns, so the answer/planner prompts put their STABLE block first and their volatile tail
 * last, and REGISTER that stable block here. Transports then use it without any marker inside the prompt text:
 *
 *   - Anthropic: the user content is split into [stable block + cache_control] + [volatile tail] (same bytes —
 *     the two text blocks concatenate back to the exact prompt). OpenAI-compatible providers and Gemini cache a
 *     stable prefix automatically, so for them prefix-stability IS the whole change.
 *   - Ollama (llama-server): reuses the KV of the longest matching prefix on its own — provided the runner is not
 *     reloaded between calls (num_ctx must match across callers) and the prompt is not truncated to fit num_ctx
 *     (a truncated prompt keeps only its TAIL, whose start shifts every turn, so nothing is ever reusable).
 *
 * Reversible: VYOM_PROMPT_CACHE in {0,false,no,off} restores the pre-A1 behaviour exactly (old prompt order, the
 * 2048-token casual window, the bare "hi" warm ping, a plain-string Anthropic request). Never throws.
 */
public final class PromptCache {

    private PromptCache() {}

    /** Default when VYOM_PROMPT_CACHE is unset. */
    static final boolean DEFAULT_ON = true;

    /** Is A1 (prefix-stable prompts + provider caching) on? VYOM_PROMPT_CACHE=0/false/no/off turns it off. */
    public static boolean enabled() {
        try {
            String v = Env.get("VYOM_PROMPT_CACHE");
            if (v == null || v.isBlank()) return DEFAULT_ON;
            String s = v.trim().toLowerCase();
            if (s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off")) return false;
            if (s.equals("1") || s.equals("true") || s.equals("yes") || s.equals("on")) return true;
            return DEFAULT_ON;
        } catch (Exception e) { return DEFAULT_ON; }
    }

    /** Registered stable prefixes, most recent first. Small + bounded: a handful of prompt families (answer,
     *  grounded answer, planner head) × a date rollover or a plugin reload. */
    private static final int MAX = 16;
    private static final java.util.LinkedList<String> STABLE = new java.util.LinkedList<>();

    /** Shorter than this isn't worth a breakpoint (and no provider caches it). ~1k chars ≈ 250 tokens. */
    static final int MIN_CHARS = 1024;

    /** Register a stable prefix (idempotent; moves it to the front). Returns it, so callers can inline it. */
    public static String register(String stable) {
        if (stable == null || stable.length() < MIN_CHARS) return stable;
        try {
            synchronized (STABLE) {
                STABLE.remove(stable);
                STABLE.addFirst(stable);
                while (STABLE.size() > MAX) STABLE.removeLast();
            }
        } catch (Exception ignored) {}
        return stable;
    }

    /** Length of the longest registered stable prefix this prompt starts with, or 0 when none (or caching is off).
     *  A prompt that IS exactly a stable block (nothing volatile after it) returns 0 — there's no tail to split. */
    public static int stableLength(String prompt) {
        if (prompt == null || !enabled()) return 0;
        try {
            int best = 0;
            synchronized (STABLE) {
                for (String s : STABLE)
                    if (s.length() > best && s.length() < prompt.length() && prompt.startsWith(s)) best = s.length();
            }
            return best;
        } catch (Exception e) { return 0; }
    }

    /**
     * The Anthropic Messages {@code content} for a user turn: when the prompt starts with a registered stable
     * block, two text blocks — the stable block marked {@code cache_control: ephemeral} (5-minute TTL; turns that
     * share the prefix within 5 min keep it warm) and the volatile tail. Otherwise (no stable prefix, or caching
     * off) {@code null}, and the caller sends the plain string exactly as before. The blocks' texts concatenate
     * back to {@code prompt} byte-for-byte.
     */
    public static JsonArray anthropicContent(String prompt) {
        int n = stableLength(prompt);
        if (n <= 0) return null;
        JsonArray content = new JsonArray();
        JsonObject head = new JsonObject();
        head.addProperty("type", "text");
        head.addProperty("text", prompt.substring(0, n));
        JsonObject cc = new JsonObject(); cc.addProperty("type", "ephemeral");
        head.add("cache_control", cc);
        content.add(head);
        JsonObject tail = new JsonObject();
        tail.addProperty("type", "text");
        tail.addProperty("text", prompt.substring(n));
        content.add(tail);
        return content;
    }

    /** test seam: forget every registered prefix. */
    static void clear() { synchronized (STABLE) { STABLE.clear(); } }
}
