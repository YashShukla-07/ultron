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

    public static void main(String[] args) throws Exception {
        System.out.println("Vyom Test Runner starting...");
        // The suite records deliberate fake faults; keep them out of the REAL workspace faults.log (set before any
        // test class loads Fault, whose log path is fixed at class init).
        if (System.getProperty("VYOM_FAULT_LOG") == null) {
            java.io.File tmp = File.createTempFile("vyom-test-faults", ".log");
            tmp.deleteOnExit();
            System.setProperty("VYOM_FAULT_LOG", tmp.getAbsolutePath());
        }
        // Tests never sweep, guard or take over real processes unless a test opts in explicitly.
        if (System.getProperty("VYOM_GUARDIAN") == null) System.setProperty("VYOM_GUARDIAN", "0");
        if (System.getProperty("VYOM_OWN_OLLAMA") == null) System.setProperty("VYOM_OWN_OLLAMA", "0");
        // Same for the persistent "processes Vyom started" record: tests adopt real sleeper processes.
        if (System.getProperty("VYOM_OWNED_LEDGER") == null) {
            java.io.File led = File.createTempFile("vyom-test-owned", ".tsv");
            led.delete(); led.deleteOnExit();
            System.setProperty("VYOM_OWNED_LEDGER", led.getAbsolutePath());
        }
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
