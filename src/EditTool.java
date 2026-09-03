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
        if (Abort.stopped()) return Abort.stoppedResult();

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);
        if (!Files.exists(target)) return ToolResult.fail("no such file: " + path);

        try {
            String text = Files.readString(target);
            int n = count(text, oldS);
            if (n == 0) return ToolResult.fail("couldn't find that exact text in " + target.getFileName());
            if (n > 1) return ToolResult.fail("that text appears " + n + " times in " + target.getFileName()
                        + " - include more surrounding context so it's unique");
            Files.writeString(target, applyUniqueEdit(text, oldS, newS));
            return ToolResult.ok("edited " + target);
        } catch (IOException e) {
            return ToolResult.fail("io error (is it a text file?): " + e.getMessage());
        }
    }

    /** count NON-overlapping occurrences of {@code sub} in {@code text}. */
    static int count(String text, String sub) {
        if (sub.isEmpty()) return 0;
        int n = 0, i = 0;
        while ((i = text.indexOf(sub, i)) >= 0) { n++; i += sub.length(); }
        return n;
    }

    /** replace the SOLE occurrence of {@code old} with {@code repl}; returns null if it's missing or not
     *  unique. Pure string logic (no I/O), so it can be unit-tested directly. Not regex - literal text. */
    static String applyUniqueEdit(String text, String old, String repl) {
        int first = text.indexOf(old);
        if (first < 0) return null;
        if (text.indexOf(old, first + old.length()) >= 0) return null;   // a second occurrence -> ambiguous
        return text.substring(0, first) + repl + text.substring(first + old.length());
    }
}
