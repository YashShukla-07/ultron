import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

/**
 * doc.create - produce a REAL, openable document from text, fixing the "file is damaged" bug where
 * Vyom used fs.write to dump plain text into a .pdf/.docx/.xlsx name (which macOS then refuses as
 * corrupt, because the bytes were never that format). Here every format is genuinely valid with no
 * extra libraries:
 *   pdf  -> a true PDF via the bundled PDFBox (wrapped + paginated)
 *   docx -> actually written as .rtf, a text-based rich-text format Word/Pages/TextEdit open natively
 *   xlsx -> actually written as .csv, which Excel/Numbers open natively (content must be CSV rows)
 *   txt/md -> plain text
 * WRITE: it creates a file, so it is gated.
 */
public class DocMakeTool implements Tool {

    private final FileAccess access;
    public DocMakeTool(FileAccess access) { this.access = access; }

    public String name() { return "doc.create"; }

    public String description() {
        return "Create a real, openable document (NOT plain text with a fake extension - use this, never "
             + "fs.write, for pdf/word/excel). Args: path (with extension), content (the text; for a "
             + "spreadsheet, CSV rows), and optional title. Extensions: .pdf -> true PDF; .doc/.docx -> "
             + "saved as .rtf (opens in Word/Pages); .xls/.xlsx -> saved as .csv (opens in Excel); "
             + ".txt/.md -> plain. Returns the actual file written.";
    }

    public List<String> argNames() { return List.of("path", "content", "title"); }
    public List<String> requiredArgs() { return List.of("path", "content"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String pathArg = Proc.str(args, "path");
        Object contentObj = args.get("content");
        if (pathArg == null || contentObj == null) return ToolResult.fail("need 'path' and 'content'");
        String content = contentObj.toString();
        String title = Proc.str(args, "title");

        Path target = access.resolve(pathArg);
        if (target == null) return ToolResult.fail("path not allowed: " + pathArg);

        String lower = pathArg.toLowerCase();
        try {
            if (target.getParent() != null) Files.createDirectories(target.getParent());

            if (lower.endsWith(".pdf")) {
                Path out = writePdf(target, title, content);
                return ToolResult.ok("PDF created: " + out);
            }
            if (lower.endsWith(".doc") || lower.endsWith(".docx")) {
                Path out = swapExt(target, "rtf");
                Files.writeString(out, toRtf(title, content));
                return ToolResult.ok("Word-compatible document created: " + out + " (RTF, opens in Word/Pages)");
            }
            if (lower.endsWith(".xls") || lower.endsWith(".xlsx")) {
                Path out = swapExt(target, "csv");
                Files.writeString(out, content);
                return ToolResult.ok("spreadsheet created: " + out + " (CSV, opens in Excel/Numbers)");
            }
            // txt / md / anything else -> plain text, which is genuinely valid for those
            Files.writeString(target, title != null ? title + "\n\n" + content : content);
            return ToolResult.ok("file created: " + target);
        } catch (Exception e) {
            return ToolResult.fail("could not create document: " + e.getMessage());
        }
    }

    private static Path swapExt(Path target, String ext) {
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return target.resolveSibling(base + "." + ext);
    }

    private Path writePdf(Path target, String title, String content) throws Exception {
        final float margin = 50, leading = 15, top = PDRectangle.LETTER.getHeight() - margin;
        final float width = PDRectangle.LETTER.getWidth() - 2 * margin;
        final int fontSize = 11;
        List<String> lines = wrap((title != null ? title + "\n\n" : "") + content, width, fontSize);

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            cs.beginText();
            cs.setFont(PDType1Font.HELVETICA, fontSize);
            cs.setLeading(leading);
            cs.newLineAtOffset(margin, top);
            float y = top;
            for (String line : lines) {
                if (y <= margin) {                      // new page when we run off the bottom
                    cs.endText(); cs.close();
                    page = new PDPage(PDRectangle.LETTER);
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, fontSize);
                    cs.setLeading(leading);
                    cs.newLineAtOffset(margin, top);
                    y = top;
                }
                cs.showText(sanitize(line));
                cs.newLine();
                y -= leading;
            }
            cs.endText();
            cs.close();
            doc.save(target.toFile());
        }
        return target;
    }

    /** Break text into lines that fit the page width; respects existing newlines. */
    private static List<String> wrap(String text, float width, int fontSize) throws Exception {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            if (para.isEmpty()) { out.add(""); continue; }
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String trial = line.length() == 0 ? word : line + " " + word;
                float w = PDType1Font.HELVETICA.getStringWidth(sanitize(trial)) / 1000 * fontSize;
                if (w > width && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(word); }
                else line = new StringBuilder(trial);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** PDFBox's standard fonts only encode WinAnsi; drop anything outside it so showText never throws. */
    private static String sanitize(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) b.append(c >= 32 && c < 256 ? c : '?');
        return b.toString();
    }

    private static String toRtf(String title, String content) {
        StringBuilder b = new StringBuilder("{\\rtf1\\ansi\\deff0{\\fonttbl{\\f0 Helvetica;}}\\fs24 ");
        if (title != null) b.append("{\\b\\fs32 ").append(rtfEscape(title)).append("}\\par\\par ");
        for (String line : content.split("\n", -1)) b.append(rtfEscape(line)).append("\\par ");
        b.append('}');
        return b.toString();
    }

    private static String rtfEscape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '\\' || c == '{' || c == '}') b.append('\\').append(c);
            else if (c < 128) b.append(c);
            else b.append("\\u").append((int) c).append('?');   // RTF unicode escape
        }
        return b.toString();
    }
}
