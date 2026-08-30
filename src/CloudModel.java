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
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).build();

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

    public static CloudModel groq() {
        return new CloudModel("groq", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", false);
    }
    public static CloudModel groqInstant() {   // 8B - very fast, same free Groq key
        return new CloudModel("groq-instant", "GROQ_API_KEY",
            "https://api.groq.com/openai/v1/chat/completions", "llama-3.1-8b-instant", false);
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
            "https://api.groq.com/openai/v1/chat/completions", "gemma2-9b-it", false);
    }
    public static CloudModel orDeepseek() {     // free OpenRouter key
        return new CloudModel("or-deepseek", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "deepseek/deepseek-chat:free", false);
    }
    public static CloudModel orLlama() {        // free OpenRouter key
        return new CloudModel("or-llama", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama-3.3-70b-instruct:free", false);
    }
    public static CloudModel orQwen() {         // free OpenRouter key
        return new CloudModel("or-qwen", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "qwen/qwen-2.5-72b-instruct:free", false);
    }
    public static CloudModel orQwenCoder() {    // free OpenRouter key - strong at code
        return new CloudModel("or-coder", "OPENROUTER_API_KEY",
            "https://openrouter.ai/api/v1/chat/completions", "qwen/qwen-2.5-coder-32b-instruct:free", false);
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

    private String key() { return Env.get(envKey); }

    public boolean hasKey() {
        String k = key();
        return k != null && !k.isBlank();
    }

    public String ask(String prompt) {
        if (!hasKey()) return "";
        try {
            JsonObject body = new JsonObject();
            String reqUrl = url;
            if (anthropic) {
                // Anthropic Messages API: max_tokens REQUIRED, NO temperature (rejected on Opus 5),
                // effort=low keeps the planner snappy/cheap while still reasoning at frontier level.
                body.addProperty("model", model);
                body.addProperty("max_tokens", 4096);
                JsonObject oc = new JsonObject(); oc.addProperty("effort", "low");
                body.add("output_config", oc);
                JsonObject msg = new JsonObject();
                msg.addProperty("role", "user");
                msg.addProperty("content", prompt);
                JsonArray messages = new JsonArray(); messages.add(msg);
                body.add("messages", messages);
            } else if (gemini) {
                JsonObject part = new JsonObject(); part.addProperty("text", prompt);
                JsonArray parts = new JsonArray(); parts.add(part);
                JsonObject content = new JsonObject(); content.add("parts", parts);
                JsonArray contents = new JsonArray(); contents.add(content);
                body.add("contents", contents);
                JsonObject gc = new JsonObject(); gc.addProperty("temperature", 0);
                body.add("generationConfig", gc);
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

            HttpResponse<String> res = Kavach.I.callApi(http, b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                System.out.println("  [" + name + "] HTTP " + res.statusCode()   // surface, don't swallow
                    + " - " + res.body().replaceAll("\\s+", " ").strip());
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

    /** Pull the assistant text out of an OpenAI-shape response, robustly (handles missing/null fields). */
    private String extractOpenAI(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) return "";
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null || !msg.has("content") || msg.get("content").isJsonNull()) return "";
            return msg.get("content").getAsString();
        } catch (Exception e) { return ""; }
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