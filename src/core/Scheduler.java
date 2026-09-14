import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scheduler - Vyom's user-defined cron. Jobs persist to ~/vyom-workspace/schedule.tsv and survive
 * restarts; a single daemon thread ticks every 20s and runs any job whose time has come. This fills
 * the "cannot run scheduled / cron-like jobs" gap. Distinct from Kaal (one-off prospective reminders
 * spoken back to the user) - the Scheduler runs shell commands repeatedly on a spec.
 *
 * Spec grammar (case-insensitive):
 *   every <n><m|h|d>      - fixed interval, e.g. "every 30m", "every 2h", "every 1d"
 *   daily <HH:MM>         - every day at a wall-clock time
 *   once <YYYY-MM-DD HH:MM> - a single run, then the job disables itself
 */
public class Scheduler {

    public record Job(String id, String spec, String command, long nextRun, boolean enabled) {}

    private static final Pattern EVERY = Pattern.compile("(?i)every\\s+(\\d+)\\s*([mhd])");
    private static final Pattern DAILY = Pattern.compile("(?i)daily\\s+(\\d{1,2}):(\\d{2})");
    private static final Pattern ONCE  = Pattern.compile("(?i)once\\s+(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})");

    private final Path store = Path.of(AppDirs.workspace(), "schedule.tsv");
    private final List<Job> jobs = new CopyOnWriteArrayList<>();
    private volatile boolean running = false;

    // A goal-job's command is "@goal <natural language>"; when it fires, this runner executes it through the
    // full Vyom engine (plan -> tools -> deliver) instead of a shell. Set by VyomEngine after construction.
    static final String GOAL_PREFIX = "@goal ";
    private volatile java.util.function.Consumer<String> goalRunner;
    public void setGoalRunner(java.util.function.Consumer<String> r) { this.goalRunner = r; }

    public Scheduler() { load(); }

