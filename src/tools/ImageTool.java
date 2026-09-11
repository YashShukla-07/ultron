import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class ImageTool implements Tool {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public String name() { return "image.generate"; }
    public String description() { return "Generate a NEW, AI-created/artificial image (art, a design, an imagined scene) from a text description, and save it. NOT for real photos: if the user wants a REAL or actual picture/photo of something that exists (a place, animal, person, event, 'real images of mars'), use photo.show instead - it finds and displays a genuine one. Args: prompt, optional quality (best/quick)."; }
    public List<String> argNames() { return List.of("prompt", "quality"); }
    public List<String> requiredArgs() { return List.of("prompt"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object p = args.get("prompt");
        if (p == null || p.toString().isBlank()) return ToolResult.fail("missing arg: prompt");
        String prompt = p.toString().strip();
        String quality = args.getOrDefault("quality", "").toString().toLowerCase();

        List<String> order;
        if (quality.contains("best") || quality.contains("high"))
            order = List.of("cloudflare", "pollinations", "huggingface");
        else if (quality.contains("quick") || quality.contains("fast"))
            order = List.of("pollinations", "cloudflare", "huggingface");
        else
            order = List.of("cloudflare", "huggingface", "pollinations");

        byte[] image = null;
        String used = "";
        for (String provider : order) {
            if (Abort.stopped()) return Abort.stoppedResult();
            image = switch (provider) {
                case "pollinations" -> pollinations(prompt);
                case "cloudflare"   -> cloudflare(prompt);
                case "huggingface"  -> huggingface(prompt);
                default -> null;
            };
            if (image != null && image.length > 1000) { used = provider; break; }
        }

        if (image == null || image.length <= 1000)
            return ToolResult.fail("all image providers failed or returned nothing");

        try {
            Path dir = Paths.get(System.getProperty("user.home"), "vyom-workspace", "images");
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Path out = dir.resolve("img-" + stamp + ".jpg");
            Files.write(out, image);
            return ToolResult.ok("image saved (" + used + "): " + out);

        } catch (Exception e) {
            return ToolResult.fail("could not save image: " + e.getMessage());
        }
    }

    private byte[] pollinations(String prompt) {
        try {
            String url = "https://image.pollinations.ai/prompt/"
                    + URLEncoder.encode(prompt, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url))
                    .timeout(Duration.ofSeconds(60)).GET().build();
            HttpResponse<byte[]> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofByteArray());
            return res.statusCode() == 200 ? res.body() : null;
        } catch (Exception e) { return null; }
    }

    private byte[] cloudflare(String prompt) {
        String key = Env.get("CF_API_KEY");
        String acct = Env.get("CF_ACCOUNT_ID");
        if (key == null || key.isBlank() || acct == null || acct.isBlank()) return null;
        try {
            String url = "https://api.cloudflare.com/client/v4/accounts/" + acct
                    + "/ai/run/@cf/black-forest-labs/flux-1-schnell";
            String body = "{\"prompt\":\"" + prompt.replace("\"","\\\"") + "\"}";
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url))
                    .timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<byte[]> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) return null;
            String s = new String(res.body(), StandardCharsets.UTF_8);
            int i = s.indexOf("\"image\":\"");
            if (i < 0) return null;
            int start = i + 9, end = s.indexOf('"', start);
            if (end < 0) return null;
            return java.util.Base64.getDecoder().decode(s.substring(start, end));
        } catch (Exception e) { return null; }
    }

    private byte[] huggingface(String prompt) {
        String key = Env.get("HF_API_KEY");
        if (key == null || key.isBlank()) return null;
        try {
            String url = "https://api-inference.huggingface.co/models/black-forest-labs/FLUX.1-schnell";
            String body = "{\"inputs\":\"" + prompt.replace("\"","\\\"") + "\"}";
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url))
                    .timeout(Duration.ofSeconds(90))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<byte[]> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofByteArray());
            return res.statusCode() == 200 ? res.body() : null;
        } catch (Exception e) { return null; }
    }
}