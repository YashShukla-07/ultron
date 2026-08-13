

import javax.sound.sampled.*;

/**
 * VoiceInput - captures the microphone and exposes a live amplitude level (0..1),
 * so the orb can react to the user's voice like Siri. Kept separate from the orb
 * and HUD so audio concerns stay isolated.
 *
 * Wiring: the app starts listening (startListening()), reads getLevel() each frame
 * to drive the orb's voice reaction, and stops (stopListening()) when done.
 *
 * This handles the raw mic amplitude. Speech-to-text (turning audio into a command
 * string) is a separate concern - a future SpeechRecognizer can consume the same
 * captured audio, or we shell out to the OS dictation / a whisper process.
 */
public class VoiceInput {

    public interface LevelListener { void onLevel(double level); }

    private volatile boolean listening = false;
    private volatile double level = 0.0;      // smoothed amplitude 0..1
    private Thread captureThread;
    private LevelListener listener;

    /** latest smoothed mic level, 0..1. Safe to poll from the render loop. */
    public double getLevel() { return level; }
    public boolean isListening() { return listening; }
    public void setLevelListener(LevelListener l) { this.listener = l; }

    /** begin capturing the default microphone. */
    public void startListening() {
        if (listening) return;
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

    private void captureLoop() {
        TargetDataLine line = null;
        try {
            AudioFormat format = new AudioFormat(16000f, 16, 1, true, false); // 16kHz mono 16-bit
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
            if (!AudioSystem.isLineSupported(info)) {
                // mic not available - stay silent (orb just won't react)
                listening = false;
                return;
            }
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(format);
            line.start();

            byte[] buf = new byte[1024];
            double smoothed = 0.0;
            while (listening && !Thread.currentThread().isInterrupted()) {
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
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
