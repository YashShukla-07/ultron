import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Ocr - offline text extraction from an image, shared by {@link OcrTool} and {@link VisionTool} (as its
 * offline fallback). On-device, no API key, no network:
 *   1. Apple's Vision framework (VNRecognizeTextRequest) - built in to macOS, high quality, preferred.
 *      A small Swift helper is compiled ONCE with swiftc to a cached binary and then kept RESIDENT as a
 *      daemon (serve mode): the Vision framework loads once, so every subsequent call is fast instead of
 *      paying process-spawn + framework-init each time. Mirrors the warm kokoro/Vaani daemon pattern.
 *   2. tesseract, if installed - a portable fallback.
 * Multi-language: pass a comma-separated BCP-47 list (e.g. "hi,en") to read non-English / mixed text.
 * Every path is passed to the child without a shell, so a filename can't inject anything. All reads are
 * deadline-bounded so a wedged daemon degrades to the one-shot binary instead of hanging the caller.
 */
final class Ocr {

    private Ocr() {}

    private static final String SENTINEL = "<<<OCR-END>>>";
    private static final long REQ_TIMEOUT_MS = 120_000;   // first Vision load in a fresh process can be slow

    /** The Apple Vision OCR helper. One-shot: `bin <path> [langs]`. Daemon: `bin --serve`, one "langs\tpath"
     *  request per line, replies with the text then a lone SENTINEL line (written unbuffered so Java sees it). */
    private static final String SWIFT = """
        import Foundation
        import Vision
        import AppKit

        func recognize(_ path: String, _ langs: [String]) -> String? {
            guard let img = NSImage(contentsOfFile: path),
                  let cg = img.cgImage(forProposedRect: nil, context: nil, hints: nil) else { return nil }
            let req = VNRecognizeTextRequest()
            req.recognitionLevel = .accurate
            req.usesLanguageCorrection = true
            if !langs.isEmpty { req.recognitionLanguages = langs }
            let handler = VNImageRequestHandler(cgImage: cg, options: [:])
            do {
                try handler.perform([req])
                var lines: [String] = []
                for o in (req.results ?? []) {
                    if let top = o.topCandidates(1).first { lines.append(top.string) }
                }
                return lines.joined(separator: "\\n")
            } catch { return nil }
        }

        func emit(_ s: String) {
            FileHandle.standardOutput.write((s + "\\n").data(using: .utf8)!)
        }

        let args = CommandLine.arguments
        if args.count >= 2 && args[1] == "--serve" {
            while let line = readLine(strippingNewline: true) {
                let parts = line.components(separatedBy: "\\t")
                let langs = (parts.count > 1 && !parts[0].isEmpty) ? parts[0].components(separatedBy: ",") : []
                let path = parts.count > 1 ? parts[1] : parts[0]
                if let text = recognize(path, langs) { emit(text) }
                emit("<<<OCR-END>>>")
            }
            exit(0)
        } else {
            guard args.count > 1 else { exit(2) }
            let langs = (args.count > 2 && !args[2].isEmpty) ? args[2].components(separatedBy: ",") : []
            if let text = recognize(args[1], langs) { print(text); exit(0) } else { exit(3) }
        }
        """;

    // ---- resident daemon state (guarded by LOCK) ----
    private static final Object LOCK = new Object();
    private static Process proc;

