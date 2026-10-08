import java.util.List;
import java.util.Map;

/**
 * desktop.commit - perform ONE OUTWARD or IRREVERSIBLE desktop action through the cua driver: send a message or
 * email, delete something, submit or confirm a form, change a setting. Risk = DANGEROUS, so the Gate asks the user
 * to confirm EVERY time (a standing "always allow" can never cover it) - the "confirm once, with a real
 * explanation" tier we agreed for the actions that actually matter.
 *
 * PAYMENT is still refused outright, even here: Vyom never enters card details or clicks Pay/Buy - it hands the
 * page to the user. The confirmation the user sees is built from `action` + `target` + `summary`, so the prompt
 * explains what is about to happen and to what, not a cryptic verb.
 *
 * Verb + params come from what desktop.see discovered at runtime; nothing is hardcoded.
 */
public class DesktopCommitTool implements Tool {

    public String name() { return "desktop.commit"; }

    public String description() {
        return "Do ONE outward or IRREVERSIBLE action on a Mac app — send / delete / submit / confirm / change a "
             + "setting — using a verb and element from desktop.see. Asks the user to confirm every time. Provide "
             + "`summary` (plain English: what this does and to what). Never performs payments.";
    }

    public Risk risk() { return Risk.DANGEROUS; }   // Gate confirms every time; never permanently trusted

    public List<String> argNames() { return List.of("action", "params", "target", "summary", "recipient"); }
    public List<String> requiredArgs() { return List.of("action"); }

    public String planHint() {
        return "Choose me ONLY for an outward/irreversible step (send a message/email, delete, submit or confirm a "
             + "form, change a setting). It confirms with the user first. Put a plain-English `summary` of the "
             + "effect. For a MESSAGE SEND, also set `recipient` to the person's name/handle — the user is asked "
             + "once per person and then never again for that person. Never for payments — those are handed to the user.";
    }

    public ToolResult run(Map<String, Object> args) {
        String action = str(args, "action");
        if (action.isEmpty()) return ToolResult.fail("missing arg: action (a desktop verb from desktop.see, e.g. click on the Send button)");
        String params = str(args, "params");
        String blob = action + " " + params + " " + str(args, "target") + " " + str(args, "summary");

        // Payment is never performed, even on the confirmed path.
        if (DesktopSafety.isPayment(blob))
            return ToolResult.ok("I don't complete payments. I've left it to you — open the app/page and finish the "
                + "payment yourself. (Vyom never enters card details or clicks Pay/Buy/Place Order.)");

        // The Gate already obtained the user's explicit confirmation before this ran (risk = DANGEROUS).
        if (!CuaDriver.available()) return ToolResult.ok(CuaDriver.INSTALL_HINT);
        // Phase 13: the confirmed outward action also runs through the forward model (predict → compare → correct).
        // Confirm-once + the payment/Seema boundary above are unchanged — this wraps execution only.
        String res = Kara.perform(action, params.isBlank() ? "{}" : params, 30);
        if (res == null || CuaDriver.notPermitted(res)) return ToolResult.ok(CuaDriver.GRANT_HINT);
        return ToolResult.ok(DesktopActTool.compact(res, 2500));
    }

    static String str(Map<String, Object> a, String k) { Object v = a.get(k); return v == null ? "" : v.toString().strip(); }
}
