import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class CloudModel {

    public final String name;
    private final String envKey;
    private final String url;
    private final String model;
    private final boolean gemini;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).build();

    private CloudModel(String name, String envKey, String url, String model, boolean gemini) {
        this.name = name; this.envKey = envKey; this.url = url; this.model = model; this.gemini = gemini;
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
            String body; String reqUrl = url;
            if (gemini) {
                body = "{\"contents\":[{\"parts\":[{\"text\":\"" + esc(prompt) + "\"}]}],"
                     + "\"generationConfig\":{\"temperature\":0}}";
                reqUrl = url + "?key=" + key();
            } else {
                body = "{\"model\":\"" + model + "\",\"temperature\":0,"
                     + "\"messages\":[{\"role\":\"user\",\"content\":\"" + esc(prompt) + "\"}]}";
            }
            HttpRequest.Builder b = HttpRequest.newBuilder()
                    .uri(URI.create(reqUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (!gemini) b.header("Authorization", "Bearer " + key());

            HttpResponse<String> res = Kavach.I.callApi(http, b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return gemini ? extractGemini(res.body()) : extractOpenAI(res.body());
        } catch (Exception e) {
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
            if (gemini) {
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

    private String extractOpenAI(String json) {
        int c = json.indexOf("\"content\":\"");
        if (c < 0) return "";
        return unesc(readString(json, c + 11));
    }
    private String extractGemini(String json) {
        int c = json.indexOf("\"text\":\"");
        if (c < 0) return "";
        return unesc(readString(json, c + 8));
    }
    private String readString(String json, int start) {
        StringBuilder b = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char ch = json.charAt(i);
            if (ch == '\\') { b.append(ch).append(json.charAt(++i)); }
            else if (ch == '"') break;
            else b.append(ch);
        }
        return b.toString();
    }
    private String unesc(String s) {
        return s.replace("\\n","\n").replace("\\t","\t").replace("\\\"","\"").replace("\\\\","\\");
    }
    private String esc(String s) {
        return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t");
    }
}