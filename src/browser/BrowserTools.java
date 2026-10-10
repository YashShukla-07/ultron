import java.util.List;
import java.util.Map;

/**
 * BrowserTools - the verbs the mind uses to DRIVE a browser, each a thin wrapper over the {@link Browser}
 * organ. Together they mirror a full headless-browser toolset: open a page and read it as it renders (SPAs
 * included), map its clickable elements, click, type, run JS and get the value back, watch the console, list
 * network requests, screenshot, and juggle tabs.
 *
 * Namespacing follows the existing web.* family (web.search / web.fetch / web.open). Reads are SAFE; anything
 * that changes the page - click, type, arbitrary JS - is WRITE, so Vyom's Gate can ask before it acts (it must
 * never silently submit a form, log in, or buy something). All classes are package-private and live in one file
 * so the browser-driving surface reads as a single unit; VyomCore (same package) registers each.
 *
 * Shared arg convention:
 *   tab   - which session to act on (its label "1"/"2"/...); omitted -> the most recent one.
 *   url   - on the read/map/shot tools, an optional page to open first (one-shot "open and read").
 *   headless - on web.goto, true parks the window off-screen for a silent scrape (default: visible/watched).
 */
final class BrowserTools {
    private BrowserTools() {}

    /** Resolve the target session from tab/url args, opening a page when needed. Returns a session or throws
     *  with a tool-ready message. openIfUrl: when true and a url is present, (re)open it in a fresh tab. */
    static Browser.Session need(Map<String, Object> args, boolean openIfUrl) throws ToolFail {
        String tab = str(args, "tab");
        String url = str(args, "url");
        Browser b = Browser.get();
        if (!tab.isBlank()) {
            Browser.Session s = b.resolve(tab);
            if (s == null) throw new ToolFail("no browser tab '" + tab + "' - open one with web.goto first");
            if (openIfUrl && !url.isBlank()) { Browser.Result r = b.navigate(s, url); if (!r.ok) throw new ToolFail(r.text); }
            return s;
        }
        if (openIfUrl && !url.isBlank()) {
            boolean headless = "true".equalsIgnoreCase(str(args, "headless"));
            Browser.Result r = b.open(url, headless);
            if (!r.ok) throw new ToolFail(r.text);
            return r.session;
        }
        Browser.Session s = b.resolve(null);
        if (s == null) throw new ToolFail("no browser is open - open a page with web.goto first");
        return s;
    }

    static String str(Map<String, Object> a, String k) { Object v = a.get(k); return v == null ? "" : v.toString().strip(); }
    static boolean truthy(Map<String, Object> a, String k) { String v = str(a, k).toLowerCase(); return v.equals("true") || v.equals("yes") || v.equals("1") || v.equals("submit"); }

    /** Tiny checked carrier so need() can bail with a message the tool turns into ToolResult.fail. */
    static final class ToolFail extends Exception { private static final long serialVersionUID = 1L; ToolFail(String m) { super(m); } }

    // ================================================================= navigation

    /** web.goto - open (or navigate) a page in a browser Vyom can then operate. */
    static final class Goto implements Tool {
        public String name() { return "web.goto"; }
        public String description() { return "Open a URL in a browser Vyom can DRIVE (read after JS runs, click, type). Then use web.read/web.map/web.click/web.type. Arg: url; optional tab (reuse a tab), headless (true = off-screen silent scrape)."; }
        public List<String> argNames() { return List.of("url", "tab", "headless"); }
        public List<String> requiredArgs() { return List.of("url"); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String url = str(args, "url");
            if (url.isBlank()) return ToolResult.fail("missing arg: url");
            String tab = str(args, "tab");
            Browser b = Browser.get();
            Browser.Result r;
            if (!tab.isBlank()) { Browser.Session s = b.resolve(tab); if (s == null) return ToolResult.fail("no tab '" + tab + "'"); r = b.navigate(s, url); }
            else r = b.open(url, truthy(args, "headless"));
            return r.ok ? ToolResult.ok("Opened " + r.text + "  (read it with web.read, or map clickables with web.map)") : ToolResult.fail(r.text);
        }
    }

    // ================================================================= reading

