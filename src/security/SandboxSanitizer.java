import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SandboxSanitizer - turns hostile page HTML into a render-only copy for Vyom's link sandbox ("the vault").
 *
 * Defence in depth. The live WebView also runs with JavaScript OFF, popups blocked, and navigation locked,
 * but this class assumes NONE of that and neutralises every active/escape vector at the HTML level so the two
 * layers overlap. It is deliberately a standalone, dependency-free class so it can be unit/red-team tested
 * without launching the GUI (see SandboxEscapeTest).
 *
 * What it strips/neutralises:
 *   - <script> (incl. self-closing / in SVG), <iframe>/<frame>/<frameset>, <object>/<embed>/<applet>
 *   - <meta http-equiv=refresh> (auto-navigation) and any page-supplied CSP meta (we set our own)
 *   - attacker <base> (we inject our own), <link rel=prefetch/preconnect/dns-prefetch/prerender>
 *   - inline event handlers (on*=...), javascript:/vbscript: URLs, <a ping>, download attrs
 * What it injects (into <head>):
 *   - a strict Content-Security-Policy (script/object/frame/form/connect/worker = none; img/style/font/media
 *     allowed for appearance), referrer=no-referrer, and our own <base href=finalUrl> for relative resources.
 */
public final class SandboxSanitizer {
    private SandboxSanitizer(){}

    /** Only http/https may be fetched/sandboxed (blocks file:, ftp:, gopher:, data:, etc. -> SSRF/local read). */
    public static boolean allowedUrl(String u){
        if (u == null) return false;
        String s = u.trim().toLowerCase();
        return s.startsWith("http://") || s.startsWith("https://");
    }

    private static final Pattern[] KILL = {
        Pattern.compile("(?is)<script\\b.*?</script\\s*>"),
        Pattern.compile("(?is)<script\\b[^>]*>"),                 // stray/unclosed/self-closing
        Pattern.compile("(?is)<iframe\\b.*?</iframe\\s*>"),
        Pattern.compile("(?is)<iframe\\b[^>]*>"),
        Pattern.compile("(?is)<frameset\\b.*?</frameset\\s*>"),
        Pattern.compile("(?is)<frame\\b[^>]*>"),
        Pattern.compile("(?is)<object\\b.*?</object\\s*>"),
        Pattern.compile("(?is)<object\\b[^>]*>"),
        Pattern.compile("(?is)<embed\\b[^>]*>"),
        Pattern.compile("(?is)<applet\\b.*?</applet\\s*>"),
        Pattern.compile("(?is)<applet\\b[^>]*>"),
        Pattern.compile("(?is)<portal\\b[^>]*>"),                 // navigable preview element
        Pattern.compile("(?is)<isindex\\b[^>]*>"),                // legacy auto-submit
        // auto-navigation / policy overrides / attacker base / ALL external links (sealed mode)
        Pattern.compile("(?is)<meta\\b[^>]*http-equiv\\s*=\\s*[\"']?\\s*refresh\\b[^>]*>?"),
        Pattern.compile("(?is)<meta\\b[^>]*http-equiv\\s*=\\s*[\"']?\\s*content-security-policy\\b[^>]*>?"),
        Pattern.compile("(?is)<meta\\b[^>]*http-equiv\\s*=\\s*[\"']?\\s*set-cookie\\b[^>]*>?"),
        Pattern.compile("(?is)<base\\b[^>]*>"),
        Pattern.compile("(?is)<link\\b[^>]*>"),                   // no external css / imports / prefetch of any kind
    };
    // dangerous CSS constructs (old-engine code exec + remote loads) neutralised inside style attrs/blocks
    private static final Pattern CSS_EXPR = Pattern.compile("(?i)expression\\s*\\(");
    private static final Pattern CSS_BIND = Pattern.compile("(?i)-moz-binding");
    private static final Pattern CSS_BEHAVIOR = Pattern.compile("(?i)behavior\\s*:");
    private static final Pattern CSS_IMPORT = Pattern.compile("(?i)@import");

