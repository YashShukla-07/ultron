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
        return "Send a WhatsApp message in the background (does not bring WhatsApp to the front). Args: op=send, "
             + "to=<contact name OR phone number>, text=<message>, optional send=false to only pre-fill. Resolves "
             + "a name via Contacts; pass a full number (with country code) if the name isn't saved.";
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
        String resolvedName = to;
        if (looksLikeNumber(to)) {
            phone = normalizePhone(to);
        } else {
            ToolResult r = Osa.run(contactsScript(to), 15);
            if (!r.ok()) return contactsPermMap(r);
            List<String[]> matches = parseMatches(r.output());   // each: {name, phone}
            if (matches.isEmpty())
                return ToolResult.fail("No contact matching \"" + to + "\" with a phone number in Contacts. Tell me "
                        + "the number (with country code) and I'll send it.");
            if (matches.size() == 1) {
                resolvedName = matches.get(0)[0];
                phone = normalizePhone(matches.get(0)[1]);
            } else {
                // Siri-style: several people match - list them so the user can pick one, instead of failing.
                StringBuilder sb = new StringBuilder("Found " + matches.size() + " contacts matching \"" + to + "\":\n");
                int i = 1;
                for (String[] m : matches) sb.append(i++).append(". ").append(m[0]).append(" — ").append(m[1]).append("\n");
                sb.append("Which one? Reply \"send to <full name>\" (or paste the number), and I'll send \"")
                  .append(text).append("\".");
                return ToolResult.ok(sb.toString());
            }
        }
        if (phone == null || phone.length() < 7)
            return ToolResult.fail("that doesn't look like a valid phone number - include the country code.");

        // 2. open the exact chat with the message pre-filled, in the BACKGROUND (open -g = don't foreground).
        ToolResult open = Proc.run(List.of("open", "-g", buildUrl(phone, text)), 12);
        if (!open.ok())
            return ToolResult.fail("couldn't open WhatsApp (is WhatsApp Desktop installed?): " + open.error());

        if (!doSend)
            return ToolResult.ok("Loaded the chat with " + resolvedName + " in the background and pre-filled \"" + text
                    + "\" (WhatsApp not brought to the front). Not sent yet.");

        // 3. send WITHOUT bringing WhatsApp forward: press its Send button via Accessibility (AXPress works on a
        //    non-frontmost window), then hide the app so no window lingers. This is the only headless route -
        //    WhatsApp has no keystroke-free/scriptable send otherwise.
        ToolResult send = Osa.run(axSendScript(), 15);
        if (send.ok()) {
            Osa.run(hideScript(), 6);   // best-effort: keep it out of sight
            return ToolResult.ok("Sent \"" + text + "\" to " + resolvedName + " on WhatsApp - in the background.");
        }
        // headless send didn't work (WhatsApp often doesn't expose a scriptable Send button). Be honest rather
        // than silently yanking the window to the front, which is exactly what the user asked us not to do.
        ToolResult mapped = permMap(send, "WhatsApp");
        if (mapped.error() != null && mapped.error().contains("Accessibility permission")) return mapped;
        return ToolResult.fail("I loaded the chat with " + resolvedName + " in the background and pre-filled \"" + text
                + "\", but couldn't press Send without bringing WhatsApp to the front - it doesn't expose a "
                + "scriptable Send button. The message is ready in WhatsApp for you to hit Enter. (A truly "
                + "windowless WhatsApp send isn't possible from the desktop app; ask me about the API route if "
                + "you need it fully hands-off.)");
    }

    /** Press WhatsApp's Send button via Accessibility WITHOUT activating the app (headless). */
    static String axSendScript() {
        return "delay 2.5\n"
             + "tell application \"System Events\"\n"
             + "tell process \"WhatsApp\"\n"
             + "set didSend to false\n"
             + "repeat with b in (entire contents of front window)\n"
             + "try\n"
             + "if (role of b is \"AXButton\") then\n"
             + "set d to \"\"\n"
             + "try\n set d to (description of b as text)\n end try\n"
             + "if d is \"\" then\n try\n set d to (title of b as text)\n end try\n end if\n"
             + "if d contains \"Send\" or d contains \"send\" then\n"
             + "perform action \"AXPress\" of b\n"
             + "set didSend to true\n"
             + "exit repeat\n"
             + "end if\n"
             + "end if\n"
             + "end try\n"
             + "end repeat\n"
             + "if not didSend then error \"no scriptable Send button\"\n"
             + "return \"sent\"\n"
             + "end tell\n"
             + "end tell";
    }

    /** Hide WhatsApp (equivalent of Cmd-H) so its window doesn't linger after a background send. */
    static String hideScript() {
        return "tell application \"System Events\" to set visible of process \"WhatsApp\" to false";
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

    /** like {@link #normalizePhone} but keeps a leading '+' (iMessage handles want the +country-code form). */
    static String normalizePhoneKeepPlus(String s) {
        if (s == null) return null;
        boolean plus = s.trim().startsWith("+");
        String d = s.replaceAll("[^0-9]", "");
        return d.isEmpty() ? null : (plus ? "+" : "") + d;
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

    /** AppleScript listing EVERY Contacts person matching {@code name} that has a phone, one "name\tphone" per
     *  line (first phone each). Empty output = no match / no numbers. Lets the caller offer a pick when >1. */
    static String contactsScript(String name) {
        return "set outp to \"\"\n"
             + "tell application \"Contacts\"\n"
             + "set ppl to (every person whose name contains " + Osa.quote(name) + ")\n"
             + "repeat with p in ppl\n"
             + "if (count of phones of p) > 0 then\n"
             + "set outp to outp & (name of p) & tab & (value of item 1 of phones of p) & linefeed\n"
             + "end if\n"
             + "end repeat\n"
             + "end tell\n"
             + "return outp";
    }

    /**
     * Parse a natural WhatsApp request into {recipient, message}, or null if it isn't clearly one. Used by
     * FastRouter to route straight to this tool (so the planner can't wander off into a cliclick/ui flow).
     * Handles "send <msg> to <name> on whatsapp", "whatsapp <name> saying <msg>", "message <name> on whatsapp: <msg>".
     */
    static String[] parseGoal(String goal) {
        if (goal == null) return null;
        String g = goal.trim();
        String lo = g.toLowerCase();
        if (!lo.contains("whatsapp") && !lo.contains("whatsap") && !lo.matches(".*\\bwa\\b.*")) return null;

        String name = null, text = null;

        java.util.regex.Matcher mA = java.util.regex.Pattern.compile(
            "(?i)\\b(?:send|text|msg|message|shoot|drop|ping)\\s+(.+?)\\s+to\\s+(.+?)"
          + "(?:\\s+(?:on|via|through|in|using)\\s+whats?app?\\b.*)?$").matcher(g);
        if (mA.find()) { text = mA.group(1); name = mA.group(2); }

        // an explicit "saying …" / ": …" body always wins for the message
        java.util.regex.Matcher mSay = java.util.regex.Pattern.compile(
            "(?i)(?:\\bsaying\\b|\\bsays\\b|:|\\bthat says\\b)\\s*(.+)$").matcher(g);
        if (mSay.find()) { String s = mSay.group(1).trim(); if (!s.isEmpty()) text = s; }

        if (name == null) {   // "whatsapp <name> [on whatsapp] [saying <msg>]"
            java.util.regex.Matcher mB = java.util.regex.Pattern.compile(
                "(?i)\\b(?:whats?app?|wa|message|msg|text)\\s+(.+?)(?:\\s+(?:on|via)\\s+whats?app?)?"
              + "(?:\\s*(?:saying|says|:|-)\\s+(.+))?$").matcher(g);
            if (mB.find()) {
                name = mB.group(1);
                if (mB.group(2) != null && !mB.group(2).trim().isEmpty()) text = mB.group(2).trim();
            }
        }
        if (name == null || text == null) return null;
        name = cleanRecipient(name);
        text = cleanMessage(text);
        return (name.isEmpty() || text.isEmpty()) ? null : new String[]{ name, text };
    }

    private static String cleanRecipient(String s) {
        s = s.trim();
        s = s.replaceAll("(?i)\\s+(?:on|via|through|in|using)\\s+whats?app?.*$", "");
        s = s.replaceAll("(?i)\\s+(?:saying|says|that says|:|-).*$", "");
        s = s.replaceAll("^[\"'“”]+|[\"'“”.,!?]+$", "").trim();
        return s;
    }

    private static String cleanMessage(String s) {
        s = s.trim();
        s = s.replaceAll("(?i)\\s+(?:on|via|through|in|using)\\s+whats?app?.*$", "");
        s = s.replaceAll("(?i)^(?:a|an|the|message|msg|text|saying|says)\\s+", "");
        s = s.replaceAll("(?i)\\s+(?:message|msg)$", "");
        s = s.replaceAll("^[\"'“”]+|[\"'“”]+$", "").trim();
        return s;
    }

    /** parse the "name\tphone" lines from {@link #contactsScript} into {name, phone} pairs (max 12). */
    static java.util.List<String[]> parseMatches(String out) {
        java.util.List<String[]> list = new java.util.ArrayList<>();
        if (out == null) return list;
        for (String line : out.split("\n")) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String nm = line.substring(0, t).strip();
            String ph = line.substring(t + 1).strip();
            if (!nm.isEmpty() && !ph.isEmpty()) list.add(new String[]{ nm, ph });
            if (list.size() >= 12) break;
        }
        return list;
    }

    /** Map a Contacts-access failure to the actionable permission message. */
    private static ToolResult contactsPermMap(ToolResult r) {
        String e = r.error() == null ? "" : r.error().toLowerCase();
        if (e.contains("not authorized") || e.contains("not allowed") || e.contains("access") || e.contains("-1743"))
            return ToolResult.fail("Vyom needs permission to read Contacts. Grant it in System Settings > Privacy & "
                + "Security > Contacts (enable Vyom), then try again - or just give me the number with country code.");
        return r;
    }
}
