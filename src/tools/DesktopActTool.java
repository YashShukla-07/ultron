import java.util.List;
import java.util.Map;

/**
 * desktop.act - perform ONE ordinary, REVERSIBLE action on a native Mac app through the cua driver: click a
 * control, type into a field, scroll, open a menu. Risk = WRITE, so once you trust it (or Svaraj learns it's
 * reversible + safe) it stops nagging - that's the "not hectic" tier.
 *
 * Two hard guards make that safe:
 *   • PAYMENT is never performed - Vyom hands the page to the user (never enters card details or clicks Pay/Buy).
 *   • An OUTWARD / irreversible action (send, delete, submit, confirm…) is REFUSED here and redirected to
 *     desktop.commit, which confirms every time. This net catches an outward action that reached this trusted
 *     tool by mistake, so a standing "always allow" can never silently send or delete.
 *
 * The verb + params come from what desktop.see discovered at runtime (element indices, tool names) - nothing is
 * hardcoded, and the model chooses them by understanding the task.
 */
public class DesktopActTool implements Tool {

    public String name() { return "desktop.act"; }

    public String description() {
        return "Do ONE ordinary, reversible action on a Mac app (click / type / scroll / open a menu), using a "
             + "verb and element from desktop.see. For anything outward or irreversible (send, delete, submit, "
             + "confirm, settings) use desktop.commit instead. Never used for payments.";
    }

    public Risk risk() { return Risk.WRITE; }

    public List<String> argNames() { return List.of("action", "params", "target"); }
    public List<String> requiredArgs() { return List.of("action"); }

    public String planHint() {
        return "Choose me for a reversible UI step on a Mac app (click a button, fill a field, scroll). Use "
             + "desktop.commit for an outward/irreversible step (send/delete/submit/confirm) and never act on a "
             + "payment. Get the app's clickable elements from desktop.see first.";
    }

    public ToolResult run(Map<String, Object> args) {
        String action = str(args, "action");
        if (action.isEmpty()) return ToolResult.fail("missing arg: action (a desktop verb from desktop.see, e.g. click / type_text)");
        String params = str(args, "params");
        String target = str(args, "target");
        String blob = action + " " + params + " " + target;

        if (DesktopSafety.isPayment(blob))
            return ToolResult.ok("I don't complete payments. I've left it to you — open the app/page and finish the "
                + "payment yourself. (Vyom never enters card details or clicks Pay/Buy/Place Order.)");

        String outward = DesktopSafety.outwardCue(blob);
        if (outward != null)
            return ToolResult.fail("That looks outward/irreversible (\"" + outward + "\"). Use desktop.commit for it "
                + "so it's confirmed first — I won't do it on the un-nagged path.");

        if (!CuaDriver.available()) return ToolResult.ok(CuaDriver.INSTALL_HINT);
        // Phase 13: run the action through the cerebellar forward model (predict → compare → correct → skill
        // confidence / reorient-on-surprise). The safety gates above are unchanged; this wraps execution only.
        String res = Kara.perform(action, params.isBlank() ? "{}" : params, 30);
        if (res == null || CuaDriver.notPermitted(res)) return ToolResult.ok(CuaDriver.GRANT_HINT);
        return ToolResult.ok(compact(res, 2500));
    }

    static String str(Map<String, Object> a, String k) { Object v = a.get(k); return v == null ? "" : v.toString().strip(); }
    static String compact(String s, int max) { String t = s == null ? "" : s.strip(); return t.length() <= max ? t : t.substring(0, max) + " …[truncated]"; }
}
