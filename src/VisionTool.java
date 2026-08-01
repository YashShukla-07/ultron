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
    public String description() { return "Look at an image file and answer a question about it. Args: path, question."; }
    public List<String> argNames() { return List.of("path", "question"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object pathObj = args.get("path");
        if (pathObj == null) return ToolResult.fail("missing arg: path");
        String question = String.valueOf(args.getOrDefault("question", "Describe this image in detail."));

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

        // read + resize down to a small JPEG so big screenshots don't fail
        String b64;
        try {
            BufferedImage img = ImageIO.read(file.toFile());
            if (img == null) return ToolResult.fail("not a readable image file");
            int maxSide = 1024;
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

        String answer = viaOpenRouter(b64, question);
        if (answer.isBlank()) answer = viaGemini(b64, question);
        if (answer.isBlank()) return ToolResult.fail("no vision model could read the image");
        return ToolResult.ok(answer);
    }

    private String viaOpenRouter(String b64, String question) {
        String key = System.getenv("OPENROUTER_API_KEY");
        if (key == null || key.isBlank()) return "";
        try {
            String body = "{\"model\":\"nvidia/nemotron-nano-12b-v2-vl:free\","
                + "\"messages\":[{\"role\":\"user\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"" + esc(question) + "\"},"
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/jpeg;base64," + b64 + "\"}}"
                + "]}]}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://openrouter.ai/api/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(90))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return field(res.body(), "\"content\":\"");
        } catch (Exception e) { return ""; }
    }

    private String viaGemini(String b64, String question) {
        String key = System.getenv("GEMINI_API_KEY");
        if (key == null || key.isBlank()) return "";
        try {
            String body = "{\"contents\":[{\"parts\":["
                + "{\"text\":\"" + esc(question) + "\"},"
                + "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + b64 + "\"}}"
                + "]}]}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent?key=" + key))
                    .timeout(Duration.ofSeconds(90))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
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