import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Process-wide sink so {@code ask} (any worker thread) can push answer tokens into TTS
 * while the agent turn is still running. Generation id drops in-flight tokens on barge-in.
 */
public final class SpeakStream {
    private static final AtomicReference<Consumer<String>> DELTA = new AtomicReference<>();
    private static final AtomicLong EPOCH = new AtomicLong();
    private static final AtomicBoolean CANCEL = new AtomicBoolean();

    private SpeakStream() {}

    public static long begin() {
        CANCEL.set(false);
        return EPOCH.incrementAndGet();
    }

    public static void set(Consumer<String> onAccumulated) { DELTA.set(onAccumulated); }
    public static void clear() { DELTA.set(null); }
    public static Consumer<String> current() { return DELTA.get(); }

    /** barge-in: stop feeding TTS and ignore later LLM deltas. */
    public static void cancel() {
        CANCEL.set(true);
        EPOCH.incrementAndGet();
    }

    public static boolean cancelled() { return CANCEL.get(); }
    public static long epoch() { return EPOCH.get(); }
    /** this worker's generation is still the active one (overlap starts a new epoch). */
    public static boolean live(long gen) { return gen == EPOCH.get() && !CANCEL.get(); }
}
