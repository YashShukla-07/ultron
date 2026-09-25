import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * ocr - pull the text out of an image, OFFLINE. image.look/vision reads an image by asking a cloud model,
 * which needs a key and the network; ocr uses on-device Apple Vision (or tesseract) so it works with no
 * key, no network, and no data leaving the machine. Best for documents, screenshots of text, receipts,
 * whiteboards - anywhere you just want the words. For "describe this scene" use image.look instead.
 * SAFE: read-only, local.
 */
public class OcrTool implements Tool {

    private final FileAccess access;
    public OcrTool(FileAccess access) { this.access = access; }

    // Multimodal memory: remember the text Vyom read from each image, keyed to the file, for later recall.
    // Injected by VyomCore; null in standalone/test, where capture is skipped.
    private MediaMemory media;
    public void setMediaMemory(MediaMemory m) { this.media = m; }

    public String name() { return "ocr"; }
    public String description() {
        return "Extract the text from an image OFFLINE (on-device, no API key, no network) - a scanned "
             + "document, screenshot, receipt, or photo of text. Args: path (the image file), optional "
             + "lang (comma-separated language codes for non-English/mixed text, e.g. 'hi,en'). Uses Apple "
             + "Vision (built in) or tesseract. For describing a scene/UI, use image.look instead.";
    }
    public List<String> argNames() { return List.of("path", "lang"); }
    public List<String> requiredArgs() { return List.of("path"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "choose me to READ TEXT from an image offline (documents, screenshots, receipts); image.look is for describing a scene and needs a cloud model";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String raw = Proc.str(args, "path");
        if (raw == null) return ToolResult.fail("need 'path' (the image file)");
        if (raw.startsWith("~")) raw = System.getProperty("user.home") + raw.substring(1);

        java.nio.file.Path p = access.resolve(raw);
        if (p == null) return ToolResult.fail("path not allowed or invalid: " + raw);
        File img = p.toFile();
        if (!img.exists()) return ToolResult.fail("no such image: " + img);

        if (!Ocr.available())
            return ToolResult.fail("no offline OCR engine — " + Ocr.engineNote());

        String text = Ocr.extract(img, Proc.str(args, "lang"));
        if (text == null || text.isBlank())
            return ToolResult.ok("(no readable text found in the image)");
        if (media != null) {   // multimodal memory: remember the file + the words we read (best-effort)
            try { media.remember("image", p.toString(), "text in image: " + text.strip(), null); }
            catch (Exception ignored) {}
        }
        return ToolResult.ok(text);
    }
}
