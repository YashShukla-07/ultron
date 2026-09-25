import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class Ai {

    private final HttpClient http = HttpClient.newHttpClient();
    private final AiRouter router;   // may be null (then local-only)
    // Preferred OFFLINE brain: colibrì (Qwen3.6-35B streamed from disk) — a bigger local model than any
    // Ollama tier that fits 16 GB. Costs nothing until up() finds a running `coli serve`; see Colibri.java.
    private final Colibri colibri = new Colibri();

    // OFFLINE model tiers, chosen by FastRouter.complexity so there's ONE source of truth for
    // "smallest capable model wins": simple -> 3b, normal -> 7b, code -> coder:7b, complex -> 14b.
    // The 14B is the heavy OFFLINE-ONLY brain (never online); when online the cloud answers instead.
    private static java.util.List<String> localFor(String goal) {
        switch (FastRouter.complexity(goal)) {
            // Dedicated per-tier models (models/*.Modelfile: base + Vyom instructions, no
            // training). Their raw bases are deleted (weights live on inside the dedicated
            // model - shared blob), so each falls back to the general 7B, never a base.
            case CODE:    return java.util.List.of("vyom-code:7b",   "vyom-think:30b", "qwen2.5:7b");
            case COMPLEX: return java.util.List.of("vyom-think:30b", "qwen2.5:7b");   // heavy offline -> Qwen3-30B-A3B MoE (bigger + faster than the old 14b)
            // SIMPLE = greetings / quick chit-chat, where VOICE is everything and no tool recall is needed:
            // use the LoRA-fine-tuned Vyom 3B (models/train/) - it speaks in his voice natively. Falls back to
            // the prompt-wrapped vyom-fast:3b, then the 7B, if the trained model isn't built on this machine.
            case SIMPLE:  return java.util.List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b");
            default:      return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
        }
    }

    public Ai() { this(null); }
    public Ai(AiRouter router) { this.router = router; }

    /** true when the cloud is the primary brain (online AND not LOCAL-pinned) - so a local model used here is only
     *  a fallback and should unload promptly instead of pinning GB. Cheap: online() is cached ~15s. */
    private boolean cloudPrimary() { return router != null && router.online() && router.cloudEnabled(); }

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
        boolean localAllowed = router == null || router.localEnabled();
        // When online, the cloud is the primary brain and the local roster is only a FALLBACK for when every
        // cloud key is rate-limited or unreachable. For SIMPLE/chit-chat that fallback used to be the 3B alone,
        // whose Hindi is broken ("कै. इत्या कोई भी, सर."); adding the 7B means a cloud-exhausted greeting still
        // gets a coherent reply fast instead of gibberish or a hang. Heavier asks keep no online fallback (the
        // cloud is far better there, and a wrong local answer is worse than retrying the cloud).
        java.util.List<String> models = !localAllowed ? java.util.List.of()
                : (online ? (FastRouter.complexity(goalHint) == FastRouter.Complexity.SIMPLE
                        ? java.util.List.of("vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b")
                        : java.util.List.of())
                   : localFor(goalHint));
        // FAST LOCAL BRAIN: the configurable local engine (VYOM_COLIBRI_URL). It now points at Rapid-MLX
        // (an OpenAI-compatible server running a small 4B ~4× faster than Ollama, ~2.4 GB, kept warm), so it
        // carries the FAST tier — SIMPLE greetings AND NORMAL everyday questions — for instant answers at a low,
        // steady RAM floor. COMPLEX (and CODE) are deliberately NOT sent here: those want the bigger Ollama 30B /
        // dedicated coder, loaded ON DEMAND in the tier loop below and unloaded promptly after. This keeps only
        // one small model resident on the hot path and reserves the heavy model's RAM for when it's truly needed.
        // (The old routing assumed this slot was a big-but-slow 35B and skipped it for "hi" while using it for hard
        // asks — the opposite of what a fast 4B wants.) Falls straight through to Ollama if the engine is down.
        FastRouter.Complexity cx = FastRouter.complexity(goalHint);
        boolean fastTier = cx == FastRouter.Complexity.SIMPLE || cx == FastRouter.Complexity.NORMAL;
        if (localAllowed && fastTier && colibri.up()) {
            String r = onPartial != null ? colibri.askStream(prompt, onPartial) : colibri.ask(prompt);
            if (r != null && !r.isBlank()) return r.strip();
        }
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
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", false);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, cloudPrimary()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            body.add("options", opts);
            body.addProperty("prompt", prompt);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());

            boolean ok = response.statusCode() == 200;
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok);
            if (!ok) {
                System.out.println("  ollama error " + response.statusCode() + " (" + model + ")");
                return "";
            }
            return stripThink(com.google.gson.JsonParser.parseString(response.body()).getAsJsonObject().get("response").getAsString());

        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            System.out.println("  ollama not reachable: " + e.getMessage());
            return "";
        }
    }

    /** Remove a model's reasoning block from an answer. Qwen3-class local models (vyom-think:30b) emit
     *  a leading {@code <think>…</think>} even under /no_think (often empty); it must never reach the
     *  spoken answer or the plan parser. Handles the streaming case too: an unclosed {@code <think>}
     *  hides everything after it until the closing tag arrives. No think tag -> returned unchanged. */
    static String stripThink(String s) {
        if (s == null) return "";
        int open = s.indexOf("<think>");
        if (open < 0) return s;
        int close = s.indexOf("</think>", open);
        if (close < 0) return s;            // still inside the block (mid-stream): SHOW it so the UI doesn't hang
        return (s.substring(0, open) + s.substring(close + 8)).stripLeading();
    }

    private String callOllamaStream(String model, String prompt, java.util.function.Consumer<String> onPartial) {
        long t0 = System.nanoTime();
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", true);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, cloudPrimary()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            body.add("options", opts);
            body.addProperty("prompt", prompt);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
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
                            onPartial.accept(stripThink(acc.toString()));   // hide the <think> block as it streams
                        }
                    }
                }
            }
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok && acc.length() > 0);
            return stripThink(acc.toString());
        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            return callOllama(model, prompt);
        }
    }

    /** Escape a string for embedding in a JSON string value. Handles all JSON-mandated escapes:
     *  quote, backslash, control characters U+0000-U+001F, and Unicode line/paragraph separators. */
    static String escape(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.toString();
    }

    /** Extract a string field value from a JSON object. Handles escaped characters including \\uXXXX.
     *  Falls back gracefully: returns "" when the field is absent or not a string. */
    static String field(String json, String name) {
        if (json == null || name == null) return "";
        String key = "\"" + name + "\"";
        int ki = json.indexOf(key);
        if (ki < 0) return "";
        // skip past the key, then past the colon and any whitespace
        int ci = json.indexOf(':', ki + key.length());
        if (ci < 0) return "";
        int vi = ci + 1;
        while (vi < json.length() && json.charAt(vi) <= ' ') vi++;
        if (vi >= json.length() || json.charAt(vi) != '"') return "";   // not a string value
        vi++;   // skip the opening quote
        StringBuilder b = new StringBuilder();
        for (int i = vi; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(++i);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            try {
                                b.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) { b.append('u'); }
                        } else { b.append('u'); }
                        break;
                    default: b.append(n);
                }
            } else if (c == '"') break;
            else b.append(c);
        }
        return b.toString();
    }
}
