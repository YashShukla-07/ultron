import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * self.train - retrain Vyom's OFFLINE model on his own accumulated experience. This is the compute-heavy other
 * half of "learning that changes weights": {@link Sadhana} grows the dataset from proven plans, and this drives
 * the real fine-tune - it shells out to the vetted MLX pipeline (models/train/train.sh then fuse_and_gguf.sh),
 * which LoRA-tunes a small base on the Apple GPU and registers the result with Ollama as vyom-fast-trained:3b
 * (which {@code Ai.localFor} already prefers). Fine-tuning shapes STYLE + tool-FORMAT, not raw IQ; the cloud
 * path (the real intelligence) is untouched.
 *
 * Safe by design - this is a self-upgrade that stays INSIDE the boundary and never surprises Yash:
 *   - DANGEROUS risk, so the Gate ALWAYS re-confirms with the user; it can never fire autonomously (the inner
 *     loop only thinks, and a DANGEROUS tool is never auto-approved).
 *   - runs only on Apple Silicon macOS, only when the pipeline folder is present (a dev checkout), only when the
 *     dataset has enough rows, and only when the scripts sit inside Vyom's boundary ({@link Seema}).
 *   - one run at a time; the actual fine-tune runs on a background daemon so it never blocks a turn, streaming
 *     progress; a bad run only affects the offline SIMPLE tier, which falls back to vyom-fast:3b -> qwen.
 * The precondition + orchestration logic is testable without ever launching a process (a real train run is never
 * executed by the tests - it would download a base model and grind the GPU for many minutes).
 */
public class TrainTool implements Tool {

    private static final int MIN_ROWS = 20;   // below this a fine-tune isn't worth the compute; grow data first

    private final Sadhana sadhana;            // fold in the latest proven plans right before training (may be null)
    private final Path projectRoot;           // where models/train lives (the dev checkout)
    private volatile Consumer<String> log = System.out::println;
    private volatile boolean running = false;

    public TrainTool(Sadhana sadhana) { this(sadhana, Paths.get(System.getProperty("user.dir", "."))); }

    TrainTool(Sadhana sadhana, Path projectRoot) {
        this.sadhana = sadhana;
        this.projectRoot = projectRoot;
    }

    /** route progress to a sink (e.g. the HUD activity feed). */
    public void setLog(Consumer<String> l) { if (l != null) this.log = l; }

    public String name() { return "self.train"; }
    public String description() {
        return "Retrain Vyom's OFFLINE model on his own accumulated successes (LoRA fine-tune via the local MLX "
             + "pipeline; registers vyom-fast-trained:3b with Ollama). Heavy + slow (~10-40 min on the Apple GPU) "
             + "and macOS/Apple-Silicon only. Shapes his offline style + tool-format, not raw intelligence.";
    }
    public List<String> argNames() { return List.of(); }
    public Risk risk() { return Risk.DANGEROUS; }   // always re-confirmed by the Gate; never autonomous
    public String planHint() { return "retrain Vyom's own offline model from his accumulated experience (compute-heavy, opt-in, macOS only)"; }

    private Path trainSh() { return projectRoot.resolve("models").resolve("train").resolve("train.sh"); }
    private Path fuseSh()  { return projectRoot.resolve("models").resolve("train").resolve("fuse_and_gguf.sh"); }
    private Path dataFile(){ return projectRoot.resolve("models").resolve("train").resolve("data").resolve("train.jsonl"); }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (running) return ToolResult.ok("A retraining run is already in progress - I'll tell you when it finishes.");

        String err = preflight(trainSh(), dataFile(),
                System.getProperty("os.name"), System.getProperty("os.arch"), MIN_ROWS);
        if (err != null) return ToolResult.fail(err);

        running = true;
        Thread t = new Thread(() -> {
            try { emit(runPipeline(this::launch, this::emit)); }
            catch (Exception e) { emit("training: error " + e.getMessage()); }
            finally { running = false; }
        }, "vyom-train");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();

