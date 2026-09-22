import com.google.gson.JsonObject;

import java.util.List;
import java.util.Map;

/**
 * desktop.see - LOOK at a native Mac app through the cua desktop-automation driver: what capabilities the driver
 * exposes and (best effort) a read of the current app's on-screen state. READ-ONLY - it never clicks, types, or
 * changes anything, so it's SAFE and never needs approval. It's the eyes for later desktop automation: Vyom
 * inspects an app first, reasons about it, and only then (with the gated action tools) does something.
 *
 * Phase 1 (inspect-only): if the driver isn't installed it returns clear install guidance; if it is, it reports
 * the driver's live capabilities and attempts an inspect through whatever "observe/screenshot/accessibility" verb
 * the driver advertises. The exact action verbs are DISCOVERED at runtime (never hardcoded), so this adapts to the
 * installed driver version instead of matching fixed keywords.
 */
public class DesktopSeeTool implements Tool {

    public String name() { return "desktop.see"; }

    public String description() {
        return "Look at a native Mac desktop application: read what it is currently showing (its controls, text, "
             + "and state) so you can understand it. Read-only - never clicks or types.";
    }

    public Risk risk() { return Risk.SAFE; }

    public List<String> argNames() { return List.of("app"); }
    public List<String> requiredArgs() { return List.of(); }   // no target = the frontmost app

    public String planHint() {
        return "Choose me when the intent is to inspect, read, or understand what a Mac APP is showing right now - "
             + "before automating it. Not for websites (use the browser tools) and not for file contents (use fs.read).";
    }

    public ToolResult run(Map<String, Object> args) {
        if (!CuaDriver.available()) return ToolResult.ok(CuaDriver.INSTALL_HINT);

        List<CuaDriver.Cap> caps = CuaDriver.discover();
        if (caps.isEmpty())
            return ToolResult.ok("cua-driver is installed but didn't report any capabilities (it may need "
                + "Accessibility permission, or a moment to start). Grant it in System Settings › Privacy & "
                + "Security › Accessibility, then try again.");

        StringBuilder sb = new StringBuilder("Desktop driver ready. It can:\n");
        for (CuaDriver.Cap c : caps)
            sb.append("  • ").append(c.name).append(c.description.isBlank() ? "" : " — " + c.description).append('\n');

        // Best-effort inspect: use whatever read verb THIS driver advertises (its own name/description tells us -
        // we don't hardcode a verb). If none is obviously read-only, we just report the capabilities above.
        CuaDriver.Cap look = pickReadVerb(caps);
        if (look != null) {
            JsonObject a = new JsonObject();
            Object app = args.get("app");
            if (app != null && !app.toString().isBlank()) a.addProperty("app", app.toString().trim());
            JsonObject res = CuaDriver.callTool(look.name, a, 20);
            if (res != null) sb.append("\nCurrent view (via ").append(look.name).append("):\n").append(compact(res.toString(), 3000));
            else sb.append("\n(Couldn't read the current view via ").append(look.name).append(" — the app may need to be open/focused.)");
        }
        return ToolResult.ok(sb.toString().strip());
    }

    /** Pick a READ-ONLY verb from what the driver advertises, by its own name/description - not a Vyom keyword
     *  rule over user text. Conservative: only obvious observe/inspect/screenshot reads, never an action verb. */
    private static CuaDriver.Cap pickReadVerb(List<CuaDriver.Cap> caps) {
        for (CuaDriver.Cap c : caps) {
            String n = (c.name + " " + c.description).toLowerCase();
            boolean read = n.contains("screenshot") || n.contains("snapshot") || n.contains("observe")
                        || n.contains("accessibility") || n.contains("inspect") || n.contains("read")
                        || n.contains("describe") || n.contains("get_state") || n.contains("ui tree") || n.contains("ui_tree");
            boolean acts = n.contains("click") || n.contains("type") || n.contains("press") || n.contains("scroll")
                        || n.contains("drag") || n.contains("key") || n.contains("write") || n.contains("open");
            if (read && !acts) return c;
        }
        return null;
    }

    private static String compact(String s, int max) {
        String t = s == null ? "" : s.strip();
        return t.length() <= max ? t : t.substring(0, max) + " …[truncated]";
    }
}
