import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Process-wide sink so {@code ask} (any worker thread) can push answer tokens into TTS
 * while the agent turn is still running. Generation id drops in-flight tokens on barge-in.
 *
 * The cancel latch itself now lives in {@link Cancel} - the one task-cancellation primitive - so a
 * stop can come from a STOP button or a superseding command, not just voice, and carries a reason and
 * real interrupt hooks. SpeakStream keeps its OWN concern (the streaming DELTA sink + the generation
 * epoch that drops stale TTS tokens) and delegates cancel/cancelled to Cancel, so every existing
 * checkpoint behaves exactly as before.
 */
public final class SpeakStream {
    private static final AtomicReference<Consumer<String>> DELTA = new AtomicReference<>();
    private static final AtomicLong EPOCH = new AtomicLong();

    private SpeakStream() {}

    /**
     * Mark a NEW generation for the streaming/TTS layer (drops stale tokens from a prior turn). This does
     * NOT clear the {@link Cancel} latch: that is cleared by {@link VyomEngine#run} the moment it actually
     * starts under the engine lock, so a newer command that superseded a still-running one can't have its
     * stop signal wiped before the old run observes it. See VyomUI.submit / VyomEngine.run.
     */
    public static long begin() {
        return EPOCH.incrementAndGet();
    }

    /** The sink is wrapped so the first answer text reaching the user is timed as the turn's first-visible-output
     *  (A0, {@link TurnLap#firstVisible} — idempotent, never throws, a no-op outside a turn). */
    public static void set(Consumer<String> onAccumulated) {
        DELTA.set(onAccumulated == null ? null : acc -> { TurnLap.firstVisible(); onAccumulated.accept(acc); });
    }
    public static void clear() { DELTA.set(null); }
    public static Consumer<String> current() { return DELTA.get(); }

    /** barge-in: stop feeding TTS and ignore later LLM deltas. Routes to the shared {@link Cancel}. */
    public static void cancel() {
        Cancel.request("voice");
        EPOCH.incrementAndGet();
    }

    public static boolean cancelled() { return Cancel.requested(); }
    public static long epoch() { return EPOCH.get(); }
    /** this worker's generation is still the active one (overlap starts a new epoch). */
    public static boolean live(long gen) { return gen == EPOCH.get() && !Cancel.requested(); }
}
