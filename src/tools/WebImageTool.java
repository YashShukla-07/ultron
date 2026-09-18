import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public class WebImageTool implements Tool {

    private final HttpClient http = Http.CLIENT;

    public String name() { return "web.image"; }
    public String description() { return "Searches the web for a real photo (e.g. from Wikipedia/Wikimedia) and downloads it to the workspace. Returns the local path for use with image.look."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");

        try {
            String enc = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
            String url = "https://en.wikipedia.org/w/api.php?action=query&prop=pageimages&format=json&piprop=original&generator=search&gsrsearch=" + enc + "&gsrlimit=5";

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", Http.nextUa())
                    .GET().build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return ToolResult.fail("search failed: " + res.statusCode());

            String json = res.body();
            // simple parse for "original":{"source":"URL"}
            String target = "\"original\":{\"source\":\"";
            int idx = json.indexOf(target);
            if (idx < 0) return ToolResult.fail("no image found for: " + query);

            int start = idx + target.length();
            int end = json.indexOf("\"", start);
            String imgUrl = json.substring(start, end);

            // Download the image
            HttpRequest imgReq = HttpRequest.newBuilder()
                    .uri(URI.create(imgUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", Http.nextUa())
                    .GET().build();

            HttpResponse<byte[]> imgRes = http.send(imgReq, HttpResponse.BodyHandlers.ofByteArray());
            if (imgRes.statusCode() != 200) return ToolResult.fail("download failed: " + imgRes.statusCode());

            Path dir = Paths.get(AppDirs.workspace(), "downloads");
            Files.createDirectories(dir);
            String ext = imgUrl.toLowerCase().endsWith(".png") ? ".png" : ".jpg";
            Path out = dir.resolve("search-" + System.currentTimeMillis() + ext);
            Files.write(out, imgRes.body());

            return ToolResult.ok("image downloaded from web: " + out.toAbsolutePath().toString());
        } catch (Exception e) {
            return ToolResult.fail("error fetching image: " + e.getMessage());
        }
    }
}
