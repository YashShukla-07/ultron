import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

public class PluginLoader {

    /** No-code plugins (shell + http) that are ENABLED — built from the on-disk {@link PluginStore}. Disabled
     *  specs are kept on disk (so the manager can re-enable them) but are not registered as live tools. */
    public static List<PluginTool> load(Backends backends) {
        List<PluginTool> tools = new ArrayList<>();
        for (PluginSpec s : PluginStore.load()) {
            if (!s.enabled) continue;
            if (s.validate() != null) continue;   // skip a malformed line rather than abort the rest
            tools.add(new PluginTool(s, backends));
        }
        return tools;
    }

    /**
     * Hot-load third-party tools from jars in ~/vyom-workspace/plugins/ without rebuilding the app.
     * Each jar declares its {@link Tool} implementations as a service (META-INF/services/Tool), which
     * ServiceLoader discovers through a URLClassLoader over the jars. Fills the "cannot load external
     * Java libraries at runtime" gap. A broken jar is skipped with a note, never aborting startup.
     */
    /**
     * Load Tool services from a SINGLE jar - used when a plugin is added at runtime, so the newly added jar
     * registers without re-instantiating every already-loaded plugin. Same ServiceLoader discovery as
     * {@link #loadJars}; a self-contained (fat) jar is expected, since only its own file is on the classpath.
     */
    public static List<Tool> loadJar(Path jar) {
        List<Tool> tools = new ArrayList<>();
        try {
            URLClassLoader cl = new URLClassLoader(new URL[]{ jar.toUri().toURL() }, PluginLoader.class.getClassLoader());
            ServiceLoader<Tool> services = ServiceLoader.load(Tool.class, cl);
            for (var it = services.iterator(); it.hasNext(); ) {
                try { tools.add(it.next()); }
                catch (Throwable t) { System.out.println("  jar plugin skipped: " + t.getMessage()); }
            }
        } catch (Exception e) {
            System.out.println("  jar plugin load failed: " + e.getMessage());
        }
        return tools;
    }

    public static List<Tool> loadJars() {
        List<Tool> tools = new ArrayList<>();
        Path dir = Paths.get(AppDirs.workspace(), "plugins");
        if (!Files.isDirectory(dir)) return tools;
        try {
            File[] jars = dir.toFile().listFiles((d, n) -> n.endsWith(".jar"));
            if (jars == null || jars.length == 0) return tools;
            List<URL> urls = new ArrayList<>();
            for (File j : jars) urls.add(j.toURI().toURL());
            URLClassLoader cl = new URLClassLoader(urls.toArray(new URL[0]), PluginLoader.class.getClassLoader());
            ServiceLoader<Tool> services = ServiceLoader.load(Tool.class, cl);
            for (var it = services.iterator(); it.hasNext(); ) {
                try {
                    Tool t = it.next();
                    tools.add(t);
                } catch (Throwable t) {   // ServiceConfigurationError from one bad entry shouldn't kill the rest
                    System.out.println("  jar plugin skipped: " + t.getMessage());
                }
            }
        } catch (Exception e) {
            System.out.println("  jar plugin load failed: " + e.getMessage());
        }
        return tools;
    }
}
