import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * media.transcribe - turn an audio OR video file into text (docs/JARVIS-ROADMAP.md, "Frontier gaps closed":
 * media-file comprehension beyond images). Vyom could hear a live command and see a still image, but had no
 * way to read back a recording, a voice note, a podcast, or a video's speech. This closes that:
 *   - online: Groq Whisper (auto-detects language; accepts mp3/m4a/mp4/wav/webm/... directly)
 *   - offline: ffmpeg extracts a 16 kHz mono WAV, then local whisper.cpp transcribes it
 * It reuses Vyom's existing STT stack ({@link SpeechToText}) rather than adding a new dependency, and
 * degrades honestly: if neither a Groq key nor local whisper is available it says so instead of failing dark.
 * SAFE: read-only over an allowed file (the same trust boundary as image.look / web.search sending to a model).
 */
public class TranscribeTool implements Tool {

    private final FileAccess access;
    private SpeechToText stt;   // built lazily once; the cloud/local file paths never start the voice sidecar

    public TranscribeTool(FileAccess access) { this.access = access; }

    private SpeechToText stt() { if (stt == null) stt = new SpeechToText(); return stt; }

    public String name() { return "media.transcribe"; }
    public String description() {
        return "Transcribe an audio or video file to text (a recording, voice note, podcast, or a video's "
             + "speech). Args: path (the file), optional lang (e.g. en, hi - a language hint; auto-detected "
             + "if omitted). Uses Groq Whisper online, or local whisper.cpp offline.";
    }
    public List<String> argNames() { return List.of("path", "lang"); }
    public List<String> requiredArgs() { return List.of("path"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String raw = Proc.str(args, "path");
        if (raw == null) return ToolResult.fail("need 'path' to a media file");
        Path file = access.resolve(raw);
        if (file == null) return ToolResult.fail("that path is outside the allowed folders");
        if (!Files.isRegularFile(file)) return ToolResult.fail("no such file: " + raw);
        String lang = Proc.str(args, "lang");

        // 1) online: Groq Whisper takes the file directly, any common format, any language.
        if (stt().hasGroq()) {
            String text = stt().transcribeFileCloud(file, lang);
            if (text != null && !text.isBlank()) return ToolResult.ok(text.strip());
            // fall through to local if the cloud call came back empty/failed
        }

        // 2) offline: local whisper.cpp needs a 16 kHz mono WAV - convert with ffmpeg unless it already is one.
        if (stt().localWhisperReady()) {
            Path wav = file;
            boolean temp = false;
            if (!file.getFileName().toString().toLowerCase().endsWith(".wav")) {
                if (!Proc.has("ffmpeg"))
                    return ToolResult.fail("this isn't a .wav and ffmpeg isn't installed to convert it (or set GROQ_API_KEY to transcribe online)");
                try {
                    wav = Files.createTempFile("vyom-stt-", ".wav");
                    temp = true;
                    ToolResult conv = Proc.run(List.of("ffmpeg", "-y", "-i", file.toString(),
                            "-ar", "16000", "-ac", "1", wav.toString()), null, 300);
                    if (!conv.ok()) { Files.deleteIfExists(wav); return ToolResult.fail("couldn't decode the media: " + conv.error()); }
                } catch (Exception e) { return ToolResult.fail("conversion failed: " + e.getMessage()); }
            }
            try {
                String text = stt().transcribeLocalWav(wav);
                if (text != null && !text.isBlank()) return ToolResult.ok(text.strip());
                return ToolResult.fail("nothing intelligible was transcribed");
            } finally {
                if (temp) try { Files.deleteIfExists(wav); } catch (Exception ignored) {}
            }
        }

        return ToolResult.fail("no transcription available - set GROQ_API_KEY for online, or install whisper.cpp "
                + "(WHISPER_BIN + WHISPER_MODEL) for offline");
    }
}
