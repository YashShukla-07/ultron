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

    private VaaniDaemon(String py, String script) {
        this.py = py; this.script = script;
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
                StringBuilder req = new StringBuilder("{\"op\":\"").append(esc(op)).append('"');
                if (wav != null) req.append(",\"wav\":\"").append(esc(wav.toString())).append('"');
                if (mode != null && !mode.isEmpty()) req.append(",\"mode\":\"").append(esc(mode)).append('"');
                if (text != null) req.append(",\"text\":\"").append(esc(text)).append('"');
                if (silenceMs > 0) req.append(",\"silence_ms\":").append(silenceMs);
                if (b64 != null) req.append(",\"b64\":\"").append(b64).append('"');
                if (reset) req.append(",\"reset\":true");
                req.append('}');
                in.write(req.toString()); in.write("\n"); in.flush();
                String line;
                while ((line = out.readLine()) != null) {
                    if (line.startsWith("OK")) return parseOk(line);
                    if (line.startsWith("ERR")) return SttHit.NONE;
                }
                kill();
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
            String line;
            while ((line = o.readLine()) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroy(); return false; }
            String listed = line.length() > 5 ? line.substring(5).strip() : "";
            if (listed.isEmpty() || "none".equalsIgnoreCase(listed)) { p.destroy(); return false; }
            proc = p; in = i; out = o; engines = listed;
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

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
