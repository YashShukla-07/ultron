import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.DoubleConsumer;

/**
 * VoiceOutput - portable TTS. No macOS Voice Processing, {@code say}, or {@code afplay}.
 *
 *   1. Kokoro  - local neural daemon (~/vyom-kokoro)
 *   2. Qwen TTS - optional (~/vyom-qwen-tts), skipped if absent
 *   3. Piper   - local (~/vyom-piper)
 *   4. espeak-ng / espeak - portable WAV floor (Linux/mac/Windows if installed)
 *
 * Playback is always Java Sound so AEC sees the far-end. Kokoro can stream PCM
 * chunks for the first clause; later clauses still prefetch as WAV. Ducking drops
 * speaker gain when the user talks over TTS.
 */
public class VoiceOutput {

    private volatile Process current;
    private volatile SourceDataLine playLine;
    private volatile boolean duck;
    private volatile boolean muted;   // user pressed MUTE: Vyom stops speaking aloud (text still appears on screen)

    /** Mute/unmute Vyom's voice. Muting also cuts anything currently being spoken. */
    public void setMuted(boolean m) { this.muted = m; if (m) { try { stop(); } catch (Exception ignore) {} } }
    public boolean isMuted() { return muted; }

    // ---- Kokoro (persistent daemon) ----
    private final boolean useKokoro;
    private final String kokoroPy, kokoroScript, kokoroVoice, kokoroSpeed;
    /** per-language Kokoro voices; each may also be a blend spec. */
    private final String kokoroVoiceHindi, kokoroVoiceJa, kokoroVoiceZh;
    private Process kokoroProc;
    private java.io.BufferedWriter kokoroIn;
    private java.io.InputStream kokoroRaw;
    private final Object kokoroLock = new Object();
    /** second Kokoro process: synth the next clause while the primary streams PCM. */
    private Process kokoroPreProc;
    private BufferedWriter kokoroPreIn;
    private InputStream kokoroPreRaw;
    private final Object kokoroPreLock = new Object();

    // Idle reaping. Each Kokoro daemon holds a full copy of the model (~0.5 GB RSS), and there are two — a
    // MAIN one and a PREFETCH one that only exists to synth the next clause while the current plays. Keeping
    // both resident for the whole session was the app's biggest memory sink (~1 GB even while silent). So we
    // no longer pre-warm the prefetch daemon (it spins up on first use), and a reaper releases the prefetch
    // model soon after speech and the main model after real idle. Re-warm is the same proven cold path used on
    // crash recovery, so a quiet Vyom drops back to ~0 for TTS and pays the reload only on the next reply.
    private volatile long lastTtsUseMs = System.currentTimeMillis();

    // ---- optional Qwen TTS (same JSON-lines daemon shape as Kokoro) ----
    private final boolean useQwen;
    private final String qwenPy, qwenScript;
    private Process qwenProc;
    private BufferedWriter qwenIn;
    private BufferedReader qwenOut;
    private final Object qwenLock = new Object();

    // ---- Piper / espeak ----
    private final boolean usePiper, useEspeak;
    private final String piperPy, piperVoice, piperVoiceHindi, piperSpeed;
    // Vyom's locked Hindi voice: Rohan, tuned steady + confident + a touch deep. Each is
    // Env-overridable so the voice can be re-tuned without a rebuild, but these are the values
    // chosen by ear. pitch < 1.0 lowers the register (and lengthens slightly) via resampling -
    // Piper has no pitch control, so it is applied to the synthesized WAV. See deepenPitch.
    private final String hiLength   = envOr("VYOM_HI_LENGTH",   "0.77");
    private final String hiNoise    = envOr("VYOM_HI_NOISE",    "0.55");
    private final String hiNoiseW   = envOr("VYOM_HI_NOISE_W",  "0.7");
    private final String hiSilence  = envOr("VYOM_HI_SILENCE",  "0.2");
    private final double hiPitch    = envD("VYOM_HI_PITCH", 0.94);
    /** language -> Piper voice path, filled by resolvePiper() at construction. */
    private static Map<String, String> PIPER_BY_LANG = Map.of();
    private final String espeakBin;

    public VoiceOutput() {
        String tts = Env.get("VYOM_TTS");
        boolean forceEspeak = eq(tts, "espeak") || eq(tts, "say") || eq(tts, "mac") || eq(tts, "macos");
        boolean forcePiper = eq(tts, "piper");
        boolean forceKokoro = eq(tts, "kokoro");

        String[] kk = forceEspeak || forcePiper ? null : resolveKokoro();
        this.useKokoro = kk != null;
        this.kokoroPy = kk != null ? kk[0] : null;
        this.kokoroScript = kk != null ? kk[1] : null;
        // Either a voice name or a blend the daemon mixes - "am_echo:0.6+hm_omega:0.4" gives an
        // Indian-English lilt, "af_heart:2+am_echo:1" a softer read. Each Kokoro voice is just a
        // style array, so a weighted average of several is a real voice at no extra cost.
        String kv = Env.get("VYOM_KOKORO_VOICE");
        this.kokoroVoice = (kv != null && !kv.isBlank()) ? kv : "am_echo";
        this.kokoroVoiceHindi = envVoice("VYOM_KOKORO_VOICE_HI", "hm_omega");
        this.kokoroVoiceJa    = envVoice("VYOM_KOKORO_VOICE_JA", "jm_kumo");
        this.kokoroVoiceZh    = envVoice("VYOM_KOKORO_VOICE_ZH", "zm_yunxi");
        String ks = Env.get("VYOM_KOKORO_SPEED");
        this.kokoroSpeed = (ks != null && !ks.isBlank()) ? ks : "1.15";

        String[] qq = forceEspeak || forcePiper ? null : resolveQwen();
        this.useQwen = qq != null;
        this.qwenPy = qq != null ? qq[0] : null;
        this.qwenScript = qq != null ? qq[1] : null;

        String[] pp = (forceEspeak || (forceKokoro && useKokoro)) ? null : resolvePiper();
        this.usePiper = pp != null;
        this.piperPy = pp != null ? pp[0] : null;
        this.piperVoice = pp != null ? pp[1] : null;
        this.piperVoiceHindi = pp != null && pp.length > 2 ? pp[2] : null;
        String sp = Env.get("VYOM_VOICE_SPEED");
        this.piperSpeed = (sp != null && !sp.isBlank()) ? sp : "0.95";

        this.espeakBin = (forceKokoro && useKokoro) || (forcePiper && usePiper) ? null : resolveEspeak();
        this.useEspeak = espeakBin != null;
        registerLifecycle();
    }

