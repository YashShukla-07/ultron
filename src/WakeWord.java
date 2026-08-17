import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * WakeWord - hands-free "Hey Vyom" listening, like Siri, fully offline.
 *
 * Smoothness matters, so capture and transcription run on SEPARATE threads: a
 * capture thread reads the mic continuously (never blocked) and, using an
 * adaptive noise threshold, cuts each spoken utterance into a segment; a worker
 * thread transcribes segments with the local Whisper (biased toward "Vyom").
 * This way the mic is never deaf while Whisper is thinking.
 *
 * "Hey Vyom, <command>" runs the command in one breath; a bare "Hey Vyom" arms it
 * so the next utterance is the command. Common mishearings are accepted.
 */
public class WakeWord {

    public interface Listener {
        void onCommand(String command);
        void onArmed();
        void onInterrupt();   // heard "stop"/"vyom" while Vyom was speaking
    }

    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
    private static final int END_SIL_MS = 420, MIN_MS = 200, MAX_MS = 7000, ARM_TIMEOUT_MS = 6000;
    private static final String WAKE_STRIP = "^(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom|vium|bium)[\\s,\\.!]*";

    private final SpeechToText stt;
    private Listener listener;
    private volatile boolean running = false, paused = false;
    private volatile boolean speaking = false;   // Vyom is talking - listen only for interrupts
    private volatile long cooldownUntil = 0;     // ignore audio just after Vyom speaks (its own echo)
    private volatile boolean armed = false;
    private volatile long armedAt = 0;
    private Thread capThread, workThread;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(3);   // captured utterances awaiting transcription

    public WakeWord(SpeechToText stt) { this.stt = stt; }
    public void setListener(Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }
    public void setPaused(boolean p) { this.paused = p; }
    /** while Vyom is speaking: keep listening, but only for an interrupt ("stop"/"vyom"). */
    public void setSpeaking(boolean s) { this.speaking = s; }
    /** arm for a follow-up: treat the next utterance as a command, no wake word needed. */
    public void arm() { armed = true; armedAt = System.currentTimeMillis(); }
    public boolean isArmed() { return armed; }
    /** discard audio for the next `ms` (e.g. right after Vyom speaks, to skip its own echo). */
    public void cooldown(long ms) { cooldownUntil = System.currentTimeMillis() + ms; queue.clear(); }

    public void start() {
        if (running || stt == null || !stt.available()) return;
        running = true;
        capThread = new Thread(this::captureLoop, "vyom-wake-capture"); capThread.setDaemon(true); capThread.start();
        workThread = new Thread(this::workLoop, "vyom-wake-worker");   workThread.setDaemon(true); workThread.start();
    }

    public void stop() {
        running = false;
        queue.clear();
        if (capThread != null) { capThread.interrupt(); capThread = null; }
        if (workThread != null) { workThread.interrupt(); workThread = null; }
    }

    // ---- capture: read the mic continuously, cut utterances on silence ----
    private void captureLoop() {
        TargetDataLine line = null;
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) { running = false; return; }
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(FORMAT);
            line.start();

            byte[] buf = new byte[1024];
            ByteArrayOutputStream seg = new ByteArrayOutputStream();
            java.util.ArrayDeque<byte[]> pre = new java.util.ArrayDeque<>();   // ~200ms pre-roll of recent audio
            boolean inSpeech = false;
            int segMs = 0, silMs = 0;
            double floor = 0.005;                      // adaptive ambient-noise floor

            while (running && !Thread.currentThread().isInterrupted()) {
                if (paused) {
                    try { Thread.sleep(80); } catch (InterruptedException e) { return; }
                    seg.reset(); pre.clear(); inSpeech = false; segMs = 0; silMs = 0;
                    continue;
                }
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                int chunkMs = n / 32;                  // 16-bit mono @16kHz: 32 bytes/ms
                double rms = rms(buf, n);
                double thresh = Math.max(0.006, floor * 2.2);   // sensitive enough for a soft "Vyom"

                if (rms > thresh) {
                    if (!inSpeech) {
                        inSpeech = true; seg.reset(); segMs = 0;
                        for (byte[] c : pre) { seg.write(c, 0, c.length); segMs += c.length / 32; }  // keep the soft onset
                    }
                    seg.write(buf, 0, n); segMs += chunkMs; silMs = 0;
                    if (segMs >= MAX_MS) { queue.offer(seg.toByteArray()); inSpeech = false; seg.reset(); segMs = 0; silMs = 0; }
                } else {
                    floor += (rms - floor) * 0.05;     // learn the room while it's quiet
                    pre.addLast(java.util.Arrays.copyOf(buf, n));           // remember recent quiet audio
                    while (pre.size() > 6) pre.removeFirst();
                    if (inSpeech) {
                        seg.write(buf, 0, n); segMs += chunkMs; silMs += chunkMs;
                        if (silMs >= END_SIL_MS) {
                            if (segMs >= MIN_MS) queue.offer(seg.toByteArray());   // hand off, keep listening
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

    // ---- worker: transcribe queued utterances, act on the wake word ----
    private void workLoop() {
        while (running && !Thread.currentThread().isInterrupted()) {
            byte[] pcm;
            try { pcm = queue.poll(200, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (pcm == null) {
                if (armed && System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) armed = false;
                continue;
            }
            if (paused) continue;
            handle(pcm);
        }
    }

    private void handle(byte[] pcm) {
        if (pcm.length < 16000 * 2 * MIN_MS / 1000) return;
        if (!speaking && System.currentTimeMillis() < cooldownUntil) return;   // skip Vyom's own echo
        Path wav;
        try { wav = Files.createTempFile("vyom-wake", ".wav"); writeWav(pcm, wav); }
        catch (Exception e) { return; }
        try {
            // fast pass: tiny model detects the wake word almost instantly
            String fast = stt.transcribe(wav, "Vyom. Hey Vyom.", true).toLowerCase().strip();
            if (fast.isEmpty()) return;

            if (speaking) {   // Vyom is talking - a SHORT "stop"/"vyom" is a barge-in; ignore its own long reply
                if (fast.split("\\s+").length <= 3 && isInterrupt(fast) && listener != null) listener.onInterrupt();
                return;
            }

            int idx = wakeIndex(fast);
            if (idx >= 0) {
                String cmd = fast.substring(idx).replaceFirst(WAKE_STRIP, "").strip();
                if (cmd.isEmpty()) {          // bare "Vyom" -> arm + acknowledge instantly
                    armed = true; armedAt = System.currentTimeMillis();
                    if (listener != null) listener.onArmed();
                } else {                     // one-breath command -> re-read accurately with the base model
                    armed = false;
                    String acc = stt.transcribe(wav, "Vyom.", false).toLowerCase().strip();
                    int ai = wakeIndex(acc);
                    String out = (ai >= 0) ? acc.substring(ai).replaceFirst(WAKE_STRIP, "").strip() : cmd;
                    if (listener != null && !out.isBlank()) listener.onCommand(out);
                }
            } else if (armed) {              // already heard "Vyom" - this utterance is the command
                armed = false;
                String acc = stt.transcribe(wav, null, false).toLowerCase().strip();
                if (listener != null && !acc.isBlank()) listener.onCommand(acc);
            }
        } catch (Exception ignored) {
        } finally {
            try { Files.deleteIfExists(wav); } catch (Exception ignored) {}
        }
    }

    private static boolean isInterrupt(String t) {
        return java.util.regex.Pattern.compile("\\b(stop|vyom|viom|byom|quiet|cancel|enough|shut up|wait|never ?mind)\\b").matcher(t).find();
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
