import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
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
 * executor's calls already go through it). B2: cloud vision failing never pulls in a local model while
 * online (online = cloud, offline = local, like text); offline / LOCAL-pinned, the local Ollama VLM is the eye.
 */
public final class Netra {

    public enum Status { OK, DEGRADED, FAILED }

    // ---- B2: the vision pool is TIERED, best first. Gemini stays PREFERRED (fastest + strongest); the keyed cloud VLMs
    //      the user already has keys for are the real fallbacks (each verified live on a real image — see CloudModel
    //      nvidiaVision/pixtral/cfMistralVision/cfScoutVision); the free OpenRouter bench is the last cloud resort (B0
    //      found most of it rotted — the two hard-404 entries are dropped, the two that still answered are kept); a
    //      LOCAL Ollama VLM is the offline eye. A lower tier only fires when the tier above has failed or stalled
    //      past the hedge, so a weaker model can never pre-empt a healthy Gemini. ----
    static final String PREFERRED = "gemini";
    static final String LOCAL = "local";
    private static final List<String> FREE_BENCH = List.of(
        "google/gemma-4-31b-it:free",
        "dots-studio/dots-3-note-preview:free",
        "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
        "google/gemma-4-26b-a4b-it:free");
    /** keyed cloud fallbacks, by Netra tag (= the CloudModel name). Ordered by measured speed/quality on the live test. */
    private static final Map<String, CloudModel> KEYED = new LinkedHashMap<>();
    static {
        for (CloudModel c : List.of(CloudModel.pixtral(), CloudModel.cfMistralVision(),
                                    CloudModel.nvidiaVision(), CloudModel.cfScoutVision()))
            KEYED.put(c.name, c);
    }
    /** the whole pool, for the detail view: preferred, keyed fallbacks, free bench, local VLM. */
    private static final List<String> POOL;
    static {
        List<String> all = new ArrayList<>();
        all.add(PREFERRED); all.addAll(KEYED.keySet()); all.addAll(FREE_BENCH); all.add(LOCAL);
        POOL = List.copyOf(all);
    }

    private static final long RACE_TIMEOUT_MS = 40_000;
    /** a local look is slower (image prefill on the laptop GPU) and, offline, it is the ONLY eye — so it gets longer. */
    static long localTimeoutMs() { return Env.l("VYOM_VISION_LOCAL_TIMEOUT_MS", 150_000); }
    private static final long BENCH_MS = 120_000;     // a fallback that failed twice in a row sits out this long

    /** the keyed CloudModel behind a Netra tag, or null (gemini / free bench / local). */
    static CloudModel keyed(String tag) { return KEYED.get(tag); }

