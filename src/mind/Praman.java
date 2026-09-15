import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Praman (प्रमाण - "evidence, proof, valid means of knowledge") - the Evidence faculty. When Vyom answers a
 * question from LIVE web data (a grounded synthesis), the sources that data came from are sitting right there in
 * the fetched block - but the answer threw them away, so the user had to take the fact on trust. Praman pulls the
 * real sources back out and attaches a compact citation line, turning "trust me" into "here's where this is from".
 *
 * Deliberately HIGH-PRECISION: it only cites a source it can actually see (an explicit URL/PAGE marker the
 * search/fetch tools emit), never a guess, so a citation is always real. Pure + static (parses a data blob),
 * so it is fully unit-testable and adds nothing to the hot path but string work.
 */
public final class Praman {

    private Praman() {}

    /**
     * A compact citation line for a grounded data blob, or "" when it carries no real web sources. Appended to a
     * grounded answer: "\n\nSources:\n• Title — host". Capped so an answer never drowns in links.
     */
    public static String cite(String groundedData, int max) {
        List<String[]> src = sources(groundedData, max);
        if (src.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\n\nSources:");
        for (String[] s : src) {
            String title = s[0], host = s[1];
            sb.append("\n• ").append(title.length() > 80 ? title.substring(0, 80).strip() + "…" : title);
            if (!host.isBlank() && !title.equalsIgnoreCase(host)) sb.append(" — ").append(host);
        }
        return sb.toString();
    }

    // ================================ pure logic (unit-tested) ================================

    /** Parse {title, host, url} rows from a grounded data blob: every explicit URL/PAGE marker, de-duplicated by
     *  host+path, titled from the numbered result line just above it when there is one. Pure. */
    static List<String[]> sources(String data, int max) {
        List<String[]> out = new ArrayList<>();
        if (data == null || max <= 0) return out;
        String[] lines = data.split("\n");
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < lines.length; i++) {
            String url = markedUrl(lines[i]);
            if (url == null) continue;
            String key = canonical(url);
            if (key.isEmpty() || !seen.add(key)) continue;      // skip blanks + duplicates
            String host = host(url);
            String title = titleBefore(lines, i);
            out.add(new String[]{ (title == null || title.isBlank()) ? host : title, host, url });
            if (out.size() >= max) break;
        }
        return out;
    }

    /** the http(s) URL a line carries AFTER an explicit "URL:" / "PAGE:" marker, else null (so a URL merely
     *  mentioned inside a snippet is not mis-cited). Pure. */
    static String markedUrl(String line) {
        if (line == null) return null;
        String s = line.strip();
        String low = s.toLowerCase();
        int at = -1;
        if (low.startsWith("url:")) at = 4;
        else if (low.startsWith("page:")) at = 5;
        else return null;
        String rest = s.substring(at).strip();
        if (!rest.startsWith("http://") && !rest.startsWith("https://")) return null;
        int sp = rest.indexOf(' ');
        return sp < 0 ? rest : rest.substring(0, sp);
    }

    /** the nearest numbered result title ("3. Some Title") within a few lines above index i, or null. Pure. */
    static String titleBefore(String[] lines, int i) {
        for (int k = i - 1; k >= 0 && k >= i - 3; k--) {
            String t = lines[k].strip();
            int dot = t.indexOf(". ");
            if (dot > 0 && dot <= 3 && t.substring(0, dot).chars().allMatch(Character::isDigit))
                return t.substring(dot + 2).strip();
        }
        return null;
    }

    /** the bare host of a URL ("https://en.wikipedia.org/wiki/X" -> "en.wikipedia.org"), "www." stripped. Pure. */
    static String host(String url) {
        try {
            String h = java.net.URI.create(url).getHost();
            if (h == null) return "";
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) { return ""; }
    }

    /** host + path, lowercased, for de-duplication (so the same page listed twice cites once). Pure. */
    static String canonical(String url) {
        try {
            java.net.URI u = java.net.URI.create(url);
            String h = u.getHost() == null ? "" : u.getHost();
            String p = u.getPath() == null ? "" : u.getPath();
            return (h + p).toLowerCase();
        } catch (Exception e) { return ""; }
    }
}