    /** Begin ticking. Safe to call once; the thread is a daemon so it never blocks shutdown. */
    public synchronized void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(this::loop, "vyom-scheduler");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        while (running) {
            try { Thread.sleep(20_000); } catch (InterruptedException e) { return; }
            long now = System.currentTimeMillis();
            for (Job j : jobs) {
                if (!j.enabled() || j.nextRun() > now) continue;
                runJob(j);
                reschedule(j, now);
            }
        }
    }

    /** package-visible so a test can fire a job without waiting 20s for the tick. */
    void fire(Job j) { runJob(j); }

    private void runJob(Job j) {
        String goal = goalOf(j.command());
        if (goal != null) {                 // a proactive AI task: run it through the engine, off this thread
            java.util.function.Consumer<String> r = goalRunner;
            if (r != null) new Thread(() -> { try { r.accept(goal); } catch (Exception ignored) {} }, "sched-goal").start();
            else System.out.println("  scheduler: goal-job " + j.id() + " has no runner yet");
            return;
        }
        try {
            new ProcessBuilder("sh", "-c", j.command())
                .directory(Path.of(AppDirs.workspace()).toFile())
                .redirectErrorStream(true)
                .redirectOutput(Path.of(AppDirs.workspace(), "schedule-" + j.id() + ".log").toFile())
                .start();
        } catch (Exception e) {
            System.out.println("  scheduler: job " + j.id() + " failed to launch: " + e.getMessage());
        }
    }

    /** the natural-language goal of a "@goal …" command, or null for an ordinary shell command. */
    static String goalOf(String command) {
        if (command == null) return null;
        if (command.startsWith(GOAL_PREFIX)) {
            String g = command.substring(GOAL_PREFIX.length()).strip();
            return g.isEmpty() ? null : g;
        }
        return null;
    }

    private void reschedule(Job j, long firedAt) {
        long next = nextFrom(j.spec(), firedAt + 1000);
        boolean stillEnabled = next > 0;                 // once-jobs return -1 -> disable
        replace(j, new Job(j.id(), j.spec(), j.command(), Math.max(next, 0), stillEnabled));
        save();
    }

    /** Add a job. Returns the stored job, or null if the spec is invalid. */
    public synchronized Job add(String spec, String command) {
        String norm = normalizeSpec(spec);
        long next = nextFrom(norm, System.currentTimeMillis());
        if (next <= 0) return null;                    // bad spec, or a 'once' already in the past
        String id = Long.toHexString(System.nanoTime());
        Job j = new Job(id, norm, command, next, true);
        jobs.add(j);
        save();
        return j;
    }

    /**
     * Turn a friendly cadence into the strict spec grammar: "hourly"->"every 1h", "every morning"->"daily 08:00",
     * "nightly"->"daily 21:00", "weekly"->"every 7d", "every day at 8am"->"daily 08:00". Anything already in the
     * grammar (or unrecognised) is returned trimmed, so nextFrom decides if it's valid.
     */
    static String normalizeSpec(String spec) {
        if (spec == null) return null;
        String s = spec.trim().toLowerCase();
        switch (s) {
            case "hourly": case "every hour": return "every 1h";
            case "daily": case "every day": return "daily 09:00";
            case "every morning": case "each morning": case "mornings": return "daily 08:00";
            case "every afternoon": return "daily 14:00";
            case "every evening": case "evenings": return "daily 18:00";
            case "every night": case "nightly": case "each night": return "daily 21:00";
            case "weekly": case "every week": return "every 7d";
        }
        Matcher m = Pattern.compile(
            "(?i)(?:every day|daily|every morning|each day|every night)\\s+at\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?")
            .matcher(s);
        if (m.find()) {
            int h = Integer.parseInt(m.group(1));
            int min = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
            String ap = m.group(3);
            if (ap != null) { if (ap.equals("pm") && h < 12) h += 12; if (ap.equals("am") && h == 12) h = 0; }
            return String.format("daily %02d:%02d", h % 24, min % 60);
        }
        return spec.trim();
    }

    public List<Job> list() { return new ArrayList<>(jobs); }

    public synchronized boolean remove(String id) {
        boolean removed = jobs.removeIf(j -> j.id().equals(id));
        if (removed) save();
        return removed;
    }

    private void replace(Job oldJob, Job newJob) {
        int i = jobs.indexOf(oldJob);
        if (i >= 0) jobs.set(i, newJob);
    }

    /** Compute the next epoch-millis fire time for a spec, or -1 if none (bad spec / once in past). */
    static long nextFrom(String spec, long fromMillis) {
        if (spec == null) return -1;
        Matcher e = EVERY.matcher(spec);
        if (e.find()) {
            long n = Long.parseLong(e.group(1));
            long unit = switch (e.group(2).toLowerCase()) {
                case "m" -> 60_000L; case "h" -> 3_600_000L; default -> 86_400_000L;
            };
            return fromMillis + n * unit;
        }
        Matcher d = DAILY.matcher(spec);
        if (d.find()) {
            LocalTime at = LocalTime.of(Integer.parseInt(d.group(1)), Integer.parseInt(d.group(2)));
            ZoneId z = ZoneId.systemDefault();
            LocalDateTime from = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(fromMillis), z);
            LocalDateTime next = from.toLocalDate().atTime(at);
            if (!next.isAfter(from)) next = next.plusDays(1);
            return next.atZone(z).toInstant().toEpochMilli();
        }
        Matcher o = ONCE.matcher(spec);
        if (o.find()) {
            LocalDateTime when = LocalDateTime.of(
                Integer.parseInt(o.group(1)), Integer.parseInt(o.group(2)), Integer.parseInt(o.group(3)),
                Integer.parseInt(o.group(4)), Integer.parseInt(o.group(5)));
            long millis = when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            return millis > fromMillis ? millis : -1;
        }
        return -1;
    }

    // --- persistence: id \t enabled \t nextRun \t base64(spec) \t base64(command) ---
    private void load() {
        try {
            if (!Files.exists(store)) return;
            for (String line : Files.readAllLines(store)) {
                String[] f = line.split("\t");
                if (f.length != 5) continue;
                jobs.add(new Job(f[0], b64d(f[3]), b64d(f[4]),
                                 Long.parseLong(f[2]), Boolean.parseBoolean(f[1])));
            }
        } catch (Exception ex) {
            System.out.println("  scheduler: load failed: " + ex.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Job j : jobs)
                sb.append(j.id()).append('\t').append(j.enabled()).append('\t').append(j.nextRun())
                  .append('\t').append(b64e(j.spec())).append('\t').append(b64e(j.command())).append('\n');
            AppDirs.writeAtomic(store, sb.toString());
        } catch (Exception ex) {
            System.out.println("  scheduler: save failed: " + ex.getMessage());
        }
    }

    private static String b64e(String s) { return Base64.getEncoder().encodeToString(s.getBytes()); }
    private static String b64d(String s) { return new String(Base64.getDecoder().decode(s)); }
}
