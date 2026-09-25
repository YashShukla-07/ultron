import java.util.List;
import java.util.Map;

public class CoreTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    public static void karna_prosody() {
        check("karna: loud + fast + jumpy -> STRESSED", Karna.read(0.8, 0.7, 0.75, 0.1) == Karna.Tone.STRESSED);
        check("karna: quiet + slow + halting -> TIRED", Karna.read(0.25, 0.2, 0.3, 0.6) == Karna.Tone.TIRED);
        check("karna: low + even -> CALM", Karna.read(0.4, 0.2, 0.5, 0.2) == Karna.Tone.CALM);
        check("karna: stressed tone reads as anxious feeling", Karna.toMood(Karna.Tone.STRESSED) == Manas.Mood.ANXIOUS);
        // blend: explicit words win, but a flat text lets the heard tone through
        check("karna: explicit words win over tone",
            Karna.blend(Manas.Mood.GRATEFUL, Karna.Tone.STRESSED) == Manas.Mood.GRATEFUL);
        check("karna: flat words let the voice be heard",
            Karna.blend(Manas.Mood.NEUTRAL, Karna.Tone.TIRED) == Manas.Mood.SAD);
        // reading tone from real PCM (16kHz/16-bit LE mono), on synthetic audio
        check("karna: silence reads as tired", Karna.readPcm(new byte[16000]) == Karna.Tone.TIRED);
        check("karna: too-short audio -> neutral", Karna.readPcm(new byte[100]) == Karna.Tone.NEUTRAL);
        check("karna: null pcm -> neutral", Karna.readPcm(null) == Karna.Tone.NEUTRAL);
        byte[] soft = new byte[16000]; short amp = 400;                     // quiet, steady voice
        for (int i = 0; i < soft.length; i += 2) { soft[i] = (byte)(amp & 0xff); soft[i+1] = (byte)(amp >> 8); }
        check("karna: quiet steady voice reads as calm", Karna.readPcm(soft) == Karna.Tone.CALM);
        // the live-hearing holder: fresh tone colours the next turn, and blends only when words are flat
        Karna.heard(Karna.Tone.TIRED);
        check("karna: a freshly-heard tone is available", Karna.recent() == Karna.Tone.TIRED);
        check("karna: heard tone blends into a flat-text mood", Karna.blend(Manas.read("it's fine"), Karna.recent()) == Manas.Mood.SAD);
    }
    public static void prerna_rewardAndDrive() {
        try {
            java.nio.file.Path d = java.nio.file.Files.createTempDirectory("vyom-prerna");
            Prerna p = new Prerna(d);
            double baseDrive = p.drive();
            p.record("help with taxes", Ahamkara.Confidence.HIGH);
            check("prerna: a confident answer lifts momentum", p.momentum() > 0);
            p.feedback(Manas.Mood.GRATEFUL);   // Yash thanked him -> big reward + a win on that goal
            check("prerna: gratitude is a strong reward", p.momentum() > 0.3);
            check("prerna: the thanked goal becomes a win", p.wins().contains("help with taxes"));
            check("prerna: doing well lowers his drive to grind", p.drive() < baseDrive);
            for (int i = 0; i < 6; i++) p.feedback(Manas.Mood.FRUSTRATED);   // a rough patch
            check("prerna: frustration drops momentum negative", p.momentum() < 0);
            check("prerna: not landing raises his drive", p.drive() > 0.5);
            check("prerna: momentum persists + reloads", Math.abs(new Prerna(d).momentum() - p.momentum()) < 1e-9);
            // his OWN affective state (self-mood) from momentum - warm on a roll, careful after a rough patch, quiet in between
            check("prerna: a good run reads as warm confidence", Prerna.selfMood(0.6).toLowerCase().contains("confidence"));
            check("prerna: a rough patch reads as extra care", Prerna.selfMood(-0.5).toLowerCase().contains("attentive"));
            check("prerna: the neutral band adds no colouring", Prerna.selfMood(0.1).isEmpty());
        } catch (Exception e) { check("prerna: no exception (" + e + ")", false); }
    }
    public static void chetana_globalWorkspace() {
        Chetana c = new Chetana();
        c.clear();
        check("chetana: idle before attending", c.now() == null);
        Chetana.Focus f = c.attend("compare X and Y", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        check("chetana: attend sets the shared now", c.now() == f && c.now().goal.equals("compare X and Y"));
        check("chetana: now carries mood + level", c.now().level == Vivek.Level.HARD && c.now().mood == Manas.Mood.NEUTRAL);
        c.reachedConfidence(Ahamkara.Confidence.HIGH);
        c.weigh(0.8);
        check("chetana: faculties enrich the same focus", c.now().confidence == Ahamkara.Confidence.HIGH && c.now().salience == 0.8);
        for (int i = 0; i < 1100; i++) c.attend("g" + i, Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        check("chetana: stream of consciousness is bounded", c.streamSize() == 1000);
        check("chetana: recent returns the newest foci", c.recent(3).get(2).goal.equals("g1099"));
        // arc: the stream is now READ for a sustained trend (U2 wire) - a rough stretch / a long hard problem
        Chetana c2 = new Chetana();
        c2.attend("q1", Manas.Mood.FRUSTRATED, Vivek.Level.MEDIUM);
        c2.attend("q2", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        c2.attend("q3", Manas.Mood.FRUSTRATED, Vivek.Level.SIMPLE);
        check("chetana: a sustained rough stretch is read from the stream", c2.arc().toLowerCase().contains("acknowledge"));
        Chetana c3 = new Chetana();
        c3.attend("h1", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        c3.attend("h2", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        c3.attend("h3", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        check("chetana: a sustained hard problem is read from the stream", c3.arc().toLowerCase().contains("hard problem"));
        Chetana c4 = new Chetana();
        c4.attend("ok", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        check("chetana: no trend -> no arc directive (most turns untouched)", c4.arc().isEmpty());
    }
    public static void words_boundaryMatch() {
        check("words: 'ugh' does NOT match inside 'through'", !Words.has("why does it go through", "ugh"));
        check("words: 'war' does NOT match inside 'toward'", !Words.has("two trains move toward each other", "war"));
        check("words: 'now' does NOT match inside 'known'", !Words.has("the answer is well known", "now"));
        check("words: whole word 'now' matches", Words.has("do it now please", "now"));
        check("words: punctuation cue '!!!' still matches after a word", Words.has("i need it now!!!", "!!!"));
        check("words: spaced phrase matches", Words.has("react vs vue for this", " vs "));
        check("words: hasAny works", Words.hasAny("this is broken again", List.of("stuck", "again", "frozen")));
    }
    public static void grounding_freshGate() {
        check("grounding: fresh cue detected", Grounding.needsFresh("what is the latest news on mars"));
        check("grounding: no fresh cue", !Grounding.needsFresh("what is recursion in programming"));
        check("grounding: null registry -> empty block", Grounding.web(null, "latest news").isEmpty());
        // (gap 2) live cues still fire...
        check("grounding: 'current' fires", Grounding.needsFresh("who's the current world chess champion"));
        check("grounding: 'price ... right now' fires", Grounding.needsFresh("what's the price of Bitcoin right now"));
        check("grounding: 'weather' fires", Grounding.needsFresh("what's the weather like today"));
        // ...but the old false-positives no longer do
        check("grounding: 'how many' stable fact does NOT fire", !Grounding.needsFresh("how many continents are there"));
        check("grounding: social 'how are you today' does NOT fire", !Grounding.needsFresh("how are you doing today"));
        check("grounding: chained 'ok now compare it' does NOT fire", !Grounding.needsFresh("ok now compare it with the other one"));
        check("grounding: vision 'on my screen right now' does NOT fire", !Grounding.needsFresh("what's on my screen right now"));
    }
    public static void relevance_tokensAndScore() {
        var q = Relevance.tokens("open my Safari browser");
        check("relevance: drops short words", q.contains("safari") && q.contains("browser") && !q.contains("my"));
        check("relevance: overlap score", Relevance.score("User prefers the Safari browser", q) == 2);
        check("relevance: no overlap = 0", Relevance.score("something unrelated", q) == 0);
    }
    public static void stepBudget_stepCap() {
        StepBudget b = StepBudget.forLoop(2, 60);
        check("budget: fresh not exhausted", !b.exhausted());
        b.tick(); b.tick();
        check("budget: exhausted at cap", b.exhausted());
    }
    public static void runContext_traceIndexAndRender() {
        RunContext c = new RunContext(new java.util.LinkedHashMap<>(), StepBudget.unlimited());
        check("ctx: first index is 1", c.nextIndex() == 1);
        c.record("fs.find", Map.of("name", "notes"), true, "/Users/x/notes.txt");
        check("ctx: index advances", c.nextIndex() == 2);
        check("ctx: trace renders result", c.renderTrace().contains("fs.find") && c.renderTrace().contains("notes.txt"));
    }
    public static void conversation_compactsAndKeepsWindow() {
        Conversation c = new Conversation();
        for (int i = 0; i < 50; i++) c.add("ask number " + i, "answer " + i);
        String flow = c.flowContext();
        check("conv: recent turn present", flow.contains("ask number 49"));
        check("conv: old turn summarized (not verbatim in window)", flow.contains("Earlier in this session"));
        Conversation cut = new Conversation();
        cut.add("what time is it", "It is three in the afternoon. Want a reminder?");
        cut.replaceLastOutcome("It is three", "It is three in the afternoon. Want a reminder?");
        check("conv: barge truncates last outcome", cut.flowContext().contains("It is three")
                && !cut.flowContext().contains("Want a reminder"));
        cut.replaceLastOutcome("nope", "some other script entirely");
        check("conv: truncate no-op on mismatch", cut.flowContext().contains("It is three"));

        // contextFor now ALWAYS carries the recent thread (like a mind that holds the conversation), not only
        // when a keyword heuristic fires - this is the "understand context like you" fix.
        Conversation cc = new Conversation();
        cc.add("tell me about ISRO", "ISRO is India's space agency...");
        cc.add("what's the weather", "Looked it up: 30C and clear.");
        // a fresh-looking goal STILL gets the last few turns (was: empty before)
        String fresh = cc.contextFor("give me a fact about jupiter", 20);
        check("conv: contextFor carries recent thread even for a fresh goal",
                fresh.contains("tell me about ISRO") && fresh.contains("weather"));
        // a clear follow-up gets the full window + the resolution instruction
        String follow = cc.contextFor("about its budget", 20);
        check("conv: contextFor resolves follow-ups (carry the subject forward)",
                follow.contains("ISRO") && follow.toLowerCase().contains("carrying the specific subject")
                        || follow.contains("ISRO") && follow.contains("Mars mission"));
        check("conv: empty conversation -> no context", new Conversation().contextFor("hi", 20).isEmpty());

        // /compact: fold the live window into the rolling summary, release the detailed turns, keep continuity.
        Conversation cp = new Conversation();
        cp.add("open the mars report", "Opened mars-report.pdf");
        cp.add("summarize page two", "Page two covers the landing site survey.");
        String report = cp.compact();
        check("conv: compact reports how many turns folded", report.contains("2 turn"));
        // the detailed turns are gone from the live window...
        check("conv: compact clears the live window", !cp.forPrompt().contains("summarize page two"));
        // ...but continuity survives folded into the condensed older summary (export always emits it)
        check("conv: compact keeps continuity in the summary",
                cp.export().contains("OLDER") && cp.export().toLowerCase().contains("mars"));
        // and once a new turn arrives, that summary is carried back into the flow context
        cp.add("and the budget?", "The mission budget is in appendix C.");
        check("conv: compacted summary returns in later flow", cp.flowContext().contains("Earlier in this session"));
        check("conv: compact on empty is a no-op message", new Conversation().compact().contains("Nothing to compact"));
    }
    public static void edit_uniqueMissingAmbiguousMultiline() {
        check("edit: unique replace", "hello world".equals(EditTool.applyUniqueEdit("hello there", "there", "world")));
        check("edit: missing -> null", EditTool.applyUniqueEdit("abc", "zzz", "x") == null);
        check("edit: ambiguous -> null", EditTool.applyUniqueEdit("a a", "a", "b") == null);
        check("edit: count non-overlapping", EditTool.count("aaaa", "aa") == 2);
        check("edit: count zero", EditTool.count("abc", "x") == 0);
        check("edit: multiline snippet", "x\nY\nz".equals(EditTool.applyUniqueEdit("x\nold\nz", "old", "Y")));
        check("edit: literal not regex", "a.c".equals(EditTool.applyUniqueEdit("a[b]c", "[b]", ".")));
    }
    public static void appdirs_atomicWrite() {
        try {
            java.nio.file.Path d = java.nio.file.Files.createTempDirectory("vyom-atomic");
            java.nio.file.Path f = d.resolve("x.txt");
            AppDirs.writeAtomic(f, "hello");
            check("atomic: content written", java.nio.file.Files.readString(f).equals("hello"));
            AppDirs.writeAtomic(f, "world");
            check("atomic: content replaced in place", java.nio.file.Files.readString(f).equals("world"));
            check("atomic: no .tmp left behind", !java.nio.file.Files.exists(d.resolve("x.txt.tmp")));
        } catch (Exception e) {
            check("atomic: test threw " + e, false);
        }
    }
    public static void conversation_exportImportRoundTrip() {
        Conversation a = new Conversation();
        a.add("send hello to yash on whatsapp", "Sent hello to Yash");
        a.add("what time is it", "It's 5pm");
        String data = a.export();
        Conversation b = new Conversation();
        b.importState(data);
        check("convo: round-trips the recent thread", b.forPrompt().equals(a.forPrompt()));
        check("convo: not empty after import", !b.isEmpty());
        Conversation c = new Conversation();
        c.importState(null);
        check("convo: null import is safe + empty", c.isEmpty());
        c.importState("");
        check("convo: blank import is safe + empty", c.isEmpty());
    }
    public static void directSteps_exactSyntaxOnly() {
        Backends be = new Backends(); be.add(new LocalBackend());
        Registry reg = new Registry();
        reg.register(new ClockTool());                                   // a no-arg tool
        reg.register(new WebSearchTool());                               // requires: query
        AiPlanner p = new AiPlanner(reg, null, null, null, null, null);

        check("direct: a bare no-arg tool runs verbatim",
            p.directSteps("clock.now") != null && p.directSteps("clock.now").get(0).tool().equals("clock.now"));
        check("direct: a complete piped step runs verbatim",
            TestHelpers.firstIs(p.directSteps("web.search | query=mars"), "web.search", "query", "mars"));
        check("direct: a near-miss tool name still resolves",
            p.directSteps("web_search | query=mars") != null);
        check("direct: natural language is NOT treated as tool syntax", p.directSteps("open safari please") == null);
        check("direct: a tool word inside prose is NOT hijacked", p.directSteps("ask me about the weather later") == null);
        check("direct: an incomplete step (missing required arg) falls through", p.directSteps("web.search") == null);
        check("direct: unknown tool falls through", p.directSteps("frobnicate | x=1") == null);
        check("direct: null/blank is safe", p.directSteps(null) == null && p.directSteps("  ") == null);
    }
    // Yukti (युक्ति): the DAG plan scheduler. Proves waves respect ${n} data deps + write barriers, and that
    // independent reads batch even across a dependent step. Pure - tested before it's wired into the executor.
    public static void yukti_schedule() {
        java.util.function.Predicate<Step> par = s -> s.tool().equals("read") && !String.valueOf(s.args()).contains("${");
        java.util.function.Predicate<Step> bar = s -> s.tool().equals("write");
        java.util.List<Step> p1 = java.util.List.of(
            new Step("read", java.util.Map.of("q", "a")),
            new Step("read", java.util.Map.of("path", "${1}")),   // a dependent read
            new Step("read", java.util.Map.of("q", "b")));
        int[] w1 = Yukti.schedule(p1, par, bar);
        check("yukti: independent reads batch ACROSS a dependent read", w1[0] == 0 && w1[1] == 1 && w1[2] == 0);

        java.util.List<Step> p2 = java.util.List.of(
            new Step("read", java.util.Map.of("q", "a")),
            new Step("write", java.util.Map.of("path", "x")),
            new Step("read", java.util.Map.of("q", "b")));
        int[] w2 = Yukti.schedule(p2, par, bar);
        check("yukti: a write is a hard barrier (reads ordered before/after)", w2[0] == 0 && w2[1] == 1 && w2[2] == 2);

        java.util.List<Step> p3 = java.util.List.of(
            new Step("read", java.util.Map.of("q", "a")), new Step("read", java.util.Map.of("q", "b")),
            new Step("read", java.util.Map.of("q", "c")));
        check("yukti: all-independent reads collapse to one wave",
            Yukti.waves(p3, par, bar).size() == 1 && Yukti.waves(p3, par, bar).get(0).size() == 3);

        java.util.List<Step> p4 = java.util.List.of(
            new Step("read", java.util.Map.of("q", "a")), new Step("read", java.util.Map.of("p", "${1}")),
            new Step("read", java.util.Map.of("p", "${2}")));
        int[] w4 = Yukti.schedule(p4, par, bar);
        check("yukti: a ${n} chain increases the wave by level", w4[0] == 0 && w4[1] == 1 && w4[2] == 2);

        check("yukti: refs maps 1-based ${n} to 0-based positions",
            Yukti.refs(new Step("read", java.util.Map.of("a", "${3}", "b", "${1}"))).containsAll(java.util.List.of(2, 0)));

        // with the ENGINE's real predicates: two independent web.search steps batch even across a dependent fs.read
        int[] rw = Yukti.schedule(java.util.List.of(
            new Step("web.search", java.util.Map.of("query", "a")),
            new Step("fs.read", java.util.Map.of("path", "${1}")),
            new Step("web.search", java.util.Map.of("query", "b"))),
            VyomEngine::isParallelizable, VyomEngine::isBarrier);
        check("yukti+engine: two searches batch across a dependent read", rw[0] == 0 && rw[1] == 1 && rw[2] == 0);
        int[] ww = Yukti.schedule(java.util.List.of(
            new Step("web.search", java.util.Map.of("query", "a")),
            new Step("fs.write", java.util.Map.of("path", "x", "content", "y")),
            new Step("web.search", java.util.Map.of("query", "b"))),
            VyomEngine::isParallelizable, VyomEngine::isBarrier);
        check("yukti+engine: a write barrier pushes the later search to a new wave", ww[0] == 0 && ww[1] == 1 && ww[2] == 2);
    }
    // Background learning: the LaunchAgent plist is generated purely (no side effects). NOT calling setEnabled
    // here - that would really install a login agent on the test machine.
    public static void background_learning_plist() {
        String p = BackgroundLearning.plist("/jre/bin/java", "vyom.jar:lib/*", java.nio.file.Path.of("/ws"));
        check("bg-learn: plist carries the label", p.contains("<string>com.vyom.learn</string>"));
        check("bg-learn: plist runs 'java -cp <cp> VyomLearn'",
            p.contains("/jre/bin/java") && p.contains("<string>-cp</string>")
            && p.contains("<string>vyom.jar:lib/*</string>") && p.contains("<string>VyomLearn</string>"));
        check("bg-learn: plist starts at login (RunAtLoad)", p.contains("<key>RunAtLoad</key><true/>"));
        check("bg-learn: plist disables the crashing Metal pipeline (keeps image decode)",
            p.contains("<string>-Dsun.java2d.metal=false</string>"));
        check("bg-learn: plist caps the learner's heap", p.contains("<string>-Xmx1024m</string>"));
        check("bg-learn: plist restarts on crash but not on a clean toggle-off exit",
            p.contains("<key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>"));
        check("bg-learn: plist XML-escapes special chars",
            BackgroundLearning.plist("/j&b", "a<b", java.nio.file.Path.of("/w")).contains("&amp;"));
        check("bg-learn: java binary + classpath resolve non-null",
            BackgroundLearning.javaBin() != null && BackgroundLearning.classpath() != null);
    }

    // BackgroundGate: the in-app background mind stands down while a turn is in flight, under QUICK effort, and
    // under a LOCAL brain pin (RAM levers driven by the user's own EFFORT + BRAIN controls). setEffort persists
    // to effort.txt, so we save + restore it; the router uses a temp brain file so the real pin is untouched.
    public static void background_gate() {
        Vivek.Effort saved = Vivek.effort();
        try {
            Vivek.setEffort(Vivek.Effort.AUTO);
            check("bg-gate: allowed when idle + AUTO effort + no LOCAL pin", BackgroundGate.allowed());
            BackgroundGate.enterTurn();
            check("bg-gate: blocked while a user turn is in flight", !BackgroundGate.allowed());
            BackgroundGate.exitTurn();
            check("bg-gate: unblocked once the turn ends", BackgroundGate.allowed() && !BackgroundGate.busy());
            Vivek.setEffort(Vivek.Effort.QUICK);
            check("bg-gate: blocked under QUICK effort", !BackgroundGate.allowed());
            Vivek.setEffort(Vivek.Effort.AUTO);
            java.nio.file.Path bf = java.nio.file.Files.createTempFile("brain-test", ".txt");
            AiRouter r = new AiRouter(bf);
            r.setBrain(AiRouter.Brain.LOCAL);
            check("bg-gate: blocked under a LOCAL brain pin", !BackgroundGate.allowed(r));
            r.setBrain(AiRouter.Brain.AUTO);
            check("bg-gate: allowed again under an AUTO brain", BackgroundGate.allowed(r));
            java.nio.file.Files.deleteIfExists(bf);
        } catch (Exception e) {
            check("bg-gate: no exception (" + e + ")", false);
        } finally {
            Vivek.setEffort(saved);   // restore the user's real effort setting
        }
    }

    // Habits.trivial: greetings, farewell variants, and Hinglish small-talk must not become "habits" that get
    // offered back ("You often hii kya chal raha hai — want me to?" was the bug). Real greeting-led tasks stay.
    public static void habits_trivial_greetings() {
        check("habits: 'byee' (misspelled farewell) is trivial", Habits.trivial("byee"));
        check("habits: 'hii kya chal raha hai' is trivial small-talk", Habits.trivial("hii kya chal raha hai"));
        check("habits: 'kya chal raha hai' is trivial", Habits.trivial("kya chal raha hai"));
        check("habits: 'hey whats up' is trivial", Habits.trivial("hey whats up"));
        check("habits: a real greeting-led task is NOT trivial",
            !Habits.trivial("hi can you refactor the auth module"));
        check("habits: a plain real task is NOT trivial", !Habits.trivial("summarise this pdf for me"));
    }
    // The knowledge stores share ONE SQLite connection. Several use try-with-resources, which closes the handle
    // they were given - so the shared connection must be close-proof, or the first store to run would poison
    // every other store's next query. This locks in that guarantee.
    public static void db_sharedConnectionIsCloseProof() {
        try {
            java.sql.Connection c1 = Db.get();
            if (c1 == null) { check("db: a connection is available", false); return; }
            check("db: get() returns an open connection", !c1.isClosed());
            try (java.sql.Connection c = Db.get()) { /* a caller closes its handle via try-with-resources */ }
            java.sql.Connection c2 = Db.get();
            check("db: a caller's close() does NOT close the shared connection", c2 != null && !c2.isClosed());
            try (java.sql.Statement st = c2.createStatement();
                 java.sql.ResultSet rs = st.executeQuery("SELECT 1")) {
                check("db: the connection is still usable after a caller close", rs.next() && rs.getInt(1) == 1);
            }
        } catch (Exception e) { check("db: no exception (" + e + ")", false); }
    }
}
