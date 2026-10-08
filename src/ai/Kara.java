/**
 * Kara (कर · "the hand") - Vyom's HANDS, the desktop-automation faculty, a peer of Netra (नेत्र · the eyes) and
 * Vaani (वाणी · the voice). Where Netra sees the screen and Vaani speaks, Kara ACTS on native apps - clicking,
 * typing, and running workflows through the cua driver (see {@link CuaDriver}). It's a thin faculty over the
 * driver bridge: it owns the driver's lifecycle handoff and reports health the same way the other organs do
 * (status / ok / summary), so the HUD and Prahari can watch it like any other agent.
 *
 * Status is a cheap, cached snapshot refreshed off-thread, so summary()/ok() never block the HUD (probing the
 * driver spawns a subprocess). Everything degrades cleanly: no driver -> OFFLINE, driver but no macOS grant ->
 * NEEDS_SETUP, granted + reachable -> READY.
 */
public final class Kara {

    public enum Status { OFFLINE, NEEDS_SETUP, READY }

    /** The eyes. Kara (the hands) asks Netra to interpret what it captures on screen - true hands↔eyes
     *  coordination: cua grabs the pixels, Netra (Vyom's vision faculty) reads them. May be null (then the
     *  visual read degrades to a plain "vision not wired" note; the AX-tree path via desktop.see is unaffected). */
    private final Netra netra;

    public Kara() { this(null); }
    public Kara(Netra netra) { this.netra = netra; }

    private volatile Status status = Status.OFFLINE;
    private volatile int tools = 0;
    private volatile long lastRefresh = 0;
    private volatile boolean refreshing = false;
    private static final long TTL_MS = 20_000;   // re-probe the driver at most this often

    /** Current health (cached; kicks a background refresh when stale). Never blocks. */
    public Status status() { maybeRefresh(); return status; }

    /** Is the hands-faculty ready to act right now? (installed + permitted + reachable). */
    public boolean ok() { maybeRefresh(); return status == Status.READY; }

    /** Compact HUD line, mirroring "netra …" / "vaani …": "kara N tools" / "kara grant?" / "kara off". */
    public String summary() {
        maybeRefresh();
        switch (status) {
            case READY:      return "kara " + tools + " tools";
            case NEEDS_SETUP: return "kara grant?";
            default:          return "kara off";
        }
    }

    /** number of desktop verbs the driver currently exposes (0 until first READY probe). */
    public int toolCount() { return tools; }

    /**
     * Hands + eyes together: capture what's on screen through cua (the hands) and have Netra (the eyes) interpret
     * it. This is the coordination point between the faculties - the hands can't reason about pixels, so they lean
     * on the vision organ. Returns Netra's reading, or a clear degrade note (no driver / not permitted / vision
     * not wired). {@code question} steers the read ("what's the error dialog say?"); blank = a general describe.
     */
    public String see(String question) {
        if (netra == null) return "(vision faculty not wired — can't interpret the screen)";
        if (!CuaDriver.available()) return CuaDriver.INSTALL_HINT;
        String res = CuaDriver.call("get_desktop_state", "{}", 30);
        if (res == null || CuaDriver.notPermitted(res)) return CuaDriver.GRANT_HINT;
        String b64;
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(res).getAsJsonObject();
            b64 = o.has("screenshot_png_b64") ? o.get("screenshot_png_b64").getAsString() : "";
        } catch (Exception e) { return "(couldn't read the screen capture)"; }
        if (b64.isBlank()) return "(the driver returned no screenshot)";
        String q = (question == null || question.isBlank()) ? "Describe what is currently on the screen." : question;
        Netra.Result r = netra.see(b64, "data:image/png;base64," + b64, q);
        return (r == null || r.answer() == null || r.answer().isBlank()) ? "(the eyes couldn't read the screen)" : r.answer();
    }

    /** Stop the driver daemon if Vyom started it (called on app close, like the other organs' stop()). */
    public void stop() { try { CuaDriver.shutdown(); } catch (Exception ignored) {} }

    /**
     * Phase 13 (action mastery): run ONE cua desktop action through the cerebellar FORWARD MODEL — predict its
     * outcome, execute it, then compare actual-vs-predicted and correct (the action RPE raises/lowers this verb's
     * skill confidence in Playbook, and a LARGE surprise arms the reorient breaker). This is the hands getting the
     * mind's forward model: {@code Sanchalan.observe} logs predicted-vs-actual + the signed error for every outward
     * action, exactly as it does for a plan tool-step. The Seema / DesktopSafety gate + confirm-once are UNCHANGED —
     * they run in the CALLER, before this; this wraps the EXECUTION only and never alters the result. Degrades to a
     * plain {@link CuaDriver#call} when the model is unwired (tests / before boot). No new autonomy.
     */
    public static String perform(String verb, String argsJson, int timeoutSec) {
        Sanchalan sx = Sanchalan.I;
        Sanchalan.Prediction pred = null;
        try { if (sx != null && verb != null && !verb.isBlank()) pred = sx.predict(new Step(verb, java.util.Map.of()), null); }
        catch (Throwable ignore) {}
        String res = CuaDriver.call(verb, argsJson, timeoutSec);
        try {
            if (sx != null && pred != null) {
                boolean ok = res != null && !CuaDriver.notPermitted(res)
                        && !res.regionMatches(true, 0, "exit ", 0, 5) && !res.toLowerCase().contains("timed out");
                sx.observe(pred, 0, ok, ok ? null : res);   // compare + correct → skill confidence + (on a surprise) reorient
            }
        } catch (Throwable ignore) {}
        return res;
    }

    private void maybeRefresh() {
        long now = System.currentTimeMillis();
        if (refreshing || now - lastRefresh < TTL_MS) return;
        refreshing = true;
        lastRefresh = now;
        Thread t = new Thread(() -> {
            try {
                if (!CuaDriver.available()) { status = Status.OFFLINE; tools = 0; return; }
                int n = CuaDriver.discover().size();          // list-tools: standalone, no grants needed
                tools = n;
                String perm = CuaDriver.permissionStatus().toLowerCase();
                boolean granted = perm.contains("granted") && !perm.contains("pending") && !perm.contains("not running");
                status = granted ? Status.READY : (n > 0 ? Status.NEEDS_SETUP : Status.NEEDS_SETUP);
            } catch (Exception e) {
                status = Status.OFFLINE;
            } finally {
                refreshing = false;
            }
        }, "kara-status");
        t.setDaemon(true);
        t.start();
    }
}
