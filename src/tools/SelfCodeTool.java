import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SelfCodeTool implements Tool {

    private final Registry registry;

    public SelfCodeTool(Registry registry) {
        this.registry = registry;
    }

    public String name() { return "self.compile"; }
    public String description() { return "Writes, compiles, and dynamically hot-loads a new Java Tool for Vyom. Args: className, code. This allows Vyom to permanently upgrade his own Java capabilities at runtime."; }
    public List<String> argNames() { return List.of("className", "code"); }
    public Risk risk() { return Risk.WRITE; }  // Vyom Boundary handles security; WRITE allows auto inside his domain

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object classNameObj = args.get("className");
        Object codeObj = args.get("code");

        if (classNameObj == null || codeObj == null) return ToolResult.fail("missing className or code");

        String className = classNameObj.toString().strip();
        String code = codeObj.toString();

        // className becomes a file name and a jar entry, so it must be a plain Java identifier - this keeps a
        // crafted name (e.g. "../../etc/foo") from escaping the plugins directory.
        if (!className.matches("[A-Za-z_$][A-Za-z0-9_$]*"))
            return ToolResult.fail("invalid className (must be a simple Java class name): " + className);

        try {
            Path pluginDir = Paths.get(AppDirs.workspace(), "plugins");
            // Self-upgrade must stay INSIDE Vyom's boundary (Seema) - he grows himself freely here, but a
            // compile can never write out onto Yash's Mac. This holds by construction; assert it anyway.
            if (Seema.outside(pluginDir.toAbsolutePath().toString()))
                return ToolResult.fail("refused: self-compile target is outside Vyom's boundary");
            Files.createDirectories(pluginDir);
            
            Path javaFile = pluginDir.resolve(className + ".java");
            Files.writeString(javaFile, code);
            
            // Note: relies on system javac and the current classpath.
            // Using a simple command line assuming the main jar is in dist/Vyom.jar or similar, 
            // but for safety we compile without external cp if it only uses basic Tool interfaces, 
            // or we use the current java.class.path
            String cp = System.getProperty("java.class.path");
            
            ProcessBuilder pb = new ProcessBuilder("javac", "-cp", cp, javaFile.toAbsolutePath().toString());
            pb.directory(pluginDir.toFile());
            Process p = pb.start();
            int exit = p.waitFor();
            
            if (exit != 0) {
                String err = new String(p.getErrorStream().readAllBytes());
                return ToolResult.fail("Compilation failed:\n" + err);
            }
            
            // Create a META-INF/services/Tool file for ServiceLoader
            Path metaInf = pluginDir.resolve("META-INF").resolve("services");
            Files.createDirectories(metaInf);
            Files.writeString(metaInf.resolve("Tool"), className);
            
            // Jar it up
            Path jarFile = pluginDir.resolve(className + ".jar");
            ProcessBuilder pbJar = new ProcessBuilder("jar", "cf", jarFile.toAbsolutePath().toString(), "-C", pluginDir.toAbsolutePath().toString(), className + ".class", "-C", pluginDir.toAbsolutePath().toString(), "META-INF");
            pbJar.redirectErrorStream(true);
            Process pJar = pbJar.start();
            String jarOut = new String(pJar.getInputStream().readAllBytes());
            if (pJar.waitFor() != 0)
                return ToolResult.fail("Packaging (jar) failed:\n" + jarOut);

            // Load and register. Registry.register refuses to overwrite an existing tool (that authority belongs
            // to whoever owns the name), so report what actually loaded versus what was skipped as a duplicate.
            List<Tool> newTools = PluginLoader.loadJar(jarFile);
            if (newTools.isEmpty()) return ToolResult.fail("Compiled successfully, but no Tool service was found in the jar.");

            List<String> registered = new ArrayList<>();
            List<String> skipped = new ArrayList<>();
            for (Tool t : newTools) {
                (registry.register(t) ? registered : skipped).add(t.name());
            }

            if (registered.isEmpty())
                return ToolResult.fail("Compiled, but every tool name is already taken: " + String.join(", ", skipped)
                        + ". Retire the old tool first, then recompile.");

            String msg = "Successfully synthesized, compiled, and hot-loaded " + registered.size()
                    + " new tool(s): " + String.join(", ", registered);
            if (!skipped.isEmpty()) msg += " (skipped already-registered: " + String.join(", ", skipped) + ")";
            return ToolResult.ok(msg);
        } catch (Exception e) {
            return ToolResult.fail("Self-compilation error: " + e.getMessage());
        }
    }
}
