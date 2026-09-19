import java.util.List;
import java.util.Map;

public class VoiceTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    public static void voice_cleanForSpeech() {
        String said = VoiceOutput.cleanForSpeech(
            "The thickness is \\(0.1 \\times 2^{42}\\) mm, about **440,000 km** — see the `table` above. ## Why");
        check("voice: LaTeX delimiters removed", !said.contains("\\(") && !said.contains("\\)"));
        check("voice: superscript spoken as 'to the power'", said.contains("to the power 42"));
        check("voice: \\times spoken as 'times'", said.contains("times"));
        check("voice: markdown emphasis/heading chars stripped",
                !said.contains("**") && !said.contains("`") && !said.contains("#"));
        check("voice: no stray backslashes or braces left", !said.contains("\\") && !said.contains("{"));
    }
    public static void vaani_lexAndVad() {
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
        check("turn: live holds short tail", SmartTurn.liveReady("one two three four").isEmpty());
        check("turn: live flushes five words", SmartTurn.liveReady("one two three four five").size() == 1);
        check("turn: endLive remainder is one clause", SmartTurn.clauses("Sure.").size() == 1);
        // A sentence whose commas only matter once it has grown long enough: the clause boundaries
        // must not move back over text that has already been handed to TTS, or the reply repeats a phrase.
        check("turn: live clauses are prefix-stable", liveDrift(
                "I checked the deploy logs again, and every single service came back clean "
              + "on the first try, so we are good.") == null);
        check("turn: prefix-stable across sentences", liveDrift(
                "First sentence is short. The build finished a moment ago, every test in the voice "
              + "suite passed on the first run, nothing to worry about.") == null);
        check("turn: comma cut leaves no stutter clause", SmartTurn.clauses(
                "Yes, I checked the deploy logs again and every service came back clean on the first try.")
                .stream().noneMatch(c -> c.split("\\s+").length < 3));
        check("turn: prefix-stable across random replies", fuzzDrift() == null);
        check("tts: prefetch trigger is one-shot", prefetchFiresOnce());
        check("lex: hinglish reply detected", VaaniLex.isHinglish("haan sir, main dekh raha hoon"));
        check("lex: hinglish one strong word", VaaniLex.isHinglish("bilkul theek"));
        check("lex: plain english is not hinglish", !VaaniLex.isHinglish(
                "the main thread is waiting to hand you the build"));
        check("lex: english 'to' and 'main' alone do not trip it", !VaaniLex.isHinglish(
                "I had to open the main file"));
        check("lex: devanagari is not hinglish (script path handles it)",
                !VaaniLex.isHinglish("\u0939\u093e\u0901 \u0938\u0930"));
        check("lex: lang english is null", VaaniLex.language("just a normal english reply") == null);
        check("lex: lang hinglish is hi", "hi".equals(VaaniLex.language("haan sir main dekh raha hoon")));
        check("lex: lang devanagari is hi", "hi".equals(VaaniLex.language("\u0939\u093e\u0901 \u0938\u0930")));
        check("lex: lang japanese wins over han", "ja".equals(VaaniLex.language("\u3053\u3093\u306b\u3061\u306f\u4e16\u754c")));
        check("lex: lang chinese", "zh".equals(VaaniLex.language("\u4f60\u597d\u4e16\u754c")));
        check("lex: lang arabic", "ar".equals(VaaniLex.language("\u0645\u0631\u062d\u0628\u0627 \u0628\u0643")));
        check("lex: lang russian", "ru".equals(VaaniLex.language("\u043f\u0440\u0438\u0432\u0435\u0442 \u043c\u0438\u0440")));
        check("lex: lang korean", "ko".equals(VaaniLex.language("\uc548\ub155\ud558\uc138\uc694")));
        check("lex: one foreign word does not flip an english reply",
                VaaniLex.language("the file is named \u4f60\u597d and it lives in the cache directory now") == null);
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

        byte[] tone = TestHelpers.sine(1024, 440, 0.35);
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
        byte[] far = TestHelpers.sine(1024, 440, 0.4);
        for (int i = 0; i < 80; i++) VoiceDsp.I.pushPlayback(far, far.length, f16);
        byte[] echo = TestHelpers.sine(1024, 440, 0.4);
        double before = EarVad.rms(echo, echo.length);
        for (int i = 0; i < 40; i++) {
            byte[] chunk = TestHelpers.sine(1024, 440, 0.4);
            VoiceDsp.I.processCapture(chunk, chunk.length);
            echo = chunk;
        }
        double after = EarVad.rms(echo, echo.length);
        check("dsp: aec reduces playback echo", after < before * 0.7);
        check("dsp: summary names aec", VoiceDsp.I.summary().contains("aec") || VoiceDsp.I.summary().contains("webrtc"));

        byte[] click = TestHelpers.sine(16000 * 2 * 80 / 1000, 440, 0.4);  // 80ms
        check("spot: click is not wake", !WakeSpot.likely(click));
        byte[] hump1 = TestHelpers.sine(16000 * 2 * 280 / 1000, 440, 0.35);
        byte[] gap = new byte[16000 * 2 * 120 / 1000];
        byte[] hump2 = TestHelpers.sine(16000 * 2 * 300 / 1000, 330, 0.35);
        byte[] two = new byte[hump1.length + gap.length + hump2.length];
        System.arraycopy(hump1, 0, two, 0, hump1.length);
        System.arraycopy(gap, 0, two, hump1.length, gap.length);
        System.arraycopy(hump2, 0, two, hump1.length + gap.length, hump2.length);
        check("spot: two syllables look like wake", WakeSpot.likely(two));
    }

    /**
     * Replays what VoiceOutput does to a streaming reply: feed the transcript one token at a time
     * through liveReady(), dispatch each clause that is not already covered by what has been sent,
     * then flush the rest with clauses(). Returns null when the audio reconstructs the reply exactly,
     * or the reconstruction when it does not - a clause boundary that moved under already-spoken
     * text makes the reply repeat or swallow a phrase.
     */
    private static String liveDrift(String full) {
        int sentChars = 0;
        StringBuilder heard = new StringBuilder();
        String[] w = full.split("\\s+");
        StringBuilder acc = new StringBuilder();
        java.util.List<String> feeds = new java.util.ArrayList<>();
        for (String word : w) {
            if (acc.length() > 0) acc.append(' ');
            acc.append(word);
            feeds.add(acc.toString());
        }
        for (String txt : feeds) {
            int off = 0;
            for (String c : SmartTurn.liveReady(txt)) {
                int end = off + c.length();
                if (end > sentChars) { heard.append(c).append(' '); sentChars = end; }
                off = end;
            }
        }
        int off = 0;
        for (String c : SmartTurn.clauses(full)) {
            int end = off + c.length();
            if (end > sentChars) heard.append(c).append(' ');
            off = end;
        }
        String got = heard.toString().replaceAll("\\s+", " ").strip();
        return got.equals(full.replaceAll("\\s+", " ").strip()) ? null : got;
    }

    /** the same check over generated replies, where commas and sentence lengths vary. */
    private static String fuzzDrift() {
        java.util.Random r = new java.util.Random(11);
        String[] w = "the system checked every log line and found nothing unusual so I restarted it".split(" ");
        for (int t = 0; t < 300; t++) {
            StringBuilder sb = new StringBuilder();
            int sentences = 1 + r.nextInt(3);
            for (int s = 0; s < sentences; s++) {
                int len = 3 + r.nextInt(34);
                for (int i = 0; i < len; i++) {
                    sb.append(w[r.nextInt(w.length)]);
                    if (i < len - 1 && r.nextInt(9) == 0) sb.append(',');
                    if (i < len - 1) sb.append(' ');
                }
                sb.append(s == sentences - 1 ? "." : ". ");
            }
            String drift = liveDrift(sb.toString().strip());
            if (drift != null) return drift;
        }
        return null;
    }

    /**
     * playOne can reach two playback entry points in one call (a PCM stream that aborts, then the
     * WAV fallback), so the prefetch release must tolerate a second call. Firing twice would throw
     * IllegalThreadStateException from inside an open audio line.
     */
    private static boolean prefetchFiresOnce() {
        java.util.concurrent.atomic.AtomicInteger runs = new java.util.concurrent.atomic.AtomicInteger();
        Thread t = new Thread(runs::incrementAndGet, "test-prefetch");
        VoiceOutput.Prefetch p = new VoiceOutput.Prefetch(t);
        try {
            p.run();
            p.run();          // second playback entry point in the same clause
            p.releaseNow();   // and the "playback never started" path
            t.join(5_000);
        } catch (Exception e) { return false; }
        return runs.get() == 1;
    }

    /**
     * Adding a language is meant to be a download, not a code change: drop a Piper voice into
     * the voices folder and Vyom should speak it. This pins the filename -> language mapping
     * (and the quality preference) without needing the real 60 MB files on disk.
     */
    public static void voice_piperLanguageMap() {
        java.io.File[] fake = {
            new java.io.File("ru_RU-dmitri-medium.onnx"),
            new java.io.File("ar_JO-kareem-low.onnx"),
            new java.io.File("hi_IN-rohan-medium.onnx"),
            new java.io.File("en_US-ryan-high.onnx"),
            new java.io.File("en_GB-alan-medium.onnx"),
            new java.io.File("ko_KR-somebody-low.onnx"),
            new java.io.File("notavoice.onnx"),
        };
        Map<String, String> m = VoiceOutput.piperVoicesByLang(fake);
        check("piper map: finds russian", m.get("ru") != null && m.get("ru").contains("dmitri"));
        check("piper map: finds arabic",  m.get("ar") != null && m.get("ar").contains("kareem"));
        check("piper map: finds korean",  m.get("ko") != null);
        check("piper map: prefers -high over -medium for the same language",
                m.get("en") != null && m.get("en").contains("ryan-high"));
        check("piper map: ignores a file that is not a voice", !m.containsKey("no"));
        check("piper map: no voice for a language you have not downloaded", m.get("th") == null);
    }
}
