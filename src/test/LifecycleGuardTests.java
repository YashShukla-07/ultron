import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Guard: Lifecycle is the ONE owner of the app's exit. Any new JVM shutdown hook outside src/core/Lifecycle.java fails
 * the suite — new code registers with {@code Lifecycle.atExit(...)} / {@code Lifecycle.resource(...).stop(...)} instead
 * (see docs/LIFECYCLE.md). Tests (src/test) are exempt. A deliberate exception goes in {@link #ALLOW} with a reason.
 * No lambdas (TestRunner invokes no-arg synthetic methods); every helper takes a parameter.
 */
public class LifecycleGuardTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** src-relative paths allowed to install their own shutdown hook. Empty: Lifecycle owns the only one. */
    static final Set<String> ALLOW = Set.of();

    /** {@code addShutdownHook(} as code (any receiver, e.g. Runtime.getRuntime() or a saved Runtime). */
    static final Pattern HOOK = Pattern.compile("\\baddShutdownHook\\s*\\(");

    /** Every offending "path:line: code" under {@code root}, skipping src/test, Lifecycle.java, the allowlist, and
     *  comment lines. */
    static List<String> offenders(Path root) throws IOException {
        List<String> out = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.walk(root)) {
            files = s.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        for (Path f : files) {
            String rel = root.relativize(f).toString().replace('\\', '/');
            if (rel.startsWith("test/") || rel.equals("core/Lifecycle.java") || ALLOW.contains(rel)) continue;
            List<String> lines = Files.readAllLines(f);
            for (int i = 0; i < lines.size(); i++) {
                String t = lines.get(i).trim();
                if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) continue;
                if (HOOK.matcher(t).find()) out.add("src/" + rel + ":" + (i + 1) + ": " + t);
            }
        }
        return out;
    }

    public static void no_shutdown_hook_outside_lifecycle() throws IOException {
        Path src = Paths.get("src");
        check("lifecycle guard: src/ exists (run from the project root)", Files.isDirectory(src));
        check("lifecycle guard: Lifecycle itself installs the ONE hook",
                HOOK.matcher(Files.readString(src.resolve("core/Lifecycle.java"))).find());
        List<String> bad = offenders(src);
        for (String b : bad) System.out.println("      shutdown hook outside Lifecycle → " + b);
        check("lifecycle guard: no Runtime.addShutdownHook outside Lifecycle.java (allowlist " + ALLOW
                + "; found " + bad.size() + ") — register with Lifecycle.atExit/resource instead", bad.isEmpty());
    }

    public static void guard_catches_a_planted_hook() throws IOException {
        Path tmp = Files.createTempDirectory("lifecycle-guard");
        try {
            Files.createDirectories(tmp.resolve("core"));
            Files.createDirectories(tmp.resolve("test"));
            Files.createDirectories(tmp.resolve("voice"));
            Files.writeString(tmp.resolve("core/Lifecycle.java"), "class L { void i() { Runtime.getRuntime().addShutdownHook(t); } }");
            Files.writeString(tmp.resolve("test/XTests.java"), "class X { void i() { Runtime.getRuntime().addShutdownHook(t); } }");
            Files.writeString(tmp.resolve("voice/Ok.java"), "class Ok {\n  // was: Runtime.getRuntime().addShutdownHook(t);\n}");
            Files.writeString(tmp.resolve("voice/Bad.java"), "class Bad {\n  void i() {\n    Runtime.getRuntime().addShutdownHook(t);\n  }\n}");
            List<String> bad = offenders(tmp);
            check("lifecycle guard: a planted hook is caught with its file:line (" + bad + ")",
                    bad.size() == 1 && bad.get(0).startsWith("src/voice/Bad.java:3:"));
        } finally {
            try (Stream<Path> s = Files.walk(tmp)) {
                for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
