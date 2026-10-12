import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * OwnedProcesses — Vyom's PERSISTENT memory of the server processes it started (ollama serve, the :8000 / :8001
 * engines). Ownership used to live only in the running JVM, so a hard kill (run.sh's old {@code kill -9}, a crash,
 * a force-quit) erased it: the server kept running, and every later Vyom saw a server it "didn't start", treated it
 * as the user's, and correctly never touched it — so it lived on for days and degraded (measured ~5x slower).
 *
 * <p>Each start is recorded as {@code name, pid, start time, executable}. On the next boot a running server is
 * re-adopted ONLY if all three still match a live process — a pid alone can be reused by the OS, and a server the
 * user started themselves has no record — so a process that is not provably ours is never adopted. A clean stop
 * forgets the entry; a stale entry (process gone or not matching) is dropped when read. Never throws.
 * File: {@code <workspace>/owned-processes.tsv}, or VYOM_OWNED_LEDGER (TestRunner points it at a temp file).
 */
final class OwnedProcesses {
    private OwnedProcesses() {}

    /** Start times are compared with this slack (the OS reports them to the millisecond; be tolerant of rounding). */
    static final long START_SLACK_MS = 1_000;

    static Path file() {
        String o = Env.get("VYOM_OWNED_LEDGER");
        return (o != null && !o.isBlank()) ? Paths.get(o.strip()) : Paths.get(AppDirs.workspace(), "owned-processes.tsv");
    }

    /** One recorded start. */
    record Entry(String name, long pid, long startMs, String exe) {
        String line() { return name + "\t" + pid + "\t" + startMs + "\t" + exe; }
        static Entry parse(String l) {
            String[] p = l.split("\t", -1);
            if (p.length < 4) return null;
            try { return new Entry(p[0], Long.parseLong(p[1]), Long.parseLong(p[2]), p[3]); }
            catch (NumberFormatException e) { return null; }
        }
    }

    /** Remember that WE started {@code h} under {@code name} (replaces any earlier entry for that name). A process
     *  whose start time or executable the OS won't report is not recorded (it could never be safely re-adopted). */
    static synchronized void record(String name, ProcessHandle h) {
        try {
            if (name == null || h == null) return;
            Optional<Instant> start = h.info().startInstant();
            Optional<String> exe = h.info().command();
            if (start.isEmpty() || exe.isEmpty()) return;
            List<Entry> all = read();
            all.removeIf(e -> e.name().equals(name));
            all.add(new Entry(name, h.pid(), start.get().toEpochMilli(), exe.get()));
            write(all);
        } catch (Throwable ignored) {}
    }

    /** Forget {@code name} (after WE stopped it cleanly). */
    static synchronized void forget(String name) {
        try {
            List<Entry> all = read();
            if (all.removeIf(e -> e.name().equals(name))) write(all);
        } catch (Throwable ignored) {}
    }

    /**
     * The live process an earlier Vyom started under {@code name}, if — and only if — its pid, start time and
     * executable all still match. Anything else (gone, pid reused, different program) is dropped from the record
     * and empty is returned, so it can never be mistaken for ours.
     */
    static synchronized Optional<ProcessHandle> recover(String name) {
        try {
            List<Entry> all = read();
            Entry e = null;
            for (Entry x : all) if (x.name().equals(name)) e = x;
            if (e == null) return Optional.empty();
            Optional<ProcessHandle> h = ProcessHandle.of(e.pid());
            boolean match = h.isPresent() && h.get().isAlive() && matches(e, h.get());
            if (!match) { all.remove(e); write(all); return Optional.empty(); }
            return h;
        } catch (Throwable t) { return Optional.empty(); }
    }

    /** Does {@code h} still match the recorded start (same start time ± slack, same executable)? Pure enough to test. */
    static boolean matches(Entry e, ProcessHandle h) {
        Optional<Instant> start = h.info().startInstant();
        Optional<String> exe = h.info().command();
        if (start.isEmpty() || exe.isEmpty()) return false;
        return Math.abs(start.get().toEpochMilli() - e.startMs()) <= START_SLACK_MS && exe.get().equals(e.exe());
    }

    static List<Entry> read() {
        List<Entry> out = new ArrayList<>();
        try {
            Path f = file();
            if (!Files.exists(f)) return out;
            for (String l : Files.readAllLines(f)) { Entry e = Entry.parse(l); if (e != null) out.add(e); }
        } catch (Exception ignored) {}
        return out;
    }

    private static void write(List<Entry> all) throws java.io.IOException {
        Path f = file();
        if (f.getParent() != null) Files.createDirectories(f.getParent());
        StringBuilder sb = new StringBuilder();
        for (Entry e : all) sb.append(e.line()).append('\n');
        AppDirs.writeAtomic(f, sb.toString());
    }
}
