import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * WebSearchTool - the web's front door for Vyom, hardened to actually SUCCEED.
 *
 * The old version hit ONE endpoint (html.duckduckgo.com) and treated any non-200 as a hard
 * failure. DuckDuckGo answers rapid bursts with HTTP 202 ("accepted, slow down") - so under
 * load the tool returned nothing, the whole search->fetch->ask chain aborted, and Vyom went
 * silent on exactly the live-fact questions it was supposed to answer.
 *
 * This version is a resilient chain:
 *   0. DuckDuckGo Instant Answer (JSON) -> a DIRECT ANSWER for many factual queries, no scraping.
 *   1. DuckDuckGo Lite   (POST) - minimal HTML, the most rate-limit resistant scrape endpoint.
 *   2. DuckDuckGo HTML   (POST) - the classic endpoint.
 *   3. Bing              (GET)  - an independent engine so a DDG-wide throttle can't blank us.
 * Each provider retries on soft/throttle statuses (202/429/5xx) with backoff, and User-Agents
 * rotate to avoid fingerprinted throttling. First provider to yield results wins; the instant
 * answer (when present) is prepended so the downstream 'ask' step has a synthesizeable fact even
 * if every scrape endpoint is throttled.
 */
public class WebSearchTool implements Tool {

    private final HttpClient http = Http.CLIENT;   // shared pooled client (see Http)

    public String name() { return "web.search"; }
    public String description() { return "Search the web. Returns top results with their URLs (use web.fetch on a URL to read the page)."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");
        if (SpeakStream.cancelled()) return ToolResult.fail("stopped");

        // 0) Instant Answer - a synthesizeable fact for many queries, and near-immune to throttling.
        String direct = instantAnswer(query);

        // 1..3) full-text results from the first scrape engine that answers.
        List<String> results = new ArrayList<>();
        StringBuilder diag = new StringBuilder();
        for (String provider : new String[]{"ddg-lite", "ddg-html", "bing"}) {
            if (SpeakStream.cancelled()) return ToolResult.fail("stopped");
            try {
                results = search(provider, query);
            } catch (Exception e) {
                diag.append(provider).append(":").append(e.getClass().getSimpleName()).append(" ");
                results = new ArrayList<>();
            }
            if (!results.isEmpty()) break;
        }

        StringBuilder out = new StringBuilder();
        if (!direct.isBlank()) out.append("DIRECT ANSWER: ").append(direct).append("\n\n");
        if (!results.isEmpty()) out.append(String.join("\n\n", results));

        if (out.length() == 0)
            return ToolResult.transientFail("search failed: all providers unavailable (throttled/offline) " + diag.toString().strip());
        return ToolResult.ok(out.toString().strip());
    }

    // ---------------------------------------------------------------- providers

    /** Run one provider with retry-on-throttle. Returns parsed results (possibly empty). */
    private List<String> search(String provider, String query) throws Exception {
        String enc = URLEncoder.encode(query, StandardCharsets.UTF_8);
        int attempts = 3;
        long backoff = 350;
        for (int a = 0; a < attempts; a++) {
            if (SpeakStream.cancelled()) return new ArrayList<>();
            HttpRequest req = buildRequest(provider, enc);
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            int code = res.statusCode();
            if (code == 200) {
                List<String> parsed = parse(provider, res.body(), 5);
                if (!parsed.isEmpty()) return parsed;
                // 200 but nothing parsed: layout drift or a captcha page - fall through to next provider.
                return new ArrayList<>();
            }
            if (Http.retryable(code) && a < attempts - 1) {
                Http.sleep(backoff);
                backoff *= 2;
                continue;
            }
            return new ArrayList<>();   // non-retryable or out of attempts: let the chain try the next engine
        }
        return new ArrayList<>();
    }

