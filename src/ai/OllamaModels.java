import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OllamaModels — the models resident inside Ollama, as one {@link Lifecycle} resource. Ollama's own
 * {@code keep_alive} timers stay the idle policy (fast 5m / heavy 30s / cloud-primary 30s / VLM 2m — unchanged);
 * this adds the two things a timer can't do:
 * <ul>
 *   <li><b>know which models are OURS</b> — every model Vyom asks Ollama to hold resident is noted here (via
 *       {@link FastRouter#keepAlive} and the VLM call), so a model someone else loaded into a shared server is never
 *       touched;</li>
 *   <li><b>release on a mode flip</b> — when the cloud becomes the brain, OUR non-embedding models are unloaded
 *       right away ({@code keep_alive:0}) instead of sitting out their window. Embeddings stay: semantic memory uses
 *       them online too.</li>
 * </ul>
 */
final class OllamaModels {
    private OllamaModels() {}

    private static final Set<String> OURS = ConcurrentHashMap.newKeySet();

    /** Record that Vyom asked Ollama to keep {@code model} resident. Cheap; safe from any thread. */
    static void noteOurs(String model) { if (model != null && !model.isBlank()) OURS.add(norm(model)); }

    /** Did Vyom load this model? (test seam + readout) */
    static boolean isOurs(String model) { return model != null && !model.isBlank() && OURS.contains(norm(model)); }

    /** Ollama's canonical name: an untagged request ("vyom") is listed by /api/ps as "vyom:latest", so both sides are
     *  compared with ":latest" appended when the last path segment carries no tag ("host:5000/x" is still untagged). */
    static String norm(String model) {
        String m = model.trim();
        return m.substring(m.lastIndexOf('/') + 1).contains(":") ? m : m + ":latest";
    }

    /** test seam */
    static void forgetForTest() { OURS.clear(); }

    /** Embedding models are never released by a mode flip — semantic recall needs them online and offline. */
    static boolean isEmbed(String model) { return model != null && model.toLowerCase().contains("embed"); }

    /** One resident model as Ollama reports it. {@code expiresInMs} is wall-clock based (a sleeping Mac pauses
     *  Ollama's timer, so after a wake it can read negative until Ollama's scheduler catches up). */
    record Loaded(String name, long expiresInMs, long vramMb) {}

    /** The models Ollama holds right now ({@code GET /api/ps}); empty on any failure. */
    static List<Loaded> resident() {
        List<Loaded> out = new ArrayList<>();
        try {
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/ps"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = Http.AI.send(r, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return out;
            var models = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("models");
            if (models == null) return out;
            long now = System.currentTimeMillis();
            for (var el : models) {
                var o = el.getAsJsonObject();
                String name = o.has("name") ? o.get("name").getAsString() : null;
                if (name == null) continue;
                long exp = -1;
                try { exp = java.time.OffsetDateTime.parse(o.get("expires_at").getAsString()).toInstant().toEpochMilli() - now; }
                catch (Exception ignored) {}
                long vram = o.has("size_vram") ? o.get("size_vram").getAsLong() >> 20 : 0;
                out.add(new Loaded(name, exp, vram));
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Unload every resident model that is OURS and not an embedding model. Returns the names released. */
    static List<String> releaseOurs() {
        List<String> released = new ArrayList<>();
        for (Loaded m : resident()) {
            if (!isOurs(m.name()) || isEmbed(m.name())) continue;
            if (unload(m.name())) released.add(m.name());
        }
        if (!released.isEmpty()) System.out.println("LIFECYCLE released local models (cloud is the brain): " + released);
        return released;
    }

    /** Ask Ollama to drop one model now ({@code keep_alive:0}, no prompt = load/unload only). */
    private static boolean unload(String model) {
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("keep_alive", 0);
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            return Http.AI.send(r, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    /** Readout: each resident model, whose it is, its VRAM and how long until Ollama releases it on its own. */
    static String detail() {
        List<Loaded> res = resident();
        if (res.isEmpty()) return "none resident";
        StringBuilder sb = new StringBuilder();
        for (Loaded m : res) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(m.name()).append(" (").append(isOurs(m.name()) ? "mine" : "not mine")
              .append(isEmbed(m.name()) ? ", embeddings" : "").append(", ").append(m.vramMb()).append(" MB, keep_alive ")
              .append(m.expiresInMs() < 0 ? "expired/pending" : Lifecycle.human(m.expiresInMs()) + " left").append(')');
        }
        return sb.toString();
    }

    /** Register as a child of the "ollama" server row. Online policy: release OUR non-embedding models. */
    static void register() {
        Lifecycle.resource("ollama-models", Lifecycle.Kind.MODEL,
                "keep_alive offline fast 5m / heavy 30s, online 30s, vision 2m; ONLINE flip: my non-embedding models unloaded now")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return !resident().isEmpty(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() {
                for (Loaded m : resident()) if (isOurs(m.name())) return true;
                return false; } })
            .detail(OllamaModels::detail)
            .onCloudPrimary(new Runnable() { public void run() { releaseOurs(); } })
            .under("ollama")
            .register();
    }
}
