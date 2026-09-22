import java.util.List;

/**
 * DesktopSafety - the fail-safe guard on desktop automation. It classifies a requested action as PAYMENT (never
 * performed - handed to the user), OUTWARD/irreversible (must be explicitly confirmed - the desktop.commit path),
 * or ordinary (the trustable desktop.act path).
 *
 * This is a SAFETY NET, not routing. The planner already chooses a tool by UNDERSTANDING the request (no keyword
 * routing); this only catches an action that reaches the wrong tool anyway - so it deliberately errs toward
 * caution (an over-caught action just gets an extra confirmation; an under-caught one could send/delete/pay
 * unconfirmed). Pure + static, so the whole judgement is unit-testable without a driver.
 */
public final class DesktopSafety {

    private DesktopSafety() {}

    /** Payment / purchase intent - Vyom NEVER performs these; it hands the page to the user. Curated phrases so a
     *  benign label rarely trips it, but biased to catch a real payment (a false catch only means "you finish it"). */
    static final List<String> PAYMENT = List.of(
        "pay now", "pay ", "buy now", "buy ", "purchase", "checkout", "check out", "place order", "order now",
        "complete purchase", "confirm payment", "confirm and pay", "proceed to pay", "card number", "cvv",
        "billing", "add card", "enter card", "subscribe and pay", "donate", "make payment");

    /** Outward / irreversible intent - must be explicitly confirmed (desktop.commit), never done on the trusted
     *  reversible path. Over-catching here is harmless (an extra confirm); under-catching is the dangerous miss. */
    static final List<String> OUTWARD = List.of(
        "send", "reply", "forward", "delete", "remove", "trash", "discard", "submit", "confirm", "post",
        "publish", "share", "sign out", "log out", "reset", "erase", "empty trash", "move to trash",
        "unsubscribe", "deactivate", "unfriend", "block", "archive");

    public static boolean isPayment(String s) { return firstMatch(s, PAYMENT) != null; }
    public static boolean isOutward(String s) { return firstMatch(s, OUTWARD) != null; }

    /** The first cue that matched (for a legible message), or null. */
    public static String firstMatch(String s, List<String> cues) {
        if (s == null) return null;
        String l = s.toLowerCase();
        for (String c : cues) if (l.contains(c)) return c.strip();
        return null;
    }

    public static String outwardCue(String s) { return firstMatch(s, OUTWARD); }
}
