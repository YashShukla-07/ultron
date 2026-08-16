import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * WakeWord - hands-free "Hey Vyom" listening, like Siri, fully offline.
 *
 * Efficient by design: it only monitors mic energy while the room is quiet (no
 * transcription, near-idle CPU). When it hears speech it captures that utterance
 * and transcribes it with the local Whisper (biased toward "Vyom"). If the
 * utterance contains the wake word, the rest of the sentence is the command
 * ("Hey Vyom, what's the time"); a bare "Hey Vyom" arms it so the NEXT thing you
 * say becomes the command.
 *
 * Reliability caveat: Whisper is a general transcriber, so it occasionally mishears
 * the name - we bias it and accept common variants. A dedicated engine (Porcupine)
 * would be more robust but needs a key + native lib.
 */
public class WakeWord {

    public interface Listener {
        void onCommand(String command);   // heard "hey vyom <command>" (or the command after arming)
        void onArmed();                    // heard just "hey vyom" - next utterance is the command
    }

    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
    private static final double THRESH = 0.015;   // RMS speech threshold (tune to the mic/room)
    private static final int END_SIL_MS = 700;    // trailing silence that ends an utterance
    private static final int MIN_MS = 350, MAX_MS = 7000, ARM_TIMEOUT_MS = 6000;

    private final SpeechToText stt;
    private Listener listener;
    private volatile boolean running = false;
    private volatile boolean paused = false;      // paused while SPEAK is used or Vyom is talking
    private Thread thread;

    public WakeWord(SpeechToText stt) { this.stt = stt; }
    public void setListener(Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }
    /** pause capture (e.g. while the SPEAK button records, or while Vyom is speaking, to avoid self-triggering). */
    public void setPaused(boolean p) { this.paused = p; }

    public void start() {
        if (running || stt == null || !stt.available()) return;   // needs Whisper
        running = true;
        thread = new Thread(this::loop, "vyom-wake");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) { thread.interrupt(); thread = null; }
    }

    private void loop() {
        TargetDataLine line = null;
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) { running = false; return; }
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(FORMAT);
            line.start();

            byte[] buf = new byte[1024];
            ByteArrayOutputStream seg = new ByteArrayOutputStream();
            boolean inSpeech = false, armed = false;
            int segMs = 0, silenceMs = 0;
            long armedAt = 0;

            while (running && !Thread.currentThread().isInterrupted()) {
                if (paused) {
                    try { Thread.sleep(100); } catch (InterruptedException e) { return; }
                    seg.reset(); inSpeech = false; segMs = 0; silenceMs = 0;
                    continue;
                }
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                int chunkMs = n / 32;                     // 16-bit mono @16kHz: 32 bytes/ms
                double rms = rms(buf, n);

                if (rms > THRESH) {
                    if (!inSpeech) { inSpeech = true; seg.reset(); segMs = 0; }
                    seg.write(buf, 0, n); segMs += chunkMs; silenceMs = 0;
                    if (segMs >= MAX_MS) { armed = handle(seg, armed); armedAt = System.currentTimeMillis();
                                           inSpeech = false; seg.reset(); segMs = 0; silenceMs = 0; }
                } else if (inSpeech) {
                    seg.write(buf, 0, n); segMs += chunkMs; silenceMs += chunkMs;
                    if (silenceMs >= END_SIL_MS) {
                        boolean was = armed;
                        armed = handle(seg, armed);
                        if (armed && !was) armedAt = System.currentTimeMillis();
                        inSpeech = false; seg.reset(); segMs = 0; silenceMs = 0;
                    }
                }
                if (armed && System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) armed = false;
            }
        } catch (Exception ignored) {
        } finally {
            if (line != null) { line.stop(); line.close(); }
        }
    }

    /** transcribe a captured utterance; act on the wake word. Returns the new 'armed' state. */
    private boolean handle(ByteArrayOutputStream seg, boolean armed) {
        byte[] pcm = seg.toByteArray();
        if (pcm.length < 16000 * 2 * MIN_MS / 1000) return armed;   // too short to be a phrase
        String text;
        try {
            Path wav = Files.createTempFile("vyom-wake", ".wav");
            writeWav(pcm, wav);
            text = stt.transcribe(wav, "Hey Vyom.").toLowerCase().strip();   // bias toward the name
            Files.deleteIfExists(wav);
        } catch (Exception e) { return armed; }
        if (text.isEmpty()) return armed;

        int idx = wakeIndex(text);
        if (idx >= 0) {
            String cmd = text.substring(idx)
                    .replaceFirst("^(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom)[\\s,\\.!]*", "")
                    .strip();
            if (cmd.isEmpty()) { if (listener != null) listener.onArmed(); return true; }
            if (listener != null) listener.onCommand(cmd);
            return false;
        }
        if (armed) {                     // we already heard "hey vyom" - this utterance is the command
            if (listener != null && !text.isBlank()) listener.onCommand(text);
            return false;
        }
        return false;
    }

    /** index of the wake word in the transcript, or -1. Accepts common Whisper mishearings. */
    private static int wakeIndex(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom)").matcher(t);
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
