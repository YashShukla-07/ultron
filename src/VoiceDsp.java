import javax.sound.sampled.AudioFormat;

/**
 * VoiceDsp - portable capture DSP for Vaani. Independent of macOS Voice Processing
 * (no AUVoiceProcessingIO / AVAudioEngine). Runs on any Java Sound machine.
 *
 * Pipeline on every mic frame: WebRTC AEC (primary) → high-pass → spectral
 * noise gate → AGC. Far-end is pushed from VoiceOutput. Java NLMS runs only
 * if the WebRTC process is not up yet.
 */
public final class VoiceDsp {

    public static final VoiceDsp I = new VoiceDsp();

    static final int RATE = 16000;
    private static final int TAPS = 1024;          // 64 ms echo tail
    private static final int FAR = RATE;           // 1 s far-end ring
    private static final int FFT = 256;
    private static final double MU = 0.35;
    private static final double TARGET_RMS = 0.08;

    private final float[] far = new float[FAR];
    private int farW = 0;
    private final float[] x = new float[TAPS];
    private final float[] w = new float[TAPS];
    private int xW = 0;
    private double hpX, hpY, agcGain = 1;
    private volatile boolean dtdFrozen;
    private final float[] noise = new float[FFT / 2];
    private final float[] re = new float[FFT], im = new float[FFT];
    private final Object lock = new Object();

    private volatile boolean webrtc;

    private VoiceDsp() {
        for (int i = 0; i < noise.length; i++) noise[i] = 1e-4f;
        VaaniAec.I.start();
    }

    public void reset() {
        synchronized (lock) {
            java.util.Arrays.fill(w, 0); java.util.Arrays.fill(x, 0); java.util.Arrays.fill(far, 0);
            farW = 0; xW = 0; hpX = hpY = 0; agcGain = 1;
        }
        VaaniAec.I.start();
    }

    /** TTS playback tap. Any sample rate / channel count; converted to 16 kHz mono. */
    public void pushPlayback(byte[] buf, int n, AudioFormat fmt) {
        if (buf == null || n < 2 || fmt == null) return;
        float[] mono = to16kMono(buf, n, fmt);
        if (mono == null || mono.length == 0) return;
        synchronized (lock) {
            for (float s : mono) {
                far[farW] = s;
                farW = (farW + 1) % FAR;
            }
        }
    }

