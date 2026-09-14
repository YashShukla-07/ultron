import java.util.List;
import java.util.Map;

/**
 * imessage - send an iMessage through Messages.app via AppleScript. Unlike WhatsApp (Electron, no scriptable
 * send), Messages exposes a real scripting command, so this sends FULLY in the background: no window is opened
 * or focused at all. Resolves a contact name to a handle (phone with country code, or email) via Contacts, or
 * takes a handle directly. If several contacts match a name, it lists them so the user can pick one.
 *
 * WRITE => gated. First use will prompt macOS for permission to control Messages (Automation); if denied, it
 * returns one clear instruction. The recipient must be reachable on iMessage (blue-bubble); SMS isn't sent here.
 */
public class MessagesTool implements Tool {

    public String name() { return "imessage"; }
    public String description() {
        return "Send an iMessage via Messages.app - fully in the background, no window shown. Args: op=send, "
             + "to=<contact name, phone number, or email>, text=<message>. Resolves a name via Contacts. The "
             + "recipient must be on iMessage. Use this for a truly windowless text; use whatsapp for WhatsApp.";
    }
    public List<String> argNames() { return List.of("op", "to", "text"); }
    public List<String> requiredArgs() { return List.of("to", "text"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "send an iMessage / text someone through Messages, silently in the background (no window) — the fully-headless alternative to whatsapp";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op != null && !op.equalsIgnoreCase("send")) return ToolResult.fail("unknown op: " + op + " (use send)");
        String to   = Proc.str(args, "to");
        String text = Proc.str(args, "text");
        if (to == null)   return ToolResult.fail("imessage needs 'to' (a contact name, number, or email)");
        if (text == null) return ToolResult.fail("imessage needs 'text' (the message to send)");

        // 1. resolve to a handle (phone with country code, or email)
        String handle, resolvedName = to;
        if (isHandle(to)) {
            handle = to.contains("@") ? to.trim() : WhatsAppTool.normalizePhoneKeepPlus(to);
        } else {
            ToolResult r = Osa.run(WhatsAppTool.contactsScript(to), 15);
            if (!r.ok()) {
                String e = r.error() == null ? "" : r.error().toLowerCase();
                if (e.contains("not authorized") || e.contains("access") || e.contains("-1743"))
                    return ToolResult.fail("Vyom needs permission to read Contacts (System Settings > Privacy & "
                        + "Security > Contacts), or just give me the number/email.");
                return r;
            }
            List<String[]> matches = WhatsAppTool.parseMatches(r.output());
            if (matches.isEmpty())
                return ToolResult.fail("No contact matching \"" + to + "\" with a number in Contacts. Give me the "
                    + "number (with country code) or an email and I'll send it.");
            if (matches.size() > 1) {
                StringBuilder sb = new StringBuilder("Found " + matches.size() + " contacts matching \"" + to + "\":\n");
                int i = 1;
                for (String[] m : matches) sb.append(i++).append(". ").append(m[0]).append(" — ").append(m[1]).append("\n");
                sb.append("Which one? Reply \"imessage <full name> saying ").append(text).append("\" (or give the number).");
                return ToolResult.ok(sb.toString());
            }
            resolvedName = matches.get(0)[0];
            handle = WhatsAppTool.normalizePhoneKeepPlus(matches.get(0)[1]);
        }
        if (handle == null || handle.isBlank()) return ToolResult.fail("couldn't work out a valid iMessage handle for " + to);

        // 2. send it - Messages scripts headlessly, so nothing appears on screen
        ToolResult send = Osa.run(sendScript(handle, text), 15);
        if (send.ok()) return ToolResult.ok("Sent \"" + text + "\" to " + resolvedName + " via iMessage - in the background.");

        String e = send.error() == null ? "" : send.error().toLowerCase();
        if (e.contains("not authorized") || e.contains("not allowed") || e.contains("-1743") || e.contains("assistive"))
            return ToolResult.fail("Vyom needs permission to control Messages. Grant it in System Settings > Privacy "
                + "& Security > Automation (allow Vyom to control Messages), then try again.");
        if (e.contains("invalid handle") || e.contains("buddy") || e.contains("-1728"))
            return ToolResult.fail(resolvedName + " doesn't appear to be reachable on iMessage from this Mac. Try a "
                + "different number/email, or send it on WhatsApp instead.");
        return send;
    }

