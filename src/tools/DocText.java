import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * DocText - extract readable text from many file types so Vyom can understand
 * documents, not just plain text:
 *   - plain text (txt/csv/md/json/xml/html/code) -> read as-is
 *   - Word (.docx/.doc/.rtf/.odt) -> macOS `textutil` (built-in, no deps)
 *   - Excel (.xlsx) / PowerPoint (.pptx) -> unzip + pull the XML text (pure Java)
 *   - PDF (.pdf) -> Apache PDFBox
 * The result is a plain-text rendering that fs.read hands to the ask/planner flow.
 */
public final class DocText {

    private DocText() {}

    private static final int MAX_CHARS = 120_000;   // keep the model's context sane

    /** Document formats DocText can turn into readable text (not plain-text / code - those read as-is). */
    private static final java.util.Set<String> DOC_EXTS =
        java.util.Set.of("pdf", "docx", "doc", "rtf", "odt", "xlsx", "pptx");

    /** true if a file name (or bare extension) is a rich document DocText extracts - used by web.fetch to
     *  decide whether a downloaded URL is a PDF/Office doc rather than an HTML page. */
    public static boolean isDoc(String nameOrExt) {
        if (nameOrExt == null) return false;
        String s = nameOrExt.toLowerCase(Locale.ROOT);
        int dot = s.lastIndexOf('.');
        String ext = dot >= 0 ? s.substring(dot + 1) : s;
        return DOC_EXTS.contains(ext);
    }

    /**
     * Extract text from raw document bytes (e.g. a PDF/Office file downloaded by web.fetch) by writing them
     * to a temp file and reusing the same per-format handling as {@link #extract(Path)} - PDFBox for PDF,
     * textutil for legacy Word, pure-Java unzip for the OOXML formats. The temp file is always cleaned up.
     */
    public static String extractBytes(byte[] data, String ext) throws Exception {
        String safe = ext == null ? "" : ext.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        if (safe.isEmpty()) safe = "bin";
        Path tmp = Files.createTempFile("vyom-doc-", "." + safe);
        try {
            Files.write(tmp, data);
            return extract(tmp);
        } finally {
            try { Files.deleteIfExists(tmp); } catch (Exception ignore) {}
        }
    }

    public static String extract(Path file) throws Exception {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        String out = switch (ext) {
            case "pdf"                         -> pdf(file);
            case "docx"                        -> docx(file);           // pure Java, no textutil
            case "doc", "rtf", "odt", "wordml" -> word(file);           // legacy formats: macOS textutil
            case "xlsx"                        -> xlsx(file);
            case "pptx"                        -> pptx(file);
            default                            -> Files.readString(file);   // text-like
        };
        if (out == null) out = "";
        out = out.strip();
        if (out.length() > MAX_CHARS) out = out.substring(0, MAX_CHARS) + "\n…[truncated]";
        return out;
    }

    // ---- PDF via PDFBox ----
    private static String pdf(Path file) throws Exception {
        try (PDDocument doc = PDDocument.load(file.toFile())) {
            PDFTextStripper s = new PDFTextStripper();
            s.setSortByPosition(true);
            return s.getText(doc);
        }
    }

