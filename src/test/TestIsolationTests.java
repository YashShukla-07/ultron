import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

/**
 * The suite never reads the user's keys.env. It holds their personal VYOM_* settings (a chosen fast model, a Colibri
 * URL…), and tests of the shipped defaults failed on the user's machine once they set one (FastModelSettingTests,
 * 2026-10-12, VYOM_FAST_OLLAMA_MODEL). TestRunner.isolate points Env at an empty keys file before Env loads.
 */
public class TestIsolationTests {

    static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    public static void envReadsTheSuiteKeysFileNotTheUsers() {
        Path src = Env.sourceFile();
        String home = System.getProperty("user.home");
        Path[] users = {
            Paths.get(home, "ALPHAP", "ultron", "runtime", "vyom-workspace", "keys.env"),
            Paths.get(home, "vyom-workspace", "keys.env"),
            Paths.get(home, ".vyom", "keys.env"),
        };
        boolean isUsers = false;
        for (Path u : users) if (u.equals(src)) isUsers = true;
        check("isolation: the suite's keys file is set before Env loads", System.getProperty("VYOM_ENV_FILE") != null
                || System.getenv("VYOM_ENV_FILE") != null);
        check("isolation: Env does not read the user's keys.env", src != null && !isUsers);
        if (System.getenv("VYOM_FAST_OLLAMA_MODEL") == null && System.getProperty("VYOM_FAST_OLLAMA_MODEL") == null)
            check("isolation: a user setting in keys.env does not reach the tests", Env.get("VYOM_FAST_OLLAMA_MODEL") == null);
    }

    public static void envHonoursTheOverrideProperty() throws Exception {
        String prev = System.getProperty("VYOM_ENV_FILE");
        Path f = Files.createTempFile("vyom-env", ".env");
        try {
            Files.writeString(f, "# comment\nexport A_KEY='one'\nB_KEY=\"two\"\n\nVYOM_X=3\n");
            System.setProperty("VYOM_ENV_FILE", f.toString());
            check("env: -DVYOM_ENV_FILE is the first candidate", f.equals(Env.candidates()[0]));
            check("env: -DVYOM_ENV_FILE is the file read", f.equals(Env.sourceFile()));
            Map<String, String> m = Env.parseFile(f);
            check("env: export prefix + quotes stripped", "one".equals(m.get("A_KEY")) && "two".equals(m.get("B_KEY")));
            check("env: comments and blanks skipped", m.size() == 3 && "3".equals(m.get("VYOM_X")));
        } finally {
            if (prev == null) System.clearProperty("VYOM_ENV_FILE"); else System.setProperty("VYOM_ENV_FILE", prev);
            Files.deleteIfExists(f);
        }
    }
}
