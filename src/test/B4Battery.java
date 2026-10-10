import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

/**
 * B4 headless multimodal battery — standalone driver (NOT part of the suite; run by hand).
 * Exercises the real tool classes against the live keys.env. Generated artifacts live in a
 * throwaway dir under the project (an allowed FileAccess root) and are deleted at the end.
 */
public class B4Battery {
    static Path dir;
    static final String Q = "Look at this image carefully and describe EVERYTHING you can see. "
        + "Read ALL visible text word-for-word. Describe shapes and colours. Be thorough.";

    public static void main(String[] a) throws Exception {
        dir = Paths.get("_b4tmp").toAbsolutePath();
        Files.createDirectories(dir);
        Path png = dir.resolve("test.png");
        makeImage(png.toFile());
        Path pdf = dir.resolve("invoice.pdf");
        makePdf(pdf.toFile());

        FileAccess fa = new FileAccess();
        VisionTool vision = new VisionTool(fa);

        boolean doLocal = a.length > 0 && a[0].equals("local");
        if (doLocal) {
            hdr("1. LOCAL OFFLINE VLM (brain LOCAL, zero cloud) — " + Netra.localModel());
            Netra local = new Netra(vision, null);
            local.setCloudPrimary(() -> false);   // offline: ONLY the local tier
            vision.setNetra(local);
            System.out.println("stages (offline) = " + local.stages());
            String b64 = b64(png.toFile());
            long t0 = System.currentTimeMillis();
            Netra.Result lr = local.see(b64, "data:image/jpeg;base64," + b64, Q);
            long ms = System.currentTimeMillis() - t0;
            System.out.println("local look (" + ms + " ms) => " + (lr == null ? "NULL" : "(" + lr.tag() + ")\n" + lr.answer()));
            deltree(dir.toFile());
            return;
        }

        Netra cloud = new Netra(vision, null);
        cloud.setCloudPrimary(() -> true);
        vision.setNetra(cloud);

        hdr("2a. attach-image path -> image.look (online cloud eye)");
        run(vision, Map.of("path", png.toString(), "question", Q));

        hdr("2b. typed image URL analysis -> image.look fetches the URL (B1)");
        run(vision, Map.of("path", "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a8/Tour_Eiffel_Wikimedia_Commons.jpg/330px-Tour_Eiffel_Wikimedia_Commons.jpg",
                           "question", "What landmark is this? One sentence."));

        hdr("2c. honest ask: analysis intent, NO image given -> never fabricates (B1)");
        run(vision, Map.of("question", "what's in this image"));

        hdr("3. OCR (offline, on-device Apple Vision / tesseract)");
        OcrTool ocr = new OcrTool(fa);
        print(ocr.run(Map.of("path", png.toString())));

        hdr("4. PDF read = fs.read -> DocText -> PDFBox");
        ReadTool read = new ReadTool(fa);
        print(read.run(Map.of("path", pdf.toString())));

        hdr("5. image.generate (quick)");
        ImageTool gen = new ImageTool();
        print(gen.run(Map.of("prompt", "a single red apple on a white table", "quality", "quick")));

        hdr("6. web.image (download a real photo for image.look)");
        WebImageTool web = new WebImageTool();
        print(web.run(Map.of("query", "Eiffel Tower")));

        hdr("7. B1/B3 ROUTING via FastRouter.fastPlan (deterministic)");
        String[][] cases = {
            {"analyse " + png, "typed path analysis -> image.look"},
            {"what does " + png + " say", "read-intent path -> image.look"},
            {"describe the image at https://example.com/x.png", "URL analysis -> image.look"},
            {"show " + png, "display verb -> photo.show (unchanged)"},
            {"read the error on my screen and fix it", "SEE->ACT seed screen.read + loop"},
            {"compare " + dir.resolve("a.png") + " and " + dir.resolve("b.png"), "LOOK->COMPARE two looks + ask"},
            {"what's different between " + dir.resolve("a.png") + " and " + dir.resolve("b.png"), "compare two images"},
            {"what is the capital of france", "plain question -> NOT hijacked"},
            {"read main.py", "file read -> NOT hijacked"},
            {"what's on my screen", "screen.read (not image.look)"},
        };
        for (String[] c : cases) {
            List<Step> plan = FastRouter.fastPlan(c[0]);
            System.out.printf("  %-58s => %s%n", "\"" + c[0].replace(dir.toString(), "…") + "\"", fmt(plan) + "   [" + c[1] + "]");
        }

        deltree(dir.toFile());
        System.out.println("\n[cleanup] removed " + dir);
    }

    static void run(VisionTool v, Map<String, Object> args) {
        long t0 = System.currentTimeMillis();
        ToolResult r = v.run(args);
        long ms = System.currentTimeMillis() - t0;
        System.out.println("  (" + ms + " ms) ok=" + r.ok() + " => " + oneLine(r.ok() ? r.output() : r.error()));
    }
    static void print(ToolResult r) { System.out.println("  ok=" + r.ok() + " => " + oneLine(r.ok() ? r.output() : r.error())); }
    static void hdr(String s) { System.out.println("\n===== " + s + " ====="); }
    static String oneLine(String s) {
        if (s == null) return "(null)";
        s = s.replaceAll("\\s+", " ").strip();
        return s.length() > 340 ? s.substring(0, 340) + " …" : s;
    }
    static String fmt(List<Step> p) {
        if (p == null) return "null (LLM planner)";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < p.size(); i++) { if (i > 0) sb.append(", "); sb.append(p.get(i).tool()); }
        return sb.append("]").toString();
    }
    static String b64(File f) throws Exception {
        BufferedImage img = ImageIO.read(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return java.util.Base64.getEncoder().encodeToString(out.toByteArray());
    }
    static void makeImage(File f) throws Exception {
        BufferedImage img = new BufferedImage(600, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0, 0, 600, 300);
        g.setColor(Color.RED); g.fillRect(40, 40, 200, 120);
        g.setColor(Color.BLUE); g.fillOval(400, 60, 140, 140);
        g.setColor(Color.BLACK); g.setFont(new Font("SansSerif", Font.BOLD, 40));
        g.drawString("VYOM TEST 42", 120, 250);
        g.dispose();
        ImageIO.write(img, "png", f);
    }
    static void makePdf(File f) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18);
                cs.newLineAtOffset(80, 700);
                cs.showText("INVOICE #7731 TOTAL $482.19");
                cs.endText();
            }
            doc.save(f);
        }
    }
    static void deltree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deltree(k);
        f.delete();
    }
}
