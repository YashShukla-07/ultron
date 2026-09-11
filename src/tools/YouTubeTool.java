import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTubeTool (youtube.play) - stage 3 of the in-HUD media viewer. Three modes:
 *   1. DIRECT : a pasted YouTube URL or 11-char id -> play it (no API/key needed).
 *   2. CHANNEL: "recent/latest video of <channel>" -> API resolves the channel, lists recent uploads -> picker.
 *   3. SEARCH : "<q> on youtube" / "youtube <q>" -> API search -> picker.
 * Modes 2/3 do NOT autoplay: they return 3-5 embeddable results for the HUD to show as a picker.
 *
 * All API calls (YouTube Data API v3) go through Kavach.callApi (allowlisted www.googleapis.com). The key is
 * read via Env.get("YOUTUBE_API_KEY") - same place as GROQ_API_KEY. Missing key: modes 2/3 return a clear
 * message; mode 1 still plays. Read-only -> Risk.SAFE. Markers the HUD understands:
 *   VYOM_YT_PLAY <id>               play <id> in the WebView frame
 *   VYOM_YT_BROWSER <watchUrl>      not embeddable -> open in system browser
 *   VYOM_YT_PICK\n<id>|<title>|<ch> a results picker (one row per line)
 */
public class YouTubeTool implements Tool {

