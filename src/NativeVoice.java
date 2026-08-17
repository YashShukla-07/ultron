import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * NativeVoice - bridge to the native macOS voice engine (native/vyom-listener).
 *
 * Runs the Swift helper as a subprocess and speaks its line protocol:
 *   reads stdout events:  {"event":"ready|wake|command|interrupt|error", "text":...}
 *   writes stdin control: "speaking on" | "speaking off" | "arm"
 *
 * The helper does on-device recognition with echo cancellation, so this is the
 * fast, Siri-like path. Falls back to WakeWord (Whisper) when the binary isn't present.
 */
public class NativeVoice implements Wake {

    private final String bin;
    private Wake.Listener listener;
    private Process proc;
    private BufferedWriter toProc;
    private volatile boolean running = false, paused = false;

    public NativeVoice() { this.bin = resolveBin(); }

    /** true if the native helper binary was found. */
    public boolean available() { return bin != null; }

    public void setListener(Wake.Listener l) { this.listener = l; }
    public boolean isRunning() { return running; }

    public void start() {
        if (running || bin == null) return;
        try {
            proc = new ProcessBuilder(bin).start();
            toProc = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
            running = true;
            Thread reader = new Thread(this::readLoop, "vyom-native-voice");
            reader.setDaemon(true);
            reader.start();
        } catch (Exception e) { running = false; }
    }

    public void stop() {
        running = false;
        if (proc != null) { proc.destroy(); proc = null; }
    }

    private void readLoop() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (running && (line = r.readLine()) != null) handle(line);
        } catch (Exception ignored) {}
        running = false;
    }

    private void handle(String json) {
        String event = field(json, "event");
        if (event == null) return;
        if (paused && !event.equals("interrupt")) return;   // SPEAK button active: ignore native commands
        switch (event) {
            case "wake"     -> { if (listener != null) listener.onArmed(); }
            case "command"  -> { String t = field(json, "text"); if (listener != null && t != null && !t.isBlank()) listener.onCommand(t); }
            case "interrupt"-> { if (listener != null) listener.onInterrupt(); }
            default -> {}
        }
    }

    // ---- control (native keeps running; AEC means no cooldown needed) ----
    public void setPaused(boolean p) { this.paused = p; }
    public void setSpeaking(boolean s) { send(s ? "speaking on" : "speaking off"); }
    public void arm() { send("arm"); }
    public void cooldown(long ms) { /* not needed - echo cancellation handles it */ }

    private void send(String s) {
        try { if (toProc != null) { toProc.write(s); toProc.write("\n"); toProc.flush(); } } catch (Exception ignored) {}
    }

    /** minimal string-field extractor for our small JSON events. */
    private static String field(String json, String key) {
        String k = "\"" + key + "\":\"";
        int i = json.indexOf(k);
        if (i < 0) return null;
        int start = i + k.length(), end = json.indexOf('"', start);
        if (end < 0) return null;
        return json.substring(start, end).replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static String resolveBin() {
        List<String> cands = new ArrayList<>();
        String env = System.getenv("VYOM_LISTENER_BIN");
        if (env != null && !env.isBlank()) cands.add(env);
        try {   // next to vyom.jar (packaged app: Contents/app/vyom-listener)
            File jar = new File(NativeVoice.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            cands.add(new File(jar.getParentFile(), "vyom-listener").getPath());
        } catch (Exception ignored) {}
        cands.add(System.getProperty("user.home") + "/ALPHAP/ultron/native/vyom-listener");   // dev
        for (String c : cands) { File f = new File(c); if (f.isFile() && f.canExecute()) return f.getPath(); }
        return null;
    }
}