    private HttpRequest buildRequest(String provider, String enc) {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", Http.nextUa())
                .header("Accept-Language", "en-US,en;q=0.9");
        switch (provider) {
            case "ddg-lite":
                return b.uri(URI.create("https://lite.duckduckgo.com/lite/"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("q=" + enc)).build();
            case "ddg-html":
                return b.uri(URI.create("https://html.duckduckgo.com/html/"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("q=" + enc)).build();
            case "bing":
            default:
                return b.uri(URI.create("https://www.bing.com/search?q=" + enc + "&count=10"))
                        .GET().build();
        }
    }

    /** DuckDuckGo Instant Answer JSON: a direct factual answer for many queries. Empty if none. */
    private String instantAnswer(String query) {
        try {
            String url = "https://api.duckduckgo.com/?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&format=json&no_html=1&skip_disambig=1";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", Http.nextUa())
                    .GET().build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            String body = res.body();
            String abs    = jsonStr(body, "AbstractText");
            String answer = jsonStr(body, "Answer");
            String def    = jsonStr(body, "Definition");
            String pick = !answer.isBlank() ? answer : !abs.isBlank() ? abs : def;
            if (pick.isBlank()) return "";
            String src = jsonStr(body, "AbstractURL");
            if (src.isBlank()) src = jsonStr(body, "DefinitionURL");
            return src.isBlank() ? pick : pick + " (source: " + src + ")";
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- parsers

    private static List<String> parse(String provider, String html, int max) {
        switch (provider) {
            case "ddg-lite": return parseDdgLite(html, max);
            case "ddg-html": return parseDdgHtml(html, max);
            case "bing":     return parseBing(html, max);
            default:         return parseGeneric(html, max);
        }
    }

    /** DDG HTML endpoint: result__a anchors + result__snippet blocks. */
    static List<String> parseDdgHtml(String html, int max) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("class=\"result__a\"[^>]*href=\"([^\"]*)\"[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(html);
        Matcher snip = Pattern.compile("result__snippet[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(html);
        List<String> snips = new ArrayList<>();
        while (snip.find() && snips.size() < max) snips.add(clean(snip.group(1)));
        int i = 0;
        while (m.find() && i < max) {
            addResult(out, i, extractUrl(m.group(1)), clean(m.group(2)), i < snips.size() ? snips.get(i) : "");
            i++;
        }
        return out;
    }

    /** DDG Lite endpoint: a results table; links carry class result-link, snippets in result-snippet cells. */
    private static List<String> parseDdgLite(String html, int max) {
        List<String> out = new ArrayList<>();
        // anchors that carry the result-link class (attribute order varies, so match the whole tag)
        Matcher m = Pattern.compile("<a\\b([^>]*\\bresult-link\\b[^>]*)>(.*?)</a>", Pattern.DOTALL).matcher(html);
        List<String> snips = new ArrayList<>();
        Matcher snip = Pattern.compile("result-snippet[^>]*>(.*?)</td>", Pattern.DOTALL).matcher(html);
        while (snip.find() && snips.size() < max) snips.add(clean(snip.group(1)));
        int i = 0;
        while (m.find() && i < max) {
            String href = attr(m.group(1), "href");
            addResult(out, i, extractUrl(href), clean(m.group(2)), i < snips.size() ? snips.get(i) : "");
            i++;
        }
        return out.isEmpty() ? parseGeneric(html, max) : out;
    }

    /** Bing: result titles live in <h2><a>; every href is a /ck/a click-tracker we decode to the
     *  real URL. Snippet is the next b_* paragraph after the title. (li boundaries are unreliable -
     *  Bing nests markup - so we iterate titles across the page, not per-<li>.) */
    static List<String> parseBing(String html, int max) {
        List<String> out = new ArrayList<>();
        Matcher a = Pattern.compile("(?is)<h2[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>").matcher(html);
        Pattern snipPat = Pattern.compile("(?is)<p class=\"b_[^\"]*\"[^>]*>(.*?)</p>");
        int i = 0;
        while (a.find() && i < max) {
            String url = extractUrl(a.group(1).replace("&amp;", "&"));
            String title = clean(a.group(2));
            String host = hostOf(url);
            if (title.isEmpty() || host.isEmpty() || host.contains("bing.com") || host.contains("microsoft.com")) continue;
            Matcher p = snipPat.matcher(html);
            String s = p.find(a.end()) ? clean(p.group(1)) : "";
            addResult(out, i, url, title, s);
            i++;
        }
        return out.isEmpty() ? parseGeneric(html, max) : out;
    }

    /** Last-resort: any external http(s) links with real anchor text. Guarantees SOMETHING from a 200 page. */
    private static List<String> parseGeneric(String html, int max) {
        List<String> out = new ArrayList<>();
        Map<String, String> seen = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?is)<a\\b[^>]*href=\"(https?://[^\"]+)\"[^>]*>(.*?)</a>").matcher(html);
        while (m.find() && seen.size() < max * 3) {
            String url = extractUrl(m.group(1));
            String title = clean(m.group(2));
            String host = hostOf(url);
            if (title.length() < 12) continue;
            if (host.contains("duckduckgo.com") || host.contains("bing.com") || host.contains("microsoft.com")) continue;
            seen.putIfAbsent(url, title);
        }
        int i = 0;
        for (Map.Entry<String, String> e : seen.entrySet()) {
            if (i >= max) break;
            addResult(out, i, e.getKey(), e.getValue(), "");
            i++;
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private static void addResult(List<String> out, int i, String url, String title, String snippet) {
        if (url == null || url.isBlank() || title == null || title.isBlank()) return;
        out.add((i + 1) + ". " + title
                + "\n   URL: " + url
                + (snippet == null || snippet.isEmpty() ? "" : "\n   " + snippet));
    }

    /** pull an attribute value out of a captured tag's attribute string (single or double quoted). */
    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile(name + "\\s*=\\s*[\"']([^\"']+)[\"']").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }

    private static String hostOf(String url) {
        try { String h = URI.create(url).getHost(); return h == null ? "" : h.toLowerCase(); }
        catch (Exception e) { return ""; }
    }

    static String extractUrl(String href) {
        if (href == null) return "";
        // Bing wraps every result in a /ck/a click-tracker; the real URL is base64url in the u= param
        // (prefixed "a1"). Decode it so downstream web.fetch/ask get a clean, fetchable target.
        if (href.contains("/ck/a")) {
            Matcher bu = Pattern.compile("[?&]u=([^&]+)").matcher(href);
            if (bu.find()) {
                String v = bu.group(1);
                if (v.startsWith("a1")) v = v.substring(2);
                int pad = v.length() % 4;
                if (pad != 0) v = v + "====".substring(pad);
                try { return new String(Base64.getUrlDecoder().decode(v), StandardCharsets.UTF_8); }
                catch (Exception e) { /* fall through to return href as-is */ }
            }
        }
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

    /** minimal JSON string-field extractor (handles \" and \\ escapes); avoids pulling in a JSON lib. */
    static String jsonStr(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(json);
        if (!m.find()) return "";
        return m.group(1)
                .replace("\\\"", "\"").replace("\\\\", "\\").replace("\\/", "/")
                .replace("\\n", " ").replace("\\t", " ").replaceAll("\\s+", " ").strip();
    }

    private static String clean(String s) {
        return s.replaceAll("<[^>]+>", "")
                .replace("&amp;", "&").replace("&#x27;", "'")
                .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                .replaceAll("\\s+", " ").strip();
    }
}