    static {
        // Lifecycle (the one owner of WHEN) stops the resident OCR daemon at exit. Before, ensureUp() added a NEW
        // JVM shutdown hook on every (re)spawn, so hooks piled up over a long session.
        Lifecycle.resource("ocr", Lifecycle.Kind.PROCESS, "Vision OCR daemon: spawned on first OCR, stopped at exit")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = proc; return p != null && p.isAlive(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { Process p = proc; return p != null && p.isAlive(); } })
            .stop(new Runnable() { public void run() { synchronized (LOCK) { kill(); } } })
            .register();
    }
    private static BufferedWriter in;
    private static BufferedReader out;

    /** True if any offline OCR engine is available on this machine. */
    static boolean available() { return Proc.has("swift") || Proc.has("tesseract"); }

    /** A one-line note on which engine (if any) is available, for honest tool messages. */
    static String engineNote() {
        if (Proc.has("swift")) return "Apple Vision (offline, built-in)";
        if (Proc.has("tesseract")) return "tesseract (offline)";
        return "none — install the macOS command line tools (xcode-select --install) for Apple Vision OCR";
    }

    /** Extract text with the default (auto) language set. */
    static String extract(File image) { return extract(image, null); }

    /**
     * Extract text from an image. {@code langsCsv} is an optional comma-separated BCP-47 list (e.g. "hi,en");
     * null/blank = Vision's automatic language set. Returns the recognised text, or null if no engine is
     * available or nothing readable was found. Never throws.
     */
    static String extract(File image, String langsCsv) {
        if (image == null || !image.exists()) return null;
        String langs = (langsCsv == null) ? "" : langsCsv.strip();

        // Preferred: the resident Vision daemon (fast on repeat). Falls back to one-shot on any trouble.
        if (Proc.has("swift")) {
            String viaDaemon = daemonExtract(image, langs);
            if (viaDaemon != null) return viaDaemon.isBlank() ? "" : viaDaemon.strip();
            String viaOnce = onceExtract(image, langs);
            if (viaOnce != null && !viaOnce.isBlank()) return viaOnce.strip();
        }
        String viaTess = viaTesseract(image);
        if (viaTess != null && !viaTess.isBlank()) return viaTess.strip();
        return null;
    }

    // --- daemon path ---

    private static String daemonExtract(File image, String langs) {
        synchronized (LOCK) {
            try {
                if (!ensureUp()) return null;
                in.write(langs + "\t" + image.getAbsolutePath());
                in.write("\n");
                in.flush();
                long deadline = System.currentTimeMillis() + REQ_TIMEOUT_MS;
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = readLineTimed(out, deadline)) != null) {
                    if (line.equals(SENTINEL)) return sb.toString();
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
                // EOF or timeout before the sentinel -> the daemon died or wedged. Kill; caller falls back.
                kill();
                return null;
            } catch (Exception e) {
                kill();
                return null;
            }
        }
    }

    /** Start the resident `bin --serve` if it isn't already running. Caller holds LOCK. */
    private static boolean ensureUp() {
        if (proc != null && proc.isAlive()) return true;
        kill();   // clear any half-dead handles
        File bin = built();
        try {
            ProcessBuilder pb = (bin != null && bin.canExecute())
                    ? new ProcessBuilder(bin.getAbsolutePath(), "--serve")
                    : new ProcessBuilder("swift", new File(AppDirs.scripts(), "ocr_vision.swift").getAbsolutePath(), "--serve");
            pb.redirectErrorStream(false);   // keep Vision's stderr noise off the stdout protocol
            proc = pb.start();
            in = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
            out = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            kill();
            return false;
        }
    }

    private static void kill() {
        try { if (proc != null) proc.destroyForcibly(); } catch (Exception ignore) {}
        proc = null; in = null; out = null;
    }

    // --- one-shot fallback (also builds the binary the daemon reuses) ---

    private static String onceExtract(File image, String langs) {
        File bin = built();
        try {
            List<String> argv = (bin != null && bin.canExecute())
                    ? List.of(bin.getAbsolutePath(), image.getAbsolutePath(), langs)
                    : List.of("swift", new File(AppDirs.scripts(), "ocr_vision.swift").getAbsolutePath(),
                              image.getAbsolutePath(), langs);
            ToolResult r = Proc.run(argv, 180);
            return r.ok() ? r.output() : null;
        } catch (Exception e) { return null; }
    }

    /** Ensure the Swift source is on disk and compiled to a cached binary; returns the binary (or null). */
    private static File built() {
        if (!Proc.has("swift")) return null;
        try {
            File dir = new File(AppDirs.scripts());
            File script = new File(dir, "ocr_vision.swift");
            File bin = new File(dir, "ocr_vision");
            byte[] src = SWIFT.getBytes(StandardCharsets.UTF_8);
            if (!script.exists() || script.length() != src.length) {
                dir.mkdirs();
                Files.write(script.toPath(), src);
                bin.delete();   // source changed -> rebuild
            }
            if (!bin.exists() && Proc.has("swiftc")) {
                Proc.run(List.of("swiftc", "-O", script.getAbsolutePath(), "-o", bin.getAbsolutePath()), 180);
            }
            return bin.exists() ? bin : null;
        } catch (Exception e) { return null; }
    }

    private static String viaTesseract(File image) {
        if (!Proc.has("tesseract")) return null;
        try {
            ToolResult r = Proc.run(List.of("tesseract", image.getAbsolutePath(), "stdout"), 60);
            return r.ok() ? r.output() : null;
        } catch (Exception e) { return null; }
    }

    /**
     * Read one '\n'-terminated line, giving up at {@code deadlineMs}. Returns null on EOF (child died) OR
     * timeout (child wedged) — caller treats both the same: kill and fall back. Same deadline-bounded read
     * as VaaniDaemon, so a stalled Vision load can never hang the calling tool.
     */
    private static String readLineTimed(BufferedReader r, long deadlineMs) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (r.ready()) {
                int c = r.read();
                if (c < 0) return sb.length() == 0 ? null : sb.toString();
                if (c == '\n') return sb.toString();
                if (c != '\r') sb.append((char) c);
            } else {
                if (System.currentTimeMillis() > deadlineMs) return null;
                try { Thread.sleep(5); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return null; }
            }
        }
    }
}
