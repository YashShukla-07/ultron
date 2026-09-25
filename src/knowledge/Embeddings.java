import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Embeddings - local text embeddings via Ollama's {@code /api/embeddings}, used for semantic memory recall
 * (docs/JARVIS-ROADMAP.md #4). Runs entirely on-box with a small embedding model (default nomic-embed-text,
 * override with VYOM_EMBED_MODEL). This is a pure OPTIONAL accelerator: if the model isn't pulled or Ollama
 * isn't up, {@link #embed} returns null and callers fall back to lexical {@link Relevance} - zero regression.
 *
 * Availability is probed once and cached (with a cooldown on failure) so a missing model never adds latency
 * to more than the first attempt.
 */
public final class Embeddings {

    private Embeddings() {}

    private static final String MODEL = model();
    private static final long RETRY_COOLDOWN_MS = 5 * 60_000L;

    private static volatile Boolean available = null;   // null = unknown, then cached true/false
    private static volatile long lastFail = 0;

    private static String model() {
        String e = Env.get("VYOM_EMBED_MODEL");
        return (e != null && !e.isBlank()) ? e.strip() : "nomic-embed-text";
    }

    /** true if we currently believe the embed model is reachable (probes lazily, caches with a cooldown). */
    public static boolean available() {
        if (Boolean.TRUE.equals(available)) return true;
        if (Boolean.FALSE.equals(available) && System.currentTimeMillis() - lastFail < RETRY_COOLDOWN_MS)
            return false;
        return embed("ping") != null;   // a real probe; embed() flips the cached flag
    }

    /** the embedding vector for {@code text}, or null if embeddings are unavailable or the call failed. */
    public static float[] embed(String text) {
        if (text == null || text.isBlank()) return null;
        if (Boolean.FALSE.equals(available) && System.currentTimeMillis() - lastFail < RETRY_COOLDOWN_MS)
            return null;
        try {
            JsonObject req = new JsonObject();
            req.addProperty("model", MODEL);
            req.addProperty("prompt", text);
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/embeddings"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(req.toString()))
                    .build();
            HttpResponse<String> resp = Http.CLIENT.send(r, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) { markDown(); return null; }
            JsonArray arr = JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("embedding");
            if (arr == null || arr.size() == 0) { markDown(); return null; }
            float[] v = new float[arr.size()];
            for (int i = 0; i < v.length; i++) v[i] = arr.get(i).getAsFloat();
            available = Boolean.TRUE;
            return v;
        } catch (Exception e) {
            markDown();
            return null;
        }
    }

    private static void markDown() { available = Boolean.FALSE; lastFail = System.currentTimeMillis(); }

    /** cosine similarity of two equal-length vectors; 0 if null/mismatched/degenerate. */
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