    /** web.read - the page's rendered, visible text (post-JavaScript). The practical "read this page". */
    static final class Read implements Tool {
        public String name() { return "web.read"; }
        public String description() { return "Read the CURRENT (or a given) page's rendered text AFTER JavaScript runs - this is how Vyom reads modern/SPA sites that web.fetch can't. Optional url (open it first), tab, about (focus on a topic)."; }
        public List<String> argNames() { return List.of("url", "tab", "about"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, true);
                Browser.Result r = Browser.get().readText(s);
                if (!r.ok) return ToolResult.fail(r.text);
                String txt = r.text;
                String about = str(args, "about");
                if (!about.isBlank()) txt = window(txt, about, 7000);
                else if (txt.length() > 7000) txt = txt.substring(0, 7000) + "\n...(truncated)";
                return ToolResult.ok("PAGE " + s.lastUrl + "\n\n" + (txt.isBlank() ? "(no readable text)" : txt));
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.source - the page's rendered HTML source (the live DOM, SPA content included). */
    static final class Source implements Tool {
        public String name() { return "web.source"; }
        public String description() { return "Get the CURRENT page's rendered HTML source (the live DOM after JS). Optional url, tab. Use web.read for prose; use this when you need the markup."; }
        public List<String> argNames() { return List.of("url", "tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, true);
                Browser.Result r = Browser.get().readSource(s);
                if (!r.ok) return ToolResult.fail(r.text);
                String src = r.text;
                if (src.length() > 12000) src = src.substring(0, 12000) + "\n...(truncated)";
                return ToolResult.ok(src);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.map - a compact map of the page's clickable elements: links, buttons, form fields (with names). */
    static final class MapTool implements Tool {
        public String name() { return "web.map"; }
        public String description() { return "List the current page's interactive elements - links, buttons, and form fields (with names/labels) - so you know exactly what to web.click or web.type next. Optional url, tab."; }
        public List<String> argNames() { return List.of("url", "tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, true);
                Browser.Result r = Browser.get().structure(s);
                return r.ok ? ToolResult.ok(r.text) : ToolResult.fail(r.text);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    // ================================================================= interaction (WRITE - gated)

    /** web.click - click an element by CSS selector, or by its visible text. */
    static final class Click implements Tool {
        public String name() { return "web.click"; }
        public String description() { return "Click an element on the current page. Arg: target (a CSS selector, or the button/link's visible text). Optional tab. Use web.map first to see what's clickable."; }
        public List<String> argNames() { return List.of("target", "tab"); }
        public List<String> requiredArgs() { return List.of("target"); }
        public Risk risk() { return Risk.WRITE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String target = str(args, "target");
            if (target.isBlank()) return ToolResult.fail("missing arg: target");
            try {
                Browser.Session s = need(args, false);
                Browser.Result r = Browser.get().click(s, target);
                return r.ok ? ToolResult.ok(r.text) : ToolResult.fail(r.text);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.type - type into a field (by selector or label/placeholder), optionally submitting the form. */
    static final class Type implements Tool {
        public String name() { return "web.type"; }
        public String description() { return "Type text into a field on the current page. Args: target (CSS selector, or the field's label/placeholder), text. Optional submit (true to submit/press Enter), tab. NOTE: never submit a login/payment form without the user's say-so."; }
        public List<String> argNames() { return List.of("target", "text", "submit", "tab"); }
        public List<String> requiredArgs() { return List.of("target", "text"); }
        public Risk risk() { return Risk.WRITE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String target = str(args, "target");
            if (target.isBlank()) return ToolResult.fail("missing arg: target");
            try {
                Browser.Session s = need(args, false);
                Browser.Result r = Browser.get().type(s, target, str(args, "text"), truthy(args, "submit"));
                return r.ok ? ToolResult.ok(r.text) : ToolResult.fail(r.text);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.js - run JavaScript in the page and get its value back (JSON). Power tool for anything else. */
    static final class Js implements Tool {
        public String name() { return "web.js"; }
        public String description() { return "Run JavaScript in the current page and return its value (as JSON). The body is wrapped in a function, so 'return ...' the value you want. Optional tab. Use for extraction/logic web.click/web.type can't express."; }
        public List<String> argNames() { return List.of("code", "tab"); }
        public List<String> requiredArgs() { return List.of("code"); }
        public Risk risk() { return Risk.WRITE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String code = str(args, "code");
            if (code.isBlank()) return ToolResult.fail("missing arg: code");
            try {
                Browser.Session s = need(args, false);
                Browser.Result r = Browser.get().eval(s, code);
                if (!r.ok) return ToolResult.fail(r.text);
                String out = r.text;
                if (out.startsWith("ERR:")) return ToolResult.fail("JS error - " + out.substring(4));
                if (out.length() > 8000) out = out.substring(0, 8000) + "\n...(truncated)";
                return ToolResult.ok(out);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    // ================================================================= inspection

    /** web.shot - screenshot the current page and preview it in the HUD. */
    static final class Shot implements Tool {
        public String name() { return "web.shot"; }
        public String description() { return "Screenshot the current page and show it in the HUD. Optional url (open it first), tab."; }
        public List<String> argNames() { return List.of("url", "tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, true);
                Browser.Result r = Browser.get().screenshot(s);
                if (!r.ok) return ToolResult.fail(r.text);
                java.io.File f = new java.io.File(r.text);
                // B3 internal knob (deliberately not in argNames, so the planner catalog/prompt prefix is unchanged):
                // show=false just SAVES the capture for a following image.look - no VYOM_VIEW marker, which would
                // otherwise take over the turn's reply (the engine shows any marker output verbatim).
                if ("false".equalsIgnoreCase(str(args, "show")))
                    return ToolResult.ok("Screenshot of " + s.lastUrl + "\nsaved: " + f.getAbsolutePath());
                return ToolResult.ok("Screenshot of " + s.lastUrl + "\nVYOM_VIEW " + f.getAbsolutePath());
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.console - the page's captured console.log/warn/error messages. */
    static final class Console implements Tool {
        public String name() { return "web.console"; }
        public String description() { return "Show the console messages (log/warn/error) the current page has emitted - for debugging a site. Optional tab."; }
        public List<String> argNames() { return List.of("tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, false);
                Browser.Result r = Browser.get().console(s);
                return r.ok ? ToolResult.ok(r.text) : ToolResult.fail(r.text);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    /** web.network - the requests the current page made (from its Resource Timing buffer). */
    static final class Network implements Tool {
        public String name() { return "web.network"; }
        public String description() { return "List the network requests the current page made (url, kind, time, bytes) - for debugging or understanding a site's API calls. Optional tab."; }
        public List<String> argNames() { return List.of("tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            try {
                Browser.Session s = need(args, false);
                Browser.Result r = Browser.get().network(s);
                return r.ok ? ToolResult.ok(r.text) : ToolResult.fail(r.text);
            } catch (ToolFail f) { return ToolResult.fail(f.getMessage()); }
        }
    }

    // ================================================================= tabs

    /** web.tabs - list the open browser tabs, or close one. */
    static final class Tabs implements Tool {
        public String name() { return "web.tabs"; }
        public String description() { return "Manage Vyom's browser tabs. Arg: action = list (default) or close. For close, give tab (its label). Multi-tab lets you work across several pages at once."; }
        public List<String> argNames() { return List.of("action", "tab"); }
        public List<String> requiredArgs() { return List.of(); }
        public Risk risk() { return Risk.SAFE; }
        public ToolResult run(Map<String, Object> args) {
            if (Abort.stopped()) return Abort.stoppedResult();
            String action = str(args, "action");
            Browser b = Browser.get();
            if (action.equalsIgnoreCase("close")) {
                String tab = str(args, "tab");
                Browser.Session s = b.resolve(tab);
                if (s == null) return ToolResult.fail(tab.isBlank() ? "no tab open to close" : "no tab '" + tab + "'");
                b.close(s);
                return ToolResult.ok("closed tab " + s.label);
            }
            List<Browser.Session> all = b.list();
            if (all.isEmpty()) return ToolResult.ok("(no browser tabs open)");
            StringBuilder sb = new StringBuilder("Open tabs:\n");
            for (Browser.Session s : all)
                sb.append("  ").append(s.label).append(s.headless ? " (silent)" : "").append("  ").append(s.lastUrl).append('\n');
            return ToolResult.ok(sb.toString().stripTrailing());
        }
    }

    // ================================================================= util

    /** Densest window of {@code text} around the query terms - same idea as WebFetchTool.relevantWindow. */
    private static String window(String text, String query, int size) {
        if (text.length() <= size) return text;
        String[] terms = query.toLowerCase().split("\\W+");
        String lower = text.toLowerCase();
        int best = 0, bestScore = -1, step = Math.max(200, size / 8);
        for (int start = 0; start + size <= text.length(); start += step) {
            String win = lower.substring(start, start + size);
            int score = 0;
            for (String t : terms) { if (t.length() < 3) continue; int i = 0; while ((i = win.indexOf(t, i)) >= 0) { score++; i += t.length(); } }
            if (score > bestScore) { bestScore = score; best = start; }
        }
        return text.substring(best, Math.min(text.length(), best + size));
    }
}
