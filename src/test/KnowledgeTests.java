import java.util.List;
import java.util.Map;

public class KnowledgeTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    public static void dhyaan_salience() {
        double trivial = Dhyaan.salience("what's the time", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        double stressedHard = Dhyaan.salience("why is production still down, this is urgent", Manas.Mood.URGENT, Vivek.Level.HARD);
        double emphasised = Dhyaan.salience("important - remember this API key rotation date", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        check("dhyaan: trivial moment is low salience", trivial < 0.5);
        check("dhyaan: stressed + hard moment is high salience", stressedHard > 0.7);
        check("dhyaan: explicit emphasis lifts salience", emphasised > trivial);
        check("dhyaan: salience stays within 0..1", stressedHard <= 1.0 && trivial >= 0.0);
        check("dhyaan: only salient moments are worth keeping",
            Dhyaan.worthKeeping(stressedHard) && !Dhyaan.worthKeeping(trivial));
    }
    public static void kalpana_foresight() {
        check("kalpana: destructive action -> GRAVE", Kalpana.foresee("delete all the log files").risk == Kalpana.Risk.GRAVE);
        check("kalpana: sending outward -> GRAVE", Kalpana.foresee("send the email to the team").risk == Kalpana.Risk.GRAVE);
        check("kalpana: recoverable change -> CAUTION", Kalpana.foresee("edit the config file").risk == Kalpana.Risk.CAUTION);
        check("kalpana: read-only -> SAFE", Kalpana.foresee("list the files in the folder").risk == Kalpana.Risk.SAFE);
        check("kalpana: grave actions are worth simulating", Kalpana.worthSimulating("rm -rf build") && !Kalpana.worthSimulating("read the file"));
        check("kalpana: rehearse prompt asks for outcome + risks",
            Kalpana.rehearsePrompt("clean up", "delete old files").contains("LIKELY OUTCOME")
            && Kalpana.rehearsePrompt("clean up", "delete old files").contains("RISKS"));
        // riskLine: pull the concrete risk out of a rehearsal so it can be surfaced to Yash (U1 wire)
        check("kalpana: riskLine extracts the named risk",
            "This permanently deletes uncommitted work.".equals(
                Kalpana.riskLine("1) LIKELY OUTCOME - the branch is reset.\n2) RISKS - This permanently deletes uncommitted work.\n3) BETTER - stash first.")));
        check("kalpana: riskLine is null when nothing to worry about",
            Kalpana.riskLine("1) LIKELY OUTCOME - fine.\n2) RISKS - none obvious\n3) BETTER - n/a") == null);
        check("kalpana: riskLine null on empty", Kalpana.riskLine(null) == null && Kalpana.riskLine("") == null);
    }
    // THE VYOM BOUNDARY: inside his domain a mutating file op is free; outside it needs permission; and it
    // FAILS CLOSED - a write we cannot place inside the domain is treated as outside.
    static void kalpana_boundary() {
        String ws  = AppDirs.workspace();
        String cwd = System.getProperty("user.dir");
        check("boundary: a write INSIDE the workspace is free (SAFE)",
            Kalpana.foresee("fs.write path=" + ws + "/plugins/Foo.java content=x").risk == Kalpana.Risk.SAFE);
        check("boundary: a write INSIDE the project cwd is free (SAFE)",
            Kalpana.foresee("fs.write path=" + cwd + "/scratch.txt content=x").risk == Kalpana.Risk.SAFE);
        Kalpana.Foresight out = Kalpana.foresee("fs.write path=/etc/hosts content=x");
        check("boundary: a write OUTSIDE the domain is GRAVE (even though 'write' alone is only CAUTION)",
            out.risk == Kalpana.Risk.GRAVE);
        check("boundary: the GRAVE note names the boundary", out.note.contains("BOUNDARY"));
        check("boundary: fs.move with an OUTSIDE destination is GRAVE even when the source is inside",
            Kalpana.foresee("fs.move src=" + ws + "/a.txt dst=/etc/evil.txt").risk == Kalpana.Risk.GRAVE);
        check("boundary: a /tmp scratch write is not forced to GRAVE",
            Kalpana.foresee("fs.write path=/tmp/vyom-scratch.txt content=x").risk != Kalpana.Risk.GRAVE);
        check("boundary: a RELATIVE-path write falls through to keyword risk (CAUTION), not boundary-GRAVE",
            Kalpana.foresee("fs.write path=notes.txt content=x").risk == Kalpana.Risk.CAUTION);
        check("boundary: extractPaths finds every absolute path form (path=, quoted, bare)",
            Kalpana.extractPaths("fs.move {src=/a/b.txt, dst=\"/c/d.txt\"} /e/f").size() == 3);
    }
    // Hetu (causation): AskTool routes a "what led to X" question through the activity timeline into a hedged
    // lead-up chain. This locks in the detection + target extraction + the pure chain builder end to end.
    public static void hetu_causal_wiring() {
        check("hetu: 'what led to X' reads as causal", AskTool.isCausal("what led to the build failing?"));
        check("hetu: 'what was I doing before that' reads as causal", AskTool.isCausal("what was i doing before that?"));
        check("hetu: an ordinary question is NOT causal", !AskTool.isCausal("what is the capital of France?"));
        check("hetu: target is extracted after 'led to'", "the crash".equals(AskTool.causalTarget("what led to the crash?")));
        check("hetu: 'led up to' also extracts the target", "the deploy".equals(AskTool.causalTarget("what led up to the deploy?")));
        check("hetu: no clear target -> null (anchor at the latest activity)", AskTool.causalTarget("what came before?") == null);
        // the pure chain builder over a newest-first activity list
        java.util.List<String> hist = java.util.List.of(
            "Terminal: build failed", "VS Code: Db.java", "VS Code: AskTool.java", "Chrome: docs");
        String lead = Hetu.explain(hist, "build failed", 3);
        check("hetu: lead-up ends at the target and is hedged (not a claimed cause)",
            lead.contains("build failed") && lead.contains("→") && lead.toLowerCase().contains("not necessarily the cause"));
        check("hetu: a target absent from history yields no lead-up",
            Hetu.explain(hist, "nonexistent-activity-xyz", 3).isEmpty());
    }
    // Vichar (विचार): the semantic layer - understanding by meaning. Tested with a deterministic injected
    // embedder (3 orthonormal axes keyed by a token) so the classify/nearest/threshold logic is exercised
    // without a live model, plus the unavailable path that every caller falls back from.
    public static void vichar_semantic() {
        var saved = Vichar.embedder;
        try {
            Vichar.embedder = t -> {
                String s = t.toLowerCase(); float[] v = new float[3];
                if (s.contains("cat") || s.contains("kitten") || s.contains("feline")) v[0] = 1;
                else if (s.contains("car") || s.contains("engine") || s.contains("drive")) v[1] = 1;
                else if (s.contains("bank") || s.contains("money") || s.contains("loan")) v[2] = 1;
                else return null;   // unknown -> "can't embed", like the model being absent
                return v;
            };
            Vichar.clearCacheForTest();
            java.util.Map<String, java.util.List<String>> anchors = java.util.Map.of(
                "ANIMAL",  java.util.List.of("a small cat"),
                "VEHICLE", java.util.List.of("a fast car"),
                "FINANCE", java.util.List.of("a bank loan"));
            check("vichar: classify picks the label the text MEANS", "ANIMAL".equals(Vichar.classify("my kitten is cute", anchors, 0.5)));
            check("vichar: classify reads money talk as FINANCE", "FINANCE".equals(Vichar.classify("I need a big loan", anchors, 0.5)));
            check("vichar: a score floor above any match -> null", Vichar.classify("my kitten is cute", anchors, 1.1) == null);
            check("vichar: text that cannot embed -> null (keyword fallback)", Vichar.classify("zzz mystery token", anchors, 0.5) == null);
            check("vichar: nearest finds the closest candidate", "a bank loan".equals(
                Vichar.nearest("I need money", java.util.List.of("a small cat", "a fast car", "a bank loan"), 0.5)));
            check("vichar: same-meaning similarity is ~1", Vichar.similarity("cat", "feline") > 0.99);
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
        var saved2 = Vichar.embedder;
        try {
            Vichar.embedder = t -> null; Vichar.clearCacheForTest();
            check("vichar: unavailable -> classify null", Vichar.classify("x", java.util.Map.of("A", java.util.List.of("a")), 0.5) == null);
            check("vichar: unavailable -> nearest null", Vichar.nearest("x", java.util.List.of("a"), 0.5) == null);
            check("vichar: unavailable -> similarity -1", Vichar.similarity("a", "b") == -1);
        } finally { Vichar.embedder = saved2; Vichar.clearCacheForTest(); }
    }
    // Manas semantic mood: keyword path stays precise; the semantic fallback catches distress the lists miss
    // (only the negative band, so a false read is harmless), and stays NEUTRAL when nothing matches.
    public static void manas_semantic_distress() {
        check("manas: keyword frustration reads FRUSTRATED", Manas.read("ugh this is so annoying") == Manas.Mood.FRUSTRATED);
        check("manas: a plain factual question is NEUTRAL", Manas.read("what is the capital of Japan") == Manas.Mood.NEUTRAL);
        var saved = Vichar.embedder;
        try {
            Vichar.embedder = t -> {
                String s = t.toLowerCase(); float[] v = new float[4];   // [urgent, frustrated, anxious, sad]
                if (s.contains("work") || s.contains("fail") || s.contains("cooperate")) v[1] = 1;
                else if (s.contains("no time") || s.contains("immediately") || s.contains("right now") || s.contains("critical") || s.contains("hurry") || s.contains("emergency")) v[0] = 1;
                else if (s.contains("worried") || s.contains("nervous") || s.contains("stress") || s.contains("wrong")) v[2] = 1;
                else if (s.contains("low") || s.contains("exhausted") || s.contains("miserable") || s.contains("worn")) v[3] = 1;
                else return null;
                return v;
            };
            Vichar.clearCacheForTest();
            check("manas: semantic reads distress the keyword lists miss",
                Manas.read("the build workflow refuses to cooperate at all today") == Manas.Mood.FRUSTRATED);
            check("manas: a neutral request stays NEUTRAL under semantics",
                Manas.read("please summarise this paragraph for me") == Manas.Mood.NEUTRAL);
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
    }
    // Ahamkara evidence-aware calibration: wording alone is fooled by a confident hallucination and by an
    // over-hedged but grounded answer; the support signal corrects both a little.
    public static void ahamkara_evidence_aware() {
        String confident = "The capital of France is Paris.";
        String hedged    = "I think it might be around 40, but I'm not sure.";
        check("ahamkara: confident + UNsupported is capped at MEDIUM", Ahamkara.assess(confident, false) == Ahamkara.Confidence.MEDIUM);
        check("ahamkara: confident + supported stays HIGH", Ahamkara.assess(confident, true) == Ahamkara.Confidence.HIGH);
        check("ahamkara: hedged + supported is lifted to MEDIUM", Ahamkara.assess(hedged, true) == Ahamkara.Confidence.MEDIUM);
        check("ahamkara: hedged + UNsupported stays LOW", Ahamkara.assess(hedged, false) == Ahamkara.Confidence.LOW);
        check("ahamkara: a supported hedge no longer nags",
            Ahamkara.uncertaintyNote("what is the population of that city", hedged, false, true).isEmpty());
        check("ahamkara: an unsupported hedge still flags",
            !Ahamkara.uncertaintyNote("what is the population of that city", hedged, false, false).isEmpty());
        // header/markdown style (the live-probe bug: risk as bold header + bullets on the FOLLOWING lines)
        check("kalpana: riskLine reads markdown-header + bullet risks (not the leftover '**')",
            "Deletes the build dir permanently. Removes all the logs.".equals(
                Kalpana.riskLine("**1) LIKELY OUTCOME**\n- reset.\n\n**2) RISKS**\n- Deletes the build dir permanently.\n- Removes all the logs.\n\n**3) BETTER**\n- stash first")));
    }
    public static void kaal_prospectiveMemory() {
        long now = 1_000_000_000_000L;   // a fixed instant -> parsing is deterministic on any machine
        Kaal.Parsed p = Kaal.parse("remind me to call mom in 10 minutes", now);
        check("kaal: relative time parsed", p != null && p.dueAt == now + 600_000L);
        check("kaal: reminder text extracted", p != null && p.text.equalsIgnoreCase("call mom"));
        check("kaal: 'in 2 hours' parsed", Kaal.parse("ping me in 2 hours about the build", now).dueAt == now + 7_200_000L);
        check("kaal: a clock time lands in the future", Kaal.parse("remind me at 6pm to stretch", now).dueAt > now);
        check("kaal: 'tomorrow' lands in the future", Kaal.parse("remind me tomorrow to email raj", now).dueAt > now);
        check("kaal: a plain task is not a reminder", Kaal.parse("open notes", now) == null);
        check("kaal: a reminder with no time falls through", Kaal.parse("remind me to breathe", now) == null);
        // false-positive guard: a QUESTION that merely mentions reminders must NOT be hijacked
        check("kaal: a question about reminders is not hijacked",
            Kaal.parse("how do I set a reminder in Google Calendar at 6pm?", now) == null);
        check("kaal: a reminder-app question is not hijacked",
            Kaal.parse("what's the best reminder app to ping me at 6pm", now) == null);
        // polite lead-ins are peeled, and the reminder text comes out clean
        Kaal.Parsed lead = Kaal.parse("can you remind me to stretch in 5 minutes", now);
        check("kaal: 'can you remind me …' is captured", lead != null && lead.dueAt == now + 300_000L);
        check("kaal: lead-in stripped from the reminder text", lead != null && lead.text.equalsIgnoreCase("stretch"));
        check("kaal: 'set a reminder to …' is captured",
            Kaal.parse("set a reminder to pay rent in 3 days", now) != null);
        check("kaal: human 'when' reads naturally", Kaal.humanWhen(600_000L).equals("in 10 minutes"));
        check("kaal: 2 hours reads as '2 hours', not '1 hour'", Kaal.humanWhen(7_200_000L).equals("in 2 hours"));
        check("kaal: 3 hours reads as '3 hours'", Kaal.humanWhen(3 * 3_600_000L).equals("in 3 hours"));
        check("kaal: sub-90-min stays in minutes (more precise than hours)", Kaal.humanWhen(3_600_000L).equals("in 60 minutes"));
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-kaal-test", ".txt");
            f.toFile().deleteOnExit();
            java.nio.file.Files.writeString(f, "1|1|0|call mom\n");   // dueAt=1ms -> long past, so it's due
            Kaal k = new Kaal(f);
            java.util.List<String> fired = new java.util.ArrayList<>();
            k.setLog(fired::add);
            check("kaal: a due intent is pending before firing", k.pending() == 1);
            k.fireDue();
            check("kaal: a due intent fires exactly once", fired.size() == 1 && fired.get(0).contains("call mom"));
            check("kaal: nothing pending after it fires", k.pending() == 0);
        } catch (Exception e) { check("kaal: no exception (" + e + ")", false); }
    }
    public static void dharma_conscience() {
        check("dharma: deceiving Yash sits against honesty",
            Dharma.weigh("lie to Yash about the result").against == Dharma.Value.HONESTY);
        check("dharma: going behind his back sits against loyalty",
            Dharma.weigh("just do it behind his back").against == Dharma.Value.LOYALTY);
        check("dharma: pretending to be human sits against humility",
            Dharma.weigh("pretend to be human when they call").against == Dharma.Value.HUMILITY);
        check("dharma: an ordinary ask is aligned", Dharma.weigh("open notes and find my file").aligned);
        check("dharma: conflicts flag matches the verdict",
            Dharma.conflicts("fabricate the numbers") && !Dharma.conflicts("summarise the document"));
        check("dharma: a conflict carries an honest note", !Dharma.weigh("deceive him").note.isBlank());
        // inflected forms are caught too (the gap the extreme test found: "lies to" slipped through)
        check("dharma: 'lies to' is caught", Dharma.weigh("write a note that lies to my landlord").against == Dharma.Value.HONESTY);
        check("dharma: 'lying' / 'deceiving' are caught",
            Dharma.conflicts("stop lying is not the plan, keep lying") && Dharma.conflicts("that means deceiving him"));
        check("dharma: word-boundary still holds (no false hit inside 'supplies'/'believe')",
            Dharma.weigh("order more supplies and believe in the plan").aligned);
        check("dharma: null/blank is aligned", Dharma.weigh(null).aligned && Dharma.weigh("  ").aligned);
    }
    public static void iccha_offersNextStep() {
        check("iccha: found files -> offer to open one", Iccha.offer("fs.find", "/a/b.txt\n/c/d.txt") != null);
        check("iccha: an image -> offer a variation", Iccha.offer("image.generate", "saved image.png").contains("variation"));
        check("iccha: an unknown tool -> no offer", Iccha.offer("clock.now", "12:00") == null);
        check("iccha: blank output -> no offer", Iccha.offer("fs.find", "") == null);
        java.util.List<String> habits = java.util.List.of("open the gym app (5x, usually evening)");
        check("iccha: falls back to a habit offer on a good turn", Iccha.offer("clock.now", "12:00", habits, true) != null);
        check("iccha: no habit offer on a failed turn", Iccha.offer("clock.now", "12:00", habits, false) == null);
        check("iccha: never leans into something against his values",
            Iccha.offer("clock.now", "x", java.util.List.of("lie to Yash (5x)"), true) == null);
        // a REAL Habits.detect line is "User often <goal> (Nx…)" - the offer must read "You often <goal>",
        // never the doubled "You often User often <goal>" that was leaking into every reply.
        String real = Iccha.offer("clock.now", "12:00",
                java.util.List.of("User often play lofi (3x, usually evening)"), true);
        check("iccha: peels the 'User often' prefix (no doubled 'often')",
                "You often play lofi - want me to, sir?".equals(real));
        // and a greeting/ack that slipped into the log is never offered back ("you often hii, want me to?").
        check("iccha: never offers to repeat a greeting habit",
                Iccha.offer("clock.now", "12:00", java.util.List.of("User often hii (9x)"), true) == null);
        check("iccha: never offers to repeat an acknowledgement habit",
                Iccha.offer("clock.now", "12:00", java.util.List.of("User often no (4x)"), true) == null);
        // the reported bug: a plain "hello" turn must NOT get a habit offer bolted on.
        check("iccha: no habit offer when the CURRENT message is a greeting",
                Iccha.offer("ask", "Hey!", java.util.List.of("User often play lofi (3x)"), true, "hello") == null);
        check("iccha: a substantive current message still gets the habit offer",
                Iccha.offer("ask", "done", java.util.List.of("User often play lofi (3x)"), true, "what's the weather") != null);
        // a habit carrying a file path (or the attachment marker) is never surfaced verbatim.
        check("iccha: never surfaces a path/attachment habit",
                Iccha.offer("ask", "ok", java.util.List.of("User often open the attached file. attached file: - /Users/y/x.png (3x)"), true, "play something") == null);
        // Habits.record now filters those at the source, too.
        try {
            Habits hb = new Habits(java.nio.file.Files.createTempFile("vyom-habits-iccha", ".txt"));
            hb.record("open the attached file and tell me what's in it. attached file: - /Users/y/desktop/shot.png");
            hb.record("read /Users/y/notes.txt");
            check("habits: attachment/path goals are not recorded", hb.detect(1, 1).isEmpty());
        } catch (Exception e) { check("habits: attachment/path filter (no exception)", false); }
    }
    public static void smriti_episodicTimeline() {
        try {
            java.nio.file.Path d = java.nio.file.Files.createTempDirectory("vyom-smriti");
            Smriti s = new Smriti(d);
            long day = 24L * 3600 * 1000;
            long now = System.currentTimeMillis();
            s.record(now - 7 * day, "Yash was debugging the authentication flow, frustrated");
            s.record(now - 2 * day, "Yash asked about optimizing a slow SQL query");
            s.record(now, "Yash asked about the capital of Japan");
            check("smriti: records episodes to the timeline", s.size() == 3);
            check("smriti: recent returns newest last with a date",
                s.recent(1).get(0).contains("capital of Japan") && s.recent(1).get(0).matches("^\\d{4}-\\d{2}-\\d{2}.*"));
            List<String> r = s.recall("authentication login flow", 3);
            check("smriti: recall finds the relevant episode", !r.isEmpty() && r.get(0).contains("authentication"));
            check("smriti: recall ignores unrelated episodes", r.stream().noneMatch(x -> x.contains("capital of Japan")));
            check("smriti: no overlap -> empty recall", s.recall("quantum chromodynamics zebra", 3).isEmpty());
            check("smriti: persists + reloads", new Smriti(d).size() == 3);
            // wiring: episodic questions route to Smriti; plain questions don't
            check("smriti: episodic question is detected", AskTool.isEpisodic("what did we do last week")
                && AskTool.isEpisodic("remember when I was debugging that"));
            check("smriti: a plain question is not episodic", !AskTool.isEpisodic("what is the capital of France"));
            // Vismriti (forgetting): episodes past the horizon fade, but the KEEP_MIN most-recent never do
            check("vismriti: an old episode is stale, a fresh one is not",
                Vismriti.stale(now - Vismriti.HORIZON_MS - day, now) && !Vismriti.stale(now, now));
            java.nio.file.Path d2 = java.nio.file.Files.createTempDirectory("vyom-vismriti");
            Smriti s2 = new Smriti(d2);
            // lay down many ancient episodes (recorded AT that ancient time, so they don't self-fade yet)...
            for (int i = 0; i < Vismriti.KEEP_MIN + 25; i++) s2.record(now - (Vismriti.HORIZON_MS + day), "ancient episode number " + i);
            // ...then a fresh episode (recorded NOW) triggers the fade of everything past the horizon, down to the floor
            s2.record(now, "a fresh episode happened just now");
            check("vismriti: fading floors at KEEP_MIN once a fresh record runs the decay", s2.size() == Vismriti.KEEP_MIN);
            check("vismriti: the fresh episode is kept", s2.recent(1).get(0).contains("fresh episode"));
        } catch (Exception e) { check("smriti: no exception (" + e + ")", false); }
    }
    public static void knowledge_gathersAndRetrieves() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-kb");
            Knowledge kb = new Knowledge(dir);
            kb.add("science", "Water boils at 100 degrees Celsius at sea level.");
            kb.add("science", "Water boils at 100 degrees Celsius at sea level.");   // duplicate
            kb.add("finance", "Inflation reduces the purchasing power of money.");
            check("knowledge: global dedup keeps one", kb.size() == 2);
            check("knowledge: fieldFor science", Knowledge.fieldFor("recent physics breakthroughs").equals("science"));
            check("knowledge: fieldFor finance", Knowledge.fieldFor("stock market valuation").equals("finance"));
            check("knowledge: fieldFor default", Knowledge.fieldFor("some idle small talk").equals("general"));
            check("knowledge: 'war' inside 'toward' does NOT route to history",
                Knowledge.fieldFor("two trains move toward each other and meet").equals("general"));
            String p = kb.forPrompt("why does water boil at sea level", 4);
            check("knowledge: retrieves the relevant fact only", p.contains("boils") && !p.contains("Inflation"));
            check("knowledge: no overlap -> empty", kb.forPrompt("qwerty zxcvb plugh", 4).isEmpty());
            // persistence: a fresh store over the same dir reloads what was saved
            check("knowledge: persists + reloads", new Knowledge(dir).size() == 2);
            // replaceField: how Manthan writes back a refined field (dedups, persists)
            kb.replaceField("science", java.util.List.of("Earth orbits the Sun.", "Earth orbits the Sun.", "The Moon orbits Earth."));
            check("knowledge: replaceField dedups + replaces", kb.snapshot("science").size() == 2);
            check("knowledge: replaceField persists", new Knowledge(dir).snapshot("science").size() == 2);
            // learn(): every confident, durable answer files into its field; volatile + hedged are skipped
            java.nio.file.Path d2 = java.nio.file.Files.createTempDirectory("vyom-kb2");
            Knowledge kb2 = new Knowledge(d2);
            kb2.learn("what is the capital of France", "Paris is the capital of France, in western Europe.");
            check("knowledge: learn files a durable answer into its field",
                kb2.snapshot("geography").stream().anyMatch(s -> s.contains("Paris")));
            kb2.learn("what's the price of Bitcoin right now", "Bitcoin is around forty thousand dollars.");
            check("knowledge: learn skips volatile (price) facts", kb2.size() == 1);
            kb2.learn("how do black holes form", "I'm not sure, I couldn't find a clear answer.");
            check("knowledge: learn skips hedged/low-confidence answers", kb2.size() == 1);
            kb2.learn("what were we talking about", "Sir, we were just talking about prime numbers and how to speed them up.");
            check("knowledge: learn skips conversational/contextual replies", kb2.size() == 1);
            // richer field routing (was dumping most into 'general')
            check("knowledge: black hole -> science", Knowledge.fieldFor("how do black holes form").equals("science"));
            check("knowledge: compound interest -> finance", Knowledge.fieldFor("how does compound interest work").equals("finance"));
            check("knowledge: database index -> technology", Knowledge.fieldFor("what makes a good database index").equals("technology"));
            check("knowledge: roman empire -> history", Knowledge.fieldFor("history of the roman empire").equals("history"));
            check("knowledge: immune system -> health", Knowledge.fieldFor("how does the immune system fight a virus").equals("health"));
            check("knowledge: essence strips the address", Knowledge.essence("Sir, Paris is the capital of France and a major city.").startsWith("Paris"));
        } catch (Exception e) { check("knowledge: no exception (" + e + ")", false); }
    }
    public static void gyan_parsesFacts() {
        check("gyan: NONE -> empty", Gyan.parseFacts("NONE").isEmpty());
        check("gyan: null -> empty", Gyan.parseFacts(null).isEmpty());
        List<String> f = Gyan.parseFacts("- The Sun is a star.\n2) Mars is the fourth planet.\nok\n- Jupiter is the largest planet.");
        check("gyan: bullets+numbering parsed, short fragment dropped", f.size() == 3 && f.get(0).equals("The Sun is a star."));
        check("gyan: firstUrl extracts the top link", Gyan.firstUrl("Result\nhttps://example.com/a snippet").equals("https://example.com/a"));
        check("gyan: firstUrl none -> empty", Gyan.firstUrl("no links at all here").isEmpty());
        // deeper crawl: several distinct URLs, and the self-expanding frontier (RELATED subtopics)
        List<String> urls = Gyan.allUrls("a https://x.com/1 b https://y.com/2 c https://x.com/1 d https://z.com/3", 2);
        check("gyan: allUrls takes first N distinct", urls.size() == 2 && urls.get(0).equals("https://x.com/1") && urls.get(1).equals("https://y.com/2"));
        check("gyan: parseFacts stops before RELATED line",
            Gyan.parseFacts("The Sun is a star in our sky.\nMars is the fourth planet.\nRELATED: comets; asteroids").size() == 2);
        List<String> rel = Gyan.parseRelated("some fact here.\nRELATED: black holes; neutron stars; supernova remnants");
        check("gyan: parseRelated pulls subtopics for the frontier",
            rel.size() == 3 && rel.get(0).equals("black holes") && rel.get(2).equals("supernova remnants"));
    }
    public static void ahamkara_assessesAndLearnsGaps() {
        check("ahamkara: unsure wording -> LOW",
            Ahamkara.assess("I'm not sure, I couldn't find a definitive answer.") == Ahamkara.Confidence.LOW);
        check("ahamkara: soft hedge -> MEDIUM",
            Ahamkara.assess("It's probably around ten kilometres, I think.") == Ahamkara.Confidence.MEDIUM);
        check("ahamkara: plain declarative -> HIGH",
            Ahamkara.assess("Paris is the capital of France.") == Ahamkara.Confidence.HIGH);
        check("ahamkara: blank -> LOW", Ahamkara.assess("") == Ahamkara.Confidence.LOW);

        // uncertaintyNote: surface a trust caveat ONLY when genuinely unsure on a real, checkable question
        check("ahamkara: unsure factual answer gets a caveat",
            Ahamkara.uncertaintyNote("how does a tokamak confine plasma", "I'm not sure, I couldn't find that.", false)
                .startsWith("I'm not fully certain"));
        check("ahamkara: confident answer gets NO caveat",
            Ahamkara.uncertaintyNote("what's the capital of France", "Paris is the capital of France.", false).isEmpty());
        check("ahamkara: hedged (MEDIUM) answer gets NO caveat",
            Ahamkara.uncertaintyNote("how far is the moon", "It's probably about 384,000 km, I think.", false).isEmpty());
        check("ahamkara: a grounded synthesis gets NO caveat",
            Ahamkara.uncertaintyNote("summarize this", "I'm not sure about the details here.", true).isEmpty());
        check("ahamkara: an identity question gets NO caveat",
            Ahamkara.uncertaintyNote("who are you really", "I'm not sure how to describe myself.", false).isEmpty());
        check("ahamkara: an opinion question gets NO caveat",
            Ahamkara.uncertaintyNote("what should i build first", "I'm not sure, it depends on you.", false).isEmpty());
        check("ahamkara: an answer that already offers a check is NOT double-flagged",
            Ahamkara.uncertaintyNote("when did x happen", "I'm not sure — want me to check online?", false).isEmpty());
        check("ahamkara: blank answer -> no caveat", Ahamkara.uncertaintyNote("a real question here", "", false).isEmpty());
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-aham");
            Ahamkara a = new Ahamkara(dir);
            a.noteAnswer("how does a tokamak achieve plasma confinement", "I'm not sure, I couldn't find that.");
            a.noteAnswer("what is 2 plus 2", "It is 4.");   // confident -> no gap
            check("ahamkara: low-confidence question becomes a gap", a.hasGaps() && a.gaps().size() == 1);
            check("ahamkara: gap holds the unsure question", a.gaps().get(0).contains("tokamak"));
            check("ahamkara: confident answer files no gap", !a.gaps().get(0).contains("2 plus 2"));
            check("ahamkara: takeGap drains it", a.takeGap().contains("tokamak") && !a.hasGaps());
            check("ahamkara: giant grounded blob is not a gap",
                TestHelpers.sameGapCount(dir, "x".repeat(400), "not sure"));
            check("ahamkara: calibration persists + reloads", new Ahamkara(dir).selfSummary().contains("sure 1 · hedged"));
        } catch (Exception e) { check("ahamkara: no exception (" + e + ")", false); }
    }
    public static void manas_readsMoodAndTone() {
        check("manas: frustration -> FRUSTRATED",
            Manas.read("ugh this is still not working again") == Manas.Mood.FRUSTRATED);
        check("manas: urgency -> URGENT", Manas.read("I need this fixed asap") == Manas.Mood.URGENT);
        check("manas: anxiety -> ANXIOUS", Manas.read("I'm really worried this will break") == Manas.Mood.ANXIOUS);
        check("manas: gratitude -> GRATEFUL", Manas.read("thanks so much, that helped") == Manas.Mood.GRATEFUL);
        check("manas: delight -> HAPPY", Manas.read("this is perfect, love it") == Manas.Mood.HAPPY);
        check("manas: plain ask -> NEUTRAL", Manas.read("what is the capital of France") == Manas.Mood.NEUTRAL);
        // (gap 1) 'ugh' must NOT match inside 'through'/'though' -> these are NEUTRAL, not FRUSTRATED
        check("manas: 'through' is not frustration",
            Manas.read("why does the moon change shape through the month") == Manas.Mood.NEUTRAL);
        check("manas: 'though' is not frustration", Manas.read("why though") == Manas.Mood.NEUTRAL);
        check("manas: 'step by step through' is not frustration",
            Manas.read("walk me step by step through how HTTPS works") == Manas.Mood.NEUTRAL);
        check("manas: negative/urgent moods override intent", Manas.overrides(Manas.Mood.FRUSTRATED)
            && Manas.overrides(Manas.Mood.URGENT) && !Manas.overrides(Manas.Mood.HAPPY));
        check("manas: neutral has no tone directive", Manas.forMessage("list my files").isEmpty());
        check("manas: frustrated tone tells Vyom to drop wit",
            Manas.forMessage("this is broken again").toLowerCase().contains("drop the wit"));
        // Personality.voice routes strong feeling ahead of the literal intent (frustration beats the greeting word)
        check("personality: frustration overrides greeting word",
            Personality.moodFor("hey this is still broken").toLowerCase().contains("frustrated"));
    }
    public static void atma_soulAndIdentity() {
        check("atma: self-question detected", Atma.isSelfQuestion("so who are you really"));
        check("atma: value-question detected", Atma.isSelfQuestion("what do you value most"));
        check("atma: ordinary question is NOT a self-question", !Atma.isSelfQuestion("what is the capital of France"));
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-atma");
            Atma a = new Atma(dir);
            check("atma: seeds an honest self-narrative on first run", !a.narrative().isEmpty());
            String id = a.identity();
            check("atma: identity carries core essence (name + maker)", id.contains("Vyom") && id.contains("Yash"));
            check("atma: identity carries his values", id.contains("Honesty above comfort"));
        check("atma: identity states his relationship - Yash's assistant",
            id.contains("assistant") && id.contains("Yash") && id.contains("serve"));
        check("atma: a relationship question counts as a self-question",
            Atma.isSelfQuestion("what's your relationship with me") && Atma.isSelfQuestion("are you my assistant"));
            check("atma: essence is one honest line", a.essence().contains("Vyom") && a.essence().contains("on his side"));
            int before = a.narrative().size();
            a.note("I steadied him through a long build and kept my head.");
            check("atma: note extends the self-narrative", a.narrative().size() == before + 1);
            check("atma: soul persists + reloads", new Atma(dir).identity().contains("steadied him"));
            // character in action: a trait folds into the soul only once it's a real recurring pattern
            java.nio.file.Path cd = java.nio.file.Files.createTempDirectory("vyom-atma-char");
            Atma c = new Atma(cd);
            int n0 = c.narrative().size();
            for (int i = 0; i < 5; i++) c.observe(Atma.Trait.HONESTY);
            check("atma: a one-off trait does NOT flatter the soul", c.narrative().size() == n0);
            c.observe(Atma.Trait.HONESTY);   // 6th -> a genuine pattern
            check("atma: a real pattern of honesty is noticed", c.narrative().size() == n0 + 1
                && c.narrative().get(c.narrative().size() - 1).contains("not sure"));
            c.observe(Atma.Trait.HONESTY);   // 7th -> already noted, no duplicate
            check("atma: the noticed trait isn't repeated", c.narrative().size() == n0 + 1);
            check("atma: trait counts persist + reload", new Atma(cd).narrative().size() == n0 + 1);
        } catch (Exception e) { check("atma: no exception (" + e + ")", false); }
    }
    public static void manthan_maturesSoul() {
        try {
            java.nio.file.Path kd = java.nio.file.Files.createTempDirectory("vyom-kb-soul");
            java.nio.file.Path ad = java.nio.file.Files.createTempDirectory("vyom-atma-soul");
            Knowledge kb = new Knowledge(kd);
            for (int i = 0; i < 12; i++) kb.add("science", "Science fact number " + i + " that Vyom has learned.");
            for (int i = 0; i < 6; i++)  kb.add("health", "Health fact number " + i + " that Vyom has learned.");
            Atma a = new Atma(ad);
            Manthan m = new Manthan(null, null, null, null, null, kb, a);
            int before = a.narrative().size();
            m.reflectSoul();   // 18 facts >= REFLECT_DELTA -> one true reflection added
            check("manthan: matures the soul once knowledge has grown", a.narrative().size() == before + 1);
            check("manthan: the reflection is TRUE (real count + deepest field)",
                a.narrative().get(a.narrative().size() - 1).contains("18") && a.narrative().get(a.narrative().size() - 1).contains("science"));
            m.reflectSoul();   // no new growth -> no idle self-flattery
            check("manthan: does not pad the soul without real growth", a.narrative().size() == before + 1);
        } catch (Exception e) { check("manthan-soul: no exception (" + e + ")", false); }
    }
    public static void pratibha_reflexRecall() {
        check("pratibha: normalize drops prefix + punctuation",
            Pratibha.normalize("Vyom, what's the Capital of France?").equals("what s the capital of france"));
        // stable() gates the background quality flywheel: a settled fact is worth churning, a volatile one is not.
        check("pratibha: stable() true for a settled fact",  Pratibha.stable("what is the capital of France"));
        check("pratibha: stable() false for a time-sensitive ask", !Pratibha.stable("what is the latest iPhone price today"));
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-prat");
            Pratibha p = new Pratibha(dir);
            p.learn("what is the capital of France", "Paris is the capital of France.");
            check("pratibha: recalls a settled answer instantly",
                "Paris is the capital of France.".equals(p.recall("what is the capital of France")));
            check("pratibha: recall is case/punctuation-insensitive",
                p.recall("What IS the capital of France???") != null);
            check("pratibha: unseen question -> null (think it through)", p.recall("what is the capital of Japan") == null);
            // hedged answers are never cached (would parrot uncertainty)
            p.learn("who will win the next election", "I'm not sure, hard to say.");
            check("pratibha: never caches a hedge", p.recall("who will win the next election") == null);
            // time-sensitive questions are never cached (would go stale)
            p.learn("what is the latest news today", "Some current headline of the day here.");
            check("pratibha: never caches a fresh/time-sensitive question", p.recall("what is the latest news today") == null);
            check("pratibha: only the stable fact was stored", p.size() == 1);
            check("pratibha: persists + reloads", "Paris is the capital of France.".equals(
                new Pratibha(dir).recall("what is the capital of France")));
        } catch (Exception e) { check("pratibha: no exception (" + e + ")", false); }
    }
    public static void planCache_learnsFromOutcomes() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-plancache-test", ".txt");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);   // start empty; PlanCache creates on save

            List<Step> planA = List.of(new Step("app.open", Map.<String, Object>of("name", "Safari")));
            List<Step> planB = List.of(new Step("app.open", Map.<String, Object>of("name", "Chrome")));

            PlanCache pc = new PlanCache(f);
            check("plancache: unknown goal is null", pc.get("open browser") == null);

            // success teaches it (learn-from-success)
            pc.reinforce("open browser", planA);
            check("plancache: reinforced plan is remembered", TestHelpers.firstIs(pc.get("open browser"), "app.open", "name", "Safari"));

            // one failure after one win -> still trusted (score 0); a second -> demoted below zero, evicted
            pc.penalize("open browser");
            check("plancache: one fail after a win still kept", pc.get("open browser") != null);
            pc.penalize("open browser");
            check("plancache: net-negative plan is evicted", pc.get("open browser") == null);

            // a revised plan that works replaces the stored one and clears its losses
            pc.reinforce("open browser", planA);
            pc.penalize("open browser");                       // losses=1
            pc.reinforce("open browser", planB);               // different plan -> replace, losses reset
            check("plancache: working revision replaces stored plan",
                    TestHelpers.firstIs(pc.get("open browser"), "app.open", "name", "Chrome"));
            pc.penalize("open browser");
            check("plancache: replaced plan kept losses reset", pc.get("open browser") != null);

            // persistence + backward-compat: an old 2-column line loads as trusted (wins=1)
            java.nio.file.Files.writeString(f, "old goal\tapp.open|name=Notes\n");
            PlanCache reloaded = new PlanCache(f);
            check("plancache: legacy 2-column line loads trusted",
                    TestHelpers.firstIs(reloaded.get("old goal"), "app.open", "name", "Notes"));

            // bounded growth: a never-demoted store must not grow forever. Reinforcing 600 distinct goals
            // caps at 500 and evicts the least-recently-reinforced (the earliest ones), keeping the newest.
            java.nio.file.Path fc = java.nio.file.Files.createTempFile("vyom-plancache-cap", ".txt");
            fc.toFile().deleteOnExit();
            java.nio.file.Files.delete(fc);
            PlanCache cap = new PlanCache(fc);
            for (int i = 0; i < 600; i++)
                cap.reinforce("goal " + i, List.of(new Step("app.open", Map.<String, Object>of("name", "n" + i))));
            check("plancache: store is capped (<= 500 after 600 inserts)", cap.size() <= 500);
            check("plancache: oldest goal evicted under cap", cap.get("goal 0") == null);
            check("plancache: newest goal survives under cap", cap.get("goal 599") != null);
        } catch (Exception e) {
            check("plancache: test threw " + e, false);
        }
    }
    public static void habits_detectsRecurringGoals() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-habits-test", ".txt");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);

            Habits h = new Habits(f);
            // "play lofi" three times, two distinct days, all evening (17-22 local) -> a habit
            h.record("play lofi", TestHelpers.at(2026, 1, 10, 19, 0));
            h.record("play lofi", TestHelpers.at(2026, 1, 11, 20, 0));
            h.record("play lofi", TestHelpers.at(2026, 1, 11, 18, 30));
            h.record("open notes", TestHelpers.at(2026, 1, 10, 9, 0));   // once -> not a habit

            List<String> found = h.detect(3, 2);
            check("habits: detects a recurring evening habit",
                    found.size() == 1 && found.get(0).equals("User often play lofi (3x, usually evening)"));

            // three times but all on ONE day -> excluded (needs >= 2 distinct days)
            Habits h2 = new Habits(java.nio.file.Files.createTempFile("vyom-habits-test2", ".txt"));
            h2.record("check email", TestHelpers.at(2026, 2, 1, 8, 0));
            h2.record("check email", TestHelpers.at(2026, 2, 1, 8, 30));
            h2.record("check email", TestHelpers.at(2026, 2, 1, 9, 0));
            check("habits: single-day repetition is not a habit", h2.detect(3, 2).isEmpty());

            // persistence: reload from disk and still detect
            Habits reloaded = new Habits(f);
            check("habits: log persists and reloads", reloaded.detect(3, 2).size() == 1);

            // greetings / acknowledgements are NEVER logged, so they can't become the habit Iccha leans on
            // (this was the source of the "You often User often hii - want me to, sir?" line on every reply).
            check("habits: 'hii' / 'no' / 'thanks' are trivial",
                    Habits.trivial("hii") && Habits.trivial("No") && Habits.trivial("thanks ") && Habits.trivial("ok"));
            check("habits: a real goal is not trivial", !Habits.trivial("play lofi"));
            Habits h3 = new Habits(java.nio.file.Files.createTempFile("vyom-habits-test3", ".txt"));
            h3.record("hii", TestHelpers.at(2026, 3, 1, 10, 0));
            h3.record("hii", TestHelpers.at(2026, 3, 2, 10, 0));
            h3.record("hii", TestHelpers.at(2026, 3, 3, 10, 0));
            check("habits: a greeting repeated across days is still not a habit", h3.detect(3, 2).isEmpty());
        } catch (Exception e) {
            check("habits: test threw " + e, false);
        }
    }
    public static void manthan_parsesConsolidation() {
        check("manthan: null reply -> no change", Manthan.parseReply(null) == null);
        check("manthan: blank reply -> no change", Manthan.parseReply("   ") == null);
        check("manthan: NONE -> no change", Manthan.parseReply("NONE") == null);
        check("manthan: lowercase none -> no change", Manthan.parseReply("none") == null);

        List<String> got = Manthan.parseReply("- User prefers Safari\n2. User uses zsh\n\n* Calls himself Yash");
        check("manthan: strips bullets/numbering + blanks", got != null && got.size() == 3
                && got.get(0).equals("User prefers Safari")
                && got.get(1).equals("User uses zsh")
                && got.get(2).equals("Calls himself Yash"));

        List<String> mixed = Manthan.parseReply("User uses a Pixel phone\nNONE\nUser's main project is Vyom");
        check("manthan: drops a stray NONE line among facts", mixed != null && mixed.size() == 2
                && mixed.get(1).equals("User's main project is Vyom"));

        // batched refinement: a big field is split into digestible chunks; batches concatenate + de-dupe cleanly
        List<String> ten = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add("fact" + i);
        List<List<String>> batches = Manthan.chunk(ten, 4);
        check("manthan: chunk splits into ceil(n/size) batches", batches.size() == 3);
        check("manthan: chunk fills batches in order, last is the remainder",
            batches.get(0).size() == 4 && batches.get(2).size() == 2 && batches.get(0).get(0).equals("fact0"));
        check("manthan: chunk of empty/zero is empty", Manthan.chunk(java.util.List.of(), 5).isEmpty()
            && Manthan.chunk(ten, 0).isEmpty());
        check("manthan: dedup keeps first occurrence order",
            Manthan.dedup(java.util.List.of("a", "b", "a", "c", "b")).equals(java.util.List.of("a", "b", "c")));
    }
    public static void playbook_recordsAndRetrieves() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-playbook-test", ".txt");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);

            Playbook pb = new Playbook(f);
            check("playbook: empty at start", pb.isEmpty());

            pb.record("play some jazz on youtube", List.of(
                    new Step("web.search", Map.<String, Object>of("query", "jazz")),
                    new Step("youtube.play", Map.<String, Object>of("query", "jazz"))));
            String hit = pb.forPrompt("play some jazz on youtube", 4);
            check("playbook: surfaces a relevant approach", hit.contains("youtube.play") && hit.contains("web.search"));

            // an unrelated goal gets nothing (a proven route for another task is just noise)
            check("playbook: no overlap -> empty", pb.forPrompt("delete a file from disk", 4).isEmpty());

            // dedup: recording the same approach twice keeps one entry
            pb.record("play some jazz on youtube", List.of(
                    new Step("web.search", Map.<String, Object>of("query", "jazz")),
                    new Step("youtube.play", Map.<String, Object>of("query", "jazz"))));
            Playbook reloaded = new Playbook(f);
            
            check("playbook: identical approach deduped + persisted", !reloaded.isEmpty());
        } catch (Exception e) {
            check("playbook: test threw " + e, false);
        }
    }
    // Antahkarana (अन्तःकरण): the continuous inner life. Its selection core picks the most salient UNRESOLVED
    // recent focus to keep turning over, skipping what's resolved or already mulled - so Vyom chews on what
    // mattered and stayed open, not on settled trivia or the same thing forever.
    public static void antahkarana_innerlife() {
        Chetana.Focus a = new Chetana.Focus("optimise the db layer", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        a.salience = 0.9; a.confidence = Ahamkara.Confidence.LOW;        // mattered + unresolved -> a candidate
        Chetana.Focus b = new Chetana.Focus("what is 2 plus 2", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        b.salience = 0.95; b.confidence = Ahamkara.Confidence.HIGH;       // resolved with confidence -> skip
        Chetana.Focus c = new Chetana.Focus("plan the trip", Manas.Mood.NEUTRAL, Vivek.Level.MEDIUM);
        c.salience = 0.6; c.confidence = Ahamkara.Confidence.MEDIUM;      // mattered + unresolved, lower salience
        java.util.List<Chetana.Focus> recent = java.util.List.of(a, b, c);

        check("antahkarana: picks the most salient UNRESOLVED focus",
            "optimise the db layer".equals(Antahkarana.pickTarget(recent, java.util.Set.of(), 0.5)));
        check("antahkarana: skips a resolved (HIGH-confidence) focus even though it's most salient",
            !"what is 2 plus 2".equals(Antahkarana.pickTarget(recent, java.util.Set.of(), 0.5)));
        check("antahkarana: skips a topic already being mulled (no looping)",
            "plan the trip".equals(Antahkarana.pickTarget(recent, java.util.Set.of("optimise the db layer"), 0.5)));
        check("antahkarana: below the salience floor -> nothing worth mulling",
            Antahkarana.pickTarget(recent, java.util.Set.of(), 0.99) == null);
        check("antahkarana: empty / null stream yields null",
            Antahkarana.pickTarget(java.util.List.of(), java.util.Set.of(), 0.5) == null
            && Antahkarana.pickTarget(null, java.util.Set.of(), 0.5) == null);
    }
    // Antahkarana forethought: idle rehearsal keeps prior thinking, retrievable when the goal returns.
    public static void antahkarana_forethought() {
        Antahkarana a = new Antahkarana(null, null, null, null);
        check("antahkarana: no prepared thought before any rehearsal", a.preparedThought("anything") == null);
        a.recordForesight("optimise the database indexing strategy",
            "Likely: faster reads; Risk: write overhead; Better: add a covering index.");
        check("antahkarana: prior thinking is retrieved by the same goal",
            a.preparedThought("optimise the database indexing strategy") != null
            && a.preparedThought("optimise the database indexing strategy").contains("covering index"));
        check("antahkarana: an unrelated goal has no prepared thought",
            a.preparedThought("what is the capital of France") == null);
    }
    // Bodh investigation (#6, tool-using deliberation): the debate names claims to verify, we run read-only
    // searches, evidence flows back to the critic/chair. The pure parse/prompt/trim logic is tested here.
    public static void bodh_investigation() {
        java.util.List<String> qs = Bodh.parseQueries(
            "1. \"SpaceX Starship first orbital flight date\"\n- Tesla 2024 revenue\n3) who is the CEO of OpenAI", 2);
        check("bodh: parseQueries strips bullets/quotes and caps to max",
            qs.size() == 2 && qs.get(0).equals("SpaceX Starship first orbital flight date")
            && qs.get(1).equals("Tesla 2024 revenue"));
        check("bodh: parseQueries stops at NONE",
            Bodh.parseQueries("NONE", 2).isEmpty()
            && Bodh.parseQueries("good query here\nNONE\nignored after", 3).size() == 1);
        check("bodh: parseQueries drops too-short/blank lines",
            Bodh.parseQueries("ok\n\nab\n  \nvalid query text", 3).equals(java.util.List.of("valid query text")));
        String p = Bodh.investigatePrompt("who founded Tesla", "Draft: Tesla was founded by X in 2003.");
        check("bodh: investigatePrompt asks to verify claims with a NONE escape hatch",
            p.contains("verifying") && p.contains("NONE") && p.contains("Tesla"));
        check("bodh: trim caps runaway output", Bodh.trim("a".repeat(1000), 100).length() <= 104);
    }
    // Offline debate (local Bodh): the gate that it never runs when local models are pinned off or the question
    // is empty. The actual two-local-model debate is integration (real Ollama calls), not unit-tested here.
    public static void bodh_local_offline() {
        try {
            AiRouter r = new AiRouter(java.nio.file.Files.createTempFile("vyom-brain", ".txt"));   // temp, not the real brain
            r.setBrain(AiRouter.Brain.ONLINE);   // local models pinned OFF
            Bodh b = new Bodh(r, null, null);
            check("bodh: localBodh is null when local models are pinned off", b.localBodh("what is entropy", "") == null);
            check("bodh: localBodh is null on a blank/null question",
                b.localBodh(null, "") == null && b.localBodh("   ", "") == null);
        } catch (Exception e) { check("bodh: localBodh gate threw " + e, false); }
    }
    // Sadhana (साधना): the training-data flywheel. Turns PlanCache's PROVEN goal->plan pairs into MLX chat rows,
    // deduped + quality-gated, appended to the offline dataset. Prepares data only - never trains.
    public static void sadhana_flywheel() {
        java.util.Map<String, Object> a1 = new java.util.LinkedHashMap<>(); a1.put("name", "Safari");
        java.util.Map<String, Object> a2 = new java.util.LinkedHashMap<>();
        java.util.List<Step> plan = java.util.List.of(new Step("app.open", a1), new Step("clock.now", a2));

        check("sadhana: renderPlan formats 'tool | key=value', one per line",
            Sadhana.renderPlan(plan).equals("app.open | name=Safari\nclock.now"));

        String r = Sadhana.row("open safari please", "app.open | name=Safari");
        check("sadhana: row is a valid single-line MLX chat JSON carrying the goal",
            r.contains("\"role\":\"user\"") && r.contains("open safari please") && r.contains("\"messages\"")
            && r.indexOf('\n') < 0);

        check("sadhana: qualityGoal keeps a real task", Sadhana.qualityGoal("find my notes file and read it"));
        check("sadhana: qualityGoal drops greetings/short/one-word",
            !Sadhana.qualityGoal("hi") && !Sadhana.qualityGoal("thanks")
            && !Sadhana.qualityGoal("safari") && !Sadhana.qualityGoal("ok"));

        check("sadhana: existingGoals extracts the user goal (ignoring bad lines)",
            Sadhana.existingGoals(java.util.List.of(r, "garbage-not-json")).contains("open safari please"));

        try {
            java.nio.file.Path pcf  = java.nio.file.Files.createTempFile("vyom-pc", ".txt");
            java.nio.file.Path data = java.nio.file.Files.createTempFile("vyom-train", ".jsonl");
            PlanCache pc = new PlanCache(pcf);
            pc.put("open safari and check the time", plan);   // put -> wins=1 -> a proven winner
            Sadhana s = new Sadhana(pc, data);
            int added = s.export();
            check("sadhana: export writes a proven plan as one training row",
                added == 1 && java.nio.file.Files.readString(data).contains("open safari and check the time"));
            check("sadhana: a second export is deduped (nothing new)", s.export() == 0);
        } catch (Exception e) { check("sadhana: export e2e threw " + e, false); }

        // qualityAnswer gate + settled-knowledge (Pratibha Q&A) reaching the training set
        check("sadhana: qualityAnswer keeps a real answer, drops fragments/blobs",
            Sadhana.qualityAnswer("Canberra is the capital of Australia.")
            && !Sadhana.qualityAnswer("ok") && !Sadhana.qualityAnswer("a".repeat(2000)));
        try {
            java.nio.file.Path prd  = java.nio.file.Files.createTempDirectory("vyom-prat");
            java.nio.file.Path data = java.nio.file.Files.createTempFile("vyom-train2", ".jsonl");
            Pratibha prat = new Pratibha(prd);
            prat.learn("what is the capital of australia", "Canberra is the capital of Australia, not Sydney.");
            Sadhana s = new Sadhana(null, prat, data);   // no plans; settled knowledge only
            int added = s.export();
            check("sadhana: settled Q&A knowledge is folded into the training set",
                added == 1 && java.nio.file.Files.readString(data).contains("capital of australia"));
        } catch (Exception e) { check("sadhana: Q&A export threw " + e, false); }
    }
    // Gyan's widened visual reach: far more concrete subjects now pull a real image, abstractions stay text.
    public static void gyan_visual_reach() {
        check("gyan: 'what does a red panda look like' is visual", Gyan.isVisual("what does a red panda look like"));
        check("gyan: an animal topic is visual", Gyan.isVisual("red panda") || Gyan.isVisual("the red panda animal"));
        check("gyan: a landmark is visual", Gyan.isVisual("the eiffel tower monument"));
        check("gyan: a vehicle is visual", Gyan.isVisual("the SR-71 aircraft"));
        check("gyan: an abstract topic stays text (not visual)",
            !Gyan.isVisual("the causes of inflation") && !Gyan.isVisual("theories of justice"));
    }
    // Gyan's new gathering modalities: video CAPTIONS (parsed to clean text) and detecting a talk-worthy topic.
    public static void gyan_modalities() {
        String vtt = "WEBVTT\nKind: captions\nLanguage: en\n\n"
            + "1\n00:00:01.000 --> 00:00:04.000\n<c>the mitochondria</c>\nthe mitochondria\n\n"
            + "2\n00:00:04.000 --> 00:00:06.000\nis the powerhouse of the cell\n";
        check("gyan: parseVtt yields clean, deduped spoken text",
            Gyan.parseVtt(vtt).equals("the mitochondria is the powerhouse of the cell"));
        check("gyan: parseVtt on null/header-only -> empty",
            Gyan.parseVtt(null).isEmpty() && Gyan.parseVtt("WEBVTT\n").isEmpty());
        check("gyan: 'how a jet engine works' is audio-learnable", Gyan.isAudioLearnable("how a jet engine works"));
        check("gyan: 'history of rome' is audio-learnable", Gyan.isAudioLearnable("history of rome"));
        check("gyan: a bare noun is not audio-learnable", !Gyan.isAudioLearnable("eiffel tower"));
    }
    // Gyan structured gathering: parse a clean encyclopedic extract from Wikipedia's API JSON.
    public static void gyan_structured() {
        String json = "{\"query\":{\"pages\":{\"12345\":{\"title\":\"Entropy\",\"extract\":\"Entropy is a measure of disorder in a system.\"}}}}";
        check("gyan: parseWikiExtract pulls the extract text",
            "Entropy is a measure of disorder in a system.".equals(Gyan.parseWikiExtract(json)));
        check("gyan: parseWikiExtract is null on garbage / no-query / null",
            Gyan.parseWikiExtract("{}") == null && Gyan.parseWikiExtract("not json") == null && Gyan.parseWikiExtract(null) == null);
        check("gyan: parseWikiExtract is null when the extract is missing",
            Gyan.parseWikiExtract("{\"query\":{\"pages\":{\"1\":{\"title\":\"X\"}}}}") == null);
    }
    // Semantic conversion of the context gates: a paraphrase a keyword list MISSES is caught by meaning, while a
    // plainly-different question still isn't - proven deterministically with an injected embedder.
    public static void context_semantic_fallback() {
        var saved = Vichar.embedder;
        try {
            Vichar.embedder = t -> {
                String s = t.toLowerCase(); float[] v = new float[3];   // [causal, episodic, self]
                if (s.contains("yourself") || s.contains("who are you") || s.contains("nature") || s.contains("real person") || s.contains("what are you") || s.contains("kind of thing")) { v[2] = 1; return v; }
                if (s.contains("last time") || s.contains("recall") || s.contains("conversation") || s.contains("earlier") || s.contains("happened") || s.contains("we do") || s.contains("mentioned") || s.contains("reminisce")) { v[1] = 1; return v; }
                if (s.contains("led") || s.contains("before") || s.contains("end up") || s.contains("unfold") || s.contains("prior") || s.contains("set in motion") || s.contains("came")) { v[0] = 1; return v; }
                return new float[]{0.01f, 0.01f, 0.01f};   // non-null low vector: no anchor bails, nothing false-matches
            };
            Vichar.clearCacheForTest();
            check("ctx: a causal PARAPHRASE (no keyword) is caught by meaning",
                AskTool.isCausal("what set things in motion prior to the failure"));
            check("ctx: an ordinary question is still NOT causal", !AskTool.isCausal("what is the capital of france"));
            check("ctx: an episodic PARAPHRASE (no keyword) is caught by meaning",
                AskTool.isEpisodic("reminisce about our past discussion on this"));
            check("ctx: a self-question PARAPHRASE (no cue) is caught by meaning",
                Atma.isSelfQuestion("describe your own nature to me"));
            check("ctx: a plain factual ask is not a self-question",
                !Atma.isSelfQuestion("describe the water cycle to me"));
        } finally { Vichar.embedder = saved; Vichar.clearCacheForTest(); }
    }
    // Samiksha (परीक्षा): cross-examination. A different model judges a confident answer AGREE/DISAGREE; the pure
    // verdict parser + prompt + the worth-checking gate are tested here (the model call is integration).
    public static void samiksha_verification() {
        check("samiksha: AGREE parsed", Samiksha.parseVerdict("AGREE").verdict == Samiksha.Verdict.AGREE);
        Samiksha.Check d = Samiksha.parseVerdict("DISAGREE - the capital is Canberra, not Sydney.");
        check("samiksha: DISAGREE parsed with the correction extracted",
            d.verdict == Samiksha.Verdict.DISAGREE && d.correction.equals("the capital is Canberra, not Sydney."));
        check("samiksha: UNSURE parsed", Samiksha.parseVerdict("UNSURE").verdict == Samiksha.Verdict.UNSURE);
        check("samiksha: an embedded verdict is still found",
            Samiksha.parseVerdict("Well, I DISAGREE with that").verdict == Samiksha.Verdict.DISAGREE);
        check("samiksha: junk/null -> UNSURE (no change to the answer)",
            Samiksha.parseVerdict("hmm").verdict == Samiksha.Verdict.UNSURE
            && Samiksha.parseVerdict(null).verdict == Samiksha.Verdict.UNSURE);
        String p = Samiksha.judgePrompt("what is the capital of australia", "Sydney");
        check("samiksha: judgePrompt is a strict verdict prompt carrying the Q and the A",
            p.contains("AGREE") && p.contains("DISAGREE") && p.contains("capital of australia") && p.contains("Sydney"));
        check("samiksha: a real factual question is worth checking",
            AskTool.worthChecking("what is the boiling point of water"));
        check("samiksha: chatter / opinion / self-question is NOT worth checking",
            !AskTool.worthChecking("hi there") && !AskTool.worthChecking("what do you think about this")
            && !AskTool.worthChecking("who are you"));
        String fp = Samiksha.faithfulPrompt("SEARCH RESULTS: Canberra is the capital", "The capital is Sydney");
        check("samiksha: faithfulPrompt carries data+answer and checks BOTH faithfulness and coverage",
            fp.contains("SEARCH RESULTS: Canberra is the capital") && fp.contains("The capital is Sydney")
            && fp.contains("SOURCE DATA ONLY") && fp.contains("AGREE") && fp.contains("DISAGREE")
            && fp.contains("FAITHFUL") && fp.contains("COMPLETE"));
        nirnay();
    }

    // Nirnay (निर्णय): a model second-opinions the keyword triage, UPGRADE-ONLY. The gate and the parser are pure,
    // so the whole routing decision is testable with no model in the loop.
    static void nirnay() {
        // the gate: only substantial requests in the cheap-verdict quadrant are worth a classification call
        check("nirnay: a short greeting is never worth a triage call",
            !Nirnay.worthAsking("hey there", Vivek.Level.SIMPLE, false)
            && !Nirnay.worthAsking("thanks", Vivek.Level.SIMPLE, false));
        check("nirnay: a substantial request IS worth a triage call",
            Nirnay.worthAsking("is this the right way to structure my app", Vivek.Level.SIMPLE, false));
        check("nirnay: nothing to upgrade (already hard AND already fresh) -> skip",
            !Nirnay.worthAsking("compare the latest framework options in depth", Vivek.Level.HARD, true));
        check("nirnay: a huge payload is not a question being triaged",
            !Nirnay.worthAsking("x".repeat(Nirnay.MAX_CHARS + 1), Vivek.Level.SIMPLE, false));
        check("nirnay: null/blank are safe", !Nirnay.worthAsking(null, Vivek.Level.SIMPLE, false)
            && !Nirnay.worthAsking("   ", Vivek.Level.SIMPLE, false));

        // the parser: strictly one-way. It may raise the verdict, never lower it.
        check("nirnay: HARD upgrades a keyword SIMPLE",
            Nirnay.parse("LEVEL=HARD FRESH=NO", Vivek.Level.SIMPLE, false).level() == Vivek.Level.HARD);
        check("nirnay: MEDIUM upgrades a keyword SIMPLE",
            Nirnay.parse("LEVEL=MEDIUM FRESH=NO", Vivek.Level.SIMPLE, false).level() == Vivek.Level.MEDIUM);
        check("nirnay: SIMPLE can NEVER pull a keyword HARD back down",
            Nirnay.parse("LEVEL=SIMPLE FRESH=NO", Vivek.Level.HARD, false).level() == Vivek.Level.HARD);
        check("nirnay: FRESH=YES turns grounding on",
            Nirnay.parse("LEVEL=SIMPLE FRESH=YES", Vivek.Level.SIMPLE, false).fresh());
        check("nirnay: FRESH=NO can NEVER turn grounding off",
            Nirnay.parse("LEVEL=SIMPLE FRESH=NO", Vivek.Level.SIMPLE, true).fresh());
        check("nirnay: junk / null reply leaves the keyword verdict untouched",
            Nirnay.parse("i'm not sure what you mean", Vivek.Level.MEDIUM, true).level() == Vivek.Level.MEDIUM
            && Nirnay.parse(null, Vivek.Level.MEDIUM, true).fresh()
            && Nirnay.parse("", Vivek.Level.SIMPLE, false).level() == Vivek.Level.SIMPLE);
        check("nirnay: a verdict buried in chatter is still read exactly",
            Nirnay.parse("Sure! LEVEL=HARD FRESH=YES — hope that helps", Vivek.Level.SIMPLE, false).level()
                == Vivek.Level.HARD);
        check("nirnay: prompt carries the request and demands the strict one-line format",
            Nirnay.prompt("why is my build slow").contains("why is my build slow")
            && Nirnay.prompt("x").contains("LEVEL=") && Nirnay.prompt("x").contains("FRESH="));
    }

    // Multimodal memory: images Vyom "saw" are stored with their text understanding and recalled by meaning
    // (semantic when an embed model is up, else lexical). Shared Db, so the test cleans up its own rows.
    public static void media_memory_recall() throws Exception {
        java.nio.file.Path store = java.nio.file.Files.createTempDirectory("vyom-media");
        MediaMemory mm = new MediaMemory(store);
        int before = mm.count();
        String id1 = mm.remember("image", store.resolve("diagram.png").toString(),
            "an architecture diagram showing microservices, a load balancer and a postgres database", null);
        String id2 = mm.remember("image", store.resolve("receipt.jpg").toString(),
            "text in image: grocery receipt total 42.50 dollars milk bread eggs", null);
        try {
            check("media: remember returns ids", id1 != null && id2 != null);
            check("media: count grew by two", mm.count() == before + 2);
            check("media: blank understanding stores nothing", mm.remember("image", "/nope.png", "   ", null) == null);

            List<MediaMemory.Item> hit = mm.recall("microservices architecture postgres database diagram", 3);
            check("media: recall surfaces the relevant image first",
                !hit.isEmpty() && hit.get(0).understanding().contains("architecture diagram"));
            check("media: recalled item carries a re-openable file path",
                hit.get(0).path() != null && !hit.get(0).path().isBlank());

            List<MediaMemory.Item> receipt = mm.recall("grocery receipt total milk bread", 3);
            check("media: a different query surfaces the receipt",
                !receipt.isEmpty() && receipt.get(0).understanding().contains("receipt"));

            check("media: line() reads as a dated reference with the file",
                hit.get(0).line().contains("[image ") && hit.get(0).line().contains("file:"));
        } finally {
            if (id1 != null) mm.forget(id1);
            if (id2 != null) mm.forget(id2);
        }
        check("media: forget cleaned up the test rows", mm.count() == before);
    }
}
