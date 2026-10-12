import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;

public class TestRunner {
    public static int passed = 0;
    public static int failed = 0;

    public static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (ok) passed++; else failed++;
    }

    /**
     * The WHOLE suite runs against a throwaway workspace — never the user's runtime/vyom-workspace (memory, history,
     * habits, reflexes, faults, process records…). Set before any test class loads, because some stores fix their path
     * at class init. The user's keys.env is NOT read either: it holds their personal VYOM_* settings (e.g. a chosen fast
     * model), which made tests of the shipped defaults fail on their machine. Env reads an empty keys file instead
     * (no test needs real cloud keys — the suite is offline by design); a real environment variable or an explicit
     * VYOM_ENV_FILE still wins. Project files (models/, scripts/) are untouched by this. Tests never sweep, guard or take over real processes
     * unless one opts in explicitly. Child JVMs a test starts inherit all of it via {@link #childEnv}.
     */
    static void isolate() throws java.io.IOException {
        if (System.getProperty("VYOM_WORKSPACE") == null) {
            java.nio.file.Path ws = java.nio.file.Files.createTempDirectory("vyom-test-workspace");
            System.setProperty("VYOM_WORKSPACE", ws.toString());
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() { public void run() { deleteTree(ws.toFile()); } }));
        }
        if (System.getProperty("VYOM_ENV_FILE") == null && System.getenv("VYOM_ENV_FILE") == null) {
            java.nio.file.Path keys = java.nio.file.Paths.get(System.getProperty("VYOM_WORKSPACE"), "test-keys.env");
            java.nio.file.Files.createDirectories(keys.getParent());
            java.nio.file.Files.writeString(keys, "# test suite: the user's keys.env is never read\n");
            System.setProperty("VYOM_ENV_FILE", keys.toString());
        }
        if (System.getProperty("VYOM_GUARDIAN") == null) System.setProperty("VYOM_GUARDIAN", "0");
        if (System.getProperty("VYOM_OWN_OLLAMA") == null) System.setProperty("VYOM_OWN_OLLAMA", "0");
    }

    /** Give a child JVM (or any process) a test starts the same isolation as this runner. */
    public static void childEnv(ProcessBuilder pb) {
        for (String k : new String[]{"VYOM_WORKSPACE", "VYOM_ENV_FILE", "VYOM_GUARDIAN", "VYOM_OWN_OLLAMA", "VYOM_OWNED_LEDGER", "VYOM_FAULT_LOG"}) {
            String v = System.getProperty(k);
            if (v != null && !pb.environment().containsKey(k)) pb.environment().put(k, v);
        }
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Vyom Test Runner starting...");
        isolate();
        File testDir = new File("src/test");
        
        List<Class<?>> testClasses = new ArrayList<>();
        if (testDir.exists() && testDir.isDirectory()) {
            for (File f : testDir.listFiles()) {
                String name = f.getName();
                if (name.endsWith("Tests.java") && !name.equals("IntegrationTests.java") && !name.equals("Tests.java")) {
                    String className = name.substring(0, name.length() - 5);
                    testClasses.add(Class.forName(className));
                }
            }
        }
        
        testClasses.sort(Comparator.comparing(Class::getName));

        try { testClasses.add(Class.forName("IntegrationTests")); } catch (Exception ignored) {}

        for (Class<?> c : testClasses) {
            System.out.println("\n=== Running " + c.getName() + " ===");
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals("main") && !m.getName().equals("check")) {
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0) {
                        try {
                            m.setAccessible(true);
                            m.invoke(null);
                        } catch (Exception e) {
                            System.out.println("FAIL  " + m.getName() + " (Exception: " + e.getCause() + ")");
                            failed++;
                        }
                    }
                }
            }
        }

        System.out.println("\n==================================");
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