    /** In-place process of 16 kHz 16-bit LE capture. */
    public void processCapture(byte[] buf, int n) {
        if (buf == null || n < 4) return;
        int samples = n / 2;
        byte[] farPcm;
        synchronized (lock) {
            farPcm = dumpFarPcm(samples);
        }
        if (VaaniAec.I.clean(buf, n, farPcm)) {
            webrtc = true;
            return;
        }
        webrtc = false;
        float[] near = new float[samples];
        for (int i = 0; i < samples; i++) {
            int s = (buf[i * 2 + 1] << 8) | (buf[i * 2] & 0xFF);
            near[i] = s / 32768f;
        }
        synchronized (lock) {
            aec(near);
            highpass(near);
            noiseGate(near);
            agc(near);
        }
        for (int i = 0; i < samples; i++) {
            int v = (int) Math.round(Math.max(-1, Math.min(1, near[i])) * 32767);
            buf[i * 2] = (byte) (v & 0xFF);
            buf[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
    }

    private byte[] dumpFarPcm(int samples) {
        byte[] out = new byte[samples * 2];
        int start = farW - samples;
        for (int i = 0; i < samples; i++) {
            int idx = start + i;
            while (idx < 0) idx += FAR;
            idx = idx % FAR;
            int v = (int) Math.round(Math.max(-1, Math.min(1, far[idx])) * 32767);
            out[i * 2] = (byte) (v & 0xFF);
            out[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
        return out;
    }

    private void aec(float[] near) {
        double wn = 0;
        for (float c : w) wn += c * c;
        boolean canFreeze = wn > 0.08;
        for (int n = 0; n < near.length; n++) {
            // far-end aligned: newest sample is far[farW-1]; x holds the last TAPS far samples
            int fi = farW - 1;
            if (fi < 0) fi += FAR;
            x[xW] = far[fi];
            double y = 0, pwr = 1e-6;
            for (int k = 0; k < TAPS; k++) {
                int xi = xW - k;
                if (xi < 0) xi += TAPS;
                float xv = x[xi];
                y += w[k] * xv;
                pwr += xv * xv;
            }
            double e = near[n] - y;
            boolean dt = canFreeze && pwr > 1e-4
                    && Math.abs(e) > 0.04 && Math.abs(e) > 0.5 * Math.abs(near[n]);
            dtdFrozen = dt;
            if (!dt) {
                double g = (MU * e) / pwr;
                for (int k = 0; k < TAPS; k++) {
                    int xi = xW - k;
                    if (xi < 0) xi += TAPS;
                    w[k] += (float) (g * x[xi]);
                }
            }
            near[n] = (float) e;
            xW = (xW + 1) % TAPS;
        }
    }

    /** 80 Hz 1-pole high-pass (DC / rumble). */
    private void highpass(float[] s) {
        double a = 0.969;   // ~80 Hz at 16 kHz
        for (int i = 0; i < s.length; i++) {
            double x0 = s[i];
            hpY = a * (hpY + x0 - hpX);
            hpX = x0;
            s[i] = (float) hpY;
        }
    }

    /** Cheap Wiener-style gate on 256-sample FFT bins. Adapts noise floor on quiet frames. */
    private void noiseGate(float[] s) {
        int i = 0;
        while (i + FFT <= s.length) {
            for (int k = 0; k < FFT; k++) { re[k] = s[i + k]; im[k] = 0; }
            fft(re, im, false);
            for (int b = 1; b < FFT / 2; b++) {
                float mag = (float) Math.hypot(re[b], im[b]);
                boolean quiet = mag < noise[b] * 2.5f;
                if (quiet) noise[b] += 0.05f * (mag - noise[b]);
                float g = mag / (mag + 2.2f * noise[b] + 1e-8f);
                re[b] *= g; im[b] *= g;
                re[FFT - b] *= g; im[FFT - b] *= g;
            }
            fft(re, im, true);
            for (int k = 0; k < FFT; k++) s[i + k] = re[k];
            i += FFT;
        }
    }

    private void agc(float[] s) {
        double sum = 0;
        for (float v : s) sum += v * v;
        double rms = Math.sqrt(sum / Math.max(1, s.length));
        double want = (rms < 1e-4) ? 1 : TARGET_RMS / rms;
        want = Math.max(0.4, Math.min(4.0, want));
        agcGain += 0.08 * (want - agcGain);
        for (int i = 0; i < s.length; i++) s[i] *= (float) agcGain;
    }

    /** radix-2 in-place FFT. {@code inverse} scales by 1/n. */
    static void fft(float[] re, float[] im, boolean inverse) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; j >= bit; bit >>= 1) j -= bit;
            j += bit;
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = (inverse ? 2 : -2) * Math.PI / len;
            float wlr = (float) Math.cos(ang), wli = (float) Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                float wr = 1, wi = 0;
                for (int k = 0; k < len / 2; k++) {
                    int u = i + k, v = u + len / 2;
                    float vr = wr * re[v] - wi * im[v];
                    float vi = wr * im[v] + wi * re[v];
                    re[v] = re[u] - vr; im[v] = im[u] - vi;
                    re[u] += vr; im[u] += vi;
                    float nwr = wr * wlr - wi * wli;
                    wi = wr * wli + wi * wlr;
                    wr = nwr;
                }
            }
        }
        if (inverse) {
            float s = 1f / n;
            for (int i = 0; i < n; i++) { re[i] *= s; im[i] *= s; }
        }
    }

    static float[] to16kMono(byte[] buf, int n, AudioFormat fmt) {
        int bits = fmt.getSampleSizeInBits();
        int ch = Math.max(1, fmt.getChannels());
        float src = fmt.getSampleRate();
        if (bits != 16 || src <= 0) return null;
        boolean be = fmt.isBigEndian();
        int frames = n / (2 * ch);
        if (frames < 1) return new float[0];
        float[] mono = new float[frames];
        for (int f = 0; f < frames; f++) {
            double acc = 0;
            for (int c = 0; c < ch; c++) {
                int i = (f * ch + c) * 2;
                int s = be ? ((buf[i] << 8) | (buf[i + 1] & 0xFF))
                           : ((buf[i + 1] << 8) | (buf[i] & 0xFF));
                acc += s / 32768.0;
            }
            mono[f] = (float) (acc / ch);
        }
        if (Math.abs(src - RATE) < 1) return mono;
        int outN = Math.max(1, (int) Math.round(frames * (RATE / src)));
        float[] out = new float[outN];
        double step = src / RATE;
        for (int i = 0; i < outN; i++) {
            double pos = i * step;
            int i0 = (int) pos;
            int i1 = Math.min(frames - 1, i0 + 1);
            float t = (float) (pos - i0);
            out[i] = (i0 >= frames) ? 0 : mono[i0] * (1 - t) + mono[i1] * t;
        }
        return out;
    }

    public boolean doubleTalk() { return dtdFrozen; }
    public String summary() {
        if (webrtc && VaaniAec.I.live())
            return "dsp " + VaaniAec.I.engine() + "·ns·agc (webrtc)";
        String e = VaaniAec.I.engine();
        if (e.contains("install"))
            return "dsp webrtc-installing · java-aec floor";
        return "dsp java-aec·dtd·ns·agc (webrtc starting)";
    }
}
