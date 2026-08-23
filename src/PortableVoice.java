import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * PortableVoice - the cross-platform, self-owned voice input engine (a {@link Wake}).
 *
 * Java Sound captures the mic; whisper.cpp transcribes. Capture and transcription
 * run on separate threads so the mic is never blocked. Instead of acoustic echo
 * cancellation, the mic is simply MUTED while Vyom is speaking (setSpeaking) - no
 * DSP - so Vyom can't hear itself. No macOS frameworks are used, so this works the
 * same on any platform with Java Sound + whisper.cpp.
 *
 * "Hey Vyom, <command>" in one breath, a bare "Vyom" arms it for a follow-up, and
 * Java can arm() it between turns for continuous conversation.
 */
public class PortableVoice implements Wake {

    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
    private static final int END_SIL_MS = 420, MIN_MS = 200, MAX_MS = 7000, ARM_TIMEOUT_MS = 6000;
    private static final String WAKE_STRIP = "^(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom|vium|bium)[\\s,\\.!]*";

    private final SpeechToText stt;
    private Wake.Listener listener;
    private volatile boolean running = false, paused = false;
    private volatile boolean speaking = false;   // Vyom is talking -> mic muted (it finishes uninterrupted)
    private volatile long cooldownUntil = 0;     // brief skip after Vyom stops (reverb tail)
    private volatile boolean armed = false;
    private volatile long armedAt = 0;
    private Thread capThread, workThread;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(3);

    public PortableVoice(SpeechToText stt) { this.stt = stt; }
    public void setListener(Wake.Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }
    public void setPaused(boolean p) { this.paused = p; }
    public boolean isPaused() { return paused; }
    /** mute the mic entirely while Vyom speaks (no echo cancellation - it just doesn't listen). */
    public void setSpeaking(boolean s) { this.speaking = s; if (!s) cooldownUntil = System.currentTimeMillis() + 900; }
    public void arm() { armed = true; armedAt = System.currentTimeMillis(); }
    public void disarm() { armed = false; }
    public void cooldown(long ms) { cooldownUntil = System.currentTimeMillis() + ms; queue.clear(); }

    public void start() {
        if (running || stt == null || !stt.available()) return;
        running = true;
        capThread = new Thread(this::captureLoop, "vyom-portable-capture"); capThread.setDaemon(true); capThread.start();
        workThread = new Thread(this::workLoop, "vyom-portable-worker");   workThread.setDaemon(true); workThread.start();
    }

    public void stop() {
        running = false;
        queue.clear();
        if (capThread != null) { capThread.interrupt(); capThread = null; }
        if (workThread != null) { workThread.interrupt(); workThread = null; }
    }