    // inline event handlers: onclick=, onerror=, onload=, onanimationstart=, etc.
    private static final Pattern ON_DQ = Pattern.compile("(?is)\\son[a-z]+\\s*=\\s*\"[^\"]*\"");
    private static final Pattern ON_SQ = Pattern.compile("(?is)\\son[a-z]+\\s*=\\s*'[^']*'");
    private static final Pattern ON_UQ = Pattern.compile("(?is)\\son[a-z]+\\s*=\\s*[^\\s>]+");
    // executable URL schemes in navigable/loading attributes (allow whitespace/entities before the colon)
    private static final Pattern JS_DQ = Pattern.compile("(?is)(href|src|action|formaction|xlink:href)\\s*=\\s*\"\\s*(?:java|vb)\\s*script\\s*:[^\"]*\"");
    private static final Pattern JS_SQ = Pattern.compile("(?is)(href|src|action|formaction|xlink:href)\\s*=\\s*'\\s*(?:java|vb)\\s*script\\s*:[^']*'");
    private static final Pattern JS_UQ = Pattern.compile("(?is)(href|src|action|formaction|xlink:href)\\s*=\\s*(?:java|vb)script:[^\\s>]*");
    private static final Pattern PING  = Pattern.compile("(?is)\\sping\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern DOWNLOAD = Pattern.compile("(?is)\\sdownload(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+))?(?=[\\s/>])");
    private static final Pattern HEAD  = Pattern.compile("(?is)<head[^>]*>");
    private static final Pattern HTML  = Pattern.compile("(?is)<html[^>]*>");
    // inertness: forms -> divs (no submit), and href/action targets removed (no navigation)
    private static final Pattern FORM_OPEN  = Pattern.compile("(?is)<form\\b");
    private static final Pattern FORM_CLOSE = Pattern.compile("(?is)</form\\s*>");
    private static final Pattern ACTION     = Pattern.compile("(?is)(<[^>]*?)\\s(?:action|formaction)\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern A_HREF     = Pattern.compile("(?is)(<(?:a|area)\\b[^>]*?)\\s(?:href|xlink:href)\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)");

    // ZERO-external policy: everything the page needs is inlined as data: by sandbox_render.py, so the
    // viewer is forbidden from making ANY network request (no tracking pixels, no CSS/font beacons).
    private static final String CSP =
        "default-src 'none'; img-src data: blob:; style-src 'unsafe-inline' data:; font-src data:; "
      + "media-src data: blob:; form-action 'none'; frame-src 'none'; child-src 'none'; frame-ancestors 'none'; "
      + "object-src 'none'; script-src 'none'; connect-src 'none'; worker-src 'none'; base-uri 'none'; "
      + "navigate-to 'none'";

    // any dangerous tag opening that survives the structured strip is neutralised by renaming the tag,
    // so it can never be parsed as the real element (defeats truncation/EOF cases).
    private static final Pattern RESIDUAL =
        Pattern.compile("(?is)<(/?)(script|iframe|frameset|frame|object|embed|applet|base|portal|isindex|link)\\b");

    public static String sanitize(String html, String baseUrl){
        String h = html == null ? "" : html;
        // apply the kill list repeatedly until the string stabilises -> defeats mutation payloads like
        // "<scr<script>ipt>" where deleting the inner tag would otherwise re-form a live <script>.
        for (int i = 0; i < 8; i++) {
            String before = h;
            for (Pattern p : KILL) h = p.matcher(h).replaceAll("");
            if (h.equals(before)) break;
        }
        h = RESIDUAL.matcher(h).replaceAll("<$1x-$2");   // rename any leftover dangerous tag opening
        h = ON_DQ.matcher(h).replaceAll("");
        h = ON_SQ.matcher(h).replaceAll("");
        h = ON_UQ.matcher(h).replaceAll("");
        h = JS_DQ.matcher(h).replaceAll("$1=\"#blocked\"");
        h = JS_SQ.matcher(h).replaceAll("$1='#blocked'");
        h = JS_UQ.matcher(h).replaceAll("$1=#blocked");
        h = PING.matcher(h).replaceAll("");
        h = DOWNLOAD.matcher(h).replaceAll("");
        // neutralise dangerous CSS constructs (legacy code-exec + remote loads) in style blocks/attributes
        h = CSS_EXPR.matcher(h).replaceAll("blocked(");
        h = CSS_BIND.matcher(h).replaceAll("x-moz-binding");
        h = CSS_BEHAVIOR.matcher(h).replaceAll("x-behavior:");
        h = CSS_IMPORT.matcher(h).replaceAll("x-import");
        // make the page physically INERT so the WebView never navigates or submits (belt for CSP, which
        // an older WebKit may not enforce): forms become plain divs (no submit -> typed data can't POST),
        // and link/form targets are stripped (no navigation -> no freeze from the nav-guard, no leak).
        h = FORM_OPEN.matcher(h).replaceAll("<div data-was-form");
        h = FORM_CLOSE.matcher(h).replaceAll("</div>");
        h = ACTION.matcher(h).replaceAll("$1");
        h = A_HREF.matcher(h).replaceAll("$1");

        // sealed mode: every asset is inlined as data: and all links/forms are inert, so there are no
        // external URLs to resolve -> NO <base> (it would also conflict with CSP base-uri 'none').
        String inject = "<meta http-equiv=\"Content-Security-Policy\" content=\"" + CSP + "\">"
                      + "<meta charset=\"utf-8\">"
                      + "<meta name=\"referrer\" content=\"no-referrer\">";
        Matcher m = HEAD.matcher(h);
        if (m.find()) return h.substring(0, m.end()) + inject + h.substring(m.end());
        Matcher hm = HTML.matcher(h);
        if (hm.find()) return h.substring(0, hm.end()) + "<head>" + inject + "</head>" + h.substring(hm.end());
        return "<head>" + inject + "</head>" + h;
    }

    private static String escapeAttr(String s){
        if (s == null) return "";
        return s.replace("\"", "%22").replace("<", "%3C").replace(">", "%3E").replace("'", "%27");
    }
}
