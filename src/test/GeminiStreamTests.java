import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A4 — GEMINI STREAMING (docs/latency-baseline.md §A1.1 hotspot #3). Verify-first contract:
 *   1. a Gemini model streams through its native SSE endpoint ({@code :streamGenerateContent?alt=sse}): the
 *      chunks are parsed and fed to onPartial as accumulated text, and the final text is byte-identical to the
 *      whole-answer ({@code :generateContent}) call on the same content;
 *   2. the first partial reaches the sink while the stream is still OPEN (first-visible = first token, not whole);
 *   3. Gemini participates in the streaming race and can CLAIM the onPartial sink; the returned answer is the
 *      claimant's full text, and no other racer's tokens interleave;
 *   4. reversible: VYOM_GEMINI_STREAM=0 restores the whole-answer path exactly;
 *   5. the live identity guard (Atma.honestStream) never lets a human-claim reach the sink on a SELF turn, releases
 *      a benign identity answer in full, and is the very same sink on every other turn.
 * All off-network: {@link CloudModel#transportForTest} serves the bodies (Kavach admits only real provider hosts).
 * No no-arg lambdas here (TestRunner would invoke their synthetic statics) — anonymous classes instead.
 */
public class GeminiStreamTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    // One Gemini answer, served two ways: as SSE chunks (stream) and as one GenerateContentResponse (whole).
    private static final String[] CHUNKS = { "Rayleigh scattering: ", "shorter (blue) wavelengths scatter ", "more — \"so\" the sky looks blue.\n" };

    private static String chunkJson(String text) {
        return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":" + com.google.gson.JsonParser.parseString(
                new com.google.gson.Gson().toJson(text)) + "}],\"role\":\"model\"},\"index\":0}],\"modelVersion\":\"g\"}";
    }
    private static String sseBody(String[] chunks) {
        StringBuilder b = new StringBuilder();
        for (String c : chunks) b.append("data: ").append(chunkJson(c)).append("\r\n\r\n");
        // a trailing usage-only chunk (no text) + a stray comment line, both of which must be ignored
        b.append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"\"}],\"role\":\"model\"},\"finishReason\":\"STOP\"}],"
               + "\"usageMetadata\":{\"promptTokenCount\":9}}\r\n\r\n");
        b.append(": keep-alive\r\n\r\n");
        return b.toString();
    }
    private static String wholeBody(String[] chunks) {
        StringBuilder all = new StringBuilder();
        for (String c : chunks) all.append(c);
        return chunkJson(all.toString());
    }
    private static String joined(String[] chunks) { StringBuilder b = new StringBuilder(); for (String c : chunks) b.append(c); return b.toString(); }
    private static InputStream bytes(String s) { return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }

    /** a URL-routing fake transport: stream URL -> the SSE body, whole URL -> the whole body; records the URLs. */
    private static Function<String, InputStream> geminiFake(final String sse, final String whole, final List<String> urls) {
        return new Function<String, InputStream>() {
            public InputStream apply(String url) {
                synchronized (urls) { urls.add(url); }
                return url.contains(":streamGenerateContent") ? bytes(sse) : bytes(whole);
            }
        };
    }

    /** an InputStream fed line-by-line from a queue — lets a test hold the stream OPEN between chunks. */
    static final class QueueStream extends InputStream {
        private final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<>();
        private byte[] cur = new byte[0]; private int pos = 0; private boolean eof;
        void push(String s) { q.add(s.getBytes(StandardCharsets.UTF_8)); }
        void end() { q.add(new byte[0]); }
        @Override public int read() throws java.io.IOException {
            while (pos >= cur.length) {
                if (eof) return -1;
                try { cur = q.take(); pos = 0; } catch (InterruptedException e) { throw new java.io.IOException(e); }
                if (cur.length == 0) { eof = true; return -1; }
            }
            return cur[pos++] & 0xff;
        }
        /** like a socket: return what is available NOW (InputStream's default would block to fill the buffer). */
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
            if (len == 0) return 0;
            int first = read();
            if (first < 0) return -1;
            b[off] = (byte) first;
            int n = Math.min(len - 1, cur.length - pos);
            System.arraycopy(cur, pos, b, off + 1, n);
            pos += n;
            return n + 1;
        }
    }

    private static Consumer<String> collector(final List<String> out) {
        return new Consumer<String>() { public void accept(String s) { synchronized (out) { out.add(s); } } };
    }

    private static CloudModel gemini(String name) { System.setProperty("GEMINI_API_KEY", "test-key"); return CloudModel.geminiOf(name, "gemini-test"); }
    private static void clear() {
        System.clearProperty("GEMINI_API_KEY"); System.clearProperty("GROQ_API_KEY"); System.clearProperty("VYOM_GEMINI_STREAM");
        System.clearProperty("VYOM_STREAM_SELF_GUARD");
    }

    static void gemini_sse_parses_and_equals_whole_answer() {
        clear();
        try {
            CloudModel g = gemini("g");
            List<String> urls = new ArrayList<>();
            g.transportForTest = geminiFake(sseBody(CHUNKS), wholeBody(CHUNKS), urls);
            check("gemini: streams by default (supportsStream)", g.supportsStream());
            check("gemini: still NOT OpenAI-shaped (tool-calling stays OpenAI-only)", !g.supportsOpenAiStream());
            List<String> partials = new ArrayList<>();
            String streamed = g.askStream("why is the sky blue", collector(partials));
            String whole = g.ask("why is the sky blue");
            check("gemini: one partial per text chunk (usage-only / comment lines ignored): " + partials.size(), partials.size() == CHUNKS.length);
            boolean prefixes = true;
            for (int i = 1; i < partials.size(); i++) prefixes &= partials.get(i).startsWith(partials.get(i - 1));
            check("gemini: partials are ACCUMULATED text (each extends the last)", prefixes && !partials.isEmpty()
                    && partials.get(0).equals(CHUNKS[0]));
            check("gemini: streamed final == the chunks concatenated", streamed.equals(joined(CHUNKS)));
            check("gemini: streamed final is BYTE-IDENTICAL to the non-streamed answer", streamed.equals(whole) && !whole.isEmpty());
            check("gemini: last partial == final", !partials.isEmpty() && partials.get(partials.size() - 1).equals(streamed));
            check("gemini: stream hits the native SSE endpoint (alt=sse + key)",
                    urls.get(0).contains("/models/gemini-test:streamGenerateContent?alt=sse&key=test-key"));
            check("gemini: whole call still hits generateContent", urls.get(1).contains("/models/gemini-test:generateContent?key=test-key"));
        } finally { clear(); }
    }

    static void gemini_first_partial_arrives_while_stream_is_open() throws Exception {
        clear();
        try {
            final CloudModel g = gemini("g");
            final QueueStream qs = new QueueStream();
            g.transportForTest = new Function<String, InputStream>() { public InputStream apply(String u) { return qs; } };
            final CountDownLatch first = new CountDownLatch(1);
            final List<String> partials = new ArrayList<>();
            final String[] result = { null };
            Thread t = new Thread(new Runnable() { public void run() {
                result[0] = g.askStream("q", new Consumer<String>() { public void accept(String s) {
                    synchronized (partials) { partials.add(s); } first.countDown(); } });
            } });
            t.setDaemon(true);
            t.start();
            qs.push("data: " + chunkJson(CHUNKS[0]) + "\n\n");          // ONLY the first token is on the wire
            boolean early = first.await(5, TimeUnit.SECONDS);
            check("gemini: first partial is VISIBLE before the answer completes (stream still open)",
                    early && t.isAlive() && result[0] == null);
            qs.push("data: " + chunkJson(CHUNKS[1]) + "\n\n");
            qs.push("data: " + chunkJson(CHUNKS[2]) + "\n\n");
            qs.end();
            t.join(5000);
            check("gemini: the held-open stream still completes to the full answer", joined(CHUNKS).equals(result[0]));
        } finally { clear(); }
    }

    private static AiRouter router(List<CloudModel> clouds) throws Exception {
        Path tmp = Files.createTempFile("brain", ".txt");   // test seam: never touch the real brain.txt
        AiRouter r = new AiRouter(tmp);
        for (CloudModel c : clouds) r.addCloud(c);
        return r;
    }

    static void gemini_claims_the_streaming_race() throws Exception {
        clear();
        try {
            CloudModel g = gemini("gemini-test");
            System.setProperty("GROQ_API_KEY", "test-key");
            CloudModel q = CloudModel.groqOf("groq-test", "m");
            g.transportForTest = geminiFake(sseBody(CHUNKS), wholeBody(CHUNKS), new ArrayList<String>());
            final String slow = "data: {\"choices\":[{\"delta\":{\"content\":\"GROQ-SLOW\"}}]}\n\ndata: [DONE]\n\n";
            q.transportForTest = new Function<String, InputStream>() {     // groq's first token only after 1.5 s
                public InputStream apply(String u) {
                    try { Thread.sleep(1500); } catch (InterruptedException e) { return bytes(""); }
                    return bytes(slow);
                }
            };
            AiRouter r = router(List.of(g, q));
            List<String> partials = new ArrayList<>();
            String won = r.askCloudsRaceStream("why is the sky blue", List.of("gemini-test", "groq-test"), collector(partials));
            check("race: gemini's streamed answer is the returned answer", joined(CHUNKS).equals(won));
            check("race: gemini CLAIMED the sink (winner = gemini-test)", "gemini-test".equals(r.lastCloudWinner()));
            boolean onlyGemini = !partials.isEmpty();
            for (String p : partials) onlyGemini &= joined(CHUNKS).startsWith(p);
            check("race: the sink saw gemini's tokens only, streamed (" + partials.size() + " partials, no interleave)",
                    onlyGemini && partials.size() == CHUNKS.length);
        } finally { clear(); }
    }

    static void flag_off_restores_whole_answer_path() throws Exception {
        clear();
        System.setProperty("VYOM_GEMINI_STREAM", "0");
        try {
            CloudModel g = gemini("gemini-test");
            List<String> urls = new ArrayList<>();
            g.transportForTest = geminiFake(sseBody(CHUNKS), wholeBody(CHUNKS), urls);
            check("off: gemini does not stream", !g.supportsStream());
            check("off: askStream on gemini is a no-op \"\" (as before)", g.askStream("q", null).isEmpty() && urls.isEmpty());
            AiRouter r = router(List.of(g));
            List<String> partials = new ArrayList<>();
            String won = r.askCloudsRaceStream("q", List.of("gemini-test"), collector(partials));
            check("off: the race still answers with gemini's WHOLE answer via generateContent",
                    joined(CHUNKS).equals(won) && urls.size() == 1 && urls.get(0).contains(":generateContent?key="));
            check("off: the sink got it once, whole (the pre-A4 behaviour)",
                    partials.size() == 1 && partials.get(0).equals(joined(CHUNKS).strip()));
        } finally { clear(); }
    }

    private static List<String> feed(Consumer<String> live, String full, int step) {
        List<String> accs = new ArrayList<>();
        for (int i = step; i < full.length() + step; i += step) {
            String acc = full.substring(0, Math.min(i, full.length()));
            accs.add(acc);
            live.accept(acc);
        }
        return accs;
    }

    static void live_identity_guard_never_shows_a_human_claim() {
        clear();
        try {
            String q = "are you a real person?";
            List<String> shown = new ArrayList<>();
            Consumer<String> sink = collector(shown);
            Consumer<String> live = Atma.honestStream(q, sink);
            check("guard: a SELF turn gets a guarded sink", live != sink);
            String bad = "Haan, I'm here with you, I am a real person on your Mac, always ready to help.";
            feed(live, bad, 3);
            Atma.flushStream(live);
            boolean clean = true;
            for (String s : shown) clean &= !s.toLowerCase().contains("real person");
            check("guard: the human-claim NEVER reached the sink (" + shown.size() + " safe partials)", clean && !shown.isEmpty());
            boolean append = true;
            for (int i = 1; i < shown.size(); i++) append &= shown.get(i).startsWith(shown.get(i - 1));
            check("guard: what was shown is append-only (voice char-offsets stay valid)", append);
            check("guard: the FINAL text is still the honest line", Atma.HONEST_SELF.equals(Atma.honest(q, bad)));

            // a claim in the LAST, never-closed clause is caught at flush (not released)
            List<String> shown2 = new ArrayList<>();
            Consumer<String> live2 = Atma.honestStream(q, collector(shown2));
            String tail = "Haan sir, main yahin hoon. I am a real person";
            feed(live2, tail, 4);
            Atma.flushStream(live2);
            boolean clean2 = true;
            for (String s : shown2) clean2 &= !s.toLowerCase().contains("real person");
            check("guard: an open-clause claim at the very end is withheld at flush", clean2);

            // a BENIGN identity answer streams (clause by clause) and is released in full
            List<String> shown3 = new ArrayList<>();
            Consumer<String> live3 = Atma.honestStream(q, collector(shown3));
            String good = "No, I'm not a real person — I'm Vyom, a program Yash built. Genuinely here for you";
            feed(live3, good, 5);
            check("guard: a benign answer streams before completion (closed clauses shown live)",
                    shown3.size() >= 2 && shown3.get(0).length() < good.length());
            Atma.flushStream(live3);
            check("guard: flush releases the held-back last clause (shown == the full answer)",
                    !shown3.isEmpty() && shown3.get(shown3.size() - 1).equals(good));
        } finally { clear(); }
    }

    static void live_identity_guard_is_a_noop_elsewhere() {
        clear();
        try {
            List<String> shown = new ArrayList<>();
            Consumer<String> sink = collector(shown);
            // A non-identity turn now gets a pass-through claim filter (a human claim can slip into ANY answer); with no
            // claim it forwards every accumulated text BYTE-FOR-BYTE, token by token — parity of what is shown.
            Consumer<String> live = Atma.honestStream("why is the sky blue", sink);
            live.accept("Rayleigh"); live.accept("Rayleigh scattering"); live.accept("Rayleigh scattering, sir.");
            check("guard: a non-identity turn streams every token byte-for-byte (no claim → untouched)",
                    shown.equals(List.of("Rayleigh", "Rayleigh scattering", "Rayleigh scattering, sir.")));
            shown.clear();
            check("guard: a null sink stays null", Atma.honestStream("are you a real person?", null) == null);
            System.setProperty("VYOM_STREAM_SELF_GUARD", "0");
            check("guard off: even a SELF turn gets the raw sink (pre-A4)", Atma.honestStream("are you a real person?", sink) == sink);
            Atma.flushStream(sink);   // flushing an unguarded sink is a no-op
            check("guard: flush on an unguarded sink emits nothing", shown.isEmpty());
        } finally { clear(); }
    }
}