    // ---- reversible flags (all default to the B2 behaviour) ----
    /** VYOM_VISION_KEYED=0 drops the keyed cloud fallbacks (back to gemini + free bench). */
    static boolean keyedOn() { return flag("VYOM_VISION_KEYED", true); }
    /** VYOM_VISION_LOCAL=0 disables the local Ollama VLM entirely. */
    static boolean localOn() { return flag("VYOM_VISION_LOCAL", true); }
    /** VYOM_VISION_LOCAL_FALLBACK=1 also tries the local VLM ONLINE after every cloud eye failed (default OFF:
     *  online = cloud, offline = local — the same rule as the text path). */
    static boolean localLastResort() { return flag("VYOM_VISION_LOCAL_FALLBACK", false); }
    /** how long a tier gets before the next tier is ALSO fired (it can still win). 0 = every tier at once (flat race). */
    static long hedgeMs() { return Env.l("VYOM_VISION_HEDGE_MS", 8_000); }
    /** the local vision model (Ollama). qwen3-vl:4b ≈ 3.3 GB on disk. */
    static String localModel() {
        String m = Env.get("VYOM_VISION_LOCAL_MODEL");
        return m == null || m.isBlank() ? "qwen3-vl:4b" : m.strip();
    }
    private static boolean flag(String name, boolean def) {
        String v = Env.get(name);
        if (v == null || v.isBlank()) return def;
        String s = v.trim().toLowerCase();
        return !(s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off"));
    }

    private final VisionTool executor;   // carries out the actual per-model API call
    private final Prahari prahari;        // health source (may be null -> optimistic)
    /** is the CLOUD the primary brain right now (online and not LOCAL-pinned)? Null -> assume yes. */
    private volatile BooleanSupplier cloudPrimary;
    /** is the local VLM pulled + reachable? Null -> ask the executor (Ollama /api/tags). */
    private volatile BooleanSupplier localReady;
    /** TEST SEAM: overrides "is this cloud eye keyed + not cooling down?" so a stubbed pool is deterministic. */
    private volatile Predicate<String> availableForTest;
    /** TEST SEAM: overrides the hedge window (ms) without touching the environment. */
    private volatile Long hedgeForTest;

    private final Map<String, int[]> fails = new ConcurrentHashMap<>();    // tag -> {consecutive fails}
    private final Map<String, Long> benchedUntil = new ConcurrentHashMap<>();

    private volatile String activeModel = "gemini";     // safe default: known-good
    private volatile Status status = Status.OK;

    public Netra(VisionTool executor, Prahari prahari) {
        this.executor = executor;
        this.prahari = prahari;
    }

    /** wire the online/offline rule: true when the cloud is the primary brain (AiRouter.online() && cloudEnabled()). */
    public void setCloudPrimary(BooleanSupplier s) { this.cloudPrimary = s; }
    /** test seam / override for local-VLM readiness. */
    void setLocalReady(BooleanSupplier s) { this.localReady = s; }
    /** test seam: decide cloud-eye availability without keys or the network. */
    void setAvailableForTest(Predicate<String> p) { this.availableForTest = p; }
    /** test seam: the hedge window for this instance. */
    void setHedgeForTest(long ms) { this.hedgeForTest = ms; }
    private long hedge() { Long h = hedgeForTest; return h != null ? h : hedgeMs(); }

    /** the shown answer + the tag of the model that produced it. */
    public record Result(String tag, String answer) {}

    /**
     * See: run the tiers best-first (each model executed by VisionTool.callModel). A tier gets {@link #hedgeMs} before
     * the next tier is ALSO fired; a tier that has fully failed hands over at once. The first REAL description wins
     * (junk/refusals never do). Never blocks past the race timeout; returns null if nothing answered — the caller then
     * degrades honestly (OCR text, else "couldn't read it"), never a fabricated description.
     */
    public Result see(String b64, String dataUri, String question) {
        List<List<String>> stages = stages();
        if (stages.isEmpty()) { recordResult(null, null); return null; }
        String primary = stages.get(0).get(0);
        ExecutorService ex = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "netra-eye"); t.setDaemon(true); return t; });
        CompletableFuture<String[]> winner = new CompletableFuture<>();
        boolean anyLocal = false;
        for (List<String> st : stages) anyLocal |= st.contains(LOCAL);
        long deadline = System.currentTimeMillis() + (anyLocal ? Math.max(RACE_TIMEOUT_MS, localTimeoutMs()) : RACE_TIMEOUT_MS);
        List<CompletableFuture<Void>> launched = new ArrayList<>();
        try {
            for (int i = 0; i < stages.size() && !winner.isDone(); i++) {
                CompletableFuture<Void> stageDone = launch(stages.get(i), b64, dataUri, question, winner, ex);
                launched.add(stageDone);
                if (i == stages.size() - 1) break;
                long wait = Math.min(hedge(), deadline - System.currentTimeMillis());
                if (wait <= 0) continue;   // hedge 0 (flat race) or out of time: fire the next tier now
                try { CompletableFuture.anyOf(winner, stageDone).get(wait, TimeUnit.MILLISECONDS); }
                catch (Exception timeoutOrDone) { /* hedge elapsed -> next tier joins the race */ }
            }
            if (!winner.isDone()) {
                long left = deadline - System.currentTimeMillis();
                CompletableFuture<Void> all = CompletableFuture.allOf(launched.toArray(new CompletableFuture[0]));
                if (left > 0) try { CompletableFuture.anyOf(winner, all).get(left, TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
            }
        } finally { ex.shutdownNow(); }   // stop the losing calls
        String[] res = winner.getNow(null);

        recordResult(res == null ? null : res[2], primary);
        if (res != null) remember(res[1]);   // Phase 12: retain the visual percept (the recognition "what") with its capture time
        return res == null ? null : new Result(res[0], res[1]);
    }

    /** fire one tier; the returned future completes when EVERY model in it has finished (won or failed). */
    private CompletableFuture<Void> launch(List<String> tier, String b64, String dataUri, String question,
                                           CompletableFuture<String[]> winner, ExecutorService ex) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        AtomicInteger left = new AtomicInteger(tier.size());
        for (String m : tier) {
            ex.submit(() -> {
                try {
                    long t0 = System.nanoTime();
                    String ans = null;
                    try { ans = executor.callModel(m, b64, dataUri, question); } catch (Exception ignored) {}
                    long ms = (System.nanoTime() - t0) / 1_000_000;
                    boolean ok = isRealDescription(ans);   // reject junk/refusals so a fast free model can't win with garbage
                    // a loser cut off after someone else won (shutdownNow interrupts it) is not a health failure
                    if (ok || !winner.isDone()) observe(m, ok, ms);
                    if (ok) winner.complete(new String[]{ shortName(m), ans.strip(), m });
                } finally {
                    if (left.decrementAndGet() == 0) done.complete(null);
                }
            });
        }
        return done;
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

    // ---- ownership: which models, in which tiers, health-filtered ----
    /**
     * The tiers for this call. CLOUD-PRIMARY (online, not LOCAL-pinned): [gemini] → [keyed fallbacks] → [free bench]
     * (→ [local] only under VYOM_VISION_LOCAL_FALLBACK=1, or when no cloud eye is usable at all). LOCAL-PRIMARY
     * (offline or the Brain pinned LOCAL): [local] only — the same online=cloud / offline=local rule as text.
     */
    List<List<String>> stages() {
        List<List<String>> st = new ArrayList<>();
        BooleanSupplier cp = cloudPrimary;
        boolean cloud = cp == null || cp.getAsBoolean();
        if (!cloud) {
            if (localUsable()) st.add(List.of(LOCAL));
            return st;
        }
        // ALWAYS keep the preferred vision model (gemini) in the race, even if Prahari marks it degraded. The actual
        // vision call is the real health test, and its outcome (observe) corrects Prahari - so a false DEGRADED can't
        // silently exclude the one model that actually works. (Only a missing key removes it.)
        if (available(PREFERRED)) st.add(List.of(PREFERRED));
        if (keyedOn()) {
            List<String> k = new ArrayList<>();
            for (String t : KEYED.keySet()) if (usable(t)) k.add(t);
            if (!k.isEmpty()) st.add(k);
        }
        List<String> free = new ArrayList<>();
        for (String t : FREE_BENCH) if (usable(t)) free.add(t);
        if (!free.isEmpty()) st.add(free);
        if ((localLastResort() || st.isEmpty()) && localUsable()) st.add(List.of(LOCAL));   // only probe Ollama if needed
        return st;
    }

    /** a cloud eye may join: keyed + not cooling down, Prahari doesn't say DOWN, and Netra hasn't benched it. */
    private boolean usable(String tag) {
        return available(tag) && benchOk(tag) && (prahari == null || prahari.usable(tag));
    }

    private boolean available(String tag) {
        Predicate<String> p = availableForTest;
        if (p != null) return p.test(tag);
        if (PREFERRED.equals(tag)) return hasKey("GEMINI_API_KEY");
        CloudModel c = KEYED.get(tag);
        if (c != null) return c.available();
        return hasKey("OPENROUTER_API_KEY");   // free bench
    }
    private static boolean hasKey(String env) { String k = Env.get(env); return k != null && !k.isBlank(); }

    private boolean localUsable() { return localOn() && benchOk(LOCAL) && localReady(); }

    private boolean localReady() {
        BooleanSupplier s = localReady;
        if (s != null) return s.getAsBoolean();
        return executor != null && executor.localVisionReady(localModel());
    }

    private boolean benchOk(String tag) {
        Long until = benchedUntil.get(tag);
        return until == null || System.currentTimeMillis() >= until;
    }

    // ---- feed the outcome back: Prahari tracks gemini; Netra benches a fallback that keeps failing ----
    private void observe(String model, boolean ok, long ms) {
        if (prahari != null && PREFERRED.equals(model)) prahari.observe(PREFERRED, ok, ms);
        if (PREFERRED.equals(model)) return;   // gemini is never benched (see stages())
        int[] f = fails.computeIfAbsent(model, k -> new int[1]);
        synchronized (f) {
            if (ok) { f[0] = 0; benchedUntil.remove(model); }
            else if (++f[0] >= 2) benchedUntil.put(model, System.currentTimeMillis() + BENCH_MS);
        }
    }

    // ---- active-model + status (thread-safe via volatiles) ----
    private void recordResult(String winnerRaw, String primary) {
        if (winnerRaw == null) { status = Status.FAILED; return; }
        activeModel = shortName(winnerRaw);
        status = winnerRaw.equals(primary) ? Status.OK : Status.DEGRADED;   // DEGRADED = serving on a fallback
    }

    // ===================== status surface (fail loud) =====================

    public Status status() { return status; }
    public boolean ok() { return status == Status.OK; }
    public String activeModel() { return activeModel; }

    // ---- read-only introspection for the detail view ----
    public List<String> pool() { return POOL; }                 // POOL is an immutable List.of
    /** per-model health as Netra sees it: Prahari's view, Netra's own fallback bench, and the key/cooldown state. */
    public boolean modelUsable(String model) {
        if (LOCAL.equals(model)) return localUsable();
        return available(model) && benchOk(model) && (prahari == null || prahari.usable(model));
    }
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
        if (m.equals(LOCAL)) return "local:" + localModel();
        if (KEYED.containsKey(m)) return m;
        if (m.contains("gemma-4-31b")) return "gemma-31b";
        if (m.contains("gemma")) return "gemma-26b";
        if (m.contains("omni")) return "omni";
        if (m.contains("dots")) return "dots";
        return m;
    }
}
