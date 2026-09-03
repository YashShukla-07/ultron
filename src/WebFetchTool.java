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

    private final HttpClient http = Http.CLIENT;   // shared pooled client (see Http)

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

        // The input is often a whole web.search results block (many "URL: ..." lines), not one link.
        // We try them in order but STOP at the first page that actually has usable content - so a good
        // top result returns on the FIRST fetch (happy path unchanged, no extra latency). Only when the
        // top result is thin/JS-rendered (e.g. an SPA rankings page whose table is filled in by
        // JavaScript and so is absent from the raw HTML) do we fall through to the next result, where a
        // static source usually carries the real data. Capped at 3 candidates to bound latency.
        List<String> urls = allUrls(raw);
        if (urls.isEmpty()) {
            if (raw.matches("[\\w.-]+\\.[a-z]{2,}.*")) urls = List.of("https://" + raw.split("\\s")[0]);
            else return ToolResult.fail("no usable URL found in input");
        }

        // Does the caller want tabular/ranked data (a rankings/standings/list/"top N" query)? If so, a
        // page's PROSE is not the answer - the answer is a TABLE - so we keep trying candidates until we
        // find one (many official ranking pages are JS SPAs with no table in the raw HTML; a static
        // source further down the results has it). For an ordinary article query, the first substantial
        // page IS the answer, so we stop there - the fast path is untouched.
        boolean wantsTable = mentionsAny(about, "rank", "ranking", "standing", "leaderboard",
                "top ", "top-", " list", "table", "in order", "biggest", "largest", "highest", "richest");

        String best = "";       // richest prose body seen - the fallback if no candidate has a table
        int bestScore = -1;
        int tried = 0;
        String lastError = null;
        for (String u : urls) {
            if (SpeakStream.cancelled()) return ToolResult.fail("stopped");
            if (tried >= 3) break;
            tried++;
            try {
                HttpResponse<String> res = getWithRetry(u);
                if (res == null || res.statusCode() != 200) { lastError = "HTTP " + (res == null ? "no response" : res.statusCode()); continue; }

                String html = stripJunk(res.body());

                // 1) a real data table is the strongest signal - return it immediately
                String tables = extractTables(html);
                if (tables.length() > 200) {
                    if (tables.length() > 7000) tables = tables.substring(0, 7000) + "\n...(more rows)";
                    return ToolResult.ok("TABLE DATA FROM PAGE:\n" + tables);
                }

                // 2) otherwise: lists (often navigation) + relevance-focused prose
                String lists = extractLists(html);
                String text = readable(html);
                if (!about.isBlank()) text = relevantWindow(text, about, 6000);
                else if (text.length() > 6000) text = text.substring(0, 6000) + "\n...(truncated)";

                String body = (lists.length() > 200 ? "LIST ITEMS FROM PAGE:\n" + lists + "\n\n" : "") + text;

                // For an article query, a substantial prose block IS the answer -> stop (fast path). For a
                // table-seeking query, prose isn't enough; keep the best as a fallback and try the next url.
                if (!wantsTable && text.length() >= 600)
                    return ToolResult.ok(body.isBlank() ? "(page had no readable text)" : body);
                if (text.length() > bestScore) { bestScore = text.length(); best = body; }

            } catch (Exception e) { lastError = e.getMessage(); /* try the next candidate */ }
        }

        if (!best.isBlank()) return ToolResult.ok(best);
        return tried == 0 || lastError == null
                ? ToolResult.fail("no usable URL found in input")
                : ToolResult.fail("fetch failed: " + lastError);
    }

    /** case-insensitive "does haystack contain any of these needles" - keeps the wantsTable test tidy. */
    private static boolean mentionsAny(String haystack, String... needles) {
        if (haystack == null) return false;
        String h = haystack.toLowerCase();
        for (String n : needles) if (h.contains(n)) return true;
        return false;
    }

    // Retry on throttle/transient statuses so a single 202/429/503 (or a slow origin) doesn't abort
    // the whole search->fetch->ask chain and blank Vyom's answer. UA rotation + policy live in Http.
    private HttpResponse<String> getWithRetry(String url) throws Exception {
        long backoff = 350;
        HttpResponse<String> res = null;
        for (int a = 0; a < 3; a++) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", Http.nextUa())
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .GET().build();
            res = Kavach.I.browse(http, req, HttpResponse.BodyHandlers.ofString());
            if (!Http.retryable(res.statusCode()) || a == 2) return res;
            Http.sleep(backoff);
            backoff *= 2;
        }
        return res;
    }

    /** Every http(s) URL in the input, in order, de-duplicated - so a whole search-results block
     *  becomes an ordered candidate list for the fetch loop (was: just the first URL). */
    private List<String> allUrls(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("https?://[^\\s\"'<>)\\]]+").matcher(text);
        while (m.find()) {
            String u = m.group().replaceAll("[.,;:]+$", "");
            if (!out.contains(u)) out.add(u);
        }
        return out;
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