import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Golden Eye — the Golden Gods Eye cockpit (Desktop/golden_gods_eye).
 * Opens at http://127.0.0.1:4000. If nothing is listening, starts {@code npm run dev} once.
 */
public final class GoldenEye {

    public static final String URL = "http://127.0.0.1:4000";

    private static volatile boolean started;

    private GoldenEye() {}

    public static boolean isUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("127.0.0.1:4000") || u.contains("localhost:4000")
                || u.contains("127.0.0.1:4173") || u.contains("localhost:4173");
    }

    /** Best-effort: if port 4000 is down, spawn the cockpit in the background. Never blocks long. */
    public static void ensureUp() {
        if (portUp(4000)) return;
        if (started) return;
        Path dir = root();
        if (dir == null || !Files.isDirectory(dir)) return;
        started = true;
        try {
            new ProcessBuilder(npmBin(), "run", "dev")
                    .directory(dir.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (Exception ignored) {
            started = false;
        }
    }

    private static String npmBin() {
        for (String p : new String[]{ "/opt/homebrew/bin/npm", "/usr/local/bin/npm" })
            if (Files.isExecutable(Path.of(p))) return p;
        return "npm";
    }

    private static Path root() {
        String e = Env.get("VYOM_GOLDEN_DIR");
        if (e != null && !e.isBlank()) return Paths.get(e.strip());
        return Paths.get(System.getProperty("user.home"), "Desktop", "golden_gods_eye");
    }

    private static boolean portUp(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 200);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
