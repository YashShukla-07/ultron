/**
 * AppDirs - single source of truth for Vyom's on-disk locations, so nothing hardcodes a personal path.
 * Each is overridable via env / keys file (through Env) with a sensible default, which keeps the app
 * portable across machines and users.
 */
public final class AppDirs {

    private AppDirs() {}

    private static String home() { return System.getProperty("user.home"); }

    /** Directory holding Vyom's helper scripts. Override with VYOM_SCRIPTS_DIR. */
    public static String scripts() {
        String e = Env.get("VYOM_SCRIPTS_DIR");
        return (e != null && !e.isBlank()) ? e.strip() : home() + "/ALPHAP/ultron/scripts";
    }

    /** Vyom's read/write workspace (memory, lessons, runs, keys). Override with VYOM_WORKSPACE. */
    public static String workspace() {
        String e = Env.get("VYOM_WORKSPACE");
        return (e != null && !e.isBlank()) ? e.strip() : home() + "/ALPHAP/ultron/runtime/vyom-workspace";
    }

    /**
     * Write a file atomically: content goes to a sibling .tmp first, then is moved into place in one step.
     * This matters because the app can be killed abruptly on quit (Chromium may {@code Runtime.halt(0)},
     * skipping shutdown hooks) - so the self-learning stores (memory, plancache, playbook, habits, lessons)
     * must never be caught half-written and truncated. A kill mid-write leaves either the old file or the new
     * one intact, never a corrupt one. Falls back to a plain replace if the filesystem can't move atomically.
     */
    public static void writeAtomic(java.nio.file.Path file, String content) throws java.io.IOException {
        java.nio.file.Files.createDirectories(file.getParent());
        java.nio.file.Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        java.nio.file.Files.writeString(tmp, content);
        try {
            java.nio.file.Files.move(tmp, file,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            java.nio.file.Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
