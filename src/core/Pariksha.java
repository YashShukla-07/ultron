import java.io.File;
import java.util.Map;

/**
 * Pariksha (परीक्षा - "examination, test") - the VERIFY half of the observe → verify → recover loop.
 *
 * A tool returning ok() only means it didn't throw - it does NOT mean the step achieved its intent. A write
 * can "succeed" onto nothing, a document can be "created" at the wrong place, a download can land a 0-byte
 * file. Without a check, the run silently believes it worked; WITH one, a false success becomes a real
 * failure that the recover loop (retry / route-around / partial-success, already built) handles - which is
 * exactly what turns an agent from "tries" into "actually solves".
 *
 * Design: HIGH PRECISION over recall. It only checks where a check is cheap, deterministic, and unambiguous
 * (a file-producing tool given an ABSOLUTE path), so it can never turn a genuine success into a false
 * failure. Everything it can't verify confidently passes untouched. No model call, no latency on the hot path.
 * Pure + static, so the policy is fully unit-testable.
 */
final class Pariksha {

    private Pariksha() {}

    /** For a file-producing tool, the ARGS key holding the destination path we can verify. */
    private static final Map<String, String> PATH_ARG = Map.of(
        "fs.write", "path", "doc.create", "path", "download", "path", "fs.move", "to", "screenshot", "path");

    /**
     * Verify that a just-succeeded step actually achieved its intent. Returns a human error string when the
     * check FAILS, or {@code null} when it passed OR there is nothing safe to check. Never throws.
     */
    static String verify(String tool, Map<String, Object> args) {
        if (tool == null || args == null) return null;
        String key = PATH_ARG.get(tool);
        if (key == null) return null;                       // nothing to verify for this tool
        String p = str(args.get(key));
        String abs = absOrNull(p);
        if (abs == null) return null;                       // auto-named or relative path -> can't verify safely, pass
        try {
            File f = new File(abs);
            if (!f.exists()) return "the file wasn't created at " + p;   // the "wrote nothing / wrong place" catch
            if ("fs.move".equals(tool)) return null;        // moved into place (file, or a target dir) - exists is enough
            if (f.isDirectory()) return null;               // a produced "file" that's a directory - don't second-guess
            boolean nonEmptyExpected = "download".equals(tool) || "doc.create".equals(tool)
                || "screenshot".equals(tool) || ("fs.write".equals(tool) && nonBlank(str(args.get("content"))));
            if (nonEmptyExpected && f.length() == 0) return "the file at " + p + " came out empty";
        } catch (Throwable ignore) {
            return null;   // any probe error -> pass rather than risk a false failure
        }
        return null;
    }

    // ---- pure helpers ----
    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static boolean nonBlank(String s) { return s != null && !s.isBlank(); }

    /** an UNAMBIGUOUS absolute path (or ~-rooted), or null for a relative/blank path we shouldn't guess at. */
    static String absOrNull(String p) {
        if (p == null) return null;
        p = p.strip();
        if (p.isEmpty()) return null;
        if (p.startsWith("~")) return System.getProperty("user.home") + p.substring(1);
        return p.startsWith("/") ? p : null;
    }
}
