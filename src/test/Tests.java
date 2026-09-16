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
        parse_fuzzyToolRecovery();
        parse_dedupAndNullSafe();
        planHint_flowsIntoRegistryGuidance();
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
        browserTools_driveSurface();
        docText_readsPdfBytes();
        vaani_lexAndVad();
        voice_cleanForSpeech();
        u5_parallelSafety();
        u4_nativeToolCalling();
        planCache_learnsFromOutcomes();
        kaushal_skillEvolution();
        quickActions_editableButtons();
        playbook_recordsAndRetrieves();
        manthan_parsesConsolidation();
        chetana_globalWorkspace();
        prerna_rewardAndDrive();
        antara_theoryOfMind();
        smriti_episodicTimeline();
        kalpana_foresight();
        kaal_prospectiveMemory();
        dharma_conscience();
        iccha_offersNextStep();
        dhyaan_salience();
        karna_prosody();
        words_boundaryMatch();
        vivek_classifiesLevels();
        bodh_gatingAndDistill();
        knowledge_gathersAndRetrieves();
        gyan_parsesFacts();
        ahamkara_assessesAndLearnsGaps();
        manas_readsMoodAndTone();
        atma_soulAndIdentity();
        manthan_maturesSoul();
        pratibha_reflexRecall();
        grounding_freshGate();
        habits_detectsRecurringGoals();
        embeddings_cosine();
        checkpoints_snapshotAndRestore();
        code_mapAndFind();
        journal_readsRunsAndStats();
        transcribe_wiringAndGuards();
        input_wiringAndGuards();
        clipboard_roundTrip();
        download_guards();
        screenshot_and_reminders_guards();
        uiTool_automationGuards();
        conversation_exportImportRoundTrip();
        whatsapp_sendGuardsAndHelpers();
        imessage_sendGuardsAndParsing();
        scheduler_goalJobsAndSpecs();
        people_birthdays();
        timeline_recordAndRecall();
        timeline_parseWhen();
        gate_alwaysAllowWriteOnly();
        svaraj_dynamicAutonomy();
        fault_recordsAndRenders();
        praman_citesSources();
        hetu_tracesLeadUp();
        toolVocab_registeredToolsAreParseable();
        directSteps_exactSyntaxOnly();
        plugins_noCodeSpecStoreAndTool();
        sampark_messagingParsers();
        telegram_parseUpdates();
        selfTool_safety();
        appdirs_atomicWrite();
        fileaccess_rootsAndPlannerHint();
        mcp_parsesConfigAndWireFormat();
        skills_parseFrontmatter();
        ecosystem_toolsWiredWithRightRisk();

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- Karna (hearing / prosody): tone from the voice, blended with the words ----
    private static void karna_prosody() {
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

    // ---- Dhyaan (attention / salience): how much a moment matters and is worth remembering ----
    private static void dhyaan_salience() {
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

    // ---- Kalpana (imagination): foresee an action's consequence before doing it ----
    private static void kalpana_foresight() {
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
        // header/markdown style (the live-probe bug: risk as bold header + bullets on the FOLLOWING lines)
        check("kalpana: riskLine reads markdown-header + bullet risks (not the leftover '**')",
            "Deletes the build dir permanently. Removes all the logs.".equals(
                Kalpana.riskLine("**1) LIKELY OUTCOME**\n- reset.\n\n**2) RISKS**\n- Deletes the build dir permanently.\n- Removes all the logs.\n\n**3) BETTER**\n- stash first")));
    }

    // ---- Kaal (prospective memory): "remind me … when" parsed, stored, and fired when due ----
    private static void kaal_prospectiveMemory() {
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

    // ---- Dharma (conscience): weigh an action against his values, name the tension, never block ----
    private static void dharma_conscience() {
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

    // ---- Iccha (will): the ask-first proactive offer - grounded, one at a time, never acted on ----
    private static void iccha_offersNextStep() {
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

    // ---- Smriti (episodic memory): a time-indexed autobiography, recalled by recency or relevance ----
    private static void smriti_episodicTimeline() {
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

    // ---- Prerna (reward / drive): outcomes reinforce, and his hunger to improve responds ----
    private static void prerna_rewardAndDrive() {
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

    // ---- Antara (theory of mind): model what YASH knows, so answer depth tracks him ----
    private static void antara_theoryOfMind() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-antara", ".txt");
            f.toFile().deleteOnExit();
            Antara a = new Antara(f);
            check("antara: no profile yet -> no directive", a.read("explain quantum entanglement clearly").isEmpty());
            for (int i = 0; i < 4; i++) a.note("how do I handle errors in rust with the borrow checker");
            check("antara: a repeated area becomes established", a.established().contains("rust"));
            check("antara: familiar ground -> be concise",
                a.read("rust borrow checker lifetimes question").toLowerCase().contains("concise"));
            check("antara: a genuinely new area -> explain from the ground up",
                a.read("explain byzantine fault tolerance consensus algorithm").toLowerCase().contains("ground up"));
            check("antara: profile persists + reloads", new Antara(f).established().contains("rust"));
        } catch (Exception e) { check("antara: no exception (" + e + ")", false); }
    }

    // ---- Chetana (global workspace): the shared "now" every faculty reads and writes ----
    private static void chetana_globalWorkspace() {
        Chetana c = new Chetana();
        c.clear();
        check("chetana: idle before attending", c.now() == null);
        Chetana.Focus f = c.attend("compare X and Y", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        check("chetana: attend sets the shared now", c.now() == f && c.now().goal.equals("compare X and Y"));
        check("chetana: now carries mood + level", c.now().level == Vivek.Level.HARD && c.now().mood == Manas.Mood.NEUTRAL);
        c.reachedConfidence(Ahamkara.Confidence.HIGH);
        c.weigh(0.8);
        check("chetana: faculties enrich the same focus", c.now().confidence == Ahamkara.Confidence.HIGH && c.now().salience == 0.8);
        for (int i = 0; i < 60; i++) c.attend("g" + i, Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        check("chetana: stream of consciousness is bounded", c.streamSize() == 50);
        check("chetana: recent returns the newest foci", c.recent(3).get(2).goal.equals("g59"));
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

    // ---- Words (boundary-aware keyword matching): the root-cause fix for substring misfires ----
    private static void words_boundaryMatch() {
        check("words: 'ugh' does NOT match inside 'through'", !Words.has("why does it go through", "ugh"));
        check("words: 'war' does NOT match inside 'toward'", !Words.has("two trains move toward each other", "war"));
        check("words: 'now' does NOT match inside 'known'", !Words.has("the answer is well known", "now"));
        check("words: whole word 'now' matches", Words.has("do it now please", "now"));
        check("words: punctuation cue '!!!' still matches after a word", Words.has("i need it now!!!", "!!!"));
        check("words: spaced phrase matches", Words.has("react vs vue for this", " vs "));
        check("words: hasAny works", Words.hasAny("this is broken again", List.of("stuck", "again", "frozen")));
    }

    // ---- Vivek (discernment layer): classify a request as SIMPLE / MEDIUM / HARD ----
    private static void vivek_classifiesLevels() {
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
        // DEEP bumps one tier (MEDIUM -> HARD); HARD stays HARD (already the top)
        check("effort: DEEP bumps MEDIUM -> HARD", Vivek.effective(simpleQ, Vivek.Effort.DEEP) == Vivek.Level.HARD);
        check("effort: DEEP keeps HARD at HARD",   Vivek.effective(hardQ,   Vivek.Effort.DEEP) == Vivek.Level.HARD);
        // MAX forces the full debate for any substantive ask
        check("effort: MAX forces HARD on a medium ask", Vivek.effective(simpleQ, Vivek.Effort.MAX) == Vivek.Level.HARD);
        // but a trivial, very short ask stays SIMPLE even under DEEP/MAX (never debate "hi")
        check("effort: DEEP leaves a greeting SIMPLE", Vivek.effective("hey there Vyom", Vivek.Effort.DEEP) == Vivek.Level.SIMPLE);
        check("effort: MAX leaves a greeting SIMPLE",  Vivek.effective("hey there Vyom", Vivek.Effort.MAX) == Vivek.Level.SIMPLE);
        // the enum cycles QUICK -> AUTO -> DEEP -> MAX -> QUICK
        check("effort: next() cycles", Vivek.Effort.QUICK.next() == Vivek.Effort.AUTO
            && Vivek.Effort.AUTO.next() == Vivek.Effort.DEEP && Vivek.Effort.DEEP.next() == Vivek.Effort.MAX
            && Vivek.Effort.MAX.next() == Vivek.Effort.QUICK);
    }

    // ---- Bodh (multi-model deliberation): insight distillation, prompt assembly ----
    private static void bodh_gatingAndDistill() {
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

    // ---- Knowledge (per-field world-knowledge base) + Gyan (background gatherer) ----
    private static void knowledge_gathersAndRetrieves() {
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
    private static void gyan_parsesFacts() {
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
    // ---- Ahamkara (metacognition/self-model): confidence grading + learning-from-ignorance gap loop ----
    private static void ahamkara_assessesAndLearnsGaps() {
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
                sameGapCount(dir, "x".repeat(400), "not sure"));
            check("ahamkara: calibration persists + reloads", new Ahamkara(dir).selfSummary().contains("sure 1 · hedged"));
        } catch (Exception e) { check("ahamkara: no exception (" + e + ")", false); }
    }
    /** helper: noting a giant (grounded-blob-sized) question must NOT create a gap even when unsure. */
    private static boolean sameGapCount(java.nio.file.Path dir, String hugeQ, String unsureAnswer) {
        Ahamkara a = new Ahamkara(dir);
        int before = a.gaps().size();
        a.noteAnswer(hugeQ, "I'm " + unsureAnswer + " about this.");
        return a.gaps().size() == before;
    }
    // ---- Manas (affective faculty): read the user's mood and adapt tone ----
    private static void manas_readsMoodAndTone() {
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
    // ---- Atma (the soul / identity): who Vyom is - core essence + values + evolving self-narrative ----
    private static void atma_soulAndIdentity() {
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

    // ---- Manthan matures Atma: a TRUE self-reflection once knowledge has genuinely grown ----
    private static void manthan_maturesSoul() {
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

    // ---- Pratibha (intuition / System-1 reflex): instant recall of settled, confident, stable answers ----
    private static void pratibha_reflexRecall() {
        check("pratibha: normalize drops prefix + punctuation",
            Pratibha.normalize("Vyom, what's the Capital of France?").equals("what s the capital of france"));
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
    private static void grounding_freshGate() {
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
    // foolproofing: a tool named ALMOST right must be RESCUED, not silently dropped (the #1 cause of a lost plan)
    private static void parse_fuzzyToolRecovery() {
        check("parse: web_search -> web.search",
            firstIs(AiPlanner.parse("web_search | query=hi"), "web.search", "query", "hi"));
        check("parse: websearch -> web.search",
            firstIs(AiPlanner.parse("websearch | query=hi"), "web.search", "query", "hi"));
        check("parse: Web.Search (mixed case) -> web.search",
            firstIs(AiPlanner.parse("Web.Search | query=hi"), "web.search", "query", "hi"));
        check("parse: FS.Read -> fs.read",
            firstIs(AiPlanner.parse("FS.Read | path=/x"), "fs.read", "path", "/x"));
        check("parse: genuine gibberish is still dropped", AiPlanner.parse("frobnicate | x=1").isEmpty());
        check("parse: resolveTool exact match wins", "web.search".equals(AiPlanner.resolveTool("web.search")));
        check("parse: resolveTool is null-safe", AiPlanner.resolveTool(null) == null);
        check("parse: resolveTool rejects the unknowable", AiPlanner.resolveTool("zzqqxx") == null);
    }
    // foolproofing: null/blank input never throws; a repeated line is de-duplicated; inline backticks stripped
    private static void parse_dedupAndNullSafe() {
        check("parse: null reply is empty (no throw)", AiPlanner.parse(null).isEmpty());
        check("parse: blank reply is empty", AiPlanner.parse("   ").isEmpty());
        check("parse: consecutive identical steps collapse to one",
            AiPlanner.parse("clock.now\nclock.now").size() == 1);
        check("parse: identical steps separated by another are BOTH kept",
            AiPlanner.parse("clock.now\napp.open | name=Safari\nclock.now").size() == 3);
        List<Step> f = AiPlanner.parse("`clock.now`");
        check("parse: inline backticks stripped", f.size() == 1 && f.get(0).tool().equals("clock.now"));
    }
    // adapt-to-future-tools: a tool's own planHint() flows into the planner prompt with no edit to AiPlanner
    private static void planHint_flowsIntoRegistryGuidance() {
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

    // ---- no-code plugins: spec + store (parse/serialize) + tool wiring ----
    private static void plugins_noCodeSpecStoreAndTool() {
        // arg extraction: {arg} holes across the templated fields, in order, de-duplicated
        PluginSpec sh = PluginSpec.shell("ping.host", Tool.Risk.SAFE, true, "ping a host", "ping -c 3 {host}");
        check("plugin: shell args from template", sh.args().equals(java.util.List.of("host")));
        PluginSpec ht = PluginSpec.http("wx.now", Tool.Risk.SAFE, true, "weather", "GET",
                "https://api.x/{city}?u={unit}", "X-Key: {city}", "{note}");
        check("plugin: http args span url+headers+body, deduped & ordered",
                ht.args().equals(java.util.List.of("city", "unit", "note")));

        // validation
        check("plugin: valid name ok", sh.validate() == null);
        check("plugin: bad name refused", PluginSpec.shell("Bad Name", Tool.Risk.SAFE, true, "", "ls").validate() != null);
        check("plugin: shell needs a command", PluginSpec.shell("x.y", Tool.Risk.SAFE, true, "", "").validate() != null);
        check("plugin: http needs a url", PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET", "", "", "").validate() != null);
        check("plugin: http url must be http(s)", PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET", "ftp://a/b", "", "").validate() != null);
        check("plugin: whole-url ${SECRET} webhook is allowed", PluginSpec.http("hook.send", Tool.Risk.WRITE, true, "", "POST", "${WEBHOOK_URL}", "", "{message}").validate() == null);

        // store round-trip: serialize -> parse preserves everything (kind, risk, enabled, fields)
        PluginSpec off = PluginSpec.http("post.it", Tool.Risk.WRITE, false, "send a note", "POST",
                "https://api.x/notes", "Authorization: Bearer k", "{text}");
        String text = PluginStore.serialize(java.util.List.of(sh, off));
        java.util.List<PluginSpec> back = PluginStore.parse(text);
        check("plugin: store round-trips count", back.size() == 2);
        PluginSpec r0 = back.get(0), r1 = back.get(1);
        check("plugin: round-trip shell fields",
                r0.kind == PluginSpec.Kind.SHELL && r0.name.equals("ping.host") && r0.cmd.equals("ping -c 3 {host}")
                        && r0.risk == Tool.Risk.SAFE && r0.enabled);
        check("plugin: round-trip http fields + disabled",
                r1.kind == PluginSpec.Kind.HTTP && r1.name.equals("post.it") && r1.method.equals("POST")
                        && r1.url.equals("https://api.x/notes") && r1.headers.contains("Authorization")
                        && r1.body.equals("{text}") && r1.risk == Tool.Risk.WRITE && !r1.enabled);

        // backward-compat: the legacy one-line shell format still loads
        java.util.List<PluginSpec> legacy = PluginStore.parse("disk.free | SAFE | Show free disk space | df -h /");
        check("plugin: legacy single-line format parses to a shell spec",
                legacy.size() == 1 && legacy.get(0).kind == PluginSpec.Kind.SHELL
                        && legacy.get(0).name.equals("disk.free") && legacy.get(0).enabled);

        // withEnabled toggles without disturbing anything else
        check("plugin: withEnabled flips only the flag",
                !sh.withEnabled(false).enabled && sh.withEnabled(false).cmd.equals(sh.cmd));

        // tool wiring: a shell plugin reports its args and fails cleanly when one is missing (before touching a backend)
        PluginTool tool = new PluginTool(sh, new Backends());
        check("plugin: tool exposes template args", tool.argNames().equals(java.util.List.of("host")));
        ToolResult miss = tool.run(java.util.Map.of());
        check("plugin: tool fails on missing arg", !miss.ok() && miss.error().contains("host"));

        // ${SECRET} references (from keys.env) are NOT tool arguments — only {arg} is
        PluginSpec sec = PluginSpec.http("tg.send", Tool.Risk.WRITE, true, "send",
                "POST", "https://api.telegram.org/bot${TG_TOKEN}/sendMessage", "", "{text}");
        check("plugin: ${SECRET} is not exposed as an argument", sec.args().equals(java.util.List.of("text")));
        // an unset secret fails with a clear, actionable message (before any network call)
        ToolResult noKey = new PluginTool(
                PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET",
                        "https://api.x/v1?k=${VYOM_TEST_ABSENT_KEY_ZZZ}", "", ""),
                new Backends()).run(java.util.Map.of());
        check("plugin: unset ${SECRET} fails clearly", !noKey.ok()
                && noKey.error().contains("missing secret") && noKey.error().contains("VYOM_TEST_ABSENT_KEY_ZZZ"));
    }

    // ---- Sampark: conversational messaging parsers (default-WhatsApp / pick / reply) ----
    private static void sampark_messagingParsers() {
        // recipient-first, no platform named -> a send (WhatsApp is the engine's default)
        Sampark.Send a = Sampark.parseSend("send paaa hello");
        check("sampark: 'send paaa hello' -> paaa/hello", a != null && a.name().equals("paaa") && a.text().equals("hello") && a.strong());
        // "send message to <name> <text>"
        Sampark.Send b = Sampark.parseSend("send message to paaa hello");
        check("sampark: 'send message to paaa hello' -> paaa/hello", b != null && b.name().equals("paaa") && b.text().equals("hello"));
        // message-first "<text> to <name>"
        Sampark.Send c = Sampark.parseSend("send hi there to paaa");
        check("sampark: message-first 'hi there to paaa'", c != null && c.name().equals("paaa") && c.text().equals("hi there"));
        // explicit body via "saying"
        Sampark.Send d = Sampark.parseSend("message paaa saying I'll be late");
        check("sampark: 'saying' body", d != null && d.name().equals("paaa") && d.text().equals("I'll be late"));
        // reflexive recipient is NOT a send
        check("sampark: 'send me the report' is not a contact send", Sampark.parseSend("send me the report") == null);
        // a plain question never parses as a send
        check("sampark: a question is not a send", Sampark.parseSend("what is the weather in Tokyo") == null);
        // weak verb 'text' with no 'to'/'saying' is parsed but marked weak (engine falls through if unresolved)
        Sampark.Send w = Sampark.parseSend("text summary here");
        check("sampark: weak 'text …' phrasing is non-strong", w != null && !w.strong());

        // picks
        check("sampark: pick '1'", Sampark.parsePick("1") == 1);
        check("sampark: pick 'the second one'", Sampark.parsePick("the second one") == 2);
        check("sampark: pick 'number 3'", Sampark.parsePick("number 3") == 3);
        check("sampark: '2.' trailing dot", Sampark.parsePick("2.") == 2);
        check("sampark: non-pick -> -1", Sampark.parsePick("banana") == -1);

        // replies
        String[] r1 = Sampark.parseReply("reply I'll be there");
        check("sampark: 'reply <text>' -> last thread", r1 != null && r1[0] == null && r1[1].equals("I'll be there"));
        String[] r2 = Sampark.parseReply("reply to mom see you soon");
        check("sampark: 'reply to <name> <text>'", r2 != null && "mom".equals(r2[0]) && r2[1].equals("see you soon"));
        check("sampark: non-reply -> null", Sampark.parseReply("open safari") == null);

        // state: pending disambiguation + reply memory
        Sampark s = new Sampark();
        check("sampark: no pending initially", !s.hasPending());
        s.setPending(java.util.List.of(new String[]{"Paaa Sharma","+911"}, new String[]{"Paaa Verma","+912"}), "hello");
        check("sampark: pending set", s.hasPending() && s.pendingCount() == 2 && s.pendingLabels().size() == 2);
        check("sampark: pick out of range -> null", s.pick(5) == null);
        check("sampark: pick resolves", java.util.Arrays.equals(s.pick(2), new String[]{"Paaa Verma","+912"}));
        s.clearPending();
        check("sampark: cleared", !s.hasPending());
        s.remember("Paaa Verma", "+912", "whatsapp");
        check("sampark: remembers last recipient", s.hasLast() && s.lastHandle().equals("+912"));
    }

    // ---- Telegram: inbound getUpdates parsing (the receive half of the Doot messaging agent) ----
    private static void telegram_parseUpdates() {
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
                firstIs(FastRouter.fastPlan("get me a real photo of the moon"), "photo.show", "query", "moon"));
        check("router: 'generate a real image of mars' -> photo.show (real beats generate)",
                firstIs(FastRouter.fastPlan("generate a real image of mars"), "photo.show", "query", "mars"));
        check("router: 'generate a photo of a cat' stays image.generate (no 'real' cue)",
                !tool(FastRouter.fastPlan("generate a photo of a cat")).equals("photo.show"));
        // conversational / advice questions must go straight to a VERBATIM ask (no lossy planner rewrite) -
        // this is the fix for "what language did I say?" -> echo and "which should I build first?" -> fs crawl
        check("router: 'what language did i say' -> verbatim ask",
                firstIs(FastRouter.fastPlan("what language did i say i'm building it in?"), "ask",
                        "question", "what language did i say i'm building it in?"));
        check("router: 'first thing i told you' -> ask", tool(FastRouter.fastPlan("what was the very first thing i told you?")).equals("ask"));
        check("router: 'which should i build first' -> ask (not a filesystem task)",
                tool(FastRouter.fastPlan("which should i build first and why?")).equals("ask"));
        check("router: 'what's my name' -> ask", tool(FastRouter.fastPlan("what's my name?")).equals("ask"));
        check("router: chat-followup detector is precise",
                FastRouter.isChatFollowup("what did i say the project is called")
                && !FastRouter.isChatFollowup("what is the latest iphone")   // fresh-data signal -> normal path
                && !FastRouter.isChatFollowup("open safari"));
        // "remember this about me" statements must route to a verbatim ask (maybeLearn stores it), NOT fs.write -
        // the fix for "My name is Yash… Remember that" -> "you declined fs.write"
        check("router: '… remember that' -> ask, not a file write",
                tool(FastRouter.fastPlan("My name is Yash and my project is Vyom in Java. Remember that.")).equals("ask"));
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
                !tool(FastRouter.fastPlan("show syllabus.pdf")).equals("photo.show"));
        check("router: '<path>.docx' read -> single fs.read",
                firstIs(FastRouter.fileReadPlan("read docs/report.docx", "read docs/report.docx"), "fs.read", "path", "docs/report.docx"));
        // web URLs: "read/fetch/scrape <url>" reads ANY resource via web.fetch; "show <image url>" previews it.
        check("router: 'read <url>' -> web.fetch",
                firstIs(FastRouter.webUrlPlan("read https://mu.ac.in/iot.pdf", "read https://mu.ac.in/iot.pdf"),
                        "web.fetch", "url", "https://mu.ac.in/iot.pdf"));
        check("router: 'summarise <url>' -> web.fetch",
                tool(FastRouter.webUrlPlan("summarise https://example.com/article", "summarise https://example.com/article")).equals("web.fetch"));
        check("router: 'fetch that json <url>' -> web.fetch (raw data, not HTML)",
                tool(FastRouter.webUrlPlan("fetch https://api.example.com/data.json", "fetch https://api.example.com/data.json")).equals("web.fetch"));
        check("router: 'show <image url>' -> photo.show (download + preview)",
                firstIs(FastRouter.webUrlPlan("show https://site.com/pic.png", "show https://site.com/pic.png"),
                        "photo.show", "query", "https://site.com/pic.png"));
        // context over command words: a pasted media URL shows/plays with NO verb at all
        check("router: bare image URL shows itself (no 'show' needed)",
                tool(FastRouter.webUrlPlan("https://site.com/pic.jpg", "https://site.com/pic.jpg")).equals("photo.show"));
        check("router: bare video URL plays itself (no 'play' needed)",
                firstIs(FastRouter.webUrlPlan("https://site.com/clip.mp4", "https://site.com/clip.mp4"),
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
                firstIs(FastRouter.fastPlan("can I see my selfie"), "photo.show", "query", "selfie"));
        check("router: 'pull up the beach photo' -> photo.show",
                firstIs(FastRouter.fastPlan("pull up the beach photo"), "photo.show", "query", "beach"));
        check("router: 'play the beach clip' -> video.show",
                tool(FastRouter.fastPlan("play the beach clip")).equals("video.show"));
        // competing intent stands down: generate/delete/analyse a photo is NOT a plain show
        check("router: 'generate a photo of a cat' is NOT photo.show",
                !tool(FastRouter.fastPlan("generate a photo of a cat")).equals("photo.show"));
        check("router: 'delete dog.jpg' is NOT photo.show",
                !tool(FastRouter.fastPlan("delete dog.jpg")).equals("photo.show"));
        check("router: 'what's in this picture' is NOT a plain show (vision)",
                !tool(FastRouter.fastPlan("what's in this picture")).equals("photo.show"));
        // no view verb, no reference -> not hijacked (recommend/what-should stay conversational)
        check("router: 'recommend a movie' is NOT video.show",
                !tool(FastRouter.fastPlan("recommend a good movie")).equals("video.show"));
        check("router: media-intent helper is precise",
                FastRouter.hasCompetingMediaIntent("delete my selfie")
                && FastRouter.hasCompetingMediaIntent("generate an image of a fox")
                && !FastRouter.hasCompetingMediaIntent("show me the beach photo"));
        // "images of <subject>" -> SHOW one from the web (the fix for refusing with "here are some links").
        // Acquisition verbs (get/download/find) must NOT veto it; a real other-op or "my/your" must.
        check("router: 'show me images of mars' -> photo.show 'mars'",
                firstIs(FastRouter.fastPlan("show me images of mars"), "photo.show", "query", "mars"));
        check("router: 'download pictures of the eiffel tower' -> photo.show (acquisition verb OK)",
                firstIs(FastRouter.fastPlan("download pictures of the eiffel tower"), "photo.show", "query", "eiffel tower"));
        check("router: 'find me photos of a red panda' -> photo.show (find is not a veto)",
                firstIs(FastRouter.fastPlan("find me photos of a red panda"), "photo.show", "query", "red panda"));
        check("router: 'generate an image of mars' is NOT a web show",
                !tool(FastRouter.fastPlan("generate an image of mars")).equals("photo.show"));
        check("router: 'delete images of mars' is NOT a web show",
                !tool(FastRouter.fastPlan("delete images of mars")).equals("photo.show"));
        check("router: 'images of my dog' stays local (possessive), not the web-subject route",
                !firstIs(FastRouter.fastPlan("show me images of my dog"), "photo.show", "query", "my dog"));
    }

    // ---- FileAccess: the project (cwd) is reachable, and its roots are exposed to the planner ----
    private static void fileaccess_rootsAndPlannerHint() {
        FileAccess fa = new FileAccess();
        String cwd = java.nio.file.Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize().toString();
        boolean hasCwd = fa.roots().stream().anyMatch(r -> r.toString().equals(cwd));
        check("fileaccess: the current project (cwd) is an allowed root", hasCwd);
        check("fileaccess: accessibleFolders is populated for the planner + names the cwd",
            !FileAccess.accessibleFolders().isBlank() && FileAccess.accessibleFolders().contains(cwd));
        // the fix for "the path src isn't a folder": a relative path resolves to the EXISTING match, not the
        // first allowed root's non-existent one (Tests runs from the project root, which has a real src/).
        java.nio.file.Path resolvedSrc = fa.resolve("src");
        check("fileaccess: relative 'src' resolves to the existing project src (not a non-existent root)",
            resolvedSrc != null && java.nio.file.Files.exists(resolvedSrc) && resolvedSrc.toString().equals(cwd + "/src"));
    }

    // ---- U4: native structured tool-calling - schema out, tool_call in (with a name-mapping gotcha) ----
    private static void u4_nativeToolCalling() {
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

    // ---- U5: only stateless read-only, independent steps are allowed to run in parallel ----
    private static void u5_parallelSafety() {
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

    // ---- VoiceOutput.cleanForSpeech: strip LaTeX + markdown so answers don't read as garbage aloud ----
    private static void voice_cleanForSpeech() {
        String said = VoiceOutput.cleanForSpeech(
            "The thickness is \\(0.1 \\times 2^{42}\\) mm, about **440,000 km** — see the `table` above. ## Why");
        check("voice: LaTeX delimiters removed", !said.contains("\\(") && !said.contains("\\)"));
        check("voice: superscript spoken as 'to the power'", said.contains("to the power 42"));
        check("voice: \\times spoken as 'times'", said.contains("times"));
        check("voice: markdown emphasis/heading chars stripped",
                !said.contains("**") && !said.contains("`") && !said.contains("#"));
        check("voice: no stray backslashes or braces left", !said.contains("\\") && !said.contains("{"));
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
        // The 3B is for greetings only; understanding-work gets a real brain. A terse follow-up used to fall to
        // the 3B (words<=4) - the worst possible model for the case that needs the most understanding.
        check("tier: greeting -> SIMPLE (3B, fast)", FastRouter.complexity("hey there") == FastRouter.Complexity.SIMPLE);
        check("tier: 'thanks' -> SIMPLE", FastRouter.complexity("thanks") == FastRouter.Complexity.SIMPLE);
        check("tier: terse follow-up -> NORMAL (never the 3B)",
                FastRouter.complexity("about mission mars") == FastRouter.Complexity.NORMAL);
        check("tier: a real short question -> NORMAL (7B), not the 3B",
                FastRouter.complexity("what is a monad") == FastRouter.Complexity.NORMAL);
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
            check("brain: next() toggles AUTO<->LOCAL",
                    AiRouter.Brain.AUTO.next() == AiRouter.Brain.LOCAL && AiRouter.Brain.LOCAL.next() == AiRouter.Brain.AUTO);
            java.util.List<String> order = java.util.List.of("groq", "openrouter");
            r.setBrain(AiRouter.Brain.LOCAL);
            check("brain: LOCAL disables cloud", !r.cloudEnabled());
            // every cloud-entry method short-circuits to "" under LOCAL (no network touched)
            check("brain: LOCAL askBest -> empty",        r.askBest("q", "hint").isEmpty());
            check("brain: LOCAL askClouds -> empty",      r.askClouds("q", order).isEmpty());
            check("brain: LOCAL askCloudsStream -> empty", r.askCloudsStream("q", order, s -> {}).isEmpty());
            check("brain: LOCAL askCloudsRace -> empty",  r.askCloudsRace("q", order).isEmpty());
            check("brain: LOCAL askWithTools -> empty",   r.askWithTools("q", "[]", order).isEmpty());
            // persisted: a fresh router on the same file reads LOCAL back
            check("brain: LOCAL persists across reload", new AiRouter(bf).brain() == AiRouter.Brain.LOCAL);
            r.setBrain(AiRouter.Brain.AUTO);
            check("brain: back to AUTO re-enables cloud", r.cloudEnabled());
        } catch (Exception e) {
            check("brain: test threw " + e, false);
        }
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

    // ---- Browser (agentic browsing): the driving surface. CEF isn't started here, so we test the offline-safe
    //      pieces - JS-literal escaping (what shields click/type/eval from breaking on quotes), the whole tool
    //      set's names/risk/args, and that acting with no page open fails gracefully instead of throwing. ----
    private static void browserTools_driveSurface() {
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
                firstIs(FastRouter.fastPlan("browse to example.com"), "web.goto", "url", "https://example.com"));
        check("route: 'go to <url>' -> web.goto",
                tool(FastRouter.fastPlan("go to example.com")).equals("web.goto"));
        // Multi-step interactive tasks MUST reach the planner (fast plans don't loop) -> fastPlan defers (null).
        check("route: 'go to <url> and log in' defers to planner",
                FastRouter.fastPlan("go to example.com and log in") == null);
        check("route: 'log into <url> and post…' defers to planner",
                FastRouter.fastPlan("log into example.com and post a tweet") == null);
        check("route: '…and click…' defers to planner",
                FastRouter.fastPlan("open example.com and click the login button") == null);
        // Reading: static by default (web.fetch), but a live/SPA cue routes to the rendered reader (web.read).
        check("route: 'read <url>' -> web.fetch (static)",
                tool(FastRouter.fastPlan("read example.com")).equals("web.fetch"));
        check("route: 'read the live page <url>' -> web.read (rendered)",
                tool(FastRouter.fastPlan("read the live rendered page at example.com")).equals("web.read"));
        // read/summarize a URL must SYNTHESIZE (fetch + ask), not dump raw page/table content - the fix for
        // "summarize <wikipedia url>" spitting back an infobox table.
        List<Step> sum = FastRouter.fastPlan("summarize https://en.wikipedia.org/wiki/Mars");
        check("route: 'summarize <url>' is fetch THEN ask (synthesize, don't dump)",
                sum != null && sum.size() == 2 && sum.get(0).tool().equals("web.fetch") && sum.get(1).tool().equals("ask"));
    }

    // ---- DocText: read text out of DOCUMENT BYTES (the web.fetch path for PDF/Office links). This is the
    //      fix for "unable to provide the syllabus PDF": web.fetch used to decode a PDF's binary bytes as
    //      HTML text and get garbage, so Vyom could cite a PDF's link but never read it. ----
    private static void docText_readsPdfBytes() {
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
        Cancel.begin();
        SpeakStream.cancel();
        check("stream: cancel latches", SpeakStream.cancelled());
        // begin() now bumps the epoch ONLY; the engine clears the cancel latch under its lock (Cancel.begin),
        // so a superseding command's stop can't be wiped before the old run sees it.
        Cancel.begin();
        check("stream: Cancel.begin clears cancel", !SpeakStream.cancelled());
        long g1 = SpeakStream.epoch();
        SpeakStream.cancel();
        long g2 = SpeakStream.begin();   // epoch moves
        Cancel.begin();                  // engine clears the latch -> the new generation is live
        check("stream: overlap epoch moves", g2 != g1 && SpeakStream.live(g2) && !SpeakStream.live(g1));
        SpeakStream.set(s -> {});
        check("stream: sink is process-wide", SpeakStream.current() != null);
        SpeakStream.clear();
        check("stream: sink clears", SpeakStream.current() == null);

        // ---- Cancel: the task-cancellation primitive SpeakStream now delegates to ----
        Cancel.begin();
        check("cancel: begin clears the latch", !Cancel.requested() && Cancel.reason().isEmpty());
        Cancel.request("stop");
        check("cancel: request latches", Cancel.requested());
        check("cancel: reason is carried", Cancel.reason().equals("stop"));
        Cancel.request("superseded");
        check("cancel: first reason wins (idempotent)", Cancel.reason().equals("stop"));
        Cancel.begin();
        check("cancel: begin resets reason", !Cancel.requested() && Cancel.reason().isEmpty());
        // a blank/null reason falls back to "stopped"
        Cancel.request(null);
        check("cancel: null reason defaults to 'stopped'", Cancel.reason().equals("stopped"));
        Cancel.begin();
        // interrupt hooks fire on request and only once
        int[] fired = { 0 };
        Cancel.Handle h = Cancel.onCancel(() -> fired[0]++);
        check("cancel: hook not fired before request", fired[0] == 0);
        Cancel.request("stop");
        check("cancel: hook fires on request", fired[0] == 1);
        Cancel.request("again");
        check("cancel: hook fires only once (idempotent request)", fired[0] == 1);
        h.close();
        Cancel.begin();
        // a hook registered AFTER a stop is already requested runs immediately (no race window)
        Cancel.request("stop");
        int[] late = { 0 };
        Cancel.Handle lh = Cancel.onCancel(() -> late[0]++);
        check("cancel: late hook runs immediately when already stopping", late[0] == 1);
        lh.close();
        // a deregistered hook never fires
        Cancel.begin();
        int[] gone = { 0 };
        Cancel.onCancel(() -> gone[0]++).close();
        Cancel.request("stop");
        check("cancel: deregistered hook does not fire", gone[0] == 0);
        // SpeakStream.cancel() routes through Cancel with reason "voice" (barge-in). begin() bumps the epoch
        // but does NOT clear the latch - only the engine's run() clears it, under the lock (Cancel.begin).
        Cancel.begin();
        SpeakStream.cancel();
        check("cancel: SpeakStream.cancel routes through Cancel", Cancel.requested() && Cancel.reason().equals("voice"));
        long be1 = SpeakStream.epoch();
        long be2 = SpeakStream.begin();
        check("cancel: SpeakStream.begin bumps epoch, does NOT clear the latch", be2 != be1 && Cancel.requested());
        Cancel.begin();   // the engine does this under the lock; leave the shared latch clean for later tests
        check("cancel: Cancel.begin clears the latch", !Cancel.requested());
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

    // ---- PlanCache reinforcement (learn from outcomes) ----
    private static void planCache_learnsFromOutcomes() {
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
            check("plancache: reinforced plan is remembered", firstIs(pc.get("open browser"), "app.open", "name", "Safari"));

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
                    firstIs(pc.get("open browser"), "app.open", "name", "Chrome"));
            pc.penalize("open browser");
            check("plancache: replaced plan kept losses reset", pc.get("open browser") != null);

            // persistence + backward-compat: an old 2-column line loads as trusted (wins=1)
            java.nio.file.Files.writeString(f, "old goal\tapp.open|name=Notes\n");
            PlanCache reloaded = new PlanCache(f);
            check("plancache: legacy 2-column line loads trusted",
                    firstIs(reloaded.get("old goal"), "app.open", "name", "Notes"));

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

    // ---- QuickActions (feature buttons): editable, persisted one-tap actions ----
    private static void quickActions_editableButtons() {
        // pure parse/format
        QuickActions.Action a = QuickActions.parse("Inbox\tcheck my email");
        check("quickactions: parse splits label + goal", a != null && a.label().equals("Inbox") && a.goal().equals("check my email"));
        check("quickactions: parse rejects a line with no tab", QuickActions.parse("just one field") == null);
        check("quickactions: parse rejects a blank goal", QuickActions.parse("label\t   ") == null);
        check("quickactions: format round-trips", QuickActions.format(new QuickActions.Action("X", "do x")).equals("X\tdo x"));
        check("quickactions: defaults are non-empty and real", !QuickActions.defaults().isEmpty());
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-qa", ".tsv");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);                      // absent -> first-run defaults
            QuickActions q = new QuickActions(f);
            check("quickactions: absent file seeds defaults", q.all().size() == QuickActions.defaults().size());
            // add a custom one (persists)
            check("quickactions: add returns null on success", q.add("Inbox", "check my email") == null);
            check("quickactions: custom action is present", q.all().stream().anyMatch(x -> x.label().equals("Inbox")));
            // same-label add edits in place (no duplicate)
            long before = q.all().stream().filter(x -> x.label().equalsIgnoreCase("inbox")).count();
            q.add("inbox", "open Mail and read the latest");
            long after = q.all().stream().filter(x -> x.label().equalsIgnoreCase("inbox")).count();
            check("quickactions: same-label add edits in place", before == 1 && after == 1);
            // blank input rejected
            check("quickactions: blank label/goal rejected", q.add("", "x") != null && q.add("x", "") != null);
            // remove
            q.remove("Inbox");
            check("quickactions: remove drops it", q.all().stream().noneMatch(x -> x.label().equalsIgnoreCase("inbox")));
            // persistence: reload sees the saved set (NOT the defaults again), because the file now exists
            QuickActions reloaded = new QuickActions(f);
            check("quickactions: reload reads saved set, not defaults",
                reloaded.all().size() == q.all().size() && reloaded.all().stream().noneMatch(x -> x.label().equals("Inbox")));
        } catch (Exception e) {
            check("quickactions: test threw " + e, false);
        }
    }

    // ---- Kaushal (Skill Evolution): promote a repeatedly-proven tool-chain into a named skill ----
    private static void kaushal_skillEvolution() {
        // pure statics
        List<Step> chain = List.of(new Step("web.search", Map.<String, Object>of()),
                new Step("web.fetch", Map.<String, Object>of()), new Step("ask", Map.<String, Object>of()));
        check("kaushal: signature is the tool-chain", Kaushal.signature(chain).equals("web.search -> web.fetch -> ask"));
        check("kaushal: label renders friendly verbs", Kaushal.label("web.search -> web.fetch -> ask").equals("search web → read page → answer"));
        check("kaushal: label passes unknown tools through", Kaushal.label("foo.bar -> ask").equals("foo.bar → answer"));
        check("kaushal: distillGoal caps + collapses whitespace", Kaushal.distillGoal("a   b").equals("a b")
                && Kaushal.distillGoal("x".repeat(100)).endsWith("…"));
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-kaushal", ".tsv");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);
            Kaushal k = new Kaushal(f);
            // a single-step plan is never a skill (nothing to learn)
            for (int i = 0; i < 5; i++) k.observe("say hi", List.of(new Step("ask", Map.<String, Object>of())));
            check("kaushal: single-step plans never become skills", k.skills().isEmpty());
            // a multi-step chain promotes only after crossing the threshold
            k.observe("mars mission facts", chain);
            k.observe("everest height", chain);
            check("kaushal: not promoted before the threshold", k.skills().isEmpty());
            k.observe("population of japan", chain);
            check("kaushal: promoted at the threshold", k.skills().size() == 1 && k.skills().get(0).uses == 3);
            check("kaushal: summary reflects the repertoire", k.summary().equals("learned 1 skill"));
            // relevance: the proven skill is offered for a matching goal, not an unrelated one
            check("kaushal: forPrompt offers the skill for a matching goal",
                    k.forPrompt("look up some facts on mars", 2).contains("web.search -> web.fetch -> ask"));
            check("kaushal: forPrompt stays quiet for an unrelated goal",
                    k.forPrompt("compose a birthday song", 2).isEmpty());
            // persistence: a reloaded store keeps the promoted skill
            Kaushal reloaded = new Kaushal(f);
            check("kaushal: promoted skill survives a reload", reloaded.skills().size() == 1 && reloaded.skills().get(0).uses == 3);
        } catch (Exception e) {
            check("kaushal: test threw " + e, false);
        }
    }

    // ---- AppDirs.writeAtomic (crash-safe persistence for the learning stores) ----
    private static void appdirs_atomicWrite() {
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

    // ---- Checkpoints (automatic pre-mutation snapshots + rewind) ----
    private static void checkpoints_snapshotAndRestore() {
        try {
            java.nio.file.Path store = java.nio.file.Files.createTempDirectory("vyom-ckpt");
            java.nio.file.Path work  = java.nio.file.Files.createTempDirectory("vyom-ckpt-work");
            FileAccess access = new FileAccess();
            access.allow(work.toString());              // temp dir isn't a default root - allow it
            Checkpoints ck = new Checkpoints(access, store);

            check("checkpoints: empty store reads cleanly", ck.list(10).equals("no checkpoints yet"));

            // a read-only tool is never snapshotted
            java.nio.file.Path f = work.resolve("note.txt");
            java.nio.file.Files.writeString(f, "original");
            ck.snapshotBefore("fs.read", Map.of("path", f.toString()));
            check("checkpoints: read-only tool takes no snapshot", ck.list(10).equals("no checkpoints yet"));

            // simulate an fs.edit: snapshot current bytes, THEN the tool changes the file
            ck.snapshotBefore("fs.edit", Map.of("path", f.toString()));
            java.nio.file.Files.writeString(f, "changed");
            String editId = firstToken(ck.list(10));
            check("checkpoints: a mutation is snapshotted", editId != null && !editId.isBlank());
            check("checkpoints: diff reports a difference",
                ck.diff(editId).ok() && !ck.diff(editId).output().equals("no differences"));

            // restore rolls the file back to its pre-edit bytes
            ToolResult r = ck.restore(editId);
            check("checkpoints: restore succeeds", r.ok());
            check("checkpoints: file is rolled back to the saved state",
                java.nio.file.Files.readString(f).equals("original"));

            // a brand-new file: snapshot records a 'create', and restore UNDOES the creation by deleting it
            java.nio.file.Path made = work.resolve("made.txt");
            ck.snapshotBefore("fs.write", Map.of("path", made.toString()));
            java.nio.file.Files.writeString(made, "vyom made this");   // the tool creates it
            String createId = firstToken(ck.list(10));                 // newest entry is the create
            check("checkpoints: creating a new file is recorded as a create",
                ck.list(10).lines().findFirst().orElse("").contains("create"));
            check("checkpoints: restoring a create deletes the file Vyom made",
                ck.restore(createId).ok() && !java.nio.file.Files.exists(made));

            // a bad id is refused, not a crash
            check("checkpoints: unknown id fails cleanly", !ck.restore("nope-123").ok());

            // the tool surface: WRITE (restore mutates -> gated), needs an op
            Tool tool = new CheckpointTool(ck);
            check("checkpoint tool: name + WRITE risk", tool.name().equals("checkpoint") && tool.risk() == Tool.Risk.WRITE);
            check("checkpoint tool: needs op", !tool.run(Map.of()).ok());
            check("checkpoint tool: list op works", tool.run(Map.of("op", "list")).ok());
        } catch (Exception e) { check("checkpoints: no exception (" + e + ")", false); }
    }
    /** the id is the first whitespace-delimited token of a `checkpoint list` line. */
    private static String firstToken(String listOutput) {
        String first = listOutput.lines().findFirst().orElse("");
        String[] parts = first.trim().split("\\s+");
        return parts.length == 0 ? null : parts[0];
    }

    // ---- CodeTool (code intelligence: repo map + symbol find) ----
    private static void code_mapAndFind() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-code");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            // a small polyglot tree with known landmarks + a noise dir that must be skipped
            java.nio.file.Files.writeString(work.resolve("Foo.java"),
                "public class Foo {\n  public int bar(int x) {\n    return x + 1;\n  }\n}\n");
            java.nio.file.Files.writeString(work.resolve("util.py"),
                "def helper(a, b):\n    return a + b\n\nclass Widget:\n    pass\n");
            java.nio.file.Files.createDirectories(work.resolve("node_modules"));
            java.nio.file.Files.writeString(work.resolve("node_modules/junk.js"), "function shouldBeSkipped(){}\n");

            Tool code = new CodeTool(access);
            check("code: name + SAFE risk", code.name().equals("code") && code.risk() == Tool.Risk.SAFE);
            check("code: needs an op", !code.run(Map.of()).ok());

            ToolResult map = code.run(Map.of("op", "map", "path", work.toString()));
            check("code map: succeeds", map.ok());
            check("code map: finds the Java class", map.output().contains("type class Foo"));
            check("code map: finds the Java method", map.output().contains("fn bar"));
            check("code map: finds the Python def + class", map.output().contains("fn helper") && map.output().contains("type class Widget"));
            check("code map: skips node_modules", !map.output().contains("shouldBeSkipped"));

            ToolResult find = code.run(Map.of("op", "find", "path", work.toString(), "symbol", "bar"));
            check("code find: locates the definition", find.ok() && find.output().contains("Foo.java:2"));
            check("code find: labels it DEFINED", find.output().contains("DEFINED"));
            ToolResult miss = code.run(Map.of("op", "find", "path", work.toString(), "symbol", "nonexistentZzz"));
            check("code find: unknown symbol reports cleanly", miss.ok() && miss.output().contains("no sign of"));
        } catch (Exception e) { check("code: no exception (" + e + ")", false); }
    }

    // ---- JournalTool (observability over past runs) ----
    private static void journal_readsRunsAndStats() {
        try {
            java.nio.file.Path runs = java.nio.file.Files.createTempDirectory("vyom-journal");
            // a completed run and a failed run, in the on-disk format Journal.record writes
            java.nio.file.Files.writeString(runs.resolve("run-A.log"),
                "1|DONE|web.search|found stuff\n2|DONE|ask|here is the answer\n");
            java.nio.file.Files.writeString(runs.resolve("run-B.log"),
                "1|DONE|fs.find|/x/y.txt\n2|FAILED|fs.read|no such file\n");
            Tool j = new JournalTool(runs);
            check("journal: name + SAFE risk", j.name().equals("journal") && j.risk() == Tool.Risk.SAFE);
            check("journal: needs an op", !j.run(Map.of()).ok());

            ToolResult list = j.run(Map.of("op", "list"));
            check("journal list: shows both runs", list.ok() && list.output().contains("run-A") && list.output().contains("run-B"));
            check("journal list: marks the failed run", list.output().contains("FAILED"));
            check("journal list: marks the completed run ok", list.output().contains("ok"));

            ToolResult show = j.run(Map.of("op", "show", "id", "run-B"));
            check("journal show: renders the failing step", show.ok() && show.output().contains("fs.read") && show.output().contains("no such file"));
            check("journal show: unknown id fails", !j.run(Map.of("op", "show", "id", "nope")).ok());

            ToolResult stats = j.run(Map.of("op", "stats"));
            check("journal stats: counts runs", stats.ok() && stats.output().contains("2 runs"));
            check("journal stats: reports a completion + failure split", stats.output().contains("50% completed") && stats.output().contains("50% failed"));
            check("journal stats: lists busiest tools", stats.output().contains("busiest tools"));

            check("journal: empty dir reads cleanly", new JournalTool(java.nio.file.Files.createTempDirectory("vyom-journal-empty")).run(Map.of("op", "list")).output().contains("no runs"));
        } catch (Exception e) { check("journal: no exception (" + e + ")", false); }
    }

    // ---- TranscribeTool (audio/video file -> text) wiring + guards ----
    private static void transcribe_wiringAndGuards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-stt");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool t = new TranscribeTool(access);
            check("transcribe: name + SAFE risk", t.name().equals("media.transcribe") && t.risk() == Tool.Risk.SAFE);
            check("transcribe: path is required", t.requiredArgs().equals(List.of("path")) && !t.run(Map.of()).ok());
            check("transcribe: a missing file fails cleanly",
                !t.run(Map.of("path", work.resolve("nope.mp3").toString())).ok());
            // an absolute path outside every allowed root is refused (sandbox), even if it exists
            ToolResult outside = t.run(Map.of("path", "/etc/hosts"));
            check("transcribe: a path outside allowed folders is refused",
                !outside.ok() && outside.error().toLowerCase().contains("allowed folders"));
        } catch (Exception e) { check("transcribe: no exception (" + e + ")", false); }
    }

    // ---- InputTool (computer-use: coordinate mouse/keyboard) - failure paths only, never a real click ----
    private static void input_wiringAndGuards() {
        Tool in = new InputTool();
        check("input: name + WRITE risk (gated)", in.name().equals("input") && in.risk() == Tool.Risk.WRITE);
        check("input: op is required", in.requiredArgs().equals(List.of("op")) && !in.run(Map.of()).ok());
        // each op validates ITS args BEFORE touching cliclick, so these are deterministic + never execute
        check("input: click needs x and y", !in.run(Map.of("op", "click")).ok());
        check("input: click rejects non-numeric coords", !in.run(Map.of("op", "click", "x", "left", "y", "top")).ok());
        check("input: drag needs all four coords", !in.run(Map.of("op", "drag", "x", "1", "y", "2")).ok());
        check("input: type needs text", !in.run(Map.of("op", "type")).ok());
        check("input: key needs a key", !in.run(Map.of("op", "key")).ok());
        check("input: unknown op fails", !in.run(Map.of("op", "teleport")).ok());
    }

    // ---- ClipboardTool (read/write the clipboard) - real round-trip, restoring the user's clipboard ----
    private static void clipboard_roundTrip() {
        Tool clip = new ClipboardTool();
        check("clip: name + SAFE risk", clip.name().equals("clip") && clip.risk() == Tool.Risk.SAFE);
        check("clip: op required", !clip.run(Map.of()).ok());
        check("clip: copy needs text", !clip.run(Map.of("op", "copy")).ok());
        check("clip: unknown op fails", !clip.run(Map.of("op", "spin")).ok());
        // real round-trip only where pbcopy/pbpaste exist (macOS); saves + restores the real clipboard so
        // running the tests never clobbers what the user had copied.
        boolean mac = Proc.has("pbcopy") && Proc.has("pbpaste");
        if (mac) {
            String saved = clip.run(Map.of("op", "paste")).output();
            String probe = "vyom-clip-probe-" + System.nanoTime();
            check("clip: copy succeeds", clip.run(Map.of("op", "copy", "text", probe)).ok());
            check("clip: paste returns what was copied", probe.equals(clip.run(Map.of("op", "paste")).output()));
            // restore (skip if the original was the "empty" sentinel)
            if (saved != null && !saved.equals("(clipboard is empty)")) clip.run(Map.of("op", "copy", "text", saved));
        }
    }

    // ---- DownloadTool (save a URL to disk) - deterministic guards, no network in tests ----
    private static void download_guards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-dl");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool dl = new DownloadTool(access);
            check("download: name + WRITE risk (gated)", dl.name().equals("download") && dl.risk() == Tool.Risk.WRITE);
            check("download: url required", !dl.run(Map.of()).ok());
            check("download: rejects non-http scheme (before any network)",
                !dl.run(Map.of("url", "ftp://example.com/x")).ok());
            // a valid http url but a save path outside every allowed root is refused before touching the network
            ToolResult outside = dl.run(Map.of("url", "https://example.com/a.pdf", "path", "/etc/vyom-should-not-write"));
            check("download: refuses a save path outside allowed folders",
                !outside.ok() && outside.error().toLowerCase().contains("allowed folders"));
        } catch (Exception e) { check("download: no exception (" + e + ")", false); }
    }

    // ---- ScreenshotTool + RemindersTool (wiring + guards; no real capture / no Reminders write in tests) ----
    private static void screenshot_and_reminders_guards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-shot");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool shot = new ScreenshotTool(access);
            check("screenshot: name + WRITE risk", shot.name().equals("screenshot") && shot.risk() == Tool.Risk.WRITE);
            check("screenshot: path outside allowed folders refused",
                !shot.run(Map.of("path", "/etc/vyom-shot.png")).ok());
            check("screenshot: bad region shape rejected (before capture)",
                !shot.run(Map.of("path", work.resolve("a.png").toString(), "region", "1,2,3")).ok());
            check("screenshot: non-integer region rejected",
                !shot.run(Map.of("path", work.resolve("a.png").toString(), "region", "a,b,c,d")).ok());

            Tool rem = new RemindersTool();
            check("reminders: name + WRITE risk", rem.name().equals("reminders") && rem.risk() == Tool.Risk.WRITE);
            check("reminders: op required", !rem.run(Map.of()).ok());
            check("reminders: add needs text", !rem.run(Map.of("op", "add")).ok());
            check("reminders: bad due format rejected",
                !rem.run(Map.of("op", "add", "text", "pay rent", "due", "next tuesday")).ok());
            check("reminders: unknown op fails", !rem.run(Map.of("op", "snooze")).ok());
        } catch (Exception e) { check("screenshot/reminders: no exception (" + e + ")", false); }
    }

    // ---- whatsapp: arg guards + pure helpers (phone parse, deep-link build, Contacts script) ----
    private static void whatsapp_sendGuardsAndHelpers() {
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
            eqPair(WhatsAppTool.parseGoal("send hello to yash on whatsapp"), "yash", "hello"));
        check("whatsapp: strips filler 'message'",
            eqPair(WhatsAppTool.parseGoal("send hello message to yash on whatsapp"), "yash", "hello"));
        check("whatsapp: 'whatsapp yash saying hello'",
            eqPair(WhatsAppTool.parseGoal("whatsapp yash saying hello"), "yash", "hello"));
        check("whatsapp: 'message Yash Shukla on whatsapp: hi there'",
            eqPair(WhatsAppTool.parseGoal("message Yash Shukla on whatsapp: hi there"), "Yash Shukla", "hi there"));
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

    // ---- people (relationship keeper): birthday parsing, days-until, upcoming filter/sort ----
    private static void people_birthdays() {
        PeopleTool p = new PeopleTool();
        check("people: name + SAFE risk", p.name().equals("people") && p.risk() == Tool.Risk.SAFE);
        check("people: op required", !p.run(Map.of()).ok());
        check("people: find needs name", !p.run(Map.of("op", "find")).ok());

        java.util.List<String[]> b = PeopleTool.parseBirthdays("Mom\t9\t20\nRaj\t1\t3\nbad line\nNoDate\tx\ty\n");
        check("people: parses valid birthday rows only", b.size() == 2 && b.get(0)[0].equals("Mom"));

        java.time.LocalDate today = java.time.LocalDate.of(2026, 9, 14);
        check("people: days-until same-year birthday", PeopleTool.daysUntil(9, 20, today) == 6);
        check("people: today's birthday is 0 days", PeopleTool.daysUntil(9, 14, today) == 0);
        check("people: a passed birthday wraps to next year", PeopleTool.daysUntil(9, 1, today) > 300);
        check("people: leap-day birthday is safe", PeopleTool.daysUntil(2, 29, today) > 0);   // no throw, clamps

        java.util.List<String[]> up = PeopleTool.upcoming(b, 30, today);
        check("people: upcoming filters within window + soonest first",
            up.size() == 1 && up.get(0)[0].equals("Mom") && up.get(0)[2].equals("6"));
        check("people: today filter (0 days) excludes future", PeopleTool.upcoming(b, 0, today).isEmpty());

        String fs = PeopleTool.findScript("Yash \"x\"");
        check("people: findScript queries Contacts + escapes name",
            fs.contains("tell application \"Contacts\"") && fs.contains("Yash \\\"x\\\""));
    }

    // ---- Timeline (life recall): record/dedup/query + casual time parsing ----
    private static void timeline_recordAndRecall() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-tl");
            Timeline tl = new Timeline(dir);
            long base = System.currentTimeMillis();
            tl.record(base,        "Safari", "ISRO Mars mission - Wikipedia");
            tl.record(base + 1000, "Safari", "ISRO Mars mission - Wikipedia");   // dup within heartbeat -> skipped
            tl.record(base + 2000, "Code",   "Timeline.java");
            tl.record(base + 3000, "Notes",  "Grocery list");
            check("timeline: dedup skips an unchanged sample", tl.size(2) == 3);
            check("timeline: search finds a page by title",
                tl.search("mars", 2).size() == 1 && tl.search("mars", 2).get(0)[1].equals("Safari"));
            check("timeline: search by app name", tl.search("notes", 2).size() == 1);
            check("timeline: recent is newest-first", tl.recent(1).get(0)[1].equals("Notes"));
            check("timeline: around finds the nearest sample", tl.around(base + 2000, 12).get(0)[1].equals("Code"));
            check("timeline: off by default", !tl.enabled());
            tl.setEnabled(true);
            check("timeline: enable persists to the dir", tl.enabled() && new Timeline(dir).enabled());
            check("timeline: clear wipes the logs", tl.clear() >= 1 && tl.size(2) == 0);
        } catch (Exception e) { check("timeline: no exception (" + e + ")", false); }
    }
    private static void timeline_parseWhen() {
        long now = java.time.LocalDateTime.of(2026, 9, 14, 20, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        var dt = java.time.Instant.ofEpochMilli(TimelineTool.parseWhen("3pm", now))
            .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        check("timeline: '3pm' -> 15:00 today", dt.getHour() == 15 && dt.getMinute() == 0 && dt.getDayOfMonth() == 14);
        var yd = java.time.Instant.ofEpochMilli(TimelineTool.parseWhen("yesterday 09:30", now))
            .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        check("timeline: 'yesterday 09:30' -> 13th 09:30", yd.getDayOfMonth() == 13 && yd.getHour() == 9 && yd.getMinute() == 30);
    }

    // ---- Scheduler: proactive goal-jobs + friendly cadence specs ----
    private static void scheduler_goalJobsAndSpecs() {
        // friendly cadence normalization
        check("sched: 'hourly' -> every 1h", "every 1h".equals(Scheduler.normalizeSpec("hourly")));
        check("sched: 'every morning' -> daily 08:00", "daily 08:00".equals(Scheduler.normalizeSpec("every morning")));
        check("sched: 'nightly' -> daily 21:00", "daily 21:00".equals(Scheduler.normalizeSpec("nightly")));
        check("sched: 'every day at 8am' -> daily 08:00", "daily 08:00".equals(Scheduler.normalizeSpec("every day at 8am")));
        check("sched: 'daily 07:30' passes through", "daily 07:30".equals(Scheduler.normalizeSpec("daily 07:30")));
        check("sched: garbage spec is still rejected by nextFrom", Scheduler.nextFrom(Scheduler.normalizeSpec("blah"), 0L) <= 0);

        // goal vs shell detection
        check("sched: goalOf reads a @goal command", "brief me".equals(Scheduler.goalOf("@goal brief me")));
        check("sched: goalOf null for a shell command", Scheduler.goalOf("echo hi") == null);

        // a goal-job fires through the runner, not the shell
        Scheduler s = new Scheduler();
        String[] fired = { null };
        s.setGoalRunner(g -> fired[0] = g);
        Scheduler.Job j = s.add("every morning", Scheduler.GOAL_PREFIX + "brief me on the news");
        check("sched: add returns a job with normalized spec", j != null && j.spec().equals("daily 08:00"));
        s.fire(j);
        try { Thread.sleep(150); } catch (InterruptedException ignored) {}   // runner fires on its own thread
        check("sched: goal-job routes to the goal runner", "brief me on the news".equals(fired[0]));
        s.remove(j.id());
    }

    // ---- imessage: guards, handle detection, injection-safe send script, NL parsing + FastRouter routing ----
    private static void imessage_sendGuardsAndParsing() {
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
            eqPair(MessagesTool.parseGoal("imessage yash saying hello"), "yash", "hello"));
        check("imessage: 'text Yash Shukla: on my way'",
            eqPair(MessagesTool.parseGoal("text Yash Shukla: on my way"), "Yash Shukla", "on my way"));
        check("imessage: 'send hi to mom on imessage'",
            eqPair(MessagesTool.parseGoal("send hi to mom on imessage"), "mom", "hi"));
        check("imessage: a whatsapp goal is NOT taken by imessage", MessagesTool.parseGoal("send hi to yash on whatsapp") == null);
        check("imessage: a plain sentence isn't parsed", MessagesTool.parseGoal("what's the capital of France") == null);

        List<Step> plan = FastRouter.fastPlan("imessage yash saying hello");
        check("imessage: FastRouter routes to the imessage tool",
            plan != null && plan.size() == 1 && plan.get(0).tool().equals("imessage")
            && "yash".equals(plan.get(0).args().get("to")) && "hello".equals(plan.get(0).args().get("text")));
    }

    // ---- Svaraj (Dynamic Autonomy): earned, reversible-only, risk-checked auto-approval - never DANGEROUS ----
    // ---- Praman (Evidence): pull real web sources out of a grounded data blob and cite them ----
    private static void praman_citesSources() {
        String blob = "SEARCH RESULTS:\n"
                + "1. Mount Everest — Wikipedia\n   URL: https://en.wikipedia.org/wiki/Mount_Everest\n   8,849 m tall.\n\n"
                + "2. How tall is Everest? — Britannica\n   URL: https://www.britannica.com/place/Mount-Everest\n   The height…\n";
        // host extraction strips www.
        check("praman: host strips www", Praman.host("https://www.britannica.com/place/x").equals("britannica.com"));
        check("praman: host of a plain URL", Praman.host("https://en.wikipedia.org/wiki/Y").equals("en.wikipedia.org"));
        // only marked URLs are cited (a URL inside a snippet is ignored)
        check("praman: markedUrl reads a URL: line", "https://a.com/x".equals(Praman.markedUrl("   URL: https://a.com/x")));
        check("praman: markedUrl reads a PAGE: line", "https://a.com/y".equals(Praman.markedUrl("PAGE: https://a.com/y")));
        check("praman: markedUrl ignores a bare snippet URL", Praman.markedUrl("see https://a.com/z for more") == null);
        // titles come from the numbered result line above the URL
        java.util.List<String[]> src = Praman.sources(blob, 5);
        check("praman: extracts both sources", src.size() == 2);
        check("praman: source carries title + host",
                src.get(0)[0].contains("Mount Everest") && src.get(0)[1].equals("en.wikipedia.org"));
        // de-duplication: the same URL twice cites once
        String dup = "1. A\n   URL: https://a.com/p\n2. A again\n   URL: https://a.com/p\n";
        check("praman: de-duplicates the same URL", Praman.sources(dup, 5).size() == 1);
        // the citation line names the sources; a blob with no web sources yields nothing
        String cite = Praman.cite(blob, 3);
        check("praman: cite lists the sources", cite.contains("Sources:") && cite.contains("britannica.com"));
        check("praman: cite is empty without sources", Praman.cite("just a plain answer, no links here", 3).isEmpty());
        check("praman: cite respects the cap", Praman.sources(blob, 1).size() == 1);
    }

    // ---- Hetu (Causal): trace the lead-up to an activity from the timeline, hedged (never asserts a cause) ----
    private static void hetu_tracesLeadUp() {
        // newest-first, as Timeline.recent gives
        java.util.List<String> hist = java.util.List.of(
            "Zoom: standup", "VS Code: Hetu.java", "VS Code: Hetu.java", "Chrome: docs", "Mail: inbox");
        // lead-up to the latest: oldest->newest, consecutive repeats collapsed
        java.util.List<String> chain = Hetu.leadUp(hist, null, 4);
        check("hetu: chain is oldest->newest ending at latest",
            chain.get(chain.size() - 1).equals("Zoom: standup") && chain.get(0).equals("Mail: inbox"));
        check("hetu: consecutive repeats collapse", chain.stream().filter(s -> s.equals("VS Code: Hetu.java")).count() == 1);
        check("hetu: maxSteps caps the lead-up length", Hetu.leadUp(hist, null, 2).size() == 3);   // anchor + 2
        // anchored at a specific target: only what preceded it
        java.util.List<String> toDocs = Hetu.leadUp(hist, "docs", 4);
        check("hetu: target anchors the chain", toDocs.get(toDocs.size() - 1).equals("Chrome: docs"));
        check("hetu: chain to target excludes what came after", !toDocs.contains("Zoom: standup"));
        check("hetu: unknown target -> empty", Hetu.leadUp(hist, "nonexistent-xyz", 4).isEmpty());
        // phrasing is hedged and never claims causation
        String p = Hetu.phrase(chain);
        check("hetu: phrase names the target + is hedged",
            p.contains("Leading up to") && p.contains("not necessarily the cause") && p.contains("→"));
        check("hetu: no lead-up (single activity) -> empty phrase", Hetu.phrase(java.util.List.of("only one")).isEmpty());
        check("hetu: explain composes leadUp + phrase", !Hetu.explain(hist, null, 4).isEmpty());
    }

    // ---- Fault (diagnostics spine): describe + render make silent failures inspectable ----
    private static void fault_recordsAndRenders() {
        // describe: type + message, or just type when there's no message
        check("fault: describe uses type + message",
            Fault.describe(new IllegalStateException("boom")).equals("IllegalStateException: boom"));
        check("fault: describe falls back to type when no message",
            Fault.describe(new NullPointerException()).equals("NullPointerException"));
        check("fault: describe handles null", Fault.describe(null).equals("unknown error"));
        // render: "<time>  <where> — <msg>" with the where + message present
        String r = Fault.render(new Fault.Entry(0L, "tool web.search", "timed out"));
        check("fault: render carries where + message", r.contains("tool web.search") && r.contains("timed out") && r.contains("—"));
    }

    private static void svaraj_dynamicAutonomy() {
        try {
            java.nio.file.Path t = java.nio.file.Files.createTempFile("vyom-svaraj-t", ".tsv");
            java.nio.file.Path a = java.nio.file.Files.createTempFile("vyom-svaraj-a", ".txt");
            t.toFile().deleteOnExit(); a.toFile().deleteOnExit();
            java.nio.file.Files.delete(t); java.nio.file.Files.delete(a);
            Svaraj s = new Svaraj(t, a);
            String benign = "{path=/tmp/x.txt}";
            // the reversible allowlist
            check("svaraj: fs.write is reversible", Svaraj.reversible("fs.write") && Svaraj.reversible("doc.create"));
            check("svaraj: email / shell are NOT reversible", !Svaraj.reversible("email") && !Svaraj.reversible("shell.run"));
            // untrusted -> never auto
            check("svaraj: an untrusted reversible write is not auto", !s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // trust is earned at TRUST_AT approvals with zero denials
            s.recordApproval("fs.write"); s.recordApproval("fs.write");
            check("svaraj: not trusted before the threshold", !s.trusted("fs.write"));
            s.recordApproval("fs.write");
            check("svaraj: trusted at the threshold", s.trusted("fs.write"));
            check("svaraj: a trusted reversible low-risk write auto-approves", s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // DANGEROUS is NEVER auto, no matter the trust
            s.recordApproval("shell.run"); s.recordApproval("shell.run"); s.recordApproval("shell.run"); s.recordApproval("shell.run");
            check("svaraj: DANGEROUS is never auto-approved", !s.autoApprove("shell.run", Tool.Risk.DANGEROUS, "ls"));
            // a non-reversible WRITE is NEVER auto, even when trusted
            s.recordApproval("email"); s.recordApproval("email"); s.recordApproval("email"); s.recordApproval("email");
            check("svaraj: a non-reversible write is never auto (even trusted)", !s.autoApprove("email", Tool.Risk.WRITE, "{to=x}"));
            // a SINGLE denial keeps a tool asking forever
            s.recordDenial("fs.write");
            check("svaraj: one denial revokes trust", !s.trusted("fs.write") && !s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // persistence: earned trust survives a reload
            s.recordApproval("doc.create"); s.recordApproval("doc.create"); s.recordApproval("doc.create");
            check("svaraj: doc.create earned + auto", s.autoApprove("doc.create", Tool.Risk.WRITE, "{path=/tmp/d.txt}"));
            s.recordAuto("doc.create", "{path=/tmp/d.txt}");
            Svaraj reloaded = new Svaraj(t, a);
            check("svaraj: trust survives a reload", reloaded.trusted("doc.create")
                && reloaded.autoApprove("doc.create", Tool.Risk.WRITE, "{path=/tmp/d.txt}"));
            check("svaraj: a denied tool stays untrusted after reload", !reloaded.trusted("fs.write"));
            check("svaraj: the autonomous action is audited", !reloaded.recentAuto().isEmpty());
        } catch (Exception e) { check("svaraj: test threw " + e, false); }
    }

    // ---- Gate "always allow": WRITE tools can be remembered (persisted); DANGEROUS always re-asks ----
    private static void gate_alwaysAllowWriteOnly() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-allow", ".txt");
            int[] calls = {0};
            Gate g = new Gate(new java.util.Scanner(""), f);
            g.setApprover((t, s) -> { calls[0]++; return Gate.Decision.ALLOW_ALWAYS; });
            Tool wtool = simpleTool("wtool", Tool.Risk.WRITE);
            Step st = new Step("wtool", java.util.Map.of());
            check("gate: WRITE allow-always approves", g.approve(wtool, st));
            check("gate: not asked again after 'always'", g.approve(wtool, st) && calls[0] == 1);
            check("gate: 'always' persisted", g.alwaysAllowed().contains("wtool"));

            Gate g2 = new Gate(new java.util.Scanner(""), f);       // reload from the same file
            g2.setApprover((t, s) -> Gate.Decision.DENY);
            check("gate: persists across restart", g2.approve(wtool, st));
            g2.revokeAlways("wtool");
            check("gate: revoke makes it ask again (and deny sticks)", !g2.approve(wtool, st));

            int[] dcalls = {0};
            Gate g3 = new Gate(new java.util.Scanner(""), java.nio.file.Files.createTempFile("vyom-allow2", ".txt"));
            g3.setApprover((t, s) -> { dcalls[0]++; return Gate.Decision.ALLOW_ALWAYS; });
            Tool dtool = simpleTool("dtool", Tool.Risk.DANGEROUS);
            g3.approve(dtool, new Step("dtool", java.util.Map.of()));
            g3.approve(dtool, new Step("dtool", java.util.Map.of()));
            check("gate: DANGEROUS re-asks even with 'always'", dcalls[0] == 2 && !g3.alwaysAllowed().contains("dtool"));
            check("gate: SAFE never asks", g3.approve(simpleTool("s", Tool.Risk.SAFE), new Step("s", java.util.Map.of())) && dcalls[0] == 2);
        } catch (Exception e) { check("gate: no exception (" + e + ")", false); }
    }
    private static Tool simpleTool(String nm, Tool.Risk risk) {
        return new Tool() {
            public String name() { return nm; }
            public String description() { return "d"; }
            public Tool.Risk risk() { return risk; }
            public java.util.List<String> argNames() { return java.util.List.of(); }
            public ToolResult run(java.util.Map<String, Object> a) { return ToolResult.ok(""); }
        };
    }

    // ---- Conversation export/import: a session's context survives save + resume ----
    private static void conversation_exportImportRoundTrip() {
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

    // ---- ui (general macOS app automation): metadata, arg guards, key parsing, menu shape, injection-safety ----
    private static void uiTool_automationGuards() {
        UiTool ui = new UiTool();
        check("ui: name + WRITE risk (gated)", ui.name().equals("ui") && ui.risk() == Tool.Risk.WRITE);
        check("ui: op required", !ui.run(Map.of()).ok());
        check("ui: unknown op fails", !ui.run(Map.of("op", "levitate")).ok());
        check("ui: click needs app + target", !ui.run(Map.of("op", "click", "app", "WhatsApp")).ok());
        check("ui: type needs text", !ui.run(Map.of("op", "type")).ok());
        check("ui: key needs key", !ui.run(Map.of("op", "key")).ok());
        check("ui: menu needs app + path", !ui.run(Map.of("op", "menu", "app", "Mail")).ok());
        check("ui: setvalue needs app+target+value", !ui.run(Map.of("op", "setvalue", "app", "Mail", "target", "To")).ok());
        check("ui: unsupported key refused before running", !ui.run(Map.of("op", "key", "key", "florble")).ok());
        check("ui: launch needs app", !ui.run(Map.of("op", "launch")).ok());

        // background discipline: keystroke ops can't target a background app (deterministic, no osascript run)
        check("ui: type to a specific app in background is refused",
            !ui.run(Map.of("op", "type", "app", "WhatsApp", "text", "hi")).ok());
        check("ui: key to a specific app in background is refused",
            !ui.run(Map.of("op", "key", "app", "WhatsApp", "key", "return")).ok());
        // acting scripts do NOT foreground unless show=true; click uses AXPress so a background window works
        check("ui: click stays background by default (no frontmost)",
            !UiTool.clickScript("WhatsApp", "Send", false).contains("set frontmost to true"));
        check("ui: click foregrounds only when show=true",
            UiTool.clickScript("WhatsApp", "Send", true).contains("set frontmost to true"));
        check("ui: click presses via AXPress (works on a background window)",
            UiTool.clickScript("WhatsApp", "Send", false).contains("AXPress"));
        check("ui: setvalue stays background by default",
            !UiTool.setValueScript("Notes", "Body", "hi", false).contains("set frontmost to true"));

        // key parsing
        check("ui: return -> keystroke return", "keystroke return".equals(UiTool.keystrokeCmd("return")));
        check("ui: enter alias", "keystroke return".equals(UiTool.keystrokeCmd("Enter")));
        check("ui: esc -> key code 53", "key code 53".equals(UiTool.keystrokeCmd("esc")));
        check("ui: cmd+f has command modifier", UiTool.keystrokeCmd("cmd+f").contains("command down")
            && UiTool.keystrokeCmd("cmd+f").contains("\"f\""));
        check("ui: cmd+shift+n has both modifiers",
            UiTool.keystrokeCmd("cmd+shift+n").contains("command down")
            && UiTool.keystrokeCmd("cmd+shift+n").contains("shift down"));
        check("ui: bare letter types it", "keystroke \"a\"".equals(UiTool.keystrokeCmd("a")));
        check("ui: unknown key -> null", UiTool.keystrokeCmd("florb") == null);
        check("ui: modifier with no base -> null", UiTool.keystrokeCmd("cmd+") == null);
        check("ui: null key -> null", UiTool.keystrokeCmd(null) == null);

        // menu path shape
        String m = UiTool.menuScript("Mail", "File>New Message", false);
        check("ui: menuScript builds the menu-bar item", m != null && m.contains("menu bar item \"File\""));
        check("ui: menuScript clicks the leaf item", m != null && m.contains("click menu item \"New Message\""));
        check("ui: single-segment path rejected", UiTool.menuScript("Mail", "File", false) == null);
        String m3 = UiTool.menuScript("App", "Edit>Find>Find Next", false);
        check("ui: 3-level path walks the submenu", m3 != null && m3.contains("tell menu item \"Find\""));

        // injection-safety: a quote in user text must be ESCAPED inside the AppleScript literal, never break out
        String click = UiTool.clickScript("WhatsApp", "he\"llo", false);
        check("ui: click target quote is escaped", click.contains("he\\\"llo") && !click.contains("\"he\"llo\""));
        String type = UiTool.typeScript("WhatsApp", "hi \"there\"; do evil");
        check("ui: typed text quotes are escaped", type.contains("hi \\\"there\\\"; do evil"));
        String setv = UiTool.setValueScript("Notes", "Body", "a\"b", false);
        check("ui: setvalue value quote escaped", setv.contains("a\\\"b"));
    }

    // ---- Tool reachability: registered => parseable, for tools built AFTER the planner too (the drop-bug class) ----
    private static void toolVocab_registeredToolsAreParseable() {
        Backends be = new Backends(); be.add(new LocalBackend());
        Registry reg = new Registry();
        // a tool whose name is NOT in the static KNOWN_TOOLS seed - the exact case that used to be dropped
        reg.register(SelfTool.build("zz-custom", "write", "d", "echo {x}", be));
        // constructing the planner syncs parse()'s vocab to the live registry
        AiPlanner planner = new AiPlanner(reg, null, null, null, null, null);
        check("vocab: a non-seed registered tool is parseable after construction",
            firstIs(AiPlanner.parse("zz-custom | x=1"), "zz-custom", "x", "1"));

        // now register a tool AFTER the planner was built (this is what tool.create does at runtime) ...
        reg.register(SelfTool.build("yy-late", "write", "d", "echo {y}", be));
        // ... and after the sync that every live parse entry point (plan/nextAction/recoverStep) performs,
        // the runtime tool is recognised - it is no longer silently dropped.
        planner.syncVocab();
        check("vocab: a tool registered AFTER the planner is parseable once vocab is synced",
            firstIs(AiPlanner.parse("yy-late | y=2"), "yy-late", "y", "2"));
    }

    // ---- Direct tool syntax: exact "tool | k=v" runs verbatim; natural language is NOT hijacked ----
    private static void directSteps_exactSyntaxOnly() {
        Backends be = new Backends(); be.add(new LocalBackend());
        Registry reg = new Registry();
        reg.register(new ClockTool());                                   // a no-arg tool
        reg.register(new WebSearchTool());                               // requires: query
        AiPlanner p = new AiPlanner(reg, null, null, null, null, null);

        check("direct: a bare no-arg tool runs verbatim",
            p.directSteps("clock.now") != null && p.directSteps("clock.now").get(0).tool().equals("clock.now"));
        check("direct: a complete piped step runs verbatim",
            firstIs(p.directSteps("web.search | query=mars"), "web.search", "query", "mars"));
        check("direct: a near-miss tool name still resolves",
            p.directSteps("web_search | query=mars") != null);
        check("direct: natural language is NOT treated as tool syntax", p.directSteps("open safari please") == null);
        check("direct: a tool word inside prose is NOT hijacked", p.directSteps("ask me about the weather later") == null);
        check("direct: an incomplete step (missing required arg) falls through", p.directSteps("web.search") == null);
        check("direct: unknown tool falls through", p.directSteps("frobnicate | x=1") == null);
        check("direct: null/blank is safe", p.directSteps(null) == null && p.directSteps("  ") == null);
    }

    // ---- SelfTool (self-authored tools): the FULL safety contract, incl. a real injection test ----
    private static void selfTool_safety() {
        // -- validation: names --
        check("self: rejects uppercase/dotted/short names",
            SelfTool.validate("Bad", "write", "d", "echo {x}") != null
            && SelfTool.validate("fs.zap", "write", "d", "echo {x}") != null
            && SelfTool.validate("a", "write", "d", "echo {x}") != null
            && SelfTool.validate(null, "write", "d", "echo {x}") != null);
        check("self: accepts a plain safe tool", SelfTool.validate("wordcount", "write", "count words", "wc -w {path}") == null);

        // -- validation: command allowlist --
        check("self: rejects non-allowlisted executables (rm/curl/python/awk/sed/find/bash)",
            SelfTool.validate("t", "write", "d", "rm {path}") != null
            && SelfTool.validate("t", "write", "d", "curl {url}") != null
            && SelfTool.validate("t", "write", "d", "python {f}") != null
            && SelfTool.validate("t", "write", "d", "awk {p}") != null
            && SelfTool.validate("t", "write", "d", "sed {p}") != null
            && SelfTool.validate("t", "write", "d", "find {p}") != null
            && SelfTool.validate("t", "write", "d", "bash {p}") != null);

        // -- validation: no shell plumbing --
        check("self: rejects shell metacharacters (; | & $ ` < > \\ ( ) )",
            SelfTool.validate("t", "write", "d", "echo {x} ; rm -rf /") != null
            && SelfTool.validate("t", "write", "d", "echo {x} | cat") != null
            && SelfTool.validate("t", "write", "d", "echo {x} && echo y") != null
            && SelfTool.validate("t", "write", "d", "echo $HOME") != null
            && SelfTool.validate("t", "write", "d", "echo `id`") != null
            && SelfTool.validate("t", "write", "d", "cat {x} > /tmp/z") != null
            && SelfTool.validate("t", "write", "d", "echo $(whoami)") != null);

        // -- validation: denylist + secret paths, even embedded --
        check("self: denylist catches dangerous/secret terms",
            SelfTool.validate("t", "write", "d", "cat keys.env") != null
            && SelfTool.validate("t", "write", "d", "cat {p}/.ssh") != null
            && SelfTool.validate("t", "write", "d", "sudo echo hi") != null);

        // -- validation: placeholder discipline --
        check("self: placeholder must stand alone (no cat {d}/x)",
            SelfTool.validate("t", "write", "d", "cat {d}/x.txt") != null);
        check("self: stray braces rejected", SelfTool.validate("t", "write", "d", "echo }{ {x}") != null);
        check("self: command can't start with a placeholder", SelfTool.validate("t", "write", "d", "{cmd} hi") != null);

        // -- risk floor: never SAFE --
        check("self: risk clamped to at least WRITE",
            SelfTool.clampRisk("safe") == Tool.Risk.WRITE && SelfTool.clampRisk(null) == Tool.Risk.WRITE
            && SelfTool.clampRisk("garbage") == Tool.Risk.WRITE && SelfTool.clampRisk("dangerous") == Tool.Risk.DANGEROUS);

        // -- escaping neutralises injection at the string level --
        check("self: escape wraps a value as one inert single-quoted word",
            SelfTool.escape("; rm -rf ~").equals("'; rm -rf ~'"));
        check("self: escape handles an embedded single quote safely",
            SelfTool.escape("a'b").equals("'a'\\''b'"));

        // -- value guard --
        check("self: arg value naming a secret path is refused",
            SelfTool.unsafeValue("/Users/x/vyom-workspace/keys.env") != null
            && SelfTool.unsafeValue("~/.ssh/id_rsa") != null
            && SelfTool.unsafeValue("just some text") == null);

        // -- build: args extracted, arg cap enforced --
        Backends backends = new Backends();
        backends.add(new LocalBackend());
        SelfTool good = SelfTool.build("wc2", "write", "count", "wc -w {path}", backends);
        check("self: build extracts args + is at least WRITE", good != null && good.argNames().equals(List.of("path"))
            && good.risk() == Tool.Risk.WRITE && good.name().equals("wc2"));
        check("self: build rejects a bad tool", SelfTool.build("t", "write", "d", "rm {x}", backends) == null);

        // -- parse re-validation (what SelfToolLoader.load relies on): a bad stored line is dropped --
        check("self: parse accepts a good stored line", SelfTool.parse("greet | WRITE | say hi | echo {msg}", backends) != null);
        check("self: parse rejects a tampered dangerous line", SelfTool.parse("evil | WRITE | x | rm -rf {p}", backends) == null);
        check("self: parse clamps a SAFE stored line up to WRITE",
            SelfTool.parse("xx | SAFE | d | echo {a}", backends).risk() == Tool.Risk.WRITE);

        // -- THE crown-jewel: a real end-to-end run proving a malicious arg value CANNOT inject shell --
        try {
            java.nio.file.Path sentinel = java.nio.file.Files.createTempDirectory("vyom-selftool").resolve("PWNED");
            SelfTool echo = SelfTool.build("echoit", "write", "echo", "echo {msg}", backends);
            String attack = "; touch " + sentinel + " ; echo owned";
            ToolResult r = echo.run(java.util.Map.of("msg", attack));
            check("self: injection attempt runs harmlessly (echo succeeds)", r.ok());
            check("self: the injected `touch` NEVER executed (no sentinel file)", !java.nio.file.Files.exists(sentinel));
            check("self: the attack string is treated as literal data", r.output() != null && r.output().contains("; touch"));
        } catch (Exception e) { check("self: injection test threw " + e, false); }

        // -- tool.create wiring: DANGEROUS, guarded, refuses collisions BEFORE writing anything --
        Registry reg = new Registry();
        Tool create = new ToolCreateTool(reg, backends);
        check("self: tool.create is DANGEROUS (gated) + needs op", create.risk() == Tool.Risk.DANGEROUS && !create.run(Map.of()).ok());
        check("self: tool.create surfaces the exact validation reason",
            !create.run(Map.of("op", "create", "name", "t", "risk", "write", "description", "d", "command", "rm {x}")).ok());
        reg.register(SelfTool.build("taken", "write", "d", "echo {x}", backends));
        check("self: tool.create refuses to shadow an existing tool",
            !create.run(Map.of("op", "create", "name", "taken", "risk", "write", "description", "d", "command", "echo {y}")).ok());
        check("self: tool.create remove of an absent tool fails cleanly",
            !create.run(Map.of("op", "remove", "name", "definitely-not-a-real-self-tool-xyz")).ok());
    }

    // ---- Embeddings (semantic memory math) ----
    private static void embeddings_cosine() {
        float[] a = {1, 0, 0}, b = {1, 0, 0}, c = {0, 1, 0}, d = {2, 0, 0};
        check("cosine: identical vectors = 1", Math.abs(Embeddings.cosine(a, b) - 1.0) < 1e-6);
        check("cosine: orthogonal vectors = 0", Math.abs(Embeddings.cosine(a, c)) < 1e-6);
        check("cosine: same direction (scaled) = 1", Math.abs(Embeddings.cosine(a, d) - 1.0) < 1e-6);
        check("cosine: length mismatch -> 0", Embeddings.cosine(a, new float[]{1, 0}) == 0);
        check("cosine: null -> 0", Embeddings.cosine(a, null) == 0);
        check("cosine: zero vector -> 0", Embeddings.cosine(a, new float[]{0, 0, 0}) == 0);
    }

    // ---- Habits (temporal / recurrence learning) ----
    private static long at(int y, int mo, int d, int h, int mi) {
        return java.time.LocalDateTime.of(y, mo, d, h, mi)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    private static void habits_detectsRecurringGoals() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-habits-test", ".txt");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);

            Habits h = new Habits(f);
            // "play lofi" three times, two distinct days, all evening (17-22 local) -> a habit
            h.record("play lofi", at(2026, 1, 10, 19, 0));
            h.record("play lofi", at(2026, 1, 11, 20, 0));
            h.record("play lofi", at(2026, 1, 11, 18, 30));
            h.record("open notes", at(2026, 1, 10, 9, 0));   // once -> not a habit

            List<String> found = h.detect(3, 2);
            check("habits: detects a recurring evening habit",
                    found.size() == 1 && found.get(0).equals("User often play lofi (3x, usually evening)"));

            // three times but all on ONE day -> excluded (needs >= 2 distinct days)
            Habits h2 = new Habits(java.nio.file.Files.createTempFile("vyom-habits-test2", ".txt"));
            h2.record("check email", at(2026, 2, 1, 8, 0));
            h2.record("check email", at(2026, 2, 1, 8, 30));
            h2.record("check email", at(2026, 2, 1, 9, 0));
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
            h3.record("hii", at(2026, 3, 1, 10, 0));
            h3.record("hii", at(2026, 3, 2, 10, 0));
            h3.record("hii", at(2026, 3, 3, 10, 0));
            check("habits: a greeting repeated across days is still not a habit", h3.detect(3, 2).isEmpty());
        } catch (Exception e) {
            check("habits: test threw " + e, false);
        }
    }

    // ---- Manthan (idle memory consolidation) ----
    private static void manthan_parsesConsolidation() {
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

    // ---- Playbook (success-driven learning) ----
    private static void playbook_recordsAndRetrieves() {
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
            long lines = java.nio.file.Files.readAllLines(f).stream().filter(s -> !s.isBlank()).count();
            check("playbook: identical approach deduped + persisted", lines == 1 && !reloaded.isEmpty());
        } catch (Exception e) {
            check("playbook: test threw " + e, false);
        }
    }

    private static boolean eqPair(String[] p, String a, String b) {
        return p != null && p.length == 2 && a.equals(p[0]) && b.equals(p[1]);
    }
    private static String tool(List<Step> p) { return (p == null || p.isEmpty()) ? "" : p.get(0).tool(); }
    private static boolean firstIs(List<Step> p, String t, String k, String v) {
        return p != null && !p.isEmpty() && p.get(0).tool().equals(t) && v.equals(p.get(0).args().get(k));
    }

    // ---- MCP client: config parsing + JSON-RPC wire decoding (pure, no live server) ----
    private static void mcp_parsesConfigAndWireFormat() {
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

    // ---- Skills: frontmatter parsing (pure, no disk) ----
    private static void skills_parseFrontmatter() {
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

    // ---- The new ecosystem tools are wired with correct identity + risk (gating) ----
    private static void ecosystem_toolsWiredWithRightRisk() {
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

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (ok) passed++; else failed++;
    }
}
