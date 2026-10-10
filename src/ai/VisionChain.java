import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VisionChain (B3) - multimodal CHAINING: see → reason → act / compare. Netra (the eyes) and Kara (the hands) each
 * worked alone; what was missing was the SEQUENCE. Reproduced on the unchanged router (docs/multimodal-audit.md §B3):
 *   • "read the error on my screen and fix it" → a ONE-SHOT screen.read on the fast path (no agentic loop), so the
 *     "fix it" half was silently DROPPED - Vyom described the error and stopped;
 *   • "compare /a.png and /b.png" → photo.show (DISPLAY, wrong), "what's different between /a.png and /b.png" → ONE
 *     image.look of a.png only (the second image dropped), "compare this photo to the website's" → the flaky planner.
 *
 * Two deterministic chains fix that, both pure + static (unit-tested by the B3 driver):
 *   1. SEE → ACT ({@link #seeAct}): a screen goal that also asks for an ACTION gets a SEED of [screen.read] (a
 *      see-focused question) and the agentic loop stays ON, with a loop goal that names the Kara route
 *      (desktop.see → desktop.act / desktop.commit). The act step is still chosen by the planner from what the
 *      screen actually showed - never hardcoded - and still runs through the SAME gates: desktop.act refuses an
 *      outward step, desktop.commit is DANGEROUS (the Gate confirms every time), payment is never performed, and
 *      Kara.perform's Phase-13 forward model wraps execution. Nothing about the boundary changes.
 *   2. LOOK → COMPARE ({@link #comparePlan}): a compare ask over ≥2 image sources (attachments, typed paths, image
 *      URLs, a web page) becomes image.look × N (independent looks run in parallel; a page is captured with
 *      web.shot first) THEN one compare `ask` over the real descriptions, in that order. No sources → the honest
 *      "attach/give me the image" ask (B1's contract), never a guess.
 *
 * Honest degradation ({@link #actGate}): if the screen read failed or came back blank/unreadable, the loop does NOT
 * proceed to act on a guess - the turn ends with an honest "I couldn't see your screen, so I haven't touched
 * anything". A compare whose look fails skips the dependent compare step (the engine's dependsOnFailed) and the
 * reply says plainly what couldn't be read. Reversible: VYOM_VISION_CHAIN=0 restores the pre-B3 routes.
 */
public final class VisionChain {

    private VisionChain() {}

    /** A chain's seed plan, plus the goal the agentic loop should pursue after it (null = no loop: run as-is). */
    public record Chain(String kind, List<Step> seed, String loopGoal) {}

    /** true unless VYOM_VISION_CHAIN is explicitly turned off (reversible flag, default ON). */
    static boolean on() {
        String v = Env.get("VYOM_VISION_CHAIN");
        return v == null || !(v.equalsIgnoreCase("0") || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("false"));
    }

    // ================================================================= 1) SEE → ACT

    // An ACTION the user wants DONE about what's on screen - only as an imperative clause (goal start, or after
    // "and / then / so / , / ? / ."), with optional politeness ("can you", "please"). So "read the error on my
    // screen and fix it" chains, but "how do I fix the error on my screen" (advice) and "what does the update dialog
    // on my screen say" (a noun) stay a one-shot read.
    private static final Pattern ACT_CLAUSE = Pattern.compile(
        "(?:^|\\band\\b|\\bthen\\b|\\bso\\b|&|[,.;:?!])\\s*"
      + "(?:(?:please|pls|now|then|and|also|just|kindly|can you|could you|would you|will you|help me|try to|go ahead and)\\s+)*"
      + "(fix|solve|resolve|repair|handle|dismiss|close|click|press|tap|hit|accept|allow|deny|cancel|retry|confirm"
      + "|approve|reject|select|choose|type|fill|enter|reply|respond|send|submit|delete|clear|quit|restart|reload"
      + "|refresh|install|update|enable|disable|open|save|undo|deal with|get rid of|take care of"
      + "|sort (?:it|this|that) out|do what it says|follow)\\b",
        Pattern.CASE_INSENSITIVE);

    /** true when a screen goal also asks Vyom to ACT on what it shows (pure; used by the router + the driver). */
    static boolean wantsSeeAct(String goalRaw) {
        if (goalRaw == null) return false;
        String g = goalRaw.strip().toLowerCase();
        if (g.isEmpty() || g.contains("attached file")) return false;
        return FastRouter.mentionsScreen(g) && ACT_CLAUSE.matcher(g).find();
    }

    /**
     * SEE → ACT chain for a goal like "read the error on my screen and fix it", or null when the goal isn't one.
     * Seed = [screen.read] with a see-focused question (read the thing to act on EXACTLY, name the app, list the
     * controls); loopGoal = the user's goal + the Kara route, so the agentic loop picks the act step from what was
     * actually seen. The seed holds no action - every action is proposed afterwards and passes the Gate as always.
     */
    public static Chain seeAct(String goalRaw) {
        if (!on() || !wantsSeeAct(goalRaw)) return null;
        String goal = goalRaw.strip();
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("question", SEE_Q + goal);
        List<Step> seed = new ArrayList<>();
        seed.add(new Step("screen.read", a));
        return new Chain("see-act", seed, loopGoal(goal));
    }

    // the see-step question; also how actGate recognises a B3 seed (so unrelated plans keep their exact behaviour).
    static final String SEE_Q = "Read EXACTLY what on the screen this request is about - quote any error or message "
        + "word-for-word, name the app and window it is in, and list the buttons or controls next to it (the next "
        + "step will act on it). Request: ";

    /** The goal the agentic loop pursues after the screen read: the user's words + how to act through Kara. */
    static String loopGoal(String goal) {
        return goal + "\n\n(Step 1 already read the screen — act on THAT reading only, never on a guess. To act in "
            + "a Mac app: desktop.see app=<the app named in step 1> to get its controls, then desktop.act for a "
            + "reversible click/type, or desktop.commit for anything outward or irreversible (send / delete / submit "
            + "/ confirm — it asks Yash first). If the error is in a file or code shown on screen, fix that file with "
            + "the file/code tools instead. Reply DONE once it is handled.)";
    }

    // The screen read came back without a real view (no grant / blank capture / every eye down). Deliberately
    // narrow: "I don't see any error on your screen" is a REAL read (the loop then decides there's nothing to fix).
    private static final Pattern UNREADABLE = Pattern.compile(
        "couldn'?t capture the screen|screen recording permission|couldn'?t read that image|every vision model"
      + "|vision faculty not wired|the eyes couldn'?t|returned no screenshot|couldn'?t read the screen capture"
      + "|\\b(?:completely|entirely|totally|uniformly|just|only)\\s+(?:a\\s+)?(?:blank|empty|black)\\b(?![\\w-])"
      + "|\\b(?:image|screenshot|screen|capture|frame)\\s+(?:is|appears to be|looks|seems to be|seems)\\s+"
      + "(?:completely\\s+|entirely\\s+|totally\\s+)?(?:blank|empty)\\b"
      + "|\\bblank\\s+(?:screen|image|screenshot|capture|frame)\\b|\\bnothing\\s+(?:is\\s+)?visible\\b"
      + "|\\bcan(?:'|no)t\\s+see\\s+anything\\b"
      + "|\\bi\\s+(?:can't|cannot|am unable to)\\s+(?:see|read|make out)\\s+(?:the\\s+|your\\s+|this\\s+)?(?:screen|image|screenshot)\\b",
        Pattern.CASE_INSENSITIVE);

    /** true when a screen.read result is NOT a real view of the screen (failed, blank, or every eye down). Pure. */
    static boolean unreadable(boolean ok, String text) {
        if (!ok) return true;
        if (text == null || text.isBlank()) return true;
        return UNREADABLE.matcher(text).find();
    }

    /**
     * The honesty gate between SEE and ACT, called by the agentic loop after the seed ran: when a B3 see→act seed's
     * screen read did not actually see the screen, return the honest reply to end the turn with (so no action is
     * proposed on a guess); otherwise null (carry on). Only a B3 seed is gated - any other plan is untouched. Pure
     * over the plan + the observable trace.
     */
    public static String actGate(List<Step> plan, List<RunContext.Executed> trace) {
        if (!on() || plan == null || plan.isEmpty() || trace == null) return null;
        Step first = plan.get(0);
        if (!"screen.read".equals(first.tool())) return null;
        Object q = first.args().get("question");
        if (q == null || !q.toString().startsWith(SEE_Q)) return null;   // not a B3 seed → unchanged behaviour
        for (RunContext.Executed e : trace) {
            if (!"screen.read".equals(e.tool())) continue;
            return unreadable(e.ok(), e.text()) ? honestStop(e.text()) : null;
        }
        return null;
    }

    /** "I couldn't see it, so I didn't touch anything" + the concrete reason (the grant, or what the eyes said). */
    static String honestStop(String why) {
        String w = why == null ? "" : why.replaceFirst("^\\([^)]*\\)\\s*", "").strip();
        String reason;
        if (w.toLowerCase().contains("screen recording"))
            reason = "macOS needs Screen Recording permission for Vyom (System Settings › Privacy & Security › "
                   + "Screen Recording), then ask me again.";
        else if (w.isEmpty())
            reason = "The screen capture came back empty.";
        else
            reason = "What I got back: " + (w.length() > 240 ? w.substring(0, 240).strip() + "…" : w);
        return "I couldn't actually make out your screen, so I haven't touched anything — I won't act on a guess. "
             + reason;
    }

    // ================================================================= 2) LOOK → COMPARE

    // compare intent. ("side by side" is left out: "show a and b side by side" is a DISPLAY ask.)
    private static final Pattern COMPARE_VERB = Pattern.compile(
        "\\b(compare|compared|comparing|comparison|contrast|vs\\.?|versus|differen(?:ce|ces|t)|differ|differs"
      + "|same as|the same|match|matches|spot the difference|similar|similarities|identical|look alike)\\b",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern WEB_URL = Pattern.compile("(?i)(https?://\\S+|www\\.\\S+)");
    // the web page the user means when there's no link: the page open in Vyom's browser.
    private static final Pattern WEBSITE_NOUN = Pattern.compile(
        "\\b(website'?s?|web ?site'?s?|site'?s|web ?page|webpage|the page|this page|that page|product page|listing"
      + "|the one online|online (?:one|photo|image|picture|version))\\b",
        Pattern.CASE_INSENSITIVE);

    // the user points at THEIR OWN image(s) ("this photo", "these two images") - the only zero-source case that gets
    // the honest "attach / give me the image" ask. A topic ask ("compare iPhone vs Pixel photo quality", "find similar
    // photos") names no image of theirs and is left to the normal routes.
    private static final Pattern OWN_IMAGE = Pattern.compile(
        "\\b(?:this|that|my|these|those|both|the two|these two|those two|my two)\\s+"
      + "(?:image|images|photo|photos|photograph|picture|pictures|pic|pics|screenshot|screenshots)\\b",
        Pattern.CASE_INSENSITIVE);

    /** One thing to look at: an image (local path / attachment / image URL) or a web page to capture first. */
    record Source(String ref, boolean page, String label) {}

    /** true for a compare ask (pure). */
    static boolean wantsCompare(String text) { return text != null && COMPARE_VERB.matcher(text).find(); }

    /**
     * LOOK → COMPARE plan, or null when this isn't a compare over images. {@code attached} = images the UI attached
     * (in order; may be empty). Returns:
     *   - [image.look × N (a page = web.shot then image.look ${shot}), ask(compare ${looks})] for ≥2 sources;
     *   - [image.look] with NO path (the honest "attach / give me the image") when the user names their own image
     *     ("this photo", "these two images") but none is attached or typed - never a guess;
     *   - null otherwise (a single image keeps B1's normal analysis route; non-image asks are untouched).
     */
    public static List<Step> comparePlan(String goalRaw, List<String> attached) {
        if (!on() || goalRaw == null) return null;
        String text = goalRaw.strip();
        if (!wantsCompare(text)) return null;
        List<Source> src = sources(text, attached == null ? List.of() : attached);
        long images = src.stream().filter(s -> !s.page()).count();
        if (images == 0 && OWN_IMAGE.matcher(text).find()) {
            List<Step> ask = new ArrayList<>(); ask.add(new Step("image.look", new LinkedHashMap<>())); return ask;
        }
        if (src.size() < 2) return null;

        String lookQ = "Describe this image precisely so it can be compared with another image: every object and its "
            + "colour, shape, size, position and count; ALL visible text word-for-word; logos/branding; condition, "
            + "damage or defects; and the overall layout. The comparison wanted: " + text;
        List<Step> plan = new ArrayList<>();
        List<Integer> looks = new ArrayList<>();
        for (Source s : src) {
            if (s.page()) {
                Map<String, Object> shot = new LinkedHashMap<>();
                if (!s.ref().isEmpty()) shot.put("url", s.ref());
                shot.put("show", "false");   // keep the capture out of the HUD: the answer is the comparison
                plan.add(new Step("web.shot", shot));
                plan.add(new Step("image.look", look("${" + plan.size() + "}", lookQ)));
            } else {
                plan.add(new Step("image.look", look(s.ref(), lookQ)));
            }
            looks.add(plan.size());
        }
        StringBuilder q = new StringBuilder("Compare these images for Yash using ONLY the descriptions below — each "
            + "was read by a vision model from the real image. His request: ").append(text).append("\n");
        for (int i = 0; i < src.size(); i++)
            q.append("\nImage ").append(i + 1).append(" (").append(src.get(i).label()).append("):\n${")
             .append(looks.get(i)).append("}\n");
        q.append("\nSay plainly what is the same and what is different (colour, shape, text, count, position, "
            + "condition…), leading with the differences that matter for his request. If a description says an image "
            + "couldn't be read, say so honestly — never invent a detail that neither description contains.");
        Map<String, Object> ask = new LinkedHashMap<>();
        ask.put("question", q.toString());
        plan.add(new Step("ask", ask));
        return plan;
    }

    private static Map<String, Object> look(String path, String q) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("path", path);
        a.put("question", q);
        return a;
    }

    /** Every image/page the compare is over, in the order the user gave them (attachments first), max 4. Pure. */
    static List<Source> sources(String text, List<String> attached) {
        List<Source> out = new ArrayList<>();
        for (int i = 0; i < attached.size(); i++)
            out.add(new Source(attached.get(i), false, attached.size() == 1 ? "your attached image"
                : "attached image " + (i + 1)));
        // positioned refs from the text: URLs (image or page) and local image paths outside any URL
        List<Object[]> found = new ArrayList<>();   // {start, Source}
        List<int[]> urlSpans = new ArrayList<>();
        Matcher u = WEB_URL.matcher(text);
        while (u.find()) {
            String url = u.group(1).replaceAll("[)\\]}>,.\"']+$", "");
            urlSpans.add(new int[]{u.start(), u.end()});
            String full = url.matches("(?i)^https?://.*") ? url : "https://" + url;
            boolean img = FastRouter.IMG_URL.matcher(full.replaceAll("[?#].*$", "")).matches();
            found.add(new Object[]{u.start(), new Source(full, !img, img ? shortRef(full) : "the website (" + host(full) + ")")});
        }
        Matcher p = FastRouter.IMAGE_PATH.matcher(text);
        while (p.find()) {
            boolean inUrl = false;
            for (int[] s : urlSpans) if (p.start(1) >= s[0] && p.start(1) < s[1]) inUrl = true;
            if (!inUrl) found.add(new Object[]{p.start(1), new Source(p.group(1), false, shortRef(p.group(1)))});
        }
        found.sort((x, y) -> Integer.compare((Integer) x[0], (Integer) y[0]));
        boolean anyPage = false;
        for (Object[] f : found) {
            Source s = (Source) f[1];
            if (out.stream().noneMatch(o -> o.ref().equals(s.ref()))) out.add(s);
            anyPage |= s.page();
        }
        // "the website's" with no link: the page open in Vyom's browser (web.shot with no url captures it)
        if (!anyPage && WEBSITE_NOUN.matcher(text).find())
            out.add(new Source("", true, "the website (the page open in my browser)"));
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    private static String shortRef(String r) {
        String t = r.replaceAll("[?#].*$", "");
        int k = t.lastIndexOf('/');
        return k >= 0 && k < t.length() - 1 ? t.substring(k + 1) : t;
    }

    private static String host(String url) {
        try { String h = java.net.URI.create(url).getHost(); return h == null ? url : h; }
        catch (Exception e) { return url; }
    }
}