    // ---- pure helpers (package-visible for tests) ----

    /** a handle is a phone number or an email - anything else is a contact name to resolve. */
    static boolean isHandle(String s) {
        if (s == null) return false;
        if (s.contains("@") && s.contains(".")) return true;
        return WhatsAppTool.looksLikeNumber(s);
    }

    /** AppleScript that sends {@code text} to {@code handle} over iMessage, with both values safely quoted. */
    static String sendScript(String handle, String text) {
        return "tell application \"Messages\"\n"
             + "set targetService to 1st service whose service type = iMessage\n"
             + "set targetBuddy to buddy " + Osa.quote(handle) + " of targetService\n"
             + "send " + Osa.quote(text) + " to targetBuddy\n"
             + "end tell";
    }

    /**
     * Parse a natural "text/imessage someone" request into {recipient, message}, or null. Keyed on the
     * imessage/messages/text vocabulary so it never steals a plain sentence. Used by FastRouter to route
     * straight here. Forms: "imessage <name> saying <msg>", "text <name>: <msg>", "send <msg> to <name> on
     * imessage", "text <name> <msg>".
     */
    static String[] parseGoal(String goal) {
        if (goal == null) return null;
        String g = goal.trim();
        String lo = g.toLowerCase();
        boolean keyed = lo.contains("imessage") || lo.contains("i message")
             || lo.matches("(?i)^(?:text|message|msg)\\b.*") || lo.contains("on messages") || lo.contains("via messages");
        if (!keyed) return null;
        if (lo.contains("whatsapp") || lo.contains("whatsap")) return null;   // that's WhatsApp's route

        String name = null, text = null;

        java.util.regex.Matcher mA = java.util.regex.Pattern.compile(
            "(?i)\\b(?:send|text|msg|message|imessage)\\s+(.+?)\\s+to\\s+(.+?)"
          + "(?:\\s+(?:on|via|through|using)\\s+(?:i\\s?message|messages)\\b.*)?$").matcher(g);
        if (mA.find()) { text = mA.group(1); name = mA.group(2); }

        java.util.regex.Matcher mSay = java.util.regex.Pattern.compile(
            "(?i)(?:\\bsaying\\b|\\bsays\\b|:|\\bthat says\\b)\\s*(.+)$").matcher(g);
        if (mSay.find()) { String s = mSay.group(1).trim(); if (!s.isEmpty()) text = s; }

        if (name == null) {
            // "imessage/text <name> saying|: <msg>" — name is everything up to the separator (so multi-word names work)
            java.util.regex.Matcher mSep = java.util.regex.Pattern.compile(
                "(?i)^\\s*(?:imessage|i\\s?message|text|message|msg)\\s+(.+?)\\s*(?:saying|says|that says|:|-)\\s+(.+)$").matcher(g);
            if (mSep.find()) {
                name = mSep.group(1);
                if (text == null) text = mSep.group(2).trim();
            } else {
                // "text <name> <msg>" with no separator — take the first token as the name
                java.util.regex.Matcher mBare = java.util.regex.Pattern.compile(
                    "(?i)^\\s*(?:imessage|i\\s?message|text|message|msg)\\s+(\\S+)\\s+(.+)$").matcher(g);
                if (mBare.find()) {
                    name = mBare.group(1);
                    if (text == null) text = mBare.group(2).trim();
                }
            }
        }
        if (name == null || text == null) return null;
        name = clean(name); text = clean(text);
        return (name.isEmpty() || text.isEmpty()) ? null : new String[]{ name, text };
    }

    private static String clean(String s) {
        s = s.trim();
        s = s.replaceAll("(?i)\\s+(?:on|via|through|using)\\s+(?:i\\s?message|messages)\\b.*$", "");
        s = s.replaceAll("(?i)\\s+(?:saying|says|that says|:|-)\\s.*$", "");
        s = s.replaceAll("(?i)^(?:a|an|the|message|msg|text|saying|says)\\s+", "");
        s = s.replaceAll("^[\"'“”]+|[\"'“”.,!?]+$", "").trim();
        return s;
    }
}
