import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

/**
 * SpeechToText - turns a recorded WAV into text using local whisper.cpp, fully
 * offline. Same shell-out pattern as VoiceOutput (which uses macOS `say`): we run
 * the whisper binary as a subprocess and read its output. Nothing leaves the machine.
 *
 * Config (env, with sensible defaults):
 *   WHISPER_BIN    - the whisper.cpp binary (default: whichever of whisper-cli /
 *                    whisper-cpp is on PATH)
 *   WHISPER_MODEL  - path to a ggml model .bin (default: ~/whisper/models/ggml-base.en.bin)
 *
 * Degrades gracefully: if the binary or model is missing, available() is false and
 * transcribe() returns "" instead of throwing, so the mic button stays harmless.
 */
public class SpeechToText {

    private final String bin;      // null if none found
    private final Path model;      // accurate model (base) - answers/commands
    private final Path wakeModel;  // fast model (tiny) - wake detection; falls back to `model`

    // online command transcription (Groq Whisper - free, fast, accurate). Wake detection and the
    // offline path never use this: continuous mic audio stays 100% local.
    private static final String GROQ_STT_URL = "https://api.groq.com/openai/v1/audio/transcriptions";
    private static final String GROQ_STT_MODEL = "whisper-large-v3-turbo";
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4)).build();   // fails fast when offline -> local

    // Vaani OWNS STT provider selection/fallback; SpeechToText only executes what it directs.
    // Injected by VyomUI; lazily defaulted so STT never breaks if unset (safe default).
    private Vaani vaani;
    public void setVaani(Vaani v) { this.vaani = v; }
    private Vaani vaani() { if (vaani == null) vaani = new Vaani(this, null, null); return vaani; }

    /** is the cloud STT provider (Groq Whisper) configured? Vaani skips it entirely if not. */
    public boolean hasGroq() { String k = Env.get("GROQ_API_KEY"); return k != null && !k.isBlank(); }

    /** EXECUTOR: carry out one STT provider's transcription for the provider Vaani directs. */
    String callModel(String provider, Path wav) {
        if ("groq".equals(provider)) return clean(groqTranscribe(wav));   // cloud, via Kavach
        return transcribe(wav, null, false);                              // local whisper (base)
    }

    public SpeechToText() {
        this.bin = resolveBin();
        String m = System.getenv("WHISPER_MODEL");
        this.model = (m != null && !m.isBlank())
                ? Paths.get(m)
                : Paths.get(System.getProperty("user.home"), "whisper", "models", "ggml-base.en.bin");
        String wm = System.getenv("WHISPER_WAKE_MODEL");
        this.wakeModel = (wm != null && !wm.isBlank())
                ? Paths.get(wm)
                : Paths.get(System.getProperty("user.home"), "whisper", "models", "ggml-tiny.en.bin");
    }

    /** pick the whisper binary: env override, else the copy bundled in the app, else PATH/Homebrew. */
    private static String resolveBin() {
        String env = System.getenv("WHISPER_BIN");
        if (env != null && !env.isBlank()) return env;
        String bundled = bundledBin("whisper/whisper-cli");   // self-contained copy in the app
        if (bundled != null) return bundled;
        for (String cand : new String[]{"whisper-cli", "whisper-cpp"}) {
            if (onPath(cand)) return cand;
        }
        // GUI apps launched from Finder may not inherit Homebrew's PATH - try absolute paths
        for (String dir : new String[]{"/opt/homebrew/bin", "/usr/local/bin"}) {
            for (String cand : new String[]{"whisper-cli", "whisper-cpp"}) {
                if (Files.isExecutable(Paths.get(dir, cand))) return Paths.get(dir, cand).toString();
            }
        }
        return null;
    }

    /** a binary bundled next to the app jar (Contents/app/&lt;rel&gt;), or null. */
    private static String bundledBin(String rel) {
        try {
            java.io.File jar = new java.io.File(
                    SpeechToText.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            java.io.File b = new java.io.File(jar.getParentFile(), rel);
            if (b.canExecute()) return b.getPath();
        } catch (Exception ignored) {}
        return null;
    }

    private static boolean onPath(String cmd) {
        try {
            Process p = new ProcessBuilder("which", cmd)
                    .redirectErrorStream(true).start();
            boolean found = p.waitFor() == 0;
            p.destroy();
            return found;
        } catch (Exception e) { return false; }
    }

    /** true only if we can actually transcribe (binary resolved + model file present). */
    public boolean available() {
        return bin != null && model != null && Files.exists(model);
    }

    /**
     * Transcribe a WAV file to text. Blocking - call off the UI thread.
     * Returns "" on any failure or if nothing intelligible was recognized.
     */
    public String transcribe(Path wav) { return transcribe(wav, null, false); }
    public String transcribe(Path wav, String bias) { return transcribe(wav, bias, false); }

    /**
     * @param bias optional initial prompt to bias recognition (e.g. "Hey Vyom." for wake detection).
     * @param fast use the small/fast model (tiny) if present - for wake detection; else the accurate one.
     */
    public String transcribe(Path wav, String bias, boolean fast) {
        if (!available() || wav == null || !Files.exists(wav)) return "";
        Path m = (fast && wakeModel != null && Files.exists(wakeModel)) ? wakeModel : model;
        try {
            // -nt: no timestamps, plain text to stdout.  -l en: English.  logs go to stderr.
            java.util.List<String> args = new java.util.ArrayList<>(java.util.List.of(
                    bin, "-m", m.toString(), "-f", wav.toString(), "-nt", "-l", "en"));
            if (bias != null && !bias.isBlank()) { args.add("--prompt"); args.add(bias); }
            ProcessBuilder pb = new ProcessBuilder(args);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process proc = pb.start();

            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) out.append(line).append(' ');
            }
            proc.waitFor();
            return clean(out.toString());
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Transcribe a COMMAND utterance (the words after the wake word). Prefers Groq Whisper when
     * online - much more accurate than the local base model - and falls back to local whisper if
     * Groq has no key, is offline, or errors. Only this one utterance leaves the machine, and only
     * when online; wake detection and everything offline stay local via transcribe().
     */
    public String transcribeCommand(Path wav) {
        if (wav == null || !Files.exists(wav)) return "";
        return vaani().hear(wav);   // Vaani owns provider order/health/fallback; executes via callModel
    }

    /** Groq Whisper transcription via a hand-built multipart POST. "" on any failure. */
    private String groqTranscribe(Path wav) {
        String key = Env.get("GROQ_API_KEY");
        if (key == null || key.isBlank()) return "";
        try {
            byte[] audio = Files.readAllBytes(wav);
            String boundary = "----vyom" + System.currentTimeMillis();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(("--" + boundary + "\r\n"
                   + "Content-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n"
                   + "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            b.write(audio);
            b.write(("\r\n--" + boundary + "\r\n"
                   + "Content-Disposition: form-data; name=\"model\"\r\n\r\n" + GROQ_STT_MODEL + "\r\n"
                   + "--" + boundary + "\r\n"
                   + "Content-Disposition: form-data; name=\"response_format\"\r\n\r\ntext\r\n"
                   + "--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(GROQ_STT_URL))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(b.toByteArray()))
                    .build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200 ? res.body().strip() : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** strip whisper's non-speech markers like [BLANK_AUDIO] or (wind blowing) and tidy up. */
    static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("\\[[^\\]]*\\]", " ")   // [BLANK_AUDIO], [MUSIC], ...
                      .replaceAll("\\([^\\)]*\\)", " ")    // (background noise), ...
                      .replaceAll("\\s+", " ")
                      .strip();
        return s;
    }
}
