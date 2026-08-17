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
    private volatile boolean speaking = false;   // Vyom is talking -> listen only for a barge-in
    private volatile String spokenText = "";     // what Vyom is saying, to subtract its own words
    private volatile long cooldownUntil = 0;     // brief skip after Vyom stops
    private volatile boolean armed = false;
    private volatile long armedAt = 0;
    private Thread capThread, workThread;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(3);

    public PortableVoice(SpeechToText stt) { this.stt = stt; }
    public void setListener(Wake.Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }
    public void setPaused(boolean p) { this.paused = p; }
    /** keep listening while Vyom speaks, but only for a barge-in (its own words are cancelled by text). */
    // keep spokenText after speech so the auto-listen follow-up can reject Vyom's own echo/reverb
    public void setSpeaking(boolean s) { this.speaking = s; if (!s) cooldownUntil = System.currentTimeMillis() + 900; }
    public void setSpokenText(String t) { this.spokenText = t == null ? "" : t.toLowerCase(); }
    public void arm() { armed = true; armedAt = System.currentTimeMillis(); }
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

    // ---- capture: read the mic continuously (muted while Vyom speaks), cut on silence ----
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
            java.util.ArrayDeque<byte[]> pre = new java.util.ArrayDeque<>();
            boolean inSpeech = false;
            int segMs = 0, silMs = 0;
            double floor = 0.005;

            while (running && !Thread.currentThread().isInterrupted()) {
                if (paused) {   // SPEAK button active: fully muted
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
                // while Vyom is speaking, only capture clearly-loud audio (you barging in), so
                // whisper isn't run on quiet echo constantly - big CPU saver during replies
                if (speaking) thresh = Math.max(thresh, 0.028);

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
            if (paused) continue;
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
            String fast = stt.transcribe(wav, "Vyom. Hey Vyom.", true).toLowerCase().strip();   // tiny model
            if (fast.isEmpty()) return;

            if (speaking) {
                // our own echo-cancel: remove the words Vyom is saying; if a "stop"/"vyom" is
                // left over, that's the user barging in (Vyom's own words never survive this).
                String residual = subtractSpoken(fast);
                if (!residual.isBlank() && isInterrupt(residual) && listener != null) listener.onInterrupt();
                return;
            }

            int idx = wakeIndex(fast);
            if (idx >= 0) {
                String cmd = fast.substring(idx).replaceFirst(WAKE_STRIP, "").strip();
                if (cmd.isEmpty()) {
                    armed = true; armedAt = System.currentTimeMillis();
                    if (listener != null) listener.onArmed();
                } else {
                    armed = false;
                    String acc = stt.transcribe(wav, "Vyom.", false).toLowerCase().strip();   // base model
                    int ai = wakeIndex(acc);
                    String out = (ai >= 0) ? acc.substring(ai).replaceFirst(WAKE_STRIP, "").strip() : cmd;
                    if (listener != null && !out.isBlank()) listener.onCommand(out);
                }
            } else if (armed) {              // follow-up: subtract Vyom's own words so its echo isn't a command
                armed = false;
                String acc = stt.transcribe(wav, null, false).toLowerCase().strip();
                String cmd = subtractSpoken(acc);
                spokenText = "";             // consumed
                if (listener != null && !cmd.isBlank()) listener.onCommand(cmd);
            }
        } catch (Exception ignored) {
        } finally {
            try { Files.deleteIfExists(wav); } catch (Exception ignored) {}
        }
    }

    /** drop every word that appears in Vyom's current spoken text; keep what's left (the user). */
    private String subtractSpoken(String heard) {
        if (spokenText.isEmpty()) return heard;
        java.util.Set<String> mine = new java.util.HashSet<>(java.util.Arrays.asList(spokenText.split("\\W+")));
        StringBuilder r = new StringBuilder();
        for (String w : heard.split("\\W+")) if (!w.isEmpty() && !mine.contains(w)) r.append(w).append(' ');
        return r.toString().strip();
    }

    private static boolean isInterrupt(String t) {
        return java.util.regex.Pattern.compile("\\b(stop|vyom|viom|byom|quiet|cancel|enough|wait|shut up)\\b").matcher(t).find();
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
