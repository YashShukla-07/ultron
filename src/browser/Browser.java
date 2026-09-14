import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefMessageRouterHandlerAdapter;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Browser - Vyom's agentic-browsing organ: the layer that lets the MIND *drive* a real browser, not just
 * open one. Where {@link Chromium} owns the CEF lifecycle and {@code web.open} shows a page, this subsystem
 * turns that same engine into something the model operates like a person would - navigate, read the page as
 * it renders (after JavaScript runs, so SPAs finally read), click, type, run JS and get the value back,
 * watch the console, list network requests, and screenshot. It is the Java mirror of a headless-browser tool.
 *
 * WHY WINDOWED, NOT OSR: this JCEF build's off-screen renderer is welded to a realised GLCanvas (see the
 * chromium-subsystem note) - a truly invisible OSR browser never gets a viewport and won't paint or run a
 * layout. So each automation session is a real *windowed* browser (the proven, macOS-quit-safe path) hosted
 * in a minimal frame: SHOWN for an interactive session the user watches, parked OFF-SCREEN for a silent
 * "headless" scrape. DOM reads / JS / clicks work either way; screenshots want a visible surface, so a
 * headless capture briefly nudges the window on-screen.
 *
 * Round-trip JS: a {@link CefMessageRouter} exposes {@code window.cefQuery} to the page; every eval wraps its
 * result and posts it back through a per-call token, which resolves a {@link CompletableFuture} here. That is
 * how click/type/read-structured/network all return a value to Java, which raw {@code executeJavaScript}
 * (fire-and-forget) cannot.
 *
 * Fail-soft: if CEF can't init (offline first run), every call returns a friendly error and Vyom never crashes.
 */
public final class Browser {

    private static final Browser INSTANCE = new Browser();
    public static Browser get() { return INSTANCE; }

    private static final char SOH = '\u0001';           // result delimiter: token <SOH> payload
    private static final int  MAX_CONSOLE = 200;

    private volatile CefClient client;                  // one automation client hosts every session
    private volatile CefMessageRouter router;
    private volatile String initError;                  // non-null once init has permanently failed

    private final Map<Integer, Session> sessions = new ConcurrentHashMap<>();     // by CEF browser id
    private final Map<String, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
    private final AtomicInteger labelSeq = new AtomicInteger(0);
    private final AtomicInteger tokenSeq = new AtomicInteger(0);

    private Browser() {}

    /** One live automation browser: the CEF browser, its host frame, load-gate and captured console. */
    static final class Session {
        final int id;
        final String label;                 // human handle the tools use ("1", "2", ...)
        final boolean headless;             // parked off-screen (silent) vs shown (watched)
        final CefBrowser browser;
        final javax.swing.JFrame frame;
        volatile CompletableFuture<Void> loadGate = new CompletableFuture<>();
        final java.util.Deque<String> console = new ConcurrentLinkedDeque<>();
        volatile String lastUrl = "";
        Session(int id, String label, boolean headless, CefBrowser b, javax.swing.JFrame f) {
            this.id = id; this.label = label; this.headless = headless; this.browser = b; this.frame = f;
        }
    }

    // ----------------------------------------------------------------- engine init

