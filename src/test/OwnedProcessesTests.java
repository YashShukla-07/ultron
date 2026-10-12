import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;

/**
 * Orphan reclaim — why a Vyom-started ollama ran for days and degraded ~5x: ownership lived only in the JVM, so a
 * hard kill (run.sh's old `kill -9`, a crash) erased it and every later Vyom treated the server as the user's. Now
 * OwnedProcesses persists (pid, start time, executable); the next Vyom re-adopts ONLY a process matching all three.
 * END-TO-END: a child JVM adopts a real process and is SIGKILLed (no cleanup runs); a fresh manager reclaims and
 * stops it — while a process it never started is never touched, and a reused/tampered record is rejected.
 * No lambdas; every helper takes a parameter (TestRunner invokes every static zero-arg method).
 */
public class OwnedProcessesTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static Process sleeper(int secs) {
        try { return new ProcessBuilder("sleep", String.valueOf(secs)).start(); } catch (Exception e) { throw new RuntimeException(e); }
    }
    static boolean deadWithin(long pid, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            java.util.Optional<ProcessHandle> h = ProcessHandle.of(pid);
            if (h.isEmpty() || !h.get().isAlive()) return true;
            try { Thread.sleep(50); } catch (InterruptedException e) { return false; }
        }
        return false;
    }
    static boolean hasEntry(String name) {
        for (OwnedProcesses.Entry e : OwnedProcesses.read()) if (e.name().equals(name)) return true;
        return false;
    }

    public static void record_recover_forget_and_safety() {
        Process p = sleeper(60);
        try {
            OwnedProcesses.record("t.engine", p.toHandle());
            check("owned: a started process is recorded", hasEntry("t.engine"));
            java.util.Optional<ProcessHandle> r = OwnedProcesses.recover("t.engine");
            check("owned: the same live process (pid + start time + executable) is recovered", r.isPresent() && r.get().pid() == p.pid());

            // pid reuse / tampering: same pid, different start time -> never ours, and the stale record is dropped
            OwnedProcesses.forget("t.engine");
            OwnedProcesses.Entry real = new OwnedProcesses.Entry("t.engine", p.pid(),
                    p.toHandle().info().startInstant().get().toEpochMilli() - 60_000, p.toHandle().info().command().get());
            check("owned: a record whose start time doesn't match is NOT a match (pid reuse safe)",
                    !OwnedProcesses.matches(real, p.toHandle()));
            OwnedProcesses.Entry otherExe = new OwnedProcesses.Entry("t.engine", p.pid(), real.startMs() + 60_000, "/bin/not-it");
            check("owned: a different executable under the same pid is NOT a match", !OwnedProcesses.matches(otherExe, p.toHandle()));

            OwnedProcesses.record("t.engine", p.toHandle());
            p.destroyForcibly(); p.waitFor(3, TimeUnit.SECONDS);
            check("owned: a process that is gone is not recovered", OwnedProcesses.recover("t.engine").isEmpty());
            check("owned: …and its stale record is dropped", !hasEntry("t.engine"));
            check("owned: an unknown name recovers nothing", OwnedProcesses.recover("t.never").isEmpty());
        } catch (Exception e) {
            check("owned: no exception (" + e + ")", false);
        } finally { p.destroyForcibly(); }
    }

    /** Child JVM: adopt a real `sleep` as OUR ollama, print its pid, then wait to be SIGKILLed (no cleanup runs). */
    public static final class OrphanChild {
        public static void main(String[] args) throws Exception {
            Process engine = new ProcessBuilder("sleep", "300").start();
            new OllamaManager().adopt(engine);
            System.out.println("PID " + engine.pid());
            System.out.flush();
            Thread.sleep(120_000);
        }
    }

    /** Start the child, read the orphan's pid, then SIGKILL the child the way run.sh's old kill -9 did. */
    static long orphanFromHardKilledChild(String ledger) {
        Process child = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                    System.getProperty("java.class.path"), "OwnedProcessesTests$OrphanChild");
            pb.environment().put("VYOM_OWNED_LEDGER", ledger);
            TestRunner.childEnv(pb);
            pb.redirectErrorStream(true);
            child = pb.start();
            BufferedReader out = new BufferedReader(new InputStreamReader(child.getInputStream()));
            String line; long pid = -1;
            while ((line = out.readLine()) != null) if (line.startsWith("PID ")) { pid = Long.parseLong(line.substring(4).trim()); break; }
            child.destroyForcibly();                 // SIGKILL: no shutdown hook, no cleanup
            child.waitFor(10, TimeUnit.SECONDS);
            return pid;
        } catch (Exception e) {
            if (child != null) child.destroyForcibly();
            return -1;
        }
    }

    public static void hard_killed_vyoms_ollama_is_reclaimed_and_stopped_but_the_users_is_not() throws Exception {
        String prevLed = System.getProperty("VYOM_OWNED_LEDGER"), prevUrl = System.getProperty("VYOM_OLLAMA_URL");
        java.io.File led = java.io.File.createTempFile("vyom-orphan", ".tsv"); led.delete(); led.deleteOnExit();
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/api/tags", new com.sun.net.httpserver.HttpHandler() {   // "ollama is already answering"
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                byte[] b = "{\"models\":[]}".getBytes(); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.start();
        Process users = sleeper(300);                 // a process the user started — never recorded
        long orphan = -1;
        try {
            System.setProperty("VYOM_OWNED_LEDGER", led.getAbsolutePath());
            System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:" + srv.getAddress().getPort());
            orphan = orphanFromHardKilledChild(led.getAbsolutePath());
            boolean alive = orphan > 0 && ProcessHandle.of(orphan).map(ProcessHandle::isAlive).orElse(false);
            check("orphan: hard-killing Vyom leaves its ollama running (the bug's precondition, pid " + orphan + ")", alive);

            OllamaManager next = new OllamaManager();
            boolean up = next.ensureUp();
            check("orphan: the next Vyom sees ollama already up", up);
            check("orphan: …and reclaims it as ITS OWN (pid + start time + executable match)", next.startedByUs());
            next.shutdown();
            check("orphan: quitting now stops the reclaimed orphan", deadWithin(orphan, 5000));
            check("orphan: …and forgets it", !hasEntry(OllamaManager.LEDGER_NAME));

            OllamaManager again = new OllamaManager();
            again.ensureUp();
            check("orphan: a server with no record (the user's) is NEVER adopted", !again.startedByUs());
            again.shutdown();
            check("orphan: …and survives Vyom's quit untouched", users.isAlive());
        } finally {
            if (prevLed == null) System.clearProperty("VYOM_OWNED_LEDGER"); else System.setProperty("VYOM_OWNED_LEDGER", prevLed);
            if (prevUrl == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prevUrl);
            srv.stop(0);
            users.destroyForcibly();
            if (orphan > 0) ProcessHandle.of(orphan).ifPresent(ProcessHandle::destroyForcibly);
        }
    }
}
