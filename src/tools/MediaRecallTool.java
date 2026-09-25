import java.util.List;
import java.util.Map;

/**
 * memory.saw - recall images (and other media) Vyom has SEEN before, by meaning. Vyom auto-remembers every
 * image it looks at (image.look) or OCRs (ocr), keeping the file plus its description/extracted text; this
 * tool searches that multimodal memory and hands back what matched, INCLUDING the file path so the answer can
 * re-open it with image.look or show it with photo.show. SAFE: read-only, local.
 *
 * Example: "what was in that architecture diagram I showed you?" -> memory.saw query="architecture diagram".
 */
public class MediaRecallTool implements Tool {

    private final MediaMemory media;
    public MediaRecallTool(MediaMemory media) { this.media = media; }

    public String name() { return "memory.saw"; }
    public String description() {
        return "Recall images/media Vyom has SEEN before, by meaning. Args: query (what to look for; blank = "
             + "most recent), k (how many, default 3). Returns each match's description and file path so you "
             + "can re-open it. Use this for 'that picture/screenshot/diagram I showed you earlier'.";
    }
    public List<String> argNames() { return List.of("query", "k"); }
    public List<String> requiredArgs() { return List.of(); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() {
        return "choose me to recall an image Vyom saw EARLIER ('that diagram/screenshot/photo I showed you'); image.look is for a NEW image at a path";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (media == null) return ToolResult.fail("media memory is not available");
        String query = Proc.str(args, "query");
        int k = 3;
        Object kObj = args.get("k");
        if (kObj != null) try { k = Math.max(1, Math.min(10, Integer.parseInt(kObj.toString().trim()))); }
                          catch (Exception ignored) {}

        List<MediaMemory.Item> hits = media.recall(query, k);
        if (hits.isEmpty()) {
            return ToolResult.ok(media.count() == 0
                ? "I haven't seen and remembered any images yet."
                : "Nothing in what I've seen matches that.");
        }
        StringBuilder b = new StringBuilder();
        for (MediaMemory.Item it : hits) b.append(it.line()).append("\n");
        return ToolResult.ok(b.toString().strip());
    }
}