    /**
     * Hand the WHEN of the TTS daemons to {@link Lifecycle} (the one owner): the prefetch Kokoro (needed only
     * mid-utterance) is released {@link #TTS_PRE_IDLE_MS} after speech, the main one {@link #TTS_MAIN_IDLE_MS} after
     * real idle — never while audio is playing — and all of them stop at exit. This class keeps the HOW: spawn on
     * demand ({@code ensureKokoro*}), and the locked release in {@link #reapKokoro}.
     */
    private void registerLifecycle() {
        final VoiceOutput self = this;
        final java.util.function.LongSupplier lastUse = new java.util.function.LongSupplier() {
            public long getAsLong() { return self.lastTtsUseMs; } };
        final java.util.function.BooleanSupplier playing = new java.util.function.BooleanSupplier() {
            public boolean getAsBoolean() { return self.isPlaying(); } };
        if (useKokoro) {
            Lifecycle.resource("voice.tts", Lifecycle.Kind.VOICE,
                    "Kokoro voice: kept through a conversation, released after " + Lifecycle.human(TTS_MAIN_IDLE_MS) + " idle (never mid-speech)")
                .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.kokoroProc; return p != null && p.isAlive(); } })
                .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.kokoroProc; return p != null && p.isAlive(); } })
                .stop(new Runnable() { public void run() { self.killKokoro(); } })
                .idle(TTS_MAIN_IDLE_MS, lastUse, playing, new Runnable() { public void run() { self.reapKokoro(false); } })
                .register();
            Lifecycle.resource("voice.tts-prefetch", Lifecycle.Kind.VOICE,
                    "2nd Kokoro for the next clause: released " + Lifecycle.human(TTS_PRE_IDLE_MS) + " after speech")
                .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.kokoroPreProc; return p != null && p.isAlive(); } })
                .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.kokoroPreProc; return p != null && p.isAlive(); } })
                .stop(new Runnable() { public void run() { self.killKokoroPre(); } })
                .idle(TTS_PRE_IDLE_MS, lastUse, playing, new Runnable() { public void run() { self.reapKokoro(true); } })
                .under("voice.tts")
                .register();
        }
        if (useQwen) {
            Lifecycle.resource("voice.qwen-tts", Lifecycle.Kind.VOICE, "Qwen voice daemon: spawned on demand, stopped at exit")
                .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.qwenProc; return p != null && p.isAlive(); } })
                .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.qwenProc; return p != null && p.isAlive(); } })
                .stop(new Runnable() { public void run() { self.killQwen(); } })
                .register();
        }
    }

    /** Release one Kokoro daemon if it is STILL idle and nothing is playing (re-checked under its own lock). */
    private void reapKokoro(boolean prefetch) {
        long window = prefetch ? TTS_PRE_IDLE_MS : TTS_MAIN_IDLE_MS;
        synchronized (prefetch ? kokoroPreLock : kokoroLock) {
            if (isPlaying() || System.currentTimeMillis() - lastTtsUseMs <= window) return;
            if (prefetch) killKokoroPre(); else killKokoro();
        }
    }

    private static boolean eq(String a, String b) { return a != null && a.equalsIgnoreCase(b); }

    // Vaani OWNS TTS engine selection/fallback; VoiceOutput only executes what it directs, and keeps
    // all playback/timing/listener logic. Injected by VyomUI; lazily defaulted so TTS never breaks.
    private Vaani vaani;
    public void setVaani(Vaani v) { this.vaani = v; }
    private Vaani vaani() { if (vaani == null) vaani = new Vaani(null, this, null); return vaani; }

    /** WAV engines Vaani can pick (espeak is the portable floor, not a macOS voice). */
    boolean hasEngine(String name) {
        if ("kokoro".equals(name)) return useKokoro;
        if ("qwen".equals(name)) return useQwen;
        if ("piper".equals(name)) return usePiper;
        return "espeak".equals(name) && useEspeak;
    }

    boolean callModel(String engine, String text, File wav) {
        // Piper speaks only what it is given - it has no transliterator - so it gets text that is
        // already in the right script, and romanized Hinglish stays with Kokoro, whose daemon
        // converts it first. Where Kokoro has no voice at all (Arabic, Russian, Korean...), Piper
        // takes the reply if a voice for that language has been downloaded.
        String foreign = foreignPiperVoice(text);
        if (foreign != null && "kokoro".equals(engine)) return piperSynth(text, wav, true);
        if ("kokoro".equals(engine)) return kokoroSynth(text, wav);
        if ("qwen".equals(engine)) return qwenSynth(text, wav);
        if ("piper".equals(engine)) return piperSynth(text, wav, foreignPiperVoice(text) != null);
        if ("espeak".equals(engine)) return espeakSynth(text, wav);
        return false;
    }

    private volatile boolean cancel, parked, live, liveSpoke, firstAudio, aborted;
    private volatile boolean livePump, partsPump, keepListening;
    private volatile long speakEpoch;
    private volatile String playedSoFar = "";
    private volatile String fullScript = "";
    private volatile String currentPart = "";
    private volatile double currentPartMs, currentPartPlayedMs;
    private final List<String> parkRest = new ArrayList<>();
    private final LinkedBlockingDeque<String> liveQ = new LinkedBlockingDeque<>(32);
    private final Object parkGate = new Object();
    private Thread liveThread;

    public interface SpeechListener { void onSpeakStart(); void onSpeakEnd(); }
    private SpeechListener listener;
    public void setSpeechListener(SpeechListener l) { this.listener = l; }

    /** last text actually played (barge-in may cut the rest). */
    public String playedSoFar() { return playedSoFar; }
    public String fullScript() { return fullScript; }
    public boolean isLive() { return live; }
    public boolean liveSpoke() { return liveSpoke; }
    public boolean isPlaying() { return playLine != null || livePump || partsPump; }
    public boolean isBusy() { return isPlaying(); }
    public boolean keepListening() { return keepListening; }
    /** true after a confirmed barge-in {@link #stop()} this utterance. */
    public boolean aborted() { return aborted; }

    /** playback-aligned words the user could have heard (including the in-flight clause). */
    public String heardText() {
        String done = playedSoFar == null ? "" : playedSoFar;
        String mid = VaaniLex.wordPrefix(currentPart, currentPartMs <= 0 ? 0 : currentPartPlayedMs / currentPartMs);
        return (done + " " + mid).strip();
    }

    /** preload the engine so the first reply isn't slow (Kokoro/Piper load their model). */
    public void warmUp() {
        VaaniAec.I.start();
        new Thread(() -> {
            try {
                if (useKokoro) {
                    // Only pre-warm the MAIN daemon (first-reply latency). The prefetch daemon is a second full
                    // model copy; it spins up on demand at the first multi-clause reply and is reaped when idle,
                    // so we don't hold ~0.5 GB of second model for a session that may never need overlap synth.
                    synchronized (kokoroLock) {
                        if (ensureKokoro()) {
                            try {
                                File w = File.createTempFile("vyom-warm", ".wav");
                                kokoroWav("Ready.", w, false);
                                w.delete();
                            } catch (Exception ignored) {}
                        }
                    }
                }
                else if (useQwen) { synchronized (qwenLock) { ensureQwen(); } }
                else if (usePiper) { File w = File.createTempFile("vyom-warm", ".wav"); piperSynth("Ready", w, false); w.delete(); }
                else if (useEspeak) { File w = File.createTempFile("vyom-warm", ".wav"); espeakSynth("Ready", w); w.delete(); }
            } catch (Exception ignored) {}
        }, "vyom-voice-warmup").start();
    }

    public void speak(String text) { speak(text, null); }

    /**
     * Speak text aloud (non-blocking), in step with the typed text: synthesize to a
     * WAV, read its exact duration, fire onStart(durationMs) as playback begins.
     */
    public void speak(String text, DoubleConsumer onStart) {
        if (muted) { if (onStart != null) onStart.accept(0); return; }   // MUTE: no audio (text still shows)
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) { if (onStart != null) onStart.accept(0); return; }
        if ((livePump || partsPump || playLine != null) && !aborted) {
            if (onStart != null) onStart.accept(0);
            return;
        }
        keepListening = false;
        vaani().setSpoken(spoken);
        cutPlayback(false);
        cancel = false;
        parked = false;
        aborted = false;
        speakEpoch++;
        playedSoFar = "";
        fullScript = spoken;
        firstAudio = true;
        VoiceDsp.I.reset();
        playParts(SmartTurn.clauses(spoken), onStart, true, true);
    }

    /** pause current TTS and keep unplayed clauses for {@link #resume()}. */
    public void park() {
        if (parked) return;
        parked = true;
        cancel = true;
        SourceDataLine l = playLine; playLine = null;
        if (l != null) { try { l.stop(); l.flush(); l.close(); } catch (Exception ignored) {} }
        vaani().setPhase(Vaani.Phase.FLUSH);
        synchronized (parkGate) { parkGate.notifyAll(); }
    }

    /** continue parked clauses (false barge-in / backchannel / echo). */
    public void resume() {
        Thread pump = liveThread;
        if ((live || livePump) && pump != null && pump.isAlive()) {
            parked = false;
            cancel = false;
            synchronized (parkGate) { parkGate.notifyAll(); }
            return;
        }
        List<String> rest;
        synchronized (parkRest) {
            if (parkRest.isEmpty()) { parked = false; cancel = false; return; }
            rest = new ArrayList<>(parkRest);
            parkRest.clear();
        }
        parked = false;
        cancel = false;
        firstAudio = false;
        vaani().setSpoken((playedSoFar + " " + String.join(" ", rest)).strip());
        playParts(rest, null, false, true);
    }

    /** LLM tokens while the turn is still running — speak complete clauses as they arrive. */
    public void beginLive() {
        if (muted) return;   // MUTE: don't start the live speech pump (streamed text still appears on screen)
        cancel = false;
        parked = false;
        live = true;
        livePump = false;
        keepListening = true;
        liveSpoke = false;
        aborted = false;
        speakEpoch++;
        liveGen = SpeakStream.epoch();
        liveSentChars = 0;
        playedSoFar = "";
        fullScript = "";
        firstAudio = true;
        liveQ.clear();
        synchronized (parkGate) { parkGate.notifyAll(); }
        if (liveThread == null || !liveThread.isAlive()) {
            liveThread = new Thread(this::liveLoop, "vyom-voice-live");
            liveThread.setDaemon(true);
            liveThread.start();
        }
    }

    public void feedLive(String accumulated) {
        if (muted || !live || accumulated == null) return;   // MUTE mid-stream: stop feeding new speech
        if (aborted || liveGen != SpeakStream.epoch()) return;
        String spoken = cleanForSpeech(accumulated);
        fullScript = spoken;
        vaani().setSpoken(spoken);
        List<String> clauses = SmartTurn.liveReady(spoken);
        if (clauses.isEmpty()) return;
        // Walk through clauses, skip any whose text is entirely within already-dispatched range.
        int offset = 0;
        for (String c : clauses) {
            int clauseEnd = offset + c.length();
            if (clauseEnd <= liveSentChars) { offset = clauseEnd; continue; }
            if (liveQ.offer(c)) {
                liveSentChars = clauseEnd;
                liveSpoke = true;
            } else break;
            offset = clauseEnd;
        }
    }

    private volatile int liveSentChars;
    private volatile long liveGen;

    public void endLive() {
        live = false;
        if (!aborted && liveGen == SpeakStream.epoch()) {
            String rest = fullScript;
            List<String> all = SmartTurn.clauses(rest);
            // Walk through clauses, skip any whose text falls within already-dispatched range.
            int offset = 0;
            for (String c : all) {
                int clauseEnd = offset + c.length();
                if (clauseEnd <= liveSentChars) { offset = clauseEnd; continue; }
                if (!liveQ.offer(c)) break;
                liveSpoke = true;
                offset = clauseEnd;
            }
        }
        endSentinel();
        liveSentChars = 0;
        if (!liveSpoke) {
            Thread t = liveThread;
            if (t != null) {
                try { t.join(400); } catch (InterruptedException ignored) {}
            }
            liveThread = null;
        }
    }

    /**
     * Queue the end-of-reply marker. It MUST land: without it liveLoop blocks in take()
     * forever, livePump stays true and onSpeakEnd() never fires, which wedges speak()
     * for the rest of the session. A full queue costs a trailing clause, not the turn.
     */
    private void endSentinel() {
        while (!liveQ.offer("\0")) {
            if (liveQ.pollLast() == null) return;
        }
    }

    private void waitIfParked() {
        synchronized (parkGate) {
            while (parked && !aborted && liveGen == SpeakStream.epoch()) {
                try { parkGate.wait(200); } catch (InterruptedException e) { return; }
            }
        }
    }

    private void liveLoop() {
        boolean started = false;
        File ready = null;
        try {
            while (true) {
                String part;
                try { part = liveQ.take(); } catch (InterruptedException e) { return; }
                if ("\0".equals(part)) break;
                if (aborted || liveGen != SpeakStream.epoch()) {
                    if (ready != null) try { ready.delete(); } catch (Exception ignored) {}
                    ready = null;
                    continue;
                }
                waitIfParked();
                if (aborted || liveGen != SpeakStream.epoch()) continue;
                if (cancel && !parked) {
                    if (ready != null) try { ready.delete(); } catch (Exception ignored) {}
                    ready = null;
                    continue;
                }
                if (!started) {
                    started = true;
                    livePump = true;
                    if (listener != null) listener.onSpeakStart();
                    vaani().setPhase(Vaani.Phase.SPEAK);
                }
                String nxt = liveQ.peek();
                File nf = null;
                Thread prefetch = null;
                if (nxt != null && !"\0".equals(nxt) && !cancel) {
                    try {
                        nf = File.createTempFile("vyom-tts", ".wav");
                        final File into = nf;
                        final String upcoming = nxt;
                        prefetch = new Thread(() -> synthPartInto(upcoming, into), "vyom-tts-live-prefetch");
                        prefetch.setDaemon(true);
                        // Do NOT start here. CPU contention delays the current audio.
                    } catch (Exception e) { nf = null; }
                }
                Prefetch release = new Prefetch(prefetch);
                boolean done = playOne(part, null, ready, release);
                ready = null;
                if (prefetch != null) {
                    // Nothing ever reached the speaker (synth failed, or the clause was cut): there is
                    // no playback to contend with, so let the prefetch run now rather than skipping it.
                    if (!cancel && !aborted) release.releaseNow();
                    try { prefetch.join(20_000); }
                    catch (InterruptedException e) { try { nf.delete(); } catch (Exception ignored) {} break; }
                    // An empty file means the synth failed: carrying it forward would only make the
                    // next playOne skip it and drop it on the floor. Hand on a real WAV or nothing.
                    if (nf.length() > 0) ready = nf;
                    else try { nf.delete(); } catch (Exception ignored) {}
                }
                if (parked && !aborted && !done) {
                    double frac = currentPartMs <= 0 ? 0 : currentPartPlayedMs / currentPartMs;
                    String rest = VaaniLex.wordSuffix(part, frac);
                    if (!rest.isBlank()) {
                        if (!liveQ.offerFirst(rest)) {
                            liveQ.pollLast();
                            liveQ.offerFirst(rest);
                        }
                    }
                    waitIfParked();
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (ready != null) try { ready.delete(); } catch (Exception ignored) {}
            current = null;
            livePump = false;
            if (started) {
                vaani().setPhase(cancel ? Vaani.Phase.FLUSH : Vaani.Phase.LISTEN);
                if (listener != null) listener.onSpeakEnd();
            }
        }
    }

    private void playParts(List<String> parts, DoubleConsumer onStart, boolean resetDsp, boolean notify) {
        if (parts == null || parts.isEmpty()) return;
        new Thread(() -> {
            partsPump = true;
            try {
                if (notify && listener != null) listener.onSpeakStart();
                if (onStart != null) onStart.accept(estimateMs(String.join(" ", parts)));
                vaani().setPhase(Vaani.Phase.SPEAK);
                File next = null;
                Thread prefetch = null;
                for (int i = 0; i < parts.size(); i++) {
                    if (cancel) {
                        if (parked) stashRest(parts, i);
                        break;
                    }
                    String part = parts.get(i);
                    File wav = next;
                    next = null;
                    prefetch = null;
                    if (i + 1 < parts.size() && !cancel) {
                        final String upcoming = parts.get(i + 1);
                        File nf = File.createTempFile("vyom-tts", ".wav");
                        prefetch = new Thread(() -> synthPartInto(upcoming, nf), "vyom-tts-prefetch");
                        prefetch.setDaemon(true);
                        // Do NOT start here. CPU contention delays the current audio.
                        next = nf;
                    }
                    boolean finished;
                    Prefetch onPlaybackStarted = new Prefetch(prefetch);
                    if (wav != null && wav.length() > 0) {
                        finished = playWav(wav, part, onPlaybackStarted);
                        try { wav.delete(); } catch (Exception ignored) {}
                        if (finished && !cancel) {
                            playedSoFar = (playedSoFar + " " + part).strip();
                            vaani().setSpoken(playedSoFar);
                        } else {
                            playedSoFar = heardText();
                            vaani().setSpoken(playedSoFar);
                        }
                    } else {
                        // prefetch produced nothing (synth failed) - drop its temp file
                        // before falling back, or it is orphaned in /tmp.
                        if (wav != null) try { wav.delete(); } catch (Exception ignored) {}
                        finished = playOne(part, null, null, onPlaybackStarted);
                    }
                    if (!finished || cancel) {
                        if (parked) stashRest(parts, i);
                        break;
                    }
                    if (prefetch != null) {
                        if (!cancel) onPlaybackStarted.releaseNow();   // no audio started: nothing to contend with
                        try { prefetch.join(20_000); } catch (InterruptedException e) { break; }
                    }
                }
                if (next != null) try { next.delete(); } catch (Exception ignored) {}
            } catch (Exception ignored) {
            } finally {
                current = null;
                currentPart = "";
                partsPump = false;
                if (cancel) vaani().setPhase(Vaani.Phase.FLUSH);
                else vaani().setPhase(Vaani.Phase.LISTEN);
                if (notify && listener != null && !live) listener.onSpeakEnd();
            }
        }, "vyom-voice-output").start();
    }

    private boolean finishedPlay(String part) {
        if (!cancel) {
            playedSoFar = (playedSoFar + " " + part).strip();
            vaani().setSpoken(playedSoFar);
            return true;
        }
        playedSoFar = heardText();
        vaani().setSpoken(playedSoFar);
        return false;
    }

    /**
     * Releases the prefetch synth for the NEXT clause at the moment this clause's audio actually
     * starts, so the synth never competes for CPU with the first audio the user hears.
     *
     * One-shot on purpose: {@link #playOne} can reach more than one playback entry point in a
     * single call - a Kokoro PCM stream that begins and then aborts (barge-in, desync, a truncated
     * frame) falls through to a WAV fallback that starts a second line. Firing twice would call
     * {@link Thread#start()} on a running thread, and the IllegalThreadStateException lands after
     * the line is open but before it is tracked, leaking an open SourceDataLine and dropping the
     * clause. {@link #releaseNow()} covers the opposite case: no audio ever started, so there is
     * nothing to contend with and the prefetch should just run.
     */
    static final class Prefetch implements Runnable {
        private final Thread t;
        private final AtomicBoolean fired = new AtomicBoolean();
        Prefetch(Thread t) { this.t = t; }
        @Override public void run() { if (t != null && fired.compareAndSet(false, true)) t.start(); }
        void releaseNow() { run(); }
    }

    private boolean playOne(String part, DoubleConsumer onStart, File ready, Runnable onPlaybackStarted) {
        if (part == null || part.isBlank()) {
            if (ready != null) try { ready.delete(); } catch (Exception ignored) {}
            if (onPlaybackStarted != null) onPlaybackStarted.run();
            return true;
        }
        if (ready != null && ready.length() > 0) {
            try {
                if (onStart != null) onStart.accept(estimateMs(part));
                boolean finished = playWav(ready, part, onPlaybackStarted);
                if (finished && !cancel) {
                    playedSoFar = (playedSoFar + " " + part).strip();
                    vaani().setSpoken(playedSoFar);
                    return true;
                }
                playedSoFar = heardText();
                vaani().setSpoken(playedSoFar);
                return false;
            } catch (Exception ignored) {
                return false;
            } finally {
                try { ready.delete(); } catch (Exception ignored) {}
            }
        }
        // Prefetch produced nothing (synth failed, or it never got to run). Drop the empty temp
        // file here - the caller has already let go of it - and synthesize this clause inline.
        if (ready != null) try { ready.delete(); } catch (Exception ignored) {}
        if (tryKokoroStream(part, onPlaybackStarted)) {
            if (onStart != null) onStart.accept(estimateMs(part));
            return finishedPlay(part);
        }
        File wav = synthPart(part);
        try {
            if (onStart != null) onStart.accept(estimateMs(part));
            boolean finished = wav != null && wav.length() > 0 && playWav(wav, part, onPlaybackStarted);
            if (finished && !cancel) {
                playedSoFar = (playedSoFar + " " + part).strip();
                vaani().setSpoken(playedSoFar);
                return true;
            }
            playedSoFar = heardText();
            vaani().setSpoken(playedSoFar);
            return false;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (wav != null) try { wav.delete(); } catch (Exception ignored) {}
        }
    }

    private void stashRest(List<String> parts, int from) {
        synchronized (parkRest) {
            parkRest.clear();
            double frac = currentPartMs <= 0 ? 0 : currentPartPlayedMs / currentPartMs;
            String cur = currentPart == null ? "" : currentPart;
            String rest = VaaniLex.wordSuffix(cur, frac);
            int start = from;
            if (!rest.isBlank()) {
                parkRest.add(rest);
                if (from >= 0 && from < parts.size() && cur.equals(parts.get(from)))
                    start = from + 1;
            }
            for (int j = start; j < parts.size(); j++) parkRest.add(parts.get(j));
        }
    }

    /** quick speech for short cues (retry prompts). Never cuts a live reply. */
    public void speakQuick(String text) {
        if (muted) return;   // MUTE: stay silent
        if (live || livePump) return;
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) return;
        vaani().setSpoken(spoken);
        cutPlayback(false);
        cancel = false;
        parked = false;
        aborted = false;
        speakEpoch++;
        playedSoFar = "";
        fullScript = spoken;
        firstAudio = true;
        VoiceDsp.I.reset();
        playParts(List.of(spoken), null, true, true);
    }

    /** drop speaker volume while the user talks over TTS (portable; Java Sound gain). */
    public void setDuck(boolean on) {
        duck = on;
        applyDuck(playLine);
    }

    private void applyDuck(SourceDataLine line) {
        if (line == null) return;
        try {
            if (!line.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
            FloatControl g = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
            float want = duck ? -8f : 0f;
            want = Math.max(g.getMinimum(), Math.min(g.getMaximum(), want));
            g.setValue(want);
        } catch (Exception ignored) {}
    }

    private File synthPart(String part) {
        try {
            File wav = File.createTempFile("vyom-tts", ".wav");
            if (vaani().synth(part, wav) != null && wav.length() > 0) return wav;
            wav.delete();
        } catch (Exception ignored) {}
        return null;
    }

    private void synthPartInto(String part, File wav) {
        // Route Devanagari (and any other language Piper owns) to Rohan here too - NOT just on the live
        // stream and the direct callModel path. This prefetch is what synthesizes most clauses of a multi-
        // clause reply; without the guard a Hindi answer came out in Kokoro's hm_omega for every clause after
        // the first, so Vyom's voice audibly switched away from Rohan mid-reply.
        if (useKokoro && foreignPiperVoice(part) == null && kokoroWav(part, wav, true)) return;
        try { vaani().synth(part, wav); } catch (Exception ignored) {}
    }

    public void stop() { cutPlayback(true); }

    /** Kill the TTS sidecar daemons (Kokoro + Qwen). Lifecycle does this at quit (each daemon is its own resource);
     *  kept for direct callers. Idempotent. */
    public void shutdownDaemons() {
        try { killKokoro(); } catch (Throwable ignore) {}
        try { killKokoroPre(); } catch (Throwable ignore) {}
        try { killQwen(); } catch (Throwable ignore) {}
    }

    private void cutPlayback(boolean userAbort) {
        cancel = true;
        parked = false;
        live = false;
        synchronized (parkGate) { parkGate.notifyAll(); }
        if (userAbort) {
            aborted = true;
            SpeakStream.cancel();
        }
        duck = false;
        synchronized (parkRest) { parkRest.clear(); }
        liveQ.clear();
        try { liveQ.offer("\0"); } catch (Exception ignored) {}
        if (current != null) { current.destroy(); current = null; }
        SourceDataLine l = playLine; playLine = null;
        if (l != null) { try { l.stop(); l.flush(); l.close(); } catch (Exception ignored) {} }
        currentPart = "";
        vaani().setPhase(Vaani.Phase.FLUSH);
    }

    // ---- Kokoro (persistent daemon) ----
    private boolean kokoroSynth(String text, File wav) {
        return kokoroWav(text, wav, false);
    }

    private boolean kokoroWav(String text, File wav, boolean prefetch) {
        lastTtsUseMs = System.currentTimeMillis();   // keep the reaper's hands off while we're synthesizing
        Object lock = prefetch ? kokoroPreLock : kokoroLock;
        synchronized (lock) {
            try {
                if (prefetch) {
                    if (!ensureKokoroPre()) return false;
                    return kokoroExchange(kokoroPreIn, kokoroPreRaw, text, wav, false);
                }
                if (!ensureKokoro()) return false;
                return kokoroExchange(kokoroIn, kokoroRaw, text, wav, false);
            } catch (Exception e) {
                if (prefetch) killKokoroPre();
                else killKokoro();
                return false;
            }
        }
    }

    private static String envOr(String key, String dflt) {
        String v = Env.get(key);
        return (v != null && !v.isBlank()) ? v.trim() : dflt;
    }

    private static double envD(String key, double dflt) {
        String v = Env.get(key);
        if (v == null || v.isBlank()) return dflt;
        try { return Double.parseDouble(v.trim()); } catch (Exception e) { return dflt; }
    }

    private static String envVoice(String key, String dflt) {
        String v = Env.get(key);
        return (v != null && !v.isBlank()) ? v : dflt;
    }

    /**
     * The Kokoro voice and language code to speak this reply with: {voice, lang}.
     *
     * Kokoro ships voices for nine languages but takes espeak's codes, not ISO ones - Mandarin is
     * "cmn" and "zh" is rejected outright - so the mapping is explicit rather than derived. Hindi
     * also covers romanized Hinglish, which the daemon transliterates before it phonemizes.
     * Anything we cannot identify from its script reads as English, which is the right default for
     * a reply that is mostly English.
     */
    private String[] kokoroVoiceFor(String text) {
        String lang = isHindi(text) ? "hi" : VaaniLex.language(text);
        if (lang == null && fullScript != null) lang = VaaniLex.language(fullScript);
        if (lang == null) return new String[]{ kokoroVoice, "en-us" };
        return switch (lang) {
            case "hi" -> new String[]{ kokoroVoiceHindi, "hi"  };
            case "ja" -> new String[]{ kokoroVoiceJa,    "ja"  };
            case "zh" -> new String[]{ kokoroVoiceZh,    "cmn" };
            default   -> new String[]{ kokoroVoice,      "en-us" };
        };
    }

    /**
     * The Piper voice for this reply's language, or null to let Kokoro handle it.
     *
     * Kokoro is preferred wherever it has a voice - it streams, so Vyom starts talking sooner.
     * Piper only takes over for a language Kokoro cannot speak, and only when that voice is
     * actually on disk. Hindi is the exception: Kokoro speaks it, but Piper's hi_IN-rohan is the
     * richer Indian voice, so Devanagari goes there while romanized Hinglish stays with Kokoro
     * (which transliterates first).
     */
    private String foreignPiperVoice(String text) {
        if (!usePiper) return null;
        String lang = VaaniLex.language(text);
        if (lang == null && fullScript != null) lang = VaaniLex.language(fullScript);
        if (lang == null) return null;
        if ("hi".equals(lang))
            return piperVoiceHindi;   // Hindi AND Hinglish -> Rohan; the wrapper transliterates romanized text
        if (KOKORO_LANGS.contains(lang) && useKokoro) return null;
        return PIPER_BY_LANG.get(lang);
    }

    /** languages Kokoro v1.0 ships voices for; anything else has to find a Piper voice. */
    private static final java.util.Set<String> KOKORO_LANGS =
            java.util.Set.of("en", "es", "fr", "hi", "it", "pt", "ja", "zh");

    /** Devanagari on the page. Piper's hi_IN voice needs this: it has no transliterator. */
    private boolean isDevanagari(String text) {
        if (text != null && text.matches(".*[\\u0900-\\u097F].*")) return true;
        return fullScript != null && fullScript.matches(".*[\\u0900-\\u097F].*");
    }

    /**
     * Hindi in either script. Vyom answers Hinglish in Latin letters, so the script test alone
     * misses most of it and the reply comes out in an American accent. Kokoro's daemon converts
     * romanized Hinglish to Devanagari itself, so it is safe to call this Hindi and let Kokoro
     * pick a native voice - see {@link #kokoroExchange}.
     */
    private boolean isHindi(String text) {
        if (isDevanagari(text)) return true;
        if (text != null && VaaniLex.isHinglish(text)) return true;
        if (fullScript != null && VaaniLex.isHinglish(fullScript)) return true;
        return false;
    }

    private boolean kokoroExchange(BufferedWriter in, InputStream raw, String text, File wav, boolean stream)
            throws Exception {
        String[] vl = kokoroVoiceFor(text);
        String v = vl[0], l = vl[1];
        String req = "{\"text\":\"" + jsonEsc(text) + "\",\"voice\":\"" + v
                   + "\",\"speed\":" + kokoroSpeed + ",\"lang\":\"" + l + "\",\"out\":\"" + jsonEsc(wav.getPath()) + "\""
                   + (stream ? ",\"stream\":true" : "") + "}";
        in.write(req); in.write("\n"); in.flush();
        long deadline = System.currentTimeMillis() + TTS_REQ_TIMEOUT_MS;
        String line;
        while ((line = readLine(raw, deadline)) != null) {
            if (line.startsWith("OK")) return wav.length() > 0;
            if (line.startsWith("ERR")) return false;
        }
        return false;   // EOF (crash) or timeout (wedge): caller kills + degrades
    }

    /** stream first-clause PCM from Kokoro; false = use WAV synth instead (old daemon / fail). */
    private boolean tryKokoroStream(String text, Runnable onPlaybackStarted) {
        if (!useKokoro || text == null || text.isBlank() || cancel) return false;
        if (foreignPiperVoice(text) != null) return false;   // an engine below speaks it better
        lastTtsUseMs = System.currentTimeMillis();
        File wav;
        try { wav = File.createTempFile("vyom-tts", ".wav"); }
        catch (Exception e) { return false; }
        try {
            synchronized (kokoroLock) {
                if (!ensureKokoro()) return false;
                boolean hi = isHindi(text);
                String v = hi ? "hm_omega" : kokoroVoice;
                String l = hi ? "hi" : "en-us";
                String req = "{\"text\":\"" + jsonEsc(text) + "\",\"voice\":\"" + v
                           + "\",\"speed\":" + kokoroSpeed + ",\"lang\":\"" + l + "\",\"out\":\"" + jsonEsc(wav.getPath())
                           + "\",\"stream\":true}";
                kokoroIn.write(req); kokoroIn.write("\n"); kokoroIn.flush();
                String line = readLine(kokoroRaw, System.currentTimeMillis() + TTS_REQ_TIMEOUT_MS);
                if (line != null && line.startsWith("PCM")) {
                    int sr = 24000;
                    try {
                        String rest = line.substring(3).strip();
                        if (!rest.isBlank()) sr = Integer.parseInt(rest.split("\\s+")[0]);
                    } catch (Exception ignored) {}
                    return playPcmStream(kokoroRaw, sr, text, onPlaybackStarted);
                }
                if (line != null && line.startsWith("OK"))
                    return wav.length() > 0 && playWav(wav, text, onPlaybackStarted);
                return false;
            }
        } catch (Exception e) {
            killKokoro();
            return false;
        } finally {
            try { wav.delete(); } catch (Exception ignored) {}
        }
    }

    private boolean playPcmStream(InputStream in, int sampleRate, String part, Runnable onPlaybackStarted) throws Exception {
        AudioFormat fmt = new AudioFormat(sampleRate, 16, 1, true, false);
        currentPart = part == null ? "" : part;
        currentPartPlayedMs = 0;
        currentPartMs = 1;
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
        // Kokoro streams ONE frame per phoneme batch and infers each batch lazily mid-stream,
        // so the gap between batches is a whole inference. A 21 ms line buffer underruns in that
        // gap -> audible stall inside a word. Give playback ~0.5 s of headroom to ride through it;
        // barge-in still cuts instantly because cutPlayback() flushes the line (flush is O(1),
        // independent of buffer size). Playback still begins immediately (start() before write).
        int bufBytes = playbackBufBytes(fmt, 0.5);
        line.open(fmt, bufBytes); line.start();
        playLine = line;
        applyDuck(line);
        if (onPlaybackStarted != null) onPlaybackStarted.run();
        double bytesPerMs = fmt.getFrameRate() * fmt.getFrameSize() / 1000.0;
        boolean finished = true, desync = false;
        long total = 0;
        while (true) {
            int n = readU32(in);
            if (n <= 0) break;
            if (n > MAX_PCM_CHUNK) { finished = false; desync = true; break; }
            byte[] buf = in.readNBytes(n);
            if (buf.length < n) { finished = false; break; }
            if (playLine != line || cancel) { finished = false; desync = !drainRemain(in); break; }
            if (firstAudio) { firstAudio = false; vaani().markTtfa(); }
            VoiceDsp.I.pushPlayback(buf, buf.length, fmt);
            line.write(buf, 0, buf.length);
            total += buf.length;
            // measure what has actually been HEARD from the mixer, not what we've queued — with a
            // half-second buffer the two diverge, and barge-in resume keys off the heard prefix.
            if (fmt.getFrameRate() > 0)
                currentPartPlayedMs = line.getLongFramePosition() * 1000.0 / fmt.getFrameRate();
        }
        if (total > 0 && bytesPerMs > 0) currentPartMs = Math.max(currentPartMs, total / bytesPerMs);
        if (playLine == line && finished && !cancel) { line.drain(); playLine = null; }
        else { try { line.flush(); } catch (Exception ignored) {} }
        line.stop(); line.close();
        if (playLine == line) playLine = null;
        if (finished) currentPart = "";
        // A desynced frame length means the rest of stdout is no longer PCM (e.g. the daemon
        // reported an error mid-stream). Reading it would block on bytes that never arrive,
        // and we hold kokoroLock - so drop the process and let the next call respawn it.
        if (desync) killKokoro();
        return finished && !cancel && total > 0;
    }

    /** Skip to the end of a PCM stream so the daemon stays in sync. false = unparseable. */
    private static boolean drainRemain(InputStream in) {
        try {
            while (true) {
                int n = readU32(in);
                if (n <= 0) return true;
                if (n > MAX_PCM_CHUNK) return false;
                in.skipNBytes(n);
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Sanity bound on one streamed PCM frame (~87 s at 24 kHz). Beyond this the stream is desynced. */
    private static final int MAX_PCM_CHUNK = 4 << 20;

    // A TTS sidecar that crashes hits EOF and readLine returns null; one that stays alive but stops
    // answering (stalled load, GIL wedge, half-dead OOM) would block readLine forever under the
    // engine lock, freezing all speech and defeating Vaani's fail/cooldown breaker (which only trips
    // on a returned failure). So every control-line read is deadline-bounded: on timeout we drop the
    // process (respawned next call) and return failure, letting the breaker degrade to the next
    // engine (Kokoro→Qwen→piper→espeak). Defaults are generous — models are pre-fetched by setup, so
    // READY is a load and a clause synth is well under a second. Overridable for slow hosts.
    private static final long TTS_READY_TIMEOUT_MS = ttsEnvMs("VYOM_TTS_READY_MS", 90_000);
    private static final long TTS_REQ_TIMEOUT_MS   = ttsEnvMs("VYOM_TTS_REQ_MS",   45_000);

    // How long a Kokoro daemon may sit unused before the reaper releases its model. Prefetch is dropped fast
    // (it's only useful within one utterance); the main daemon is held through a conversation, then dropped.
    private static final long TTS_PRE_IDLE_MS  = ttsEnvMs("VYOM_TTS_PRE_IDLE_MS",   20_000);
    private static final long TTS_MAIN_IDLE_MS = ttsEnvMs("VYOM_TTS_MAIN_IDLE_MS", 120_000);

    private static long ttsEnvMs(String key, long dflt) {
        String v = Env.get(key);
        if (v == null || v.isBlank()) return dflt;
        try { long n = Long.parseLong(v.trim()); return n > 0 ? n : dflt; }
        catch (Exception e) { return dflt; }
    }

    /**
     * Line buffer sized to hold {@code seconds} of audio, so playback can ride through the gap
     * between Kokoro's per-batch inference (or a GC pause) without underrunning mid-word. Clamped
     * to a sane floor; barge-in cuts are unaffected because stop paths flush the line (O(1)).
     */
    private static int playbackBufBytes(AudioFormat fmt, double seconds) {
        int frame = Math.max(1, fmt.getFrameSize());
        double rate = fmt.getFrameRate() > 0 ? fmt.getFrameRate() : fmt.getSampleRate();
        if (rate <= 0) rate = 24000;
        long bytes = Math.round(rate * frame * seconds);
        bytes -= bytes % frame;                       // whole frames only
        return (int) Math.max(bytes, frame * 256L);   // never smaller than the old ~21 ms floor
    }

    private static int readU32(InputStream in) throws Exception {
        int b0 = in.read(), b1 = in.read(), b2 = in.read(), b3 = in.read();
        if (b0 < 0 || b1 < 0 || b2 < 0 || b3 < 0) return -1;
        return (b0 & 0xff) | ((b1 & 0xff) << 8) | ((b2 & 0xff) << 16) | ((b3 & 0xff) << 24);
    }

    /**
     * Deadline-bounded line read: returns null on EOF (child died) OR timeout (child wedged) so a
     * hung sidecar can't block speech forever. Reads a byte only when one is available, so trailing
     * bytes (e.g. the PCM stream after a header line) are left untouched for the next read.
     */
    private static String readLine(InputStream in, long deadlineMs) throws Exception {
        if (in == null) return null;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (in.available() > 0) {
                int c = in.read();
                if (c < 0) return sb.length() == 0 ? null : sb.toString();   // EOF
                if (c == '\n') return sb.toString();
                if (c != '\r') sb.append((char) c);
            } else {
                if (System.currentTimeMillis() > deadlineMs) return null;    // wedged
                try { Thread.sleep(5); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return null; }
            }
        }
    }

    /** Deadline-bounded {@link BufferedReader} line read (Qwen daemon). See {@link #readLine(InputStream, long)}. */
    private static String readLine(BufferedReader r, long deadlineMs) throws Exception {
        if (r == null) return null;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (r.ready()) {
                int c = r.read();
                if (c < 0) return sb.length() == 0 ? null : sb.toString();   // EOF
                if (c == '\n') return sb.toString();
                if (c != '\r') sb.append((char) c);
            } else {
                if (System.currentTimeMillis() > deadlineMs) return null;    // wedged
                try { Thread.sleep(5); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return null; }
            }
        }
    }

    /** ensure the daemon is up and has loaded its model (waits for READY). Call under kokoroLock. */
    private boolean ensureKokoro() {
        if (kokoroProc != null && kokoroProc.isAlive()) return true;
        killKokoro();
        try {
            Process p = new ProcessBuilder(kokoroPy, kokoroScript)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            InputStream raw = p.getInputStream();
            BufferedWriter in = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
            String line;
            long deadline = System.currentTimeMillis() + TTS_READY_TIMEOUT_MS;
            while ((line = readLine(raw, deadline)) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroyForcibly(); return false; }   // never announced READY
            kokoroProc = p; kokoroIn = in; kokoroRaw = raw;
            return true;
        } catch (Exception e) {
            killKokoro();
            return false;
        }
    }

    private void killKokoro() {
        if (kokoroProc != null) { try { kokoroProc.destroyForcibly(); } catch (Exception ignored) {} }
        kokoroProc = null; kokoroIn = null; kokoroRaw = null;
    }

    private boolean ensureKokoroPre() {
        if (kokoroPy == null) return false;
        if (kokoroPreProc != null && kokoroPreProc.isAlive()) return true;
        killKokoroPre();
        try {
            Process p = new ProcessBuilder(kokoroPy, kokoroScript)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            InputStream raw = p.getInputStream();
            BufferedWriter in = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
            String line;
            long deadline = System.currentTimeMillis() + TTS_READY_TIMEOUT_MS;
            while ((line = readLine(raw, deadline)) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroyForcibly(); return false; }   // never announced READY
            kokoroPreProc = p; kokoroPreIn = in; kokoroPreRaw = raw;
            return true;
        } catch (Exception e) {
            killKokoroPre();
            return false;
        }
    }

    private void killKokoroPre() {
        if (kokoroPreProc != null) { try { kokoroPreProc.destroyForcibly(); } catch (Exception ignored) {} }
        kokoroPreProc = null; kokoroPreIn = null; kokoroPreRaw = null;
    }

    private boolean qwenSynth(String text, File wav) {
        synchronized (qwenLock) {
            try {
                if (!ensureQwen()) return false;
                String req = "{\"text\":\"" + jsonEsc(text) + "\",\"out\":\"" + jsonEsc(wav.getPath()) + "\"}";
                qwenIn.write(req); qwenIn.write("\n"); qwenIn.flush();
                long deadline = System.currentTimeMillis() + TTS_REQ_TIMEOUT_MS;
                String line;
                while ((line = readLine(qwenOut, deadline)) != null) {
                    if (line.startsWith("OK"))  return wav.length() > 0;
                    if (line.startsWith("ERR")) return false;
                }
                return false;   // EOF (crash) or timeout (wedge): caller kills + degrades
            } catch (Exception e) {
                killQwen();
                return false;
            }
        }
    }

    private boolean ensureQwen() {
        if (qwenProc != null && qwenProc.isAlive()) return true;
        killQwen();
        try {
            Process p = new ProcessBuilder(qwenPy, qwenScript)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter in = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
            String line;
            long deadline = System.currentTimeMillis() + TTS_READY_TIMEOUT_MS;
            while ((line = readLine(out, deadline)) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroyForcibly(); return false; }   // never announced READY
            qwenProc = p; qwenIn = in; qwenOut = out;
            return true;
        } catch (Exception e) {
            killQwen();
            return false;
        }
    }

    private void killQwen() {
        if (qwenProc != null) { try { qwenProc.destroyForcibly(); } catch (Exception ignored) {} }
        qwenProc = null; qwenIn = null; qwenOut = null;
    }

    private static String jsonEsc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ").replace("\t", " ");
    }

    // ---- Piper (portable) ----
    private boolean piperSynth(String text, File wav, boolean foreign) {
        try {
            String picked = foreign ? foreignPiperVoice(text) : null;
            boolean isHindi = picked != null && picked.equals(piperVoiceHindi);
            String v = picked != null ? picked : piperVoice;

            java.util.List<String> cmd = new java.util.ArrayList<>();
            cmd.add(piperPy);
            // The Hindi voice goes through the wrapper, which transliterates romanized Hinglish to Devanagari
            // (Rohan's beauty needs clean Devanagari) before handing off to Piper. Devanagari passes through
            // untouched. If the wrapper is missing we fall back to plain piper (Devanagari still fine; raw
            // Hinglish just won't be as clean). English uses plain piper.
            File wrapper = isHindi ? bundledPiperWrapper() : null;
            if (wrapper != null) { cmd.add(wrapper.getAbsolutePath()); }
            else { cmd.add("-m"); cmd.add("piper"); }
            cmd.add("-m"); cmd.add(v);
            if (isHindi) {
                // Rohan, tuned by ear: steady intonation, confident, slightly deepened afterward.
                cmd.add("--length-scale");   cmd.add(hiLength);
                cmd.add("--noise-scale");    cmd.add(hiNoise);
                cmd.add("--noise-w-scale");  cmd.add(hiNoiseW);
                cmd.add("--sentence-silence"); cmd.add(hiSilence);
            } else {
                cmd.add("--length-scale"); cmd.add(piperSpeed);
            }
            cmd.add("-f"); cmd.add(wav.getPath());

            Process p = new ProcessBuilder(cmd)
                    .redirectErrorStream(true).start();
            try (OutputStreamWriter w = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8)) {
                w.write(text); w.flush();
            }
            p.getInputStream().readAllBytes();   // drain so it doesn't block
            p.waitFor();
            if (wav.length() == 0) return false;
            if (isHindi && hiPitch > 0 && hiPitch != 1.0) deepenPitch(wav, hiPitch);
            return wav.length() > 0;
        } catch (Exception e) { return false; }
    }

    /**
     * Lowers a WAV's pitch by {@code factor} (0.94 = a touch deeper) by resampling: interpolating
     * to 1/factor as many samples and keeping the sample rate stretches the waveform, which drops
     * the pitch and lengthens the audio slightly. Piper exposes no pitch control, so Vyom's Hindi
     * voice gets its register here, on the finished WAV. 16-bit PCM only; anything else is left as
     * is (the voice still plays, just at Piper's native pitch).
     */
    private static void deepenPitch(File wav, double factor) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(wav)) {
            AudioFormat fmt = in.getFormat();
            if (fmt.getSampleSizeInBits() != 16 || fmt.getChannels() != 1) return;
            byte[] raw = in.readAllBytes();
            int n = raw.length / 2;
            if (n < 2) return;
            boolean big = fmt.isBigEndian();
            short[] src = new short[n];
            for (int i = 0; i < n; i++) {
                int lo = raw[2 * i] & 0xff, hi = raw[2 * i + 1] & 0xff;
                src[i] = (short) (big ? (lo << 8) | hi : (hi << 8) | lo);
            }
            int tgt = (int) Math.round(n / factor);
            if (tgt < 2) return;
            byte[] out = new byte[tgt * 2];
            for (int i = 0; i < tgt; i++) {
                double pos = i * (double) (n - 1) / (tgt - 1);
                int i0 = (int) pos, i1 = Math.min(i0 + 1, n - 1);
                double f = pos - i0;
                int val = (int) Math.round(src[i0] * (1 - f) + src[i1] * f);
                if (val > 32767) val = 32767; else if (val < -32768) val = -32768;
                if (big) { out[2 * i] = (byte) (val >> 8); out[2 * i + 1] = (byte) val; }
                else     { out[2 * i] = (byte) val; out[2 * i + 1] = (byte) (val >> 8); }
            }
            AudioFormat mono = new AudioFormat(fmt.getSampleRate(), 16, 1, true, big);
            try (AudioInputStream ais = new AudioInputStream(
                    new java.io.ByteArrayInputStream(out), mono, tgt)) {
                AudioSystem.write(ais, javax.sound.sampled.AudioFileFormat.Type.WAVE, wav);
            }
        } catch (Exception ignored) { /* leave the WAV at native pitch */ }
    }

    private boolean playWav(File f, String part, Runnable onPlaybackStarted) throws Exception {
        currentPart = part == null ? "" : part;
        currentPartPlayedMs = 0;
        currentPartMs = 1;
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
            AudioFormat fmt = in.getFormat();
            long frames = in.getFrameLength();
            if (frames > 0 && fmt.getFrameRate() > 0)
                currentPartMs = frames * 1000.0 / fmt.getFrameRate();
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
            // ~0.3 s of headroom so a GC pause or clause boundary can't starve the line mid-word.
            // Barge-in stays instant: cutPlayback() flushes the line, which is O(1) regardless of size.
            int bufBytes = playbackBufBytes(fmt, 0.3);
            line.open(fmt, bufBytes); line.start();
            if (onPlaybackStarted != null) onPlaybackStarted.run();
            playLine = line;
            applyDuck(line);
            byte[] buf = new byte[1024]; int n;
            boolean finished = true;
            while ((n = in.read(buf)) != -1) {
                if (playLine != line || cancel) { finished = false; break; }
                if (firstAudio) {
                    firstAudio = false;
                    vaani().markTtfa();
                }
                VoiceDsp.I.pushPlayback(buf, n, fmt);
                line.write(buf, 0, n);
                // heard-so-far from the mixer position, not bytes queued (see playPcmStream).
                if (fmt.getFrameRate() > 0)
                    currentPartPlayedMs = line.getLongFramePosition() * 1000.0 / fmt.getFrameRate();
            }
            if (playLine == line && finished && !cancel) { line.drain(); playLine = null; }
            else { try { line.flush(); } catch (Exception ignored) {} }
            line.stop(); line.close();
            if (playLine == line) playLine = null;
            if (finished) currentPart = "";
            return finished && !cancel;
        }
    }

    private boolean espeakSynth(String text, File wav) {
        if (espeakBin == null || text == null || wav == null) return false;
        try {
            Process p = new ProcessBuilder(espeakBin, "-w", wav.getPath(), "-s", "155", "-a", "140", text)
                    .redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            p.waitFor();
            return wav.length() > 0;
        } catch (Exception e) { return false; }
    }

    private static String resolveEspeak() {
        String env = Env.get("VYOM_ESPEAK");
        if (env != null && !env.isBlank() && Files.isExecutable(Paths.get(env))) return env;
        for (String cand : new String[]{"espeak-ng", "espeak"}) {
            if (onPath(cand)) return cand;
            for (String dir : new String[]{"/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"}) {
                java.nio.file.Path p = Paths.get(dir, cand);
                if (Files.isExecutable(p)) return p.toString();
            }
        }
        return null;
    }

    private static boolean onPath(String cmd) {
        try {
            Process p = new ProcessBuilder("which", cmd).redirectErrorStream(true).start();
            boolean ok = p.waitFor() == 0;
            p.destroy();
            return ok;
        } catch (Exception e) { return false; }
    }

    static double estimateMs(String t) {
        int words = (t == null || t.isBlank()) ? 1 : t.trim().split("\\s+").length;
        return words * (60000.0 / 165);
    }

    private static String[] resolveKokoro() {
        String home = System.getProperty("user.home") + "/ALPHAP/ultron/runtime";
        File py = new File(home, "vyom-kokoro/bin/python");
        File model = new File(home, "vyom-kokoro/kokoro-v1.0.onnx");
        File voices = new File(home, "vyom-kokoro/voices-v1.0.bin");
        File script = bundledKokoroScript();
        if (script == null || !script.isFile())
            script = new File(home, "vyom-kokoro/kokoro_daemon.py");
        if (py.canExecute() && script.isFile() && model.isFile() && voices.isFile())
            return new String[]{ py.getPath(), script.getPath() };
        return null;
    }

    private static File bundledKokoroScript() {
        try {
            java.io.File jar = new java.io.File(
                    VoiceOutput.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File next = new File(jar.getParentFile(), "kokoro_daemon.py");
            if (next.isFile()) return next;
        } catch (Exception ignored) {}
        File cwd = new File("scripts/kokoro_daemon.py");
        return cwd.isFile() ? cwd : null;
    }

    /** The Hindi TTS wrapper (transliterates romanized Hinglish to Devanagari before Piper). Next to the jar
     *  when packaged, else scripts/ during dev, else the repo path. null -> piperSynth falls back to plain piper. */
    private static File bundledPiperWrapper() {
        try {
            java.io.File jar = new java.io.File(
                    VoiceOutput.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File next = new File(jar.getParentFile(), "piper_hindi_wrapper.py");
            if (next.isFile()) return next;
        } catch (Exception ignored) {}
        File cwd = new File("scripts/piper_hindi_wrapper.py");
        if (cwd.isFile()) return cwd;
        File home = new File(System.getProperty("user.home") + "/ALPHAP/ultron/scripts/piper_hindi_wrapper.py");
        return home.isFile() ? home : null;
    }

    private static String[] resolveQwen() {
        String home = System.getProperty("user.home");
        File py = new File(home, "vyom-qwen-tts/bin/python");
        File script = new File(home, "vyom-qwen-tts/tts_daemon.py");
        if (py.canExecute() && script.isFile())
            return new String[]{ py.getPath(), script.getPath() };
        return null;
    }

    /**
     * Every Piper voice on disk, keyed by its two-letter language ("hi" -> hi_IN-rohan-medium.onnx).
     *
     * Piper ships voices for dozens of languages and they are named xx_YY-name-quality.onnx, so the
     * set Vyom can speak is simply whatever has been dropped in the voices folder - adding a language
     * is a download, not a code change. Kokoro still wins where it has a voice; this covers the rest.
     */
    static Map<String, String> piperVoicesByLang(File[] onnx) {
        Map<String, String> best = new HashMap<>();
        Map<String, Integer> rank = new HashMap<>();
        for (File f : onnx) {
            String n = f.getName();
            if (n.length() < 5 || n.charAt(2) != '_') continue;
            String lang = n.substring(0, 2).toLowerCase(Locale.ROOT);
            if (!lang.chars().allMatch(Character::isLetter)) continue;
            int q = n.contains("-high") ? 3 : n.contains("-medium") ? 2 : 1;
            if (q > rank.getOrDefault(lang, 0)) { rank.put(lang, q); best.put(lang, f.getPath()); }
        }
        return best;
    }

    private static String[] resolvePiper() {
        String home = System.getProperty("user.home") + "/ALPHAP/ultron/runtime";
        File py = new File(home, "vyom-piper/bin/python");
        if (!py.canExecute()) return null;
        File[] onnx = new File(home, "vyom-piper/voices").listFiles((d, n) -> n.endsWith(".onnx"));
        if (onnx == null || onnx.length == 0) return null;

        PIPER_BY_LANG = piperVoicesByLang(onnx);
        File bestHindi = null;
        for (File f : onnx) if (f.getName().contains("hi_IN")) { bestHindi = f; break; }

        String env = Env.get("VYOM_PIPER_VOICE");
        String voicePath;
        if (env != null && new File(env).isFile()) {
            voicePath = env;                       // explicit override wins
        } else {
            // prefer the most natural model available: a "-high" voice, else "-medium", else any
            File best = onnx[0];
            for (File f : onnx) if (f.getName().contains("-high") && !f.getName().contains("hi_IN"))   { best = f; break; }
            if (!best.getName().contains("-high"))
                for (File f : onnx) if (f.getName().contains("-medium") && !f.getName().contains("hi_IN")) { best = f; break; }
            voicePath = best.getPath();
        }
        return new String[]{ py.getPath(), voicePath, bestHindi != null ? bestHindi.getPath() : null };
    }

    /** make text sound natural aloud: no markdown symbols, no raw URLs/paths. */
    static String cleanForSpeech(String text) {
        if (text == null) return "";
        return text.replaceAll("https?://\\S+", " a link ")
                   .replaceAll("(?:~|/Users)/\\S+", " ")
                   // --- LaTeX -> speakable (answers embed math that reads as garbage aloud) ---
                   .replaceAll("\\\\\\[|\\\\\\]|\\\\\\(|\\\\\\)", " ")     // \[ \] \( \)  math delimiters
                   .replaceAll("\\^\\{([^}]*)\\}", " to the power $1 ")     // x^{n}
                   .replaceAll("\\^(-?[0-9A-Za-z]+)", " to the power $1 ")  // x^n
                   .replaceAll("_\\{([^}]*)\\}", " $1 ")                     // subscripts x_{i}
                   .replaceAll("\\\\times", " times ")
                   .replaceAll("\\\\cdot", " times ")
                   .replaceAll("\\\\div", " divided by ")
                   .replaceAll("\\\\approx", " approximately ")
                   .replaceAll("\\\\times10", " times ten ")
                   .replaceAll("\\\\[a-zA-Z]+", " ")                         // any remaining \command -> drop
                   .replaceAll("[{}$\\\\]", " ")                            // leftover braces / $ / backslashes
                   // --- markdown symbols ---
                   .replaceAll("[*_`#>|]", " ")
                   .replaceAll("[\\p{So}\\p{Cs}]+", " ")
                   .replaceAll("\\s+", " ")
                   .strip();
    }
}
