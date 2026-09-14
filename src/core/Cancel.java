import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cancel - the single source of truth for TASK cancellation across Vyom.
 *
 * Before this, "stop" was a boolean latched inside {@link SpeakStream} (a TTS-streaming concept),
 * reachable only through voice barge-in. That conflated "stop talking" with "stop working", carried
 * no reason, and was only ever NOTICED between steps - so a stop never tore down the work already in
 * flight (a running process, an open socket, a browser wait), which is why a task "kept going" after
 * the user asked it to stop.
 *
 * Cancel separates the concern and makes it a real primitive:
 *   - a run can be stopped from ANY source - a STOP button, a newer command that supersedes this one,
 *     or voice barge-in - through one method, {@link #request(String)};
 *   - the REASON is carried, so the engine can react differently to a user stop vs. a superseding
 *     command vs. a voice barge-in;
 *   - in-flight work registers INTERRUPT HOOKS via {@link #onCancel(Runnable)}, run the instant a stop
 *     is requested, so live processes/sockets/waits are torn down NOW, not merely checked later.
 *
 * {@link SpeakStream} delegates its cancel latch here, so every existing {@code cancelled()} checkpoint
 * keeps working unchanged while gaining a reason and real teardown. One run executes at a time
 * (VyomEngine.run is synchronized), so a single process-wide controller is the correct model; it is
 * fully thread-safe regardless (atomics + a concurrent hook set).
 */
public final class Cancel {

    /** why the current run was asked to stop, or null while it is running normally. */
    private static final AtomicReference<String> REASON = new AtomicReference<>(null);
    /** teardown hooks that in-flight work registers; each runs once when a stop is requested. */
    private static final Set<Runnable> HOOKS = ConcurrentHashMap.newKeySet();

    private Cancel() {}

    /** Start a fresh run: clear any prior stop and drop stale hooks. Called as a turn begins. */
    public static void begin() {
        REASON.set(null);
        HOOKS.clear();
    }

    /**
     * Ask the current run to stop, recording why (e.g. "stop", "superseded", "voice"). Idempotent -
     * the FIRST reason wins, so a later cause can't mask why it actually stopped, and the hooks fire
     * exactly once. Every registered interrupt hook runs immediately, so live processes/sockets are
     * torn down now, not at the next checkpoint. Never throws: a misbehaving hook can't block the stop.
     */
    public static void request(String reason) {
        String why = (reason == null || reason.isBlank()) ? "stopped" : reason;
        if (!REASON.compareAndSet(null, why)) return;   // already stopping - keep first reason, fire once
        fireHooks();
    }

    private static void fireHooks() {
        for (Runnable h : HOOKS) { try { h.run(); } catch (Throwable ignore) {} }
    }

    /** true once a stop has been requested for the current run (until the next {@link #begin()}). */
    public static boolean requested() { return REASON.get() != null; }

    /** why the run is stopping ("stopped" when unspecified), or "" while running normally. */
    public static String reason() { String r = REASON.get(); return r == null ? "" : r; }

    /**
     * Register a teardown hook for a piece of in-flight work (destroy a process, close a socket,
     * complete a waiting future). If a stop is ALREADY in progress it runs immediately, so there is
     * no race window where a just-started operation misses the stop. Returns a {@link Handle} whose
     * {@link Handle#close()} deregisters it - call it in a {@code finally}, so a finished operation's
     * hook never fires against the next one.
     */
    public static Handle onCancel(Runnable hook) {
        if (hook == null) return Handle.NOOP;
        if (requested()) { runQuietly(hook); return Handle.NOOP; }
        HOOKS.add(hook);
        // if a stop landed between the check and the add, honour it now so no teardown is missed
        if (requested()) { HOOKS.remove(hook); runQuietly(hook); return Handle.NOOP; }
        return () -> HOOKS.remove(hook);
    }

    private static void runQuietly(Runnable r) { try { r.run(); } catch (Throwable ignore) {} }

    /** A deregistration handle for an interrupt hook. AutoCloseable (narrowed to never throw) so it
     *  drops into try-with-resources or a finally cleanly. */
    public interface Handle extends AutoCloseable {
        Handle NOOP = () -> {};
        @Override void close();
    }
}
