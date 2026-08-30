import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class FileAccess {

    private final List<Path> allowedRoots = new ArrayList<>();

    public FileAccess() {
        String home = System.getProperty("user.home");
        allow(AppDirs.workspace());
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
    }

    public final void allow(String dir) {
        allowedRoots.add(Paths.get(dir).toAbsolutePath().normalize());
    }

    public List<Path> roots() { return allowedRoots; }

    public Path resolve(String userPath) {
        Path p = Paths.get(userPath);
        List<Path> candidates = new ArrayList<>();
        if (p.isAbsolute()) {
            candidates.add(p.normalize());
        } else {
            for (Path root : allowedRoots) candidates.add(root.resolve(p).normalize());
        }
        for (Path c : candidates) {
            for (Path root : allowedRoots) {
                if (c.startsWith(root)) return c;
            }
        }
        return null;
    }
}