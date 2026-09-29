import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * colibrì local engine client — Vyom's PREFERRED OFFLINE brain.
 *
 * colibrì (external/colibri, a single-file C engine) runs a large Mixture-of-Experts model — here
 * Qwen3.6-35B-A3B — on this 16 GB Mac by streaming its routed experts from disk instead of holding
 * them all in RAM, and exposes an OpenAI-compatible HTTP API through `coli serve`. That makes it a
 * bigger local model than any Ollama tier that fits in 16 GB (the offline roster tops out at the 14B),
 * so on the local path — offline, or with the Brain pinned LOCAL — Vyom prefers colibrì for anything
 * past trivial chit-chat, and only falls back to the Ollama tiers when the colibrì server is down or
 * returns nothing.
 *
 * Zero cost when it isn't running: {@link #up()} fails fast (localhost refuses instantly) and is cached,
 * so the hot path never pays for a probe. Every call returns "" on any failure, so the caller falls
 * straight through to Ollama — colibrì can never break an answer, only strengthen it when present.
 *
 * Config (all optional):
 *   VYOM_COLIBRI_URL    base URL of `coli serve`  (default http://127.0.0.1:8000)
 *   VYOM_COLIBRI_MODEL  model id to request       (default: discovered from GET /v1/models)
 *   COLI_API_KEY        bearer key                (default: none — colibrì needs none on localhost)
 */
public class Colibri {

    private final HttpClient http = Http.AI;   // shared AI-path client (see core/Http.AI)
    private final String base;      // no trailing slash
    private final String key;       // "" = unauthenticated (localhost default)
    private final boolean heavy;    // true = the disk-streaming HEAVY instance (own last-use signal / warmer)
    private volatile String modelId; // env override, else discovered from /v1/models, else "default"
    private final String system;    // Vyom persona sent as the system message (voice parity with the Ollama tier)

    /** The fast tier's persona. The Ollama fast model bakes this into its Modelfile SYSTEM
     *  (models/train/fuse_and_gguf.sh), so it speaks in Vyom's voice even for a bare "hii". An MLX/OpenAI-compatible
     *  server on :8000 has NO baked-in system prompt, so without this it answers as raw Qwen ("How can I assist you
     *  today?"). Sending the same system prompt gives :8000 voice parity. Keep this in sync with the Modelfile.
     *  Override with VYOM_COLIBRI_SYSTEM (set it empty to disable). */
    private static final String DEFAULT_SYSTEM =
        "You are Vyom, Yash's personal AI agent on his Mac. Concise, warm, honest; call him sir/boss naturally. "
        + "Treat a short message as a follow-up to the conversation. For an action reply ONLY with tool steps "
        + "(toolname | key=value, one per line, ${n} references step n); for a question answer directly.";

    private volatile boolean lastUp = false;
    private volatile long    lastUpAt = 0;
    private static final long UP_TTL_MS = 5_000;   // cache up/down so the local hot path never re-probes

    // ---- keep-warm: kill the cold-start (~13 s to reload a 4B on Rapid-MLX) WITHOUT pinning the model's RAM
    //      when the local engine isn't being used. lastUseAt is STATIC so the warmer daemon and the answer
    //      path share one signal even though they hold different Colibri instances. Only a REAL ask()/askStream()
    //      bumps it (warm() must not), so when the cloud is answering everything the timer goes stale and the
    //      warmer stops pinging -> Rapid-MLX releases its ~2.4 GB on its own idle. Env-tunable.
    private static volatile long lastUseAt = 0;        // fast/general local-engine activity (either instance)
    private static volatile long lastHeavyUseAt = 0;   // HEAVY-streamer activity ONLY (bumped by the heavy instance)
    private static volatile boolean warming = false;
    private static volatile boolean warmingHeavy = false;
    private static long warmIntervalMs() { return envMs("VYOM_COLIBRI_WARM_MS", 180_000);  } // ping this often while active
    private static long idleWindowMs()   { return envMs("VYOM_COLIBRI_IDLE_MS", 600_000);  } // stop warming after this idle
    private static long envMs(String k, long def) {
        String v = Env.get(k); if (v == null || v.isBlank()) return def;
        try { return Long.parseLong(v.trim()); } catch (Exception e) { return def; }
    }
    /** ms since the local engine was last really used (via ask/askStream); huge until the first use. */
    public static long msSinceUse() { return System.currentTimeMillis() - lastUseAt; }
    /** ms since the HEAVY streamer was last really used; huge until its first use. Lets the heavy warmer stay
     *  cold until a real COMPLEX/CODE ask hits it, so enabling the flag never pins ~4 GB just for being launched. */
    public static long msSinceHeavyUse() { return System.currentTimeMillis() - lastHeavyUseAt; }
    private void markUsed() {
        long now = System.currentTimeMillis();
        lastUseAt = now;
        if (heavy) lastHeavyUseAt = now;
    }

    /** A tiny fire-and-forget generation (1 token) that keeps the model resident in the engine. Deliberately
     *  does NOT markUsed() - only real answers count as activity - so warming can never perpetuate itself. */
    public void warm() {
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            putModel(body, model());
            body.addProperty("stream", false);
            body.addProperty("max_tokens", 1);
            com.google.gson.JsonArray msgs = new com.google.gson.JsonArray();
            com.google.gson.JsonObject m = new com.google.gson.JsonObject();
            m.addProperty("role", "user"); m.addProperty("content", "hi");
            msgs.add(m); body.add("messages", msgs);
            HttpRequest req = post("/v1/chat/completions")
                    .timeout(Duration.ofSeconds(45))   // a cold reload of the model can take tens of seconds
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();
            http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {}   // best-effort: a failed warm just means the next real ask pays the reload
    }

    /**
     * Start the keep-warm daemon (call ONCE, from the GUI process only - NOT the background learner, which must
     * not pin the fast engine's RAM). It warms the engine at launch so the first local answer isn't cold, then
     * re-warms every {@link #warmIntervalMs()} ONLY while the local engine has been used within
     * {@link #idleWindowMs()}. When the cloud is doing the answering (local idle), it stops pinging and lets
     * Rapid-MLX release its ~2.4 GB - warm while you're using it, freed when you're not.
     */
    public static void startKeepWarm() {
        if (warming) return; warming = true;
        Thread t = new Thread(() -> {
            Colibri c = new Colibri();
            try { Thread.sleep(4000); } catch (InterruptedException e) { return; }   // let startup settle
            lastUseAt = System.currentTimeMillis();        // treat launch as fresh activity for the first window
            if (c.up()) c.warm();                          // pre-warm so the first local answer is instant
            while (true) {
                try { Thread.sleep(warmIntervalMs()); } catch (InterruptedException e) { return; }
                if (c.up() && msSinceUse() < idleWindowMs()) c.warm();
            }
        }, "vyom-colibri-warmer");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Keep-warm daemon for the HEAVY disk-streamer (call ONCE, from the GUI process, alongside {@link #startKeepWarm}).
     * No-op unless disk-streaming is enabled ({@link Ai#streamHeavy()}), so a box with the flag OFF pays nothing.
     *
     * Unlike the fast warmer it does NOT treat launch as activity: the heavy tier is used rarely, so it stays cold
     * until a REAL COMPLEX/CODE ask bumps {@link #msSinceHeavyUse()}. Then it re-warms every {@link #warmIntervalMs()}
     * for as long as heavy asks keep coming within {@link #idleWindowMs()}, and stops once they stop — so the ~4 GB
     * of stream buffers stay resident only while you're actually asking hard questions, then release on idle.
     * First-token stays ~1-3 s warm instead of ~5-15 s cold, without pinning the 35B when it isn't being used.
     */
    public static void startKeepWarmHeavy(String heavyUrl) {
        if (!Ai.streamHeavy()) return;                 // flag OFF -> never warm the heavy streamer
        if (warmingHeavy) return; warmingHeavy = true;
        Thread t = new Thread(() -> {
            Colibri c = new Colibri(heavyUrl, true);
            while (true) {
                try { Thread.sleep(warmIntervalMs()); } catch (InterruptedException e) { return; }
                if (c.up() && msSinceHeavyUse() < idleWindowMs()) c.warm();
            }
        }, "vyom-colibri-heavy-warmer");
        t.setDaemon(true);
        t.start();
    }

    public Colibri() { this(Env.get("VYOM_COLIBRI_URL"), false); }

    /** test seam: explicit base URL so a unit test can point at a stub without touching the env. */
    Colibri(String url) { this(url, false); }

    /** @param heavy true for the disk-streaming HEAVY instance — it bumps its own last-use signal and is kept
     *  warm by {@link #startKeepWarmHeavy} rather than the fast warmer. */
    Colibri(String url, boolean heavy) {
        String u = (url == null || url.isBlank()) ? "http://127.0.0.1:8000" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        this.base = u;
        this.heavy = heavy;
        String k = Env.get("COLI_API_KEY"); this.key = (k == null) ? "" : k.trim();
        String m = Env.get("VYOM_COLIBRI_MODEL"); this.modelId = (m == null || m.isBlank()) ? null : m.trim();
        String s = Env.get("VYOM_COLIBRI_SYSTEM");   // unset -> default persona; set-but-empty -> no system message
        this.system = (s == null) ? DEFAULT_SYSTEM : s.trim();
    }

    public String base() { return base; }

    /** Is the local engine reachable right now? Cached {@value #UP_TTL_MS}ms so the hot path never pays for
     *  a probe. A closed localhost port refuses instantly, so a "down" answer is cheap. Tries GET /health
     *  first (colibrì's own readiness), then falls back to GET /v1/models — so ANY OpenAI-compatible local
     *  server (e.g. an MLX server like Rapid-MLX) that has no /health still reads as up instead of silently
     *  looking down. */
    public boolean up() {
        long now = System.currentTimeMillis();
        if (now - lastUpAt < UP_TTL_MS) return lastUp;
        boolean ok = probe("/health") || probe("/v1/models");
        lastUp = ok; lastUpAt = now;
        return ok;
    }

    /** A single GET probe: true iff the endpoint answers 200. Never throws. */
    private boolean probe(String path) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(base + path))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    /** The model id to request, or {@code null} to OMIT the field so the server uses its own loaded default.
     *  Env override (VYOM_COLIBRI_MODEL) wins. Else GET /v1/models: exactly ONE model -> use it (cached); SEVERAL
     *  -> we can't tell which is loaded (an mlx_lm server enumerates the whole HF cache), so we return null and let
     *  the server answer with its launched --model instead of guessing the wrong id (which errors/stalls and forces
     *  a needless fallback to a cold Ollama). No models / unreachable -> "default". */
    private String model() {
        if (modelId != null) return modelId;
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(base + "/v1/models"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject();
                com.google.gson.JsonArray data = o.getAsJsonArray("data");
                if (data != null && data.size() == 1) {
                    String id = data.get(0).getAsJsonObject().get("id").getAsString();
                    if (id != null && !id.isBlank()) { modelId = id; return id; }
                }
                if (data != null && data.size() > 1) return null;   // ambiguous -> omit, server uses its default
            }
        } catch (Exception ignored) {}
        return "default";
    }

    /** Add the model field only when we have one to send (null = let the server use its loaded default). */
    private static void putModel(com.google.gson.JsonObject body, String id) {
        if (id != null) body.addProperty("model", id);
    }

    private String bodyJson(String prompt, boolean stream) {
        com.google.gson.JsonObject body = new com.google.gson.JsonObject();
        putModel(body, model());
        body.addProperty("stream", stream);
        body.addProperty("temperature", 0);
        com.google.gson.JsonArray msgs = new com.google.gson.JsonArray();
        if (system != null && !system.isBlank()) {   // voice parity: same persona the Ollama Modelfile bakes in
            com.google.gson.JsonObject sys = new com.google.gson.JsonObject();
            sys.addProperty("role", "system");
            sys.addProperty("content", system);
            msgs.add(sys);
        }
        com.google.gson.JsonObject m = new com.google.gson.JsonObject();
        m.addProperty("role", "user");
        m.addProperty("content", prompt == null ? "" : prompt);
        msgs.add(m);
        body.add("messages", msgs);
        return new com.google.gson.Gson().toJson(body);
    }

    private HttpRequest.Builder post(String path) {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create(base + path))
                .header("Content-Type", "application/json");
        if (!key.isEmpty()) b.header("Authorization", "Bearer " + key);
        return b;
    }

    /** Blocking chat completion. Returns "" on any failure so the caller falls back to Ollama. */
    public String ask(String prompt) {
        markUsed();
        try {
            HttpRequest req = post("/v1/chat/completions")
                    .timeout(Duration.ofMinutes(5))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson(prompt, false)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) { Fault.note("colibri", new RuntimeException("HTTP " + res.statusCode())); return ""; }
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject();
            com.google.gson.JsonArray choices = o.getAsJsonArray("choices");
            if (choices == null || choices.size() == 0) return "";
            com.google.gson.JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null || !msg.has("content") || msg.get("content").isJsonNull()) return "";
            return stripThink(msg.get("content").getAsString());
        } catch (Exception e) { Fault.note("colibri", e); return ""; }
    }

    /** Streaming chat completion (SSE). Feeds accumulated text to {@code onToken}; returns the full answer.
     *  Any failure — before or partway through the stream — falls back to the blocking {@link #ask}. */
    public String askStream(String prompt, java.util.function.Consumer<String> onToken) {
        if (onToken == null) return ask(prompt);
        markUsed();
        try {
            HttpRequest req = post("/v1/chat/completions")
                    .timeout(Duration.ofMinutes(5))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson(prompt, true)))
                    .build();
            HttpResponse<java.io.InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) return ask(prompt);
            StringBuilder acc = new StringBuilder();
            long gen = SpeakStream.epoch();   // same liveness gate the Ollama stream uses: stop if the turn is superseded
            try (java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(res.body(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null && SpeakStream.live(gen)) {
                    if (Abort.stopped()) break;
                    if (!line.startsWith("data:")) continue;          // SSE frame: "data: {json}" or "data: [DONE]"
                    String data = line.substring(5).trim();
                    if (data.isEmpty()) continue;
                    if (data.equals("[DONE]")) break;
                    try {
                        com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(data).getAsJsonObject();
                        com.google.gson.JsonArray choices = o.getAsJsonArray("choices");
                        if (choices == null || choices.size() == 0) continue;
                        com.google.gson.JsonObject delta = choices.get(0).getAsJsonObject().getAsJsonObject("delta");
                        if (delta != null && delta.has("content") && !delta.get("content").isJsonNull()) {
                            String piece = delta.get("content").getAsString();
                            if (!piece.isEmpty()) { acc.append(piece); try { onToken.accept(stripThink(acc.toString())); } catch (Exception ignored) {} }
                        }
                    } catch (Exception ignored) {}   // a malformed frame never aborts the stream
                }
            }
            return acc.length() == 0 ? ask(prompt) : stripThink(acc.toString());
        } catch (Exception e) { return ask(prompt); }
    }

    /** Strip a leading {@code <think>…</think>} reasoning block (Qwen3-class models emit one). */
    static String stripThink(String s) {
        if (s == null) return "";
        int open = s.indexOf("<think>");
        if (open < 0) return s;
        int close = s.indexOf("</think>", open);
        if (close < 0) return s.substring(0, open);
        return (s.substring(0, open) + s.substring(close + 8)).stripLeading();
    }
}
