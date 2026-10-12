import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * Env - one place to read configuration/secrets (API keys, host settings).
 *
 * Real environment variables win, so the terminal `vyom` launcher (which exports
 * everything) keeps working exactly as before. Anything NOT in the environment
 * falls back to a user-owned keys file. That is what lets the packaged Vyom.app -
 * launched from Finder with a bare environment - still reach the cloud models and
 * remote hosts WITHOUT baking any secret into the .app bundle. The keys live in a
 * file you control (chmod 600), outside the app.
 *
 * File location: -DVYOM_ENV_FILE / $VYOM_ENV_FILE, else ~/ALPHAP/ultron/runtime/vyom-workspace/keys.env,
 * else ~/vyom-workspace/keys.env, else ~/.vyom/keys.env.
 * Format: KEY=VALUE per line (an optional leading `export ` is accepted, so a copy
 * of the launcher's export lines works as-is). Blank lines and #-comments are
 * ignored; surrounding single/double quotes are stripped.
 */
public final class Env {

    private static final Map<String, String> FILE = load();

    private Env() {}

    /** Environment variable if set, else the value from the keys file, else null. */
    public static String get(String name) {
        String p = System.getProperty(name);
        if (p != null && !p.isBlank()) return p;      // a -D system property wins (test seam)
        String v = System.getenv(name);
        if (v != null && !v.isBlank()) return v;      // real env wins (terminal launch)
        return FILE.get(name);                        // else the keys file (Finder launch)
    }

    // ---- typed, defaulted readers (BRAIN-ROADMAP §D Phase 8: dials must be env-configurable VYOM_* + reversible,
    //      so every tuned constant is `Env.d("VYOM_X", OLD)` — the OLD value is the default, documented at the call
    //      site, and a user restores it by setting VYOM_X back. Unset/blank/unparseable ⇒ the default, so a bad
    //      override degrades to the shipped value rather than crashing a hot path. Never throws. ----

    /** a double dial: {@code VYOM_X} if set + parseable, else {@code def}. */
    public static double d(String name, double def) {
        String v = get(name);
        if (v == null || v.isBlank()) return def;
        try { return Double.parseDouble(v.trim()); } catch (NumberFormatException e) { return def; }
    }

    /** an int dial: {@code VYOM_X} if set + parseable, else {@code def}. */
    public static int i(String name, int def) {
        String v = get(name);
        if (v == null || v.isBlank()) return def;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return def; }
    }

    /** a long dial: {@code VYOM_X} if set + parseable, else {@code def}. */
    public static long l(String name, long def) {
        String v = get(name);
        if (v == null || v.isBlank()) return def;
        try { return Long.parseLong(v.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static Map<String, String> load() {
        Map<String, String> m = new HashMap<>();
        Path p = sourceFile();
        if (p != null) parse(p, m);
        return m;
    }

    /** The keys file this process reads (the first readable candidate), or null when there is none. */
    static Path sourceFile() {
        for (Path p : candidates()) if (p != null && Files.isReadable(p)) return p;
        return null;
    }

    /** test seam: parse one keys file exactly as {@link #load} would. */
    static Map<String, String> parseFile(Path p) {
        Map<String, String> m = new HashMap<>();
        parse(p, m);
        return m;
    }

    static Path[] candidates() {
        String home = System.getProperty("user.home");
        // a -D VYOM_ENV_FILE wins (the test runner points it at an empty file before Env loads), then the env var
        String override = System.getProperty("VYOM_ENV_FILE");
        if (override == null || override.isBlank()) override = System.getenv("VYOM_ENV_FILE");
        return new Path[]{
            (override != null && !override.isBlank()) ? Paths.get(override) : null,
            Paths.get(home, "ALPHAP", "ultron", "runtime", "vyom-workspace", "keys.env"),
            Paths.get(home, "vyom-workspace", "keys.env"),
            Paths.get(home, ".vyom", "keys.env"),
        };
    }

    private static void parse(Path p, Map<String, String> m) {
        try {
            for (String line : Files.readAllLines(p)) {
                String s = line.strip();
                if (s.isEmpty() || s.startsWith("#")) continue;
                if (s.startsWith("export ")) s = s.substring("export ".length()).strip();
                int eq = s.indexOf('=');
                if (eq <= 0) continue;
                String k = s.substring(0, eq).strip();
                String v = s.substring(eq + 1).strip();
                if (v.length() >= 2 &&
                        ((v.startsWith("\"") && v.endsWith("\"")) ||
                         (v.startsWith("'")  && v.endsWith("'"))))
                    v = v.substring(1, v.length() - 1);
                m.put(k, v);
            }
        } catch (IOException ignored) {}
    }
}