    // ---- Word .docx: unzip + pull the paragraph text (pure Java, cross-platform) ----
    private static final Pattern W_T = Pattern.compile("<w:t(?:\\s[^>]*)?>(.*?)</w:t>", Pattern.DOTALL);
    private static String docx(Path file) throws Exception {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry e = zip.getEntry("word/document.xml");
            if (e == null) return "";
            String xml = read(zip, e);
            StringBuilder out = new StringBuilder();
            for (String para : xml.split("</w:p>")) {          // one paragraph per line
                Matcher m = W_T.matcher(para);
                StringBuilder line = new StringBuilder();
                while (m.find()) line.append(unescape(m.group(1)));
                if (line.length() > 0) out.append(line).append('\n');
            }
            return out.toString();
        }
    }

    // ---- legacy Word/RTF/ODT via macOS textutil (fallback for older formats) ----
    private static String word(Path file) throws Exception {
        // textutil runs on an untrusted file during a turn: drain on a daemon thread with a hard timeout (via
        // Abort.drain) so a stuck or huge conversion can never freeze the turn, and the process is always
        // destroyed on the way out - never leaked - even if the read throws.
        Process p = new ProcessBuilder("/usr/bin/textutil", "-convert", "txt", "-stdout", file.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            String text = Abort.drain(p, 30);
            return text == null ? "" : text;   // null == voice barge-in cancel
        } finally {
            if (p.isAlive()) p.destroyForcibly();
        }
    }

    private static final Pattern T_TAG = Pattern.compile("<(?:a:t|t)(?:\\s[^>]*)?>(.*?)</(?:a:t|t)>", Pattern.DOTALL);
    private static final Pattern ROW    = Pattern.compile("<row\\b.*?</row>", Pattern.DOTALL);
    private static final Pattern CELL   = Pattern.compile("<c\\b([^>]*)>(.*?)</c>", Pattern.DOTALL);
    private static final Pattern VVAL   = Pattern.compile("<v>(.*?)</v>", Pattern.DOTALL);
    private static final Pattern IS_T   = Pattern.compile("<t(?:\\s[^>]*)?>(.*?)</t>", Pattern.DOTALL);

    // ---- Excel .xlsx: shared strings + each sheet's rows ----
    private static String xlsx(Path file) throws Exception {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<String> shared = new ArrayList<>();
            ZipEntry ss = zip.getEntry("xl/sharedStrings.xml");
            if (ss != null) {
                String xml = read(zip, ss);
                // each <si> may hold one <t> or several <r><t>; grab all <t> in order per <si>
                for (String si : xml.split("<si>")) {
                    Matcher m = T_TAG.matcher(si);
                    StringBuilder s = new StringBuilder();
                    while (m.find()) s.append(unescape(m.group(1)));
                    if (si.contains("</si>")) shared.add(s.toString());
                }
            }
            StringBuilder outp = new StringBuilder();
            List<String> sheets = new ArrayList<>();
            for (java.util.Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                String n = e.nextElement().getName();
                if (n.matches("xl/worksheets/sheet\\d+\\.xml")) sheets.add(n);
            }
            sheets.sort(null);
            int si = 0;
            for (String sheet : sheets) {
                if (sheets.size() > 1) outp.append("--- sheet ").append(++si).append(" ---\n");
                String xml = read(zip, zip.getEntry(sheet));
                Matcher rm = ROW.matcher(xml);
                while (rm.find()) {
                    String row = rm.group();
                    Matcher cm = CELL.matcher(row);
                    List<String> cells = new ArrayList<>();
                    while (cm.find()) {
                        String attrs = cm.group(1), body = cm.group(2);
                        String val = "";
                        if (attrs.contains("t=\"s\"")) {            // shared string index
                            Matcher vm = VVAL.matcher(body);
                            if (vm.find()) { int idx = safeInt(vm.group(1)); if (idx>=0 && idx<shared.size()) val = shared.get(idx); }
                        } else if (attrs.contains("t=\"inlineStr\"")) {
                            Matcher im = IS_T.matcher(body);
                            if (im.find()) val = unescape(im.group(1));
                        } else {                                     // number / literal
                            Matcher vm = VVAL.matcher(body);
                            if (vm.find()) val = unescape(vm.group(1));
                        }
                        cells.add(val);
                    }
                    if (!cells.isEmpty()) outp.append(String.join(" | ", cells)).append('\n');
                }
            }
            return outp.toString();
        }
    }

    // ---- PowerPoint .pptx: text from each slide ----
    private static String pptx(Path file) throws Exception {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<String> slides = new ArrayList<>();
            for (java.util.Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                String n = e.nextElement().getName();
                if (n.matches("ppt/slides/slide\\d+\\.xml")) slides.add(n);
            }
            slides.sort((a,b) -> Integer.compare(slideNum(a), slideNum(b)));
            StringBuilder outp = new StringBuilder();
            int i = 0;
            for (String slide : slides) {
                outp.append("--- slide ").append(++i).append(" ---\n");
                String xml = read(zip, zip.getEntry(slide));
                Matcher m = T_TAG.matcher(xml);
                while (m.find()) { String t = unescape(m.group(1)).strip(); if (!t.isEmpty()) outp.append(t).append('\n'); }
            }
            return outp.toString();
        }
    }

    // ---- helpers ----
    private static String read(ZipFile zip, ZipEntry e) throws Exception {
        try (InputStream in = zip.getInputStream(e)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            in.transferTo(b);
            return b.toString(StandardCharsets.UTF_8);
        }
    }
    private static int slideNum(String n){ Matcher m = Pattern.compile("slide(\\d+)").matcher(n); return m.find()?safeInt(m.group(1)):0; }
    private static int safeInt(String s){ try { return Integer.parseInt(s.strip()); } catch (Exception e){ return -1; } }
    private static String unescape(String s){
        return s.replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
                .replace("&quot;","\"").replace("&apos;","'");
    }
}
