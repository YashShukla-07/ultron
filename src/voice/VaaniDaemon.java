import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * VaaniDaemon - optional local STT sidecar (faster-whisper / Moonshine).
 *
 * Same persistent-process pattern as the Kokoro TTS daemon: model loaded once,
 * JSON-lines over stdin, {@code OK <text>} / {@code ERR} on stdout. Missing
 * venv is not an error - Vaani just skips the {@code ear} provider and uses
 * Groq + whisper.cpp.
 *
 * Install: {@code scripts/setup-vaani-ear.sh} → {@code ~/vyom-ear}.
 */
final class VaaniDaemon {

    private final String py, script;
    private Process proc;
    private BufferedWriter in;
    private BufferedReader out;
    private String engines = "";
    private final Object lock = new Object();

    // Idle reaping. The STT sidecar holds a full copy of the transcription model (~0.3-0.5 GB RSS) resident for
    // as long as it lives. The mic capture loop is continuous (it must stay open to hear the wake word), but actual
    // transcription is BURSTY — a spoken command, then often minutes of silence. So we release the model after a
    // window of no transcription and let ensure() respawn it (the same proven cold path used on crash/timeout) on
    // the next utterance. lastUseMs is bumped by every real rpc, so an ACTIVE conversation never reaps mid-flow;
    // only genuine idle frees the RAM. Caveat: the first utterance after a reap pays the model reload (seconds, not
    // a download — setup-vaani-ear.sh pre-fetches weights). Env-tunable; VYOM_EAR_IDLE_MS=0 disables reaping.
    private static final long IDLE_MS = idleMs(Env.get("VYOM_EAR_IDLE_MS"));
    private volatile long lastUseMs = System.currentTimeMillis();
    private static final java.util.concurrent.atomic.AtomicInteger INSTANCES = new java.util.concurrent.atomic.AtomicInteger();

    // A sidecar that CRASHES is handled by EOF (readLine -> null). A sidecar that stays alive but
    // stops answering (stalled model load, GIL wedge, half-dead OOM) would otherwise block readLine
    // forever while holding `lock`, killing STT for the whole session — the fail/cooldown breaker in
    // Vaani never trips because the call never returns. So every read is deadline-bounded: on timeout
    // we give up, kill the process (respawned next call), and return NONE so the breaker can degrade
    // to Groq/whisper.cpp. Defaults are generous — models are pre-fetched by setup-vaani-ear.sh, so
    // READY is a load (seconds) not a download, and requests run on short utterances. Overridable for
    // unusually slow hosts.
    private static final long READY_TIMEOUT_MS = envMs("VYOM_EAR_READY_MS", 90_000);
    private static final long REQ_TIMEOUT_MS   = envMs("VYOM_EAR_REQ_MS",   45_000);

    /** VYOM_EAR_IDLE_MS: unset / blank / unparsable / negative -> the 120s default; 0 -> never idle-released
     *  (Lifecycle skips a resource whose idle window is <= 0). */
    static long idleMs(String v) {
        if (v == null || v.isBlank()) return 120_000;
        try { long n = Long.parseLong(v.trim()); return n >= 0 ? n : 120_000; }
        catch (Exception e) { return 120_000; }
    }

    private static long envMs(String key, long dflt) {
        String v = Env.get(key);
        if (v == null || v.isBlank()) return dflt;
        try { long n = Long.parseLong(v.trim()); return n > 0 ? n : dflt; }
        catch (Exception e) { return dflt; }
    }

