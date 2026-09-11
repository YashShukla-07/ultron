import java.net.URI;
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

/**
 * video.generate - create a short AI video from a text prompt, the sibling of image.generate and the
 * fill for the "no video generation" gap. Uses Replicate's text-to-video models (async: create a
 * prediction, poll until it finishes, then download the result). Requires REPLICATE_API_KEY in the
 * keys file; degrades honestly with a clear "set REPLICATE_API_KEY" message rather than a crash when
 * unconfigured. The model slug is overridable via REPLICATE_VIDEO_MODEL. WRITE (saves a file + calls
 * a paid API), so it is gated.
 */
public class VideoGenTool implements Tool {

    // A current text-to-video model on Replicate; override with REPLICATE_VIDEO_MODEL.
    private static final String DEFAULT_MODEL = "wan-video/wan-2.1-1.3b";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public String name() { return "video.generate"; }

    public String description() {
        return "Generate a short AI video clip from a text description and save it. Args: prompt (required). "
             + "Needs REPLICATE_API_KEY configured. Generation takes up to a couple of minutes.";
    }

    public List<String> argNames() { return List.of("prompt"); }
    public List<String> requiredArgs() { return List.of("prompt"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String prompt = Proc.str(args, "prompt");
        if (prompt == null) return ToolResult.fail("missing arg: prompt");

        String key = Env.get("REPLICATE_API_KEY");
        if (key == null || key.isBlank())
            return ToolResult.fail("video generation needs REPLICATE_API_KEY in ~/vyom-workspace/keys.env");
        String model = Env.get("REPLICATE_VIDEO_MODEL");
        if (model == null || model.isBlank()) model = DEFAULT_MODEL;

        try {
            String escaped = prompt.replace("\\", "\\\\").replace("\"", "\\\"");
            String body = "{\"input\":{\"prompt\":\"" + escaped + "\"}}";
            HttpRequest create = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.replicate.com/v1/models/" + model + "/predictions"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .header("Prefer", "wait")   // Replicate may block up to ~60s before returning
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = Kavach.I.callApi(http, create, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 400) return ToolResult.fail("replicate create failed: HTTP "
                    + res.statusCode() + " " + res.body());

            String json = res.body();
            String getUrl = extract(json, "\"get\":\"");          // prediction status URL
            String videoUrl = firstOutputUrl(json);

            // Poll until the prediction produces an output (or fails), up to ~3 minutes.
            long deadline = System.currentTimeMillis() + 180_000L;
            while (videoUrl == null && getUrl != null && System.currentTimeMillis() < deadline) {
                if (Abort.stopped()) return Abort.stoppedResult();
                String status = extract(json, "\"status\":\"");
                if ("failed".equals(status) || "canceled".equals(status))
                    return ToolResult.fail("generation " + status + ": " + extract(json, "\"error\":\""));
                Http.sleep(4000);
                HttpRequest poll = HttpRequest.newBuilder().uri(URI.create(getUrl))
                        .timeout(Duration.ofSeconds(30))
                        .header("Authorization", "Bearer " + key).GET().build();
                json = Kavach.I.callApi(http, poll, HttpResponse.BodyHandlers.ofString()).body();
                videoUrl = firstOutputUrl(json);
            }
            if (videoUrl == null) return ToolResult.fail("timed out waiting for the video");

            HttpRequest dl = HttpRequest.newBuilder().uri(URI.create(videoUrl))
                    .timeout(Duration.ofSeconds(120)).GET().build();
            byte[] data = Kavach.I.callApi(http, dl, HttpResponse.BodyHandlers.ofByteArray()).body();
            if (data == null || data.length < 1000) return ToolResult.fail("downloaded video was empty");

            Path dir = Paths.get(System.getProperty("user.home"), "vyom-workspace", "videos");
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Path out = dir.resolve("vid-" + stamp + ".mp4");
            Files.write(out, data);
            return ToolResult.ok("video saved: " + out);
        } catch (Exception e) {
            return ToolResult.fail("video generation error: " + e.getMessage());
        }
    }

    /** Replicate returns output as a string URL or an array of URLs; grab the first .mp4/.webm-ish URL. */
    private static String firstOutputUrl(String json) {
        int i = json.indexOf("\"output\":");
        if (i < 0) return null;
        int http = json.indexOf("http", i);
        if (http < 0) return null;
        int end = json.indexOf('"', http);
        if (end < 0) return null;
        String url = json.substring(http, end);
        return url.startsWith("http") ? url : null;
    }

    private static String extract(String json, String marker) {
        int i = json.indexOf(marker);
        if (i < 0) return "";
        int start = i + marker.length(), end = json.indexOf('"', start);
        return end < 0 ? "" : json.substring(start, end);
    }
}
