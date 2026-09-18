import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WebFetchTool implements Tool {

    private final HttpClient http = Http.CLIENT;   // shared pooled client (see Http)

    public String name() { return "web.fetch"; }
    public String description() { return "Fetch a web page OR a document link (PDF, Word, Excel, PowerPoint) and return its readable text - use this to actually READ a PDF you found via web.search, not just cite its link. Optional 'about' arg focuses extraction on that topic."; }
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
                HttpResponse<byte[]> res = getWithRetry(u);
                if (res == null || res.statusCode() != 200) { lastError = "HTTP " + (res == null ? "no response" : res.statusCode()); continue; }
                byte[] bytes = res.body();
                if (bytes == null || bytes.length == 0) { lastError = "empty response"; continue; }

                String contentType = res.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);

                // ---- DOCUMENT branch: a PDF / Word / Excel / PowerPoint link. The old code decoded these
                //      binary bytes as text and ran HTML stripping over them, yielding garbage - so Vyom could
                //      only ever cite a syllabus PDF's LINK, never read it. Now we extract the real text with
                //      DocText (PDFBox etc.), the same engine fs.read uses for local documents. ----
                String docExt = docExt(u, contentType, bytes);
                if (docExt != null) {
                    String docText;
                    try {
                        docText = DocText.extractBytes(bytes, docExt);
                    } catch (Exception de) { lastError = docExt + " extract failed: " + de.getMessage(); continue; }
                    if (docText == null || docText.isBlank()) {
                        lastError = "no readable text in " + docExt + " (scanned/image-only?)";
                        continue;   // try the next candidate rather than returning a blank
                    }
                    if (!about.isBlank()) docText = relevantWindow(docText, about, 7000);
                    else if (docText.length() > 7000) docText = docText.substring(0, 7000) + "\n...(truncated)";
                    return ToolResult.ok("DOCUMENT TEXT (" + docExt.toUpperCase(Locale.ROOT) + ") FROM " + u + ":\n" + docText);
                }

                // ---- IMAGE branch: if it's a photo, SHOW it - don't just describe it. Download it to the cache
                //      and emit the HUD preview marker (the same one photo.show uses), so an image link the user
                //      pasted or asked to open appears on screen instead of coming back as a line of text. ----
                String imgExt = imageExt(u, contentType, bytes);
                if (imgExt != null) {
                    java.io.File shown = PhotoShowTool.fetchWebImage(u);
                    if (shown != null)
                        return ToolResult.ok("Showing " + shown.getName() + "\nVYOM_VIEW " + shown.getAbsolutePath());
                    // couldn't cache/render it (e.g. an SVG the frame can't show) -> honest note as a fallback
                    return ToolResult.ok("IMAGE (" + imgExt + ", " + humanSize(bytes.length) + ") AT " + u
                        + "\nThis link is an image; I couldn't render this format inline.");
                }

                // ---- VIDEO branch: play it. Videos are far larger than the fetch cap, so rather than download,
                //      open the link in Vyom's Chromium frame (which plays it) - the marker the HUD acts on. ----
                if (isVideo(u, contentType))
                    return ToolResult.ok("Playing video in Chromium: " + u + "\nVYOM_WEB\t" + u);

                // ---- TEXT / DATA / CODE branch: a raw .txt / .json / .csv / .md / .xml / source file or a
                //      text/* API response. These must be returned VERBATIM - running HTML stripping over JSON
                //      or code would corrupt its structure (drop <, >, collapse whitespace). ----
                if (isTextResource(u, contentType)) {
                    String txt = new String(bytes, StandardCharsets.UTF_8);
                    if (!about.isBlank()) txt = relevantWindow(txt, about, 7000);
                    else if (txt.length() > 7000) txt = txt.substring(0, 7000) + "\n...(truncated)";
                    return ToolResult.ok(txt.strip().isEmpty() ? "(the file was empty)" : txt);
                }

                // ---- BINARY fallback: audio/video/archive/font/executable - not readable as text. Describe it
                //      (type + size) instead of emitting garbage, so the answer is honest, not corrupted. ----
                if (isBinary(contentType))
                    return ToolResult.ok("BINARY RESOURCE (" + (contentType.isBlank() ? "unknown type" : contentType)
                        + ", " + humanSize(bytes.length) + ") AT " + u + " - this isn't text, so there's nothing to read out.");

                String html = stripJunk(new String(bytes, StandardCharsets.UTF_8));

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
    private HttpResponse<byte[]> getWithRetry(String url) throws Exception {
        long backoff = 350;
        HttpResponse<byte[]> res = null;
        for (int a = 0; a < 3; a++) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", Http.nextUa())
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .GET().build();
            res = Kavach.I.browse(http, req, HttpResponse.BodyHandlers.ofByteArray());
            if (!Http.retryable(res.statusCode()) || a == 2) return res;
            Http.sleep(backoff);
            backoff *= 2;
        }
        return res;
    }

    /**
     * Decide whether a fetched resource is a document (and which kind) rather than an HTML page, so web.fetch
     * routes it to DocText instead of the HTML pipeline. Three independent signals, any of which is enough:
     *   1. the URL path ends in a known document extension (survives ?query#frag);
     *   2. the Content-Type header names a document MIME type;
     *   3. PDF magic bytes ("%PDF") at the start of the body - the most reliable, catches extensionless links.
     * Returns the lowercase extension ("pdf"/"docx"/...) or null for "treat as HTML".
     */
    private static String docExt(String url, String contentType, byte[] bytes) {
        // 3) magic bytes first - definitive, and independent of headers/URL cosmetics
        if (bytes.length >= 4 && bytes[0]=='%' && bytes[1]=='P' && bytes[2]=='D' && bytes[3]=='F') return "pdf";

        // 2) content type
        if (contentType.contains("application/pdf")) return "pdf";
        if (contentType.contains("wordprocessingml") || contentType.contains("msword")) return "docx";
        if (contentType.contains("spreadsheetml") || contentType.contains("ms-excel")) return "xlsx";
        if (contentType.contains("presentationml") || contentType.contains("ms-powerpoint")) return "pptx";
        if (contentType.contains("application/rtf") || contentType.contains("text/rtf")) return "rtf";
        if (contentType.contains("opendocument.text")) return "odt";

        // 1) URL path extension
        String ext = urlExt(url);
        return (ext != null && DocText.isDoc(ext)) ? ext : null;
    }

    /** The lowercase file extension of a URL's path (query/fragment stripped), or null if none. */
    private static String urlExt(String url) {
        String path = url;
        int cut = path.indexOf('?'); if (cut >= 0) path = path.substring(0, cut);
        cut = path.indexOf('#');     if (cut >= 0) path = path.substring(0, cut);
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        return dot >= 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : null;
    }

    private static final java.util.Set<String> IMG_EXTS = java.util.Set.of(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "tif", "tiff", "ico", "avif", "heic");

    /** The kind of image a resource is (extension or subtype), or null if it isn't an image. Uses content-type,
     *  then the URL extension, then the PNG/JPEG/GIF magic bytes - so an extensionless image link is still caught. */
    private static String imageExt(String url, String contentType, byte[] b) {
        if (contentType.startsWith("image/")) {
            String s = contentType.substring(6).replaceAll("[^a-z0-9].*$", "");
            return s.isEmpty() ? "image" : s;
        }
        String ext = urlExt(url);
        if (ext != null && IMG_EXTS.contains(ext)) return ext;
        if (b.length >= 4 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8) return "jpg";
        if (b.length >= 4 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return "gif";
        return null;
    }

    private static final java.util.Set<String> VIDEO_EXTS = java.util.Set.of(
        "mp4", "mov", "m4v", "webm", "mkv", "avi", "wmv", "flv", "mpg", "mpeg");

    /** true if the resource is a video (so web.fetch plays it in Chromium instead of trying to read it). */
    private static boolean isVideo(String url, String contentType) {
        if (contentType.startsWith("video/")) return true;
        String ext = urlExt(url);
        return ext != null && VIDEO_EXTS.contains(ext);
    }

    private static final java.util.Set<String> TEXT_EXTS = java.util.Set.of(
        "txt", "text", "md", "markdown", "json", "jsonl", "ndjson", "csv", "tsv", "xml", "yaml", "yml",
        "toml", "ini", "cfg", "conf", "log", "sql", "java", "py", "js", "mjs", "ts", "tsx", "jsx",
        "c", "cpp", "cc", "h", "hpp", "go", "rs", "rb", "php", "sh", "bash", "zsh", "kt", "swift",
        "gradle", "properties", "css", "scss", "srt", "vtt");

    /** true if the resource is raw text/data/code that should be returned VERBATIM (not HTML-extracted). An HTML
     *  page is explicitly excluded so it still goes through the readable-prose pipeline. */
    private static boolean isTextResource(String url, String contentType) {
        if (contentType.contains("text/html") || contentType.contains("xhtml")) return false;
        if (contentType.startsWith("text/")) return true;                       // plain, csv, markdown, x-*
        if (contentType.contains("json") || contentType.contains("application/xml")
                || contentType.contains("text/xml") || contentType.contains("javascript")
                || contentType.contains("csv") || contentType.contains("yaml")
                || contentType.contains("ndjson")) return true;
        String ext = urlExt(url);
        return ext != null && TEXT_EXTS.contains(ext);
    }

    /** true if the content type is clearly non-text binary (media/archive/font/executable). */
    private static boolean isBinary(String contentType) {
        if (contentType.isBlank()) return false;   // unknown -> let the HTML path try
        return contentType.startsWith("audio/") || contentType.startsWith("video/")
            || contentType.startsWith("font/") || contentType.contains("octet-stream")
            || contentType.contains("zip") || contentType.contains("gzip")
            || contentType.contains("x-tar") || contentType.contains("application/x-")
            || contentType.contains("executable") || contentType.contains("font");
    }

    private static String humanSize(int n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return (n / 1024) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", n / (1024.0 * 1024.0));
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
