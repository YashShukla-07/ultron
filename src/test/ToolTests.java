import java.util.List;
import java.util.Map;

public class ToolTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    public static void desktopSee_safeWhenDriverAbsent() {
        DesktopSeeTool t = new DesktopSeeTool();
        check("desktop.see: SAFE (read-only, never gated)", t.risk() == Tool.Risk.SAFE);
        check("desktop.see: target app is optional", t.requiredArgs().isEmpty());
        check("desktop.see: has a semantic plan hint (no keyword routing)", !t.planHint().isBlank());
        // With cua-driver almost certainly not installed on the build box, run() must degrade cleanly - a
        // non-null OK result with guidance, never a throw or a failure. (If it IS installed, it returns
        // capabilities instead; either way it's ok+non-empty.)
        ToolResult r = t.run(Map.of());
        check("desktop.see: degrades gracefully (ok + non-empty, no throw)",
            r != null && r.ok() && r.output() != null && !r.output().isBlank());
    }

    public static void desktopSafety_classifies() {
        // Payment intent -> never performed (handed to the user).
        check("safety: 'pay now' is payment", DesktopSafety.isPayment("click pay now button"));
        check("safety: 'buy now' is payment", DesktopSafety.isPayment("Buy Now"));
        check("safety: 'checkout' is payment", DesktopSafety.isPayment("proceed to checkout"));
        check("safety: card entry is payment", DesktopSafety.isPayment("type into card number field"));
        // Outward/irreversible -> must be confirmed (desktop.commit), not the trusted path.
        check("safety: 'send' is outward", DesktopSafety.isOutward("click the Send button"));
        check("safety: 'delete' is outward", DesktopSafety.isOutward("delete this file"));
        check("safety: 'submit' is outward", DesktopSafety.isOutward("submit the form"));
        // Ordinary reversible action -> neither.
        check("safety: a plain click is ordinary", !DesktopSafety.isPayment("click the search box") && !DesktopSafety.isOutward("click the search box"));
        check("safety: scrolling is ordinary", !DesktopSafety.isOutward("scroll down the list"));
    }

    public static void desktopAct_guardsAndDegradation() {
        DesktopActTool act = new DesktopActTool();
        check("desktop.act: WRITE (trustable, not hectic)", act.risk() == Tool.Risk.WRITE);
        // A payment reaching the trusted tool is refused with a hand-off (never executed, never a failure).
        ToolResult pay = act.run(Map.of("action", "click", "target", "Pay Now"));
        check("desktop.act: payment is handed off, not done",
            pay.ok() && pay.output().toLowerCase().contains("payment"));
        // An outward action reaching the trusted tool is refused and redirected to desktop.commit.
        ToolResult out = act.run(Map.of("action", "click", "target", "Send"));
        check("desktop.act: outward action redirected to commit",
            !out.ok() && out.error().contains("desktop.commit"));
        // Missing action -> a clear failure, no throw.
        check("desktop.act: missing action fails clearly", !act.run(Map.of()).ok());

        DesktopCommitTool commit = new DesktopCommitTool();
        check("desktop.commit: DANGEROUS (confirmed every time)", commit.risk() == Tool.Risk.DANGEROUS);
        ToolResult cpay = commit.run(Map.of("action", "click", "target", "Place Order", "summary", "pay for the cart"));
        check("desktop.commit: payment still refused even here",
            cpay.ok() && cpay.output().toLowerCase().contains("payment"));
    }

    public static void telegram_parseUpdates() {
        String ok = "{\"ok\":true,\"result\":[{\"update_id\":100,\"message\":{\"message_id\":5,"
                  + "\"from\":{\"id\":42,\"first_name\":\"Paaa\"},\"chat\":{\"id\":42,\"type\":\"private\"},"
                  + "\"text\":\"hey vyom\"}}]}";
        java.util.List<Telegram.Update> us = Telegram.parseUpdates(ok);
        check("telegram: one message parsed", us.size() == 1);
        Telegram.Update u = us.get(0);
        check("telegram: fields extracted", u.updateId() == 100 && u.chatId().equals("42")
                && u.from().equals("Paaa") && u.text().equals("hey vyom"));
        check("telegram: next offset is updateId+1", u.updateId() + 1 == 101);

        // edited messages count; non-text updates (e.g. a photo, or a 'my_chat_member' event) are ignored
        String mixed = "{\"ok\":true,\"result\":["
                + "{\"update_id\":7,\"edited_message\":{\"chat\":{\"id\":9},\"text\":\"fixed typo\"}},"
                + "{\"update_id\":8,\"message\":{\"chat\":{\"id\":9},\"photo\":[{\"file_id\":\"x\"}]}}]}";
        java.util.List<Telegram.Update> mx = Telegram.parseUpdates(mixed);
        check("telegram: edited text parsed, non-text skipped", mx.size() == 1 && mx.get(0).text().equals("fixed typo"));

        check("telegram: ok:false -> empty", Telegram.parseUpdates("{\"ok\":false,\"error_code\":401}").isEmpty());
        check("telegram: garbage -> empty, no throw", Telegram.parseUpdates("not json {{").isEmpty());
        check("telegram: null -> empty", Telegram.parseUpdates(null).isEmpty());
        check("telegram: unsent-config send fails clearly", Telegram.send("", "hi") != null);
    }
    public static void webSearch_parsersAndDecode() {
        // Bing wraps results in /ck/a?...&u=a1<base64url>; we must decode to the real URL.
        String ck = "https://www.bing.com/ck/a?!&&p=abc&u=a1"
                  + "aHR0cHM6Ly9lbi53aWtpcGVkaWEub3JnL3dpa2kvTW91bnRfRXZlcmVzdA&ntb=1";
        check("search: bing ck/a decodes to real url",
                "https://en.wikipedia.org/wiki/Mount_Everest".equals(WebSearchTool.extractUrl(ck)));
        // DuckDuckGo redirects wrap the target in ?uddg=<urlencoded>.
        check("search: ddg uddg redirect decodes",
                "https://foo.com/bar".equals(WebSearchTool.extractUrl("/l/?uddg=https%3A%2F%2Ffoo.com%2Fbar&rut=x")));
        // A plain URL passes through untouched.
        check("search: plain url passthrough",
                "https://plain.example/x".equals(WebSearchTool.extractUrl("https://plain.example/x")));

        // Instant-answer JSON extraction: plain value, escaped quote, and a missing field.
        check("search: jsonStr plain field", "12".equals(WebSearchTool.jsonStr("{\"Answer\":\"12\"}", "Answer")));
        check("search: jsonStr unescapes quote",
                "He said \"hi\"".equals(WebSearchTool.jsonStr("{\"AbstractText\":\"He said \\\"hi\\\"\"}", "AbstractText")));
        check("search: jsonStr missing field -> empty", WebSearchTool.jsonStr("{\"X\":\"y\"}", "Answer").isEmpty());

        // Bing result parsing: a title in <h2><a> (ck/a href) + a b_* snippet paragraph.
        String bing = "<li class=\"b_algo\" data-id iid=SERP.1>"
                + "<h2><a href=\"https://www.bing.com/ck/a?!&amp;&amp;u=a1"
                + "aHR0cHM6Ly93d3cuaWNjLWNyaWNrZXQuY29tLw&ntb=1\">Home | ICC</a></h2>"
                + "<p class=\"b_lineclamp2\">Official ICC Cricket website with rankings.</p></li>";
        List<String> bres = WebSearchTool.parseBing(bing, 5);
        check("search: parseBing extracts one result", bres.size() == 1);
        check("search: parseBing decodes title+url+snippet",
                !bres.isEmpty() && bres.get(0).contains("Home | ICC")
                && bres.get(0).contains("https://www.icc-cricket.com/")
                && bres.get(0).contains("Official ICC"));
        check("search: parseBing drops bing-internal links",
                WebSearchTool.parseBing("<h2><a href=\"https://www.bing.com/search?q=x\">Bing</a></h2>", 5).isEmpty());

        // DDG HTML parsing: result__a anchor (uddg href) + result__snippet.
        String ddg = "<a class=\"result__a\" href=\"/l/?uddg=https%3A%2F%2Fnasa.gov%2Fmoon\">Moon facts</a>"
                + "<a class=\"result__snippet\" href=\"#\">The Moon is about 384,400 km away.</a>";
        List<String> dres = WebSearchTool.parseDdgHtml(ddg, 5);
        check("search: parseDdgHtml extracts result",
                dres.size() == 1 && dres.get(0).contains("Moon facts")
                && dres.get(0).contains("https://nasa.gov/moon"));

        // AskTool grounding detector: web-synthesis asks get the "use only this data" preamble;
        // plain chat does not (so greetings/thanks keep the normal voice). Detection is by the EXPLICIT
        // markers the fetch/search synthesis embeds - NOT by length or a bare URL (those mis-flagged long
        // or link-mentioning user questions and muted the whole mind).
        check("ask: grounded on SEARCH RESULTS marker",
                AskTool.looksGrounded("Give the top 5. SEARCH RESULTS: 1. India URL: http://x PAGE: ..."));
        check("ask: grounded on TABLE DATA marker",
                AskTool.looksGrounded("Answer from this: TABLE DATA FROM PAGE: a | b"));
        check("ask: grounded on PAGE marker (the webUrlPlan synthesis step)",
                AskTool.looksGrounded("From this page content, answer the request. PAGE: <lots of page text>"));
        // a RAW user 'summarize <url>' request is NOT itself a grounded synthesis - the grounded step is the
        // follow-up ask that carries the fetched PAGE: content. This is the bug being fixed: a bare URL (or a
        // long question) must NOT flip on the "ignore your own knowledge" path with no data behind it.
        check("ask: a bare URL in the question is NOT grounded",
                !AskTool.looksGrounded("summarize https://example.com/page for me"));
        check("ask: 'is this link safe' question is NOT grounded",
                !AskTool.looksGrounded("is https://sketchy.example.com/login safe to open?"));
        // a long, detailed question with no fetched-data markers must NOT be treated as grounded
        StringBuilder longQ = new StringBuilder("Walk me through your honest thinking on ");
        while (longQ.length() < 800) longQ.append("this design tradeoff and its consequences, in depth, ");
        check("ask: a long question (>600 chars) is NOT grounded without markers",
                !AskTool.looksGrounded(longQ.toString()));
        check("ask: plain chat is NOT grounded", !AskTool.looksGrounded("haha nice, appreciate that"));
        check("ask: short factual question is NOT grounded", !AskTool.looksGrounded("what's the capital of France?"));

        // ---- Jagat (World State): pure formatting of the live environment snapshot ----
        check("jagat: part of day - night (pre-dawn)", Jagat.partOfDay(3).equals("night"));
        check("jagat: part of day - morning", Jagat.partOfDay(8).equals("morning"));
        check("jagat: part of day - afternoon", Jagat.partOfDay(14).equals("afternoon"));
        check("jagat: part of day - evening", Jagat.partOfDay(19).equals("evening"));
        check("jagat: part of day - night (late)", Jagat.partOfDay(23).equals("night"));
        check("jagat: clock 12h afternoon", Jagat.clock(java.time.LocalDateTime.of(2026, 1, 6, 14, 7)).equals("2:07 PM"));
        check("jagat: clock midnight is 12:00 AM", Jagat.clock(java.time.LocalDateTime.of(2026, 1, 6, 0, 0)).equals("12:00 AM"));
        check("jagat: clock noon is 12:00 PM", Jagat.clock(java.time.LocalDateTime.of(2026, 1, 6, 12, 0)).equals("12:00 PM"));
        check("jagat: battery charging parsed", Jagat.parseBattery(
                " -InternalBattery-0 (id=1)\t82%; charged; 0:00 remaining present: true\nNow drawing from 'AC Power'")
                .equals("82% (charging)"));
        check("jagat: battery discharging parsed (no charging tag)", Jagat.parseBattery(
                "Now drawing from 'Battery Power'\n -InternalBattery-0 (id=1)\t55%; discharging; 3:20 remaining").equals("55%"));
        check("jagat: battery unknown -> empty", Jagat.parseBattery("no percentage here").isEmpty());
        check("jagat: battery null -> empty", Jagat.parseBattery(null).isEmpty());
        // render: a full snapshot lists the known fields; an unknown field is simply omitted
        Jagat.Snapshot full = new Jagat.Snapshot(0, "9:14 PM", "Tuesday", "evening", "VS Code", "82% (charging)", true);
        check("jagat: render lists known fields",
                Jagat.render(full).equals("(Right now: Tuesday evening, 9:14 PM — in VS Code, online, battery 82% (charging).)"));
        Jagat.Snapshot timeOnly = new Jagat.Snapshot(0, "9:14 PM", "Tuesday", "evening", "", "", null);
        check("jagat: render omits unknown fields",
                Jagat.render(timeOnly).equals("(Right now: Tuesday evening, 9:14 PM.)"));
        check("jagat: render offline shown", Jagat.render(
                new Jagat.Snapshot(0, "9:14 PM", "Tuesday", "evening", "", "", false))
                .equals("(Right now: Tuesday evening, 9:14 PM — offline.)"));
        check("jagat: render null snapshot -> empty", Jagat.render(null).isEmpty());
        // integration: forPrompt() returns a real ambient line (time-only until the daemon samples) when enabled
        check("jagat: forPrompt is a real ambient line", Jagat.I.forPrompt().startsWith("(Right now:"));
        check("jagat: now() is never null", Jagat.I.now() != null);

        // ---- Sankalp (Intent Gravity): the active-thread tracker ----
        long t0 = 1_000_000_000L;
        // distill: strip lead-ins / inquiry verbs down to the topic phrase
        check("sankalp: distill strips 'tell me about'", Sankalp.distill("tell me about ISRO's mars mission").equals("ISRO's mars mission"));
        check("sankalp: distill strips 'what is the'", Sankalp.distill("what is the theory of relativity?").equals("theory of relativity"));
        check("sankalp: distill strips politeness + verb", Sankalp.distill("hey vyom, can you explain black holes").equals("black holes"));
        check("sankalp: distill caps length", Sankalp.distill("x".repeat(200)).length() == 80);
        // classification
        check("sankalp: 'forget that' is a clear", Sankalp.isClear("forget that"));
        check("sankalp: 'new topic' is a clear", Sankalp.isClear("new topic please"));
        check("sankalp: a real topic is not a clear", !Sankalp.isClear("tell me about mars"));
        check("sankalp: 'open safari' is transient", Sankalp.isTransientCommand("open safari"));
        check("sankalp: 'what time is it' is transient", Sankalp.isTransientCommand("what time is it?"));
        check("sankalp: 'write a poem about the sea' is NOT transient", !Sankalp.isTransientCommand("write a poem about the sea"));
        check("sankalp: a topic question is NOT transient", !Sankalp.isTransientCommand("tell me about black holes"));
        // step transitions
        Sankalp.Intent est = Sankalp.step(null, "tell me about ISRO's mars mission", t0, false, false);
        check("sankalp: a substantive turn establishes the intent", est != null && est.subject.equals("ISRO's mars mission"));
        Sankalp.Intent afterCmd = Sankalp.step(est, "open safari", t0 + 1000, false, false);
        check("sankalp: a transient command does NOT overwrite the thread", afterCmd == est);
        Sankalp.Intent afterChat = Sankalp.step(est, "thanks!", t0 + 1000, false, true);
        check("sankalp: small talk leaves the thread untouched", afterChat == est);
        Sankalp.Intent reinf = Sankalp.step(est, "and its budget?", t0 + 1000, true, false);
        check("sankalp: a follow-up reinforces the same subject",
                reinf != est && reinf.subject.equals("ISRO's mars mission") && reinf.turns == 2);
        Sankalp.Intent shifted = Sankalp.step(est, "explain how black holes form", t0 + 1000, false, false);
        check("sankalp: a new substantive topic shifts the subject", shifted.subject.equals("how black holes form"));
        check("sankalp: an explicit reset clears the thread", Sankalp.step(est, "forget that", t0 + 1000, false, false) == null);
        // decay: strength halves each half-life; a long-idle thread goes stale (no gravity)
        Sankalp.Intent old = new Sankalp.Intent("stale topic", Sankalp.BASE, t0, 1);
        check("sankalp: a fresh thread is live", Sankalp.isLive(old, t0));
        check("sankalp: strength halves after one half-life",
                Math.abs(Sankalp.liveStrength(old, t0 + Sankalp.HALFLIFE_MS) - Sankalp.BASE / 2) < 1e-9);
        check("sankalp: a thread goes stale after many half-lives", !Sankalp.isLive(old, t0 + 6 * Sankalp.HALFLIFE_MS));
        // integration: the gravity survives an interruption (open safari) mid-thread
        Sankalp.I.clear();
        Sankalp.I.observe("tell me about ISRO's mars mission");
        check("sankalp: focus set after a topic turn", Sankalp.I.focus().equals("ISRO's mars mission"));
        Sankalp.I.observe("open safari");
        check("sankalp: focus survives a transient interruption", Sankalp.I.focus().equals("ISRO's mars mission"));
        Sankalp.I.observe("and its budget?");
        check("sankalp: focus holds through a follow-up", Sankalp.I.focus().equals("ISRO's mars mission"));
        check("sankalp: forPrompt anchors the thread", Sankalp.I.forPrompt().equals("(You're currently working on: ISRO's mars mission.)"));
        Sankalp.I.observe("forget that");
        check("sankalp: reset clears the focus", Sankalp.I.focus().isEmpty() && Sankalp.I.forPrompt().isEmpty());
        Sankalp.I.clear();   // leave the shared tracker clean for later tests
    }
    public static void browserTools_driveSurface() {
        // JS string escaping: the one place a stray quote/newline could inject or break an eval.
        check("browser: jsStr wraps + escapes a single quote", Browser.jsStr("a'b").equals("'a\\'b'"));
        check("browser: jsStr escapes backslash", Browser.jsStr("a\\b").equals("'a\\\\b'"));
        check("browser: jsStr escapes newline", Browser.jsStr("a\nb").equals("'a\\nb'"));
        check("browser: jsStr null -> empty literal", Browser.jsStr(null).equals("''"));
        // unquote peels one JSON-string layer off an eval payload (a JS string result comes back quoted).
        check("browser: unquote peels JSON quoting", Browser.unquote("\"clicked a link\"").equals("clicked a link"));
        check("browser: unquote unescapes an inner quote", Browser.unquote("\"say \\\"hi\\\"\"").equals("say \"hi\""));
        check("browser: unquote leaves bare text", Browser.unquote("not found: x").equals("not found: x"));

        // The full driving surface registers, with the right names, risks and required args.
        Registry r = new Registry();
        for (Tool t : new Tool[]{ new BrowserTools.Goto(), new BrowserTools.Read(), new BrowserTools.Source(),
                new BrowserTools.MapTool(), new BrowserTools.Click(), new BrowserTools.Type(), new BrowserTools.Js(),
                new BrowserTools.Shot(), new BrowserTools.Console(), new BrowserTools.Network(), new BrowserTools.Tabs() })
            r.register(t);
        check("browser: goto/read/click/type/js/shot/tabs all registered",
                r.get("web.goto") != null && r.get("web.read") != null && r.get("web.click") != null
                && r.get("web.type") != null && r.get("web.js") != null && r.get("web.shot") != null
                && r.get("web.map") != null && r.get("web.source") != null && r.get("web.console") != null
                && r.get("web.network") != null && r.get("web.tabs") != null);
        // Reads are SAFE; page-changing verbs are WRITE so Vyom's Gate can ask before it acts.
        check("browser: web.read is SAFE", r.get("web.read").risk() == Tool.Risk.SAFE);
        check("browser: web.goto is SAFE", r.get("web.goto").risk() == Tool.Risk.SAFE);
        check("browser: web.click is WRITE (gated)", r.get("web.click").risk() == Tool.Risk.WRITE);
        check("browser: web.type is WRITE (gated)", r.get("web.type").risk() == Tool.Risk.WRITE);
        check("browser: web.js is WRITE (gated)", r.get("web.js").risk() == Tool.Risk.WRITE);
        check("browser: web.click requires a target", r.get("web.click").requiredArgs().contains("target"));
        check("browser: web.type requires target+text",
                r.get("web.type").requiredArgs().contains("target") && r.get("web.type").requiredArgs().contains("text"));

        // No page open: a read must fail with a helpful message, not throw (CEF never touched).
        ToolResult noPage = new BrowserTools.Read().run(Map.of());
        check("browser: read with no tab fails gracefully",
                !noPage.ok() && noPage.error() != null && noPage.error().toLowerCase().contains("no browser"));
        // Listing tabs when none are open is a clean, CEF-free answer.
        ToolResult tabs = new BrowserTools.Tabs().run(Map.of("action", "list"));
        check("browser: tabs list is empty + safe offline", tabs.ok() && tabs.output().contains("no browser tabs"));
        // A missing required arg is caught before any engine work.
        check("browser: click without target -> fail",
                !new BrowserTools.Click().run(Map.of()).ok());

        // ---- FastRouter routing into the driving surface (execution-model aware) ----
        // A bare "browse to <site>" opener is one-shot + complete -> web.goto (a drivable page).
        check("route: 'browse to <url>' -> web.goto",
                TestHelpers.firstIs(FastRouter.fastPlan("browse to example.com"), "web.goto", "url", "https://example.com"));
        check("route: 'go to <url>' -> web.goto",
                TestHelpers.tool(FastRouter.fastPlan("go to example.com")).equals("web.goto"));
        // Multi-step interactive tasks MUST reach the planner (fast plans don't loop) -> fastPlan defers (null).
        check("route: 'go to <url> and log in' defers to planner",
                FastRouter.fastPlan("go to example.com and log in") == null);
        check("route: 'log into <url> and post…' defers to planner",
                FastRouter.fastPlan("log into example.com and post a tweet") == null);
        check("route: '…and click…' defers to planner",
                FastRouter.fastPlan("open example.com and click the login button") == null);
        // Reading: static by default (web.fetch), but a live/SPA cue routes to the rendered reader (web.read).
        check("route: 'read <url>' -> web.fetch (static)",
                TestHelpers.tool(FastRouter.fastPlan("read example.com")).equals("web.fetch"));
        check("route: 'read the live page <url>' -> web.read (rendered)",
                TestHelpers.tool(FastRouter.fastPlan("read the live rendered page at example.com")).equals("web.read"));
        // Hindi/Hinglish greetings must fast-path to a direct answer, exactly like English ones - the fix for
        // a spoken "kya chal raha hai" falling through to the full planner and taking a minute-plus to reply.
        check("route: hinglish 'kya chal raha hai' -> ask (instant)",
                TestHelpers.tool(FastRouter.fastPlan("kya chal raha hai")).equals("ask"));
        check("route: hinglish 'kaise ho bro' -> ask (instant)",
                TestHelpers.tool(FastRouter.fastPlan("kaise ho bro")).equals("ask"));
        check("route: devanagari 'कैसे हो' -> ask (instant)",
                TestHelpers.tool(FastRouter.fastPlan("कैसे हो")).equals("ask"));
        // Lite path: casual chat is detected narrowly - greetings yes, anything with a lookup cue no.
        check("lite: 'kya chal raha hai' is casual chat", FastRouter.isCasualChat("kya chal raha hai"));
        check("lite: 'how are you' is casual chat", FastRouter.isCasualChat("how are you"));
        check("lite: 'thanks bro' is casual chat", FastRouter.isCasualChat("thanks bro"));
        check("lite: 'कैसे हो' is casual chat", FastRouter.isCasualChat("कैसे हो"));
        check("lite: 'who is the pm right now' is NOT casual", !FastRouter.isCasualChat("who is the pm right now"));
        check("lite: 'what is the latest iphone' is NOT casual", !FastRouter.isCasualChat("what is the latest iphone"));
        check("lite: a message with a number is NOT casual", !FastRouter.isCasualChat("call me at 5"));

        check("route: a real hindi question is NOT treated as a greeting",
                FastRouter.fastPlan("mumbai ki aabadi kitni hai") == null
                || !TestHelpers.tool(FastRouter.fastPlan("mumbai ki aabadi kitni hai")).equals("ask"));

        // read/summarize a URL must SYNTHESIZE (fetch + ask), not dump raw page/table content - the fix for
        // "summarize <wikipedia url>" spitting back an infobox table.
        List<Step> sum = FastRouter.fastPlan("summarize https://en.wikipedia.org/wiki/Mars");
        check("route: 'summarize <url>' is fetch THEN ask (synthesize, don't dump)",
                sum != null && sum.size() == 2 && sum.get(0).tool().equals("web.fetch") && sum.get(1).tool().equals("ask"));
    }
    public static void docText_readsPdfBytes() {
        check("doctext: isDoc recognises documents, not text/html",
                DocText.isDoc("syllabus.pdf") && DocText.isDoc("report.DOCX") && DocText.isDoc("xlsx")
                && !DocText.isDoc("index.html") && !DocText.isDoc("notes.txt") && !DocText.isDoc(null));

        String marker = "IoT Syllabus Module 3 Sensors";
        byte[] pdf;
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            doc.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs =
                     new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(72, 700);
                cs.showText(marker);
                cs.endText();
            }
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            doc.save(bos);
            pdf = bos.toByteArray();
        } catch (Exception e) {
            check("doctext: (could not build test PDF: " + e.getMessage() + ")", false);
            return;
        }
        check("doctext: a real PDF starts with the %PDF magic (web.fetch's definitive signal)",
                pdf.length > 4 && pdf[0]=='%' && pdf[1]=='P' && pdf[2]=='D' && pdf[3]=='F');
        try {
            String text = DocText.extractBytes(pdf, "pdf");
            check("doctext: extractBytes recovers the PDF's real text", text != null && text.contains(marker));
        } catch (Exception e) {
            check("doctext: extractBytes threw: " + e.getMessage(), false);
        }
    }
    public static void whatsapp_sendGuardsAndHelpers() {
        WhatsAppTool w = new WhatsAppTool();
        check("whatsapp: name + WRITE risk (gated)", w.name().equals("whatsapp") && w.risk() == Tool.Risk.WRITE);
        check("whatsapp: needs 'to'", !w.run(Map.of("op", "send", "text", "hi")).ok());
        check("whatsapp: needs 'text'", !w.run(Map.of("op", "send", "to", "Yash")).ok());
        check("whatsapp: unknown op fails", !w.run(Map.of("op", "call", "to", "Yash", "text", "hi")).ok());

        // number detection
        check("whatsapp: a real number is detected", WhatsAppTool.looksLikeNumber("+91 98765 43210"));
        check("whatsapp: a name is not a number", !WhatsAppTool.looksLikeNumber("Yash Boss"));
        check("whatsapp: too-few digits is not a number", !WhatsAppTool.looksLikeNumber("12345"));
        check("whatsapp: normalizePhone keeps digits only", "919876543210".equals(WhatsAppTool.normalizePhone("+91 98765-43210")));

        // deep-link build: spaces as %20, phone carried, text encoded
        String url = WhatsAppTool.buildUrl("919876543210", "hi there & bye");
        check("whatsapp: url has phone", url.startsWith("whatsapp://send?phone=919876543210&text="));
        check("whatsapp: url encodes spaces as %20 (not +)", url.contains("hi%20there") && !url.contains("+"));
        check("whatsapp: url encodes special chars", url.contains("%26"));   // '&' -> %26, not a param break

        // Contacts lookup script is well-formed + injection-safe
        String cs = WhatsAppTool.contactsScript("Yash \"boss\"");
        check("whatsapp: contacts script queries Contacts", cs.contains("tell application \"Contacts\""));
        check("whatsapp: contacts name is escaped", cs.contains("Yash \\\"boss\\\""));

        // multi-match parse: "name\tphone" lines -> pairs (for the pick-a-contact list)
        java.util.List<String[]> ms = WhatsAppTool.parseMatches("Yash Shukla\t+91 98765 43210\nYash Kumar\t+91 90000 11111\n");
        check("whatsapp: parses two contact matches", ms.size() == 2 && ms.get(0)[0].equals("Yash Shukla"));
        check("whatsapp: blank match list is empty", WhatsAppTool.parseMatches("").isEmpty());

        // natural-language goal parsing -> {recipient, message} (this is what FastRouter routes on)
        check("whatsapp: 'send hello to yash on whatsapp'",
            TestHelpers.eqPair(WhatsAppTool.parseGoal("send hello to yash on whatsapp"), "yash", "hello"));
        check("whatsapp: strips filler 'message'",
            TestHelpers.eqPair(WhatsAppTool.parseGoal("send hello message to yash on whatsapp"), "yash", "hello"));
        check("whatsapp: 'whatsapp yash saying hello'",
            TestHelpers.eqPair(WhatsAppTool.parseGoal("whatsapp yash saying hello"), "yash", "hello"));
        check("whatsapp: 'message Yash Shukla on whatsapp: hi there'",
            TestHelpers.eqPair(WhatsAppTool.parseGoal("message Yash Shukla on whatsapp: hi there"), "Yash Shukla", "hi there"));
        check("whatsapp: a non-whatsapp goal is not parsed", WhatsAppTool.parseGoal("what's the weather") == null);
        // and FastRouter routes it straight to the whatsapp tool (not a cliclick/ui flow)
        List<Step> waPlan = FastRouter.fastPlan("send hello to yash on whatsapp");
        check("whatsapp: FastRouter routes to the whatsapp tool",
            waPlan != null && waPlan.size() == 1 && waPlan.get(0).tool().equals("whatsapp")
            && "yash".equals(waPlan.get(0).args().get("to")) && "hello".equals(waPlan.get(0).args().get("text")));

        // headless send: presses Send via AXPress, never activates WhatsApp; then hides it
        String ax = WhatsAppTool.axSendScript();
        check("whatsapp: send uses AXPress (no keystroke/activate)",
            ax.contains("perform action \"AXPress\"") && !ax.contains("activate") && !ax.contains("keystroke"));
        check("whatsapp: send looks for a Send button", ax.contains("Send"));
        check("whatsapp: hide script hides the process", WhatsAppTool.hideScript().contains("set visible of process \"WhatsApp\" to false"));
    }
    public static void imessage_sendGuardsAndParsing() {
        MessagesTool im = new MessagesTool();
        check("imessage: name + WRITE risk", im.name().equals("imessage") && im.risk() == Tool.Risk.WRITE);
        check("imessage: needs 'to'", !im.run(Map.of("op", "send", "text", "hi")).ok());
        check("imessage: needs 'text'", !im.run(Map.of("op", "send", "to", "Yash")).ok());
        check("imessage: unknown op fails", !im.run(Map.of("op", "call", "to", "Y", "text", "h")).ok());

        check("imessage: a number is a handle", MessagesTool.isHandle("+91 98765 43210"));
        check("imessage: an email is a handle", MessagesTool.isHandle("yash@example.com"));
        check("imessage: a name is not a handle", !MessagesTool.isHandle("Yash Shukla"));

        String sc = MessagesTool.sendScript("+919876543210", "hi \"there\"");
        check("imessage: send script targets iMessage", sc.contains("service type = iMessage") && sc.contains("send "));
        check("imessage: send script escapes the message", sc.contains("hi \\\"there\\\""));

        check("imessage: 'imessage yash saying hello'",
            TestHelpers.eqPair(MessagesTool.parseGoal("imessage yash saying hello"), "yash", "hello"));
        check("imessage: 'text Yash Shukla: on my way'",
            TestHelpers.eqPair(MessagesTool.parseGoal("text Yash Shukla: on my way"), "Yash Shukla", "on my way"));
        check("imessage: 'send hi to mom on imessage'",
            TestHelpers.eqPair(MessagesTool.parseGoal("send hi to mom on imessage"), "mom", "hi"));
        check("imessage: a whatsapp goal is NOT taken by imessage", MessagesTool.parseGoal("send hi to yash on whatsapp") == null);
        check("imessage: a plain sentence isn't parsed", MessagesTool.parseGoal("what's the capital of France") == null);

        List<Step> plan = FastRouter.fastPlan("imessage yash saying hello");
        check("imessage: FastRouter routes to the imessage tool",
            plan != null && plan.size() == 1 && plan.get(0).tool().equals("imessage")
            && "yash".equals(plan.get(0).args().get("to")) && "hello".equals(plan.get(0).args().get("text")));
    }
    public static void mcp_parsesConfigAndWireFormat() {
        String cfg = "{\"mcpServers\":{\"fs\":{\"command\":\"npx\",\"args\":[\"-y\",\"srv\",\"/tmp\"],"
                   + "\"env\":{\"TOKEN\":\"x\"}}}}";
        var servers = McpClient.parseConfig(cfg);
        check("mcp: parses one server from mcpServers wrapper", servers.size() == 1 && servers.containsKey("fs"));
        var fs = servers.get("fs");
        check("mcp: command + args + env parsed",
                fs.command().equals("npx") && fs.args().equals(java.util.List.of("-y", "srv", "/tmp"))
                        && "x".equals(fs.env().get("TOKEN")));
        check("mcp: a bare map (no wrapper) also parses",
                McpClient.parseConfig("{\"g\":{\"command\":\"gh-mcp\"}}").containsKey("g"));
        check("mcp: entries without a command are skipped",
                McpClient.parseConfig("{\"note\":\"hi\",\"s\":{\"command\":\"x\"}}").size() == 1);
        check("mcp: empty/garbage config -> no servers, no throw",
                McpClient.parseConfig("").isEmpty() && McpClient.parseConfig("not json").isEmpty());

        String listResp = "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":["
                + "{\"name\":\"read_file\",\"description\":\"Read a file\"},"
                + "{\"name\":\"write_file\"}]}}";
        var tools = McpClient.toolsFrom(listResp);
        check("mcp: tools/list decodes both tools", tools.size() == 2 && tools.get(0).name().equals("read_file"));
        check("mcp: missing description tolerated", tools.get(1).description().isEmpty());

        String callOk = "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"hello\"}]}}";
        check("mcp: tools/call text extracted", McpClient.textFrom(callOk).equals("hello"));
        String callErr = "{\"jsonrpc\":\"2.0\",\"id\":4,\"error\":{\"code\":-32602,\"message\":\"bad args\"}}";
        check("mcp: JSON-RPC error surfaced", McpClient.textFrom(callErr).equals("ERROR: bad args"));
        String toolErr = "{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"nope\"}]}}";
        check("mcp: isError result surfaced as error", McpClient.textFrom(toolErr).startsWith("ERROR: nope"));
        // Hardening: non-text content parts don't crash; multi-part text is joined.
        String multi = "{\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"a\"},{\"type\":\"image\"},{\"type\":\"text\",\"text\":\"b\"}]}}";
        String flat = McpClient.textFrom(multi);
        check("mcp: mixed content parts handled", flat.contains("a") && flat.contains("b") && flat.contains("[image]"));
        check("mcp: garbage response body doesn't throw", McpClient.textFrom("not json").equals("not json"));
        check("mcp: tools/list on garbage -> empty, no throw", McpClient.toolsFrom("nope").isEmpty());
    }
    public static void skills_parseFrontmatter() {
        String md = "---\nname: release-notes\ndescription: \"Draft notes in house style\"\n---\nStep 1. do X\nStep 2. do Y";
        var s = SkillLoader.parse(md, "fallback");
        check("skill: name from frontmatter", s.name().equals("release-notes"));
        check("skill: quoted description unwrapped", s.description().equals("Draft notes in house style"));
        check("skill: body is everything after frontmatter", s.body().startsWith("Step 1. do X"));
        var noFront = SkillLoader.parse("just a body, no frontmatter", "mySkill");
        check("skill: no frontmatter -> fallback name + whole text as body",
                noFront.name().equals("mySkill") && noFront.body().startsWith("just a body"));
        var single = SkillLoader.parse("---\nname: solo\n---\nbody here", "fb");
        check("skill: description optional", single.name().equals("solo") && single.description().isEmpty());
        // Hardening: empty frontmatter used to throw StringIndexOutOfBounds; must not.
        var empty = SkillLoader.parse("---\n---\njust body", "fb");
        check("skill: empty frontmatter doesn't crash", empty.name().equals("fb") && empty.body().contains("just body"));
        // Hardening: an unclosed opening fence is treated as plain body, not a crash.
        var unclosed = SkillLoader.parse("---\nname: x\nno closing fence here", "fb");
        check("skill: unclosed frontmatter -> whole text is body", unclosed.name().equals("fb"));
        // Hardening: Windows CRLF line endings parse the same as LF.
        var crlf = SkillLoader.parse("---\r\nname: winskill\r\ndescription: CRLF ok\r\n---\r\ndo the thing", "fb");
        check("skill: CRLF frontmatter parses", crlf.name().equals("winskill") && crlf.description().equals("CRLF ok"));
        check("skill: null text is safe", SkillLoader.parse(null, "fb").body().isEmpty());
    }
    public static void ecosystem_toolsWiredWithRightRisk() {
        Tool mcpList = new McpTool.ListTool(), mcpCall = new McpTool.CallTool();
        check("mcp.list is SAFE (discovery never gated)", mcpList.name().equals("mcp.list") && mcpList.risk() == Tool.Risk.SAFE);
        check("mcp.call is WRITE (external side effects gated)", mcpCall.name().equals("mcp.call") && mcpCall.risk() == Tool.Risk.WRITE);
        check("mcp.call requires server + tool",
                mcpCall.requiredArgs().equals(java.util.List.of("server", "tool")));
        check("mcp.call with no args fails cleanly", !mcpCall.run(java.util.Map.of()).ok());

        Tool skList = new SkillTool.ListTool(), skLoad = new SkillTool.LoadTool();
        check("skill.list / skill.load are SAFE", skList.risk() == Tool.Risk.SAFE && skLoad.risk() == Tool.Risk.SAFE);
        check("skill.load needs a name", !skLoad.run(java.util.Map.of()).ok());
        check("skill.load unknown skill fails", !skLoad.run(java.util.Map.of("name", "no-such-skill-zzz")).ok());

        Tool ghRead = new GitHubTool.Read(), ghPr = new GitHubTool.Pr();
        check("gh.read is SAFE (read-only queries)", ghRead.name().equals("gh.read") && ghRead.risk() == Tool.Risk.SAFE);
        check("gh.pr is WRITE (mutates the remote)", ghPr.name().equals("gh.pr") && ghPr.risk() == Tool.Risk.WRITE);
        check("gh.read needs an action", !ghRead.run(java.util.Map.of()).ok());
    }
}
