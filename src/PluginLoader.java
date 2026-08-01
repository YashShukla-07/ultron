import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class PluginLoader {

    public static List<PluginTool> load(Backends backends) {
        List<PluginTool> tools = new ArrayList<>();
        Path file = Paths.get(System.getProperty("user.home"), "vyom-workspace", "plugins.txt");
        if (!Files.exists(file)) return tools;
        try {
            for (String line : Files.readAllLines(file)) {
                PluginTool t = PluginTool.parse(line, backends);
                if (t != null) tools.add(t);
            }
        } catch (Exception e) {
            System.out.println("  plugin load failed: " + e.getMessage());
        }
        return tools;
    }
}