import java.util.List;
import java.util.Map;

public class AiTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    // Vivek's semantic tier: in the ambiguous RESIDUAL (no keyword cue), difficulty is read by MEANING via
    // Vichar. Tested with an injected embedder so the wiring is exercised without a live model; every existing
    // keyword case is unaffected because semanticTier returns null when embeddings are unavailable.
    public static void vivek_semanticTier() {
        // no-regression is covered by vivek_classifiesLevels (semanticTier is null offline). Here, with an
        // injected embedder, prove the residual actually consults MEANING.
        var saved = Vichar.embedder;
        try {
            // a fake embedder mapping difficulty tokens to 3 axes [simple, medium, hard]; SIMPLE checked first.
            Vichar.embedder = t -> {
                String s = t.toLowerCase(); float[] v = new float[3];
                if (s.contains("quick") || s.contains("factual") || s.contains("simple") || s.contains("lookup") || s.contains("definition") || s.contains("short") || s.contains("direct")) v[0] = 1;
                else if (s.contains("explain") || s.contains("reasoning") || s.contains("weigh") || s.contains("option")) v[1] = 1;
                else if (s.contains("deep") || s.contains("design") || s.contains("compar") || s.contains("trade") || s.contains("carefully") || s.contains("angles") || s.contains("treatise") || s.contains("deliberat")) v[2] = 1;
                else return null;
                return v;
            };
            Vichar.clearCacheForTest();
            // a residual goal (no HARD/MEDIUM/LOOKUP/DEBUG/META cue word, not code, not a follow-up) whose MEANING
            // is involved -> now read as HARD by Vivek, where the old length heuristic would have guessed lower.
            check("vivek: residual involved ask reads HARD by meaning",
                Vivek.classify("ponder the treatise deliberations thoroughly please") == Vivek.Level.HARD);
            check("vivek: semanticTier reads a plain lookup phrasing as SIMPLE",
                Vivek.semanticTier("a quick factual thing, short and direct") == Vivek.Level.SIMPLE);
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
    }
    public static void vivek_classifiesLevels() {
        check("vivek: hard analytical -> HARD",
            Vivek.classify("compare the pros and cons of microservices versus a monolith in depth") == Vivek.Level.HARD);
        check("vivek: substantive question -> MEDIUM",
            Vivek.classify("what are the main benefits of drinking green tea") == Vivek.Level.MEDIUM);
        check("vivek: soft reasoning cue -> MEDIUM",
            Vivek.classify("why is the sky blue during the day") == Vivek.Level.MEDIUM);
        check("vivek: greeting -> SIMPLE", Vivek.classify("hey there Vyom") == Vivek.Level.SIMPLE);
        check("vivek: quick factual lookup -> SIMPLE", Vivek.classify("what time is it") == Vivek.Level.SIMPLE);
        check("vivek: too short -> SIMPLE", Vivek.classify("why") == Vivek.Level.SIMPLE);
        // (gap 3) atomic factual lookups are instant, not a debate, even at 5+ words
        check("vivek: 'capital of' lookup -> SIMPLE", Vivek.classify("what's the capital of Japan") == Vivek.Level.SIMPLE);
        check("vivek: 'who painted' lookup -> SIMPLE", Vivek.classify("who painted the Mona Lisa") == Vivek.Level.SIMPLE);
        check("vivek: 'how many' lookup -> SIMPLE", Vivek.classify("how many continents are there on Earth") == Vivek.Level.SIMPLE);
        check("vivek: meta 'what can you do' -> SIMPLE", Vivek.classify("what can you actually do for me") == Vivek.Level.SIMPLE);
        // (gap 4) a vague follow-up with a HARD word does NOT escalate to the full debate
        check("vivek: follow-up 'compare it' -> MEDIUM not HARD",
            Vivek.classify("ok now compare it with the other one") == Vivek.Level.MEDIUM);
        // (gap 5) code debugging is HARD; code explain is MEDIUM
        check("vivek: code debugging -> HARD",
            Vivek.classify("why is my recursive fibonacci so slow and how do I fix it") == Vivek.Level.HARD);
        check("vivek: code explain -> MEDIUM",
            Vivek.classify("what does this regex do") == Vivek.Level.MEDIUM);
        check("vivek: write code -> HARD",
            Vivek.classify("write a Python function to reverse a linked list") == Vivek.Level.HARD);
        // (gap 6) short emotional vent stays fast (and warm), not a debate
        check("vivek: frustrated vent -> SIMPLE",
            Vivek.classify("ugh this is still not working, I'm so frustrated") == Vivek.Level.SIMPLE);
        check("vivek: frustrated + genuinely hard still -> HARD",
            Vivek.classify("I'm so frustrated, compare Postgres vs Mongo for a ledger") == Vivek.Level.HARD);

        // ---- effort override (the manual "effort knob"): biases the automatic tier up or down ----
        String simpleQ = "what are the main benefits of drinking green tea";   // classifies MEDIUM
        String hardQ   = "compare the pros and cons of microservices versus a monolith in depth"; // HARD
        // AUTO leaves the automatic call untouched
        check("effort: AUTO == classify (medium)", Vivek.effective(simpleQ, Vivek.Effort.AUTO) == Vivek.classify(simpleQ));
        check("effort: AUTO == classify (hard)",   Vivek.effective(hardQ,   Vivek.Effort.AUTO) == Vivek.classify(hardQ));
        // QUICK forces the fast path regardless of how hard the ask is
        check("effort: QUICK forces SIMPLE on a hard ask", Vivek.effective(hardQ, Vivek.Effort.QUICK) == Vivek.Level.SIMPLE);
        // DEEP bumps one tier (MEDIUM -> HARD); HARD bumps to GOD_TIER
        check("effort: DEEP bumps MEDIUM -> HARD", Vivek.effective(simpleQ, Vivek.Effort.DEEP) == Vivek.Level.HARD);
        check("effort: DEEP bumps HARD to GOD_TIER",   Vivek.effective(hardQ,   Vivek.Effort.DEEP) == Vivek.Level.GOD_TIER);
        // MAX forces the full debate for any substantive ask
        check("effort: MAX forces HARD on a medium ask", Vivek.effective(simpleQ, Vivek.Effort.MAX) == Vivek.Level.HARD);
        check("effort: GOD forces GOD_TIER on a medium ask", Vivek.effective(simpleQ, Vivek.Effort.GOD) == Vivek.Level.GOD_TIER);
        // a trivial, very short greeting should stay SIMPLE, even if forced DEEP/MAX/GOD
        check("effort: DEEP leaves a greeting SIMPLE", Vivek.effective("hey there Vyom", Vivek.Effort.DEEP) == Vivek.Level.SIMPLE);
        check("effort: MAX leaves a greeting SIMPLE",  Vivek.effective("hey there Vyom", Vivek.Effort.MAX) == Vivek.Level.SIMPLE);
        check("effort: GOD leaves a greeting SIMPLE",  Vivek.effective("hey there Vyom", Vivek.Effort.GOD) == Vivek.Level.SIMPLE);
        // the enum cycles QUICK -> AUTO -> DEEP -> MAX -> GOD -> QUICK
        check("effort: next() cycles", Vivek.Effort.QUICK.next() == Vivek.Effort.AUTO
            && Vivek.Effort.AUTO.next() == Vivek.Effort.DEEP && Vivek.Effort.DEEP.next() == Vivek.Effort.MAX
            && Vivek.Effort.MAX.next() == Vivek.Effort.GOD && Vivek.Effort.GOD.next() == Vivek.Effort.QUICK);
    }
    public static void bodh_gatingAndDistill() {
        String insight = Bodh.distillInsight("Should I use Postgres or MongoDB for a ledger?",
            "Use Postgres. It gives ACID transactions a financial ledger needs. Mongo trades that for scale.");
        check("bodh: insight names the question",
            insight.startsWith("Bodh settled '") && insight.contains("ledger"));
        check("bodh: insight keeps only the first sentence",
            insight.contains("Use Postgres.") && !insight.contains("Mongo trades"));

        check("bodh: prompts embed grounding + proposal + critique",
            Bodh.proposePrompt("Q1", "", "KNOW").contains("Q1")
            && Bodh.proposePrompt("Q1", "", "KNOW").contains("KNOW")
            && Bodh.critiquePrompt("Q1", "PROP", "KNOW", "").contains("PROP")
            && Bodh.judgePrompt("Q1", "PROP", "CRIT", "KNOW", "").contains("PROP")
            && Bodh.judgePrompt("Q1", "PROP", "CRIT", "KNOW", "").contains("CRIT")
            && Bodh.judgePrompt("Q1", "PROP", "CRIT", "KNOW", "").contains("KNOW"));
        // context bug fix: the CONVERSATION flow must reach every seat - especially the CHAIR, which writes the
        // final answer. Before this, only the proposer saw it, so a context-dependent HARD question got a
        // context-blind final answer ("I have no record of that"). All three seats must now carry the flow.
        String flow = "\nUser: my project is called Vyom\nVyom: got it\n";
        check("bodh: proposer sees the conversation flow", Bodh.proposePrompt("Q", flow, "K").contains("Vyom"));
        check("bodh: critic sees the conversation flow", Bodh.critiquePrompt("Q", "PROP", "K", flow).contains("Vyom"));
        check("bodh: chair sees the conversation flow (the context-loss fix)",
            Bodh.judgePrompt("Q", "PROP", "CRIT", "K", flow).contains("Vyom"));
    }
    public static void parse_singleStep() {
        List<Step> s = AiPlanner.parse("app.open | name=Safari");
        check("parse: one step", s.size() == 1 && s.get(0).tool().equals("app.open")
                && "Safari".equals(s.get(0).args().get("name")));
    }
    public static void parse_multiStep_and_refs() {
        List<Step> s = AiPlanner.parse("fs.find | name=notes\nfs.read | path=${1}\nask | question=say: ${2}");
        check("parse: three steps", s.size() == 3);
        check("parse: ${n} kept verbatim", "${1}".equals(s.get(1).args().get("path")));
    }
    public static void parse_ignoresProseAndFences() {
        List<Step> s = AiPlanner.parse("```\nHere is the plan:\nclock.now\n```");
        check("parse: skips prose + fences, keeps tool", s.size() == 1 && s.get(0).tool().equals("clock.now"));
    }
    public static void parse_fuzzyToolRecovery() {
        check("parse: web_search -> web.search",
            TestHelpers.firstIs(AiPlanner.parse("web_search | query=hi"), "web.search", "query", "hi"));
        check("parse: websearch -> web.search",
            TestHelpers.firstIs(AiPlanner.parse("websearch | query=hi"), "web.search", "query", "hi"));
        check("parse: Web.Search (mixed case) -> web.search",
            TestHelpers.firstIs(AiPlanner.parse("Web.Search | query=hi"), "web.search", "query", "hi"));
        check("parse: FS.Read -> fs.read",
            TestHelpers.firstIs(AiPlanner.parse("FS.Read | path=/x"), "fs.read", "path", "/x"));
        check("parse: genuine gibberish is still dropped", AiPlanner.parse("frobnicate | x=1").isEmpty());
        check("parse: resolveTool exact match wins", "web.search".equals(AiPlanner.resolveTool("web.search")));
        check("parse: resolveTool is null-safe", AiPlanner.resolveTool(null) == null);
        check("parse: resolveTool rejects the unknowable", AiPlanner.resolveTool("zzqqxx") == null);
    }
    public static void parse_jsonToolCall() {
        // A model that emits a tool call as literal JSON text must EXECUTE, not get echoed as the answer.
        check("parse: JSON web.open executes",
            TestHelpers.firstIs(AiPlanner.parse("{\"tool\":\"web.open\",\"url\":\"github.com\"}"), "web.open", "url", "github.com"));
        check("parse: fenced JSON tool call executes",
            TestHelpers.firstIs(AiPlanner.parse("```json\n{\"tool\":\"web.open\",\"url\":\"x.com\"}\n```"), "web.open", "url", "x.com"));
        check("parse: JSON nested args object executes",
            TestHelpers.firstIs(AiPlanner.parse("{\"tool\":\"youtube.play\",\"args\":{\"query\":\"arijit\"}}"), "youtube.play", "query", "arijit"));
        // sole-arg remap: youtube.play declares only `query`, but the model sent `video_id`
        java.util.Map<String,String> prev = AiPlanner.SINGLE_ARG;
        try {
            AiPlanner.SINGLE_ARG = java.util.Map.of("youtube.play", "query");
            check("parse: JSON video_id remapped to query",
                TestHelpers.firstIs(AiPlanner.parse("{\"tool\":\"youtube.play\",\"video_id\":\"yKbFhvKbXxw\"}"), "youtube.play", "query", "yKbFhvKbXxw"));
        } finally { AiPlanner.SINGLE_ARG = prev; }
        // non-tool JSON and plain prose must NOT be mistaken for a tool call
        check("parse: non-tool JSON falls through", AiPlanner.parse("{\"name\":\"John\",\"age\":\"30\"}").isEmpty());
        check("parse: plain prose is not a JSON tool call", AiPlanner.parse("Sure, here is your answer.").isEmpty());
    }
    public static void parse_dedupAndNullSafe() {
        check("parse: null reply is empty (no throw)", AiPlanner.parse(null).isEmpty());
        check("parse: blank reply is empty", AiPlanner.parse("   ").isEmpty());
        check("parse: consecutive identical steps collapse to one",
            AiPlanner.parse("clock.now\nclock.now").size() == 1);
        check("parse: identical steps separated by another are BOTH kept",
            AiPlanner.parse("clock.now\napp.open | name=Safari\nclock.now").size() == 3);
        List<Step> f = AiPlanner.parse("`clock.now`");
        check("parse: inline backticks stripped", f.size() == 1 && f.get(0).tool().equals("clock.now"));
    }
    public static void planHint_flowsIntoRegistryGuidance() {
        Tool noHint = new Tool() {
            public String name() { return "nh-tool"; }
            public String description() { return "d"; }
            public Tool.Risk risk() { return Tool.Risk.SAFE; }
            public List<String> argNames() { return List.of(); }
            public ToolResult run(java.util.Map<String, Object> a) { return ToolResult.ok(""); }
        };
        check("planHint: default is empty (existing tools unaffected)", noHint.planHint().isEmpty());
        Tool hinted = new Tool() {
            public String name() { return "widget.frob"; }
            public String description() { return "frobs a widget"; }
            public Tool.Risk risk() { return Tool.Risk.SAFE; }
            public List<String> argNames() { return List.of("x"); }
            public ToolResult run(java.util.Map<String, Object> a) { return ToolResult.ok(""); }
            public String planHint() { return "use when the user wants to frob a widget"; }
        };
        Registry reg = new Registry();
        reg.register(hinted);
        reg.register(noHint);
        AiPlanner planner = new AiPlanner(reg, null, null, null, null, null);
        String g = planner.registeredGuidance();
        check("planHint: a hinted tool appears in the auto guidance block",
            g.contains("widget.frob") && g.contains("frob a widget"));
        check("planHint: an unhinted tool is omitted from the guidance block", !g.contains("nh-tool"));
    }
    public static void fastRouter_routesAndContext() {
        check("router: open app -> app.open Safari", TestHelpers.firstIs(FastRouter.fastPlan("open safari"), "app.open", "name", "Safari"));
        check("router: time -> clock.now", TestHelpers.tool(FastRouter.fastPlan("what time is it")).equals("clock.now"));
        check("router: url -> web.open", TestHelpers.tool(FastRouter.fastPlan("web example.com")).equals("web.open"));
        check("router: golden eye -> web.open",
                TestHelpers.firstIs(FastRouter.fastPlan("golden eye"), "web.open", "url", GoldenEye.URL));
        check("router: goldeneye -> web.open",
                TestHelpers.firstIs(FastRouter.fastPlan("goldeneye"), "web.open", "url", GoldenEye.URL));
        check("router: open golden eye -> web.open",
                TestHelpers.firstIs(FastRouter.fastPlan("open golden eye"), "web.open", "url", GoldenEye.URL));
        check("router: golden eye movie is NOT the cockpit", FastRouter.fastPlan("golden eye movie") == null);
        // music-play intent must go to youtube.play, NOT fall through to the planner (which mis-opened youtube.com)
        check("router: 'play arjit singh' -> youtube.play",
                TestHelpers.firstIs(FastRouter.fastPlan("play arjit singh"), "youtube.play", "query", "play arjit singh"));
        check("router: 'arijit ke gaane baja de' -> youtube.play",
                TestHelpers.tool(FastRouter.fastPlan("arijit ke gaane baja de")).equals("youtube.play"));
        check("router: 'play despacito song' -> youtube.play",
                TestHelpers.tool(FastRouter.fastPlan("play despacito song")).equals("youtube.play"));
        check("router: a real video file still -> video.show, not youtube",
                TestHelpers.tool(FastRouter.fastPlan("play beach.mp4")).equals("video.show"));
        check("router: greeting -> ask", TestHelpers.tool(FastRouter.fastPlan("hi")).equals("ask"));
        check("router: image ext -> photo.show", TestHelpers.tool(FastRouter.fastPlan("show me dog.jpg")).equals("photo.show"));
        // B1 — frictionless image INPUT: analysis verbs on a typed path/URL go to image.look (read), while
        // pure display verbs keep going to photo.show (show). Disambiguated by the VERB, not the extension.
        check("B1: 'what does /x.jpg say' -> image.look (analysis, not display)",
                TestHelpers.firstIs(FastRouter.fastPlan("what does /tmp/x.jpg say"), "image.look", "path", "/tmp/x.jpg"));
        check("B1: 'look at /x.png and read the error' -> image.look",
                TestHelpers.firstIs(FastRouter.fastPlan("look at /tmp/x.png and read the error"), "image.look", "path", "/tmp/x.png"));
        check("B1: 'analyse /x.jpg' -> image.look (was null/planner before)",
                TestHelpers.firstIs(FastRouter.fastPlan("analyse /tmp/x.jpg"), "image.look", "path", "/tmp/x.jpg"));
        check("B1: 'describe the image at /x.png' -> image.look",
                TestHelpers.firstIs(FastRouter.fastPlan("describe the image at /tmp/x.png"), "image.look", "path", "/tmp/x.png"));
        check("B1: an image URL for analysis -> image.look (full URL, VisionTool fetches it)",
                TestHelpers.firstIs(FastRouter.fastPlan("what's in https://example.com/pic.png"),
                        "image.look", "path", "https://example.com/pic.png"));
        check("B1: 'read the error in https://.../shot.jpg' -> image.look",
                TestHelpers.firstIs(FastRouter.fastPlan("read the error in https://host.io/a/shot.jpg"),
                        "image.look", "path", "https://host.io/a/shot.jpg"));
        check("B1: DISPLAY verb on a path stays photo.show (no quality drop)",
                TestHelpers.tool(FastRouter.fastPlan("show me /tmp/x.jpg")).equals("photo.show"));
        check("B1: 'open /x.png' stays photo.show (display)",
                TestHelpers.tool(FastRouter.fastPlan("open /tmp/x.png")).equals("photo.show"));
        check("B1: a display image URL stays photo.show",
                TestHelpers.tool(FastRouter.fastPlan("show https://example.com/pic.png")).equals("photo.show"));
        check("B1: no-image analysis -> image.look with NO path (honest ask, never fabricated)",
                TestHelpers.tool(FastRouter.fastPlan("analyse this image")).equals("image.look")
                && TestHelpers.argOf(FastRouter.fastPlan("analyse this image"), "path") == null);
        check("B1: 'what's in this picture' with no image -> image.look honest-ask",
                TestHelpers.tool(FastRouter.fastPlan("what's in this picture")).equals("image.look")
                && TestHelpers.argOf(FastRouter.fastPlan("what's in this picture"), "path") == null);
        check("B1: a plain question with no image is NOT hijacked to image.look",
                !TestHelpers.tool(FastRouter.fastPlan("what is the capital of france")).equals("image.look"));
        check("B1: 'read main.py' is a file read, not image.look",
                !TestHelpers.tool(FastRouter.fastPlan("read main.py")).equals("image.look"));
        check("B1: 'what's on my screen' still reaches screen.read (image noun excludes 'screen')",
                TestHelpers.tool(FastRouter.fastPlan("what's on my screen")).equals("screen.read"));
        check("B1: the vision question peels the verb+path ('read the error')",
                "read the error".equals(TestHelpers.argOf(
                    FastRouter.fastPlan("look at /tmp/x.png and read the error"), "question")));
        check("B1: a generic 'look at /x.jpg' carries NO question (uses the thorough default)",
                TestHelpers.argOf(FastRouter.fastPlan("look at /tmp/x.jpg"), "question") == null);
        check("router: non-obvious -> null (defer to planner)",
                FastRouter.fastPlan("compare the gdp of india and china in 2011") == null);
        check("ctx: referent is contextual", FastRouter.isContextual("open it") && FastRouter.isContextual("do that again"));
        check("ctx: plain request not contextual", !FastRouter.isContextual("open safari"));
        // SMARTER context: a bare topic-fragment or a follow-up opener leans on what was just said, so it carries
        // the recent conversation (this is the fix for the ISRO->"about mission mars" generic-dump donkey-work).
        check("ctx: topic fragment is contextual", FastRouter.isContextual("mission mars"));
        check("ctx: 'about X' opener is contextual", FastRouter.isContextual("about mission mars"));
        check("ctx: 'tell me about X' short follow-up is contextual", FastRouter.isContextual("tell me about mission mars"));
        check("ctx: possessive reference is contextual", FastRouter.isContextual("what's its budget"));
        // ...but a self-contained command or a full standalone question is NOT a follow-up
        check("ctx: short command is not contextual", !FastRouter.isContextual("play some lofi music"));
        check("ctx: greeting is not contextual", !FastRouter.isContextual("hii"));
        check("ctx: full standalone question is not contextual", !FastRouter.isContextual("what is the capital of france"));
        // real-vs-generated images: "real/actual photo of X" SHOWS a genuine one even if phrased as "generate"
        check("router: 'get me a real photo of the moon' -> photo.show (real one, not generated)",
                TestHelpers.firstIs(FastRouter.fastPlan("get me a real photo of the moon"), "photo.show", "query", "moon"));
        check("router: 'generate a real image of mars' -> photo.show (real beats generate)",
                TestHelpers.firstIs(FastRouter.fastPlan("generate a real image of mars"), "photo.show", "query", "mars"));
        check("router: 'generate a photo of a cat' stays image.generate (no 'real' cue)",
                !TestHelpers.tool(FastRouter.fastPlan("generate a photo of a cat")).equals("photo.show"));
        // conversational / advice questions must go straight to a VERBATIM ask (no lossy planner rewrite) -
        // this is the fix for "what language did I say?" -> echo and "which should I build first?" -> fs crawl
        check("router: 'what language did i say' -> verbatim ask",
                TestHelpers.firstIs(FastRouter.fastPlan("what language did i say i'm building it in?"), "ask",
                        "question", "what language did i say i'm building it in?"));
        check("router: 'first thing i told you' -> ask", TestHelpers.tool(FastRouter.fastPlan("what was the very first thing i told you?")).equals("ask"));
        check("router: 'which should i build first' -> ask (not a filesystem task)",
                TestHelpers.tool(FastRouter.fastPlan("which should i build first and why?")).equals("ask"));
        check("router: 'what's my name' -> ask", TestHelpers.tool(FastRouter.fastPlan("what's my name?")).equals("ask"));
        check("router: chat-followup detector is precise",
                FastRouter.isChatFollowup("what did i say the project is called")
                && !FastRouter.isChatFollowup("what is the latest iphone")   // fresh-data signal -> normal path
                && !FastRouter.isChatFollowup("open safari"));
        // "remember this about me" statements must route to a verbatim ask (maybeLearn stores it), NOT fs.write -
        // the fix for "My name is Yash… Remember that" -> "you declined fs.write"
        check("router: '… remember that' -> ask, not a file write",
                TestHelpers.tool(FastRouter.fastPlan("My name is Yash and my project is Vyom in Java. Remember that.")).equals("ask"));
        check("router: memory-statement detector is precise",
                FastRouter.isMemoryStatement("note that I prefer dark mode")
                && FastRouter.isMemoryStatement("my flight is at 6, remember that")
                && !FastRouter.isMemoryStatement("open safari")
                && !FastRouter.isMemoryStatement("what did i ask you to remember"));
        // file reads route to fs.* deterministically (fix for the false "I can't access files") -
        List<Step> fr = FastRouter.fileReadPlan("read your dharma.java file and tell me what it does",
                "read your Dharma.java file and tell me what it does");
        check("router: 'read <bare file> + tell me' -> find, read, summarise (3 steps)",
                fr != null && fr.size() == 3 && fr.get(0).tool().equals("fs.find")
                && fr.get(1).tool().equals("fs.read") && fr.get(2).tool().equals("ask"));
        List<Step> fp = FastRouter.fileReadPlan("read src/kaal.java", "read src/Kaal.java");
        check("router: 'read <path>' (no question) -> single fs.read",
                fp != null && fp.size() == 1 && fp.get(0).tool().equals("fs.read")
                && "src/Kaal.java".equals(fp.get(0).args().get("path")));
        check("router: non-file 'read' requests are NOT hijacked",
                FastRouter.fileReadPlan("read me a poem", "read me a poem") == null
                && FastRouter.fileReadPlan("what should i read next", "what should i read next") == null);
        // documents (PDF/Word/Excel/PPT) are readable files too - "read/open/show syllabus.pdf" must route to
        // fs.read (DocText), never to photo.show (the "no photo matching 'syllabus.pdf'" bug).
        List<Step> pdf = FastRouter.fileReadPlan("open notes.pdf", "open notes.pdf");
        check("router: 'open <file>.pdf' -> fs (find+read), not photo.show",
                pdf != null && pdf.get(0).tool().equals("fs.find"));
        check("router: 'show syllabus.pdf' is NOT sent to photo.show",
                !TestHelpers.tool(FastRouter.fastPlan("show syllabus.pdf")).equals("photo.show"));
        check("router: '<path>.docx' read -> single fs.read",
                TestHelpers.firstIs(FastRouter.fileReadPlan("read docs/report.docx", "read docs/report.docx"), "fs.read", "path", "docs/report.docx"));
        // web URLs: "read/fetch/scrape <url>" reads ANY resource via web.fetch; "show <image url>" previews it.
        check("router: 'read <url>' -> web.fetch",
                TestHelpers.firstIs(FastRouter.webUrlPlan("read https://mu.ac.in/iot.pdf", "read https://mu.ac.in/iot.pdf"),
                        "web.fetch", "url", "https://mu.ac.in/iot.pdf"));
        check("router: 'summarise <url>' -> web.fetch",
                TestHelpers.tool(FastRouter.webUrlPlan("summarise https://example.com/article", "summarise https://example.com/article")).equals("web.fetch"));
        check("router: 'fetch that json <url>' -> web.fetch (raw data, not HTML)",
                TestHelpers.tool(FastRouter.webUrlPlan("fetch https://api.example.com/data.json", "fetch https://api.example.com/data.json")).equals("web.fetch"));
        check("router: 'show <image url>' -> photo.show (download + preview)",
                TestHelpers.firstIs(FastRouter.webUrlPlan("show https://site.com/pic.png", "show https://site.com/pic.png"),
                        "photo.show", "query", "https://site.com/pic.png"));
        // context over command words: a pasted media URL shows/plays with NO verb at all
        check("router: bare image URL shows itself (no 'show' needed)",
                TestHelpers.tool(FastRouter.webUrlPlan("https://site.com/pic.jpg", "https://site.com/pic.jpg")).equals("photo.show"));
        check("router: bare video URL plays itself (no 'play' needed)",
                TestHelpers.firstIs(FastRouter.webUrlPlan("https://site.com/clip.mp4", "https://site.com/clip.mp4"),
                        "web.open", "url", "https://site.com/clip.mp4"));
        // but "what's in <image url>" is a vision task -> defer to the planner (image.look), NOT a plain show
        check("router: 'what's in <image url>' defers (vision, not show)",
                FastRouter.webUrlPlan("what's in https://site.com/pic.jpg", "what's in https://site.com/pic.jpg") == null);
        List<Step> readFocus = FastRouter.webUrlPlan(
                "read https://mu.ac.in/syllabus.pdf and list the iot subjects",
                "read https://mu.ac.in/syllabus.pdf and list the iot subjects");
        check("router: 'read <url>' carries an 'about' focus for extraction",
                readFocus != null && readFocus.get(0).args().containsKey("about")
                && String.valueOf(readFocus.get(0).args().get("about")).contains("iot subjects"));
        // a bare filename / library / version is NOT a web URL - must fall through to file handling, never web.fetch
        check("router: 'read main.py' is NOT a web fetch",
                FastRouter.webUrlPlan("read main.py", "read main.py") == null);
        check("router: 'read syllabus.pdf' (bare) is NOT a web fetch -> stays a file read",
                FastRouter.webUrlPlan("read syllabus.pdf", "read syllabus.pdf") == null
                && FastRouter.fastPlan("read syllabus.pdf") != null
                && FastRouter.fastPlan("read syllabus.pdf").get(0).tool().equals("fs.find"));
        check("router: 'summarize node.js docs' is NOT a web fetch",
                FastRouter.webUrlPlan("summarize node.js docs", "summarize node.js docs") == null);
        // plain "open <url>" stays ambiguous -> defer (planner may open it in Chromium), NOT a forced read
        check("router: plain 'open <url>' does not force web.fetch",
                FastRouter.webUrlPlan("open https://example.com", "open https://example.com") == null);
        // local media, intent from context: a view verb ANYWHERE (not a rigid leading command word) shows it
        check("router: 'can I see my selfie' -> photo.show (verb anywhere)",
                TestHelpers.firstIs(FastRouter.fastPlan("can I see my selfie"), "photo.show", "query", "selfie"));
        check("router: 'pull up the beach photo' -> photo.show",
                TestHelpers.firstIs(FastRouter.fastPlan("pull up the beach photo"), "photo.show", "query", "beach"));
        check("router: 'play the beach clip' -> video.show",
                TestHelpers.tool(FastRouter.fastPlan("play the beach clip")).equals("video.show"));
        // competing intent stands down: generate/delete/analyse a photo is NOT a plain show
        check("router: 'generate a photo of a cat' is NOT photo.show",
                !TestHelpers.tool(FastRouter.fastPlan("generate a photo of a cat")).equals("photo.show"));
        check("router: 'delete dog.jpg' is NOT photo.show",
                !TestHelpers.tool(FastRouter.fastPlan("delete dog.jpg")).equals("photo.show"));
        check("router: 'what's in this picture' is NOT a plain show (vision)",
                !TestHelpers.tool(FastRouter.fastPlan("what's in this picture")).equals("photo.show"));
        // no view verb, no reference -> not hijacked (recommend/what-should stay conversational)
        check("router: 'recommend a movie' is NOT video.show",
                !TestHelpers.tool(FastRouter.fastPlan("recommend a good movie")).equals("video.show"));
        check("router: media-intent helper is precise",
                FastRouter.hasCompetingMediaIntent("delete my selfie")
                && FastRouter.hasCompetingMediaIntent("generate an image of a fox")
                && !FastRouter.hasCompetingMediaIntent("show me the beach photo"));
        // "images of <subject>" -> SHOW one from the web (the fix for refusing with "here are some links").
        // Acquisition verbs (get/download/find) must NOT veto it; a real other-op or "my/your" must.
        check("router: 'show me images of mars' -> photo.show 'mars'",
                TestHelpers.firstIs(FastRouter.fastPlan("show me images of mars"), "photo.show", "query", "mars"));
        check("router: 'download pictures of the eiffel tower' -> photo.show (acquisition verb OK)",
                TestHelpers.firstIs(FastRouter.fastPlan("download pictures of the eiffel tower"), "photo.show", "query", "eiffel tower"));
        check("router: 'find me photos of a red panda' -> photo.show (find is not a veto)",
                TestHelpers.firstIs(FastRouter.fastPlan("find me photos of a red panda"), "photo.show", "query", "red panda"));
        check("router: 'generate an image of mars' is NOT a web show",
                !TestHelpers.tool(FastRouter.fastPlan("generate an image of mars")).equals("photo.show"));
        check("router: 'delete images of mars' is NOT a web show",
                !TestHelpers.tool(FastRouter.fastPlan("delete images of mars")).equals("photo.show"));
        check("router: 'images of my dog' stays local (possessive), not the web-subject route",
                !TestHelpers.firstIs(FastRouter.fastPlan("show me images of my dog"), "photo.show", "query", "my dog"));
    }
    public static void u4_nativeToolCalling() {
        check("u4: dotted tool name encodes provider-safe and decodes back",
            ToolSchema.encodeName("fs.find").equals("fs__find") && ToolSchema.decodeName("fs__find").equals("fs.find"));
        String json = ToolSchema.toolsJson(java.util.List.of(new ClockTool()));
        check("u4: tools json has the function shape (no raw dotted name in it)",
            json.contains("\"type\":\"function\"") && json.contains("\"parameters\"") && !json.contains("clock.now"));
        // a tool_call with arguments given as a JSON STRING (the OpenAI norm)
        String resp = "{\"choices\":[{\"message\":{\"tool_calls\":[{\"function\":{\"name\":\"fs__find\",\"arguments\":\"{\\\"name\\\":\\\"README\\\"}\"}}]}}]}";
        Step s = ToolSchema.parseToolCall(resp);
        check("u4: parses a tool_call into a Step with the DECODED dotted name",
            s != null && s.tool().equals("fs.find") && "README".equals(s.args().get("name")));
        // arguments given as an inline object
        String resp2 = "{\"choices\":[{\"message\":{\"tool_calls\":[{\"function\":{\"name\":\"ask\",\"arguments\":{\"question\":\"hi\"}}}]}}]}";
        Step s2 = ToolSchema.parseToolCall(resp2);
        check("u4: parses inline-object arguments too", s2 != null && s2.tool().equals("ask") && "hi".equals(s2.args().get("question")));
        // no tool_call -> null so the caller falls back to the text planner
        check("u4: a plain message (no tool_calls) -> null",
            ToolSchema.parseToolCall("{\"choices\":[{\"message\":{\"content\":\"hello\"}}]}") == null);
        check("u4: junk / null -> null (safe fallback)",
            ToolSchema.parseToolCall("not json") == null && ToolSchema.parseToolCall(null) == null);
    }
    public static void u5_parallelSafety() {
        check("u5: read-only fs.find is parallelizable",
            VyomEngine.isParallelizable(new Step("fs.find", java.util.Map.of("name", "README"))));
        check("u5: web.search is parallelizable",
            VyomEngine.isParallelizable(new Step("web.search", java.util.Map.of("q", "rust ownership"))));
        check("u5: a WRITE tool is NEVER parallelized",
            !VyomEngine.isParallelizable(new Step("fs.write", java.util.Map.of("path", "a.txt", "content", "x"))));
        check("u5: app.open / shell are NEVER parallelized",
            !VyomEngine.isParallelizable(new Step("app.open", java.util.Map.of("name", "Safari")))
            && !VyomEngine.isParallelizable(new Step("shell.run", java.util.Map.of("cmd", "ls"))));
        check("u5: 'ask' is excluded (it writes the shared Chetana workspace)",
            !VyomEngine.isParallelizable(new Step("ask", java.util.Map.of("question", "hi"))));
        check("u5: a ${n}-dependent read step stays sequential",
            !VyomEngine.isParallelizable(new Step("fs.read", java.util.Map.of("path", "${1}"))));
        check("u5: broadened set - fs.grep / image.look / clock.now / code / journal parallelize",
            VyomEngine.isParallelizable(new Step("fs.grep", java.util.Map.of("query", "TODO")))
            && VyomEngine.isParallelizable(new Step("image.look", java.util.Map.of("path", "a.png")))
            && VyomEngine.isParallelizable(new Step("clock.now", java.util.Map.of()))
            && VyomEngine.isParallelizable(new Step("code", java.util.Map.of("op", "map")))
            && VyomEngine.isParallelizable(new Step("journal", java.util.Map.of("op", "list"))));
        check("u5: a broadened tool with a ${n} dep is STILL sequential",
            !VyomEngine.isParallelizable(new Step("fs.grep", java.util.Map.of("path", "${2}", "query", "x"))));

        // ---- Self-debugging: transient-error retry policy + route-around dependency check ----
        check("selfdebug: a connection reset is transient", WorkflowEngine.isTransient("Connection reset by peer"));
        check("selfdebug: a timeout is transient", WorkflowEngine.isTransient("read timed out after 30s"));
        check("selfdebug: a 429 is transient", WorkflowEngine.isTransient("HTTP 429 Too Many Requests"));
        check("selfdebug: a 503 is transient", WorkflowEngine.isTransient("503 Service Unavailable"));
        check("selfdebug: 'file not found' is NOT transient", !WorkflowEngine.isTransient("file not found: /x"));
        check("selfdebug: a decline is NOT transient", !WorkflowEngine.isTransient("you declined shell.run"));
        check("selfdebug: null error is NOT transient", !WorkflowEngine.isTransient(null));
        // route-around: a step is skipped only when it references a FAILED step's output via ${n}
        java.util.Set<Integer> failedSet = new java.util.HashSet<>(java.util.List.of(2));
        check("selfdebug: a step depending on a failed ${n} is skipped",
            VyomEngine.dependsOnFailed(new Step("fs.read", java.util.Map.<String, Object>of("path", "${2}")), failedSet));
        check("selfdebug: a step depending on a DIFFERENT step is not skipped",
            !VyomEngine.dependsOnFailed(new Step("fs.read", java.util.Map.<String, Object>of("path", "${3}")), failedSet));
        check("selfdebug: ${2} is not a false-positive substring of ${20}",
            !VyomEngine.dependsOnFailed(new Step("fs.read", java.util.Map.<String, Object>of("path", "${20}")), failedSet));
        check("selfdebug: an independent step is not skipped",
            !VyomEngine.dependsOnFailed(new Step("web.search", java.util.Map.<String, Object>of("q", "mars")), failedSet));
        check("selfdebug: nothing failed -> nothing skipped",
            !VyomEngine.dependsOnFailed(new Step("fs.read", java.util.Map.<String, Object>of("path", "${2}")), new java.util.HashSet<>()));

        // ---- Escalation: a fast-path answer that ADMITS it fell short (in a tool-fixable way) triggers a redo ----
        check("escalate: 'I don't have access' is insufficient",
            VyomEngine.looksInsufficient("I'm sorry, I don't have access to your files."));
        check("escalate: a training-cutoff hedge is insufficient",
            VyomEngine.looksInsufficient("As of my last update in 2023, the CEO was X.")
            && VyomEngine.looksInsufficient("I don't have real-time data on that."));
        check("escalate: 'I couldn't find' is insufficient",
            VyomEngine.looksInsufficient("I couldn't find any results for that query."));
        check("escalate: a real, complete answer is NOT insufficient",
            !VyomEngine.looksInsufficient("Photosynthesis converts light into chemical energy in chloroplasts."));
        check("escalate: ordinary hedging ('I think', 'probably') is NOT insufficient",
            !VyomEngine.looksInsufficient("I think it's probably around 300 km, but check to be sure."));
        check("escalate: null/blank are safe", !VyomEngine.looksInsufficient(null) && !VyomEngine.looksInsufficient(""));

        // ---- Correction: a short push-back re-works the previous question; a real request is never hijacked ----
        check("correction: 'that's wrong' / bare 'no' / 'try again' are corrections",
            VyomEngine.isCorrection("that's wrong") && VyomEngine.isCorrection("no")
            && VyomEngine.isCorrection("try again") && VyomEngine.isCorrection("nope, incorrect"));
        check("correction: a real request that merely mentions 'wrong' is NOT a correction",
            !VyomEngine.isCorrection("explain why my code is wrong and how to fix the off-by-one")
            && !VyomEngine.isCorrection("what does it mean when a proof is not right"));

        // ---- Pariksha (Verify): a tool can return ok while the real outcome is empty/absent ----
        check("verify: absOrNull expands ~", Pariksha.absOrNull("~/x").equals(System.getProperty("user.home") + "/x"));
        check("verify: absOrNull passes an absolute path", "/tmp/a".equals(Pariksha.absOrNull("/tmp/a")));
        check("verify: absOrNull skips a relative path (ambiguous)", Pariksha.absOrNull("notes/a.txt") == null);
        check("verify: an unknown tool has nothing to check", Pariksha.verify("web.search", java.util.Map.of("q", "x")) == null);
        check("verify: a relative write path is not verified (passes)",
            Pariksha.verify("fs.write", java.util.Map.<String, Object>of("path", "rel.txt", "content", "hi")) == null);
        try {
            // a real, non-empty write verifies cleanly
            java.nio.file.Path good = java.nio.file.Files.createTempFile("vyom-verify-ok", ".txt");
            java.nio.file.Files.writeString(good, "hello");
            good.toFile().deleteOnExit();
            check("verify: a real non-empty write passes",
                Pariksha.verify("fs.write", java.util.Map.<String, Object>of("path", good.toString(), "content", "hello")) == null);
            // a write whose file is missing is caught as a failure
            java.nio.file.Path missing = java.nio.file.Files.createTempFile("vyom-verify-miss", ".txt");
            java.nio.file.Files.delete(missing);
            check("verify: a write that produced no file is flagged",
                Pariksha.verify("fs.write", java.util.Map.<String, Object>of("path", missing.toString(), "content", "hello")) != null);
            // a write intending content but landing an empty file is flagged
            java.nio.file.Path empty = java.nio.file.Files.createTempFile("vyom-verify-empty", ".txt");
            empty.toFile().deleteOnExit();
            check("verify: an intended-content write that came out empty is flagged",
                Pariksha.verify("fs.write", java.util.Map.<String, Object>of("path", empty.toString(), "content", "should have text")) != null);
            // an empty file is fine when no content was intended (a legit empty write)
            check("verify: an empty write with blank content passes",
                Pariksha.verify("fs.write", java.util.Map.<String, Object>of("path", empty.toString(), "content", "")) == null);
            // a 0-byte download is a failure even without an intended-content arg
            check("verify: a 0-byte download is flagged",
                Pariksha.verify("download", java.util.Map.<String, Object>of("url", "http://x", "path", empty.toString())) != null);
            // fs.move only needs the destination to exist (file or dir)
            check("verify: fs.move to an existing path passes",
                Pariksha.verify("fs.move", java.util.Map.<String, Object>of("from", "/tmp/a", "to", good.toString())) == null);
        } catch (Exception e) {
            check("verify: test threw " + e, false);
        }

        // ---- Yojana (Hierarchical Planner): the decompose gate + reply parser ----
        check("yojana: a large multi-part objective decomposes",
            Yojana.shouldDecompose("run all the tests, then fix whatever fails, and then update the readme"));
        check("yojana: a single-focus complex question does NOT decompose",
            !Yojana.shouldDecompose("explain in great detail how neural networks actually learn from training data"));
        check("yojana: a short command does NOT decompose", !Yojana.shouldDecompose("open safari and notes"));
        check("yojana: a normal multi-part (not complex) does NOT decompose",
            !Yojana.shouldDecompose("text mom hello and text dad hi and call sam now"));
        check("yojana: null does NOT decompose", !Yojana.shouldDecompose(null));
        // parser: numbering / bullets / "Step n:" stripped, blanks dropped, capped at 6
        java.util.List<String> subs = Yojana.parseSubGoals("1. run the tests\n2) fix failures\n- update readme\nStep 4: commit");
        check("yojana: parses ordered sub-goals", subs.size() == 4 && subs.get(0).equals("run the tests")
            && subs.get(1).equals("fix failures") && subs.get(2).equals("update readme") && subs.get(3).equals("commit"));
        check("yojana: a single line yields one sub-goal (decompose then declines)",
            Yojana.parseSubGoals("just do the one thing").size() == 1);
        check("yojana: blank/junk lines are dropped",
            Yojana.parseSubGoals("do X\n\n  \n- \ndo Y").equals(java.util.List.of("do X", "do Y")));
        check("yojana: parser caps at 6",
            Yojana.parseSubGoals("aaa\nbbb\nccc\nddd\neee\nfff\nggg\nhhh").size() == 6);
        check("yojana: null reply -> empty", Yojana.parseSubGoals(null).isEmpty());

        // ---- Sambandh (Relationship Graph): extract links from the trace, then query connections ----
        java.util.List<RunContext.Executed> trace = java.util.List.of(
            new RunContext.Executed("fs.write", java.util.Map.<String, Object>of("path", "/Users/y/deck.key", "content", "x"), true, "wrote"),
            new RunContext.Executed("whatsapp", java.util.Map.<String, Object>of("op", "send", "to", "Priya", "text", "here"), true, "sent"),
            new RunContext.Executed("fs.read", java.util.Map.<String, Object>of("path", "notes"), false, "boom"));   // failed + not a path -> ignored
        java.util.List<Sambandh.Link> links = Sambandh.extract("isro deck", trace);
        check("sambandh: extracts topic↔file, topic↔person, person↔file", links.size() == 3);
        check("sambandh: a failed / non-path step contributes nothing",
            links.stream().noneMatch(l -> "notes".equals(l.bKey()) || "notes".equals(l.aKey())));
        check("sambandh: pathArg needs an actual path", "/a/b.txt".equals(Sambandh.pathArg(java.util.Map.of("path", "/a/b.txt")))
            && Sambandh.pathArg(java.util.Map.of("path", "notes")) == null);
        check("sambandh: personArg skips emails and phone numbers",
            "Priya".equals(Sambandh.personArg(java.util.Map.of("to", "Priya")))
            && Sambandh.personArg(java.util.Map.of("to", "priya@x.com")) == null
            && Sambandh.personArg(java.util.Map.of("to", "+919876543210")) == null);
        check("sambandh: a file node displays its basename", Sambandh.display("file", "/Users/y/deck.key").equals("deck.key"));
        check("sambandh: a non-file node displays its key", Sambandh.display("person", "Priya").equals("Priya"));
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-sambandh", ".tsv");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);
            Sambandh g = new Sambandh(f);
            g.observe("isro deck", trace);
            String fp = g.forPrompt("what about the isro deck");
            check("sambandh: forPrompt surfaces the connected file + person", fp.contains("deck.key") && fp.contains("Priya"));
            check("sambandh: forPrompt is quiet for an unrelated query", g.forPrompt("cookie recipe").isEmpty());
            Sambandh reloaded = new Sambandh(f);
            check("sambandh: the graph survives a reload",
                reloaded.size() == 3 && reloaded.forPrompt("isro deck").contains("deck.key"));
        } catch (Exception e) {
            check("sambandh: test threw " + e, false);
        }
    }
    public static void complexity_heavyGoalsPick14b() {
        check("14b: multi-step goal -> COMPLEX",
                FastRouter.complexity("plan a three day trip to jaipur with a budget and a daily schedule")
                        == FastRouter.Complexity.COMPLEX);
        check("14b: analyze/summarize goal -> COMPLEX",
                FastRouter.complexity("analyze this folder and summarize what each project does")
                        == FastRouter.Complexity.COMPLEX);
        check("14b: simple action stays light (not COMPLEX)",
                FastRouter.complexity("open downloads") != FastRouter.Complexity.COMPLEX);
        // The 3B is for greetings only; understanding-work gets a real brain. A terse follow-up used to fall to
        // the 3B (words<=4) - the worst possible model for the case that needs the most understanding.
        check("tier: greeting -> SIMPLE (3B, fast)", FastRouter.complexity("hey there") == FastRouter.Complexity.SIMPLE);
        check("tier: 'thanks' -> SIMPLE", FastRouter.complexity("thanks") == FastRouter.Complexity.SIMPLE);
        check("tier: terse follow-up -> NORMAL (never the 3B)",
                FastRouter.complexity("about mission mars") == FastRouter.Complexity.NORMAL);
        check("tier: a real short question -> NORMAL (7B), not the 3B",
                FastRouter.complexity("what is a monad") == FastRouter.Complexity.NORMAL);
    }
    public static void heavyStreamer_flagParsingAndDefaults() {
        // streamHeavy() flag parsing: only 1/true/yes/on (case-insensitive) enable it; everything else is OFF.
        check("stream-heavy: '1' truthy",    Ai.truthy("1"));
        check("stream-heavy: 'true' truthy",  Ai.truthy("true"));
        check("stream-heavy: 'TRUE' truthy",  Ai.truthy("TRUE"));
        check("stream-heavy: 'yes' truthy",   Ai.truthy("yes"));
        check("stream-heavy: ' On ' truthy",  Ai.truthy(" On "));
        check("stream-heavy: '0' falsy",      !Ai.truthy("0"));
        check("stream-heavy: 'false' falsy",  !Ai.truthy("false"));
        check("stream-heavy: 'off' falsy",    !Ai.truthy("off"));
        check("stream-heavy: '' falsy",       !Ai.truthy(""));
        check("stream-heavy: null falsy",     !Ai.truthy(null));
        check("stream-heavy: garbage falsy",  !Ai.truthy("maybe"));

        // Flag OFF (the default in a clean test env) => the heavy-streamer path is never taken: behaviour unchanged.
        // If the env sets VYOM_STREAM_HEAVY we can't assert OFF, so only check the default when it's actually unset.
        if (System.getenv("VYOM_STREAM_HEAVY") == null && Env.get("VYOM_STREAM_HEAVY") == null)
            check("stream-heavy: default OFF (flag-gated, zero behaviour change)", !Ai.streamHeavy());

        // Heavy streamer runs on its OWN port so it never collides with the fast 4B tier on :8000.
        if (System.getenv("VYOM_COLIBRI_HEAVY_URL") == null && Env.get("VYOM_COLIBRI_HEAVY_URL") == null)
            check("stream-heavy: default endpoint is :8001", Ai.heavyUrl().equals("http://127.0.0.1:8001"));
        check("stream-heavy: heavy URL never the fast :8000", !Ai.heavyUrl().endsWith(":8000"));
    }

    public static void offlineOnly_14bNeverOnline() {
        // Both the raw base and the dedicated planner are offline-only.
        check("offline: qwen2.5:14b is offline-only",    FastRouter.isOfflineOnly("qwen2.5:14b"));
        check("offline: vyom-think:30b is offline-only", FastRouter.isOfflineOnly("vyom-think:30b"));
        // The other tiers are NOT offline-only (they may run online as fast fallbacks).
        check("offline: 7b is not offline-only",  !FastRouter.isOfflineOnly("qwen2.5:7b"));
        check("offline: 3b is not offline-only",  !FastRouter.isOfflineOnly("qwen2.5:3b"));
        check("offline: vyom-fast:3b not offline-only", !FastRouter.isOfflineOnly("vyom-fast:3b"));
        check("offline: null is not offline-only", !FastRouter.isOfflineOnly(null));

        // keep_alive (RAM efficiency): heavy models unload promptly, light models stay warm. Defaults hold
        // unless the env overrides them - so in a clean test env we get the built-in windows.
        boolean envHeavy = System.getenv("VYOM_OLLAMA_KEEPALIVE_HEAVY") != null;
        boolean envLight = System.getenv("VYOM_OLLAMA_KEEPALIVE") != null;
        if (!envHeavy) {
            check("keepAlive: 30b heavy tier unloads fast (30s)", FastRouter.keepAlive("vyom-think:30b").equals("30s"));
            check("keepAlive: 14b heavy tier unloads fast (30s)", FastRouter.keepAlive("qwen2.5:14b").equals("30s"));
        }
        if (!envLight) {
            check("keepAlive: 7b stays warm offline (5m)",  FastRouter.keepAlive("qwen2.5:7b").equals("5m"));
            check("keepAlive: 3b stays warm offline (5m)",  FastRouter.keepAlive("vyom-fast:3b").equals("5m"));
        }
        // Online-aware: when the cloud is the primary brain, a local model is only a fallback and unloads fast -
        // even the light 7B - so a transient cloud hiccup can't pin GB in RAM for five minutes.
        if (!envHeavy) {
            check("keepAlive: 7b unloads fast when cloud is primary (30s)", FastRouter.keepAlive("qwen2.5:7b", true).equals("30s"));
            check("keepAlive: 3b unloads fast when cloud is primary (30s)", FastRouter.keepAlive("vyom-fast:3b", true).equals("30s"));
        }
        if (!envLight)
            check("keepAlive: 7b warm when local is primary (5m)", FastRouter.keepAlive("qwen2.5:7b", false).equals("5m"));

        // Kara (hands) faculty basics + hands↔eyes coordination degrade path.
        Kara kara = new Kara();   // no Netra wired
        check("kara: summary is a 'kara …' line", kara.summary().startsWith("kara "));
        check("kara: see() without the eyes degrades cleanly, no throw",
            kara.see("what's on screen").toLowerCase().contains("vision"));

        // Rate-limit pressure: a burst of 429s trips the guard so optional passes yield quota; it clears on reset.
        FastRouter.resetPressure();
        check("pressure: quiet start -> not under pressure", !FastRouter.underPressure());
        FastRouter.note429(); FastRouter.note429();
        check("pressure: below the trip count -> still clear", !FastRouter.underPressure());
        FastRouter.note429();
        check("pressure: 3 recent 429s -> under pressure", FastRouter.underPressure());
        FastRouter.resetPressure();
        check("pressure: reset clears it", !FastRouter.underPressure());
    }
    public static void validator_rejectsBadSteps() {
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

        // EDGE-B: a placeholder/example URL bound into a fetch/open step is rejected (never executed) so the plan
        // re-asks or ends honestly; a real URL and a ${n} step reference pass. Reproduces the §A7 misbind.
        Registry rw = new Registry();
        rw.register(new Tool() {
            public String name() { return "web.fetch"; }
            public String description() { return ""; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of("url", "about"); }
            public List<String> requiredArgs() { return List.of("url"); }
            public ToolResult run(Map<String, Object> a) { return ToolResult.ok(""); }
        });
        Validator vw = new Validator(rw);
        String[] fakes = {"https://example.com", "http://www.example.org/page", "<url>",
                "https://your-link-here.com", "your-url-here", "https://...", "http://", "https://yoursite.com/x"};
        boolean allRejected = true;
        for (String u : fakes)
            allRejected &= vw.check(List.of(new Step("web.fetch", Map.<String, Object>of("url", u, "about", "x"))))
                    .toString().contains("placeholder/example URL");
        check("validator: placeholder/example URLs are all rejected", allRejected);

        String[] reals = {"https://en.wikipedia.org/wiki/Mars", "http://localhost:8000/x", "${1}",
                "https://news.ycombinator.com", "https://example-site.co.in/real"};
        boolean allPass = true;
        for (String u : reals)
            allPass &= vw.check(List.of(new Step("web.fetch", Map.<String, Object>of("url", u, "about", "x")))).isEmpty();
        check("validator: real URLs and a ${n} reference pass untouched", allPass);

        // the detector itself (unit-level): precise, no false positive on a lookalike real domain
        check("validator: placeholderUrl flags example.com", Validator.placeholderUrl("https://example.com"));
        check("validator: placeholderUrl flags a bare scheme", Validator.placeholderUrl("https://"));
        check("validator: placeholderUrl passes a real example-like domain", !Validator.placeholderUrl("https://example-site.co.in/real"));
        // a placeholder in a NON-url arg (e.g. a search query mentioning example.com) is NOT touched
        Registry rq = new Registry();
        rq.register(new Tool() {
            public String name() { return "web.search"; }
            public String description() { return ""; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of("query"); }
            public List<String> requiredArgs() { return List.of("query"); }
            public ToolResult run(Map<String, Object> a) { return ToolResult.ok(""); }
        });
        check("validator: a non-url arg is never URL-checked",
                new Validator(rq).check(List.of(new Step("web.search", Map.<String, Object>of("query", "reviews of example.com")))).isEmpty());
    }
    public static void cloudPicker_priorities() {
        check("picker: planning leads with frontier", CloudPicker.planOrder().get(0).equals("claude-opus"));
        check("picker: code leads with fast strong groq", CloudPicker.order("debug this function").get(0).equals("groq"));
        check("picker: default leads with fast strong groq", CloudPicker.order("something ordinary").get(0).equals("groq"));
        check("picker: hard reasoning leads with a reasoner", CloudPicker.order("analyze this deeply").get(0).equals("or-deepseek"));
        check("picker: math leads with the reasoner specialist", CloudPicker.order("solve this equation step by step").get(0).equals("magistral"));
        check("picker: code races the code specialist", CloudPicker.order("refactor this function").contains("codestral"));
        check("picker: translate leads with a multilingual model", CloudPicker.order("translate this to arabic").get(0).equals("gemini"));
        check("picker: finance leads with the finance-tuned model", CloudPicker.order("do a discounted cash flow valuation").get(0).equals("or-ling"));
        check("picker: science leads with the open reasoner", CloudPicker.order("explain quantum physics").get(0).equals("hf-deepseek-r1"));
        check("picker: creative leads with the creative model", CloudPicker.order("write a poem about the sea").get(0).equals("hf-lunaris"));
        check("picker: reasoning tags are stripped", CloudModel.stripThink("<think>hmm let me think</think>The answer is 42").equals("The answer is 42"));

        // ---- online() multi-host: host() accessor + the pure probe-host selection ----
        check("net: host() extracts the endpoint host", CloudModel.claudeOpus().host().equals("api.anthropic.com"));
        check("net: host() non-blank for a real provider", !CloudModel.groq().host().isBlank());
        java.util.List<String> fb = java.util.List.of("fallback.example");
        // keyed hosts are used, de-duplicated, blanks dropped, and capped
        check("net: probe hosts use the keyed providers",
                AiRouter.chooseProbeHosts(java.util.List.of("api.groq.com", "api.mistral.ai"), fb, 4)
                        .equals(java.util.List.of("api.groq.com", "api.mistral.ai")));
        check("net: probe hosts de-duplicate",
                AiRouter.chooseProbeHosts(java.util.List.of("a.com", "a.com", "b.com"), fb, 4)
                        .equals(java.util.List.of("a.com", "b.com")));
        check("net: probe hosts drop blanks/nulls",
                AiRouter.chooseProbeHosts(java.util.Arrays.asList("a.com", "", null, "b.com"), fb, 4)
                        .equals(java.util.List.of("a.com", "b.com")));
        check("net: probe hosts are capped",
                AiRouter.chooseProbeHosts(java.util.List.of("a.com", "b.com", "c.com"), fb, 2)
                        .equals(java.util.List.of("a.com", "b.com")));
        check("net: fallback anchors used only when no host is keyed",
                AiRouter.chooseProbeHosts(java.util.List.of(), fb, 4).equals(fb));
        check("net: fallback used when keyed list is all blanks",
                AiRouter.chooseProbeHosts(java.util.Arrays.asList("", (String) null), fb, 4).equals(fb));

        // ---- brain pin (the model knob): LOCAL forces every cloud-model call to no-op so the caller answers
        // on-device. Uses a temp brain file so the real setting is never touched; no network in this test. ----
        try {
            java.nio.file.Path bf = java.nio.file.Files.createTempFile("vyom-brain", ".txt");
            bf.toFile().deleteOnExit();
            java.nio.file.Files.delete(bf);                       // absent -> defaults to AUTO
            AiRouter r = new AiRouter(bf);
            check("brain: defaults to AUTO", r.brain() == AiRouter.Brain.AUTO && r.cloudEnabled());
            check("brain: next() cycles ONLINE->AUTO->LOCAL->ONLINE",
                    AiRouter.Brain.ONLINE.next() == AiRouter.Brain.AUTO && AiRouter.Brain.AUTO.next() == AiRouter.Brain.LOCAL && AiRouter.Brain.LOCAL.next() == AiRouter.Brain.ONLINE);
            java.util.List<String> order = java.util.List.of("groq", "openrouter");
            r.setBrain(AiRouter.Brain.LOCAL);
            check("brain: LOCAL disables cloud", !r.cloudEnabled());
            // every cloud-entry method short-circuits to "" under LOCAL (no network touched)
            check("brain: LOCAL askBest -> empty",        r.askBest("q", "hint").isEmpty());
            check("brain: LOCAL askClouds -> empty",      r.askClouds("q", order).isEmpty());
            check("brain: LOCAL askCloudsStream -> empty", r.askCloudsStream("q", order, s -> {}).isEmpty());
            check("brain: LOCAL askCloudsRace -> empty",  r.askCloudsRace("q", order).isEmpty());
            // the new streaming race must honour the LOCAL pin too, and never touch the sink when pinned local
            boolean[] wrote = { false };
            check("brain: LOCAL askCloudsRaceStream -> empty", r.askCloudsRaceStream("q", order, s -> wrote[0] = true).isEmpty());
            check("brain: LOCAL askCloudsRaceStream -> silent sink", !wrote[0]);
            check("brain: LOCAL askWithTools -> empty",   r.askWithTools("q", "[]", order).isEmpty());
            // persisted: a fresh router on the same file reads LOCAL back
            check("brain: LOCAL persists across reload", new AiRouter(bf).brain() == AiRouter.Brain.LOCAL);
            r.setBrain(AiRouter.Brain.AUTO);
            check("brain: back to AUTO re-enables cloud", r.cloudEnabled());
        } catch (Exception e) {
            check("brain: test threw " + e, false);
        }
    }
}
