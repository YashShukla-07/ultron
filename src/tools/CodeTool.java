import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * code - lightweight code intelligence for a codebase (docs/JARVIS-ROADMAP.md, "Frontier gaps closed").
 * Gives Vyom the two
 * things it had no way to do before: SEE the shape of a project and JUMP to where a symbol is defined.
 *   op=map  [path]           -> a repo map: per source file, its top-level types + functions/methods
 *   op=find symbol=<name>    -> where that symbol is DEFINED (and a sample of where it's used)
 * Heuristic and language-agnostic (Java, JS/TS, Python, Go, Rust, Swift, C-family, ...): it reads
 * "landmarks" with regexes rather than a full parser, which is enough to navigate and cheap to run.
 * SAFE and read-only - it only ever reads files inside the allowed folders.
 */
public class CodeTool implements Tool {

    private final FileAccess access;
    public CodeTool(FileAccess access) { this.access = access; }

    public String name() { return "code"; }
    public String description() {
        return "Understand a codebase. Args: op = map (path optional -> a map of every source file's classes "
             + "and functions, so you can see the project's shape) or find (symbol = a name -> the files/lines "
             + "where it's DEFINED, plus a sample of where it's used). Read-only.";
    }
    public List<String> argNames() { return List.of("op", "path", "symbol"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    // source extensions worth mapping; anything else is skipped.
    private static final java.util.Set<String> SRC = java.util.Set.of(
        "java","js","jsx","ts","tsx","py","go","rs","swift","c","h","cc","cpp","hpp","cs","kt","rb","php","scala","m");
    // directories that are noise, never source we wrote.
    private static final java.util.Set<String> SKIP_DIR = java.util.Set.of(
        ".git","node_modules","build","dist","out","target","bin","obj",".gradle",".idea","venv",".venv","__pycache__");
    private static final int MAX_FILES = 5000, MAX_FILE_BYTES = 10_000_000, MAX_OUT = 100_000;

    // landmark patterns. Each captures the symbol name in a named/known group index.
    private static final Pattern TYPE   = Pattern.compile("\\b(class|interface|enum|record|struct|trait)\\s+([A-Za-z_]\\w*)");
    private static final Pattern PYDEF  = Pattern.compile("^\\s*(?:async\\s+)?def\\s+([A-Za-z_]\\w*)\\s*\\(");
    private static final Pattern JSFUNC = Pattern.compile("\\bfunction\\s+([A-Za-z_]\\w*)\\s*\\(");
    private static final Pattern JSARROW= Pattern.compile("^\\s*(?:export\\s+)?(?:const|let|var)\\s+([A-Za-z_]\\w*)\\s*=\\s*(?:async\\s*)?\\([^)]*\\)\\s*=>");
    private static final Pattern GOFUNC = Pattern.compile("\\b(?:func|fn)\\s+([A-Za-z_]\\w*)");
    private static final Pattern JAVAM  = Pattern.compile("^\\s*(?:public|private|protected|static|final|synchronized|abstract|native|default|\\s)+[\\w<>\\[\\],.?$]+\\s+([A-Za-z_]\\w*)\\s*\\([^;{]*\\)\\s*\\{?\\s*$");

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (map|find)");
        String pathArg = Proc.str(args, "path");
        Path root = pathArg != null ? access.resolve(pathArg) : defaultRoot();
        if (root == null || !Files.exists(root)) return ToolResult.fail("path not found or outside allowed folders");
        List<Path> files = collect(root);
        if (files.isEmpty()) return ToolResult.ok("no source files under " + root);

        switch (op.toLowerCase()) {
            case "map" -> { return map(root, files); }
            case "find" -> {
                String sym = Proc.str(args, "symbol");
                if (sym == null) return ToolResult.fail("find needs 'symbol'");
                return find(root, files, sym);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use map|find)"); }
        }
    }

    private Path defaultRoot() {
        // the project Vyom runs from - the first thing a "map the code" with no path should describe.
        String cwd = System.getProperty("user.dir");
        Path p = cwd != null ? access.resolve(cwd) : null;
        return p != null ? p : (access.roots().isEmpty() ? null : access.roots().get(0));
    }

    private List<Path> collect(Path root) {
        List<Path> out = new ArrayList<>();
        try {
            if (Files.isRegularFile(root)) { if (isSrc(root)) out.add(root); return out; }
            Files.walk(root)
                .filter(Files::isRegularFile)
                .filter(CodeTool::isSrc)
                .filter(p -> {
                    for (Path seg : p) if (SKIP_DIR.contains(seg.toString())) return false;
                    return true;
                })
                .limit(MAX_FILES)
                .forEach(out::add);
        } catch (Exception ignored) {}
        out.sort(java.util.Comparator.comparing(Path::toString));
        return out;
    }

    private static boolean isSrc(Path p) {
        String n = p.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 && SRC.contains(n.substring(dot + 1).toLowerCase());
    }

    private ToolResult map(Path root, List<Path> files) {
        StringBuilder sb = new StringBuilder();
        int types = 0, funcs = 0;
        for (Path f : files) {
            List<String> marks = landmarks(f);
            if (marks.isEmpty()) continue;
            sb.append(rel(root, f)).append("\n");
            for (String m : marks) {
                sb.append("  ").append(m).append("\n");
                if (m.startsWith("type ")) types++; else funcs++;
            }
            if (sb.length() > MAX_OUT) { sb.append("... (map truncated - narrow with a path=subdir)\n"); break; }
        }
        String head = files.size() + " source files · " + types + " types · " + funcs + " functions\n\n";
        return ToolResult.ok(head + sb.toString().strip());
    }

    /** the ordered landmarks (types + functions) declared in one file. */
    private List<String> landmarks(Path f) {
        List<String> out = new ArrayList<>();
        List<String> lines = readLines(f);
        for (String line : lines) {
            if (line.length() > 400) continue;   // minified / data lines aren't declarations
            Matcher t = TYPE.matcher(line);
            if (t.find()) { out.add("type " + t.group(1) + " " + t.group(2)); continue; }
            String fn = funcName(line);
            if (fn != null) out.add("fn " + fn);
        }
        return out;
    }

    /** the function/method name declared on a line, across the supported languages, or null. */
    private static String funcName(String line) {
        Matcher m;
        if ((m = PYDEF.matcher(line)).find())   return m.group(1);
        if ((m = JSARROW.matcher(line)).find()) return m.group(1);
        if ((m = JSFUNC.matcher(line)).find())  return m.group(1);
        if ((m = GOFUNC.matcher(line)).find())  return m.group(1);
        if ((m = JAVAM.matcher(line)).matches()) {
            String name = m.group(1);
            // filter control-flow that looks like a call (if/for/while/switch/catch)
            if (!java.util.Set.of("if","for","while","switch","catch","return","new").contains(name)) return name;
        }
        return null;
    }

    private ToolResult find(Path root, List<Path> files, String sym) {
        Pattern word = Pattern.compile("\\b" + Pattern.quote(sym) + "\\b");
        List<String> defs = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        for (Path f : files) {
            List<String> lines = readLines(f);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (!word.matcher(line).find()) continue;
                String loc = rel(root, f) + ":" + (i + 1);
                if (isDefOf(line, sym)) defs.add(loc + "   " + line.strip());
                else if (refs.size() < 40) refs.add(loc);
            }
        }
        if (defs.isEmpty() && refs.isEmpty()) return ToolResult.ok("no sign of '" + sym + "' in " + files.size() + " files");
        StringBuilder sb = new StringBuilder();
        sb.append("DEFINED (").append(defs.size()).append("):\n");
        if (defs.isEmpty()) sb.append("  (no definition found - it may be external or a field)\n");
        for (String d : defs) sb.append("  ").append(d).append("\n");
        sb.append("\nUSED (sample, ").append(refs.size()).append(refs.size() == 40 ? "+" : "").append("):\n");
        for (String r : refs) sb.append("  ").append(r).append("\n");
        String out = sb.toString().strip();
        return ToolResult.ok(out.length() > MAX_OUT ? out.substring(0, MAX_OUT) + "\n... (truncated)" : out);
    }

    /** does this line DEFINE the symbol (a type or function of that exact name), vs merely mention it? */
    private static boolean isDefOf(String line, String sym) {
        Matcher t = TYPE.matcher(line);
        if (t.find() && t.group(2).equals(sym)) return true;
        String fn = funcName(line);
        return fn != null && fn.equals(sym);
    }

    private List<String> readLines(Path f) {
        try {
            if (Files.size(f) > MAX_FILE_BYTES) return List.of();
            return Files.readAllLines(f);
        } catch (Exception e) { return List.of(); }
    }

    private static String rel(Path root, Path f) {
        try { return Files.isDirectory(root) ? root.relativize(f).toString() : f.getFileName().toString(); }
        catch (Exception e) { return f.toString(); }
    }
}
