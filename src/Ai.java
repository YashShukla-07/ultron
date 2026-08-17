import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class Ai {

    private final HttpClient http = HttpClient.newHttpClient();
    private final AiRouter router;   // may be null (then local-only)

    // offline model tiers by task weight: trivial -> 3b, everything else -> 7b, code -> coder:7b.
    // (14b was dropped - 10GB is too heavy for a 16GB Mac; it swapped and lagged everything.)
    // Each list's later entries are fallbacks used only if the first is missing/returns nothing.
    private static final java.util.List<String> CODE_WORDS = java.util.List.of(
        "code", "program", "debug", "script", "function", "refactor", "algorithm",
        "regex", "compile", "java", "python", "javascript", "sql", "bug in", "stack trace");
    private static final java.util.List<String> HEAVY_WORDS = java.util.List.of(
        "explain", "detail", "in depth", "analyz", "analyse", "compare", "why ", "how does",
        "how do", "complex", "essay", "summar", "step by step", "research", "deeply",
        "prove", "reason", "calculate", "solve", "list all", "evaluate", "design", "difference between");
    private static final java.util.List<String> GREET = java.util.List.of(
        "hi", "hey", "hello", "yo", "sup", "thanks", "thank you", "good morning", "good evening", "good night");
    private static final java.util.List<String> FACTUAL = java.util.List.of(
        "who", "what", "when", "where", "which", "whose", "how many", "how much", "how old", "how tall", "how far");

    /** pick local models for this goal, fastest suitable first, with fallbacks. */
    private static java.util.List<String> localFor(String goal) {
        String g = goal == null ? "" : goal.toLowerCase().trim();
        int words = g.isEmpty() ? 0 : g.split("\\s+").length;
        if (CODE_WORDS.stream().anyMatch(g::contains))
            return java.util.List.of("qwen2.5-coder:7b", "qwen2.5:7b", "qwen2.5:7b");
        if (words > 12 || HEAVY_WORDS.stream().anyMatch(g::contains))
            return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
        // factual questions must NOT go to the tiny 3b (it hallucinates) even if short
        boolean factual = FACTUAL.stream().anyMatch(g::startsWith);
        boolean trivial = !factual && (words <= 4 || GREET.stream().anyMatch(w -> g.equals(w) || g.startsWith(w + " ")));
        if (trivial)
            return java.util.List.of("qwen2.5:3b", "qwen2.5:7b");
        return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
    }

    public Ai() { this(null); }
    public Ai(AiRouter router) { this.router = router; }

    public String ask(String prompt) { return ask(prompt, prompt); }

    /** @param goalHint the raw question/goal, used to pick the best models for the task. */
    public String ask(String prompt, String goalHint) {
        // quality path: answer via the task-appropriate cloud models when online
        if (router != null) {
            String cloud = router.askBest(prompt, goalHint);
            if (cloud != null && !cloud.isBlank()) return cloud.strip();
        }
        // offline / fallback: local ollama - 3b for trivial, 7b otherwise (14b dropped: too big for 16GB)
        for (String model : localFor(goalHint)) {
            String r = callOllama(model, prompt);
            if (r != null && !r.isBlank()) return r.strip();
        }
        return "";
    }

    private String callOllama(String model, String prompt) {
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

            if (response.statusCode() != 200) {
                System.out.println("  ollama error " + response.statusCode() + " (" + model + ")");
                return "";
            }
            return field(response.body(), "response");

        } catch (Exception e) {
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