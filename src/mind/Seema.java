import java.util.List;

/**
 * Seema (सीमा - "boundary / limit") - the ONE contract that lets Vyom have TOTAL FREEDOM to upgrade HIMSELF
 * while never touching Yash's Mac without permission.
 *
 *   INSIDE his own domain  - his workspace, his own project source (cwd), his plugins, and scratch space -
 *                            Vyom may create, edit, delete, compile and hot-load freely. This is HOW he evolves:
 *                            he can rewrite his own code and grow new tools without asking each time.
 *   OUTSIDE that domain    - everything else on the machine is Yash's. Vyom does not change it without explicit
 *                            permission, so self-upgrade can never spill out and harm the Mac.
 *
 * A bad self-edit only ever breaks Vyom (recoverable via git / Checkpoints), never the machine around him - that
 * is the whole point of the fence. Pure + static over path strings, so it is deterministic and fully unit-tested.
 * It is the single source of truth for "is this inside me?"; {@link Kalpana}'s risk read and the self-upgrade
 * tools defer to it, so the boundary is defined ONCE, not re-implemented per caller.
 */
public final class Seema {

    private Seema() {}

    /**
     * True when an absolute path lives inside Vyom's own domain - his workspace, his project source (cwd), or
     * scratch space (/tmp, /var/tmp, /private/tmp) - i.e. somewhere he is free to change himself. Anything else
     * (the home dir at large, /Applications, /System, /Library, another project…) is outside and returns false.
     */
    public static boolean inside(String absPath) {
        if (absPath == null || absPath.isBlank()) return false;
        String p = absPath.toLowerCase();
        String ws  = AppDirs.workspace().toLowerCase();
        String cwd = safeCwd();
        boolean scratch = p.startsWith("/tmp") || p.startsWith("/var/tmp") || p.startsWith("/private/tmp");
        boolean domain  = (!ws.isEmpty() && p.startsWith(ws)) || (!cwd.isEmpty() && p.startsWith(cwd));
        return domain || scratch;
    }

    /** convenience negation: a path Yash owns, which Vyom must not change without explicit permission. */
    public static boolean outside(String absPath) { return !inside(absPath); }

    /** true when EVERY absolute path is inside the domain. An empty list is vacuously inside (nothing to guard). */
    public static boolean allInside(List<String> paths) {
        if (paths == null || paths.isEmpty()) return true;
        for (String p : paths) if (!inside(p)) return false;
        return true;
    }

    /** true when ANY absolute path is outside the domain (so the action needs Yash's explicit permission). */
    public static boolean anyOutside(List<String> paths) {
        if (paths == null) return false;
        for (String p : paths) if (outside(p)) return true;
        return false;
    }

    private static String safeCwd() {
        String c = System.getProperty("user.dir", "");
        return c == null ? "" : c.toLowerCase();
    }
}
