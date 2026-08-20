import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WebFetchTool implements Tool {

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String name() { return "web.fetch"; }
    public String description() { return "Fetch a web page and return its clean content. Optional 'about' arg focuses extraction on that topic."; }
    public List<String> argNames() { return List.of("url", "about"); }
    public List<String> requiredArgs() { return List.of("url"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object urlObj = args.get("url");
        if (urlObj == null) return ToolResult.fail("missing arg: url");
        String raw = urlObj.toString().strip();
        String about = String.valueOf(args.getOrDefault("about", "")).strip();

        String url = firstUrl(raw);
        if (url == null) {
            if (raw.matches("[\\w.-]+\\.[a-z]{2,}.*")) url = "https://" + raw.split("\\s")[0];
            else return ToolResult.fail("no usable URL found in input");
        }

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET().build();
            HttpResponse<String> res = Kavach.I.browse(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200)
                return ToolResult.fail("fetch failed: HTTP " + res.statusCode());

            String html = stripJunk(res.body());

            // 1) tables are usually the real data - pull them clean
            String tables = extractTables(html);
            if (tables.length() > 200) {
                if (tables.length() > 7000) tables = tables.substring(0, 7000) + "\n...(more rows)";
                return ToolResult.ok("TABLE DATA FROM PAGE:\n" + tables);
            }

            // 2) otherwise: lists, then relevance-focused prose
            String lists = extractLists(html);
            String text = readable(html);
            if (!about.isBlank()) text = relevantWindow(text, about, 6000);
            else if (text.length() > 6000) text = text.substring(0, 6000) + "\n...(truncated)";

            String body = (lists.length() > 200 ? "LIST ITEMS FROM PAGE:\n" + lists + "\n\n" : "") + text;
            return ToolResult.ok(body.isBlank() ? "(page had no readable text)" : body);

        } catch (Exception e) {
            return ToolResult.fail("fetch error (offline or bad url?): " + e.getMessage());
        }
    }

    private String firstUrl(String text) {
        Matcher m = Pattern.compile("https?://[^\\s\"'<>)\\]]+").matcher(text);
        if (m.find()) return m.group().replaceAll("[.,;:]+$", "");
        return null;
    }

    /** Remove nav/header/footer/forms/scripts - the junk that drowns real content. */
    private String stripJunk(String html) {
        String h = html;
        for (String tag : new String[]{"script","style","nav","header","footer","aside","form","noscript","svg","button","select","iframe"}) {
            h = h.replaceAll("(?is)<" + tag + "[^>]*>.*?</" + tag + ">", " ");
        }
        return h.replaceAll("(?is)<!--.*?-->", " ");
    }

    /** Pull HTML tables out as clean "col | col | col" rows. */
    private String extractTables(String html) {
        StringBuilder out = new StringBuilder();
        Matcher tm = Pattern.compile("(?is)<table[^>]*>(.*?)</table>").matcher(html);
        while (tm.find()) {
            Matcher rm = Pattern.compile("(?is)<tr[^>]*>(.*?)</tr>").matcher(tm.group(1));
            while (rm.find()) {
                Matcher cm = Pattern.compile("(?is)<t[hd][^>]*>(.*?)</t[hd]>").matcher(rm.group(1));
                List<String> cells = new ArrayList<>();
                while (cm.find()) {
                    String c = clean(cm.group(1));
                    if (!c.isEmpty()) cells.add(c);
                }
                if (cells.size() >= 2) out.append(String.join(" | ", cells)).append("\n");
            }
        }
        return out.toString();
    }

    /** Pull <li> items - many "lists" on the web are bullet lists, not tables. */
    private String extractLists(String html) {
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("(?is)<li[^>]*>(.*?)</li>").matcher(html);
        int n = 0;
        while (m.find() && n < 120) {
            String c = clean(m.group(1));
            if (c.length() > 3 && c.length() < 300) { out.append("- ").append(c).append("\n"); n++; }
        }
        return out.toString();
    }

    /** Take the window of text where the query terms cluster most densely. */
    private String relevantWindow(String text, String query, int size) {
        if (text.length() <= size) return text;
        String[] terms = query.toLowerCase().split("\\W+");
        String lower = text.toLowerCase();
        int best = 0, bestScore = -1;
        int step = Math.max(200, size / 8);
        for (int start = 0; start + size <= text.length(); start += step) {
            String win = lower.substring(start, start + size);
            int score = 0;
            for (String t : terms) {
                if (t.length() < 3) continue;
                int idx = 0;
                while ((idx = win.indexOf(t, idx)) >= 0) { score++; idx += t.length(); }
            }
            if (score > bestScore) { bestScore = score; best = start; }
        }
        return text.substring(best, Math.min(text.length(), best + size));
    }

    private String clean(String s) {
        return s.replaceAll("(?is)<[^>]+>", " ")
                .replaceAll("&nbsp;", " ").replaceAll("&amp;", "&")
                .replaceAll("&#x27;", "'").replaceAll("&#8217;", "'")
                .replaceAll("&quot;", "\"").replaceAll("&lt;", "<").replaceAll("&gt;", ">")
                .replaceAll("\\s+", " ").strip();
    }

    private String readable(String html) {
        return html.replaceAll("<[^>]+>", " ")
            .replaceAll("&nbsp;", " ").replaceAll("&amp;", "&")
            .replaceAll("&#x27;", "'").replaceAll("&#8217;", "'")
            .replaceAll("&quot;", "\"").replaceAll("&lt;", "<").replaceAll("&gt;", ">")
            .replaceAll("[ \\t]+", " ")
            .replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n")
            .strip();
    }
}