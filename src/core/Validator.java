import java.util.ArrayList;
import java.util.List;

public class Validator {

    private final Registry registry;

    public Validator(Registry registry) { this.registry = registry; }

    public List<String> check(List<Step> steps) {
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (Step step : steps) {
            n++;
            Tool tool = registry.get(step.tool());
            if (tool == null) {
                problems.add("step " + n + ": unknown tool '" + step.tool() + "'");
                continue;
            }
            List<String> allowed = tool.argNames();
            List<String> required = tool.requiredArgs();
            for (java.util.Map.Entry<String, Object> e : step.args().entrySet()) {
                String given = e.getKey();
                if (!allowed.contains(given)) {
                    problems.add("step " + n + " (" + tool.name() + "): unexpected argument '" + given + "'");
                    continue;
                }
                // A model with no real link sometimes emits a placeholder/example URL ("https://example.com",
                // "<url>", "your-link-here", a bare "https://"). Binding one into a fetch/open/download step would
                // hit a fake address and dress junk up as an answer (the §A7 misbind). Reject it here so the plan
                // is re-asked or ends honestly ("I need the real URL") - the URL is never executed. A real URL and
                // a ${n} step-reference (resolved downstream) both pass untouched.
                if (urlArg(given) && placeholderUrl(stringVal(e.getValue())))
                    problems.add("step " + n + " (" + tool.name() + "): argument '" + given
                            + "' is a placeholder/example URL ('" + stringVal(e.getValue()).strip()
                            + "'), not a real link — I need the actual URL");
            }
            for (String need : required)
                if (!step.args().containsKey(need))
                    problems.add("step " + n + " (" + tool.name() + "): missing argument '" + need + "'");
        }
        return problems;
    }

    private static String stringVal(Object o) { return o == null ? "" : String.valueOf(o); }

    /** An argument that carries a web address, so a placeholder in it is a real misbind risk. */
    static boolean urlArg(String key) {
        if (key == null) return false;
        switch (key.toLowerCase()) {
            case "url": case "link": case "href": case "uri": case "address": return true;
            default: return false;
        }
    }

    /** "fill-me-in" tokens that essentially never occur inside a real URL, so their presence marks a placeholder. */
    private static final String[] PLACEHOLDER_TOKENS = {
        "your-link-here", "your_link_here", "yourlinkhere", "your-url-here", "your_url_here", "yoururlhere",
        "your-link", "your_link", "your-url", "your_url", "yourdomain", "your-domain", "your_domain",
        "yoursite", "your-site", "your_site", "your-website", "your_website", "url-goes-here", "link-goes-here",
        "insert-url", "insert_url", "inserturl", "insert-link", "example-url", "placeholder", "changeme", "todo-url"
    };

    /**
     * True if {@code raw} is a placeholder / example URL rather than a real one: an angle-bracket template
     * ("&lt;url&gt;", "https://&lt;your-site&gt;"), a reserved RFC 2606 example host (example / example.com|org|net|edu
     * / *.example), a scheme with nothing real after it ("http://", "https://..."), or a "fill-me-in" token. A real
     * URL and a bare {@code ${n}} step reference return false. Pure.
     */
    static boolean placeholderUrl(String raw) {
        if (raw == null) return false;
        String v = raw.strip();
        if (v.isEmpty()) return false;
        String low = v.toLowerCase();
        // angle-bracket template: <url>, <your-link>, https://<host>
        if (v.indexOf('<') >= 0 && v.indexOf('>') > v.indexOf('<')) return true;
        // split off a scheme, if any
        String rest = low;
        int s = rest.indexOf("://");
        boolean hadScheme = s >= 0;
        if (hadScheme) rest = rest.substring(s + 3);
        // a scheme with only dots / ellipsis / slashes after it is not a real address
        if (hadScheme && rest.replaceAll("[.\\s/…]", "").isEmpty()) return true;
        // fill-me-in tokens anywhere
        for (String p : PLACEHOLDER_TOKENS) if (low.contains(p)) return true;
        // reserved example host (strip www., take the host up to the first path/query/port char)
        String host = rest.startsWith("www.") ? rest.substring(4) : rest;
        int cut = host.length();
        for (char c : new char[]{'/', '?', '#', ':'}) {
            int i = host.indexOf(c);
            if (i >= 0 && i < cut) cut = i;
        }
        host = host.substring(0, cut);
        if (host.equals("example") || host.endsWith(".example")) return true;
        return host.equals("example.com") || host.equals("example.org")
            || host.equals("example.net") || host.equals("example.edu");
    }
}
