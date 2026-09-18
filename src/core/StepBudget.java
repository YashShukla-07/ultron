/**
 * StepBudget - the hard rails for iterative execution (the agentic loop). Caps how many tool steps a
 * single goal may take AND how long it may run, so the loop can never spin forever or burn quota. The
 * classic one-shot path uses {@link #unlimited()} (it already can't loop). See docs/JARVIS-ROADMAP.md #16.
 */
public class StepBudget {

    private final int maxSteps;
    private final long deadlineNanos;
    private int used = 0;

    public StepBudget(int maxSteps, long maxMillis) {
        this.maxSteps = maxSteps;
        this.deadlineNanos = System.nanoTime() + Math.max(1, maxMillis) * 1_000_000L;
    }

    /** Effectively no cap (still a 1-hour wall-clock safety net) - for the classic non-looping path. */
    public static StepBudget unlimited() { return new StepBudget(Integer.MAX_VALUE, 3_600_000L); }

    /** A sane default for the agentic loop: at most {@code steps} tool calls within {@code seconds}. */
    public static StepBudget forLoop(int steps, int seconds) { return new StepBudget(steps, seconds * 1000L); }

    public void tick() { used++; }
    public int used() { return used; }

    /** How many more tool invocations may start before the step cap is hit (zero once time is up). */
    public int remaining() {
        if (System.nanoTime() > deadlineNanos) return 0;
        return Math.max(0, maxSteps - used);
    }

    public boolean exhausted() { return remaining() == 0; }

    public String reason() {
        if (used >= maxSteps) return "reached the step limit (" + maxSteps + ")";
        return "ran out of time";
    }
}
