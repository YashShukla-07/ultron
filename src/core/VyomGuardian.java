import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * VyomGuardian — Vyom leaves NOTHING running behind it, however it dies.
 *
 * <p><b>Guardian (force quit / crash / kill -9):</b> a tiny {@code /bin/sh} watcher (~1 MB, not a second JVM) that
 * outlives the app. While the app runs, a Lifecycle duty writes a snapshot of every process Vyom has spawned
 * (pid + start time + command) every {@value #SNAPSHOT_MS} ms. The moment the app is gone — clean quit, crash, Force
 * Quit or SIGKILL, when no in-JVM cleanup can run — the guardian stops every snapshotted process that is still the
 * SAME process (start time re-checked, so a reused pid is never touched), plus, when Vyom owns Ollama
 * ({@link #ownOllama()}), the Ollama server on Vyom's port and its model runners. Then it exits.
 *
 * <p><b>Boot sweep:</b> on every GUI start, before anything launches: (1) a previous session's snapshot whose app is
 * dead (its guardian never ran — e.g. it was killed too) is swept the same way; (2) orphaned Vyom helpers from older
 * sessions — parent is launchd, command line clearly Vyom's (kokoro / vaani / vyom-aec / OCR / Vyom-path whisper /
 * colibri, or an Ollama model runner whose server is gone) — are stopped. Java processes (the app itself, the
 * headless learner) are never swept.
 *
 * <p>Reversible: VYOM_GUARDIAN=0 disables both. VYOM_OWN_OLLAMA=0 keeps Vyom's hands off an Ollama it didn't start.
 */
public final class VyomGuardian {
    private VyomGuardian() {}

    static final long SNAPSHOT_MS = 2_000;
    private static volatile Process guardian;
    private static volatile boolean started;

    static boolean enabled() { return flag("VYOM_GUARDIAN", true); }

    /** Does Vyom own Ollama (start it fresh with its own settings, stop it at quit / force-quit)? The user's order
     *  (2026-10-12): yes by default. VYOM_OWN_OLLAMA=0 restores "never touch an Ollama Vyom didn't start". */
    public static boolean ownOllama() { return flag("VYOM_OWN_OLLAMA", true); }

    static Path runDir() { return Paths.get(AppDirs.workspace(), "run"); }
    static Path snapshotFile(long appPid) { return runDir().resolve("children-" + appPid + ".tsv"); }

    // ------------------------------------------------------------------ guardian

    /** Start the guardian for THIS app process (once). Never throws. */
    public static synchronized void start() {
        if (started || !enabled()) return;
        started = true;
        try {
            long me = ProcessHandle.current().pid();
            Files.createDirectories(runDir());
            Path script = runDir().resolve("vyom-guardian.sh");
            AppDirs.writeAtomic(script, SCRIPT);
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", script.toString(), String.valueOf(me),
                    snapshotFile(me).toString(), ownOllama() ? "1" : "0", String.valueOf(ollamaPort()));
            pb.redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null")));
            java.io.File log = runDir().resolve("guardian.log").toFile();
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log));
            pb.redirectError(ProcessBuilder.Redirect.appendTo(log));
            guardian = pb.start();
            writeSnapshot();
            Lifecycle.every("guardian-snapshot", SNAPSHOT_MS, SNAPSHOT_MS, new Runnable() { public void run() { writeSnapshot(); } });
            Lifecycle.resource("guardian", Lifecycle.Kind.PROCESS,
                    "stops every Vyom server/helper (and Vyom's Ollama) the moment the app dies — even on force quit")
                .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process g = guardian; return g != null && g.isAlive(); } })
                .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return false; } })   // never stopped by us: it must outlive the app
                .detail(new java.util.function.Supplier<String>() { public String get() {
                    return "watching pid " + me + (ownOllama() ? " · owns Ollama" : ""); } })
                .register();
            System.out.println("GUARDIAN watching pid " + me + " (pid " + guardian.pid() + ")");
        } catch (Throwable t) {
            Fault.note("guardian", t);
        }
    }

    /** Write the snapshot of every process this app has spawned, except the guardian itself. Atomic. */
    static void writeSnapshot() {
        try {
            long me = ProcessHandle.current().pid();
            Process g = guardian;
            java.util.Set<Long> skip = new java.util.HashSet<>();
            if (g != null) { skip.add(g.pid()); g.descendants().forEach(h -> skip.add(h.pid())); }
            StringBuilder sb = new StringBuilder("app\t" + me + "\n");
            ProcessHandle.current().descendants().forEach(h -> {
                if (skip.contains(h.pid())) return;
                Optional<Instant> st = h.info().startInstant();
                if (st.isEmpty()) return;
                sb.append(h.pid()).append('\t').append(st.get().getEpochSecond()).append('\t')
                  .append(h.info().command().orElse("?").replace('\t', ' ')).append('\n');
            });
            AppDirs.writeAtomic(snapshotFile(me), sb.toString());
        } catch (Throwable ignored) {}
    }

    /** Ollama's port from VYOM_OLLAMA_URL (default 11434). */
    static int ollamaPort() {
        try { int p = java.net.URI.create(OllamaManager.base()).getPort(); return p > 0 ? p : 11434; }
        catch (Exception e) { return 11434; }
    }

    // ------------------------------------------------------------------ boot sweep

    /** Stop everything a previous Vyom session left running. Returns a short report of what was stopped. */
    public static String bootSweep() {
        if (!enabled()) return "";
        List<String> stopped = new ArrayList<>();
        stopped.addAll(sweepDeadSnapshots());
        stopped.addAll(sweepOrphanedHelpers());
        String report = stopped.isEmpty() ? "" : "stopped leftovers from an earlier session: " + String.join(", ", stopped);
        if (!report.isEmpty()) System.out.println("LIFECYCLE boot sweep " + report);
        return report;
    }

    /** (1) Previous sessions' snapshots whose app is dead (their guardian never ran): stop each still-same process. */
    static List<String> sweepDeadSnapshots() {
        List<String> stopped = new ArrayList<>();
        long me = ProcessHandle.current().pid();
        try {
            if (Files.isDirectory(runDir())) {
                try (var files = Files.list(runDir())) {
                    for (Path f : (Iterable<Path>) files::iterator) {
                        String n = f.getFileName().toString();
                        if (!n.startsWith("children-") || !n.endsWith(".tsv")) continue;
                        long app;
                        try { app = Long.parseLong(n.substring(9, n.length() - 4)); } catch (Exception e) { continue; }
                        if (app == me || ProcessHandle.of(app).map(ProcessHandle::isAlive).orElse(false)) continue;
                        for (String line : Files.readAllLines(f)) {
                            String[] p = line.split("\t", -1);
                            if (p.length < 3 || p[0].equals("app")) continue;
                            try {
                                long pid = Long.parseLong(p[0]), st = Long.parseLong(p[1]);
                                Optional<ProcessHandle> h = ProcessHandle.of(pid);
                                if (h.isPresent() && sameStart(h.get(), st)) { String l = label(h.get(), pid); if (stop(h.get())) stopped.add(l); }
                            } catch (NumberFormatException ignored) {}
                        }
                        Files.deleteIfExists(f);
                    }
                }
            }
        } catch (Throwable t) { Fault.note("guardian-boot-sweep", t); }
        return stopped;
    }

    /** (2) Orphaned Vyom helpers from any older session (parent = launchd, command line clearly Vyom's). */
    static List<String> sweepOrphanedHelpers() {
        List<String> stopped = new ArrayList<>();
        long me = ProcessHandle.current().pid();
        try {
            ProcessHandle.allProcesses().forEach(h -> {
                if (h.pid() == me) return;
                long ppid = h.parent().map(ProcessHandle::pid).orElse(1L);
                String cmd = h.info().commandLine().orElse(h.info().command().orElse(""));
                if (isOrphanedVyomHelper(ppid, cmd)) { String l = label(h, h.pid()); if (stop(h)) stopped.add(l); }
            });
        } catch (Throwable t) { Fault.note("guardian-boot-sweep", t); }
        return stopped;
    }

    /** Is this an orphaned (parent = launchd) helper that clearly belongs to Vyom? Pure — unit-tested. Java processes
     *  (the app, the headless learner) and the guardian scripts are never matched. */
    static boolean isOrphanedVyomHelper(long ppid, String commandLine) {
        if (ppid != 1 || commandLine == null || commandLine.isBlank()) return false;
        String c = commandLine;
        String exe = c.split(" ", 2)[0];
        if (exe.endsWith("/java") || exe.equals("java") || exe.endsWith("/Vyom") || c.contains("vyom-guardian.sh")) return false;
        if (c.contains("lib/ollama/llama-server") || c.contains("ollama runner")) return true;   // a model runner whose server is gone
        return c.contains("kokoro_daemon") || c.contains("vaani_ear") || c.contains("vaani_aec") || c.contains("vyom-aec")
            || c.contains("ocr_vision") || c.contains("colibri.sh") || c.contains("coli serve")
            || (c.contains("whisper") && (c.contains("/ALPHAP/ultron/") || c.contains("/Vyom.app/")));
    }

    static boolean sameStart(ProcessHandle h, long startEpochSec) {
        Optional<Instant> st = h.info().startInstant();
        return h.isAlive() && st.isPresent() && Math.abs(st.get().getEpochSecond() - startEpochSec) <= 2;
    }

    /** SIGTERM, wait up to 3 s, then SIGKILL. True if it is gone. */
    static boolean stop(ProcessHandle h) {
        try {
            if (!h.isAlive()) return false;
            h.destroy();
            try { h.onExit().get(3, java.util.concurrent.TimeUnit.SECONDS); }
            catch (Exception notYet) { h.destroyForcibly(); h.onExit().get(2, java.util.concurrent.TimeUnit.SECONDS); }
            return !h.isAlive();
        } catch (Throwable t) { return !h.isAlive(); }
    }

    private static String label(ProcessHandle h, long pid) {
        String c = h.info().command().orElse("?");
        int s = c.lastIndexOf('/');
        return (s >= 0 ? c.substring(s + 1) : c) + "(" + pid + ")";
    }

    private static boolean flag(String name, boolean dflt) {
        String v = Env.get(name);
        if (v == null || v.isBlank()) return dflt;
        v = v.trim().toLowerCase();
        if (v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no")) return false;
        if (v.equals("1") || v.equals("true") || v.equals("on") || v.equals("yes")) return true;
        return dflt;
    }

    /** The guardian. Args: app pid, snapshot file, own-ollama (1/0), ollama port. POSIX sh + macOS tools only. */
    static final String SCRIPT = String.join("\n",
        "#!/bin/sh",
        "# Vyom guardian - written by VyomGuardian.java; outlives the app and stops what it left running.",
        "APP=\"$1\"; SNAP=\"$2\"; OWN_OLLAMA=\"$3\"; PORT=\"$4\"; TAB=\"$(printf '\\t')\"",
        "while kill -0 \"$APP\" 2>/dev/null; do sleep 1; done",
        "sleep 1   # a clean quit has already run its own cleanup; this sweeps whatever is left",
        "start_of() { L=$(ps -o lstart= -p \"$1\" 2>/dev/null | sed 's/ *$//'); [ -n \"$L\" ] && LC_ALL=C date -j -f '%a %b %e %T %Y' \"$L\" +%s 2>/dev/null; }",
        "V=\"\"",
        "if [ -f \"$SNAP\" ]; then",
        "  while IFS=\"$TAB\" read -r pid st cmd; do",
        "    case \"$pid\" in ''|app) continue;; esac",
        "    s=$(start_of \"$pid\"); [ -z \"$s\" ] && continue",
        "    d=$((s - st)); [ \"$d\" -lt 0 ] && d=$((-d))",
        "    [ \"$d\" -le 2 ] && V=\"$V $pid\"   # same process (start time matches) - a reused pid is never touched",
        "  done < \"$SNAP\"",
        "fi",
        "if [ \"$OWN_OLLAMA\" = 1 ]; then",
        "  for p in $(lsof -nP -iTCP:\"$PORT\" -sTCP:LISTEN -t 2>/dev/null); do",
        "    case \"$(ps -o comm= -p \"$p\" 2>/dev/null)\" in *ollama*) V=\"$V $p $(pgrep -P \"$p\" | tr '\\n' ' ')\";; esac",
        "  done",
        "fi",
        "V=$(for p in $V; do echo \"$p\"; done | sort -u | tr '\\n' ' ')   # one entry per pid",
        "rm -f \"$SNAP\"",
        "[ -z \"$(echo $V)\" ] && exit 0",
        "echo \"$(date '+%F %T') app $APP gone - stopping:$V\"",
        "kill -TERM $V 2>/dev/null",
        "i=0; while [ $i -lt 10 ]; do A=\"\"; for p in $V; do kill -0 \"$p\" 2>/dev/null && A=\"$A $p\"; done; [ -z \"$A\" ] && break; sleep 0.5; i=$((i+1)); done",
        "[ -n \"$A\" ] && kill -KILL $A 2>/dev/null && echo \"$(date '+%F %T') force-stopped:$A\"",
        "exit 0",
        "");
}
