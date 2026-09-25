import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * BackgroundLearning - the toggle behind "keep Vyom learning even when the app is closed". It persists an
 * on/off flag and, on macOS, installs/removes a LaunchAgent that runs {@link VyomLearn} for the whole login
 * session (starting at login, until logout / shutdown). The app's settings toggle and the {@code learn.background}
 * tool both drive this; {@link VyomLearn} polls {@link #enabled()} so turning it OFF stops learning promptly.
 *
 * The flag read/write and the plist XML are pure + unit-tested; the launchctl calls are best-effort and never
 * throw (a failure just leaves the flag set, and the daemon can still be launched manually / next login).
 */
public final class BackgroundLearning {

    private BackgroundLearning() {}

    static final String LABEL = "com.vyom.learn";

    private static Path flagFile() { return Paths.get(AppDirs.workspace(), "background-learning.txt"); }
    static Path plistPath() {
        return Paths.get(System.getProperty("user.home", "."), "Library", "LaunchAgents", LABEL + ".plist");
    }

    /** true when background learning is currently switched on (persisted). */
    public static boolean enabled() {
        try {
            Path f = flagFile();
            return Files.exists(f) && Files.readString(f).strip().equalsIgnoreCase("on");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Turn background learning on or off: persist the flag, and on macOS install/remove the LaunchAgent so it
     * actually runs (or stops) across the login session. Returns a short human-readable status line.
     */
    public static synchronized String setEnabled(boolean on) {
        try {
            Files.createDirectories(flagFile().getParent());
            AppDirs.writeAtomic(flagFile(), on ? "on" : "off");
        } catch (Exception e) {
            return "couldn't save the background-learning setting: " + e.getMessage();
        }
        if (!isMac()) return on
            ? "Background learning is ON, but auto-run at login is macOS-only; launch VyomLearn yourself elsewhere."
            : "Background learning is OFF.";
        return on ? installAgent() : uninstallAgent();
    }

    /** the java binary + classpath of THIS running process, so the agent relaunches Vyom with the same runtime. */
    static String javaBin() {
        String home = System.getProperty("java.home", "");
        return home.isEmpty() ? "java" : home + "/bin/java";
    }
    static String classpath() { return System.getProperty("java.class.path", ""); }

    /**
     * The LaunchAgent plist XML: run {@code <java> -cp <cp> VyomLearn} at login and keep it available for the
     * session. Pure + static so the exact XML is unit-testable. RunAtLoad starts it now/at login; it is not
     * KeepAlive-restarted, because VyomLearn self-exits when the toggle goes off and we then unload the agent.
     */
    static String plist(String javaBin, String cp, Path workDir) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
             + "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"
             + "<plist version=\"1.0\">\n<dict>\n"
             + "  <key>Label</key><string>" + LABEL + "</string>\n"
             + "  <key>ProgramArguments</key>\n  <array>\n"
             + "    <string>" + xml(javaBin) + "</string>\n"
             // Match the GUI app's JVM hardening (package.sh). Crucially -Dsun.java2d.metal=false: the headless
             // learner was crashing (SIGSEGV in -[MTLContext dealloc]) because macOS's Metal Java2D pipeline
             // over-releases on teardown; forcing the software pipeline avoids it. This switches only the RENDER
             // path - image decoding / OCR / Vision (how Vyom understands images) keep working. -Xmx caps its heap
             // like the app so the background process can't balloon either.
             + "    <string>-Dsun.java2d.metal=false</string>\n"
             + "    <string>-Xmx1024m</string>\n"
             + "    <string>-cp</string>\n"
             + "    <string>" + xml(cp) + "</string>\n"
             + "    <string>VyomLearn</string>\n"
             + "  </array>\n"
             + "  <key>WorkingDirectory</key><string>" + xml(workDir.toString()) + "</string>\n"
             + "  <key>RunAtLoad</key><true/>\n"
             // Restart ONLY on a crash, never on a clean exit: VyomLearn calls System.exit(0) when the toggle is
             // turned off (a successful exit), and setEnabled(false) unloads the agent anyway - so a toggle-off
             // stays off, while a native crash (SuccessfulExit=false) is brought straight back. This is what keeps
             // learning alive for the whole time the laptop is on, instead of dying on the first crash.
             + "  <key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>\n"
             + "  <key>ProcessType</key><string>Background</string>\n"
             + "  <key>StandardOutPath</key><string>" + xml(workDir.resolve("bg-learn.log").toString()) + "</string>\n"
             + "  <key>StandardErrorPath</key><string>" + xml(workDir.resolve("bg-learn.log").toString()) + "</string>\n"
             + "</dict>\n</plist>\n";
    }

    private static String installAgent() {
        try {
            Path p = plistPath();
            Files.createDirectories(p.getParent());
            Path work = Paths.get(AppDirs.workspace());
            Files.writeString(p, plist(javaBin(), classpath(), work));
            run("launchctl", "unload", p.toString());          // clear any stale copy first (ignore failure)
            int rc = run("launchctl", "load", p.toString());
            return rc == 0
                ? "Background learning is ON — Vyom will keep learning in the background, even with the app closed, until you turn this off or the Mac shuts down."
                : "Background learning is ON (flag set), but registering the login agent returned " + rc + "; it will still run when VyomLearn is launched.";
        } catch (Exception e) {
            return "Background learning is ON (flag set), but the login agent couldn't be installed: " + e.getMessage();
        }
    }

    private static String uninstallAgent() {
        try {
            Path p = plistPath();
            if (Files.exists(p)) { run("launchctl", "unload", p.toString()); Files.deleteIfExists(p); }
            return "Background learning is OFF — Vyom will stop learning in the background shortly.";
        } catch (Exception e) {
            return "Background learning flag is OFF, but removing the login agent hit an error: " + e.getMessage();
        }
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private static int run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor();
        } catch (Exception e) {
            return -1;
        }
    }

    private static String xml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
