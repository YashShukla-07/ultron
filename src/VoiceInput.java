

import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;

/**
 * VoiceInput - captures the microphone and exposes a live amplitude level (0..1),
 * so the orb can react to the user's voice like Siri. Kept separate from the orb
 * and HUD so audio concerns stay isolated.
 *
 * Wiring: the app starts listening (startListening()), reads getLevel() each frame
 * to drive the orb's voice reaction, and stops (stopListening()) when done.
 *
 * While listening it ALSO buffers the raw PCM so the captured speech can be
 * transcribed on stop: saveWav() writes the buffer to a real WAV file that
 * SpeechToText (whisper) reads. The capture format (16kHz mono 16-bit signed LE)
 * is whisper's native input format, so no resampling is needed.
 */
public class VoiceInput {

    public interface LevelListener { void onLevel(double level); }

    // capture format: 16kHz, 16-bit, mono, signed, little-endian - whisper's native input
    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);
    // cap the recording buffer (~30s at 32KB/s = ~960KB) so a forgotten mic can't grow unbounded
    private static final int MAX_CAPTURE_BYTES = 16000 * 2 * 30;

    private volatile boolean listening = false;
    private volatile double level = 0.0;      // smoothed amplitude 0..1
    private Thread captureThread;
    private LevelListener listener;

    // raw PCM captured during the current listening session (for transcription)
    private ByteArrayOutputStream captured = new ByteArrayOutputStream();

    /** latest smoothed mic level, 0..1. Safe to poll from the render loop. */
    public double getLevel() { return level; }
    public boolean isListening() { return listening; }
    public void setLevelListener(LevelListener l) { this.listener = l; }

    /** bytes of PCM captured in the last/current session (0 = nothing recorded). */
    public synchronized int capturedBytes() { return captured.size(); }

    /** begin capturing the default microphone. */
    public void startListening() {
        if (listening) return;
        synchronized (this) { captured = new ByteArrayOutputStream(); }  // fresh recording
        listening = true;
        captureThread = new Thread(this::captureLoop, "vyom-voice-input");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    public void stopListening() {
        listening = false;
        level = 0.0;
        if (captureThread != null) { captureThread.interrupt(); captureThread = null; }
    }

    /**
     * Write the captured audio to a WAV file whisper can read. Returns the path,
     * or null if nothing was recorded. Java writes the WAV header for us.
     */
    public synchronized Path saveWav(Path out) {
        byte[] pcm = captured.toByteArray();
        if (pcm.length == 0) return null;
        try {
            long frames = pcm.length / FORMAT.getFrameSize();
            try (AudioInputStream ais = new AudioInputStream(
                    new ByteArrayInputStream(pcm), FORMAT, frames)) {
                AudioSystem.write(ais, AudioFileFormat.Type.WAVE, out.toFile());
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private void captureLoop() {
        TargetDataLine line = null;
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                // mic not available - stay silent (orb just won't react)
                listening = false;
                return;
            }
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(FORMAT);
            line.start();

            byte[] buf = new byte[1024];
            double smoothed = 0.0;
            while (listening && !Thread.currentThread().isInterrupted()) {
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                // buffer the raw PCM for later transcription (bounded)
                synchronized (this) {
                    if (captured.size() < MAX_CAPTURE_BYTES) captured.write(buf, 0, n);
                }
                // RMS amplitude of this chunk
                double sum = 0;
                int samples = n / 2;
                for (int i = 0; i + 1 < n; i += 2) {
                    int s = (buf[i+1] << 8) | (buf[i] & 0xFF);   // little-endian 16-bit
                    double v = s / 32768.0;
                    sum += v * v;
                }
                double rms = Math.sqrt(sum / Math.max(1, samples));
                double amp = Math.min(1.0, rms * 3.5);           // amplify for responsiveness
                smoothed += (amp - smoothed) * 0.3;              // smooth (Siri-like ease)
                level = smoothed;
                if (listener != null) listener.onLevel(level);
            }
        } catch (LineUnavailableException e) {
            listening = false;
        } finally {
            if (line != null) { line.stop(); line.close(); }
            level = 0.0;
        }
    }
}