    /** Bring the automation client up (once). Returns null on success, else a human error. Blocks up to ~90s
     *  on the FIRST call because that may trigger the one-time ~150MB engine download. */
    private synchronized String ensureClient() {
        if (client != null) return null;
        if (initError != null) return initError;
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] err = { null };
        Chromium.get().ensure(app -> {
            try {
                CefClient c = app.createClient();
                CefMessageRouter r = CefMessageRouter.create();          // defaults: window.cefQuery / cefQueryCancel
                r.addHandler(new CefMessageRouterHandlerAdapter() {
                    @Override public boolean onQuery(CefBrowser browser, CefFrame frame, long id,
                                                     String request, boolean persistent, CefQueryCallback cb) {
                        int cut = request.indexOf(SOH);
                        if (cut > 0) {
                            String token = request.substring(0, cut);
                            CompletableFuture<String> f = pending.remove(token);
                            if (f != null) { f.complete(request.substring(cut + 1)); cb.success(""); return true; }
                        }
                        cb.success("");                                   // stray query (e.g. console shim) - swallow
                        return true;
                    }
                }, true);
                c.addMessageRouter(r);
                c.addLoadHandler(new CefLoadHandlerAdapter() {
                    @Override public void onLoadingStateChange(CefBrowser b, boolean isLoading, boolean back, boolean fwd) {
                        Session s = sessions.get(b.getIdentifier());
                        if (s != null && !isLoading) {
                            s.lastUrl = safeUrl(b);
                            CompletableFuture<Void> g = s.loadGate;
                            if (g != null && !g.isDone()) g.complete(null);
                        }
                    }
                });
                c.addDisplayHandler(new CefDisplayHandlerAdapter() {
                    @Override public boolean onConsoleMessage(CefBrowser b, CefSettings.LogSeverity level,
                                                              String message, String source, int line) {
                        Session s = sessions.get(b.getIdentifier());
                        if (s != null) {
                            s.console.addLast("[" + level + "] " + message
                                + (source != null && !source.isBlank() ? "  (" + trimSource(source) + ":" + line + ")" : ""));
                            while (s.console.size() > MAX_CONSOLE) s.console.pollFirst();
                        }
                        return false;                                     // don't suppress the browser's own logging
                    }
                });
                client = c; router = r;
            } catch (Throwable t) {
                err[0] = "browser engine init failed: " + t.getMessage();
            } finally { latch.countDown(); }
        }, e -> { err[0] = "Chromium engine unavailable: " + e.getMessage()
                          + " (the first run needs internet to download it, once)."; latch.countDown(); });
        try { if (!latch.await(90, TimeUnit.SECONDS)) return "browser engine timed out starting up"; }
        catch (InterruptedException ie) { Thread.currentThread().interrupt(); return "interrupted starting browser engine"; }
        if (err[0] != null) { initError = err[0]; return err[0]; }
        return client != null ? null : (initError = "browser engine did not start");
    }

    // ----------------------------------------------------------------- sessions / tabs

    /** The session for {@code label}, or - when label is null/blank - the most-recently-created one. */
    Session resolve(String label) {
        if (label != null && !label.isBlank()) {
            String want = label.strip();
            for (Session s : sessions.values()) if (s.label.equals(want)) return s;
            return null;
        }
        Session best = null;
        for (Session s : sessions.values()) if (best == null || s.id > best.id) best = s;   // newest id wins
        return best;
    }

    List<Session> list() {
        List<Session> out = new ArrayList<>(sessions.values());
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** Open {@code url} in a fresh session and wait for it to finish loading. headless -> parked off-screen. */
    Result open(String url, boolean headless) {
        String e = ensureClient();
        if (e != null) return Result.fail(e);
        final String target = normalize(url);
        try {
            final CefBrowser browser = client.createBrowser(target, false, false);   // windowed (osr=false)
            final String label = String.valueOf(labelSeq.incrementAndGet());
            final javax.swing.JFrame[] holder = new javax.swing.JFrame[1];
            final java.awt.Component ui = browser.getUIComponent();
            runEdtAndWait(() -> holder[0] = hostFrame(label, ui, headless));
            Session s = new Session(browser.getIdentifier(), label, headless, browser, holder[0]);
            // Register BEFORE awaiting: the load handler only completes the gate once the session is
            // in the map. The gate was armed in the constructor, so DON'T reset it here — a reset
            // after put() races the initial load-complete event (handler finishes the old gate, we
            // then wait on a fresh empty one → a full 30 s stall on a fast page). navigate() arms
            // before loadURL for the same reason.
            sessions.put(s.id, s);
            awaitLoad(s, 30_000);
            settle(s);                                        // let late XHR/JS paint the SPA in
            s.lastUrl = safeUrl(browser);
            return Result.ok("tab " + label + " -> " + s.lastUrl, s);
        } catch (Throwable t) {
            return Result.fail("couldn't open browser: " + t.getMessage());
        }
    }

    Result navigate(Session s, String url) {
        try {
            s.loadGate = new CompletableFuture<>();
            s.browser.loadURL(normalize(url));
            awaitLoad(s, 30_000);
            settle(s);
            s.lastUrl = safeUrl(s.browser);
            return Result.ok("tab " + s.label + " -> " + s.lastUrl, s);
        } catch (Throwable t) { return Result.fail("navigation failed: " + t.getMessage()); }
    }

    Result back(Session s)    { try { if (s.browser.canGoBack()) { s.loadGate = new CompletableFuture<>(); s.browser.goBack(); awaitLoad(s, 20_000); settle(s); s.lastUrl = safeUrl(s.browser); return Result.ok("back -> " + s.lastUrl, s); } return Result.fail("nothing to go back to"); } catch (Throwable t) { return Result.fail("back failed: " + t.getMessage()); } }
    Result forward(Session s) { try { if (s.browser.canGoForward()) { s.loadGate = new CompletableFuture<>(); s.browser.goForward(); awaitLoad(s, 20_000); settle(s); s.lastUrl = safeUrl(s.browser); return Result.ok("forward -> " + s.lastUrl, s); } return Result.fail("nothing to go forward to"); } catch (Throwable t) { return Result.fail("forward failed: " + t.getMessage()); } }
    Result reload(Session s)  { try { s.loadGate = new CompletableFuture<>(); s.browser.reload(); awaitLoad(s, 30_000); settle(s); return Result.ok("reloaded " + safeUrl(s.browser), s); } catch (Throwable t) { return Result.fail("reload failed: " + t.getMessage()); } }

    void close(Session s) {
        sessions.remove(s.id);
        try { s.browser.setCloseAllowed(); } catch (Throwable ignored) {}
        try { s.browser.close(true); } catch (Throwable ignored) {}
        runEdt(() -> { try { if (s.frame != null) s.frame.dispose(); } catch (Throwable ignored) {} });
    }

    // ----------------------------------------------------------------- reading

    /** The page's rendered, visible text (post-JavaScript) - the practical "read the page" for the model. */
    Result readText(Session s) {
        try {
            CompletableFuture<String> f = new CompletableFuture<>();
            s.browser.getText(f::complete);
            String txt = f.get(15, TimeUnit.SECONDS);
            return Result.ok(txt == null ? "" : txt.strip(), s);
        } catch (Throwable t) { return Result.fail("couldn't read page text: " + rootMsg(t)); }
    }

    /** The page's rendered HTML source (post-JavaScript) - the DOM as it stands now, SPA content included. */
    Result readSource(Session s) {
        try {
            CompletableFuture<String> f = new CompletableFuture<>();
            s.browser.getSource(f::complete);
            String src = f.get(15, TimeUnit.SECONDS);
            return Result.ok(src == null ? "" : src, s);
        } catch (Throwable t) { return Result.fail("couldn't read page source: " + rootMsg(t)); }
    }

    // ----------------------------------------------------------------- JS round-trip

    /** Run {@code code} as a function body in the page and return its value (JSON-stringified), or "ERR:...". */
    Result eval(Session s, String code) { return eval(s, code, 15_000); }

    /** As {@link #eval(Session, String)} but with an explicit round-trip cap — used for fast internal
     *  probes (e.g. the readyState poll in {@link #settle}) so a wedged cefQuery can't cost the full 15 s. */
    Result eval(Session s, String code, long timeoutMs) {
        String token = "vq" + tokenSeq.incrementAndGet();
        CompletableFuture<String> f = new CompletableFuture<>();
        pending.put(token, f);
        String js =
            "(function(){var __t=" + jsStr(token) + ";try{" +
            "var __r=(function(){\n" + code + "\n})();" +
            "var __s;try{__s=JSON.stringify(__r);}catch(_e){__s=String(__r);}" +
            "if(__s===undefined||__s===null)__s='null';" +
            "window.cefQuery({request:__t+'" + SOH + "'+__s,persistent:false,onSuccess:function(){},onFailure:function(){}});" +
            "}catch(e){window.cefQuery({request:__t+'" + SOH + "ERR:'+((e&&e.message)?e.message:e),persistent:false,onSuccess:function(){},onFailure:function(){}});}})();";
        // A STOP mid-eval resolves the round-trip now, so a wedged cefQuery can't hold the turn to the timeout.
        try (Cancel.Handle h = Cancel.onCancel(() -> f.complete("ERR:stopped"))) {
            s.browser.executeJavaScript(js, safeUrl(s.browser), 0);
            String payload = f.get(timeoutMs, TimeUnit.MILLISECONDS);
            return Result.ok(payload, s);
        } catch (Throwable t) {
            return Result.fail("eval timed out or failed: " + rootMsg(t));
        } finally { pending.remove(token); }
    }

    // ----------------------------------------------------------------- interaction (built on eval)

    /** Click the first element matching a CSS selector, or - failing that - the first link/button/input whose
     *  visible text contains {@code target} (case-insensitive). Returns what it clicked, or "not found". */
    Result click(Session s, String target) {
        Result r = eval(s, JS_CLICK.replace("__TARGET__", jsStr(target)));
        if (!r.ok) return r;
        String m = unquote(r.text);
        if (m.startsWith("ERR:")) return Result.fail("click error - " + m.substring(4));
        if (m.startsWith("not found")) return Result.fail(m + " (try web.map to see what's clickable)");
        settleMs(400);                                    // let a click that navigates/opens begin to settle
        return Result.ok(m, s);
    }

    /** Focus an input matched by CSS selector (or by its label/placeholder text), set its value, fire the
     *  input/change events frameworks listen for, and optionally submit the enclosing form. */
    Result type(Session s, String target, String text, boolean submit) {
        String js = JS_TYPE.replace("__TARGET__", jsStr(target))
                           .replace("__TEXT__", jsStr(text))
                           .replace("__SUBMIT__", submit ? "true" : "false");
        Result r = eval(s, js);
        if (!r.ok) return r;
        String m = unquote(r.text);
        if (m.startsWith("ERR:")) return Result.fail("type error - " + m.substring(4));
        if (m.startsWith("not found")) return Result.fail(m + " (try web.map to see the fields)");
        return Result.ok(m, s);
    }

    /** A compact, clickable-elements map of the page: links, buttons, inputs with their text/roles. The
     *  model's equivalent of an accessibility snapshot for deciding what to click/type next. */
    Result structure(Session s) {
        Result r = eval(s, JS_STRUCTURE);
        return r;
    }

    /** Recent network requests, from the page's own Resource Timing buffer (url / kind / ms / bytes). */
    Result network(Session s) {
        return eval(s, JS_NETWORK);
    }

    // ----------------------------------------------------------------- console

    Result console(Session s) {
        if (s.console.isEmpty()) return Result.ok("(no console messages captured)", s);
        return Result.ok(String.join("\n", s.console), s);
    }

    // ----------------------------------------------------------------- screenshot

    /** Capture the page to a PNG in the cache dir and return the file (for the HUD's VYOM_VIEW preview).
     *  Uses CEF's native frame capture; a headless (off-screen) session is briefly nudged on-screen so the
     *  compositor actually has pixels to hand back. */
    Result screenshot(Session s) {
        if (s.frame == null) return Result.fail("this tab has no window to capture");
        try {
            // CEF's createScreenshot returns black for these windowed browsers, so we grab the real window
            // rect with Robot - which needs the window actually on-screen and front. Surface it (even a
            // headless/off-screen tab is briefly shown), let it paint, capture, then return it to where it was.
            final boolean wasHeadless = s.headless;
            runEdtAndWait(() -> { s.frame.setLocation(90, 90); s.frame.setAlwaysOnTop(true); s.frame.toFront(); s.frame.requestFocus(); });
            settleMs(700);
            BufferedImage img = robotCapture(s.frame);
            // one retry: a first capture right after surfacing can still be mid-paint
            if (isBlank(img)) { settleMs(500); img = robotCapture(s.frame); }
            runEdt(() -> { s.frame.setAlwaysOnTop(false); if (wasHeadless) s.frame.setLocation(-4000, -4000); });
            if (img == null) return Result.fail("couldn't capture this page");
            if (isBlank(img)) return Result.fail("captured a blank frame - the page may still be rendering; try again");
            File out = new File(cacheDir(), "web-shot-" + System.currentTimeMillis() + ".png");
            javax.imageio.ImageIO.write(img, "png", out);
            return Result.ok(out.getAbsolutePath(), s);
        } catch (Throwable t) {
            return Result.fail("screenshot failed: " + rootMsg(t));
        }
    }

    /** true if the image is null or (near-)uniformly black/blank - a sign the surface hadn't painted yet. */
    private static boolean isBlank(BufferedImage img) {
        if (img == null) return true;
        int w = img.getWidth(), h = img.getHeight();
        long lit = 0, n = 0;
        for (int y = 6; y < h; y += Math.max(1, h / 40)) {
            for (int x = 6; x < w; x += Math.max(1, w / 40)) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
                if (r + g + b > 60) lit++;
                n++;
            }
        }
        return n == 0 || lit < n / 100;                   // <1% of sampled pixels are non-black -> blank
    }

    // ----------------------------------------------------------------- helpers

    private void awaitLoad(Session s, long ms) {
        CompletableFuture<Void> gate = s.loadGate;
        // A STOP mid-load completes the gate now, so a 30s page wait can't hold the turn hostage.
        try (Cancel.Handle h = Cancel.onCancel(() -> gate.complete(null))) {
            gate.get(ms, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) { /* slow/never-idle page - proceed with whatever has rendered */ }
    }

    /** Give a just-loaded SPA a beat to run its post-load XHR/render, but return early once the DOM is ready. */
    private void settle(Session s) {
        for (int i = 0; i < 6; i++) {
            settleMs(180);
            // short cap: readyState comes back in tens of ms; a wedged round-trip must not turn this
            // best-effort settle into a 6×15 s = 90 s stall inside open()/navigate().
            Result r = eval(s, "return document.readyState;", 3_000);
            if (r.ok && r.text.contains("complete")) { settleMs(120); return; }
        }
    }
    private static void settleMs(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    private javax.swing.JFrame hostFrame(String label, java.awt.Component ui, boolean headless) {
        javax.swing.JFrame f = new javax.swing.JFrame("Vyom Browser · tab " + label);
        f.setSize(1280, 860);
        f.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        f.getContentPane().add(ui);
        if (headless) {                              // silent scrape: realised (so CEF attaches) but off desktop
            f.setFocusableWindowState(false);
            f.setLocation(-4000, -4000);
        } else {
            f.setLocationRelativeTo(null);
        }
        f.setVisible(true);                          // windowed CEF must be shown to attach its native browser
        return f;
    }

    private static BufferedImage robotCapture(javax.swing.JFrame f) {
        try {
            java.awt.Point p = f.getLocationOnScreen();
            java.awt.Rectangle r = new java.awt.Rectangle(p.x, p.y, f.getWidth(), f.getHeight());
            return new java.awt.Robot().createScreenCapture(r);
        } catch (Throwable t) { return null; }
    }

    private static File cacheDir() {
        File d = new File(AppDirs.workspace(), "cache");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String normalize(String url) {
        String u = url == null ? "" : url.strip();
        if (u.isEmpty()) return "about:blank";
        if (!u.matches("(?i)^[a-z]+://.*") && !u.startsWith("about:")) u = "https://" + u;
        return u;
    }

    private static String safeUrl(CefBrowser b) { try { String u = b.getURL(); return u == null ? "" : u; } catch (Throwable t) { return ""; } }
    private static String trimSource(String s) { int i = s.lastIndexOf('/'); return i >= 0 && i < s.length() - 1 ? s.substring(i + 1) : s; }
    private static String rootMsg(Throwable t) { Throwable c = t; while (c.getCause() != null) c = c.getCause(); return c.getClass().getSimpleName() + (c.getMessage() != null ? ": " + c.getMessage() : ""); }

    /** Minimal JS string literal (safe for the values we embed: selectors, short text, tokens). */
    static String jsStr(String s) {
        if (s == null) return "''";
        StringBuilder b = new StringBuilder("'");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '\'': b.append("\\'"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case ' ': b.append("\\u2028"); break;
                case ' ': b.append("\\u2029"); break;
                default: b.append(c);
            }
        }
        return b.append("'").toString();
    }

    /** Peel one layer of JSON string-quoting off an eval payload (a JS string result comes back JSON-encoded),
     *  so a human-facing message like "clicked a «…»" reads plainly instead of wrapped in quotes. */
    static String unquote(String s) {
        if (s != null && s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            String in = s.substring(1, s.length() - 1);
            return in.replace("\\\"", "\"").replace("\\n", " ").replace("\\t", " ").replace("\\/", "/").replace("\\\\", "\\");
        }
        return s == null ? "" : s;
    }

    private static void runEdt(Runnable r)       { javax.swing.SwingUtilities.invokeLater(r); }
    private static void runEdtAndWait(Runnable r) {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) { r.run(); return; }
        try { javax.swing.SwingUtilities.invokeAndWait(r); }
        catch (Throwable t) { r.run(); }
    }

    // ----------------------------------------------------------------- result type

    /** A tiny tool-friendly result: ok flag, text payload, and the session it came from. */
    static final class Result {
        final boolean ok; final String text; final Session session;
        private Result(boolean ok, String text, Session s) { this.ok = ok; this.text = text; this.session = s; }
        static Result ok(String t, Session s) { return new Result(true, t, s); }
        static Result fail(String t) { return new Result(false, t, null); }
    }

    // ----------------------------------------------------------------- injected JS helpers

    private static final String JS_CLICK =
        "var t=__TARGET__;var el=null;" +
        "try{el=document.querySelector(t);}catch(e){}" +
        "if(!el){var els=[].slice.call(document.querySelectorAll('a,button,[role=button],input[type=submit],input[type=button],[onclick]'));" +
        "var tl=t.toLowerCase();el=els.filter(function(e){var s=(e.innerText||e.value||e.getAttribute('aria-label')||'').trim().toLowerCase();return s.indexOf(tl)>=0;})[0]||null;}" +
        "if(!el)return 'not found: '+t;" +
        "el.scrollIntoView({block:'center'});el.click();" +
        "return 'clicked '+(el.tagName.toLowerCase())+(el.id?('#'+el.id):'')+' \\u00ab'+((el.innerText||el.value||'').trim().slice(0,60))+'\\u00bb';";

    private static final String JS_TYPE =
        "var t=__TARGET__,val=__TEXT__,sub=__SUBMIT__;var el=null;" +
        "try{el=document.querySelector(t);}catch(e){}" +
        "if(!el){var ins=[].slice.call(document.querySelectorAll('input,textarea,[contenteditable]'));var tl=t.toLowerCase();" +
        "el=ins.filter(function(e){var s=((e.placeholder||'')+' '+(e.name||'')+' '+(e.getAttribute('aria-label')||'')).toLowerCase();return s.indexOf(tl)>=0;})[0]||null;}" +
        "if(!el)return 'not found: '+t;" +
        "el.focus();" +
        "if(el.isContentEditable){el.innerText=val;}else{el.value=val;}" +
        "el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));" +
        "if(sub){if(el.form){el.form.requestSubmit?el.form.requestSubmit():el.form.submit();}else{el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,bubbles:true}));}}" +
        "return 'typed into '+(el.tagName.toLowerCase())+(el.name?('[name='+el.name+']'):'')+(sub?' + submitted':'');";

    private static final String JS_STRUCTURE =
        "function tx(e){return (e.innerText||e.value||e.getAttribute('aria-label')||e.placeholder||'').replace(/\\s+/g,' ').trim().slice(0,80);}" +
        "var out={title:document.title,url:location.href,links:[],buttons:[],fields:[]};" +
        "[].slice.call(document.querySelectorAll('a[href]')).slice(0,60).forEach(function(a){var t=tx(a);if(t)out.links.push({text:t,href:a.href});});" +
        "[].slice.call(document.querySelectorAll('button,[role=button],input[type=submit],input[type=button]')).slice(0,40).forEach(function(b){var t=tx(b);if(t)out.buttons.push(t);});" +
        "[].slice.call(document.querySelectorAll('input:not([type=hidden]),textarea,select')).slice(0,40).forEach(function(i){out.fields.push({name:i.name||i.id||'',type:i.type||i.tagName.toLowerCase(),label:tx(i)});});" +
        "return out;";

    private static final String JS_NETWORK =
        "try{return performance.getEntriesByType('resource').slice(-60).map(function(e){return{url:e.name,kind:e.initiatorType,ms:Math.round(e.duration),bytes:e.transferSize||0};});}catch(e){return [];}";
}
