import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * The user's order: Vyom leaves NOTHING running, however it dies. END-TO-END: a child "app" JVM spawns helpers and
 * starts the real guardian, then is SIGKILLed (force quit — no in-JVM cleanup can run): the guardian stops every
 * helper, deletes its snapshot, and touches nothing else. The guardian script never kills a reused pid (start time
 * re-checked). The boot sweep stops what a dead session left. Orphan-helper recognition is a pure truth table.
 * No lambdas; helpers take parameters.
 */
public class VyomGuardianTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static Process sleeper(int secs) {
        try { return new ProcessBuilder("sleep", String.valueOf(secs)).start(); } catch (Exception e) { throw new RuntimeException(e); }
    }
    static boolean deadWithin(long pid, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (!ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) return true;
            try { Thread.sleep(100); } catch (InterruptedException e) { return false; }
        }
        return false;
    }
    static long startSec(Process p) { return p.toHandle().info().startInstant().get().getEpochSecond(); }

    public static void orphan_helper_recognition() {
        check("guardian: an orphaned Kokoro daemon is Vyom's", VyomGuardian.isOrphanedVyomHelper(1, "/Users/x/vyom-voice/bin/python kokoro_daemon.py"));
        check("guardian: an orphaned Ollama model runner (server gone) is swept",
                VyomGuardian.isOrphanedVyomHelper(1, "/opt/homebrew/Cellar/ollama/0.32.5/libexec/lib/ollama/llama-server --model x"));
        check("guardian: a Vyom-path whisper is Vyom's", VyomGuardian.isOrphanedVyomHelper(1, "/Users/y/ALPHAP/ultron/runtime/whisper/bin/whisper-cli -m m"));
        check("guardian: a helper that still HAS a live parent is never swept", !VyomGuardian.isOrphanedVyomHelper(4242, "python kokoro_daemon.py"));
        check("guardian: the headless learner JVM is never swept", !VyomGuardian.isOrphanedVyomHelper(1, "/usr/bin/java -cp /Users/y/ALPHAP/ultron/build VyomLearn"));
        check("guardian: the app itself is never swept", !VyomGuardian.isOrphanedVyomHelper(1, "/Applications/Vyom.app/Contents/MacOS/Vyom"));
        check("guardian: an unrelated user program is never swept", !VyomGuardian.isOrphanedVyomHelper(1, "/usr/bin/python3 my_script.py"));
        check("guardian: someone else's whisper is never swept", !VyomGuardian.isOrphanedVyomHelper(1, "/opt/homebrew/bin/whisper-cli -m x"));
    }

    /** Child "app": spawn two helpers, start the REAL guardian, print the pids, then wait to be force-killed. */
    public static final class AppChild {
        public static void main(String[] args) throws Exception {
            Process a = new ProcessBuilder("sleep", "300").start();
            Process b = new ProcessBuilder("sh", "-c", "sleep 300 & wait").start();
            Thread.sleep(300);
            VyomGuardian.start();
            VyomGuardian.writeSnapshot();
            StringBuilder pids = new StringBuilder("PIDS " + a.pid() + " " + b.pid());
            for (ProcessHandle h : (Iterable<ProcessHandle>) b.descendants()::iterator) pids.append(' ').append(h.pid());
            System.out.println(pids);
            System.out.flush();
            Thread.sleep(120_000);
        }
    }

    public static void force_quit_stops_everything_the_app_ran() throws Exception {
        Path ws = Files.createTempDirectory("vyom-guardian-ws");
        Process bystander = sleeper(300);          // NOT the app's: must survive
        Process child = null;
        String[] pids = new String[0];
        try {
            ProcessBuilder pb = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                    System.getProperty("java.class.path"), "VyomGuardianTests$AppChild");
            pb.environment().put("VYOM_WORKSPACE", ws.toString());
            pb.environment().put("VYOM_GUARDIAN", "1");
            pb.environment().put("VYOM_OWN_OLLAMA", "0");   // never touch the real Ollama in a test
            pb.environment().put("VYOM_OWNED_LEDGER", ws.resolve("owned.tsv").toString());
            TestRunner.childEnv(pb);
            pb.redirectErrorStream(true);
            child = pb.start();
            BufferedReader out = new BufferedReader(new InputStreamReader(child.getInputStream()));
            String line;
            while ((line = out.readLine()) != null) if (line.startsWith("PIDS ")) { pids = line.substring(5).trim().split(" "); break; }
            check("guardian E2E: the app ran helpers (" + pids.length + " pids)", pids.length >= 3);
            child.destroyForcibly();                // FORCE QUIT: SIGKILL, no cleanup can run in the app
            child.waitFor(10, TimeUnit.SECONDS);
            boolean allDead = pids.length > 0;
            for (String p : pids) allDead &= deadWithin(Long.parseLong(p), 8000);
            check("guardian E2E: after a FORCE QUIT every helper the app ran is stopped", allDead);
            check("guardian E2E: a process the app didn't run is untouched", bystander.isAlive());
            boolean snapGone = true;
            try (var fs = Files.list(ws.resolve("run"))) {
                for (Path f : (Iterable<Path>) fs::iterator) if (f.getFileName().toString().startsWith("children-")) snapGone = false;
            }
            check("guardian E2E: the guardian cleans up its snapshot and exits", snapGone);
        } finally {
            if (child != null) child.destroyForcibly();
            for (String p : pids) ProcessHandle.of(Long.parseLong(p)).ifPresent(ProcessHandle::destroyForcibly);
            bystander.destroyForcibly();
        }
    }

    public static void guardian_never_kills_a_reused_pid() throws Exception {
        Path dir = Files.createTempDirectory("vyom-guardian-reuse");
        Process deadApp = sleeper(0); deadApp.waitFor(5, TimeUnit.SECONDS);   // an "app" that is already gone
        Process same = sleeper(300), reused = sleeper(300);
        try {
            Path snap = dir.resolve("children-x.tsv");
            Files.writeString(snap, "app\t" + deadApp.pid() + "\n"
                    + same.pid() + "\t" + startSec(same) + "\tsleep\n"
                    + reused.pid() + "\t" + (startSec(reused) - 3600) + "\tsleep\n");   // recorded an hour earlier → a different process now
            Path script = dir.resolve("g.sh");
            Files.writeString(script, VyomGuardian.SCRIPT);
            Process g = new ProcessBuilder("/bin/sh", script.toString(), String.valueOf(deadApp.pid()), snap.toString(), "0", "11434").start();
            check("guardian script: exits on its own after the sweep", g.waitFor(15, TimeUnit.SECONDS));
            check("guardian script: stops the recorded process whose start time matches", deadWithin(same.pid(), 4000));
            check("guardian script: NEVER stops a pid whose start time doesn't match (pid reuse)", reused.isAlive());
            check("guardian script: removes the snapshot", !Files.exists(snap));
        } finally { same.destroyForcibly(); reused.destroyForcibly(); }
    }

    public static void boot_sweep_stops_what_a_dead_session_left() throws Exception {
        Path ws = Files.createTempDirectory("vyom-guardian-boot");
        String prevWs = System.getProperty("VYOM_WORKSPACE"), prevG = System.getProperty("VYOM_GUARDIAN");
        Process deadApp = sleeper(0); deadApp.waitFor(5, TimeUnit.SECONDS);
        Process leftover = sleeper(300), stranger = sleeper(300);
        try {
            System.setProperty("VYOM_WORKSPACE", ws.toString());
            System.setProperty("VYOM_GUARDIAN", "1");
            Files.createDirectories(VyomGuardian.runDir());
            Files.writeString(VyomGuardian.snapshotFile(deadApp.pid()), "app\t" + deadApp.pid() + "\n"
                    + leftover.pid() + "\t" + startSec(leftover) + "\tsleep\n");
            java.util.List<String> stopped = VyomGuardian.sweepDeadSnapshots();
            check("boot sweep: a process a dead session left running is stopped (" + stopped + ")", deadWithin(leftover.pid(), 4000));
            check("boot sweep: …and the dead session's snapshot is removed", !Files.exists(VyomGuardian.snapshotFile(deadApp.pid())));
            check("boot sweep: a process no session recorded is untouched", stranger.isAlive());
        } finally {
            if (prevWs == null) System.clearProperty("VYOM_WORKSPACE"); else System.setProperty("VYOM_WORKSPACE", prevWs);
            if (prevG == null) System.clearProperty("VYOM_GUARDIAN"); else System.setProperty("VYOM_GUARDIAN", prevG);
            leftover.destroyForcibly(); stranger.destroyForcibly();
        }
    }

    public static void ollama_takeover_is_safe_by_construction() {
        String prev = System.getProperty("VYOM_OLLAMA_URL");
        try {
            System.setProperty("VYOM_OLLAMA_URL", "http://10.0.0.5:11434");
            check("takeover: a remote/custom Ollama is never taken over", !OllamaManager.localDefault());
            System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:18999");
            check("takeover: a non-default port (a test/private server) is never taken over", !OllamaManager.localDefault());
            System.clearProperty("VYOM_OLLAMA_URL");
            check("takeover: this machine's default Ollama address qualifies", OllamaManager.localDefault());
        } finally { if (prev == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prev); }
        String prevOwn = System.getProperty("VYOM_OWN_OLLAMA");
        try {
            System.setProperty("VYOM_OWN_OLLAMA", "0");
            check("takeover: VYOM_OWN_OLLAMA=0 → never takes over", !new OllamaManager().takeOverExternal("/opt/homebrew/bin/ollama"));
            System.setProperty("VYOM_OWN_OLLAMA", "1");
            check("takeover: no ollama binary to restart with → never stops the running one", !new OllamaManager().takeOverExternal(null));
        } finally { if (prevOwn == null) System.clearProperty("VYOM_OWN_OLLAMA"); else System.setProperty("VYOM_OWN_OLLAMA", prevOwn); }
    }
}
