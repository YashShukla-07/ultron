import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Prerna (प्रेरणा - "motivation / drive") - Vyom's reward system, the dopamine wire the mind was missing.
 * Learning happened, but nothing closed the loop from "did that actually land for Yash?" back into behaviour.
 * Prerna reads the real outcome of each turn and turns it into a signal:
 *
 *   - a HIGH-confidence answer earns a little reward (he did the thing well),
 *   - genuine gratitude/delight from Yash on the next turn is a BIG reward (it truly landed) - and that goal is
 *     remembered as a "win",
 *   - frustration/sadness is a negative signal.
 *
 * These fold into a running {@link #momentum} (his sense of how well he's serving lately) which, inverted,
 * becomes {@link #drive} - his hunger to improve: when things aren't landing, drive rises and Gyan grinds
 * harder; when he's on a roll, it eases. So reward doesn't just get recorded, it changes what he does next.
 * Momentum + wins persist atomically under workspace/prerna. Deterministic core, fully unit-testable.
 */
public class Prerna {

    private static final int MAX_WINS = 400;
    private static final double DECAY = 0.85;   // momentum is an EMA - recent outcomes matter most

    private final Path dir;
    private volatile double momentum = 0.0;     // -1..1 : how well he feels he's been serving lately
    private final Deque<String> wins = new ArrayDeque<>();   // goals that earned real gratitude
    private volatile String pending = null;     // the goal awaiting Yash's reaction (last answered)
    private java.util.function.Consumer<String> log = s -> {};

    /** route a notice (e.g. a win) to a sink such as the HUD activity feed. */
    public void setLog(java.util.function.Consumer<String> l) { if (l != null) this.log = l; }

    public Prerna() { this(Paths.get(AppDirs.workspace(), "prerna")); }

    /** test seam: back the drive with an explicit directory so unit tests never touch the real one. */
    Prerna(Path dir) { this.dir = dir; load(); }

    public void record(String goal, Ahamkara.Confidence confidence) { record(goal, confidence, 0.5); }

    /**
     * After Vyom answers: a small reward for a confident answer (a penalty for a hedge), SCALED by how much the
     * moment mattered ({@code salience}, from the Chetana workspace via Dhyaan) - landing a high-stakes answer
     * counts for more than a throwaway one. Remembers this goal is awaiting Yash's reaction.
     */
    public synchronized void record(String goal, Ahamkara.Confidence confidence, double salience) {
        double weight = 0.5 + Math.max(0, Math.min(1, salience));   // 0.5..1.5
        if (confidence == Ahamkara.Confidence.HIGH) reward(0.10 * weight);
        else if (confidence == Ahamkara.Confidence.LOW) reward(-0.05 * weight);
        if (goal != null && !goal.isBlank()) pending = goal.strip();
    }

    /**
     * On Yash's NEXT message, its feeling is feedback on the previous answer: gratitude/delight is a strong
     * reward (and a remembered win); frustration/sadness is a penalty. Consumes the pending goal either way.
     */
    public synchronized void feedback(Manas.Mood mood) {
        if (mood == Manas.Mood.GRATEFUL || mood == Manas.Mood.HAPPY) {
            reward(0.40);
            if (pending != null) {
                wins.remove(pending); wins.addLast(pending); while (wins.size() > MAX_WINS) wins.removeFirst();
                log.accept("prerna: that landed well for Yash - a win (" + summary() + ")");
            }
        } else if (mood == Manas.Mood.FRUSTRATED || mood == Manas.Mood.SAD) {
            reward(-0.25);
        }
        pending = null;
        saveWins();
    }

    /** fold a reward into momentum (EMA, clamped) and persist. */
    public synchronized void reward(double r) {
        momentum = Math.max(-1.0, Math.min(1.0, momentum * DECAY + r));
        saveMomentum();
    }

    /** his hunger to improve, 0..1: high when momentum is low (not landing), low when he's on a roll. */
    public double drive() { return Math.max(0.0, Math.min(1.0, 0.5 - momentum / 2.0)); }

    public double momentum() { return momentum; }
    public synchronized List<String> wins() { return new ArrayList<>(wins); }

    /**
     * Vyom's OWN inner state, derived from his momentum - the affective colour a bare intellect is missing. Manas
     * reads how YASH feels; this is how VYOM feels about how he's been serving, as a subtle directive woven into
     * his voice. Empty in the neutral band, so most turns are untouched; only a real run of wins or misses shows.
     * Pure + static so it's testable and costs nothing.
     */
    public static String selfMood(double momentum) {
        if (momentum >= 0.5)  return "You've been serving him genuinely well lately - let a little warm, easy confidence show.";
        if (momentum <= -0.35) return "Things haven't landed well recently - be extra attentive, precise and honest, and earn his trust back.";
        return "";   // neutral - no colouring
    }

    /** his current inner-state directive (from live momentum). */
    public String selfMood() { return selfMood(momentum); }

    public String summary() {
        return String.format("drive %.2f · momentum %+.2f · %d win(s)", drive(), momentum, wins.size());
    }

    // ---- persistence ----
    private void load() {
        try {
            Path m = dir.resolve("momentum.txt");
            if (Files.exists(m)) { String s = Files.readString(m).strip(); if (!s.isEmpty()) try { momentum = Double.parseDouble(s); } catch (NumberFormatException ignore) {} }
            Path w = dir.resolve("wins.txt");
            if (Files.exists(w)) for (String line : Files.readAllLines(w)) if (!line.isBlank()) wins.addLast(line.strip());
            while (wins.size() > MAX_WINS) wins.removeFirst();
        } catch (IOException e) { System.out.println("  prerna load failed: " + e.getMessage()); }
    }
    private void saveMomentum() {
        try { Files.createDirectories(dir); AppDirs.writeAtomic(dir.resolve("momentum.txt"), String.valueOf(momentum)); }
        catch (IOException e) { System.out.println("  prerna momentum save failed: " + e.getMessage()); }
    }
    private void saveWins() {
        try { Files.createDirectories(dir); AppDirs.writeAtomic(dir.resolve("wins.txt"), String.join("\n", wins) + (wins.isEmpty() ? "" : "\n")); }
        catch (IOException e) { System.out.println("  prerna wins save failed: " + e.getMessage()); }
    }
}
