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

    /** Stop the driver daemon if Vyom started it (called on app close, like the other organs' stop()). */
    public void stop() { try { CuaDriver.shutdown(); } catch (Exception ignored) {} }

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