    // ---- capture: read the mic continuously (RELEASED while paused, muted while Vyom speaks), cut on silence ----
    private void captureLoop() {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        if (!AudioSystem.isLineSupported(info)) { running = false; return; }
        TargetDataLine line = null;
        long nextReacquireLog = 0;
        try {
            byte[] buf = new byte[1024];
            ByteArrayOutputStream seg = new ByteArrayOutputStream();
            java.util.ArrayDeque<byte[]> pre = new java.util.ArrayDeque<>();
            boolean inSpeech = false;
            int segMs = 0, silMs = 0;
            double floor = 0.005;

            while (running && !Thread.currentThread().isInterrupted()) {
                if (paused) {   // paused: fully RELEASE the OS mic so macOS/AirPods return to high-quality (A2DP) audio
                    if (line != null) { try { line.stop(); line.close(); } catch (Exception ignored) {} line = null; }
                    seg.reset(); pre.clear(); inSpeech = false; segMs = 0; silMs = 0;
                    try { Thread.sleep(80); } catch (InterruptedException e) { return; }
                    continue;
                }
                if (line == null) {   // (re)acquire the mic when unpaused; recover gracefully if the OS won't grant it
                    try {
                        line = (TargetDataLine) AudioSystem.getLine(info);
                        line.open(FORMAT);
                        line.start();
                    } catch (Exception e) {
                        line = null;
                        long now = System.currentTimeMillis();
                        if (now >= nextReacquireLog) {   // rate-limited log; keep retrying, never die
                            System.err.println("portable-voice: mic reacquire failed, retrying - " + e.getMessage());
                            nextReacquireLog = now + 5000;
                        }
                        try { Thread.sleep(300); } catch (InterruptedException ie) { return; }
                        continue;
                    }
                }
                if (speaking) {   // Vyom talking: keep the line OPEN (so "stop" barge-in is heard) but discard
                    line.flush();
                    try { Thread.sleep(60); } catch (InterruptedException e) { return; }
                    seg.reset(); pre.clear(); inSpeech = false; segMs = 0; silMs = 0;
                    continue;
                }
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                int chunkMs = n / 32;
                double rms = rms(buf, n);
                double thresh = Math.max(0.006, floor * 2.2);

                if (rms > thresh) {
                    if (!inSpeech) {
                        inSpeech = true; seg.reset(); segMs = 0;
                        for (byte[] c : pre) { seg.write(c, 0, c.length); segMs += c.length / 32; }
                    }
                    seg.write(buf, 0, n); segMs += chunkMs; silMs = 0;
                    if (segMs >= MAX_MS) { queue.offer(seg.toByteArray()); inSpeech = false; seg.reset(); segMs = 0; silMs = 0; }
                } else {
                    floor += (rms - floor) * 0.05;
                    pre.addLast(java.util.Arrays.copyOf(buf, n));
                    while (pre.size() > 6) pre.removeFirst();
                    if (inSpeech) {
                        seg.write(buf, 0, n); segMs += chunkMs; silMs += chunkMs;
                        if (silMs >= END_SIL_MS) {
                            if (segMs >= MIN_MS) queue.offer(seg.toByteArray());
                            inSpeech = false; seg.reset(); segMs = 0; silMs = 0;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (line != null) { line.stop(); line.close(); }
        }
    }

    private void workLoop() {
        while (running && !Thread.currentThread().isInterrupted()) {
            byte[] pcm;
            try { pcm = queue.poll(200, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (pcm == null) {
                if (armed && System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) armed = false;
                continue;
            }
            if (paused || speaking) continue;
            handle(pcm);
        }
    }

    private void handle(byte[] pcm) {
        if (pcm.length < 16000 * 2 * MIN_MS / 1000) return;
        if (System.currentTimeMillis() < cooldownUntil) return;
        Path wav;
        try { wav = Files.createTempFile("vyom-portable", ".wav"); writeWav(pcm, wav); }
        catch (Exception e) { return; }
        try {
            String fast = stt.transcribe(wav, "Vyom", true).toLowerCase().strip();   // tiny model, light bias (detects the name, minimal false wakes)
            if (fast.isEmpty()) return;

            int idx = wakeIndex(fast);
            if (idx > 14) idx = -1;   // the wake word must START the utterance, not be buried in ambient speech
            if (idx >= 0) {
                String cmd = fast.substring(idx).replaceFirst(WAKE_STRIP, "").strip();
                if (cmd.isEmpty()) {
                    armed = true; armedAt = System.currentTimeMillis();
                    if (listener != null) listener.onArmed();
                } else {
                    armed = false;
                    String acc = stt.transcribeCommand(wav).toLowerCase().strip();   // online: Groq, else local
                    int ai = wakeIndex(acc);
                    String out = (ai >= 0) ? acc.substring(ai).replaceFirst(WAKE_STRIP, "").strip() : cmd;
                    if (listener != null && !out.isBlank()) listener.onCommand(out);
                }
            } else if (armed) {              // follow-up after "Vyom" - this utterance is the command
                armed = false;
                String acc = stt.transcribeCommand(wav).toLowerCase().strip();
                if (listener != null && !acc.isBlank()) listener.onCommand(acc);
            }
        } catch (Exception ignored) {
        } finally {
            try { Files.deleteIfExists(wav); } catch (Exception ignored) {}
        }
    }

    private static int wakeIndex(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom|vium|bium)").matcher(t);
        return m.find() ? m.start() : -1;
    }

    private static double rms(byte[] buf, int n) {
        double sum = 0; int samples = n / 2;
        for (int i = 0; i + 1 < n; i += 2) { int s = (buf[i + 1] << 8) | (buf[i] & 0xFF); double v = s / 32768.0; sum += v * v; }
        return Math.sqrt(sum / Math.max(1, samples));
    }

    private static void writeWav(byte[] pcm, Path out) throws Exception {
        long frames = pcm.length / FORMAT.getFrameSize();
        try (AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(pcm), FORMAT, frames)) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, out.toFile());
        }
    }
}