        int rows = countRows(dataFile());
        return ToolResult.ok("Started retraining my offline model from " + rows + " of my own examples. It runs on "
                + "the Apple GPU and takes ~10-40 min; I'll keep working and tell you when it's done. Your cloud "
                + "intelligence is unchanged - this only sharpens my offline self.");
    }

    // ---- orchestration (synchronous + injectable, so it's testable without launching a real process) --------

    /**
     * The retrain sequence: fold in the latest proven plans, fine-tune, then fuse + register. {@code launch}
     * returns each script's exit code (the real one runs it; a test injects a fake). Emits progress; returns the
     * final status line. Any non-zero exit short-circuits, so fuse never runs on a failed fine-tune.
     */
    String runPipeline(ToIntFunction<Path> launch, Consumer<String> emit) {
        if (sadhana != null) { try { sadhana.export(); } catch (Exception ignored) {} }
        emit.accept("training: fine-tuning on the Apple GPU (this takes a while)…");
        int rc1 = launch.applyAsInt(trainSh());
        if (rc1 != 0) return "training: fine-tune failed (exit " + rc1 + ") - offline model left unchanged.";
        emit.accept("training: fusing and registering the model with Ollama…");
        int rc2 = launch.applyAsInt(fuseSh());
        if (rc2 != 0) return "training: fuse/register failed (exit " + rc2 + ") - offline model left unchanged.";
        return "training: done - my offline model is retrained (vyom-fast-trained:3b). It'll be used on the next "
             + "offline simple turn.";
    }

    /**
     * All the reasons a retrain must NOT start, or null when it's clear to run. Pure + static so every gate is
     * unit-testable: Apple-Silicon macOS only, the pipeline must be present and INSIDE the boundary, and the
     * dataset must have enough rows to be worth the compute.
     */
    static String preflight(Path trainSh, Path dataFile, String osName, String osArch, int minRows) {
        if (osName == null || !osName.toLowerCase().contains("mac"))
            return "Offline retraining needs macOS (the MLX pipeline is Apple-only).";
        if (osArch == null || !(osArch.toLowerCase().contains("aarch64") || osArch.toLowerCase().contains("arm")))
            return "Offline retraining needs Apple Silicon (MLX trains on the Apple GPU).";
        if (trainSh == null || !Files.exists(trainSh))
            return "The training pipeline (models/train) isn't here - retraining runs from the project checkout.";
        if (Seema.outside(trainSh.toString()))
            return "Refused: the training script is outside Vyom's boundary.";
        int rows = countRows(dataFile);
        if (rows < minRows)
            return "The training set has only " + rows + " example(s) - grow it first (use me more, or run "
                 + "self.dataset), ideally to a few hundred, before a fine-tune is worth the time.";
        return null;
    }

    /** non-blank lines in the dataset file (0 when absent/unreadable). Pure over a path, for the preflight gate. */
    static int countRows(Path dataFile) {
        if (dataFile == null || !Files.exists(dataFile)) return 0;
        try {
            int n = 0;
            for (String line : Files.readAllLines(dataFile)) if (!line.isBlank()) n++;
            return n;
        } catch (Exception e) { return 0; }
    }

    /** the real script launcher: run it with bash in the pipeline dir, streaming output to the log, return rc. */
    private int launch(Path script) {
        try {
            ProcessBuilder pb = new ProcessBuilder("bash", script.toString());
            if (script.getParent() != null) pb.directory(script.getParent().toFile());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (var br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (Abort.stopped()) { p.destroy(); break; }
                    String l = line.strip();
                    if (!l.isEmpty()) emit("  " + (l.length() > 200 ? l.substring(0, 200) + "…" : l));
                }
            }
            return p.waitFor();
        } catch (Exception e) {
            emit("training: launch error " + e.getMessage());
            return -1;
        }
    }

    private void emit(String s) {
        try { log.accept(s); } catch (Exception ignored) {}
    }
}
