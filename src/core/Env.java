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
 * File location: $VYOM_ENV_FILE, else ~/vyom-workspace/keys.env, else ~/.vyom/keys.env.
 * Format: KEY=VALUE per line (an optional leading `export ` is accepted, so a copy
 * of the launcher's export lines works as-is). Blank lines and #-comments are
 * ignored; surrounding single/double quotes are stripped.
 */
public final class Env {

    private static final Map<String, String> FILE = load();

    private Env() {}

    /** Environment variable if set, else the value from the keys file, else null. */
    public static String get(String name) {
        String v = System.getenv(name);
        if (v != null && !v.isBlank()) return v;      // real env wins (terminal launch)
        return FILE.get(name);                        // else the keys file (Finder launch)
    }

    private static Map<String, String> load() {
        Map<String, String> m = new HashMap<>();
        for (Path p : candidates()) {
            if (p != null && Files.isReadable(p)) { parse(p, m); break; }
        }
        return m;
    }

    private static Path[] candidates() {
        String home = System.getProperty("user.home");
        String override = System.getenv("VYOM_ENV_FILE");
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
