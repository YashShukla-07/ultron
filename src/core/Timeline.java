import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Timeline - Vyom's local "life timeline" / total recall. When enabled, a daemon samples the frontmost app +
 * window title every {@value #SAMPLE_MS}ms and appends it to a per-day log, so the user can later ask "what was
 * I reading Tuesday at 3pm?" or "find that article about X I saw yesterday". Window titles already carry page
 * titles, document names and video titles, so this is powerful WITHOUT any OCR or cloud call.
 *
 * Privacy: OFF by default (opt-in via {@code timeline op=on}); everything stays in {@code <workspace>/timeline/}
 * on this machine and never leaves it; old days are pruned after {@value #KEEP_DAYS} days; the user can clear it.
 * Deterministic + file-based, so the record/query logic is unit-tested with a temp dir (no screen needed).
 */
public class Timeline {

    private static final long SAMPLE_MS = 45_000;                 // how often the daemon samples
    private static final long HEARTBEAT_MS = 5 * 60_000;          // write at least this often even if unchanged
    private static final int  KEEP_DAYS = 30;                     // prune day-logs older than this
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final Path dir;
    private volatile boolean enabled;
    private volatile boolean running;
    private String lastApp = "\0", lastTitle = "\0";
    private long lastWrite = 0;

    public Timeline() { this(Path.of(AppDirs.workspace(), "timeline")); }

    /** Test/advanced constructor: point the store at a specific directory. */
    Timeline(Path dir) {
        this.dir = dir;
        this.enabled = Files.exists(dir.resolve("enabled"));   // persisted on/off
    }

    /** Start the sampler daemon (samples only while enabled). Safe to call once. */
    public synchronized void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(this::loop, "vyom-timeline");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        while (running) {
            try { Thread.sleep(SAMPLE_MS); } catch (InterruptedException e) { return; }
            if (!enabled) continue;
            try { sampleOnce(); } catch (Exception ignored) {}
        }
    }

    /** Capture the current front app + window title once and record it. */
    void sampleOnce() {
        ToolResult r = Osa.run(FRONT_SCRIPT, 8);
        if (r == null || !r.ok() || r.output() == null) return;
        String out = r.output().strip();
        int tab = out.indexOf('\t');
        String app = tab >= 0 ? out.substring(0, tab) : out;
        String title = tab >= 0 ? out.substring(tab + 1) : "";
        record(System.currentTimeMillis(), app, title);
    }

    private static final String FRONT_SCRIPT =
        "tell application \"System Events\"\n"
      + "set p to first application process whose frontmost is true\n"
      + "set a to name of p\n"
      + "set t to \"\"\n"
      + "try\n set t to name of front window of p\n end try\n"
      + "end tell\n"
      + "return a & tab & t";

    /** Append a sample, de-duplicated: skip an unchanged app+title unless the heartbeat interval has passed. */
    synchronized void record(long ts, String app, String title) {
        app = clean(app); title = clean(title);
        boolean changed = !app.equals(lastApp) || !title.equals(lastTitle);
        if (!changed && ts - lastWrite < HEARTBEAT_MS) return;
        try {
            Files.createDirectories(dir);
            Path f = dir.resolve(LocalDate.ofInstant(Instant.ofEpochMilli(ts), ZoneId.systemDefault()).format(DAY) + ".tsv");
            Files.writeString(f, ts + "\t" + app + "\t" + title + "\n",
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            lastApp = app; lastTitle = title; lastWrite = ts;
            prune();
        } catch (Exception ignored) {}
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').strip();
    }

    // ---- state ----

    public boolean enabled() { return enabled; }

    public synchronized void setEnabled(boolean on) {
        enabled = on;
        try {
            Files.createDirectories(dir);
            Path flag = dir.resolve("enabled");
            if (on) Files.writeString(flag, "on");
            else Files.deleteIfExists(flag);
        } catch (Exception ignored) {}
    }

    /** Delete the whole timeline (keeps the enabled flag). Returns how many day-logs were removed. */
    public synchronized int clear() {
        int n = 0;
        try (var s = Files.list(dir)) {
            for (Path p : s.filter(x -> x.toString().endsWith(".tsv")).toList()) {
                try { Files.deleteIfExists(p); n++; } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        lastApp = "\0"; lastTitle = "\0"; lastWrite = 0;
        return n;
    }

    // ---- queries (each returns {timestamp "yyyy-MM-dd HH:mm", app, title}) ----

    /** the most recent {@code n} samples, newest first. */
    public List<String[]> recent(int n) {
        List<String[]> all = load(KEEP_DAYS);
        List<String[]> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < n; i--) out.add(fmt(all.get(i)));
        return out;
    }

    /** samples nearest {@code epoch}, within +/- windowMin, closest first. */
    public List<String[]> around(long epoch, int windowMin) {
        long w = windowMin * 60_000L;
        List<long[]> idx = new ArrayList<>();
        List<String[]> all = loadRaw(KEEP_DAYS);
        for (int i = 0; i < all.size(); i++) {
            long ts = Long.parseLong(all.get(i)[0]);
            if (Math.abs(ts - epoch) <= w) idx.add(new long[]{ Math.abs(ts - epoch), i });
        }
        idx.sort((a, b) -> Long.compare(a[0], b[0]));
        List<String[]> out = new ArrayList<>();
        for (long[] p : idx) out.add(fmt(all.get((int) p[1])));
        return out;
    }

    /** samples whose app or title contains {@code q} (case-insensitive), over the last {@code days}, newest first. */
    public List<String[]> search(String q, int days) {
        String needle = q == null ? "" : q.toLowerCase().strip();
        List<String[]> all = load(days);
        List<String[]> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String[] e = all.get(i);
            if (needle.isEmpty() || e[1].toLowerCase().contains(needle) || e[2].toLowerCase().contains(needle))
                out.add(fmt(e));
        }
        return out;
    }

    public int size(int days) { return loadRaw(days).size(); }

    // ---- storage ----

    private List<String[]> load(int days) { return loadRaw(days); }

    /** raw rows {epochMillis, app, title} across the last {@code days} day-logs, chronological. */
    private List<String[]> loadRaw(int days) {
        List<String[]> out = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int d = days - 1; d >= 0; d--) {
            Path f = dir.resolve(today.minusDays(d).format(DAY) + ".tsv");
            if (!Files.exists(f)) continue;
            try {
                for (String line : Files.readAllLines(f)) {
                    String[] p = line.split("\t", 3);
                    if (p.length >= 1 && p[0].matches("\\d+"))
                        out.add(new String[]{ p[0], p.length > 1 ? p[1] : "", p.length > 2 ? p[2] : "" });
                }
            } catch (Exception ignored) {}
        }
        return out;
    }

    private static String[] fmt(String[] raw) {
        String when = STAMP.format(LocalDate.now().atStartOfDay());   // fallback
        try {
            when = STAMP.format(Instant.ofEpochMilli(Long.parseLong(raw[0])).atZone(ZoneId.systemDefault()));
        } catch (Exception ignored) {}
        return new String[]{ when, raw[1], raw[2] };
    }

    private void prune() {
        try (var s = Files.list(dir)) {
            LocalDate cutoff = LocalDate.now().minusDays(KEEP_DAYS);
            for (Path p : s.toList()) {
                String n = p.getFileName().toString();
                if (!n.endsWith(".tsv")) continue;
                try {
                    LocalDate d = LocalDate.parse(n.substring(0, n.length() - 4), DAY);
                    if (d.isBefore(cutoff)) Files.deleteIfExists(p);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }
}
