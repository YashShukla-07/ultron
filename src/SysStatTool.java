import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Map;

/**
 * sys.stat - honest system-resource snapshot: CPU load, physical memory, disk, and this JVM's heap.
 * Read-only (SAFE). CPU + memory come from the same com.sun OperatingSystemMXBean the HUD orb already
 * trusts; disk from `df -h`. Fills the "no CPU/disk monitoring" gap with a tool the planner can call.
 */
public class SysStatTool implements Tool {

    public String name() { return "sys.stat"; }

    public String description() {
        return "Report current machine resource usage: CPU load %, physical RAM used/total, disk free on the "
             + "given path (default /), and this app's JVM heap. No args, or optional 'path' for the disk check.";
    }

    public List<String> argNames() { return List.of("path"); }
    public List<String> requiredArgs() { return List.of(); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        StringBuilder sb = new StringBuilder();
        try {
            com.sun.management.OperatingSystemMXBean os =
                (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

            double cpu = os.getCpuLoad();            // whole-system, 0..1 (-1 until first sample)
            double load = os.getSystemLoadAverage(); // 1-min load average
            long total = os.getTotalMemorySize();
            long free  = os.getFreeMemorySize();
            long used  = total - free;

            sb.append("CPU: ").append(cpu < 0 ? "sampling..." : pct(cpu))
              .append("  (load avg ").append(load < 0 ? "n/a" : String.format("%.2f", load)).append(")\n");
            sb.append("RAM: ").append(gib(used)).append(" / ").append(gib(total))
              .append(" used (").append(pct((double) used / total)).append(")\n");

            Runtime rt = Runtime.getRuntime();
            long heapUsed = rt.totalMemory() - rt.freeMemory();
            sb.append("JVM heap: ").append(mib(heapUsed)).append(" / ").append(mib(rt.maxMemory())).append("\n");
        } catch (Throwable t) {
            sb.append("cpu/mem unavailable: ").append(t.getMessage()).append("\n");
        }

        String path = Proc.str(args, "path");
        if (path == null) path = "/";
        ToolResult df = Proc.run(List.of("df", "-h", path), 10);
        sb.append("Disk (").append(path).append("):\n").append(df.ok() ? df.output() : df.error());
        return ToolResult.ok(sb.toString().strip());
    }

    private static String pct(double f) { return Math.round(f * 100) + "%"; }
    private static String gib(long bytes) { return String.format("%.1f GiB", bytes / 1073741824.0); }
    private static String mib(long bytes) { return String.format("%.0f MiB", bytes / 1048576.0); }
}
