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
        String raw = pathObj.toString().strip();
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

        // Offline fallback: no cloud vision model was reachable (no key, offline, or all rate-limited).
        // On-device OCR still recovers any TEXT in the image, so image reading degrades instead of failing.
        if (Ocr.available()) {
            String text = Ocr.extract(file.toFile());
            if (text != null && !text.isBlank()) {
                remember(file, "text in image: " + text.strip());
                return ToolResult.ok("(offline OCR — no vision model reachable; text only) " + text.strip());
            }
        }
        return ToolResult.fail("all vision models were unavailable (busy or rate-limited) - try again shortly");
    }

    /**
     * EXECUTOR: carry out the actual vision API call for the model Netra directs (routed through
     * Kavach). Returns the answer, or "" on any failure. Netra owns which model and the ordering.
     */
    String callModel(String model, String b64, String dataUri, String question) {
        return "gemini".equals(model) ? geminiVision(b64, question) : openrouterVision(model, dataUri, question);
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

    private String geminiVision(String b64, String question) {
        String key = Env.get("GEMINI_API_KEY");
        if (key == null || key.isBlank()) return "";
        try {
            String body = "{\"contents\":[{\"parts\":["
                + "{\"text\":\"" + esc(question) + "\"},"
                + "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + b64 + "\"}}"
                + "]}]}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent?key=" + key))
                    .timeout(Duration.ofSeconds(35))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return field(res.body(), "text");
        } catch (Exception e) { return ""; }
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
