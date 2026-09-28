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
 * SpeechToText - turns a recorded WAV into text. Vaani owns provider order:
 * Groq Whisper (cloud commands), the optional ~/vyom-ear sidecar (faster-whisper /
 * Moonshine), then local whisper.cpp. Wake / barge-in stay on-device.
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

    // optional faster-whisper / Moonshine sidecar (~/vyom-ear). Resolved once; null if absent.
    private final VaaniDaemon ear = VaaniDaemon.resolve();

    /** local STT sidecar present (venv + script). Models load on first call. */
    public boolean hasEar() { return ear != null; }
    String earEngines() { return ear == null ? "" : ear.engines(); }

    /** EXECUTOR: carry out one STT provider's transcription for the provider Vaani directs. */
    String callModel(String provider, Path wav) {
        return callScored(provider, wav).text;
    }

    SttHit callScored(String provider, Path wav) {
        if ("groq".equals(provider)) return groqHit(wav);
        if ("ear".equals(provider) || "ear-cmd".equals(provider))
            return ear == null ? SttHit.NONE : ear.sttHit(wav, "cmd");
        if ("ear-wake".equals(provider))
            return ear == null ? SttHit.NONE : ear.sttHit(wav, "wake");
        if ("ear-stream".equals(provider))
            return ear == null ? SttHit.NONE : ear.sttHit(wav, "stream");
        if ("ear-kws".equals(provider))
            return ear == null ? SttHit.NONE : SttHit.of(ear.wakeKws(wav));
        return SttHit.of(transcribe(wav, null, false));
    }

    SttHit pcm(byte[] pcm) { return ear == null ? SttHit.NONE : ear.pcm(pcm, false); }
    void resetPcm() { if (ear != null) ear.pcm(null, true); }

    String earOp(String op, String text, int silenceMs) {
        if (ear == null || !"turn".equals(op)) return "";
        return ear.turn(text, silenceMs);
    }

    public SpeechToText() {
        this.bin = resolveBin();
        String m = System.getenv("WHISPER_MODEL");
        this.model = (m != null && !m.isBlank())
                ? Paths.get(m)
                : Paths.get(System.getProperty("user.home"), "ALPHAP", "ultron", "runtime", "whisper", "models", "ggml-base.en.bin");
        String wm = System.getenv("WHISPER_WAKE_MODEL");
        this.wakeModel = (wm != null && !wm.isBlank())
                ? Paths.get(wm)
                : Paths.get(System.getProperty("user.home"), "ALPHAP", "ultron", "runtime", "whisper", "models", "ggml-tiny.en.bin");
        if (ear != null) Runtime.getRuntime().addShutdownHook(new Thread(ear::shutdown));
    }

    /** Kill the VaaniDaemon (whisper/silero ear) and stop its idle reaper. Called explicitly on app quit before
     *  Chromium's Runtime.halt() skips the JVM shutdown hooks. Idempotent. */
    public void shutdown() { try { if (ear != null) ear.shutdown(); } catch (Throwable ignore) {} }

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

    /** true if any local listen path works (whisper.cpp and/or the ear sidecar). */
    public boolean available() {
        boolean whisper = bin != null && model != null && Files.exists(model);
        return whisper || hasEar();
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
        if (bin == null || wav == null || !Files.exists(wav)) return "";
        Path m = (fast && wakeModel != null && Files.exists(wakeModel)) ? wakeModel : model;
        if (m == null || !Files.exists(m)) return "";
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

    // ---- General media-file transcription (backs the media.transcribe tool) --------------------------
    // Not the voice path: this is for arbitrary audio/video files a user hands Vyom. Groq Whisper when a
    // key is set (auto-detects language, accepts mp3/m4a/mp4/wav/webm/...), else local whisper.cpp on a WAV.

    /** true if the local whisper.cpp binary + model are both present (offline transcription of a 16k WAV). */
    public boolean localWhisperReady() { return bin != null && model != null && Files.exists(model); }

    /** local whisper.cpp transcription of a prepared WAV (English model); "" if unavailable. */
    public String transcribeLocalWav(Path wav) { return transcribe(wav, null, false); }

    /** Groq Whisper transcription of a media file (any supported format, optional language hint). "" on failure. */
    public String transcribeFileCloud(Path file, String lang) { return groqFile(file, lang).text; }

    private SttHit groqFile(Path file, String lang) {
        String key = Env.get("GROQ_API_KEY");
        if (key == null || key.isBlank() || file == null || Abort.stopped()) return SttHit.NONE;
        try {
            byte[] audio = Files.readAllBytes(file);
            String name = file.getFileName().toString();
            String boundary = "----vyom" + System.currentTimeMillis();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(("--" + boundary + "\r\n"
                   + "Content-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\n"
                   + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            b.write(audio);
            StringBuilder tail = new StringBuilder("\r\n--" + boundary + "\r\n"
                   + "Content-Disposition: form-data; name=\"model\"\r\n\r\n" + GROQ_STT_MODEL + "\r\n");
            if (lang != null && !lang.isBlank())
                tail.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"language\"\r\n\r\n").append(lang.strip()).append("\r\n");
            tail.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"response_format\"\r\n\r\nverbose_json\r\n")
                .append("--").append(boundary).append("--\r\n");
            b.write(tail.toString().getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(GROQ_STT_URL))
                    .timeout(Duration.ofSeconds(120))   // whole files, not a short utterance
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(b.toByteArray()))
                    .build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return SttHit.NONE;
            return parseGroq(res.body());
        } catch (Exception e) {
            return SttHit.NONE;
        }
    }

    /** Groq Whisper transcription via a hand-built multipart POST. "" on any failure. */
    private String groqTranscribe(Path wav) { return groqHit(wav).text; }

    private SttHit groqHit(Path wav) {
        String key = Env.get("GROQ_API_KEY");
        if (key == null || key.isBlank() || Abort.stopped()) return SttHit.NONE;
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
                   + "Content-Disposition: form-data; name=\"response_format\"\r\n\r\nverbose_json\r\n"
                   + "--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(GROQ_STT_URL))
                    .timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(b.toByteArray()))
                    .build();
            HttpResponse<String> res = Kavach.I.callApi(http, req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return SttHit.NONE;
            return parseGroq(res.body());
        } catch (Exception e) {
            return SttHit.NONE;
        }
    }

    static SttHit parseGroq(String body) {
        if (body == null || body.isBlank()) return SttHit.NONE;
        String raw = body.strip();
        if (!raw.startsWith("{")) return SttHit.of(clean(raw));
        String text = jsonStr(raw, "text");
        double conf = -1;
        int idx = raw.indexOf("\"avg_logprob\"");
        if (idx >= 0) {
            int colon = raw.indexOf(':', idx);
            if (colon > 0) {
                int end = colon + 1;
                while (end < raw.length() && " \t".indexOf(raw.charAt(end)) >= 0) end++;
                int n = end;
                while (n < raw.length() && "-+.eE0123456789".indexOf(raw.charAt(n)) >= 0) n++;
                try {
                    double lp = Double.parseDouble(raw.substring(end, n));
                    conf = 1.0 / (1.0 + Math.exp(-5.0 * (lp + 0.35)));
                } catch (Exception ignored) {}
            }
        }
        return new SttHit(clean(text.isEmpty() ? raw : text), conf);
    }

    private static String jsonStr(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int i = json.indexOf(needle);
        if (i < 0) return "";
        i += needle.length();
        StringBuilder b = new StringBuilder();
        for (; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) { b.append(json.charAt(++i)); continue; }
            if (c == '"') break;
            b.append(c);
        }
        return b.toString();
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
