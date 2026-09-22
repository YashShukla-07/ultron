import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Ocr - offline text extraction from an image, shared by {@link OcrTool} and {@link VisionTool} (as its
 * offline fallback). On-device, no API key, no network:
 *   1. Apple's Vision framework (VNRecognizeTextRequest) via the system `swift` interpreter - built in to
 *      macOS, high quality, the preferred path.
 *   2. tesseract, if it happens to be installed (brew) - a portable fallback.
 * Returns the recognised text, or null if neither engine is available or nothing readable was found. The
 * Swift helper is written once to the scripts dir and reused; all paths are passed as argv (no shell), so a
 * filename can't inject anything.
 */
final class Ocr {

    private Ocr() {}

    /** The Apple Vision OCR helper. Reads an image path from argv[0], prints recognised lines to stdout. */
    private static final String SWIFT = """
        import Foundation
        import Vision
        import AppKit

        guard CommandLine.arguments.count > 1 else { exit(2) }
        let path = CommandLine.arguments[1]
        guard let img = NSImage(contentsOfFile: path),
              let cg = img.cgImage(forProposedRect: nil, context: nil, hints: nil) else {
            FileHandle.standardError.write("cannot load image\\n".data(using: .utf8)!)
            exit(3)
        }
        let req = VNRecognizeTextRequest()
        req.recognitionLevel = .accurate
        req.usesLanguageCorrection = true
        let handler = VNImageRequestHandler(cgImage: cg, options: [:])
        do {
            try handler.perform([req])
            var lines: [String] = []
            for o in (req.results ?? []) {
                if let top = o.topCandidates(1).first { lines.append(top.string) }
            }
            print(lines.joined(separator: "\\n"))
        } catch {
            FileHandle.standardError.write("ocr failed\\n".data(using: .utf8)!)
            exit(4)
        }
        """;

    /** True if any offline OCR engine is available on this machine. */
    static boolean available() {
        return Proc.has("swift") || Proc.has("tesseract");
    }

    /** A one-line note on which engine (if any) is available, for honest tool messages. */
    static String engineNote() {
        if (Proc.has("swift")) return "Apple Vision (offline, built-in)";
        if (Proc.has("tesseract")) return "tesseract (offline)";
        return "none — install the macOS command line tools (xcode-select --install) for Apple Vision OCR";
    }

    /**
     * Extract text from an image file. Returns the recognised text, or null if no engine is available or
     * nothing readable was found. Never throws.
     */
    static String extract(File image) {
        if (image == null || !image.exists()) return null;
        String viaVision = viaVision(image);
        if (viaVision != null && !viaVision.isBlank()) return viaVision.strip();
        String viaTesseract = viaTesseract(image);
        if (viaTesseract != null && !viaTesseract.isBlank()) return viaTesseract.strip();
        return null;
    }

    private static String viaVision(File image) {
        if (!Proc.has("swift")) return null;
        try {
            File dir = new File(AppDirs.scripts());
            File script = new File(dir, "ocr_vision.swift");
            File bin = new File(dir, "ocr_vision");
            byte[] src = SWIFT.getBytes(StandardCharsets.UTF_8);
            // Write (or refresh) the helper once; cheap and self-healing if edited/removed.
            if (!script.exists() || script.length() != src.length) {
                dir.mkdirs();
                Files.write(script.toPath(), src);
                bin.delete();   // source changed -> rebuild the compiled binary
            }
            // Compile ONCE to a cached binary so every real call is fast (no repeated cold `swift` compile,
            // which is what makes the first interpreted run slow enough to time out). swiftc ~ one-time cost.
            if (!bin.exists() && Proc.has("swiftc")) {
                Proc.run(List.of("swiftc", "-O", script.getAbsolutePath(), "-o", bin.getAbsolutePath()), 180);
            }
            ToolResult r;
            if (bin.exists() && bin.canExecute()) {
                // Generous timeout: the Vision framework's FIRST load in a fresh process can take tens of
                // seconds; every subsequent call is fast. A too-tight timeout here is what makes the very
                // first OCR come back empty.
                r = Proc.run(List.of(bin.getAbsolutePath(), image.getAbsolutePath()), 120);
            } else {
                // No swiftc, or compile failed: interpret directly, with a generous cold-compile timeout.
                r = Proc.run(List.of("swift", script.getAbsolutePath(), image.getAbsolutePath()), 180);
            }
            return r.ok() ? r.output() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String viaTesseract(File image) {
        if (!Proc.has("tesseract")) return null;
        try {
            // tesseract <img> stdout -> text on stdout
            ToolResult r = Proc.run(List.of("tesseract", image.getAbsolutePath(), "stdout"), 60);
            return r.ok() ? r.output() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
