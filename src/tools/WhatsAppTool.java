import java.util.List;
import java.util.Map;

/**
 * whatsapp - send a WhatsApp message reliably on macOS. The general `ui` tool can't drive WhatsApp because
 * it's an Electron app that exposes no stable Accessibility controls (its search box / message field / Send
 * button have no scriptable names), and keystrokes only reach whatever window is focused. So this tool uses
 * WhatsApp's OWN deep link instead: it resolves the recipient to a phone number (from Contacts, or a number
 * you pass), opens whatsapp://send?phone=…&text=… which loads that exact chat with the message pre-filled,
 * and (unless send=false) presses Return to send it.
 *
 * Honest limits: opening the chat DOES bring WhatsApp forward for a moment - unavoidable, because sending is a
 * keystroke and keystrokes need focus (there is no background send API for WhatsApp). Auto-send needs the macOS
 * Accessibility permission (for the Return keypress); without it the message is left pre-filled for you to send.
 * If the name isn't in Contacts (or has no number) it says so instead of guessing - pass a number directly then.
 *
 * WRITE => gated: sending a message is an outward action, so the Gate confirms every call.
 */
public class WhatsAppTool implements Tool {

    public String name() { return "whatsapp"; }
    public String description() {
        return "Send a WhatsApp message. Args: op=send, to=<contact name OR phone number>, text=<message>, "
             + "optional send=false to only pre-fill the chat (default sends). Resolves a name via Contacts; "
             + "pass a full number (with country code) if the name isn't saved. Briefly foregrounds WhatsApp.";
    }
    public List<String> argNames() { return List.of("op", "to", "text", "send"); }
    public List<String> requiredArgs() { return List.of("to", "text"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "send a WhatsApp message to someone — the reliable path for WhatsApp (don't use ui/type for it, and never open web.whatsapp.com or ask the user to scan a QR)";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op != null && !op.equalsIgnoreCase("send")) return ToolResult.fail("unknown op: " + op + " (use send)");

        String to   = Proc.str(args, "to");
        String text = Proc.str(args, "text");
        if (to == null)   return ToolResult.fail("whatsapp needs 'to' (a contact name or phone number)");
        if (text == null) return ToolResult.fail("whatsapp needs 'text' (the message to send)");
        boolean doSend = !"false".equalsIgnoreCase(Proc.str(args, "send"));

        // 1. resolve the recipient to a phone number
        String phone;
        if (looksLikeNumber(to)) {
            phone = normalizePhone(to);
        } else {
            ToolResult r = Osa.run(contactsScript(to), 15);
            if (!r.ok()) return permMap(r, "Contacts");
            String out = r.output() == null ? "" : r.output().strip();
            if (out.equals("NOTFOUND"))
                return ToolResult.fail("No contact matching \"" + to + "\" in Contacts. Tell me the phone number "
                        + "(with country code) and I'll send it.");
            if (out.equals("NOPHONE"))
                return ToolResult.fail("\"" + to + "\" is in Contacts but has no phone number saved. Give me the "
                        + "number (with country code) and I'll send it.");
            phone = normalizePhone(out);
        }
        if (phone == null || phone.length() < 7)
            return ToolResult.fail("that doesn't look like a valid phone number - include the country code.");

        // 2. open the exact chat with the message pre-filled (WhatsApp's own deep link)
        ToolResult open = Proc.run(List.of("open", buildUrl(phone, text)), 12);
        if (!open.ok())
            return ToolResult.fail("couldn't open WhatsApp (is WhatsApp Desktop installed?): " + open.error());

        if (!doSend)
            return ToolResult.ok("Opened the chat with " + to + " and pre-filled \"" + text + "\" - press Enter in "
                    + "WhatsApp to send.");

        // 3. give WhatsApp a moment to load the chat, then press Return to send
        ToolResult send = Osa.run(
            "tell application \"WhatsApp\" to activate\ndelay 2.5\n"
          + "tell application \"System Events\" to key code 36", 12);   // key code 36 = Return
        if (!send.ok()) {
            ToolResult mapped = permMap(send, "WhatsApp");
            return ToolResult.fail("Pre-filled the message to " + to + ", but couldn't press Send: "
                    + (mapped.error() == null ? "unknown error" : mapped.error())
                    + " You can press Enter in WhatsApp to send it.");
        }
        return ToolResult.ok("Sent \"" + text + "\" to " + to + " on WhatsApp.");
    }

    /** Map a raw osascript failure to the actionable Accessibility-permission message where that's the cause. */
    private static ToolResult permMap(ToolResult r, String app) {
        String e = r.error() == null ? "" : r.error().toLowerCase();
        if (e.contains("assistive access") || e.contains("not allowed") || e.contains("-25211") || e.contains("1002"))
            return ToolResult.fail("Vyom needs macOS Accessibility permission to control " + app
                + ". Grant it in System Settings > Privacy & Security > Accessibility (enable Vyom), then try again.");
        return r;
    }

    // ---- pure helpers (package-visible so the test suite can assert them without sending anything) ----

    /** true if the recipient is a phone number, not a contact name (digits + optional + - ( ) spaces, >=7 digits). */
    static boolean looksLikeNumber(String s) {
        if (s == null) return false;
        String digits = s.replaceAll("[^0-9]", "");
        return digits.length() >= 7 && s.replaceAll("[0-9+()\\- ]", "").isEmpty();
    }

    /** reduce a phone string to the digits WhatsApp's deep link wants (country code included, no + or spaces). */
    static String normalizePhone(String s) {
        if (s == null) return null;
        String d = s.replaceAll("[^0-9]", "");
        return d.isEmpty() ? null : d;
    }

    /** the whatsapp:// deep link that opens a chat with the message pre-filled (spaces as %20, not +). */
    static String buildUrl(String phoneDigits, String text) {
        String enc;
        try {
            enc = java.net.URLEncoder.encode(text == null ? "" : text, java.nio.charset.StandardCharsets.UTF_8)
                    .replace("+", "%20");
        } catch (Exception e) { enc = ""; }
        return "whatsapp://send?phone=" + phoneDigits + "&text=" + enc;
    }

    /** AppleScript that returns the first phone of the first Contacts person matching {@code name}, or a marker. */
    static String contactsScript(String name) {
        return "tell application \"Contacts\"\n"
             + "set ppl to (every person whose name contains " + Osa.quote(name) + ")\n"
             + "if ppl is {} then return \"NOTFOUND\"\n"
             + "set p to item 1 of ppl\n"
             + "if (count of phones of p) is 0 then return \"NOPHONE\"\n"
             + "return value of item 1 of phones of p\n"
             + "end tell";
    }
}
