import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class Ai {

    private final HttpClient http = HttpClient.newHttpClient();
    private final AiRouter router;   // may be null (then local-only)

    // OFFLINE model tiers, chosen by FastRouter.complexity so there's ONE source of truth for
    // "smallest capable model wins": simple -> 3b, normal -> 7b, code -> coder:7b, complex -> 14b.
    // The 14B is the heavy OFFLINE-ONLY brain (never online); when online the cloud answers instead.
    private static java.util.List<String> localFor(String goal) {
        switch (FastRouter.complexity(goal)) {
            // Dedicated per-tier models (models/*.Modelfile: base + Vyom instructions, no
            // training). Their raw bases are deleted (weights live on inside the dedicated
            // model - shared blob), so each falls back to the general qwen2.5:7b, never a base.
            case CODE:    return java.util.List.of("vyom-code:7b",   "qwen2.5:7b");
            case COMPLEX: return java.util.List.of("vyom-think:14b", "qwen2.5:7b");   // heavy offline -> big model
            case SIMPLE:  return java.util.List.of("vyom-fast:3b",   "qwen2.5:7b");
            default:      return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
        }
    }

    public Ai() { this(null); }
    public Ai(AiRouter router) { this.router = router; }

    public String ask(String prompt) { return ask(prompt, prompt); }

    /** @param goalHint the raw question/goal, used to pick the best models for the task. */
    public String ask(String prompt, String goalHint) {
        // ONLINE: answer with the cloud models (fast) - no local model loads.
        if (router != null) {
            String cloud = router.askBest(prompt, goalHint);
            if (cloud != null && !cloud.isBlank()) return cloud.strip();
        }
        // Online but cloud didn't answer -> a quick 7b (never the heavy 14b, keep it snappy).
        // OFFLINE -> local tiers: 3b trivial, 7b normal, 14b for heavy.
        boolean online = router != null && router.online();
        java.util.List<String> models = online ? java.util.List.of("qwen2.5:7b") : localFor(goalHint);
        for (String model : models) {
            // HARD RULE: the 14B is OFFLINE-ONLY. If we're online, it must never run.
            if (online && FastRouter.isOfflineOnly(model)) continue;
            String r = callOllama(model, prompt);
            if (r != null && !r.isBlank()) return r.strip();
        }
        return "";
    }

    private String callOllama(String model, String prompt) {
        long t0 = System.nanoTime();
        try {
            String body = "{"
                    + "\"model\":\"" + model + "\","
                    + "\"stream\":false,"
                    + "\"keep_alive\":\"5m\","
                    + "\"options\":{\"temperature\":0},"
                    + "\"prompt\":\"" + escape(prompt) + "\""
                    + "}";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:11434/api/generate"))
                    .timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());

            boolean ok = response.statusCode() == 200;
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok);
            if (!ok) {
                System.out.println("  ollama error " + response.statusCode() + " (" + model + ")");
                return "";
            }
            return field(response.body(), "response");

        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            System.out.println("  ollama not reachable: " + e.getMessage());
            return "";
        }
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"') b.append("\\\"");
            else if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else b.append(c);
        }
        return b.toString();
    }

    static String field(String json, String name) {
        String key = "\"" + name + "\":\"";
        int start = json.indexOf(key);
        if (start < 0) return "";
        start += key.length();

        StringBuilder b = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\') {
                char n = json.charAt(++i);
                if (n == 'n') b.append('\n');
                else if (n == 't') b.append('\t');
                else if (n == 'r') b.append('\r');
                else if (n == 'u') { b.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16)); i += 4; }
                else b.append(n);
            } else if (c == '"') {
                break;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}