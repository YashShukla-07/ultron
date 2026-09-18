import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class FileAccess {

    private final List<Path> allowedRoots = new ArrayList<>();
    /** the last-built FileAccess's roots, as a human line for the planner - so it uses REAL paths, not guesses. */
    private static volatile String rootsDesc = "";

    public FileAccess() {
        String home = System.getProperty("user.home");
        allow(AppDirs.workspace());
        // the project Vyom is running FROM - so he can read/work on his own codebase, not just Documents.
        // This is the fix for the planner guessing "Desktop/ALPHAP" for a project that lives at the cwd.
        String cwd = System.getProperty("user.dir");
        if (cwd != null && !cwd.isBlank()) allow(cwd);
        // common places real documents live, so Vyom can read them (writes/deletes
        // there still require approval via the Gate)
        allow(home + "/Documents");
        allow(home + "/Downloads");
        allow(home + "/Desktop");
        // extra roots for other setups, colon- or comma-separated (portable, no hardcoded personal dirs)
        String extra = Env.get("VYOM_ALLOWED_DIRS");
        if (extra != null && !extra.isBlank())
            for (String d : extra.split("[:,]+")) {
                String t = d.strip();
                if (!t.isEmpty()) allow(t.replaceFirst("^~", home));
            }
        rebuildDesc();
    }

    public final void allow(String dir) {
        allowedRoots.add(Paths.get(dir).toAbsolutePath().normalize());
        rebuildDesc();
    }

    private void rebuildDesc() {
        StringBuilder sb = new StringBuilder();
        for (Path r : allowedRoots) { if (sb.length() > 0) sb.append(", "); sb.append(r); }
        rootsDesc = sb.toString();
    }

    /** the folders Vyom can actually read/write, for the planner prompt - so it never guesses a path. */
    public static String accessibleFolders() { return rootsDesc; }

    public List<Path> roots() { return allowedRoots; }

    public Path resolve(String userPath) {
        Path p = Paths.get(userPath);
        List<Path> candidates = new ArrayList<>();
        if (p.isAbsolute()) {
            candidates.add(p.normalize());
        } else {
            for (Path root : allowedRoots) candidates.add(root.resolve(p).normalize());
        }
        // A relative path ("src", "README.md") could sit under several allowed roots. Prefer the candidate that
        // ACTUALLY EXISTS - so "src" resolves to the project's src, not the first root's non-existent one. This
        // is the fix for "the path src isn't a folder" when the real src was under the cwd, not ~/vyom-workspace.
        Path firstValid = null;
        for (Path c : candidates) {
            for (Path root : allowedRoots) {
                if (c.startsWith(root)) {
                    if (firstValid == null) firstValid = c;
                    if (java.nio.file.Files.exists(c)) return c;   // an existing match wins over a merely-allowed one
                    break;
                }
            }
        }
        return firstValid;   // nothing exists yet (e.g. a new file to write) -> the first allowed candidate
    }
}
