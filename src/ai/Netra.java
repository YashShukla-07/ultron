import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Netra (नेत्र - "the eye") - Vyom's vision agent. Netra OWNS and CONTROLS vision: the model
 * pool, health-aware selection + fallback, active-model tracking, and status. VisionTool is
 * just its executor - it prepares the image and carries out the single API call Netra directs
 * (via {@link VisionTool#callModel}). VisionTool stays registered as the image.look Tool so the
 * planner/Gate/ScreenReadTool keep discovering and gating it unchanged.
 *
 * Template (Prahari/Kavach): decisions are fast deterministic code (a model is only called for
 * the actual seeing); no daemon (its work is inline on the vision call, so it adds no background
 * load and no latency to the main answer path); thread-safe (status is published via volatiles);
 * safe default (defaults to the known-good gemini and never blocks); internet via Kavach (the
 * executor's calls already go through it); vision failing never touches local/14B.
 */
public final class Netra {

    public enum Status { OK, DEGRADED, FAILED }

    /** the vision model pool Netra owns, preferred first (gemini), then the free fallback bench. */
    private static final List<String> POOL = List.of(
        "gemini",
        "google/gemma-4-31b-it:free",
        "google/gemma-4-26b-a4b-it:free",
        "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
        "dots-studio/dots-3-note-preview:free",
        "nvidia/nemotron-nano-12b-v2-vl:free",
        "openrouter/free");

    private static final String PREFERRED = "gemini";   // the vision primary Prahari also tracks
    private static final long RACE_TIMEOUT_MS = 40_000;

    private final VisionTool executor;   // carries out the actual per-model API call
    private final Prahari prahari;        // health source (may be null -> optimistic)

    private volatile String activeModel = "gemini";     // safe default: known-good
    private volatile Status status = Status.OK;

    public Netra(VisionTool executor, Prahari prahari) {
        this.executor = executor;
        this.prahari = prahari;
    }

    /** the shown answer + the tag of the model that produced it. */
    public record Result(String tag, String answer) {}

    /**
     * See: race the healthy candidate models (each executed by VisionTool.callModel), first valid
     * answer wins. Never blocks past the race timeout; returns null if nothing answered.
     */
    public Result see(String b64, String dataUri, String question) {
        List<String> cands = candidates();
        ExecutorService ex = Executors.newFixedThreadPool(cands.size());
        CompletableFuture<String[]> winner = new CompletableFuture<>();
        AtomicInteger left = new AtomicInteger(cands.size());
        for (String m : cands) {
            ex.submit(() -> {
                long t0 = System.nanoTime();
                String ans = executor.callModel(m, b64, dataUri, question);   // executor does the API call (Kavach)
                long ms = (System.nanoTime() - t0) / 1_000_000;
                boolean ok = isRealDescription(ans);   // reject junk/refusals so a fast free model can't win with garbage
                observe(m, ok, ms);
                if (ok) winner.complete(new String[]{ shortName(m), ans, m });
                if (left.decrementAndGet() == 0) winner.complete(null);       // all done, none valid
            });
        }
        String[] res;
        try { res = winner.get(RACE_TIMEOUT_MS, TimeUnit.MILLISECONDS); }
        catch (Exception e) { res = null; }
        ex.shutdownNow();   // stop the losing calls

        recordResult(res == null ? null : res[2]);
        if (res != null) remember(res[1]);   // Phase 12: retain the visual percept (the recognition "what") with its capture time
        return res == null ? null : new Result(res[0], res[1]);
    }

    // ---- Phase 12 (perception into the gate): the last visual percept — the ventral "what" / recognition stream
    //      (Part 13) — published through Dwar on the ONE Freshness Contract. The dorsal "where/how" (action-guidance)
    //      stream is where live coordinates would ride; the current Q&A vision produces recognition only, so that
    //      stream stays a documented follow-up. The GATE ages this percept (NETRA_HZ): a recent frame is admitted
    //      carrying its capture age, an older one is withheld and re-captured, never asserted as "now".
    private static volatile String lastSeen;
    private static volatile long   lastSeenAt;
    private static void remember(String answer) { if (answer != null && !answer.isBlank()) { lastSeen = answer; lastSeenAt = System.currentTimeMillis(); } }
    /** the last thing Vyom saw (recognition "what"), or null if nothing has been seen. */
    public static String lastSeen()   { return lastSeen; }
    /** the capture time (tSensed) of the last visual percept, 0 if nothing has been seen. */
    public static long   lastSeenAt() { return lastSeenAt; }
    /** test seam: inject a visual percept stamped at a chosen capture time, to exercise the gate's freshness. */
    public static void   sawForTest(String answer, long at) { lastSeen = answer; lastSeenAt = at; }
    /** test seam: clear the last visual percept so one test does not leak into the next. */
    public static void   clearForTest() { lastSeen = null; lastSeenAt = 0L; }

    /**
     * Is this a genuine image description, not a flaky free model's junk? The race accepts the first
     * "ok" answer, and some free vision models return a moderation verdict ("User Safety: safe") or a
     * boilerplate refusal in milliseconds - which would otherwise beat Gemini's real, slower answer.
     * A true description is not three words and doesn't open with an apology/refusal, so those lose the
     * race and, if EVERY model returns junk, see() returns null -> an honest "couldn't read it".
     */
    static boolean isRealDescription(String ans) {
        if (ans == null) return false;
        String s = ans.strip();
        if (s.length() < 25) return false;                 // "User Safety: safe" and friends
        String low = s.toLowerCase();
        if (low.contains("user safety") || low.contains("safety:")) return false;
        String[] refusals = {
            "i cannot", "i can't", "i'm unable", "i am unable", "unable to assist",
            "as an ai", "i'm sorry", "i am sorry", "cannot assist", "can't help with", "content policy"
        };
        for (String r : refusals) if (low.startsWith(r)) return false;
        return true;
    }

    // ---- ownership: which models, health-filtered (skip a model Prahari marks DOWN) ----
    private List<String> candidates() {
        Prahari p = prahari;
        if (p == null) return POOL;
        List<String> healthy = new ArrayList<>();
        for (String m : POOL) if (p.usable(m)) healthy.add(m);   // usable() is true for unknown -> optimistic
        // ALWAYS keep the preferred vision model (gemini) in the race, even if Prahari marks it degraded.
        // The actual vision call is the real health test, and its outcome (observe) corrects Prahari - so a
        // false DEGRADED can't silently exclude the one model that actually works and strand us at "no vision"
        // while the flaky free bench returns junk. This is the fix for image.look failing with a good key.
        if (!healthy.contains(PREFERRED)) healthy.add(0, PREFERRED);
        return healthy;
    }

    // ---- feed Prahari the vision outcome for the model it also tracks (gemini) ----
    private void observe(String model, boolean ok, long ms) {
        if (prahari != null && PREFERRED.equals(model)) prahari.observe(PREFERRED, ok, ms);
    }

    // ---- active-model + status (thread-safe via volatiles) ----
    private void recordResult(String winnerRaw) {
        if (winnerRaw == null) { status = Status.FAILED; return; }
        activeModel = shortName(winnerRaw);
        boolean preferredUp = prahari == null || prahari.usable(PREFERRED);
        status = preferredUp ? Status.OK : Status.DEGRADED;   // DEGRADED = serving on a fallback
    }

    // ===================== status surface (fail loud) =====================

    public Status status() { return status; }
    public boolean ok() { return status == Status.OK; }
    public String activeModel() { return activeModel; }

    // ---- read-only introspection for the detail view ----
    public List<String> pool() { return POOL; }                 // POOL is an immutable List.of
    /** per-model health as Netra sees it: gemini is Prahari-tracked; the free bench is optimistic. */
    public boolean modelUsable(String model) { return prahari == null || prahari.usable(model); }
    public String label(String model) { return shortName(model); }   // short display name

    /** compact one-liner for the HUD chip. */
    public String summary() {
        switch (status) {
            case FAILED:   return "netra no vision";
            case DEGRADED: return "netra " + activeModel + " ·fb";
            default:       return "netra " + activeModel;
        }
    }

    /** short display name for a model (Netra owns model tagging). */
    private static String shortName(String m) {
        if (m == null) return "?";
        if (m.equals("gemini")) return "gemini";
        if (m.contains("gemma-4-31b")) return "gemma-31b";
        if (m.contains("gemma")) return "gemma-26b";
        if (m.contains("omni")) return "omni";
        if (m.contains("nano-12b")) return "nano-vl";
        if (m.contains("dots")) return "dots";
        if (m.contains("openrouter/free")) return "auto";
        return m;
    }
}
