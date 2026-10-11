import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

public class VisionTool implements Tool {

    private final FileAccess access;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    // Netra OWNS vision (model pool, health/fallback, status); VisionTool only executes what it
    // directs. Injected by VyomCore; if absent (standalone/test), a default is lazily created so
    // vision never breaks (safe default).
    private Netra netra;
    public void setNetra(Netra n) { this.netra = n; }
    private Netra netra() { if (netra == null) netra = new Netra(this, null); return netra; }

    // Multimodal memory: remember every image Vyom looks at (file + its understanding) so it can be recalled
    // later by meaning. Injected by VyomCore; null in standalone/test, where capture is simply skipped.
    private MediaMemory media;
    public void setMediaMemory(MediaMemory m) { this.media = m; }

    public VisionTool(FileAccess access) { this.access = access; }

    /**
     * Download an image URL to a temp file so analysis works on a bare URL, not only a local path (B1).
     * Routed through Kavach.browse — the SSRF-guarded, size-capped arbitrary-URL fetch that photo.show /
     * web.image already use for web images (NOT callApi, which is for allowlisted API endpoints only).
     * Returns null on any failure (bad status, empty body, blocked/network error) so the caller degrades honestly.
     */
    private Path fetchToTemp(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", Http.nextUa())
                    .header("Accept", "image/*")
                    .GET().build();
            // Http.CLIENT is the shared, redirect-FOLLOWING browse client (photo.show / web.image use it) — an
            // image URL often 302s to a CDN, which VisionTool's own API client (redirects NEVER) would drop.
            HttpResponse<byte[]> res = Kavach.I.browse(Http.CLIENT, req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) return null;
            byte[] body = res.body();
            if (body == null || body.length == 0) return null;
            Path tmp = Files.createTempFile("vyom-vision-", ".img");
            Files.write(tmp, body);
            tmp.toFile().deleteOnExit();
            return tmp;
        } catch (Exception e) { return null; }
    }

    /** Fold this image into multimodal memory (best-effort; never affects the vision result). */
    private void remember(Path file, String understanding) {
        if (media == null || file == null) return;
        try { media.remember("image", file.toString(), understanding, null); }
        catch (Exception ignored) {}
    }

    public String name() { return "image.look"; }
    public String description() { return "Look at an image and read/understand everything in it. Args: path, question (optional)."; }
    public List<String> argNames() { return List.of("path", "question"); }
    public Risk risk() { return Risk.SAFE; }

    private static final String DEFAULT_Q =
        "Look at this image carefully and describe EVERYTHING you can see. "
      + "Read ALL visible text word-for-word. Identify every window, app, button, menu, and UI element. "
      + "Describe the layout and what each part shows. Be thorough - miss nothing.";

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object pathObj = args.get("path");
        // Honest ask (never a fabricated answer): an analysis intent reached here with no image to look at.
        if (pathObj == null || pathObj.toString().isBlank())
            return ToolResult.ok("I don't see an image to analyse — attach one with the + button, "
                + "or give me a file path or an image URL and I'll read it.");
        Object qObj = args.get("question");
        String question = (qObj == null || qObj.toString().isBlank()) ? DEFAULT_Q : qObj.toString();

        Path file;
        String raw = capturedPath(pathObj.toString().strip());
        if (raw.matches("(?i)^https?://.*")) {
            // An image URL: fetch it (through Kavach) to a temp file, then read it like any local image.
            file = fetchToTemp(raw);
            if (file == null) return ToolResult.fail("couldn't download that image URL: " + raw);
        } else {
            try {
                if (raw.startsWith("~")) raw = System.getProperty("user.home") + raw.substring(1);
                file = access.resolve(raw);
            } catch (Exception e) {
                return ToolResult.fail("cannot access that path: " + e.getMessage());
            }
            if (file == null) return ToolResult.fail("path not allowed or invalid: " + pathObj);
            if (!Files.exists(file)) return ToolResult.fail("no such image: " + file);
        }

        String b64;
        try {
            BufferedImage img = ImageIO.read(file.toFile());
            if (img == null) return ToolResult.fail("not a readable image file");
            int maxSide = 4096;
            int w = img.getWidth(), h = img.getHeight();
            double scale = Math.min(1.0, (double) maxSide / Math.max(w, h));
            int nw = Math.max(1, (int) (w * scale));
            int nh = Math.max(1, (int) (h * scale));
            BufferedImage small = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = small.createGraphics();
            g.drawImage(img.getScaledInstance(nw, nh, Image.SCALE_SMOOTH), 0, 0, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(small, "jpg", out);
            b64 = Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            return ToolResult.fail("could not process image: " + e.getMessage());
        }

        String dataUri = "data:image/jpeg;base64," + b64;

        // Hand off to Netra: it OWNS the model pool, health-aware selection, fallback and status.
        // VisionTool has prepared the image; Netra decides which model(s) and directs the calls.
        Netra.Result r = netra().see(b64, dataUri, question);
        if (r != null) {
            remember(file, r.answer());   // multimodal memory: keep the file + what it showed
            return ToolResult.ok("(" + r.tag() + ") " + r.answer());
        }

        // Last resort: no vision model (cloud or local) gave a real description. On-device OCR still recovers any
        // TEXT in the image, so image reading degrades instead of failing — and never invents what it can't see.
        if (Ocr.available()) {
            String text = Ocr.extract(file.toFile());
            if (text != null && !text.isBlank()) {
                remember(file, "text in image: " + text.strip());
                return ToolResult.ok("(offline OCR — no vision model reachable; text only) " + text.strip());
            }
        }
        return ToolResult.fail("I couldn't read that image — every vision model (cloud and local) was unavailable "
            + "or gave no real description, so I won't guess at it. Try again shortly.");
    }

    /**
     * B3 chaining: a path chained from an earlier capture step arrives as that step's whole output (web.shot:
     * "Screenshot of &lt;url&gt;\nsaved: &lt;path&gt;" or "...\nVYOM_VIEW &lt;path&gt;"). Pull the file path out of
     * it; any ordinary single-line path/URL is returned unchanged. Pure + static.
     */
    static String capturedPath(String raw) {
        if (raw == null || raw.indexOf('\n') < 0) return raw;
        for (String line : raw.split("\\R")) {
            String l = line.strip();
            if (l.startsWith("saved: ")) return l.substring(7).strip();
            if (l.startsWith("VYOM_VIEW ")) return l.substring(10).strip();
        }
        return raw;
    }

    /**
     * EXECUTOR: carry out the actual vision API call for the model Netra directs (routed through
     * Kavach). Returns the answer, or "" on any failure. Netra owns which model and the ordering.
     */
    String callModel(String model, String b64, String dataUri, String question) {
        if ("gemini".equals(model)) return geminiVision(b64, question);
        if (Netra.LOCAL.equals(model)) return localVision(b64, question);
        CloudModel keyed = Netra.keyed(model);
        if (keyed != null) {   // B2: keyed cloud VLM fallback (NVIDIA / Mistral Pixtral / Cloudflare)
            // NVIDIA NIM rejects inline images over ~180 KB of base64; the others take a 1568-px frame comfortably.
            int cap = keyed.host().contains("nvidia") ? 175_000 : 3_000_000;
            String fitted = fit(b64, FALLBACK_SIDE, cap);
            return fitted == null ? "" : keyed.see(question, "data:image/jpeg;base64," + fitted);
        }
        return openrouterVision(model, dataUri, question);
    }

    // ---- B2: the LOCAL offline eye — an Ollama vision model (Netra.localModel(), default qwen3-vl:4b). Localhost,
    //      so NOT through Kavach (like every local/offline path). Only called when Netra's rules allow it. ----
    private static final int FALLBACK_SIDE = 1568;   // fallback/local frame: plenty for text + layout, far fewer tokens
    private static final int LOCAL_SIDE = 1024;   // image prefill dominates a local look: keep the frame lean
    private volatile long localCheckedAt;
    private volatile boolean localPresent;

    /** is the local VLM pulled on the Ollama server? Cached 30 s; any error = not ready (Netra then skips it). */
    boolean localVisionReady(String model) {
        long now = System.currentTimeMillis();
        if (now - localCheckedAt < 30_000) return localPresent;
        boolean ok;
        try {
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/tags"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            String want = model.contains(":") ? model : model + ":latest";
            ok = res.statusCode() == 200 && res.body().contains("\"" + want + "\"");
        } catch (Exception e) { ok = false; }
        localPresent = ok; localCheckedAt = now;
        return ok;
    }

    private String localVision(String b64, String question) {
        String fitted = fit(b64, LOCAL_SIDE, Integer.MAX_VALUE);
        if (fitted == null) return "";
        try {
            // keep_alive bounds how long the ~3-4 GB VLM stays resident after a look (VYOM_VISION_LOCAL_KEEPALIVE).
            String ka = Env.get("VYOM_VISION_LOCAL_KEEPALIVE");
            // think:false asks the VLM to skip its scratchpad — but B4 found Ollama 0.32.5 does NOT honour it for
            // qwen3-vl: the model still emits ~800 tokens into a SEPARATE "thinking" field (not in "content", so
            // stripThink can't help), which with a 768 cap starved the visible answer (done_reason=length, the read
            // truncated mid-sentence after ~95 chars). The budget must cover the hidden reasoning AND the real
            // description, so num_predict is raised to 2048 (B4-measured: done_reason=stop, the full read completes).
            // Overridable with VYOM_VISION_LOCAL_NUMPREDICT; offline is the correctness guarantee, not the fast path.
            long np = Env.l("VYOM_VISION_LOCAL_NUMPREDICT", 2048);
            OllamaModels.noteOurs(Netra.localModel());   // ours -> Lifecycle releases it on an offline→online flip
            String body = "{\"model\":\"" + esc(Netra.localModel()) + "\",\"stream\":false,\"think\":false,"
                + "\"keep_alive\":\"" + esc(ka == null || ka.isBlank() ? "2m" : ka.strip()) + "\","
                + "\"options\":{\"temperature\":0,\"num_ctx\":8192,\"num_predict\":" + np + "},"
                + "\"messages\":[{\"role\":\"user\",\"content\":\"" + esc(question) + "\","
                + "\"images\":[\"" + fitted + "\"]}]}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/chat"))
                    .timeout(Duration.ofSeconds(180))   // cold load + image prefill on a laptop GPU; Netra's race caps the total
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return CloudModel.stripThink(field(res.body(), "content"));
        } catch (Exception e) { return ""; }
    }

    /** Re-encode a JPEG (base64) to at most maxSide px and maxB64 chars; null if it can't be made to fit. */
    static String fit(String b64, int maxSide, int maxB64) {
        try {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(b64)));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (Math.max(w, h) <= maxSide && b64.length() <= maxB64) return b64;   // already fits: send as-is
            int side = Math.min(maxSide, Math.max(w, h));
            for (int i = 0; i < 6; i++, side = side * 3 / 4) {
                double scale = Math.min(1.0, (double) side / Math.max(w, h));
                int nw = Math.max(1, (int) (w * scale)), nh = Math.max(1, (int) (h * scale));
                BufferedImage small = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = small.createGraphics();
                g.drawImage(img.getScaledInstance(nw, nh, Image.SCALE_SMOOTH), 0, 0, null);
                g.dispose();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(small, "jpg", out);
                String enc = Base64.getEncoder().encodeToString(out.toByteArray());
                if (enc.length() <= maxB64) return enc;
            }
            return null;
        } catch (Exception e) { return null; }
    }

    private String openrouterVision(String model, String dataUri, String question) {
        String key = Env.get("OPENROUTER_API_KEY");
        if (key == null || key.isBlank()) return "";
        try {
            String body = "{\"model\":\"" + model + "\","
                + "\"messages\":[{\"role\":\"user\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"" + esc(question) + "\"},"
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + dataUri + "\"}}"
                + "]}]}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://openrouter.ai/api/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(35))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return field(res.body(), "content");
        } catch (Exception e) { return ""; }
    }

    // B2: the Gemini eye walks the vision models on the SAME key, best first. The free tier caps each model separately
    // (live: 20 generate requests/DAY per model), so when gemini-3.6-flash is out of quota (429) the next model still
    // has its own — Gemini stays the preferred eye for longer, and a 429'd model sits out Google's own retryDelay
    // (capped) instead of costing a wasted call on every look. VYOM_VISION_GEMINI_MODELS overrides the list.
    private static final long GEMINI_COOL_CAP_MS = 3_600_000;   // re-test at least hourly, whatever retryDelay says
    private final java.util.Map<String, Long> geminiCool = new java.util.concurrent.ConcurrentHashMap<>();

    static List<String> geminiModels() {
        String v = Env.get("VYOM_VISION_GEMINI_MODELS");
        if (v == null || v.isBlank()) return List.of("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite");
        List<String> out = new java.util.ArrayList<>();
        for (String m : v.split(",")) if (!m.isBlank()) out.add(m.strip());
        return out;
    }

    /** Google's RetryInfo ("retryDelay": "42853s") in ms, capped; 60 s when absent. */
    static long geminiRetryMs(String body) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"retryDelay\"\\s*:\\s*\"([0-9.]+)s\"")
            .matcher(body == null ? "" : body);
        long ms = 60_000;
        if (m.find()) try { ms = (long) (Double.parseDouble(m.group(1)) * 1000); } catch (NumberFormatException ignored) {}
        return Math.max(1_000, Math.min(GEMINI_COOL_CAP_MS, ms));
    }

    private String geminiVision(String b64, String question) {
        String key = Env.get("GEMINI_API_KEY");
        if (key == null || key.isBlank()) return "";
        for (String model : geminiModels()) {
            Long until = geminiCool.get(model);
            if (until != null && System.currentTimeMillis() < until) continue;   // out of quota: no wasted call
            try {
                String body = "{\"contents\":[{\"parts\":["
                    + "{\"text\":\"" + esc(question) + "\"},"
                    + "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + b64 + "\"}}"
                    + "]}]}";
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key))
                        .timeout(Duration.ofSeconds(35))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) return field(res.body(), "text");
                if (res.statusCode() == 429) {                       // this model's quota is spent: try the next one
                    long ms = geminiRetryMs(res.body());
                    geminiCool.put(model, System.currentTimeMillis() + ms);
                    System.out.println("  [gemini] vision " + model + " HTTP 429 - resting " + (ms / 1000) + "s, trying the next Gemini model");
                    continue;
                }
                System.out.println("  [gemini] vision " + model + " HTTP " + res.statusCode());   // surface, don't swallow
                return "";
            } catch (Exception e) { return ""; }
        }
        return "";
    }

    /**
     * Extract a JSON string value by field name, tolerant of whitespace after the colon. Google's
     * Gemini REST API returns PRETTY-PRINTED JSON ("text": "...") - the old parser searched for the
     * compact "text":" and so never found Gemini's answer, silently dropping every Gemini vision
     * result (which then looked like a failure and marked the model degraded). OpenRouter returns
     * compact JSON; this handles both.
     */
    private String field(String json, String fieldName) {
        java.util.regex.Matcher mm = java.util.regex.Pattern
            .compile("\"" + java.util.regex.Pattern.quote(fieldName) + "\"\\s*:\\s*\"")
            .matcher(json);
        if (!mm.find()) return "";
        StringBuilder b = new StringBuilder();
        for (int j = mm.end(); j < json.length(); j++) {
            char c = json.charAt(j);
            if (c == '\\') {
                char n = json.charAt(++j);
                if (n == 'n') b.append('\n'); else if (n == 't') b.append('\t');
                else if (n == '"') b.append('"'); else if (n == '\\') b.append('\\');
                else if (n == 'u') { try { b.append((char) Integer.parseInt(json.substring(j+1, j+5), 16)); j += 4; } catch (Exception e) {} }
                else b.append(n);
            } else if (c == '"') break;
            else b.append(c);
        }
        return b.toString();
    }

    private String esc(String s) {
        return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","").replace("\t","\\t");
    }
}
