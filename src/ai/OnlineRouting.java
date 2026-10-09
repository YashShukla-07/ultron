import java.util.ArrayList;
import java.util.List;

/**
 * Online routing correctness (docs/latency-baseline.md §A1.1, V2–V4 + the "draw" misroute). The standing rule:
 * ONLINE = cloud only — no local model is loaded while the cloud is the primary brain.
 *
 *   V2  the planner's local-action branch ("find my…", "open…", "read…") planned on the local 7B even online
 *       (~5 GB; a "find my file" turn took 111 s). Online it now plans in the cloud first.
 *   V4  the planner's online fallback to the local 7B when every planning cloud failed. It is now kept only when
 *       local models are allowed at all ({@link AiRouter#localEnabled}, the pattern Bodh/Nirnay/Samiksha/answer use);
 *       otherwise the planner ends on its conversational "ask" step, which answers through the cloud.
 *   V3  Gyan (background research) distilled on the local 7B when every cloud failed. Nobody is waiting on it, so
 *       while the cloud is the brain it now DEFERS (its pacing backs off) instead of loading a local model.
 *   draw  CloudPicker matched its image words as substrings ("draw" ⊂ "drawbacks"), racing a text question on the
 *       vision models. Image words now match whole words, and only route to vision when the goal carries an image.
 *
 * OFFLINE (or pinned LOCAL) behaviour is unchanged. VYOM_ONLINE_ROUTING in {0,false,no,off} restores the old routing.
 */
public final class OnlineRouting {

    private OnlineRouting() {}

    static final boolean DEFAULT_ON = true;

    public static boolean enabled() {
        try {
            String v = Env.get("VYOM_ONLINE_ROUTING");
            if (v == null || v.isBlank()) return DEFAULT_ON;
            String s = v.trim().toLowerCase();
            if (s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off")) return false;
            if (s.equals("1") || s.equals("true") || s.equals("yes") || s.equals("on")) return true;
            return DEFAULT_ON;
        } catch (Exception e) { return DEFAULT_ON; }
    }

    /** The planner's sentinel for "the cloud planning chain" in its model order. */
    static final String CLOUDS = "__CLOUDS__";
    static final String LOCAL_7B = "qwen2.5:7b";
    static final String LOCAL_30B = "vyom-think:30b";

    /**
     * The planner's model order. {@code cloudPrimary} = online, cloud enabled and at least one cloud configured.
     * Pure, so the routing is testable without a network or a model.
     */
    public static List<String> plannerOrder(boolean cloudPrimary, boolean localAction, boolean localEnabled,
                                            boolean complex) {
        if (!enabled()) return legacyPlannerOrder(cloudPrimary, localAction, complex);
        List<String> order = new ArrayList<>();
        if (cloudPrimary) {
            order.add(CLOUDS);                                   // V2: a local action plans in the cloud too
            if (localEnabled) order.add(LOCAL_7B);               // V4: the local fallback only where local is allowed
            return order;
        }
        if (!localEnabled) return order;                         // pinned ONLINE with no cloud reachable: no local model
        return legacyPlannerOrder(false, localAction, complex);  // offline / LOCAL pin: unchanged
    }

    /** The pre-fix order (VYOM_ONLINE_ROUTING=0), exactly as AiPlanner built it. */
    static List<String> legacyPlannerOrder(boolean cloudPrimary, boolean localAction, boolean complex) {
        if (localAction) return List.of(LOCAL_7B, LOCAL_7B);
        if (cloudPrimary) return List.of(CLOUDS, LOCAL_7B);
        if (complex) return List.of(LOCAL_30B, LOCAL_7B);
        return List.of(LOCAL_7B, LOCAL_7B);
    }

    /**
     * May background research (Gyan) fall back to a local model? Only when local is the chosen brain (pinned LOCAL:
     * cloud disabled, local enabled). While the cloud is the brain it defers instead (V3).
     */
    public static boolean backgroundMayUseLocal(boolean cloudEnabled, boolean localEnabled) {
        if (!enabled()) return true;
        return !cloudEnabled && localEnabled;
    }

    private static final java.util.regex.Pattern IMAGE_REF = java.util.regex.Pattern.compile(
        "(?i)(data:image/|\\.(png|jpe?g|gif|webp|heic|heif|bmp|tiff?)(?![a-z0-9]))");

    /** Does the goal carry an actual image — an image file path / URL, an attached image, or inline image data? */
    public static boolean hasImage(String goal) {
        return goal != null && IMAGE_REF.matcher(goal).find();
    }
}
