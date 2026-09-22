import java.util.List;
import java.util.Map;

/**
 * desktop.see - LOOK at the Mac desktop / a native app through the cua desktop-automation driver. READ-ONLY - it
 * never clicks, types, or changes anything, so it's SAFE and never needs approval. It's the eyes for later desktop
 * automation: Vyom inspects first, reasons about what it sees, and only then (with the gated action tools) acts.
 *
 * Uses the driver's own no-permission discovery read (get_accessibility_tree: running apps + visible windows) when
 * available. Verbs are DISCOVERED at runtime, never hardcoded, so this adapts to the installed driver version.
 * Degrades cleanly at every step: not installed -> install hint; installed but not permitted -> grant hint.
 */
public class DesktopSeeTool implements Tool {

    public String name() { return "desktop.see"; }

    public String description() {
        return "Look at the Mac desktop or a native app: read what apps/windows are open and what an app is "
             + "currently showing, so you can understand it. Read-only - never clicks or types.";
    }

    public Risk risk() { return Risk.SAFE; }

    public List<String> argNames() { return List.of("app"); }
    public List<String> requiredArgs() { return List.of(); }   // no target = a whole-desktop overview

    public String planHint() {
        return "Choose me when the intent is to inspect, read, or understand what a Mac APP or the desktop is "
             + "showing right now - before automating it. Not for websites (use the browser tools) and not for "
             + "file contents (use fs.read).";
    }

    public ToolResult run(Map<String, Object> args) {
        if (!CuaDriver.available()) return ToolResult.ok(CuaDriver.INSTALL_HINT);

        List<CuaDriver.Cap> caps = CuaDriver.discover();
        if (caps.isEmpty())
            return ToolResult.ok("cua-driver is installed but reported no capabilities — it may still be starting.\n"
                + CuaDriver.GRANT_HINT);

        StringBuilder sb = new StringBuilder("Desktop driver ready (" + caps.size() + " capabilities). Key ones:\n");
        for (CuaDriver.Cap c : caps) {
            String n = c.name.toLowerCase();
            if (n.startsWith("get_") || n.equals("list_apps") || n.equals("list_windows")
                    || n.equals("click") || n.equals("type_text") || n.equals("invoke_menu"))
                sb.append("  • ").append(c.name).append(c.description.isBlank() ? "" : " — " + brief(c.description)).append('\n');
        }

        // The current view: use the driver's own no-permission discovery read if it advertises one; otherwise
        // fall back to any read-only verb it exposes. We pick among the driver's OWN described verbs - never a
        // Vyom keyword rule over the user's words.
        CuaDriver.Cap look = pickReadVerb(caps);
        if (look == null) return ToolResult.ok(sb.append("\n(No read-only inspection verb advertised.)").toString().strip());

        String res = CuaDriver.call(look.name, "{}", 20);
        if (res == null || CuaDriver.notPermitted(res)) {
            sb.append('\n').append(CuaDriver.GRANT_HINT);
            return ToolResult.ok(sb.toString().strip());
        }
        sb.append("\nCurrent desktop (via ").append(look.name).append("):\n").append(compact(res, 3000));
        return ToolResult.ok(sb.toString().strip());
    }

    /** Prefer the driver's fast no-TCC discovery read (get_accessibility_tree); else the first advertised verb
     *  that reads without acting - decided by the driver's OWN name/description, not a rule over user text. */
    private static CuaDriver.Cap pickReadVerb(List<CuaDriver.Cap> caps) {
        for (CuaDriver.Cap c : caps) if (c.name.equals("get_accessibility_tree")) return c;
        for (CuaDriver.Cap c : caps) {
            String n = (c.name + " " + c.description).toLowerCase();
            boolean reads = n.contains("snapshot") || n.contains("return") || n.contains("read") || n.contains("list")
                         || n.contains("report") || n.contains("state") || n.contains("capture");
            boolean acts = n.contains("click") || n.contains("type") || n.contains("press") || n.contains("scroll")
                        || n.contains("drag") || n.contains("hotkey") || n.contains("launch") || n.contains("kill")
                        || n.contains("set_") || n.contains("write") || n.contains("navigate");
            if (reads && !acts) return c;
        }
        return null;
    }

    private static String brief(String s) { return s.length() <= 80 ? s : s.substring(0, 80).strip() + "…"; }
    private static String compact(String s, int max) {
        String t = s == null ? "" : s.strip();
        return t.length() <= max ? t : t.substring(0, max) + " …[truncated]";
    }
}
