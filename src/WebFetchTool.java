import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public class WebFetchTool implements Tool {

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String name() { return "web.fetch"; }
    public String description() { return "Fetch a web page by URL and return its text content."; }
    public List<String> argNames() { return List.of("url"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object urlObj = args.get("url");
        if (urlObj == null) return ToolResult.fail("missing arg: url");
        String url = urlObj.toString().strip();
        if (!url.startsWith("http")) url = "https://" + url;

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200)
                return ToolResult.fail("fetch failed: HTTP " + res.statusCode());

            String text = readable(res.body());
            if (text.length() > 4000) text = text.substring(0, 4000) + "\n...(truncated)";
            return ToolResult.ok(text.isBlank() ? "(page had no readable text)" : text);

        } catch (Exception e) {
            return ToolResult.fail("fetch error (offline or bad url?): " + e.getMessage());
        }
    }

    private String readable(String html) {
        return html
            .replaceAll("(?s)<script.*?</script>", " ")
            .replaceAll("(?s)<style.*?</style>", " ")
            .replaceAll("(?s)<!--.*?-->", " ")
            .replaceAll("<[^>]+>", " ")
            .replaceAll("&nbsp;", " ").replaceAll("&amp;", "&")
            .replaceAll("&#x27;", "'").replaceAll("&quot;", "\"")
            .replaceAll("&lt;", "<").replaceAll("&gt;", ">")
            .replaceAll("[ \\t]+", " ")
            .replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n")
            .strip();
    }
}