import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * VaaniAec - WebRTC echo cancel (primary DSP). Always started; Java NLMS is only
 * used while this process is coming up or if install/import fails.
 *
 * Persistent process, 16 kHz PCM frames over stdin/stdout (not WAV files).
 * Home: {@code ~/vyom-aec} via {@code scripts/setup-vaani-aec.sh}, or auto-install.
 */
final class VaaniAec {

    static final VaaniAec I = new VaaniAec();

    private Process proc;
    private OutputStream in;
    private InputStream out;
    private volatile String engine = "";
    private volatile boolean starting;
    private final Object lock = new Object();
    private final Object startLock = new Object();

    private VaaniAec() {
        // Lifecycle (the one owner of WHEN) stops the echo canceller at exit; this class keeps start/kill.
        final VaaniAec self = this;
        Lifecycle.resource("voice.aec", Lifecycle.Kind.VOICE, "WebRTC echo cancel: started with voice, stopped at exit")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.live(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = self.proc; return p != null && p.isAlive(); } })
            .stop(new Runnable() { public void run() { self.kill(); } })
            .register();
    }

    String engine() { return engine.isBlank() ? (starting ? "webrtc-installing" : "") : engine; }
    boolean live() { return proc != null && proc.isAlive() && !engine.isBlank() && !engine.startsWith("none"); }

    /** kick install + spawn (non-blocking). Call from TTS warmup. */
    void start() {
        synchronized (startLock) {
            if (live() || starting) return;
            starting = true;
        }
        new Thread(this::boot, "vaani-aec-boot").start();
    }

    boolean clean(byte[] near, int nNear, byte[] far) {
        if (near == null || nNear < 2) return false;
        synchronized (lock) {
            if (!live()) return false;
            try {
                writeI32(in, nNear);
                in.write(near, 0, nNear);
                int nf = far == null ? 0 : far.length;
                writeI32(in, nf);
                if (nf > 0) in.write(far, 0, nf);
                in.flush();
                int nout = readI32(out);
                if (nout < 0 || nout > 64_000) { kill(); return false; }
                if (nout == 0) return true;
                byte[] got = out.readNBytes(nout);
                if (got.length != nout) { kill(); return false; }
                int copy = Math.min(nNear, got.length);
                System.arraycopy(got, 0, near, 0, copy);
                return copy == nNear;
            } catch (Exception e) {
                kill();
                start();
                return false;
            }
        }
    }

    private void boot() {
        try {
            Path home = Paths.get(System.getProperty("user.home"), "ALPHAP", "ultron", "runtime", "vyom-aec");
            String envHome = Env.get("VYOM_AEC_HOME");
            if (envHome != null && !envHome.isBlank()) home = Paths.get(envHome);
            Files.createDirectories(home);
            Path script = home.resolve("vaani_aec.py");
            Path py = home.resolve("bin").resolve("python");
            if (Files.isExecutable(Paths.get(home.toString(), "bin", "python3")))
                py = home.resolve("bin").resolve("python3");
            Path src = bundledScript();
            if (src != null && Files.isRegularFile(src))
                Files.copy(src, script, StandardCopyOption.REPLACE_EXISTING);
            if (!Files.isRegularFile(script) && src == null) {
                starting = false;
                return;
            }
            if (!Files.isExecutable(py) || !importOk(py)) {
                if (!allowInstall() || !install(home, script)) {
                    starting = false;
                    engine = "";
                    return;
                }
                py = home.resolve("bin").resolve("python");
                if (!Files.isExecutable(py)) py = home.resolve("bin").resolve("python3");
            }
            spawn(py.toString(), script.toString());
        } catch (Exception e) {
            engine = "";
        } finally {
            starting = false;
        }
    }

    private static boolean allowInstall() {
        if ("0".equals(Env.get("VYOM_AEC_AUTO"))) return false;
        String cmd = System.getProperty("sun.java.command", "");
        return cmd == null || !cmd.contains("Tests");
    }

    private boolean install(Path home, Path script) {
        try {
            String py3 = python3();
            if (py3 == null) return false;
            System.out.println("vaani: installing WebRTC AEC into " + home);
            Process venv = new ProcessBuilder(py3, "-m", "venv", home.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!venv.waitFor(120, java.util.concurrent.TimeUnit.SECONDS) || venv.exitValue() != 0)
                return false;
            Path pip = home.resolve("bin").resolve("pip");
            if (!Files.isExecutable(pip)) pip = home.resolve("bin").resolve("pip3");
            Process inst = new ProcessBuilder(pip.toString(), "install", "-q", "webrtc-audio-processing")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!inst.waitFor(180, java.util.concurrent.TimeUnit.SECONDS) || inst.exitValue() != 0)
                return false;
            return Files.isRegularFile(script);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean importOk(Path py) {
        try {
            Process p = new ProcessBuilder(py.toString(), "-c", "import webrtc_audio_processing")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            return p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void spawn(String py, String script) {
        synchronized (lock) {
            kill();
            try {
                Process p = new ProcessBuilder(py, script)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                InputStream o = p.getInputStream();
                OutputStream i = p.getOutputStream();
                String line = readLine(o);
                if (line == null || !line.startsWith("READY")) { p.destroy(); return; }
                String listed = line.length() > 5 ? line.substring(5).strip() : "";
                if (listed.isEmpty() || listed.toLowerCase().startsWith("none")) {
                    p.destroy();
                    engine = "";
                    return;
                }
                proc = p; in = i; out = o; engine = listed.split(" ")[0];
                System.out.println("vaani: AEC " + engine);
            } catch (Exception e) {
                kill();
            }
        }
    }

    void kill() {
        if (proc != null) { try { proc.destroyForcibly(); } catch (Exception ignored) {} }
        proc = null; in = null; out = null;
        // keep engine name empty so VoiceDsp falls back until respawn
        engine = "";
    }

    private static Path bundledScript() {
        String env = Env.get("VYOM_AEC_SCRIPT");
        if (env != null && !env.isBlank()) {
            Path p = Paths.get(env);
            if (Files.isRegularFile(p)) return p;
        }
        try {
            File jar = new File(VaaniAec.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path next = jar.getParentFile().toPath().resolve("vaani_aec.py");
            if (Files.isRegularFile(next)) return next;
            Path scripts = jar.getParentFile().toPath().resolve("scripts").resolve("vaani_aec.py");
            if (Files.isRegularFile(scripts)) return scripts;
        } catch (Exception ignored) {}
        Path repo = Paths.get("scripts", "vaani_aec.py");
        if (Files.isRegularFile(repo)) return repo;
        Path abs = Paths.get(System.getProperty("user.dir"), "scripts", "vaani_aec.py");
        return Files.isRegularFile(abs) ? abs : null;
    }

    private static String python3() {
        String env = Env.get("PYTHON");
        if (env != null && !env.isBlank()) return env;
        for (String c : new String[]{"python3", "python"}) {
            try {
                Process p = new ProcessBuilder("which", c).redirectErrorStream(true).start();
                if (p.waitFor() == 0) return c;
            } catch (Exception ignored) {}
        }
        for (String p : new String[]{"/usr/bin/python3", "/opt/homebrew/bin/python3", "/usr/local/bin/python3"})
            if (Files.isExecutable(Paths.get(p))) return p;
        return null;
    }

    private static void writeI32(OutputStream o, int v) throws Exception {
        o.write(v & 0xff);
        o.write((v >> 8) & 0xff);
        o.write((v >> 16) & 0xff);
        o.write((v >> 24) & 0xff);
    }

    private static int readI32(InputStream in) throws Exception {
        int b0 = in.read(), b1 = in.read(), b2 = in.read(), b3 = in.read();
        if (b0 < 0 || b1 < 0 || b2 < 0 || b3 < 0) return -1;
        return (b0 & 0xff) | ((b1 & 0xff) << 8) | ((b2 & 0xff) << 16) | ((b3 & 0xff) << 24);
    }

    private static String readLine(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
        }
        return sb.length() == 0 && c < 0 ? null : sb.toString();
    }
}