    private static final String API = "https://www.googleapis.com/youtube/v3/";
    private static final Pattern[] URL_ID = {
        Pattern.compile("youtube\\.com/watch\\?[^\\s]*\\bv=([A-Za-z0-9_-]{11})"),
        Pattern.compile("youtu\\.be/([A-Za-z0-9_-]{11})"),
        Pattern.compile("youtube\\.com/embed/([A-Za-z0-9_-]{11})"),
        Pattern.compile("youtube\\.com/shorts/([A-Za-z0-9_-]{11})"),
    };

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public String name() { return "youtube.play"; }
    public String description() { return "Play a YouTube video in Vyom's frame, or search YouTube. Arg: query (a YouTube URL/id, 'recent video of <channel>', or a search like '<q> on youtube')."; }
    public List<String> argNames() { return List.of("query"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object q = args.get("query");
        if (q == null) return ToolResult.fail("missing arg: query");
        String query = q.toString().strip();
        if (query.isEmpty()) return ToolResult.fail("empty query");

        // ---- mode 1: direct URL / id (no key needed) ----
        String id = extractId(query);
        if (id != null) return playOrBrowser(id);

        String key = Env.get("YOUTUBE_API_KEY");
        if (key == null || key.isBlank())
            return ToolResult.ok("Set YOUTUBE_API_KEY to use YouTube search. (A direct YouTube URL still plays without a key.)");

        // ---- mode 2: channel's recent uploads ----
        String channel = channelName(query);
        if (channel != null) {
            String channelId = resolveChannel(channel, key);
            if (channelId == null) return ToolResult.ok("Couldn't find a YouTube channel for '" + channel + "'.");
            return picker(channelRecent(channelId, key), "recent uploads");
        }

        // ---- mode 3: general search ----
        String terms = searchTerms(query);
        return picker(search(terms, key), "results for \"" + terms + "\"");
    }

    // ===================== mode 1 helpers =====================

    private String extractId(String q) {
        for (Pattern p : URL_ID) { Matcher m = p.matcher(q); if (m.find()) return m.group(1); }
        String t = q.strip();
        return t.matches("[A-Za-z0-9_-]{11}") ? t : null;   // a bare id as the WHOLE query
    }

    private ToolResult playOrBrowser(String id) {
        String key = Env.get("YOUTUBE_API_KEY");
        if (key != null && !key.isBlank()) {
            Boolean emb = embeddable(id, key);   // null = unknown -> optimistic
            if (emb != null && !emb)
                return ToolResult.ok("That video blocks embedding.\nVYOM_YT_BROWSER https://www.youtube.com/watch?v=" + id);
        }
        return ToolResult.ok("Playing from YouTube.\nVYOM_YT_PLAY " + id);
    }

    // ===================== API calls (through Kavach) =====================

    private String apiGet(String path) {
        try {
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(API + path))
                    .timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200 ? res.body() : null;
        } catch (Exception e) { return null; }
    }
    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private List<String[]> search(String terms, String key) {
        return filterEmbeddable(parseSearch(apiGet(
            "search?part=snippet&type=video&maxResults=6&q=" + enc(terms) + "&key=" + enc(key))), key);
    }
    private String resolveChannel(String name, String key) {
        String body = apiGet("search?part=snippet&type=channel&maxResults=1&q=" + enc(name) + "&key=" + enc(key));
        if (body == null) return null;
        Matcher m = Pattern.compile("\"channelId\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        return m.find() ? m.group(1) : null;
    }
    private List<String[]> channelRecent(String channelId, String key) {
        return filterEmbeddable(parseSearch(apiGet(
            "search?part=snippet&type=video&order=date&channelId=" + enc(channelId) + "&maxResults=6&key=" + enc(key))), key);
    }

    /** search.list items -> [videoId, title, channelTitle], pairing each id with the next title/channel. */
    private List<String[]> parseSearch(String body) {
        List<String[]> out = new ArrayList<>();
        if (body == null) return out;
        Matcher idm = Pattern.compile("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"").matcher(body);
        Pattern titleP = Pattern.compile("\"title\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Pattern chP = Pattern.compile("\"channelTitle\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        while (idm.find() && out.size() < 6) {
            int from = idm.end();
            Matcher tm = titleP.matcher(body); String title = tm.find(from) ? tm.group(1) : "";
            Matcher cm = chP.matcher(body);    String ch    = cm.find(from) ? cm.group(1) : "";
            out.add(new String[]{ idm.group(1), unescape(title), unescape(ch) });
        }
        return out;
    }

    /** keep only embeddable + public/unlisted videos (one batched videos.list call). */
    private List<String[]> filterEmbeddable(List<String[]> vids, String key) {
        if (vids.isEmpty()) return vids;
        StringBuilder ids = new StringBuilder();
        for (String[] v : vids) { if (ids.length() > 0) ids.append(','); ids.append(v[0]); }
        String body = apiGet("videos?part=status&id=" + enc(ids.toString()) + "&key=" + enc(key));
        if (body == null) return vids;   // couldn't verify -> optimistic (don't drop)
        Set<String> ok = new HashSet<>();
        Matcher idm = Pattern.compile("\"id\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"").matcher(body);
        while (idm.find()) {
            String id = idm.group(1); int from = idm.end();
            int next = body.indexOf("\"id\"", from); if (next < 0) next = body.length();
            String win = body.substring(from, next).replace(" ", "");
            boolean emb = win.contains("\"embeddable\":true");
            boolean pub = win.contains("\"privacyStatus\":\"public\"") || win.contains("\"privacyStatus\":\"unlisted\"");
            if (emb && pub) ok.add(id);
        }
        List<String[]> keep = new ArrayList<>();
        for (String[] v : vids) if (ok.contains(v[0])) keep.add(v);
        return keep.isEmpty() ? vids : keep;
    }

    private Boolean embeddable(String id, String key) {
        String body = apiGet("videos?part=status&id=" + enc(id) + "&key=" + enc(key));
        if (body == null) return null;
        String b = body.replace(" ", "");
        if (b.contains("\"embeddable\":false")) return false;
        if (b.contains("\"embeddable\":true"))  return true;
        return null;
    }

    // ===================== result packaging =====================

    private ToolResult picker(List<String[]> vids, String label) {
        if (vids == null || vids.isEmpty()) return ToolResult.ok("No embeddable YouTube " + label + " found.");
        StringBuilder sb = new StringBuilder("Here are some YouTube " + label + ":\nVYOM_YT_PICK");
        int n = 0;
        for (String[] v : vids) {
            if (n++ >= 5) break;
            sb.append("\n").append(v[0]).append("|")
              .append(v[1].replace("|", " ").strip()).append("|").append(v[2].replace("|", " ").strip());
        }
        return ToolResult.ok(sb.toString());
    }

    // ===================== query parsing =====================

    private String channelName(String q) {
        String s = q.strip();
        // form A: "... latest/recent/newest video(s) of <name>"
        Matcher a = Pattern.compile("(?i)\\b(?:recent|latest|newest)\\s+videos?\\s+of\\s+(.+)$").matcher(s);
        if (a.find()) return cleanChannel(a.group(1));
        // form B: "<name> latest/recent/newest video(s)" (name before, no "of")
        Matcher b = Pattern.compile("(?i)^(.*?)\\s+(?:recent|latest|newest)\\s+videos?\\b").matcher(s);
        if (b.find()) {
            String name = cleanChannel(b.group(1).replaceAll("(?i)^(?:play|watch|show me|show|open|view|find|pull up|let me see)\\s+", ""));
            return name.isEmpty() ? null : name;
        }
        return null;
    }
    private String cleanChannel(String name) {
        return name.replaceAll("(?i)\\b(?:on|from)\\s+youtube\\b", "").replaceAll("(?i)\\byoutube\\b", "")
                   .replaceAll("(?i)^(?:the|a|an|my|this|that)\\s+", "").replaceAll("\\s+", " ").strip();
    }

    private String searchTerms(String q) {
        String s = q.strip();
        s = s.replaceAll("(?i)^\\s*(?:play|search|find|open|watch|show me|pull up)\\s+", "");
        s = s.replaceAll("(?i)\\b(?:on|from)\\s+youtube\\b", "");
        s = s.replaceAll("(?i)^\\s*youtube\\s+", "").replaceAll("(?i)\\byoutube\\b", "");
        s = s.replaceAll("\\s+", " ").strip();
        return s.isEmpty() ? q.strip() : s;
    }

    /** decode the handful of JSON string escapes YouTube uses in titles (incl. \\uXXXX). */
    private static String unescape(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n': case 't': case 'r': b.append(' '); break;
                    case '"': b.append('"'); break;
                    case '/': b.append('/'); break;
                    case '\\': b.append('\\'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                            catch (Exception ignored) {}
                        }
                        break;
                    default: b.append(n);
                }
            } else b.append(c);
        }
        return b.toString().strip();
    }
}
