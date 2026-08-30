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
        return (e != null && !e.isBlank()) ? e.strip() : home() + "/vyom-workspace";
    }
}
