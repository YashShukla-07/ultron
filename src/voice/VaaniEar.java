import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleConsumer;

/**
 * VaaniEar - the full local listen path (LiveKit/Pipecat-style turn-taking, in Java).
 *
 * Capture, spectral VAD, wake, barge-in, and echo rejection live here. Transcription
 * is delegated to Vaani (Groq / ear daemon / whisper.cpp). Mic stays open while Vyom
 * speaks so "stop" can cut TTS off; echo of our own voice is dropped via VaaniLex.
 */
public class VaaniEar implements Wake {

    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
    private static final int MIN_MS = 180, MAX_MS = 7000, ARM_TIMEOUT_MS = 12000, PRE_FRAMES = 8, SESSION_MS = 15000;

    private final SpeechToText stt;
    private final Vaani vaani;
    private Wake.Listener listener;
    private DoubleConsumer level;
    private volatile boolean running = false, paused = false, speaking = false;
    private volatile long cooldownUntil = 0;
    private volatile boolean armed = false, busy = false, tap = false;
    private volatile int busyDepth = 0;
    private volatile long armedAt = 0, sessionUntil = 0;
    private Thread capThread, workThread;
    private final BlockingQueue<Utterance> queue = new ArrayBlockingQueue<>(4);
    private byte[] holdPcm;
    private String holdText = "";
    private long holdAt = 0;
    private String streamText = "", streamStable = "";
    private int streamHits = 0;
    private int misses;
    private boolean flushed;

    private record Utterance(byte[] pcm, boolean bargeIn, boolean partial) {}

    public VaaniEar(SpeechToText stt, Vaani vaani) {
        this.stt = stt;
        this.vaani = vaani;
    }

    public void setLevelListener(DoubleConsumer l) { this.level = l; }
    public void setListener(Wake.Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }
    public void setPaused(boolean p) { this.paused = p; }
    public boolean isPaused() { return paused; }
    public void setSpeaking(boolean s) {
        this.speaking = s;
        if (!s) {
            cooldownUntil = System.currentTimeMillis() + 280;
            if (vaani != null) vaani.duck(false);
        }
    }
    public void setSpokenText(String text) { if (vaani != null) vaani.setSpoken(text); }
    public void arm() { armed = true; armedAt = System.currentTimeMillis(); flushed = false; misses = 0; touchSession(); }
    public void tapArm() { tap = true; arm(); }
    public void tapDisarm() { tap = false; disarm(); }
    public boolean isTap() { return tap; }
    public void disarm() { armed = false; tap = false; }
    public void follow() {
        armed = false;
        tap = false;
        flushed = false;
        misses = 0;
        touchSession();
    }
    public void cooldown(long ms) { cooldownUntil = System.currentTimeMillis() + ms; queue.clear(); }
    public void setBusy(boolean b) {
        if (b) {
            busyDepth++;
            busy = true;
            armed = true;
            armedAt = System.currentTimeMillis();
            flushed = false;
            touchSession();
        } else {
            if (busyDepth > 0) busyDepth--;
            busy = busyDepth > 0;
        }
    }
    private boolean sessionHot() {
        return busy || armed || tap || System.currentTimeMillis() < sessionUntil;
    }
    private void touchSession() { sessionUntil = System.currentTimeMillis() + SESSION_MS; }

    public void start() {
        if (running || stt == null || !stt.available()) return;
        running = true;
        capThread = new Thread(this::captureLoop, "vaani-ear-capture"); capThread.setDaemon(true); capThread.start();
        workThread = new Thread(this::workLoop, "vaani-ear-worker"); workThread.setDaemon(true); workThread.start();
    }

    public void stop() {
        running = false;
        queue.clear();
        if (capThread != null) { capThread.interrupt(); capThread = null; }
        if (workThread != null) { workThread.interrupt(); workThread = null; }
    }

