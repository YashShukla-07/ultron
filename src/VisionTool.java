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

    public VisionTool(FileAccess access) { this.access = access; }

    public String name() { return "image.look"; }
    public String description() { return "Look at an image and read/understand everything in it. Args: path, question (optional)."; }
    public List<String> argNames() { return List.of("path", "question"); }
    public Risk risk() { return Risk.SAFE; }

    private static final String DEFAULT_Q =
        "Look at this image carefully and describe EVERYTHING you can see. "
      + "Read ALL visible text word-for-word. Identify every window, app, button, menu, and UI element. "
      + "Describe the layout and what each part shows. Be thorough - miss nothing.";

    // Free OpenRouter vision fallbacks (used only if Gemini is down/rate-limited), strongest first.
    // All verified live against a probe image; nano-vl is kept last (it's the weakest / most prone
    // to inventing), and openrouter/free is a catch-all last resort.
    private static final List<String> OR_VISION = List.of(
        "google/gemma-4-31b-it:free",
        "google/gemma-4-26b-a4b-it:free",
        "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
        "dots-studio/dots-3-note-preview:free",
        "nvidia/nemotron-nano-12b-v2-vl:free",
        "openrouter/free");

    public ToolResult run(Map<String, Object> args) {
        Object pathObj = args.get("path");
        if (pathObj == null) return ToolResult.fail("missing arg: path");
        Object qObj = args.get("question");
        String question = (qObj == null || qObj.toString().isBlank()) ? DEFAULT_Q : qObj.toString();

        Path file;
        try {
            String raw = pathObj.toString().strip();
            if (raw.startsWith("~")) raw = System.getProperty("user.home") + raw.substring(1);
            file = access.resolve(raw);
        } catch (Exception e) {
            return ToolResult.fail("cannot access that path: " + e.getMessage());
        }
        if (file == null) return ToolResult.fail("path not allowed or invalid: " + pathObj);
        if (!Files.exists(file)) return ToolResult.fail("no such image: " + file);

        String b64;
        try {
            BufferedImage img = ImageIO.read(file.toFile());
            if (img == null) return ToolResult.fail("not a readable image file");
            int maxSide = 1400;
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

        // RACE Gemini + all the free OpenRouter vision models IN PARALLEL - the first valid answer
        // wins and we stop waiting on the rest. This cuts latency to the fastest responder instead
        // of trying slow/dead models one-by-one (which is what made screen reads take ~50s), and
        // makes any single model being down or rate-limited invisible.
        java.util.List<String> pool = new java.util.ArrayList<>();
        pool.add("gemini");
        pool.addAll(OR_VISION);

        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(pool.size());
        java.util.concurrent.CompletableFuture<String[]> winner = new java.util.concurrent.CompletableFuture<>();
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(pool.size());
        for (String m : pool) {
            ex.submit(() -> {
                String ans = m.equals("gemini") ? geminiVision(b64, question) : openrouterVision(m, dataUri, question);
                if (ans != null && !ans.isBlank()) winner.complete(new String[]{ shortName(m), ans });
                if (left.decrementAndGet() == 0) winner.complete(null);   // all done, none valid
            });
        }
        String[] res;
        try { res = winner.get(40, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception e) { res = null; }
        ex.shutdownNow();   // stop the losing calls

        if (res != null) return ToolResult.ok("(" + res[0] + ") " + res[1]);
        return ToolResult.fail("all vision models were unavailable (busy or rate-limited) - try again shortly");
    }

    private String shortName(String m) {
        if (m.contains("gemma-4-31b")) return "gemma-31b";
        if (m.contains("gemma")) return "gemma-26b";
        if (m.contains("omni")) return "omni";
        if (m.contains("nano-12b")) return "nano-vl";
        if (m.contains("dots")) return "dots";
        if (m.contains("openrouter/free")) return "auto";
        return m;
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
            return field(res.body(), "\"content\":\"");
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
            return field(res.body(), "\"text\":\"");
        } catch (Exception e) { return ""; }
    }

    private String field(String json, String key) {
        int i = json.indexOf(key);
        if (i < 0) return "";
        StringBuilder b = new StringBuilder();
        for (int j = i + key.length(); j < json.length(); j++) {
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