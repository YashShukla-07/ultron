import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * watch - observe a directory for file changes (create / modify / delete) using a JDK WatchService on
 * a daemon thread. Fills the "no filesystem change listeners" gap. Events accumulate in a bounded
 * buffer the planner drains with op=events. SAFE: purely observational, never touches the files.
 */
public class WatchTool implements Tool {

    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_EVENTS = 500;

    private static final class Watch {
        final Path dir; final WatchService svc; final Thread thread;
        final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<>();
        volatile boolean alive = true;
        Watch(Path dir, WatchService svc, Thread thread) { this.dir = dir; this.svc = svc; this.thread = thread; }
    }

    private static final Map<String, Watch> WATCHES = new ConcurrentHashMap<>();

    private final FileAccess access;
    public WatchTool(FileAccess access) { this.access = access; }

    public String name() { return "watch"; }

    public String description() {
        return "Watch a directory for file changes. Args: op (add|list|events|remove). add: path (directory) "
             + "-> returns a watch id. events: id -> drains and returns the changes seen since last call. "
             + "list: show active watches. remove: id -> stop watching.";
    }

    public List<String> argNames() { return List.of("op", "path", "id"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (add|list|events|remove)");

        switch (op.toLowerCase()) {
            case "add" -> { return add(Proc.str(args, "path")); }
            case "list" -> {
                if (WATCHES.isEmpty()) return ToolResult.ok("no active watches");
                StringBuilder sb = new StringBuilder();
                WATCHES.forEach((id, w) -> sb.append(id).append("  ").append(w.dir)
                        .append("  (").append(w.events.size()).append(" pending)\n"));
                return ToolResult.ok(sb.toString().strip());
            }
            case "events" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("events needs 'id'");
                Watch w = WATCHES.get(id);
                if (w == null) return ToolResult.fail("no watch " + id);
                StringBuilder sb = new StringBuilder();
                String e; int n = 0;
                while ((e = w.events.poll()) != null) { sb.append(e).append('\n'); n++; }
                return ToolResult.ok(n == 0 ? "(no changes since last check)" : sb.toString().strip());
            }
            case "remove" -> {
                String id = Proc.str(args, "id");
                if (id == null) return ToolResult.fail("remove needs 'id'");
                Watch w = WATCHES.remove(id);
                if (w == null) return ToolResult.fail("no watch " + id);
                w.alive = false;
                try { w.svc.close(); } catch (Exception ignored) {}
                w.thread.interrupt();
                return ToolResult.ok("stopped " + id);
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }

    private ToolResult add(String path) {
        if (path == null) return ToolResult.fail("add needs 'path'");
        Path p = access.resolve(path);
        if (p == null || !Files.isDirectory(p)) return ToolResult.fail("not a directory: " + path);
        try {
            WatchService svc = FileSystems.getDefault().newWatchService();
            p.register(svc, StandardWatchEventKinds.ENTRY_CREATE,
                            StandardWatchEventKinds.ENTRY_MODIFY,
                            StandardWatchEventKinds.ENTRY_DELETE);
            String id = "w" + Long.toHexString(System.nanoTime());
            Thread t = new Thread(() -> drain(id, svc), "vyom-watch-" + id);
            t.setDaemon(true);
            Watch w = new Watch(p, svc, t);
            WATCHES.put(id, w);
            t.start();
            return ToolResult.ok("watching " + p + " as " + id);
        } catch (Exception e) {
            return ToolResult.fail("cannot watch: " + e.getMessage());
        }
    }

    private void drain(String id, WatchService svc) {
        while (true) {
            Watch w = WATCHES.get(id);
            if (w == null || !w.alive) return;
            WatchKey key;
            try { key = svc.take(); }
            catch (Exception e) { return; }   // closed or interrupted
            for (var ev : key.pollEvents()) {
                if (ev.kind() == StandardWatchEventKinds.OVERFLOW) continue;
                String kind = ev.kind().name().replace("ENTRY_", "").toLowerCase();
                String line = T.format(LocalTime.now()) + "  " + kind + "  " + ev.context();
                if (w.events.size() < MAX_EVENTS) w.events.add(line);
            }
            if (!key.reset()) return;   // directory gone
        }
    }
}
