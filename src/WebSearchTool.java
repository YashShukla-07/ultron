import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WebSearchTool implements Tool {

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String name() { return "web.search"; }
    public String description() { return "Search the web. Returns top results with their URLs (use web.fetch on a URL to read the page)."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");

        try {
            String url = "https://html.duckduckgo.com/html/?q="
                    + URLEncoder.encode(q.toString(), StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET()
                    .build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200)
                return ToolResult.fail("search failed: HTTP " + res.statusCode());

            List<String> results = parseResults(res.body(), 5);
            if (results.isEmpty()) return ToolResult.ok("no results for: " + q);
            return ToolResult.ok(String.join("\n\n", results));

        } catch (Exception e) {
            return ToolResult.fail("search error (offline?): " + e.getMessage());
        }
    }

    private List<String> parseResults(String html, int max) {
        List<String> out = new ArrayList<>();
        // capture href + title together from each result anchor
        Matcher m = Pattern.compile("class=\"result__a\"[^>]*href=\"([^\"]*)\"[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(html);
        Matcher snip = Pattern.compile("result__snippet[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(html);

        List<String> snips = new ArrayList<>();
        while (snip.find() && snips.size() < max) snips.add(clean(snip.group(1)));

        int i = 0;
        while (m.find() && i < max) {
            String realUrl = extractUrl(m.group(1));
            String title = clean(m.group(2));
            String s = (i < snips.size()) ? snips.get(i) : "";
            out.add((i + 1) + ". " + title
                    + "\n   URL: " + realUrl
                    + (s.isEmpty() ? "" : "\n   " + s));
            i++;
        }
        return out;
    }

    private String extractUrl(String href) {
        int u = href.indexOf("uddg=");
        if (u >= 0) {
            String enc = href.substring(u + 5);
            int amp = enc.indexOf('&');
            if (amp >= 0) enc = enc.substring(0, amp);
            try { return URLDecoder.decode(enc, StandardCharsets.UTF_8); }
            catch (Exception e) { return enc; }
        }
        if (href.startsWith("//")) return "https:" + href;
        return href;
    }

    private String clean(String s) {
        return s.replaceAll("<[^>]+>", "")
                .replace("&amp;", "&").replace("&#x27;", "'")
                .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                .replaceAll("\\s+", " ").strip();
    }
}