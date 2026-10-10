import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class CloudModel {

    private static final Gson GSON = new Gson();

    public final String name;
    private final String envKey;
    private final String url;
    private final String model;
    private final boolean gemini;
    private final boolean anthropic;
    private final HttpClient http = Http.AI;   // shared AI-path client (see core/Http.AI)

    // Rate-limit cooldown: when the provider answers 429, we bench this model until `cooldownUntil`
    // (from its Retry-After) so the race stops re-hammering a throttled endpoint. Purely advisory -
    // available() gates selection; a benched model simply isn't picked until the window passes.
    private volatile long cooldownUntil = 0;
    private static final long DEFAULT_COOLDOWN_MS = 15_000;   // when the provider gives no Retry-After
    private static final long MAX_COOLDOWN_MS     = 60_000;   // never bench a model longer than this

    // ONLINE FAST-FAIL (docs/latency-baseline.md §A1.1 hotspot #1): a HARD provider failure that WON'T fix itself
    // on the next turn — the model id is gone (404) or the key is out of credits (402/401) — is benched for a long,
    // bounded window so the planner/race stops re-walking a dead endpoint every turn. This mirrors the 429 cooldown
    // (available() already gates on cooldownUntil); the only difference is the window length and the trigger. A 413
    // (payload too big) is NOT a dead model — a SMALLER prompt may still fit — so it is remembered as a size ceiling
    // for THIS model only, never a bench. Reversible: VYOM_ONLINE_FASTFAIL=0/false/no/off restores the old behaviour
    // (every status != 200 just returns "" with no bench, exactly as before). Default ON.
    private static final long HARD_DOWN_MS = Env.l("VYOM_ONLINE_HARDDOWN_MS", 600_000);   // 10 min, bounded
    /** smallest prompt length (chars) this model has 413'd on; prompts >= this are skipped as known-too-big. */
    private volatile int tooBigChars = Integer.MAX_VALUE;

    /** ONLINE FAST-FAIL master switch. Default ON; VYOM_ONLINE_FASTFAIL in {0,false,no,off} restores old behaviour. */
    static boolean fastFail() {
        String v = Env.get("VYOM_ONLINE_FASTFAIL");
        if (v == null || v.isBlank()) return true;
        String s = v.trim().toLowerCase();
        return !(s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off"));
    }

    /** A hard, won't-self-heal failure (model gone / out of credits): 404, 402, 401. Benched long, not forever. */
    private static boolean hardDown(int status) { return status == 404 || status == 402 || status == 401; }

    /**
     * A4 — GEMINI STREAMING (docs/latency-baseline.md §A1.1 hotspot #3). Gemini won 13/20 online answers but was
     * asked WHOLE (generateContent), so a Gemini win showed nothing for 6–25 s. With this ON a Gemini model streams
     * through its native SSE endpoint ({@code :streamGenerateContent?alt=sse}) — same request body, same model,
     * same temperature — and joins the streaming race like the OpenAI-shaped providers, so the first visible token
     * lands at Gemini's first-token time. Default ON; VYOM_GEMINI_STREAM in {0,false,no,off} restores the
     * whole-answer behaviour exactly.
     */
    static boolean geminiStream() {
        String v = Env.get("VYOM_GEMINI_STREAM");
        if (v == null || v.isBlank()) return true;
        String s = v.trim().toLowerCase();
        return !(s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off"));
    }

    /** TEST SEAM (never set in production): when non-null, {@link #ask}/{@link #askStream} read the response body
     *  from this (request URL -> body) instead of the network, as a 200. Kavach only admits the real provider hosts,
     *  so a localhost fake server can't stand in; this lets a test drive the exact parse/claim/race code offline. */
    volatile java.util.function.Function<String, java.io.InputStream> transportForTest;
    // Idle-gap cap for a streaming response. The request .timeout() only bounds time-to-headers; once we're
    // reading the SSE body a server that stalls the connection open would block readLine() forever (the answer
    // freezes mid-sentence, un-cancellable). If no data arrives for this long, close the stream and return what
    // streamed so far. Generous: a thinking model may pause before the first token; between tokens it's ms.
    private static final long STREAM_IDLE_MS = 60_000;

    // Multi-key rotation: the same provider can be given SEVERAL keys - envKey plus envKey+"2", "3", … "40"
    // (e.g. MISTRAL_API_KEY, MISTRAL_API_KEY2, … MISTRAL_API_KEY40) - so the same model gets N× the free quota.
    // Stack as many as 40 on the experts / important providers (Mistral, Gemini, Groq, OpenRouter) to keep the
    // debate seats fed under load. On a 429, ask() rotates to the next key and RETRIES immediately; only when
    // EVERY key is throttled does the model get benched (cooldownUntil). One key -> exactly as before. Lazy.
    private static final int MAX_KEYS = 40;
    // Cap how many keys one ask() will try in a single call, so a big pool can't turn one turn into 40 blocking
    // round-trips. The cursor PERSISTS across calls, so the untried keys are simply used by the next call.
    private static final int MAX_TRIES_PER_CALL = 6;
    private volatile java.util.List<String> keyPool;   // null until first resolved
    private final java.util.concurrent.atomic.AtomicInteger keyIdx =
            new java.util.concurrent.atomic.AtomicInteger(0);   // round-robin cursor (atomic: many threads rotate it)

    private CloudModel(String name, String envKey, String url, String model, boolean gemini) {
        this(name, envKey, url, model, gemini, false);
    }
    private CloudModel(String name, String envKey, String url, String model, boolean gemini, boolean anthropic) {
        this.name = name; this.envKey = envKey; this.url = url; this.model = model;
        this.gemini = gemini; this.anthropic = anthropic;
    }

    // --- frontier driver: Claude via the Anthropic Messages API (raw HTTP, like every other provider here).
    //     Gated by ANTHROPIC_API_KEY - absent -> skipped, so this is zero-change until you supply a key. ---
    public static CloudModel claudeOpus() {     // "reason like Claude" - the strongest loop driver
        return new CloudModel("claude-opus", "ANTHROPIC_API_KEY",
            "https://api.anthropic.com/v1/messages", "claude-opus-5", false, true);
    }
    public static CloudModel claudeSonnet() {   // cheaper frontier option (same key)
        return new CloudModel("claude-sonnet", "ANTHROPIC_API_KEY",
            "https://api.anthropic.com/v1/messages", "claude-sonnet-5", false, true);
    }

    // ---- generic FREE-model helpers: wire many models on ONE provider key without a factory each.
    //      (name, modelId) -> a CloudModel on that provider's OpenAI/Gemini-shaped endpoint. All the extra
    //      free models below the hand-written factories go through these. A wrong/absent id is caught by
    //      probe() (returns -2) and benched by Prahari, so a stale id is dead weight, never a crash. ----
    public static CloudModel geminiOf(String name, String id) {
        return new CloudModel(name, "GEMINI_API_KEY",
            "https://generativelanguage.googleapis.com/v1beta/models/" + id + ":generateContent", id, true);
    }
    public static CloudModel groqOf(String name, String id) {
        return new CloudModel(name, "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", id, false);
    }
    public static CloudModel orOf(String name, String id) {
        return new CloudModel(name, "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", id, false);
    }
    public static CloudModel mistralOf(String name, String id) {
        return new CloudModel(name, "MISTRAL_API_KEY",
            "https://api.mistral.ai/v1/chat/completions", id, false);
    }
    public static CloudModel nvidiaOf(String name, String id) {   // NVIDIA NIM: OpenAI-compatible, forever-free
        return new CloudModel(name, "NVIDIA_API_KEY",
            "https://integrate.api.nvidia.com/v1/chat/completions", id, false);
    }
    public static CloudModel hfOf(String name, String id) {       // HuggingFace Inference router (OpenAI-compatible)
        return new CloudModel(name, "HF_API_KEY",
            "https://router.huggingface.co/v1/chat/completions", id, false);
    }
    public static CloudModel cfOf(String name, String id) {       // Cloudflare Workers AI (account id in the URL)
        String acc = Env.get("CF_ACCOUNT_ID");
        return new CloudModel(name, "CF_API_KEY",
            "https://api.cloudflare.com/client/v4/accounts/" + (acc == null ? "" : acc) + "/ai/v1/chat/completions",
            id, false);
    }

    public static CloudModel groq() {
        return new CloudModel("groq", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b", false);
    }
    public static CloudModel groqInstant() {   // 8B - very fast, same free Groq key
        return new CloudModel("groq-instant", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-20b", false);
    }
    public static CloudModel mistral() {
        return new CloudModel("mistral", "MISTRAL_API_KEY",
            "https://api.mistral.ai/v1/chat/completions", "mistral-large-latest", false);
    }
    public static CloudModel mistralSmall() {   // fast, clean output - the reliable default
        return new CloudModel("mistral-small", "MISTRAL_API_KEY",
            "https://api.mistral.ai/v1/chat/completions", "mistral-small-latest", false);
    }
    public static CloudModel openrouterSuper() {
        return new CloudModel("or-super", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "nvidia/nemotron-3-super-120b-a12b:free", false);
    }
    public static CloudModel openrouterUltra() {
        return new CloudModel("or-ultra", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "nvidia/nemotron-3-ultra-550b-a55b:free", false);
    }
    public static CloudModel openrouterGemma() {
        return new CloudModel("or-gemma", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "google/gemma-4-31b-it:free", false);
    }
    // --- extra free models (reuse existing keys; deepen the fallback bench) ---
    public static CloudModel groqGemma() {      // free Groq key
        return new CloudModel("groq-gemma", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "qwen/qwen3.8-27b", false);
    }
    public static CloudModel orDeepseek() {     // free OpenRouter key
        // NOTE: DeepSeek retired its OpenRouter FREE tier (checked live 2026-09-22 - every deepseek/* id is now
        // paid), so the old "deepseek/deepseek-v4-flash-0731:free" 404s and benches on every call. Following the
        // established or-* convention (the NAME is a stable slot; the id behind it drifts to the current best -
        // e.g. or-qwen already serves GLM), this reasoning slot now points at Nex-N2.5-Pro, a still-free 262k
        // reasoner, so CloudPicker's science/hard/math/code buckets keep a working free model here. Deepseek
        // reasoning is still available via the HuggingFace slot (hf-deepseek-r1).
        return new CloudModel("or-deepseek", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "nex-agi/nex-n2.5-pro:free", false);
    }
    public static CloudModel orQwen() {         // free OpenRouter key (currently GLM-5.2)
        return new CloudModel("or-qwen", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "z-ai/glm-5.2:free", false);
    }
    // --- extra FREE models found live (Sept 2026), reusing the existing Groq/OpenRouter keys. All are
    //     free-tier and rate-limited; the 429 cooldown benches any that throttle, so they only deepen the
    //     bench and never block. IDs pulled from the providers' live model lists (valid at wiring time). ---
    public static CloudModel groqQwen36() {     // Groq free key - Qwen3.6 27B (fast general, sibling of 3.8)
        return new CloudModel("groq-qwen36", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "qwen/qwen3.6-27b", false);
    }
    public static CloudModel orLightning() {    // OpenRouter free - NVIDIA Nemotron 3.5 Lightning (1M ctx, fast)
        return new CloudModel("or-lightning", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "nvidia/nemotron-3.5-lightning:free", false);
    }
    public static CloudModel orMinimax27() {    // OpenRouter free - MiniMax M2.7 (196k)
        return new CloudModel("or-minimax27", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "qwen/qwen3.8-27b:free", false);
    }
    public static CloudModel orGemmaFlash() {   // OpenRouter free - Gemma 4 26B A4B (MoE, faster than 31B)
        return new CloudModel("or-gemma-flash", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "google/gemma-4-26b-a4b-it:free", false);
    }
    public static CloudModel orNorthCode() {    // OpenRouter free - Cohere North Mini Code (code specialist)
        return new CloudModel("or-north-code", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "cohere/north-mini-code:free", false);
    }
    public static CloudModel orInkling() {      // OpenRouter free - Thinking Machines Inkling (1M ctx)
        return new CloudModel("or-inkling", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "thinkingmachines/inkling:free", false);
    }
    public static CloudModel orLing() {         // OpenRouter free - Ling 3.0 Flash (very fast)
        return new CloudModel("or-ling", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "inclusionai/ling-3.0-flash-fin:free", false);
    }
    public static CloudModel orAuto() {         // OpenRouter free - meta router that auto-picks a free model
        return new CloudModel("or-auto", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "openrouter/free", false);
    }
    public static CloudModel orLfm() {          // OpenRouter free - Liquid LFM 2.5 (tiny, instant)
        return new CloudModel("or-lfm", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "liquid/lfm-2.5-2.6b:free", false);
    }
    // --- new FREE models found live on OpenRouter (2026-09-22), reusing the existing OPENROUTER_API_KEY. All
    //     free-tier + rate-limited, so the 429 cooldown benches any that throttle; they only DEEPEN the bench. ---
    public static CloudModel orNexMini() {      // OpenRouter free - Nex-N2.5-Mini (fast small reasoner, 262k)
        return new CloudModel("or-nex-mini", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "nex-agi/nex-n2.5-mini:free", false);
    }
    public static CloudModel orDots() {         // OpenRouter free - Dots3-Note (512k context - the long-doc champ)
        return new CloudModel("or-dots", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "dots-studio/dots-3-note-preview:free", false);
    }
    public static CloudModel orLingVl() {       // OpenRouter free - Ling 3.0 Flash VL (FREE vision: text+image+video)
        return new CloudModel("or-ling-vl", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "inclusionai/ling-3.0-flash-vl:free", false);
    }

    public static CloudModel gemini() {
        return new CloudModel("gemini", "GEMINI_API_KEY",
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent",
            "gemini-3.6-flash", true);
    }
    public static CloudModel geminiPro() {   // older pro models are gone for new keys; 3.6-flash is the live one
        return new CloudModel("gemini-pro", "GEMINI_API_KEY",
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent",
            "gemini-3.6-flash", true);
    }

    /** the key pool for this provider: envKey, then envKey+"2".."9" - every non-blank one. Resolved once. */
    private java.util.List<String> keys() {
        java.util.List<String> ks = keyPool;
        if (ks == null) {
            synchronized (this) {
                if (keyPool == null) {
                    java.util.List<String> found = new java.util.ArrayList<>();
                    String base = Env.get(envKey);
                    if (base != null && !base.isBlank()) found.add(base.strip());
                    for (int i = 2; i <= MAX_KEYS; i++) {                 // MISTRAL_API_KEY2 … MISTRAL_API_KEY9
                        String k = Env.get(envKey + i);
                        if (k != null && !k.isBlank() && !found.contains(k.strip())) found.add(k.strip());
                    }
                    keyPool = found;
                }
                ks = keyPool;
            }
        }
        return ks;
    }

    /** the key currently in play (rotates on 429). Null when the provider has no key at all. */
    private String key() {
        java.util.List<String> ks = keys();
        return ks.isEmpty() ? null : ks.get(Math.floorMod(keyIdx.get(), ks.size()));
    }

    /** how many keys back this model - so callers/tests can see the rotation depth. */
    public int keyCount() { return keys().size(); }

    public boolean hasKey() { return !keys().isEmpty(); }

    /** The endpoint host (e.g. "api.groq.com"), for a lightweight reachability probe. "" if unparseable. */
    public String host() {
        try { String h = URI.create(url).getHost(); return h == null ? "" : h; }
        catch (Exception e) { return ""; }
    }

    /** Selectable right now? Keyed AND not inside a rate-limit cooldown window. */
    public boolean available() { return hasKey() && System.currentTimeMillis() >= cooldownUntil; }

    /** Remaining cooldown in ms (0 = ready). For the HUD / diagnostics. */
    public long cooldownRemainingMs() { return Math.max(0, cooldownUntil - System.currentTimeMillis()); }

    /** FAST-FAIL: would a prompt of this length be sent, or is it at/over this model's known 413 size ceiling? */
    public boolean fitsPrompt(int promptLen) { return !fastFail() || promptLen < tooBigChars; }

    /** test seam: the current 413 size ceiling (chars). {@code Integer.MAX_VALUE} = none recorded. */
    int tooBigChars() { return tooBigChars; }

    /** test seam: drive a non-200 status through the fast-fail bookkeeping without a live call. */
    void noteHardStatusForTest(int status, String prompt) { noteHardStatus(status, prompt); }

    public String ask(String prompt) {
        if (!hasKey()) return "";
        // FAST-FAIL: this model already 413'd on a prompt this size or smaller — a retry of the same oversized
        // prompt can only 413 again, so skip the round-trip. (A smaller prompt still gets through: the ceiling is
        // per-size, never a bench.) Only the OpenAI-style body carries the whole prompt we measured; gemini/anthropic
        // bodies wrap it, so the ceiling is advisory — still safe, it only ever SKIPS a known-too-big call.
        if (fastFail() && prompt != null && prompt.length() >= tooBigChars) {
            System.out.println("  [" + name + "] skip: prompt " + prompt.length()
                + " chars >= known 413 ceiling " + tooBigChars);
            return "";
        }
        int n = keys().size();
        int tries = Math.min(n, MAX_TRIES_PER_CALL);
        // Try the current key; on 429 rotate to the next key and retry immediately - but at most `tries` times
        // this call (the cursor persists, so the next call continues through the pool). Bench the model only
        // when we've actually tried every key. One key -> the loop runs once and behaves exactly as before.
        for (int attempt = 0; attempt < tries; attempt++) {
        try {
            JsonObject body = new JsonObject();
            String reqUrl = url;
            if (anthropic) {
                body = anthropicBody(model, prompt);
            } else if (gemini) {
                body = geminiBody(prompt);
                reqUrl = url + "?key=" + key();
            } else {
                body.addProperty("model", model);
                body.addProperty("temperature", 0);
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "user");
                msg.addProperty("content", prompt);
                JsonArray messages = new JsonArray(); messages.add(msg);
                body.add("messages", messages);
            }
            HttpRequest.Builder b = HttpRequest.newBuilder()
                    .uri(URI.create(reqUrl))
                    .timeout(Duration.ofSeconds(anthropic ? 90 : 30))   // frontier models may think longer
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)));
            if (anthropic) {
                b.header("x-api-key", key());
                b.header("anthropic-version", "2023-06-01");
            } else if (!gemini) {
                b.header("Authorization", "Bearer " + key());
            }

            java.util.function.Function<String, java.io.InputStream> fake = transportForTest;
            if (fake != null) {                                    // TEST SEAM: same parse, no network
                String raw = new String(fake.apply(reqUrl).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                return anthropic ? extractAnthropic(raw) : gemini ? extractGemini(raw) : extractOpenAI(raw);
            }
            HttpResponse<String> res = Kavach.I.callApi(http, b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) {
                FastRouter.note429();                              // feed the rate-limit pressure signal
                keyIdx.incrementAndGet();                          // advance the cursor (persists across calls)
                if (attempt < tries - 1) {                         // still within this call's retry budget
                    System.out.println("  [" + name + "] key rate-limited - rotating (try "
                        + (attempt + 2) + "/" + tries + ", pool " + n + ")");
                    continue;
                }
                if (tries >= n) {                                  // we tried every key -> bench the model
                    long ms = retryAfterMs(res);
                    cooldownUntil = System.currentTimeMillis() + ms;
                    System.out.println("  [" + name + "] HTTP 429 rate-limited"
                        + (n > 1 ? " (all " + n + " keys)" : "") + " - cooling down " + (ms / 1000) + "s");
                } else {                                           // untried keys remain -> no bench, next call uses them
                    System.out.println("  [" + name + "] 429 after " + tries + "/" + n
                        + " keys - deferring the rest to the next call");
                }
                return "";
            }
            if (res.statusCode() != 200) {
                System.out.println("  [" + name + "] HTTP " + res.statusCode()   // surface, don't swallow
                    + " - " + res.body().replaceAll("\\s+", " ").strip());
                noteHardStatus(res.statusCode(), prompt);   // FAST-FAIL: bench a dead model / record a size ceiling
                return "";
            }
            return anthropic ? extractAnthropic(res.body())
                 : gemini    ? extractGemini(res.body())
                             : extractOpenAI(res.body());
        } catch (Exception e) {
            System.out.println("  [" + name + "] request error: " + e.getMessage());
            return "";
        }
        }
        return "";
    }

    // ---- B2: KEYED vision fallbacks (Netra's pool after gemini). Each was verified LIVE on a real image with the
    //      user's keys (docs/multimodal-audit.md §B2). Dropped on this key tier: NVIDIA llama-3.2-90b-vision (timed
    //      out), llama-4-maverick / phi-4-multimodal / nemotron-nano-vl (410 end-of-life); Mistral pixtral-large
    //      (invalid model on this tier); Cloudflare llama-3.2-11b-vision (needs a licence "agree" — not accepted on
    //      the user's behalf), gemma-3-12b (account not allowed), llava-1.5 (native /ai/run only, no chat content). ----
    public static CloudModel nvidiaVision()  { return nvidiaOf("nv-llama-3.2-11b-vision", "meta/llama-3.2-11b-vision-instruct"); }
    public static CloudModel pixtral()       { return mistralOf("pixtral", "pixtral-12b-2409"); }
    public static CloudModel cfMistralVision() { return cfOf("cf-mistral-vl", "@cf/mistralai/mistral-small-3.1-24b-instruct"); }
    public static CloudModel cfScoutVision() { return cfOf("cf-llama4-scout", "@cf/meta/llama-4-scout-17b-16e-instruct"); }

    /** Is this an OpenAI-shaped endpoint (so {@link #see} can send it an image)? Gemini/Anthropic bodies differ. */
    public boolean openAiShaped() { return !gemini && !anthropic; }

    /**
     * B2: ONE vision call on an OpenAI-shaped multimodal endpoint (NVIDIA NIM / Mistral Pixtral / Cloudflare Workers
     * AI) — the same key rotation, 429 cooldown and hard-4xx fast-fail bench as {@link #ask}; only the user content
     * carries the image ({@code dataUri} = data:image/jpeg;base64,…). Returns "" on any failure (never throws), so
     * Netra treats it exactly like a failed race entrant.
     */
    public String see(String question, String dataUri) {
        if (!hasKey() || !openAiShaped() || dataUri == null) return "";
        int n = keys().size();
        int tries = Math.min(n, MAX_TRIES_PER_CALL);
        for (int attempt = 0; attempt < tries; attempt++) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            body.addProperty("temperature", 0);
            body.addProperty("max_tokens", 1024);
            JsonObject text = new JsonObject(); text.addProperty("type", "text"); text.addProperty("text", question);
            JsonObject iu = new JsonObject(); iu.addProperty("url", dataUri);
            JsonObject img = new JsonObject(); img.addProperty("type", "image_url"); img.add("image_url", iu);
            JsonArray content = new JsonArray(); content.add(text); content.add(img);
            JsonObject msg = new JsonObject(); msg.addProperty("role", "user"); msg.add("content", content);
            JsonArray messages = new JsonArray(); messages.add(msg);
            body.add("messages", messages);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(35))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + key())
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
            java.util.function.Function<String, java.io.InputStream> fake = transportForTest;
            if (fake != null)                                      // TEST SEAM: same parse, no network
                return extractOpenAI(new String(fake.apply(url).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) {
                keyIdx.incrementAndGet();                          // rotate (persists across calls)
                if (attempt < tries - 1) continue;
                if (tries >= n) cooldownUntil = System.currentTimeMillis() + retryAfterMs(res);   // every key throttled
                System.out.println("  [" + name + "] vision HTTP 429 rate-limited");
                return "";
            }
            if (res.statusCode() != 200) {
                String b = res.body() == null ? "" : res.body().replaceAll("\\s+", " ").strip();
                System.out.println("  [" + name + "] vision HTTP " + res.statusCode() + " - "
                    + (b.length() > 200 ? b.substring(0, 200) : b));
                noteHardStatus(res.statusCode(), null);           // 404/410/401…: bench the dead model (no size ceiling)
                return "";
            }
            return extractOpenAI(res.body());
        } catch (Exception e) {
            System.out.println("  [" + name + "] vision request error: " + e.getMessage());
            return "";
        }
        }
        return "";
    }

    /** The Gemini generateContent body — shared by the whole-answer and the streamed call, so A4's streamed request
     *  is the SAME request (contents + temperature 0) and only the endpoint differs. */
    static JsonObject geminiBody(String prompt) {
        JsonObject body = new JsonObject();
        JsonObject part = new JsonObject(); part.addProperty("text", prompt);
        JsonArray parts = new JsonArray(); parts.add(part);
        JsonObject content = new JsonObject(); content.add("parts", parts);
        JsonArray contents = new JsonArray(); contents.add(content);
        body.add("contents", contents);
        JsonObject gc = new JsonObject(); gc.addProperty("temperature", 0);
        body.add("generationConfig", gc);
        return body;
    }

    /** A4: the native SSE endpoint for this Gemini model — {@code …:generateContent} → {@code …:streamGenerateContent?alt=sse}. */
    String geminiStreamUrl() {
        return url.replace(":generateContent", ":streamGenerateContent") + "?alt=sse";
    }

    /**
     * The Anthropic Messages request body. max_tokens is REQUIRED, NO temperature (rejected on Opus 5), effort=low
     * keeps the planner snappy/cheap while still reasoning at frontier level. A1: when the prompt starts with a
     * registered stable block (persona+preamble, planner header+tool catalog), the user content is two text blocks
     * with cache_control on the stable one — the same bytes, cached across turns ({@link PromptCache}). Otherwise,
     * or under VYOM_PROMPT_CACHE=0, the content is the plain string exactly as before.
     */
    static JsonObject anthropicBody(String model, String prompt) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", 4096);
        JsonObject oc = new JsonObject(); oc.addProperty("effort", "low");
        body.add("output_config", oc);
        JsonObject msg = new JsonObject();
        msg.addProperty("role", "user");
        JsonArray cached = PromptCache.anthropicContent(prompt);
        if (cached != null) msg.add("content", cached);
        else msg.addProperty("content", prompt);
        JsonArray messages = new JsonArray(); messages.add(msg);
        body.add("messages", messages);
        return body;
    }

    public boolean supportsOpenAiStream() { return !gemini && !anthropic; }

    /** Can {@link #askStream} stream this model? OpenAI-shaped always; Gemini via its native SSE (A4, flag-gated);
     *  Anthropic not (it answers whole). The streaming race / chair use this; tool-calling stays OpenAI-only. */
    public boolean supportsStream() { return !anthropic && (!gemini || geminiStream()); }

    /** SSE stream — OpenAI chat.completions, or Gemini streamGenerateContent (A4). {@code onPartial} gets the
     *  accumulated assistant text; the return is the whole text, the same concatenation the whole-answer call parses. */
    public String askStream(String prompt, java.util.function.Consumer<String> onPartial) {
        if (!hasKey() || !supportsStream()) return "";
        if (fastFail() && prompt != null && prompt.length() >= tooBigChars) return "";   // known-too-big: skip
        int n = keys().size();
        int tries = Math.min(n, MAX_TRIES_PER_CALL);
        for (int attempt = 0; attempt < tries; attempt++) {
        try {
            JsonObject body;
            String reqUrl;
            if (gemini) {                                       // A4: same body as ask(), the native SSE endpoint
                body = geminiBody(prompt);
                reqUrl = geminiStreamUrl() + "&key=" + key();
            } else {
                body = new JsonObject();
                body.addProperty("model", model);
                body.addProperty("temperature", 0);
                body.addProperty("stream", true);
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "user");
                msg.addProperty("content", prompt);
                JsonArray messages = new JsonArray(); messages.add(msg);
                body.add("messages", messages);
                reqUrl = url;
            }
            java.util.function.Function<String, java.io.InputStream> fake = transportForTest;
            if (fake != null) return readSse(fake.apply(reqUrl), onPartial);   // TEST SEAM: same parse, no network
            HttpRequest.Builder b = HttpRequest.newBuilder()
                    .uri(URI.create(reqUrl))
                    .timeout(Duration.ofSeconds(45))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)));
            if (!gemini) b.header("Authorization", "Bearer " + key());   // gemini carries its key in the URL
            HttpResponse<java.io.InputStream> res = Kavach.I.callApi(http, b.build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() == 429) {
                FastRouter.note429();                               // feed the rate-limit pressure signal
                keyIdx.incrementAndGet();                           // advance the cursor (persists across calls)
                if (attempt < tries - 1) continue;                  // rotate to the next key and retry the stream
                if (tries >= n) cooldownUntil = System.currentTimeMillis() + DEFAULT_COOLDOWN_MS;  // all keys tried -> bench
                return "";
            }
            if (res.statusCode() != 200) {
                if (gemini) System.out.println("  [" + name + "] stream HTTP " + res.statusCode());   // surface (was whole-call logged)
                noteHardStatus(res.statusCode(), prompt);
                return "";
            }
            return readSse(res.body(), onPartial);
        } catch (Exception e) {
            return "";
        }
        }
        return "";
    }

    /** Read an SSE body to the end (or a stall / barge-in), feeding {@code onPartial} the accumulated text after
     *  each non-empty delta. Both shapes use {@code data: <json>} lines: an OpenAI chunk carries
     *  {@code choices[0].delta.content}; a Gemini chunk is a whole GenerateContentResponse whose
     *  {@code candidates[0].content.parts[].text} is the delta — parsed by the very {@link #extractGemini} the
     *  whole-answer call uses, so the concatenation is byte-identical to the non-streamed answer. */
    private String readSse(java.io.InputStream bodyStream, java.util.function.Consumer<String> onPartial) throws Exception {
        StringBuilder acc = new StringBuilder();
        final long gen = SpeakStream.epoch();
        final long[] lastProgress = { System.currentTimeMillis() };
        // Watchdog: unblock a stalled or barged-in stream by closing the body from the side — a blocked
        // readLine() then throws (caught below) and we return whatever streamed so far, instead of hanging.
        Thread watchdog = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(1000);
                    if (!SpeakStream.live(gen)
                            || System.currentTimeMillis() - lastProgress[0] > STREAM_IDLE_MS) {
                        try { bodyStream.close(); } catch (Exception ignored) {}
                        return;
                    }
                }
            } catch (InterruptedException ignored) {}
        }, "cloud-stream-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        try (java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.InputStreamReader(bodyStream, java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                lastProgress[0] = System.currentTimeMillis();
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).strip();
                if (data.isEmpty() || "[DONE]".equals(data)) continue;
                String piece = gemini ? extractGemini(data) : extractOpenAIDelta(data);
                if (piece.isEmpty()) continue;
                acc.append(piece);
                if (!SpeakStream.live(gen)) break;
                if (onPartial != null) onPartial.accept(acc.toString());
            }
        } finally {
            watchdog.interrupt();   // normal finish: stop the watchdog so it can't close a reused connection
        }
        return acc.toString();
    }

    /**
     * Native structured tool-calling (JARVIS-ROADMAP #2), OpenAI-compatible providers only: send the prompt WITH
     * the tool schemas and return the RAW response body, so the caller runs {@link ToolSchema#parseToolCall} on
     * it. Returns "" when the provider isn't OpenAI-shaped, has no key, or the call fails - the caller then falls
     * back to the text planner. Reuses the multi-key rotation exactly like {@link #ask}.
     */
    public String askWithTools(String prompt, String toolsJson) {
        if (!hasKey() || gemini || anthropic) return "";
        if (toolsJson == null || toolsJson.isBlank() || toolsJson.equals("[]")) return "";
        if (fastFail() && prompt != null && prompt.length() >= tooBigChars) return "";   // known-too-big: skip
        int n = keys().size();
        int tries = Math.min(n, MAX_TRIES_PER_CALL);
        for (int attempt = 0; attempt < tries; attempt++) {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("model", model);
                body.addProperty("temperature", 0);
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "user");
                msg.addProperty("content", prompt);
                JsonArray messages = new JsonArray(); messages.add(msg);
                body.add("messages", messages);
                body.add("tools", JsonParser.parseString(toolsJson));
                body.addProperty("tool_choice", "auto");
                HttpRequest.Builder b = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + key())
                        .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)));
                HttpResponse<String> res = Kavach.I.callApi(http, b.build(), HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 429) {
                    FastRouter.note429();                           // feed the rate-limit pressure signal
                    keyIdx.incrementAndGet();
                    if (attempt < tries - 1) continue;
                    if (tries >= n) cooldownUntil = System.currentTimeMillis() + retryAfterMs(res);
                    return "";
                }
                if (res.statusCode() != 200) { noteHardStatus(res.statusCode(), prompt); return ""; }
                return res.body();
            } catch (Exception e) {
                return "";
            }
        }
        return "";
    }

    private String extractOpenAIDelta(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) return "";
            JsonObject delta = choices.get(0).getAsJsonObject().getAsJsonObject("delta");
            if (delta == null || !delta.has("content") || delta.get("content").isJsonNull()) return "";
            return delta.get("content").getAsString();
        } catch (Exception e) { return ""; }
    }

    /**
     * FAST-FAIL bookkeeping for a non-200, non-429 response (§A1.1 #1). A HARD status (404/402/401) benches the
     * model for a long bounded window so the next turn skips it instead of re-walking it; a 413 records a per-model
     * size ceiling so only an equally-large prompt is skipped (a smaller one may still fit). A no-op when fast-fail
     * is off or the status is something transient (5xx/timeout handled by the normal "" return + Prahari's 3-strike).
     */
    private void noteHardStatus(int status, String prompt) {
        if (!fastFail()) return;
        if (hardDown(status)) {
            cooldownUntil = Math.max(cooldownUntil, System.currentTimeMillis() + HARD_DOWN_MS);
            System.out.println("  [" + name + "] HTTP " + status + " (model gone / no credits) - benched "
                + (HARD_DOWN_MS / 1000) + "s");
        } else if (status == 413 && prompt != null) {
            int at = prompt.length();
            if (at < tooBigChars) {
                tooBigChars = at;
                System.out.println("  [" + name + "] HTTP 413 - prompts >= " + at + " chars skipped for this model");
            }
        }
    }

    /** How long to bench a 429'd model: the Retry-After header if present, else the provider's
     *  "try again in Xs" body hint (Groq/OpenAI style), else a default - all capped to MAX. */
    private long retryAfterMs(HttpResponse<String> res) {
        long ms = -1;
        String hdr = res.headers().firstValue("retry-after").orElse("").strip();
        if (hdr.matches("\\d+")) {                       // Retry-After: <delta-seconds>
            try { ms = Long.parseLong(hdr) * 1000L; } catch (NumberFormatException ignored) {}
        }
        if (ms < 0) {                                    // fall back to the body hint: "try again in 9.975s"
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("try again in ([0-9.]+)s").matcher(res.body());
            if (m.find()) { try { ms = (long) (Double.parseDouble(m.group(1)) * 1000); } catch (NumberFormatException ignored) {} }
        }
        if (ms < 0) ms = DEFAULT_COOLDOWN_MS;
        return Math.min(Math.max(ms, 1000), MAX_COOLDOWN_MS);   // clamp to [1s, MAX]
    }

    /**
     * Lightweight health probe for Prahari: a models-list GET (NO generation, no quota burn).
     * Returns rough latency (ms) if the list is reachable AND this model id is present; -2 if
     * reachable but the model is absent (e.g. deprecated); -1 on any unreachable/parse error.
     * -1 means "no data" - callers must NOT treat it as a failure.
     */
    public long probe() {
        if (!hasKey()) return -1;
        try {
            HttpRequest.Builder b;
            if (anthropic) {
                b = HttpRequest.newBuilder().uri(URI.create("https://api.anthropic.com/v1/models"))
                        .header("x-api-key", key()).header("anthropic-version", "2023-06-01");
            } else if (gemini) {
                int i = url.indexOf("/models/");
                String listUrl = (i > 0 ? url.substring(0, i) : url) + "/models?key=" + key();
                b = HttpRequest.newBuilder().uri(URI.create(listUrl));
            } else {
                b = HttpRequest.newBuilder().uri(URI.create(url.replace("/chat/completions", "/models")))
                        .header("Authorization", "Bearer " + key());
            }
            long t0 = System.nanoTime();
            HttpResponse<String> res = Kavach.I.callApi(http,
                    b.timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return -1;              // unreachable/auth -> no-data
            long ms = (System.nanoTime() - t0) / 1_000_000;
            return res.body().contains(model) ? ms : -2;         // model present? else deprecated/absent
        } catch (Exception e) {
            return -1;                                            // no-data (never a DOWN signal)
        }
    }

    /** Concatenate the text blocks out of an Anthropic Messages response (skips thinking/other blocks). */
    private String extractAnthropic(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            String cache = cacheUsage(root);   // A1: prove the cached prefix is being READ (the live AC capture reads this)
            if (!cache.isEmpty()) System.out.println("CACHE " + name + " " + cache);
            JsonArray content = root.getAsJsonArray("content");
            if (content == null || content.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (JsonElement el : content) {
                JsonObject blk = el.getAsJsonObject();
                if (blk.has("type") && "text".equals(blk.get("type").getAsString())
                        && blk.has("text") && !blk.get("text").isJsonNull())
                    sb.append(blk.get("text").getAsString());
            }
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    /** A1: "read=N write=M in=K" from an Anthropic response's usage (cache_read_input_tokens /
     *  cache_creation_input_tokens / input_tokens), or "" when the response carries no cache fields. Never throws. */
    static String cacheUsage(JsonObject root) {
        try {
            JsonObject u = root.getAsJsonObject("usage");
            if (u == null || !(u.has("cache_read_input_tokens") || u.has("cache_creation_input_tokens"))) return "";
            return "read=" + num(u, "cache_read_input_tokens") + " write=" + num(u, "cache_creation_input_tokens")
                 + " in=" + num(u, "input_tokens");
        } catch (Exception e) { return ""; }
    }
    private static long num(JsonObject o, String k) {
        try { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0; } catch (Exception e) { return 0; }
    }

    /** Pull the assistant text out of an OpenAI-shape response, robustly (handles missing/null fields). */
    private String extractOpenAI(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) return "";
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null || !msg.has("content") || msg.get("content").isJsonNull()) return "";
            return stripThink(msg.get("content").getAsString());
        } catch (Exception e) { return ""; }
    }

    /** Reasoning models (DeepSeek-R1, QwQ, ...) prepend a &lt;think&gt;...&lt;/think&gt; trace before the real
     *  answer. Drop everything up to the last closing tag so the user only sees the answer, not the scratchpad. */
    static String stripThink(String c) {
        if (c == null) return "";
        int te = c.lastIndexOf("</think>");
        return te >= 0 ? c.substring(te + 8).stripLeading() : c;
    }
    /** Pull the text out of a Gemini-shape response, concatenating all text parts. */
    private String extractGemini(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray candidates = root.getAsJsonArray("candidates");
            if (candidates == null || candidates.isEmpty()) return "";
            JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
            if (content == null) return "";
            JsonArray parts = content.getAsJsonArray("parts");
            if (parts == null || parts.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (JsonElement p : parts) {
                JsonObject po = p.getAsJsonObject();
                if (po.has("text") && !po.get("text").isJsonNull()) sb.append(po.get("text").getAsString());
            }
            return sb.toString();
        } catch (Exception e) { return ""; }
    }
}
