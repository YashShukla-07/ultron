import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * OllamaManager - starts the local ollama server when Vyom opens, and stops it
 * when Vyom closes (only if Vyom was the one that started it - it won't kill an
 * ollama you already had running).
 *
 * Vyom's ask tool needs ollama at 127.0.0.1:11434. This makes that automatic so
 * you never start it by hand.
 */
public class OllamaManager {

    private static final String PING = "http://127.0.0.1:11434/api/tags";
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();

    private Process started;          // non-null only if WE started ollama

    /** true if the ollama server is currently answering. */
    public boolean isUp() {
        try {
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(PING)).timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    /**
     * Ensure ollama is running. If it's already up, do nothing. If not, launch
     * `ollama serve` in the background and wait until it answers (up to ~20s).
     * Returns true if ollama is up by the end.
     */
    public boolean ensureUp() {
        if (isUp()) return true;   // already running (maybe user started it) - leave it alone
        try {
            ProcessBuilder pb = new ProcessBuilder("ollama", "serve");
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            started = pb.start();
        } catch (Exception e) {
            // ollama not installed or not on PATH
            return false;
        }
        // wait for it to come up
        for (int i = 0; i < 40; i++) {
            if (isUp()) return true;
            try { Thread.sleep(500); } catch (InterruptedException ignored) { return isUp(); }
        }
        return isUp();
    }

    /** Stop ollama ONLY if we started it. Call on app exit. */
    public void shutdown() {
        if (started != null) {
            started.destroy();
            try { started.waitFor(); } catch (InterruptedException ignored) {}
            started = null;
        }
    }

    /** did we start ollama ourselves? */
    public boolean startedByUs() { return started != null; }
}
