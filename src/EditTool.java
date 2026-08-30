import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * fs.edit - a SURGICAL file edit: replace one exact snippet with new text, leaving the rest of the file
 * untouched. Unlike fs.write (which overwrites the whole file), this is safe for changing part of a real
 * file. Like a proper editor: the target snippet must exist and be UNIQUE, so it can't edit the wrong spot.
 * See docs/JARVIS-ROADMAP.md #10.
 */
public class EditTool implements Tool {

    private final FileAccess access;

    public EditTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.edit"; }
    public String description() {
        return "Change PART of an existing text file: replace an exact snippet with new text (does NOT overwrite "
             + "the whole file). Args: path, old (the exact text to find - must appear exactly once), new (the "
             + "replacement). Use fs.write only to create a file or replace it entirely.";
    }
    public List<String> argNames() { return List.of("path", "old", "new"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        Object path = args.get("path");
        Object oldO = args.get("old");
        Object newO = args.get("new");
        if (path == null) return ToolResult.fail("missing arg: path");
        if (oldO == null) return ToolResult.fail("missing arg: old");
        if (newO == null) return ToolResult.fail("missing arg: new");
        String oldS = oldO.toString();
        String newS = newO.toString();
        if (oldS.isEmpty()) return ToolResult.fail("'old' is empty - nothing to find");

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);
        if (!Files.exists(target)) return ToolResult.fail("no such file: " + path);

        try {
            String text = Files.readString(target);
            int first = text.indexOf(oldS);
            if (first < 0) return ToolResult.fail("couldn't find that exact text in " + target.getFileName());
            // count occurrences - refuse an ambiguous edit rather than change the wrong one
            int count = 0, i = 0;
            while ((i = text.indexOf(oldS, i)) >= 0) { count++; i += oldS.length(); }
            if (count > 1)
                return ToolResult.fail("that text appears " + count + " times in " + target.getFileName()
                        + " - include more surrounding context so it's unique");
            String updated = text.substring(0, first) + newS + text.substring(first + oldS.length());
            Files.writeString(target, updated);
            return ToolResult.ok("edited " + target);
        } catch (IOException e) {
            return ToolResult.fail("io error (is it a text file?): " + e.getMessage());
        }
    }
}
