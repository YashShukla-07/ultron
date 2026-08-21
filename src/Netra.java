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
                boolean ok = ans != null && !ans.isBlank();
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
        return res == null ? null : new Result(res[0], res[1]);
    }

    // ---- ownership: which models, health-filtered (skip a model Prahari marks DOWN) ----
    private List<String> candidates() {
        Prahari p = prahari;
        if (p == null) return POOL;
        List<String> healthy = new ArrayList<>();
        for (String m : POOL) if (p.usable(m)) healthy.add(m);   // usable() is true for unknown -> optimistic
        return healthy.isEmpty() ? POOL : healthy;               // safe default: never leave it empty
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