    private void captureLoop() {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        if (!AudioSystem.isLineSupported(info)) { running = false; return; }
        TargetDataLine line = null;
        long nextReacquireLog = 0;
        EarVad vad = new EarVad();
        try {
            byte[] buf = new byte[1024];
            ByteArrayOutputStream seg = new ByteArrayOutputStream();
            ArrayDeque<byte[]> pre = new ArrayDeque<>();
            int segMs = 0, lastPartialMs = 0;
            double smooth = 0;

            while (running && !Thread.currentThread().isInterrupted()) {
                if (paused) {
                    if (line != null) { try { line.stop(); line.close(); } catch (Exception ignored) {} line = null; }
                    seg.reset(); pre.clear(); vad.reset(); segMs = 0;
                    fireLevel(0);
                    try { Thread.sleep(80); } catch (InterruptedException e) { return; }
                    continue;
                }
                if (line == null) {
                    try {
                        line = (TargetDataLine) AudioSystem.getLine(info);
                        line.open(FORMAT, 2048);   // ~64 ms capture buffer
                        line.start();
                    } catch (Exception e) {
                        line = null;
                        long now = System.currentTimeMillis();
                        if (now >= nextReacquireLog) {
                            System.err.println("vaani-ear: mic reacquire failed, retrying - " + e.getMessage());
                            nextReacquireLog = now + 5000;
                        }
                        try { Thread.sleep(300); } catch (InterruptedException ie) { return; }
                        continue;
                    }
                }
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                AudioFormat got = line.getFormat();
                byte[] frame = buf;
                int nbytes = n;
                if (Math.abs(got.getSampleRate() - 16000f) > 1 || got.getChannels() != 1) {
                    float[] m = VoiceDsp.to16kMono(buf, n, got);
                    if (m == null || m.length == 0) continue;
                    nbytes = m.length * 2;
                    frame = new byte[nbytes];
                    for (int i = 0; i < m.length; i++) {
                        int v = (int) Math.round(Math.max(-1, Math.min(1, m[i])) * 32767);
                        frame[i * 2] = (byte) (v & 0xFF);
                        frame[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
                    }
                }
                VoiceDsp.I.processCapture(frame, nbytes);
                int chunkMs = nbytes / 32;
                double rms = EarVad.rms(frame, nbytes);
                smooth += (Math.min(1.0, rms * 3.5) - smooth) * 0.3;
                fireLevel(smooth);

                vad.configure(speaking, System.currentTimeMillis() < cooldownUntil);
                EarVad.Mark mark = vad.feed(frame, nbytes);
                if (speaking) {
                    boolean voiced = mark == EarVad.Mark.START || mark == EarVad.Mark.SPEECH;
                    if (vaani != null) vaani.duck(voiced);
                    if (mark == EarVad.Mark.START && vaani != null) vaani.parkSpeak();
                }
                if (mark == EarVad.Mark.SILENCE) {
                    pre.addLast(Arrays.copyOf(frame, nbytes));
                    while (pre.size() > PRE_FRAMES) pre.removeFirst();
                    continue;
                }
                if (mark == EarVad.Mark.START) {
                    if (vaani != null) vaani.markVad();
                    seg.reset(); segMs = 0; lastPartialMs = 0;
                    streamText = ""; streamStable = ""; streamHits = 0; flushed = false;
                    if (vaani != null) vaani.resetPcm();
                    for (byte[] c : pre) { seg.write(c, 0, c.length); segMs += c.length / 32; }
                    seg.write(frame, 0, nbytes); segMs += chunkMs;
                    continue;
                }
                if (mark == EarVad.Mark.SPEECH) {
                    seg.write(frame, 0, nbytes); segMs += chunkMs;
                    if (segMs >= MAX_MS) {
                        enqueue(seg.toByteArray(), speaking, false);
                        seg.reset(); vad.reset(); segMs = 0; lastPartialMs = 0; pre.clear();
                    } else if (segMs - lastPartialMs >= (speaking ? 280 : (armed || sessionHot() ? 400 : 800))) {
                        lastPartialMs = segMs;
                        enqueue(seg.toByteArray(), speaking, true);
                    }
                    continue;
                }
                // END
                seg.write(frame, 0, nbytes);
                if (segMs >= MIN_MS) enqueue(seg.toByteArray(), speaking, false);
                seg.reset(); segMs = 0; lastPartialMs = 0; pre.clear();
            }
        } catch (Exception ignored) {
        } finally {
            fireLevel(0);
            if (line != null) { try { line.stop(); line.close(); } catch (Exception ignored) {} }
        }
    }

    private void workLoop() {
        while (running && !Thread.currentThread().isInterrupted()) {
            Utterance u;
            try { u = queue.poll(200, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (u == null) {
                if (armed && System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) armed = false;
                continue;
            }
            if (paused) continue;
            if (vaani != null && !u.partial) vaani.setPhase(Vaani.Phase.PROCESS);
            handle(u.pcm, u.bargeIn, u.partial);
        }
    }

    private void handle(byte[] pcm, boolean bargeIn, boolean partial) {
        if (pcm.length < 16000 * 2 * MIN_MS / 1000) return;
        Karna.heard(Karna.readPcm(pcm));   // hear HOW it was said (prosody -> tone), so Manas can feel it, not just read words
        if (!bargeIn && System.currentTimeMillis() < cooldownUntil) return;
        if (!armed && !bargeIn && !sessionHot() && !WakeSpot.likely(pcm)) return;
        Path wav;
        try { wav = Files.createTempFile("vaani-ear", ".wav"); writeWav(pcm, wav); }
        catch (Exception e) { return; }
        try {
            if (bargeIn) {
                Vaani va = vaani;
                if (va != null) va.parkSpeak();
                String fast = wakeText(wav);
                if (va != null) va.markStt();
                if (fast.isEmpty()) { if (va != null) va.resumeSpeak(); return; }
                VaaniLex.Barge kind = VaaniLex.classifyBarge(fast, va != null ? va.spoken() : "");
                if (kind == VaaniLex.Barge.IGNORE || kind == VaaniLex.Barge.DUCK) {
                    if (va != null) va.resumeSpeak();
                    return;
                }
                holdPcm = null; holdText = ""; streamText = "";
                if (va != null) va.setPhase(Vaani.Phase.FLUSH);
                if (listener != null) listener.onInterrupt();
                if (kind == VaaniLex.Barge.SPEECH && listener != null) {
                    int idx = VaaniLex.wakeIndex(fast);
                    String cmd = idx >= 0 ? VaaniLex.stripWake(fast.substring(idx)) : fast;
                    if (!cmd.isBlank() && !VaaniLex.isInterrupt(cmd)) {
                        touchSession();
                        listener.onOverlap(cmd);
                    }
                }
                return;
            }
            if (flushed) return;
            String fast;
            SttHit streamed = (vaani != null && vaani.earPresent()) ? vaani.hearPcm(pcm) : SttHit.NONE;
            if (!streamed.blank()) {
                fast = streamed.text.toLowerCase().strip();
                if (vaani != null) vaani.markStt();
            } else {
                fast = wakeText(wav);
                if (vaani != null) vaani.markStt();
            }
            if (fast.isEmpty() && streamText.isBlank()) {
                if (!partial && armed && !busy) miss();
                return;
            }
            if (!fast.isEmpty() && vaani != null && vaani.isEcho(fast)) return;
            streamText = VaaniLex.mergeStream(streamText, fast);

            if (partial) {
                if (VaaniLex.classifyBarge(streamText, vaani != null ? vaani.spoken() : "") == VaaniLex.Barge.STOP
                        && listener != null) {
                    if (vaani != null) vaani.setPhase(Vaani.Phase.FLUSH);
                    flushed = true;
                    listener.onInterrupt();
                    return;
                }
                int widx = VaaniLex.wakeIndex(streamText);
                if (widx >= 0 && VaaniLex.stripWake(streamText.substring(widx)).isEmpty()) {
                    armed = true; armedAt = System.currentTimeMillis(); touchSession();
                    streamStable = ""; streamHits = 0;
                    return;
                }
                String same = streamText.toLowerCase();
                if (same.equals(streamStable)) streamHits++;
                else { streamStable = same; streamHits = 1; }
                if ((armed || widx >= 0 || sessionHot()) && streamHits >= 2) {
                    SmartTurn.Decision d = vaani != null
                            ? vaani.earTurn(streamText, 400)
                            : SmartTurn.decide(streamText, 400);
                    if (d == SmartTurn.Decision.END) finishTurn(wav, true);
                }
                return;
            }

            long now = System.currentTimeMillis();
            if (holdPcm != null && now - holdAt < 900) {
                byte[] merged = new byte[holdPcm.length + pcm.length];
                System.arraycopy(holdPcm, 0, merged, 0, holdPcm.length);
                System.arraycopy(pcm, 0, merged, holdPcm.length, pcm.length);
                pcm = merged;
                try { writeWav(pcm, wav); } catch (Exception e) { return; }
                streamText = VaaniLex.mergeStream(holdText, streamText);
                holdPcm = null; holdText = "";
            } else {
                holdPcm = null; holdText = "";
            }

            SmartTurn.Decision turn = vaani != null ? vaani.earTurn(streamText, 380) : SmartTurn.decide(streamText, 380);
            if (turn == SmartTurn.Decision.WAIT) {
                holdPcm = pcm; holdText = streamText; holdAt = now;
                return;
            }
            finishTurn(wav, false);
        } catch (Exception ignored) {
        } finally {
            try { Files.deleteIfExists(wav); } catch (Exception ignored) {}
        }
    }

    private void finishTurn(Path wav, boolean fromStream) {
        String text = streamText;
        int idx = VaaniLex.wakeIndex(text);
        if (idx >= 0) {
            String cmd = VaaniLex.stripWake(text.substring(idx));
            if (cmd.isEmpty()) {
                boolean fresh = !armed;
                armed = true; armedAt = System.currentTimeMillis(); misses = 0; touchSession();
                if (fresh && listener != null) listener.onArmed();
                streamText = ""; streamHits = 0;
                return;
            }
            if (VaaniLex.isInterrupt(text)) {
                if (listener != null) listener.onInterrupt();
                flushed = true;
                return;
            }
            armed = false;
            tap = false;
            flushed = true;
            String out = cmd;
            if (!fromStream || weak(cmd)) {
                String acc = commandText(wav);
                int ai = VaaniLex.wakeIndex(acc);
                String stripped = (ai >= 0) ? VaaniLex.stripWake(acc.substring(ai)) : acc;
                out = VaaniLex.preferTranscript(cmd, stripped);
            }
            if (VaaniLex.isInterrupt(out) && listener != null) { listener.onInterrupt(); return; }
            if (out.isBlank()) { miss(); return; }
            misses = 0;
            if (listener != null) listener.onCommand(out);
            streamText = "";
            touchSession();
            return;
        }
        if (armed || sessionHot()) {
            boolean addressed = armed || busy || tap;
            boolean wasTap = tap;
            armed = false;
            flushed = true;
            String acc = text;
            SttHit scored = SttHit.NONE;
            if (!fromStream || weak(text)) {
                if (vaani != null) scored = vaani.hearScored(wav);
                String groq = scored.blank() ? commandText(wav) : scored.text;
                acc = VaaniLex.preferTranscript(text, groq);
            }
            if (vaani != null && vaani.isEcho(acc)) { flushed = false; tap = wasTap; return; }
            if (VaaniLex.isInterrupt(acc) && listener != null) { listener.onInterrupt(); tap = false; return; }
            if (acc.isBlank()) { miss(); tap = wasTap; return; }
            if (VaaniLex.isNoiseBurst(acc)) { flushed = false; tap = wasTap; touchSession(); return; }
            if (!VaaniLex.sessionFollowup(acc, addressed)) { flushed = false; tap = wasTap; return; }
            if (scored.shaky() && acc.strip().split("\\s+").length < 2) { miss(); tap = wasTap; return; }
            tap = false;
            misses = 0;
            if (listener != null) listener.onCommand(acc);
            streamText = "";
            touchSession();
        }
    }

    private static boolean weak(String t) {
        if (t == null || t.isBlank()) return true;
        String[] w = t.strip().split("\\s+");
        return w.length < 2 || t.strip().length() < 8;
    }

    private void enqueue(byte[] pcm, boolean barge, boolean partial) {
        if (partial && !barge) queue.removeIf(u -> u.partial && !u.bargeIn);
        Utterance u = new Utterance(pcm, barge, partial);
        if (queue.offer(u)) return;
        if (partial && !barge) return;
        queue.poll();
        queue.offer(u);
    }

    private void miss() {
        misses++;
        armed = true;
        flushed = false;
        streamText = "";
        if (misses >= 2 && listener != null) {
            listener.onUnclear();
            misses = 0;
        }
    }

    private String wakeText(Path wav) {
        return (vaani != null) ? vaani.hearWake(wav) : stt.transcribe(wav, "Vyom", true).toLowerCase().strip();
    }

    private String commandText(Path wav) {
        String t = (vaani != null) ? vaani.hear(wav) : stt.transcribeCommand(wav);
        return t == null ? "" : t.toLowerCase().strip();
    }

    private void fireLevel(double v) {
        DoubleConsumer l = level;
        if (l != null) l.accept(v);
    }

    private static void writeWav(byte[] pcm, Path out) throws Exception {
        long frames = pcm.length / FORMAT.getFrameSize();
        try (AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(pcm), FORMAT, frames)) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, out.toFile());
        }
    }
}
