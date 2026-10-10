import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import javax.imageio.ImageIO;

/**
 * B2 — TOP-TIER VISION + RELIABILITY (docs/multimodal-audit.md GAP 2: vision rested entirely on Gemini). Verify-first
 * contract, on a STUBBED pool (no keys, no network — the executor is a VisionTool whose callModel is scripted):
 *   1. gemini is PREFERRED: when it answers, it wins and no fallback is even called (no quality drop);
 *   2. gemini down / junk → a KEYED cloud fallback wins (status DEGRADED, tag = the fallback);
 *   3. a free-bench model never beats a keyed real answer, and junk never wins;
 *   4. every eye fails → null (the tool's honest "couldn't read that image"), never a fabricated description;
 *   5. offline / LOCAL-pinned → ONLY the local VLM is called; online, the local VLM is NOT used by default;
 *   6. a stalled gemini is hedged: the keyed tier joins after the hedge and its real answer wins;
 *   7. health: a fallback that failed twice in a row is benched (skipped) next time;
 *   8. the image is fitted under NVIDIA's inline cap.
 * Anonymous classes only (TestRunner would invoke a no-arg lambda's synthetic static).
 */
public class VisionB2Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String REAL = "A red rectangle at the top left, a blue circle at the lower right, and the text VYOM TEST 42.";

    /** a scripted executor: per model -> {delayMs, answer}; records every model it was asked to call. */
    static final class Stub extends VisionTool {
        final Map<String, Object[]> script = new ConcurrentHashMap<>();
        final Set<String> called = ConcurrentHashMap.newKeySet();
        Stub() { super(null); }
        Stub on(String model, long delay, String answer) { script.put(model, new Object[]{ delay, answer }); return this; }
        @Override String callModel(String model, String b64, String dataUri, String question) {
            called.add(model);
            Object[] s = script.get(model);
            if (s == null) return "";
            try { Thread.sleep((Long) s[0]); } catch (InterruptedException e) { return ""; }
            return (String) s[1];
        }
    }

    private static Netra netra(Stub stub, boolean cloudPrimary, boolean localReady) {
        Netra n = new Netra(stub, null);
        final boolean cp = cloudPrimary, lr = localReady;
        n.setCloudPrimary(new BooleanSupplier() { public boolean getAsBoolean() { return cp; } });
        n.setLocalReady(new BooleanSupplier() { public boolean getAsBoolean() { return lr; } });
        n.setAvailableForTest(new Predicate<String>() { public boolean test(String t) { return true; } });
        n.setHedgeForTest(2_000);
        return n;
    }

    private static final String PIX = "pixtral", NV = "nv-llama-3.2-11b-vision", CFM = "cf-mistral-vl",
                                CFS = "cf-llama4-scout", FREE = "dots-studio/dots-3-note-preview:free";

    static void geminiPreferred() {
        Stub s = new Stub().on("gemini", 60, REAL).on(PIX, 5, "Pixtral: " + REAL).on(FREE, 1, "Free: " + REAL);
        Netra n = netra(s, true, true);
        Netra.Result r = n.see("b64", "data:", "q");
        check("B2: gemini preferred — it wins when it answers", r != null && "gemini".equals(r.tag()) && r.answer().equals(REAL));
        check("B2: gemini preferred — no fallback is even called while gemini is healthy",
              s.called.equals(Set.of("gemini")));
        check("B2: gemini win -> status OK", n.status() == Netra.Status.OK && "gemini".equals(n.activeModel()));
    }

    static void geminiDownKeyedWins() {
        Stub s = new Stub().on("gemini", 5, "").on(PIX, 40, "Pixtral sees: " + REAL).on(NV, 80, "NV sees: " + REAL);
        Netra n = netra(s, true, true);
        long t0 = System.currentTimeMillis();
        Netra.Result r = n.see("b64", "data:", "q");
        long ms = System.currentTimeMillis() - t0;
        check("B2: gemini down -> a keyed fallback wins", r != null && PIX.equals(r.tag()) && r.answer().startsWith("Pixtral sees"));
        check("B2: gemini down -> the keyed tier fires at once (no hedge wait)", ms < 1_500);
        check("B2: serving on a fallback -> status DEGRADED", n.status() == Netra.Status.DEGRADED && PIX.equals(n.activeModel()));
        check("B2: local VLM not called online while a cloud eye answered", !s.called.contains(Netra.LOCAL));
    }

    static void geminiJunkKeyedWins() {
        Stub s = new Stub().on("gemini", 5, "User Safety: safe").on(CFM, 30, "CF sees: " + REAL);
        Netra.Result r = netra(s, true, true).see("b64", "data:", "q");
        check("B2: gemini junk is rejected -> keyed fallback's real answer wins", r != null && CFM.equals(r.tag()));
    }

    static void freeNeverBeatsKeyed() {
        // gemini fails; the free bench would answer in 1 ms, the keyed model takes 150 ms: keyed must still win
        Stub s = new Stub().on("gemini", 1, "").on(NV, 150, "NV sees: " + REAL).on(FREE, 1, "Free sees: " + REAL);
        Netra.Result r = netra(s, true, true).see("b64", "data:", "q");
        check("B2: a free-bench model never beats a keyed real answer", r != null && NV.equals(r.tag()));
        check("B2: the free bench was not even fired while the keyed tier answered", !s.called.contains(FREE));
        // keyed all fail -> the free bench is the last cloud resort, and its JUNK still never wins
        Stub j = new Stub().on(FREE, 1, "I'm sorry, I can't help with that image.");
        Netra.Result rj = netra(j, true, true).see("b64", "data:", "q");
        check("B2: all real eyes fail + free junk -> null (honest), not the junk", rj == null);
    }

    static void allFailHonest() {
        Stub s = new Stub();   // every model returns "" (down / no key / error)
        Netra n = netra(s, true, true);
        Netra.Result r = n.see("b64", "data:", "q");
        check("B2: every eye fails -> null (the tool then says it couldn't read it, never fabricates)", r == null);
        check("B2: all-fail -> status FAILED", n.status() == Netra.Status.FAILED && "netra no vision".equals(n.summary()));
        check("B2: all-fail walked every cloud tier (gemini, keyed, free)",
              s.called.containsAll(List.of("gemini", PIX, NV, CFM, CFS, FREE)));
        check("B2: online, the local VLM is NOT a fallback by default (online = cloud)", !s.called.contains(Netra.LOCAL));
    }

    static void offlineUsesLocal() {
        Stub s = new Stub().on(Netra.LOCAL, 20, "Local sees: " + REAL).on("gemini", 1, REAL);
        Netra n = netra(s, false, true);
        Netra.Result r = n.see("b64", "data:", "q");
        check("B2: offline / LOCAL-pinned -> the local VLM answers", r != null && r.tag().startsWith("local:") && r.answer().startsWith("Local sees"));
        check("B2: offline -> ZERO cloud calls (only the local VLM)", s.called.equals(Set.of(Netra.LOCAL)));
        check("B2: offline local win is the primary -> status OK", n.status() == Netra.Status.OK);

        Stub s2 = new Stub().on("gemini", 1, REAL);
        Netra.Result r2 = netra(s2, false, false).see("b64", "data:", "q");
        check("B2: offline + local VLM not pulled -> null (honest), still no cloud call", r2 == null && s2.called.isEmpty());

        Stub s3 = new Stub().on(Netra.LOCAL, 1, "Local sees: " + REAL);
        Netra n3 = netra(s3, true, true);
        n3.setAvailableForTest(new Predicate<String>() { public boolean test(String t) { return false; } });
        Netra.Result r3 = n3.see("b64", "data:", "q");
        check("B2: online but NO cloud eye is keyed -> the local VLM still serves", r3 != null && r3.tag().startsWith("local:"));
    }

    static void stalledGeminiHedged() {
        Stub s = new Stub().on("gemini", 5_000, REAL).on(PIX, 20, "Pixtral sees: " + REAL);
        Netra n = netra(s, true, true);
        n.setHedgeForTest(150);
        long t0 = System.currentTimeMillis();
        Netra.Result r = n.see("b64", "data:", "q");
        long ms = System.currentTimeMillis() - t0;
        check("B2: a stalled gemini is hedged — the keyed tier's real answer wins", r != null && PIX.equals(r.tag()));
        check("B2: hedge bounds the wait (~hedge + fallback, not gemini's stall)", ms < 2_000);
    }

    static void failingFallbackBenched() {
        Stub s = new Stub().on("gemini", 1, "").on(CFM, 30, "CF sees: " + REAL);   // pixtral always fails
        Netra n = netra(s, true, true);
        n.see("b64", "data:", "q");
        n.see("b64", "data:", "q");
        s.called.clear();
        Netra.Result r = n.see("b64", "data:", "q");
        check("B2: a fallback that failed twice in a row is benched (not called)", !s.called.contains(PIX));
        check("B2: ...and the race still answers from a healthy fallback", r != null && CFM.equals(r.tag()));
        check("B2: detail view reports the benched eye as down", !n.modelUsable(PIX) && n.modelUsable(CFM));
        check("B2: pool lists gemini first, the keyed fallbacks, and the local eye",
              n.pool().get(0).equals("gemini") && n.pool().containsAll(List.of(PIX, NV, CFM, CFS, Netra.LOCAL)));
    }

    static void imageFitsNvidiaCap() {
        try {
            BufferedImage img = new BufferedImage(3000, 2000, BufferedImage.TYPE_INT_RGB);
            Random rnd = new Random(7);
            Graphics2D g = img.createGraphics();
            for (int i = 0; i < 4000; i++) { g.setColor(new Color(rnd.nextInt(0xFFFFFF))); g.fillRect(rnd.nextInt(3000), rnd.nextInt(2000), 40, 40); }
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "jpg", out);
            String b64 = Base64.getEncoder().encodeToString(out.toByteArray());
            String fit = VisionTool.fit(b64, 1568, 175_000);
            BufferedImage back = fit == null ? null : ImageIO.read(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(fit)));
            check("B2: a big image is fitted under NVIDIA's inline cap (<=175k b64, <=1568 px)",
                  b64.length() > 175_000 && fit != null && fit.length() <= 175_000 && back != null
                  && Math.max(back.getWidth(), back.getHeight()) <= 1568);
            String small = Base64.getEncoder().encodeToString(smallJpg(200));
            check("B2: an image that already fits is sent unchanged", small.equals(VisionTool.fit(small, 1568, 175_000)));
        } catch (Exception e) { check("B2: image fit (exception " + e + ")", false); }
    }

    private static byte[] smallJpg(int w) throws Exception {
        BufferedImage img = new BufferedImage(w, 100, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    static void geminiQuotaRotation() {
        String body = "{\"error\":{\"code\":429,\"details\":[{\"@type\":\"type.googleapis.com/google.rpc.RetryInfo\",\"retryDelay\": \"42853s\"}]}}";
        check("B2: gemini 429 retryDelay is honoured but capped at 1h", VisionTool.geminiRetryMs(body) == 3_600_000L);
        check("B2: gemini 429 short retryDelay is honoured", VisionTool.geminiRetryMs("{\"retryDelay\":\"12.5s\"}") == 12_500L);
        check("B2: gemini 429 without a retryDelay rests 60s", VisionTool.geminiRetryMs("{}") == 60_000L);
        check("B2: the Gemini eye walks 3.6-flash first, then the other per-model quotas",
              Env.get("VYOM_VISION_GEMINI_MODELS") != null
              || VisionTool.geminiModels().equals(List.of("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite")));
    }

    static void keyedRegistry() {
        check("B2: keyed fallbacks resolve to OpenAI-shaped CloudModels",
              Netra.keyed(PIX) != null && Netra.keyed(PIX).openAiShaped()
              && Netra.keyed(NV) != null && Netra.keyed(NV).host().contains("nvidia")
              && Netra.keyed(CFM) != null && Netra.keyed(CFM).host().contains("cloudflare")
              && Netra.keyed("gemini") == null);
        check("B2: default local VLM is qwen3-vl:4b (override VYOM_VISION_LOCAL_MODEL)",
              Env.get("VYOM_VISION_LOCAL_MODEL") != null || "qwen3-vl:4b".equals(Netra.localModel()));
    }
}
