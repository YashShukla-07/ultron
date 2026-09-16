import java.util.List;

/**
 * Sampark ("contact / connection") — Vyom's conversational messaging layer.
 *
 * It lets you talk to people the way you'd tell a human assistant, without spelling out the platform:
 *   "send paaa hello"                -> WhatsApp is the default; resolve "paaa" from Contacts and send.
 *   (two people match)               -> Vyom lists them; you answer "1"/"2" (or tap) to pick.
 *   "reply I'll be there"            -> goes to whoever you were last talking to, on that same platform.
 *
 * This class is the STATE + PURE PARSERS (unit-tested without any I/O). The engine ({@link VyomEngine})
 * owns the Contacts lookup and the gated send, calling these parsers to understand intent and holding one
 * {@code Sampark} instance for the pending-pick list and the last recipient.
 *
 * WhatsApp is the default because that's what the user actually uses; a goal that NAMES another platform
 * (imessage/telegram/discord/slack/email) is left for the normal planner, so this never hijacks those.
 */
public final class Sampark {

    /** A parsed send request: who, what, and whether the phrasing is strong enough to claim as messaging. */
    public record Send(String name, String text, boolean strong) {}

    // ---- session state (in-memory: reply-context is inherently short-lived) ----
    private List<String[]> pending;   // {name, phone} candidates awaiting a pick
    private String pendingText;       // the message to send once one is picked
    private String lastName, lastHandle, lastPlatform;   // the last person we messaged (for "reply")

    // ===================== state =====================

    public void setPending(List<String[]> matches, String text) { this.pending = matches; this.pendingText = text; }
    public boolean hasPending() { return pending != null && !pending.isEmpty(); }
    public int pendingCount() { return pending == null ? 0 : pending.size(); }
    public String pendingText() { return pendingText; }

    /** Labels for the clickable pick chips ("Name — +91…"), or empty when nothing is pending. */
    public List<String> pendingLabels() {
        List<String> out = new java.util.ArrayList<>();
        if (pending != null) for (String[] m : pending) out.add(m[0] + " — " + m[1]);
        return out;
    }

    /** Resolve a 1-based pick to its {name, phone}, or null if out of range. Does not clear (caller decides). */
    public String[] pick(int oneBased) {
        if (pending == null || oneBased < 1 || oneBased > pending.size()) return null;
        return pending.get(oneBased - 1);
    }

    public void clearPending() { pending = null; pendingText = null; }

    /** Remember who we just messaged so a bare "reply …" can continue the thread. */
    public void remember(String name, String handle, String platform) {
        this.lastName = name; this.lastHandle = handle; this.lastPlatform = platform;
    }
    public boolean hasLast() { return lastHandle != null; }
    public String lastName() { return lastName; }
    public String lastHandle() { return lastHandle; }
    public String lastPlatform() { return lastPlatform; }

    // ===================== pure parsers (unit-tested) =====================

    private static final java.util.regex.Pattern SEND = java.util.regex.Pattern.compile(
        "(?i)^(?:pls\\s+|please\\s+|hey\\s+|ok\\s+|can\\s+you\\s+|could\\s+you\\s+|go\\s+)*"
      + "(send|message|msg|text|whats?app?|wtsp|wa|dm|ping)\\b\\s*(.*)$");

    /** Parse a WhatsApp-default send. Handles recipient-first ("send paaa hi", "send to paaa hi") and
     *  message-first ("send hi to paaa"), plus an explicit body ("… saying hi" / "…: hi"). Null if not a send.
     *  {@code strong} is true when the phrasing clearly means "send a message" (verb send/whatsapp/dm, or an
     *  explicit "to <name>"/"saying …") — so the engine can fall through on a weak, unresolved guess. */
    public static Send parseSend(String goal) {
        if (goal == null) return null;
        java.util.regex.Matcher v = SEND.matcher(goal.strip());
        if (!v.find()) return null;
        String verb = v.group(1).toLowerCase();
        String rest = v.group(2) == null ? "" : v.group(2).strip();
        rest = rest.replaceFirst("(?i)^(?:a|an|the)\\s+", "");
        rest = rest.replaceFirst("(?i)^(?:message|msg|text)\\s+", "");
        if (rest.isEmpty()) return null;

        boolean strongVerb = verb.startsWith("send") || verb.startsWith("what") || verb.equals("wa")
                          || verb.equals("wtsp") || verb.equals("dm");
        String name, text;
        boolean explicit = false;

        java.util.regex.Matcher say = java.util.regex.Pattern.compile(
            "(?i)^(.*?)\\s*(?:\\bsaying\\b|\\bsays\\b|\\bthat\\s+says\\b|:|—)\\s*(.+)$").matcher(rest);
        if (say.find()) {                                   // explicit body wins ("… saying hi", "…: hi")
            name = recipient(say.group(1).strip());
            text = say.group(2).strip();
            explicit = true;
        } else if (rest.matches("(?i)^to\\s+\\S.*")) {       // "to <name> <text>" (recipient-first)
            String[] nt = firstWordRest(rest.replaceFirst("(?i)^to\\s+", ""));
            name = nt[0]; text = nt[1];
            explicit = true;
        } else {
            java.util.regex.Matcher tm = java.util.regex.Pattern.compile(
                "(?i)^(.*\\S)\\s+to\\s+(\\S.*)$").matcher(rest);
            if (tm.find()) {                                 // "<text> to <name>" (message-first, last "to")
                text = tm.group(1).strip();
                name = tm.group(2).strip();
                explicit = true;
            } else {                                         // "<name> <text>" (recipient-first, no "to")
                String[] nt = firstWordRest(rest);
                name = nt[0]; text = nt[1];
            }
        }
        name = cleanName(name);
        text = text == null ? "" : text.strip().replaceAll("^[\"'“”]+|[\"'“”]+$", "").strip();
        if (name.isEmpty() || text.isEmpty() || isBadRecipient(name)) return null;
        return new Send(name, text, strongVerb || explicit);
    }

