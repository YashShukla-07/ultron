import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.multipdf.Splitter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

/**
 * pdf - structural PDF operations, on the PDFBox that's already bundled (doc.create uses it to WRITE PDFs;
 * fs.read already EXTRACTS a PDF's text). The gap this fills is manipulating whole PDFs:
 *   op=merge  inputs=<a.pdf,b.pdf,…> output=<out.pdf>   -> concatenate several PDFs into one
 *   op=split  input=<in.pdf> [output=<dir>]             -> one file per page
 *   op=info   input=<in.pdf>                            -> page count + metadata
 * WRITE: merge/split create files (gated); info is read-only but shares the WRITE floor. All paths are
 * FileAccess-resolved.
 */
public class PdfTool implements Tool {

    private final FileAccess access;
    public PdfTool(FileAccess access) { this.access = access; }

    public String name() { return "pdf"; }
    public String description() {
        return "Manipulate PDF files. Args: op (merge|split|info). merge inputs=<comma-separated .pdf paths> "
             + "output=<out.pdf> = join them; split input=<in.pdf> [output=<folder>] = one PDF per page; "
             + "info input=<in.pdf> = page count and metadata. To READ a PDF's text, use fs.read instead.";
    }
    public List<String> argNames() { return List.of("op", "inputs", "input", "output"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() { return "use me to merge/split/inspect PDF files; fs.read is for reading a PDF's text"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (merge|split|info)");

        switch (op.toLowerCase()) {
            case "merge" -> { return merge(Proc.str(args, "inputs"), Proc.str(args, "output")); }
            case "split" -> { return split(Proc.str(args, "input"), Proc.str(args, "output")); }
            case "info" -> { return info(Proc.str(args, "input")); }
            default -> { return ToolResult.fail("unknown op: " + op + " (use merge|split|info)"); }
        }
    }

    private ToolResult merge(String inputs, String output) {
        if (inputs == null) return ToolResult.fail("merge needs 'inputs' (comma-separated .pdf paths)");
        if (output == null) return ToolResult.fail("merge needs 'output' (the combined .pdf path)");
        java.nio.file.Path outP = access.resolve(output);
        if (outP == null) return ToolResult.fail("output isn't inside an allowed folder");
        try {
            PDFMergerUtility m = new PDFMergerUtility();
            m.setDestinationFileName(outP.toString());
            int n = 0;
            for (String raw : inputs.split(",")) {
                String p = raw.strip();
                if (p.isEmpty()) continue;
                java.nio.file.Path inP = access.resolve(p);
                if (inP == null) return ToolResult.fail("input isn't inside an allowed folder: " + p);
                File f = inP.toFile();
                if (!f.exists()) return ToolResult.fail("no such PDF: " + f);
                m.addSource(f);
                n++;
            }
            if (n < 2) return ToolResult.fail("merge needs at least 2 input PDFs");
            m.mergeDocuments(org.apache.pdfbox.io.MemoryUsageSetting.setupMainMemoryOnly());
            return ToolResult.ok("merged " + n + " PDFs -> " + outP);
        } catch (Exception e) {
            return ToolResult.fail("merge failed: " + e.getMessage());
        }
    }

    private ToolResult split(String input, String output) {
        if (input == null) return ToolResult.fail("split needs 'input' (a .pdf path)");
        java.nio.file.Path inP = access.resolve(input);
        if (inP == null) return ToolResult.fail("input isn't inside an allowed folder");
        File in = inP.toFile();
        if (!in.exists()) return ToolResult.fail("no such PDF: " + in);
        String base = in.getName().replaceFirst("(?i)\\.pdf$", "");
        File dir;
        if (output != null) {
            java.nio.file.Path d = access.resolve(output);
            if (d == null) return ToolResult.fail("output folder isn't inside an allowed folder");
            dir = d.toFile();
        } else {
            dir = new File(in.getParentFile(), base + "-pages");
        }
        dir.mkdirs();
        try (PDDocument doc = PDDocument.load(in)) {
            List<File> written = new ArrayList<>();
            Splitter splitter = new Splitter();
            List<PDDocument> pages = splitter.split(doc);
            int i = 1;
            for (PDDocument page : pages) {
                File out = new File(dir, base + "-p" + i + ".pdf");
                try (PDDocument pd = page) { pd.save(out); }
                written.add(out);
                i++;
            }
            return ToolResult.ok("split into " + written.size() + " pages -> " + dir);
        } catch (Exception e) {
            return ToolResult.fail("split failed: " + e.getMessage());
        }
    }

    private ToolResult info(String input) {
        if (input == null) return ToolResult.fail("info needs 'input' (a .pdf path)");
        java.nio.file.Path inP = access.resolve(input);
        if (inP == null) return ToolResult.fail("input isn't inside an allowed folder");
        File in = inP.toFile();
        if (!in.exists()) return ToolResult.fail("no such PDF: " + in);
        try (PDDocument doc = PDDocument.load(in)) {
            StringBuilder sb = new StringBuilder();
            sb.append(in.getName()).append('\n');
            sb.append("pages: ").append(doc.getNumberOfPages()).append('\n');
            sb.append("encrypted: ").append(doc.isEncrypted()).append('\n');
            PDDocumentInformation di = doc.getDocumentInformation();
            if (di != null) {
                if (di.getTitle() != null) sb.append("title: ").append(di.getTitle()).append('\n');
                if (di.getAuthor() != null) sb.append("author: ").append(di.getAuthor()).append('\n');
                if (di.getCreator() != null) sb.append("creator: ").append(di.getCreator()).append('\n');
            }
            return ToolResult.ok(sb.toString().strip());
        } catch (Exception e) {
            return ToolResult.fail("couldn't read PDF: " + e.getMessage());
        }
    }
}
