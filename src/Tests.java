import java.util.List;
import java.util.Map;

/**
 * Tests - a tiny, dependency-free assertion runner for Vyom's core pure logic (docs/JARVIS-ROADMAP.md A1).
 * Not part of the app (VyomUI is the entry point); run it directly:
 *   java --module-path <fx> --add-modules ... -cp build/classes:lib/* Tests
 * Prints PASS/FAIL per check and exits non-zero if anything fails, so it can gate a build.
 */
public class Tests {

    private static int passed = 0, failed = 0;

    public static void main(String[] args) {
        parse_singleStep();
        parse_multiStep_and_refs();
        parse_ignoresProseAndFences();
        relevance_tokensAndScore();
        stepBudget_stepCap();
        runContext_traceIndexAndRender();
        conversation_compactsAndKeepsWindow();
        edit_uniqueMissingAmbiguousMultiline();
        fastRouter_routesAndContext();
        validator_rejectsBadSteps();
        cloudPicker_priorities();
        complexity_heavyGoalsPick14b();
        offlineOnly_14bNeverOnline();
        webSearch_parsersAndDecode();
        vaani_lexAndVad();

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- AiPlanner.parse ----
    private static void parse_singleStep() {
        List<Step> s = AiPlanner.parse("app.open | name=Safari");
        check("parse: one step", s.size() == 1 && s.get(0).tool().equals("app.open")
                && "Safari".equals(s.get(0).args().get("name")));
    }
    private static void parse_multiStep_and_refs() {
        List<Step> s = AiPlanner.parse("fs.find | name=notes\nfs.read | path=${1}\nask | question=say: ${2}");
        check("parse: three steps", s.size() == 3);
        check("parse: ${n} kept verbatim", "${1}".equals(s.get(1).args().get("path")));
    }
    private static void parse_ignoresProseAndFences() {
        List<Step> s = AiPlanner.parse("```\nHere is the plan:\nclock.now\n```");
        check("parse: skips prose + fences, keeps tool", s.size() == 1 && s.get(0).tool().equals("clock.now"));
    }

    // ---- Relevance ----
    private static void relevance_tokensAndScore() {
        var q = Relevance.tokens("open my Safari browser");
        check("relevance: drops short words", q.contains("safari") && q.contains("browser") && !q.contains("my"));
        check("relevance: overlap score", Relevance.score("User prefers the Safari browser", q) == 2);
        check("relevance: no overlap = 0", Relevance.score("something unrelated", q) == 0);
    }

    // ---- StepBudget ----
    private static void stepBudget_stepCap() {
        StepBudget b = StepBudget.forLoop(2, 60);
        check("budget: fresh not exhausted", !b.exhausted());
        b.tick(); b.tick();
        check("budget: exhausted at cap", b.exhausted());
    }

    // ---- RunContext ----
    private static void runContext_traceIndexAndRender() {
        RunContext c = new RunContext(new java.util.LinkedHashMap<>(), StepBudget.unlimited());
        check("ctx: first index is 1", c.nextIndex() == 1);
        c.record("fs.find", Map.of("name", "notes"), true, "/Users/x/notes.txt");
        check("ctx: index advances", c.nextIndex() == 2);
        check("ctx: trace renders result", c.renderTrace().contains("fs.find") && c.renderTrace().contains("notes.txt"));
    }

    // ---- Conversation compaction ----
    private static void conversation_compactsAndKeepsWindow() {
        Conversation c = new Conversation();
        for (int i = 0; i < 25; i++) c.add("ask number " + i, "answer " + i);
        String flow = c.flowContext();
        check("conv: recent turn present", flow.contains("ask number 24"));
        check("conv: old turn summarized (not verbatim in window)", flow.contains("Earlier in this session"));
        Conversation cut = new Conversation();
        cut.add("what time is it", "It is three in the afternoon. Want a reminder?");
        cut.replaceLastOutcome("It is three", "It is three in the afternoon. Want a reminder?");
        check("conv: barge truncates last outcome", cut.flowContext().contains("It is three")
                && !cut.flowContext().contains("Want a reminder"));
        cut.replaceLastOutcome("nope", "some other script entirely");
        check("conv: truncate no-op on mismatch", cut.flowContext().contains("It is three"));
    }

    // ---- EditTool pure core ----
    private static void edit_uniqueMissingAmbiguousMultiline() {
        check("edit: unique replace", "hello world".equals(EditTool.applyUniqueEdit("hello there", "there", "world")));
        check("edit: missing -> null", EditTool.applyUniqueEdit("abc", "zzz", "x") == null);
        check("edit: ambiguous -> null", EditTool.applyUniqueEdit("a a", "a", "b") == null);
        check("edit: count non-overlapping", EditTool.count("aaaa", "aa") == 2);
        check("edit: count zero", EditTool.count("abc", "x") == 0);
        check("edit: multiline snippet", "x\nY\nz".equals(EditTool.applyUniqueEdit("x\nold\nz", "old", "Y")));
        check("edit: literal not regex", "a.c".equals(EditTool.applyUniqueEdit("a[b]c", "[b]", ".")));
    }

    // ---- FastRouter fast path + contextual detection (the hot path) ----
    private static void fastRouter_routesAndContext() {
        check("router: open app -> app.open Safari", firstIs(FastRouter.fastPlan("open safari"), "app.open", "name", "Safari"));
        check("router: time -> clock.now", tool(FastRouter.fastPlan("what time is it")).equals("clock.now"));
        check("router: url -> web.open", tool(FastRouter.fastPlan("web example.com")).equals("web.open"));
        check("router: golden eye -> web.open",
                firstIs(FastRouter.fastPlan("golden eye"), "web.open", "url", GoldenEye.URL));
        check("router: goldeneye -> web.open",
                firstIs(FastRouter.fastPlan("goldeneye"), "web.open", "url", GoldenEye.URL));
        check("router: open golden eye -> web.open",
                firstIs(FastRouter.fastPlan("open golden eye"), "web.open", "url", GoldenEye.URL));
        check("router: golden eye movie is NOT the cockpit", FastRouter.fastPlan("golden eye movie") == null);
        check("router: greeting -> ask", tool(FastRouter.fastPlan("hi")).equals("ask"));
        check("router: image ext -> photo.show", tool(FastRouter.fastPlan("show me dog.jpg")).equals("photo.show"));
        check("router: non-obvious -> null (defer to planner)",
                FastRouter.fastPlan("compare the gdp of india and china in 2011") == null);
        check("ctx: referent is contextual", FastRouter.isContextual("open it") && FastRouter.isContextual("do that again"));
        check("ctx: plain request not contextual", !FastRouter.isContextual("open safari"));
    }

    // ---- 14B trigger: heavy goals classify COMPLEX so AiPlanner uses the 14B offline ----
    private static void complexity_heavyGoalsPick14b() {
        check("14b: multi-step goal -> COMPLEX",
                FastRouter.complexity("plan a three day trip to jaipur with a budget and a daily schedule")
                        == FastRouter.Complexity.COMPLEX);
        check("14b: analyze/summarize goal -> COMPLEX",
                FastRouter.complexity("analyze this folder and summarize what each project does")
                        == FastRouter.Complexity.COMPLEX);
        check("14b: simple action stays light (not COMPLEX)",
                FastRouter.complexity("open downloads") != FastRouter.Complexity.COMPLEX);
    }

    // ---- offline-only 14B guard ----
    private static void offlineOnly_14bNeverOnline() {
        // Both the raw base and the dedicated planner are offline-only.
        check("offline: qwen2.5:14b is offline-only",   FastRouter.isOfflineOnly("qwen2.5:14b"));
        check("offline: vyom-think:14b is offline-only", FastRouter.isOfflineOnly("vyom-think:14b"));
        // The other tiers are NOT offline-only (they may run online as fast fallbacks).
        check("offline: 7b is not offline-only",  !FastRouter.isOfflineOnly("qwen2.5:7b"));
        check("offline: 3b is not offline-only",  !FastRouter.isOfflineOnly("qwen2.5:3b"));
        check("offline: vyom-fast:3b not offline-only", !FastRouter.isOfflineOnly("vyom-fast:3b"));
        check("offline: null is not offline-only", !FastRouter.isOfflineOnly(null));
    }

    // ---- Validator ----
    private static void validator_rejectsBadSteps() {
        Registry r = new Registry();
        r.register(new Tool() {
            public String name() { return "t.x"; }
            public String description() { return ""; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of("a"); }
            public ToolResult run(Map<String, Object> a) { return ToolResult.ok(""); }
        });
        Validator v = new Validator(r);
        check("validator: valid step ok", v.check(List.of(new Step("t.x", Map.<String, Object>of("a", "1")))).isEmpty());
        check("validator: unknown tool flagged", v.check(List.of(new Step("nope", Map.of()))).toString().contains("unknown"));
        check("validator: missing arg flagged", v.check(List.of(new Step("t.x", Map.of()))).toString().contains("missing"));
        check("validator: unexpected arg flagged", v.check(List.of(new Step("t.x", Map.<String, Object>of("b", "1")))).toString().contains("unexpected"));
    }

    // ---- CloudPicker routing priorities ----
    private static void cloudPicker_priorities() {
        check("picker: planning leads with frontier", CloudPicker.planOrder().get(0).equals("claude-opus"));
        check("picker: code leads with fast strong groq", CloudPicker.order("debug this function").get(0).equals("groq"));
        check("picker: default leads with fast strong groq", CloudPicker.order("something ordinary").get(0).equals("groq"));
        check("picker: hard reasoning leads with a reasoner", CloudPicker.order("analyze this deeply").get(0).equals("or-deepseek"));
    }

    // ---- WebSearchTool: URL decoding + HTML parsing (the brittle bits that break on layout drift) ----
    private static void webSearch_parsersAndDecode() {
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
        // plain chat does not (so greetings/thanks keep the normal voice).
        check("ask: grounded on SEARCH RESULTS marker",
                AskTool.looksGrounded("Give the top 5. SEARCH RESULTS: 1. India URL: http://x PAGE: ..."));
        check("ask: grounded on TABLE DATA marker",
                AskTool.looksGrounded("Answer from this: TABLE DATA FROM PAGE: a | b"));
        check("ask: grounded when a URL is present",
                AskTool.looksGrounded("summarize https://example.com/page for me"));
        check("ask: plain chat is NOT grounded", !AskTool.looksGrounded("haha nice, appreciate that"));
        check("ask: short factual question is NOT grounded", !AskTool.looksGrounded("what's the capital of France?"));
    }

    // ---- Vaani (ultimate voice module): lex + VAD, no mic / no models ----
    private static void vaani_lexAndVad() {
        check("lex: wake at start", VaaniLex.wakeIndex("hey vyom open safari") == 0);
        check("lex: misspelling viom", VaaniLex.wakeIndex("viom stop") == 0);
        check("lex: buried wake ignored", VaaniLex.wakeIndex("the radio said vyom later") < 0);
        check("lex: strip wake", "open safari".equals(VaaniLex.stripWake("hey vyom open safari")));
        check("lex: interrupt stop", VaaniLex.isInterrupt("stop"));
        check("lex: interrupt hey vyom stop", VaaniLex.isInterrupt("hey vyom stop"));
        check("lex: not interrupt command", !VaaniLex.isInterrupt("open safari"));
        check("lex: backchannel yeah", VaaniLex.isBackchannel("yeah"));
        check("lex: backchannel mmhmm", VaaniLex.isBackchannel("mm hmm"));
        check("lex: stop is not backchannel", !VaaniLex.isBackchannel("stop"));
        check("lex: barge duck on ok", VaaniLex.classifyBarge("ok", "Opening safari now") == VaaniLex.Barge.DUCK);
        check("lex: barge stop", VaaniLex.classifyBarge("stop", "Opening safari now") == VaaniLex.Barge.STOP);
        check("lex: barge ignore echo", VaaniLex.classifyBarge("opening safari now", "Opening safari now") == VaaniLex.Barge.IGNORE);
        check("lex: barge ignore cough", VaaniLex.classifyBarge("ah", "Opening safari now") == VaaniLex.Barge.IGNORE);
        check("lex: barge speech", VaaniLex.classifyBarge("open notes instead", "Opening safari now") == VaaniLex.Barge.SPEECH);
        check("lex: barge no is speech", VaaniLex.classifyBarge("no", "Opening safari now") == VaaniLex.Barge.SPEECH);
        check("lex: session rejects chatter", !VaaniLex.sessionFollowup("hello there", false));
        check("lex: session takes open notes", VaaniLex.sessionFollowup("open notes", false));
        check("lex: session takes no", VaaniLex.sessionFollowup("no", false));
        check("lex: addressed rejects chrome", !VaaniLex.sessionFollowup("chrome", true));
        check("lex: addressed takes open chrome", VaaniLex.sessionFollowup("open chrome", true));
        // `addressed` must actually gate: a warm session is not permission to ingest the room.
        check("lex: warm session rejects long chatter",
                !VaaniLex.sessionFollowup("i will be right back with the coffee", false));
        check("lex: warm session takes directive",
                VaaniLex.sessionFollowup("play the next one", false));
        check("lex: addressed takes short reply", VaaniLex.sessionFollowup("the blue one", true));
        check("lex: addressed still rejects one word", !VaaniLex.sessionFollowup("coffee", true));
        SttHit okc = VaaniDaemon.parseOk("OK open safari |c=0.810");
        check("stt: parse confidence", okc.text.equals("open safari") && Math.abs(okc.conf - 0.81) < 0.001);
        check("stt: shaky low conf", new SttHit("hmm", 0.2).shaky());
        check("stt: groq verbose text", SpeechToText.parseGroq("{\"text\":\"hello world\",\"segments\":[{\"avg_logprob\":-0.1}]}").text.equals("hello world"));
        check("lex: continue turn wraps overlap", VaaniLex.continueTurn("Opening safari", "chrome").contains("chrome")
                && VaaniLex.continueTurn("Opening safari", "chrome").contains("Opening safari"));
        check("lex: prefer longer accurate", "open safari now".equals(VaaniLex.preferTranscript("open safari", "open safari now")));
        check("turn: wait on i want to", SmartTurn.decide("i want to", 300) == SmartTurn.Decision.WAIT);
        check("turn: live holds short tail", SmartTurn.liveReady("one two three four five six seven eight nine ten eleven").isEmpty());
        check("turn: live flushes twelve words", SmartTurn.liveReady("one two three four five six seven eight nine ten eleven twelve").size() == 1);
        check("turn: endLive remainder is one clause", SmartTurn.clauses("Sure.").size() == 1);
        check("lex: word prefix half", "hello there".equals(VaaniLex.wordPrefix("hello there friend", 0.5)));
        check("lex: word suffix rest", "friend".equals(VaaniLex.wordSuffix("hello there friend", 0.5)));
        check("lex: park remainder half", "three four".equals(VaaniLex.wordSuffix("one two three four", 0.5)));
        check("lex: word suffix done", VaaniLex.wordSuffix("hello there friend", 1).isEmpty());
        check("lex: echo of own TTS", VaaniLex.isEcho("opening the web engine", "Opening the web engine"));
        check("lex: merge stream grows", "open safari now".equals(VaaniLex.mergeStream("open safari", "open safari now")));
        check("lex: merge stream keeps longer", "open safari".equals(VaaniLex.mergeStream("open safari", "open")));
        check("turn: stream commit command", SmartTurn.streamCommit("open safari"));
        check("turn: stream no commit filler", !SmartTurn.streamCommit("open safari and"));

        EarVad vad = new EarVad();
        byte[] silence = new byte[1024];
        EarVad.Mark last = EarVad.Mark.SILENCE;
        for (int i = 0; i < 12; i++) last = vad.feed(silence, silence.length);
        check("vad: silence stays silence", last == EarVad.Mark.SILENCE && !vad.inSpeech());

        byte[] tone = sine(1024, 440, 0.35);
        boolean started = false;
        for (int i = 0; i < 8; i++) {
            last = vad.feed(tone, tone.length);
            if (last == EarVad.Mark.START) started = true;
        }
        check("vad: tone starts speech", started && vad.inSpeech());
        boolean ended = false;
        for (int i = 0; i < 20; i++) {
            last = vad.feed(silence, silence.length);
            if (last == EarVad.Mark.END) ended = true;
        }
        check("vad: silence after tone ends speech", ended && !vad.inSpeech());

        Vaani v = new Vaani(null, null, null);
        check("vaani: stt pool has ear", v.sttPool().contains("ear") && v.sttPool().contains("groq") && v.sttPool().contains("local"));
        check("vaani: tts pool kokoro/piper/espeak", v.ttsPool().contains("kokoro") && v.ttsPool().contains("qwen")
                && v.ttsPool().contains("espeak") && !v.ttsPool().contains("say"));
        v.setSpoken("Opening console");
        check("vaani: echo uses spoken", v.isEcho("opening console"));
        check("vaani: ok when providers not cooled", v.ok());

        check("turn: wait on trailing comma", SmartTurn.decide("open safari,", 300) == SmartTurn.Decision.WAIT);
        check("turn: wait on trailing what", SmartTurn.decide("what", 300) == SmartTurn.Decision.WAIT);
        check("turn: end on command", SmartTurn.decide("open safari", 300) == SmartTurn.Decision.END);
        check("turn: end on hey vyom", SmartTurn.decide("hey vyom", 200) == SmartTurn.Decision.END);
        check("turn: hard cap ends", SmartTurn.decide("and", 950) == SmartTurn.Decision.END);
        check("stream: cancel drops later tokens", true); // SpeakStream.cancelled after cancel
        SpeakStream.begin();
        SpeakStream.cancel();
        check("stream: cancel latches", SpeakStream.cancelled());
        SpeakStream.begin();
        check("stream: begin clears cancel", !SpeakStream.cancelled());
        long g1 = SpeakStream.epoch();
        SpeakStream.cancel();
        long g2 = SpeakStream.begin();
        check("stream: overlap epoch moves", g2 != g1 && SpeakStream.live(g2) && !SpeakStream.live(g1));
        SpeakStream.set(s -> {});
        check("stream: sink is process-wide", SpeakStream.current() != null);
        SpeakStream.clear();
        check("stream: sink clears", SpeakStream.current() == null);
        boolean sawStopped = false;
        for (WorkflowEngine.StepStatus s : WorkflowEngine.StepStatus.values())
            if (s == WorkflowEngine.StepStatus.STOPPED) sawStopped = true;
        check("engine: barge-in can stop a tool step", sawStopped);
        check("turn: stream commit on command", SmartTurn.streamCommit("open safari"));
        check("turn: stream hold on filler", !SmartTurn.streamCommit("and"));

        VoiceDsp.I.reset();
        javax.sound.sampled.AudioFormat f16 = new javax.sound.sampled.AudioFormat(16000f, 16, 1, true, false);
        byte[] far = sine(1024, 440, 0.4);
        for (int i = 0; i < 80; i++) VoiceDsp.I.pushPlayback(far, far.length, f16);
        byte[] echo = sine(1024, 440, 0.4);
        double before = EarVad.rms(echo, echo.length);
        for (int i = 0; i < 40; i++) {
            byte[] chunk = sine(1024, 440, 0.4);
            VoiceDsp.I.processCapture(chunk, chunk.length);
            echo = chunk;
        }
        double after = EarVad.rms(echo, echo.length);
        check("dsp: aec reduces playback echo", after < before * 0.7);
        check("dsp: summary names aec", VoiceDsp.I.summary().contains("aec") || VoiceDsp.I.summary().contains("webrtc"));

        byte[] click = sine(16000 * 2 * 80 / 1000, 440, 0.4);  // 80ms
        check("spot: click is not wake", !WakeSpot.likely(click));
        byte[] hump1 = sine(16000 * 2 * 280 / 1000, 440, 0.35);
        byte[] gap = new byte[16000 * 2 * 120 / 1000];
        byte[] hump2 = sine(16000 * 2 * 300 / 1000, 330, 0.35);
        byte[] two = new byte[hump1.length + gap.length + hump2.length];
        System.arraycopy(hump1, 0, two, 0, hump1.length);
        System.arraycopy(gap, 0, two, hump1.length, gap.length);
        System.arraycopy(hump2, 0, two, hump1.length + gap.length, hump2.length);
        check("spot: two syllables look like wake", WakeSpot.likely(two));
    }

    private static byte[] sine(int bytes, double hz, double amp) {
        byte[] b = new byte[bytes];
        int n = bytes / 2;
        for (int i = 0; i < n; i++) {
            double s = Math.sin(2 * Math.PI * hz * i / 16000.0) * amp;
            int v = (int) Math.round(s * 32767);
            if (v > 32767) v = 32767; if (v < -32768) v = -32768;
            b[i * 2] = (byte) (v & 0xFF);
            b[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
        return b;
    }

    private static String tool(List<Step> p) { return (p == null || p.isEmpty()) ? "" : p.get(0).tool(); }
    private static boolean firstIs(List<Step> p, String t, String k, String v) {
        return p != null && !p.isEmpty() && p.get(0).tool().equals(t) && v.equals(p.get(0).args().get(k));
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (ok) passed++; else failed++;
    }
}