    /** Parse a bare pick — "2", "the first one", "number 3", "second" — to a 1-based index, or -1. */
    public static int parsePick(String goal) {
        if (goal == null) return -1;
        String g = goal.strip().toLowerCase()
                .replaceAll("^(?:send\\s+to\\s+|send\\s+|pick\\s+|choose\\s+|the\\s+)+", "")
                .replaceAll("[.!)\\s]+$", "").strip();
        if (g.matches("\\d{1,2}")) return Integer.parseInt(g);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:number|option|no\\.?|#)\\s*(\\d{1,2})").matcher(g);
        if (m.find()) return Integer.parseInt(m.group(1));
        switch (g.replace(" one", "").strip()) {
            case "first": case "1st": return 1;
            case "second": case "2nd": return 2;
            case "third": case "3rd": return 3;
            case "fourth": case "4th": return 4;
            case "fifth": case "5th": return 5;
            default: return -1;
        }
    }

    /** Parse "reply …" -> {name-or-null, text}, or null if it isn't a reply. "reply to <name> <text>" targets
     *  that name; a plain "reply <text>" targets the last thread (name null). */
    public static String[] parseReply(String goal) {
        if (goal == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^reply\\b\\s*(.*)$").matcher(goal.strip());
        if (!m.find()) return null;
        String rest = m.group(1).strip().replaceFirst("(?i)^(?:saying|says|with|:)\\s*", "").strip();
        java.util.regex.Matcher t = java.util.regex.Pattern.compile("(?i)^to\\s+(\\S+)\\s+(.+)$").matcher(rest);
        if (t.find()) return new String[]{ t.group(1), t.group(2).strip() };
        return new String[]{ null, rest };
    }

    /** Names that aren't real recipients (reflexive / collective / interrogative), so a "send" isn't hijacked. */
    private static final java.util.Set<String> BAD = java.util.Set.of(
        "me", "myself", "i", "us", "them", "everyone", "everybody", "all", "you", "yourself",
        "this", "that", "it", "there", "here", "who", "what", "where", "when", "why", "how");

    private static boolean isBadRecipient(String name) {
        String n = name.toLowerCase().strip();
        return n.isEmpty() || n.length() == 1 || BAD.contains(n);
    }

    private static String stripLeadingTo(String s) { return s.replaceFirst("(?i)^to\\s+", "").strip(); }

    private static String[] firstWordRest(String s) {
        s = stripLeadingTo(s).strip();
        int sp = s.indexOf(' ');
        return sp < 0 ? new String[]{ s, "" } : new String[]{ s.substring(0, sp), s.substring(sp + 1).strip() };
    }

    /** The recipient name out of the chunk left of an explicit body: "to X" -> X, "…text… to X" -> X, "X" -> X. */
    private static String recipient(String left) {
        left = left.strip();
        if (left.matches("(?i)^to\\s+\\S.*")) return firstWordRest(left.replaceFirst("(?i)^to\\s+", ""))[0];
        java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(?i)^(?:.*\\S)\\s+to\\s+(\\S.*)$").matcher(left);
        if (tm.find()) return tm.group(1).strip();
        return left;
    }

    private static String cleanName(String s) {
        return s == null ? "" : s.replaceAll("(?i)\\s+(?:on|via|through|using)\\s+.*$", "")
                                  .replaceAll("^[\"'“”]+|[\"'“”.,!?]+$", "").strip();
    }
}
