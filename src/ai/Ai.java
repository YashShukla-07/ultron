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
            // SIMPLE = greetings / quick chit-chat, where VOICE is everything and no tool recall is needed:
            // use the LoRA-fine-tuned Vyom 3B (models/train/) - it speaks in his voice natively. Falls back to
            // the prompt-wrapped vyom-fast:3b, then the 7B, if the trained model isn't built on this machine.
            case SIMPLE:  return java.util.List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b");
            default:      return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
        }
    }

    public Ai() { this(null); }
    public Ai(AiRouter router) { this.router = router; }

    public String ask(String prompt) { return ask(prompt, prompt); }

    /** @param goalHint the raw question/goal, used to pick the best models for the task. */
    public String ask(String prompt, String goalHint) {
        return ask(prompt, goalHint, null);
    }

    /** @param onPartial accumulated answer so far (TTS can start on the first sentence). */
    public String ask(String prompt, String goalHint, java.util.function.Consumer<String> onPartial) {
        // ONLINE: stream in GOAL-AWARE priority order (CloudPicker.order) so the model that answers is the
        // BEST one for THIS question - a strong reasoner for a hard/understanding goal, a fast one for chit-chat -
        // not just whichever cloud happened to be first. Reasoners that can't stream degrade to a whole answer.
        if (router != null) {
            if (onPartial != null) {
                String streamed = router.askCloudsStream(prompt, CloudPicker.order(goalHint), onPartial);
                if (streamed != null && !streamed.isBlank()) return streamed.strip();
            }
            String cloud = router.askBest(prompt, goalHint);
            if (cloud != null && !cloud.isBlank()) {
                if (onPartial != null) onPartial.accept(cloud.strip());
                return cloud.strip();
            }
        }
        // "online" here means cloud is the primary brain, so the local tier only needs the light 7B fallback.
        // Under a LOCAL pin (cloudEnabled == false) we're on-device by choice: use the FULL local roster
        // (localFor includes the heavy 14B for complex asks), even though the network itself is still up.
        boolean online = router != null && router.online() && router.cloudEnabled();
        java.util.List<String> models = online ? java.util.List.of("qwen2.5:7b") : localFor(goalHint);
        for (String model : models) {
            if (online && FastRouter.isOfflineOnly(model)) continue;
            String r = onPartial != null ? callOllamaStream(model, prompt, onPartial) : callOllama(model, prompt);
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

    private String callOllamaStream(String model, String prompt, java.util.function.Consumer<String> onPartial) {
        long t0 = System.nanoTime();
        try {
            String body = "{"
                    + "\"model\":\"" + model + "\","
                    + "\"stream\":true,"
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
            HttpResponse<java.util.stream.Stream<String>> response =
                    http.send(request, HttpResponse.BodyHandlers.ofLines());
            boolean ok = response.statusCode() == 200;
            StringBuilder acc = new StringBuilder();
            if (ok) {
                long gen = SpeakStream.epoch();
                try (java.util.stream.Stream<String> lines = response.body()) {
                    var it = lines.iterator();
                    while (it.hasNext() && SpeakStream.live(gen)) {
                        String line = it.next();
                        String piece = field(line, "response");
                        if (!piece.isEmpty()) {
                            acc.append(piece);
                            onPartial.accept(acc.toString());
                        }
                    }
                }
            }
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok && acc.length() > 0);
            return acc.toString();
        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            return callOllama(model, prompt);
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