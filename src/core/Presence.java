import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Presence - a tiny cross-process heartbeat so the background learner ({@code VyomLearn}) can tell when the
 * GUI app is running.
 *
 * Why this exists: background learning runs in TWO places - the mind's idle daemons INSIDE the app (Gyan /
 * Manthan / Antahkarana), and the SEPARATE {@code VyomLearn} LaunchAgent daemon, whose whole job is to keep
 * learning while the app is CLOSED. If both churn at the same time we pay double the RAM and double the cloud
 * rate-limit hits (the 429 storms in bg-learn.log). This heartbeat lets {@code VyomLearn} stand down whenever
 * the GUI app is up - the app's own daemons do the learning then, and they already pause during a task via
 * {@code mastak.touch()} - and take over only once the app is gone.
 *
 * It is staleness-based (mtime), so a CRASHED app frees the learner within one freshness window automatically,
 * with no lock to clean up. Only the GUI process writes the beat; every process may read {@link #appAlive()}.
 */
public final class Presence {
    private Presence() {}

    private static final long BEAT_MS  = 30_000;   // the GUI refreshes the beat this often
    private static final long FRESH_MS = 90_000;   // "alive" = beat younger than this (tolerates ~2 missed beats)

    private static Path file() { return Paths.get(AppDirs.workspace(), "app.alive"); }

    /**
     * Start a daemon thread (call this ONLY from the GUI process) that refreshes {@code app.alive} until the
     * JVM exits, and remove the file on a clean shutdown so the learner resumes immediately instead of waiting
     * out the staleness window.
     */
    public static void startAppHeartbeat() {
        beat();   // write one immediately so a just-launched app is visible before the first sleep
        // Lifecycle owns the cadence and the exit: the beat is a duty, and quitting deletes the file (also on the
        // clean quit, which skips JVM hooks when Chromium halts — the learner no longer waits out a stale beat).
        Lifecycle.every("app-heartbeat", BEAT_MS, BEAT_MS, new Runnable() { public void run() { beat(); } });
        Lifecycle.atExit("app-heartbeat-file", Lifecycle.Kind.DATA, new Runnable() { public void run() {
            try { Files.deleteIfExists(file()); } catch (Exception ignored) {}
        } });
    }

    private static void beat() {
        try { AppDirs.writeAtomic(file(), Long.toString(System.currentTimeMillis())); }
        catch (Exception ignored) {}
    }

    /** true if the GUI app has refreshed its heartbeat within the freshness window (so it is running now). */
    public static boolean appAlive() {
        try {
            Path f = file();
            if (!Files.exists(f)) return false;
            long mtime = Files.getLastModifiedTime(f).toMillis();
            return System.currentTimeMillis() - mtime < FRESH_MS;
        } catch (Exception e) { return false; }
    }
}