    private VaaniDaemon(String py, String script) {
        this.py = py; this.script = script;
        // Lifecycle (the one owner of WHEN) releases the model after IDLE_MS without transcription and stops the
        // sidecar at exit; this class keeps the HOW (spawn on demand in ensure(), the locked idle re-check in reapIfIdle).
        final VaaniDaemon self = this;
        int n = INSTANCES.incrementAndGet();
        Lifecycle.resource(n == 1 ? "voice.stt" : "voice.stt#" + n, Lifecycle.Kind.VOICE,
                "speech-to-text model: spawned on first utterance, " + (IDLE_MS > 0
                        ? "released after " + Lifecycle.human(IDLE_MS) + " without transcription"
                        : "never idle-released (VYOM_EAR_IDLE_MS=0)"))
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.proc; return p != null && p.isAlive(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.proc; return p != null && p.isAlive(); } })
            .stop(new Runnable() { public void run() { self.shutdown(); } })
            .idle(IDLE_MS, new java.util.function.LongSupplier() { public long getAsLong() { return self.lastUseMs; } },
                  null, new Runnable() { public void run() { self.reapIfIdle(); } })
            .register();
    }

    static VaaniDaemon resolve() {
        String home = System.getProperty("user.home");
        Path py = Paths.get(home, "vyom-ear", "bin", "python");
        Path script = Paths.get(home, "vyom-ear", "vaani_ear.py");
        String envPy = Env.get("VYOM_EAR_PY");
        String envScript = Env.get("VYOM_EAR_SCRIPT");
        if (envPy != null && !envPy.isBlank()) py = Paths.get(envPy);
        Path bundled = bundledEarScript();
        if (Files.isExecutable(py) && bundled != null && Files.isRegularFile(bundled))
            script = bundled;
        if (envScript != null && !envScript.isBlank()) script = Paths.get(envScript);
        if (!Files.isExecutable(py) || !Files.isRegularFile(script)) return null;
        return new VaaniDaemon(py.toString(), script.toString());
    }

    private static Path bundledEarScript() {
        try {
            java.io.File jar = new java.io.File(
                    VaaniDaemon.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path next = jar.getParentFile().toPath().resolve("vaani_ear.py");
            if (Files.isRegularFile(next)) return next;
        } catch (Exception ignored) {}
        Path cwd = Paths.get("scripts", "vaani_ear.py");
        return Files.isRegularFile(cwd) ? cwd : null;
    }

    /** last advertised engines (empty until the daemon has been started). Does not spawn the process. */
    String engines() { return engines; }

    /** Transcribe a WAV. {@code mode} is {@code wake} (fast), {@code stream}, or {@code cmd}. "" on failure. */
    String stt(Path wav, String mode) {
        return sttHit(wav, mode).text;
    }

    String wakeKws(Path wav) {
        return rpc("wake", wav, "", null, 0, null, false).text;
    }

    String turn(String text, int silenceMs) {
        return rpc("turn", null, "", text, silenceMs, null, false).text;
    }

    SttHit pcm(byte[] pcm16le, boolean reset) {
        if (reset) return rpc("pcm", null, "", null, 0, null, true);
        if (pcm16le == null || pcm16le.length == 0) return SttHit.NONE;
        String b64 = java.util.Base64.getEncoder().encodeToString(pcm16le);
        return rpc("pcm", null, "", null, 0, b64, false);
    }

    SttHit sttHit(Path wav, String mode) {
        return rpc("stt", wav, mode == null ? "cmd" : mode, null, 0, null, false);
    }

    private SttHit rpc(String op, Path wav, String mode, String text, int silenceMs,
                       String b64, boolean reset) {
        if ("stt".equals(op) || "wake".equals(op)) {
            if (wav == null || !Files.exists(wav)) return SttHit.NONE;
        }
        synchronized (lock) {
            try {
                if (!ensure()) return SttHit.NONE;
                lastUseMs = System.currentTimeMillis();   // real transcription -> keep the model warm through the turn
                StringBuilder req = new StringBuilder("{\"op\":\"").append(esc(op)).append('"');
                if (wav != null) req.append(",\"wav\":\"").append(esc(wav.toString())).append('"');
                if (mode != null && !mode.isEmpty()) req.append(",\"mode\":\"").append(esc(mode)).append('"');
                if (text != null) req.append(",\"text\":\"").append(esc(text)).append('"');
                if (silenceMs > 0) req.append(",\"silence_ms\":").append(silenceMs);
                if (b64 != null) req.append(",\"b64\":\"").append(b64).append('"');
                if (reset) req.append(",\"reset\":true");
                req.append('}');
                in.write(req.toString()); in.write("\n"); in.flush();
                long deadline = System.currentTimeMillis() + REQ_TIMEOUT_MS;
                String line;
                while ((line = readLineTimed(out, deadline)) != null) {
                    if (line.startsWith("OK")) return parseOk(line);
                    if (line.startsWith("ERR")) return SttHit.NONE;
                }
                kill();   // EOF (crash) or timeout (wedge): drop the process, degrade, retry next call
                return SttHit.NONE;
            } catch (Exception e) {
                kill();
                return SttHit.NONE;
            }
        }
    }

    static SttHit parseOk(String line) {
        String rest = line.length() > 2 ? line.substring(2).strip() : "";
        double c = -1;
        int i = rest.lastIndexOf(" |c=");
        if (i >= 0) {
            try { c = Double.parseDouble(rest.substring(i + 4).trim()); }
            catch (Exception ignored) {}
            rest = rest.substring(0, i).strip();
        }
        return new SttHit(SpeechToText.clean(rest), c);
    }

    private boolean ensure() {
        if (proc != null && proc.isAlive()) return true;
        kill();
        try {
            Process p = new ProcessBuilder(py, script)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            BufferedReader o = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter i = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
            long deadline = System.currentTimeMillis() + READY_TIMEOUT_MS;
            String line;
            while ((line = readLineTimed(o, deadline)) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroyForcibly(); return false; }   // never announced READY (crash or hang)
            String listed = line.length() > 5 ? line.substring(5).strip() : "";
            if (listed.isEmpty() || "none".equalsIgnoreCase(listed)) { p.destroy(); return false; }
            proc = p; in = i; out = o; engines = listed;
            lastUseMs = System.currentTimeMillis();   // Lifecycle's idle tick releases the ~0.3-0.5 GB after real idle
            return true;
        } catch (Exception e) {
            kill();
            return false;
        }
    }

    void kill() {
        if (proc != null) { try { proc.destroyForcibly(); } catch (Exception ignored) {} }
        proc = null; in = null; out = null;
    }

    /** Permanent teardown (app quit): drop the process for good. Idempotent. Called by Lifecycle at exit. */
    void shutdown() { synchronized (lock) { kill(); } }

    /**
     * Release the resident STT model if it is STILL idle. Lifecycle's tick decides when to ask; the re-check happens
     * here under {@code lock}, so a call that was running when the tick fired (and just bumped lastUseMs) is never
     * killed out from under. ensure() respawns it on the next utterance.
     */
    void reapIfIdle() {
        synchronized (lock) {
            if (IDLE_MS > 0 && proc != null && proc.isAlive() && System.currentTimeMillis() - lastUseMs > IDLE_MS)
                kill();   // idle too long -> free the model; next rpc's ensure() brings it back
        }
    }

    /**
     * Read one '\n'-terminated line, giving up at {@code deadlineMs}. Returns null on EOF (the
     * child died) OR timeout (the child is alive but wedged) — the caller treats both the same:
     * kill and degrade. Reads a char only when the stream is ready, so it never blocks past the
     * deadline; the char-at-a-time loop leaves any trailing bytes untouched for the next read.
     */
    private static String readLineTimed(BufferedReader r, long deadlineMs) throws java.io.IOException {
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

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
