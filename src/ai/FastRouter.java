import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * FastRouter - the ultra-fast, deterministic front of Vyom's request pipeline.
 *
 * It runs BEFORE the LLM planner and answers three cheap questions with rules only
 * (no LLM, no network, microseconds):
 *   1. fastPlan(goal)   : is this an OBVIOUS request that becomes tool steps directly?
 *                         -> return steps and skip the whole planning LLM round-trip.
 *   2. complexity(goal) : how hard is this, so the SMALLEST CAPABLE model wins.
 *   3. isContextual(goal): does it actually reference the recent dialogue? (context budget)
 *
 * It also owns the model capability registry - including the HARD rule that the 14B
 * model is OFFLINE-ONLY (never a cloud/online candidate) - and lightweight per-model
 * latency stats used for observability and tie-breaks.
 *
 * Everything here is O(length) string matching, and every method is static and
 * stateless (except the stats map), so a routing decision costs nothing.
 */
public final class FastRouter {

    private FastRouter() {}

    // ======================================================================
    // 1) FAST PATH - obvious requests become steps directly (no planner LLM)
    // ======================================================================

    /** Canonical macOS names for the apps people actually ask for by nickname. */
    private static final Map<String, String> APPS = new LinkedHashMap<>();
    static {
        String[][] a = {
            {"chrome","Google Chrome"}, {"google chrome","Google Chrome"},
            {"vs code","Visual Studio Code"}, {"vscode","Visual Studio Code"},
            {"code","Visual Studio Code"}, {"visual studio code","Visual Studio Code"},
            {"safari","Safari"}, {"firefox","Firefox"}, {"brave","Brave Browser"},
            {"spotify","Spotify"}, {"music","Music"}, {"apple music","Music"},
            {"terminal","Terminal"}, {"iterm","iTerm"}, {"iterm2","iTerm"},
            {"finder","Finder"}, {"notes","Notes"}, {"calculator","Calculator"},
            {"messages","Messages"}, {"mail","Mail"}, {"calendar","Calendar"},
            {"photos","Photos"}, {"preview","Preview"}, {"slack","Slack"},
            {"discord","Discord"}, {"whatsapp","WhatsApp"}, {"telegram","Telegram"},
            {"zoom","zoom.us"}, {"notion","Notion"}, {"obsidian","Obsidian"},
            {"word","Microsoft Word"}, {"microsoft word","Microsoft Word"},
            {"excel","Microsoft Excel"}, {"powerpoint","Microsoft PowerPoint"},
            {"xcode","Xcode"}, {"intellij","IntelliJ IDEA"}, {"system settings","System Settings"},
            {"settings","System Settings"}, {"activity monitor","Activity Monitor"},
        };
        for (String[] p : a) APPS.put(p[0], p[1]);
    }

    /**
     * Try to turn an obvious request into steps with rules only. Returns null when
     * the request is NOT obvious, so the caller falls through to the LLM planner
     * (never a wrong guess - ambiguous always falls through).
     */
    public static List<Step> fastPlan(String goalRaw) {
        if (goalRaw == null) return null;
        String g = goalRaw.strip().toLowerCase();
        if (g.isEmpty()) return null;

        // ---- IMAGE ANALYSIS (B1): a typed image PATH or URL the user wants READ/UNDERSTOOD (not merely
        //      displayed) routes deterministically to image.look. Disambiguated by the VERB: analysis verbs
        //      ("look at / what does / read / analyse / describe / what's in") win here; pure display verbs
        //      ("show / open / view / preview") fall through to the photo.show block below. An analysis ask
        //      that NAMES an image but carries none (no attach, no path, no URL) still reaches image.look,
        //      which returns an honest "give me a path/URL or attach one" — never a fabricated answer. Runs
        //      first so it beats both webUrlPlan (which would show/defer an image URL) and the photo.show
        //      image-extension rule (which would DISPLAY an analysis path). Reversible: VYOM_VISION_INPUT. ----
        // ---- LOOK → COMPARE (B3): a compare ask over ≥2 images/pages ("what's different between /a.png and
        //      /b.png", "compare /a.png with https://shop.com/item") → image.look × N THEN one compare ask, in order.
        //      Runs before B1's single-image route, which would look at the FIRST image only and drop the rest (and
        //      before photo.show, which would DISPLAY "compare /a.png and /b.png"). Attachments: VyomEngine. ----
        if (!goalRaw.contains("Attached file")) {
            List<Step> cmp = VisionChain.comparePlan(goalRaw, List.of());
            if (cmp != null) return cmp;
        }
        List<Step> vis = imageAnalysisPlan(g, goalRaw);
        if (vis != null) return vis;

        // ---- "web <url>" / "golden eye" / "gods eye" / "world view" -> Chromium (web.open) ----
        if (g.startsWith("web ") || g.startsWith("open web ") || g.startsWith("open in chromium")
                || isGoldenEye(g)) {
            String u;
            if (isGoldenEye(g)) {
                u = GoldenEye.URL;   // cockpit shell (golden_gods_eye) — not a web search for the Bond film
            } else {
                java.util.List<String> urls = extractUrls(goalRaw);   // "web a.com b.com c.com" -> open all of them
                if (!urls.isEmpty()) u = String.join(" ", urls);
                else u = goalRaw.strip().replaceFirst("(?i)^(open web|open in chromium|web)\\s+", "").strip();
            }
            if (u != null && !u.isEmpty()) return one("web.open", "url", u);
        }

        // ---- "read/fetch/scrape <url>" -> web.fetch (reads ANY web resource: a page, a PDF/Word/Excel doc, a
        //      raw JSON/CSV/text/code file, or an honest note for an image); "show <image-url>" -> photo.show
        //      (downloads + previews it). Runs BEFORE the media/file blocks below, which deliberately skip http
        //      URLs, so a URL request is handled here rather than mis-routed or left to the flaky planner. ----
        List<Step> wr = webUrlPlan(g, goalRaw);
        if (wr != null) return wr;

        // ---- outbound messaging ("send X to Y on whatsapp", "text …", "imessage …") is no longer routed to a
        //      dedicated send tool: those were removed in favour of the cua desktop-automation subsystem (drive the
        //      real app). Such goals now fall through to normal planning, which can use cua. ----

        // ---- "lab portal <ssid>" -> run the SAFE captive-portal lab on Kali in a live console ----
        if (g.startsWith("lab portal") || g.startsWith("portal ") || g.startsWith("captive portal")) {
            String rest = goalRaw.strip().replaceFirst("(?i)^(lab portal|captive portal|portal)\\s*", "").strip();
            String ssid = rest.isEmpty() ? "VYOM-LAB" : rest;
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("command", AppDirs.scripts() + "/lab-portal.sh '" + ssid + "'");
            a.put("title", "captive-portal lab " + ssid);
            List<Step> s = new ArrayList<>(); s.add(new Step("console.run", a)); return s;
        }

        // ---- "crack <name> [method]" -> run the wifi crack in a live in-Vyom console (console.run) ----
        if (g.startsWith("crack ")) {
            String[] parts = goalRaw.strip().substring(6).strip().split("\\s+");
            if (parts.length >= 1 && !parts[0].isEmpty()) {
                String name = parts[0];
                // default (no method given) -> "smart": fast multi-method pipeline, no slow brute, stop on hit.
                String method = parts.length >= 2 ? parts[1].toLowerCase() : "smart";
                Map<String, Object> a = new LinkedHashMap<>();
                if (method.matches("evil2?|eviltwin|twin|portal|lab")) {
                    // "crack <ssid> evil2" -> the SAFE captive-portal lab (no password capture, no deauth)
                    a.put("command", AppDirs.scripts() + "/lab-portal.sh '" + name + "'");
                    a.put("title", "captive-portal lab " + name);
                } else {
                    if (!method.matches("wordlist|rules|hybrid|combinator|combo|masks|mask|prince|hcmask|john|brute|smart|nobrute|bench|benchmark|both|all")) method = "smart";
                    a.put("command", AppDirs.scripts() + "/vyom-crack.sh '" + name + "' " + method);
                    a.put("title", "wifi crack " + name);
                }
                List<Step> s = new ArrayList<>(); s.add(new Step("console.run", a)); return s;
            }
        }

        // ---- "check this link <url>" / "is this link safe <url>" -> link.check (visual safety report) ----
        boolean linkVerb = g.contains("checklink") || g.contains("check this link") || g.contains("check link")
                || g.contains("is this link safe") || g.contains("is this link") || g.contains("link safe")
                || g.contains("scan link") || g.contains("scan this link") || g.contains("safe to open")
                || g.contains("is this safe") || g.contains("phishing") || g.contains("malicious link");
        if (linkVerb) {
            String url = extractUrl(goalRaw);
            if (url != null) return one("link.check", "url", url);
        }

        // requests that reference the phone or a URL are handled by the planner (phone backend / web)
        boolean phoneOrUrl = g.contains("phone") || g.contains(" on my ") || g.contains("http")
                || g.contains("www.") || g.contains(".com") || g.contains(".org") || g.contains(".net");

        // ---- open / launch an app -> app.open (only apps we can resolve confidently) ----
        if (!phoneOrUrl) {
            String target = after(g, "open ", "launch ", "start ");
            if (target != null) {
                String app = resolveApp(target);
                if (app != null) return one("app.open", "name", app);
            }
            // ---- close / quit an app -> app.close ----
            String closeT = after(g, "close ", "quit ", "kill ");
            if (closeT != null) {
                String app = resolveApp(closeT);
                if (app != null) return one("app.close", "name", app);
            }
        }

        // ---- create a folder / directory -> fs.mkdir. Only a single clear target takes the reflex path;
        // multi-part requests stay with the planner so it can sequence them safely. ----
        String folder = after(g, "create folder ", "make folder ", "new folder ", "create directory ", "make directory ", "mkdir ");
        if (folder != null) return one("fs.mkdir", "path", folder);

        // ---- show / open a PHOTO -> photo.show. Intent is read from CONTEXT, not a required command word: an
        //      image extension, OR a photo word ("photo/image/picture/pic/screenshot/…") naming a specific one -
        //      even without a "show" verb ("the beach photo", "my selfie"). Showing is read-only and reversible,
        //      so we lean towards displaying. We only STAND DOWN when the goal has a competing intent (make/edit/
        //      delete/send/analyse a photo), which belongs to another tool. Before screen.read so "screenshot"
        //      (contains "screen") isn't hijacked. ----
        if (!g.contains("http") && !g.contains("www.")) {
            boolean hasImgExt = g.matches(".*\\.(?:jpg|jpeg|png|gif|webp)\\b.*");
            boolean photoWord = g.contains("photo") || g.contains("image") || g.contains("picture")
                    || g.matches(".*\\bpic\\b.*") || g.contains("screenshot") || g.contains("selfie")
                    || g.contains("wallpaper");
            // "show/get/download me images of <subject>" -> SHOW one from the web. Acquisition verbs don't veto
            // it (photo.show downloads + displays); only a real other-op (generate/edit/delete/send/analyse) or a
            // personal "my/your" reference (that's a LOCAL file) does. This is the fix for Vyom refusing with
            // "I can't download files, here are some links" instead of actually showing the picture.
            // route to a web SHOW when: no real other-op (delete/send/edit/analyse), and it isn't a make-an-image
            // request (unless the user explicitly wants a REAL one), and it isn't about his own files ("my/your").
            boolean genVeto = GEN_OP.matcher(g).find() && !REAL_PHOTO.matcher(g).find();
            if (photoWord && !OTHER_MEDIA_OP.matcher(g).find() && !genVeto && !POSSESSIVE.matcher(g).find()) {
                java.util.regex.Matcher sub = PHOTO_SUBJECT.matcher(goalRaw.strip());
                if (sub.find()) {
                    String subj = sub.group(1).strip().replaceFirst("(?i)^(the|a|an|some)\\s+", "").strip();
                    if (subj.length() >= 2) return one("photo.show", "query", subj);
                }
            }
            if ((hasImgExt || (photoWord && SHOW_VERB.matcher(g).find())) && !hasCompetingMediaIntent(g)) {
                String query = photoQuery(goalRaw.strip());
                if (!query.isEmpty()) return one("photo.show", "query", query);
            }
        }

        // ---- YouTube -> youtube.play. Runs BEFORE local video.show so "recent video of <channel>" and
        //      pasted youtube URLs go here, not to local video. Triggers on: a youtube.com/youtu.be URL,
        //      the word "youtube", OR "recent/latest/newest video of <...>". The whole goal is passed so the
        //      tool can pick its mode (direct URL / channel / search). ----
        if (g.contains("youtube.com") || g.contains("youtu.be") || g.contains("youtube")
                || g.matches(".*\\b(?:recent|latest|newest)\\s+videos?\\s+of\\s+.+")
                || isChannelFreshness(g, goalRaw)) {   // "<name> latest/recent/newest video" (no "of")
            return one("youtube.play", "query", goalRaw.strip());
        }

        // ---- play / show a VIDEO -> video.show. Triggers ONLY on a real video request: a video
        //      extension (incl. unsupported ones, so the tool can explain), OR a video word
        //      ("video/movie/clip/film/footage") + a view verb. Photos were handled just above (so
        //      they never reach here); YouTube and web URLs are excluded (that's stage 3). ----
        if (!g.contains("http") && !g.contains("www.") && !g.contains("youtube") && !g.contains("youtu.be")) {
            boolean hasVidExt = g.matches(".*\\.(?:mp4|mov|m4v|mkv|avi|webm|wmv|flv|hevc|mpg|mpeg)\\b.*");
            boolean videoWord = g.contains("video") || g.contains("movie") || g.contains("clip")
                    || g.contains("film") || g.contains("footage");
            if ((hasVidExt || (videoWord && PLAY_VERB.matcher(g).find())) && !hasCompetingMediaIntent(g)) {
                String query = videoQuery(goalRaw.strip());
                if (!query.isEmpty()) return one("video.show", "query", query);
            }
        }

        // ---- "play arjit singh" / "gaana bajao" / "sunao <song>" -> youtube.play (music lives on YouTube).
        //      A bare play-a-song request has no "youtube" word, no video extension and no "video" noun, so it
        //      missed every route above and fell through to the cloud planner, which often mis-routed it to
        //      web.open(youtube.com) — the SITE opened, nothing played. Catch it here, deterministically. Local
        //      files (media exts) and URLs are excluded above; the whole goal goes to the tool so it can search
        //      YouTube and show a picker (or play a direct id). ----
        if (!g.contains("http") && !g.contains("www.") && !g.contains(".com") && !g.contains(".be")
                && !g.matches(".*\\.(?:mp4|mov|m4v|mkv|avi|webm|wmv|flv|hevc|mpg|mpeg|jpg|jpeg|png|gif|webp)\\b.*")
                && !g.contains("video") && !g.contains("movie") && !g.contains("clip") && !g.contains("film")) {
            boolean musicWord = g.contains("song") || g.contains("gaana") || g.contains("gaane")
                    || g.contains("gana") || g.contains("gane") || g.contains("music") || g.contains("track");
            boolean playVerb  = g.startsWith("play ") || g.contains("bajao") || g.contains("baja de")
                    || g.contains(" baja ") || g.startsWith("baja ") || g.contains("sunao")
                    || g.contains("suna do") || g.startsWith("suna ");
            if (musicWord || playVerb) return one("youtube.play", "query", goalRaw.strip());
        }

        // ---- "read/open/cat <file.ext> [and tell me / summarise …]" -> fs (deterministic, never the flaky
        //      planner). A bare filename is FOUND first (fs.find) then read; a path is read directly. If they
        //      also asked a question about it, a synthesis ask is chained. This is the fix for Vyom bare-asking
        //      a file task and then falsely claiming it "can't access files". Media exts are handled above. ----
        if (!g.contains("http") && !g.contains("www.")) {
            List<Step> fr = fileReadPlan(g, goalRaw);
            if (fr != null) return fr;
        }

        // ---- time / date -> clock.now (never the LLM). Excludes "timer". ----
        if (!g.contains("timer") && (mentionsTime(g) || mentionsDate(g)))
            return one("clock.now");

        // ---- read the screen -> screen.read. BEFORE greeting detection, so "hey what's on my
        // screen" isn't mistaken for a greeting and sent to ask. ----
        if (mentionsScreen(g))
            return one("screen.read", "question", goalRaw.strip());

        // ---- simple greetings / social / general-concept questions -> answer directly ----
        // (skips the planning round-trip; AskTool + Personality still handle tone/routing)
        if (isDirectAsk(g))
            return one("ask", "question", goalRaw.strip());

        // ---- a question ABOUT this conversation, or a plain advice ask -> answer directly, VERBATIM ----
        // These are answerable from the chat context (which the mind now carries into every seat), and are
        // NEVER a tool task. Critically, routing them here keeps the user's ACTUAL words: the LLM planner was
        // rewriting "what language did I say?" into "confirm that to him" (an echo) and "which should I build
        // first?" into a filesystem crawl. Verbatim + context is the correct, faithful answer path.
        if (isChatFollowup(g) || isMemoryStatement(g))
            return one("ask", "question", goalRaw.strip());

        return null;   // not obvious -> let the real planner handle it
    }

    /* the app name after an "open/launch " prefix, or null if the goal isn't that shape. */
    /** Pull the first URL / domain out of a goal (for link.check). Returns null if none found. */
    private static String extractUrl(String s) {
        java.util.List<String> all = extractUrls(s);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Every url/host-like token in the string (so "web a.com b.com" opens both), trailing punctuation trimmed. */
    static java.util.List<String> extractUrls(String s) {   // package-private: VisionChain (B3)
        java.util.List<String> out = new java.util.ArrayList<>();
        if (s == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(https?://\\S+|www\\.\\S+|[A-Za-z0-9][A-Za-z0-9-]*(?:\\.[A-Za-z0-9-]+)+(?:/\\S*)?)").matcher(s);
        while (m.find()) {
            String t = m.group(1);
            if (t.contains(".")) out.add(t.replaceAll("[)\\]}>,.\"']+$", ""));   // trim trailing punctuation
        }
        return out;
    }

    private static String after(String g, String... prefixes) {
        for (String p : prefixes) {
            if (g.startsWith(p)) {
                String rest = g.substring(p.length()).strip();
                rest = rest.replaceFirst("^(the\\s+|my\\s+|app\\s+)", "").strip();
                rest = rest.replaceFirst("\\s+(app|application)$", "").strip();
                // reject multi-clause goals ("open notes and read it") - planner territory
                if (rest.isEmpty() || rest.contains(" and ") || rest.contains(" then ")
                        || rest.contains(",")) return null;
                return rest;
            }
        }
        return null;
    }

    private static String resolveApp(String target) { return APPS.get(target.strip()); }

    private static boolean mentionsTime(String g) {
        return g.contains("what time") || g.contains("what's the time") || g.contains("whats the time")
            || g.contains("current time") || g.contains("time right now") || g.contains("time now")
            || g.equals("time") || g.contains("tell me the time") || g.contains("the time is");
    }
    /** true if the request is about reading the live screen (not the phone). */
    static boolean mentionsScreen(String g) {   // package-private: VisionChain (B3) reuses the screen gate
        if (g.contains("phone")) return false;
        return g.contains("my screen") || g.contains("on screen") || g.contains("on the screen")
            || g.contains("the screen") || g.contains("read the screen") || g.contains("see the screen")
            || g.contains("see my screen") || g.contains("this screen") || g.contains("screen right now");
    }
    private static boolean mentionsDate(String g) {
        return g.contains("what's the date") || g.contains("whats the date") || g.contains("what date")
            || g.contains("today's date") || g.contains("todays date") || g.contains("what day is it")
            || g.contains("what's today") || g.contains("whats today") || g.equals("date");
    }

    /** signals that a question needs current/specific data and must NOT be answered from memory. */
    private static final String[] LOOKUP_SIGNALS = {
        "latest", "news", "current", "today", "tonight", "right now", "weather", "price",
        "score", "stock", "release", "version", "population", "how many", "how much",
        "who won", "when did", "when was", "what year", "list all", "list of", "members of",
        "distance", "tallest", "largest", "richest", "nearest", "schedule", "timings"
    };
    private static final String[] GREET = {
        "hi", "hey", "hello", "yo", "sup", "hiya", "howdy", "namaste",
        "good morning", "good evening", "good afternoon", "good night", "goodnight", "gnight", "nite", "gn",
        "thanks", "thank you", "thx", "how are you", "who are you", "what are you",
        "your name", "how's it going", "hows it going", "what's up", "whats up", "what's going on", "whats going on", "whats goingon", "doing"
    };
    /**
     * Greeting STEMS for loose matching. The exact-match {@link #GREET} list missed the way people (and STT)
     * actually type an opener - "hii", "heyy", "helloo", "yooo", "heya" - so a plain greeting fell through to
     * the enrichment path and got world-state ("battery 12%") hard-injected into it. That is half of why the
     * battery line survived. Research: P4 default-closed gating / BRAIN-ROADMAP §B.2 rule 3 "a greeting is a reflex - it
     * skips the whole enrichment stack." See {@link #isGreeting}.
     */
    private static final String[] GREET_STEMS = {
        "hi", "hey", "hello", "yo", "sup", "hiya", "heya", "howdy", "namaste", "hola", "yoyo", "oye"
    };

    private static final String[] CONCEPT_STARTS = {
        "explain ", "what is ", "what are ", "what's a ", "whats a ", "define ",
        "how does ", "how do ", "why is ", "why do ", "tell me about ", "difference between"
    };

    /** phrases that make a question be ABOUT this conversation - answerable purely from the chat context. */
    private static final String[] CHAT_REF = {
        "what did i say", "what did i tell you", "did i tell you", "did i say", "what did we",
        "what were we", "what was the first thing", "what was the very first", "first thing i told",
        "you said earlier", "you told me", "i told you", "we talked about", "we discussed",
        "remind me what", "what's my name", "whats my name", "what is my name", "who am i",
        "what have we", "summarize what we", "summarise what we", "what were we talking", "recall what",
        "what did i just", "as i mentioned", "like i said", "what did i ask"
    };
    /** plain advice/opinion asks - the mind should reason from context, never spin up tools. */
    private static final String[] ADVICE_REF = {
        "which should i", "which one should i", "what should i", "should i ", "what do you think",
        "what would you", "which would you", "in your opinion", "what do you recommend", "would you recommend"
    };
    /** "remember this about me" statements - a memory intent (maybeLearn stores it), NEVER a file-write task.
     *  The `remember <x>` built-in only catches messages that START with it; natural "… remember that" slipped
     *  to the planner, which picked fs.write. Routing these to a verbatim ask fixes that. */
    private static final String[] MEM_REF = {
        "remember that", "remember this", "remember:", "please remember", "note that", "make a note",
        "keep in mind", "don't forget", "dont forget", "for future reference", "note this", "jot this down"
    };

    /**
     * A question about THIS conversation, or a plain advice ask - answerable from context by the mind, never a
     * tool task, and it must NOT be rewritten by the planner. Excluded when it carries a fresh/specific
     * data signal (those still take the normal web-grounded path). Pure + static.
     */
    static boolean isChatFollowup(String g) {
        if (g == null) return false;
        for (String s : LOOKUP_SIGNALS) if (g.contains(s)) return false;   // needs live/specific data -> normal path
        if (extractUrl(g) != null) return false;                          // a URL -> a real web/tool task
        for (String s : CHAT_REF)   if (g.contains(s)) return true;
        for (String s : ADVICE_REF) if (g.contains(s)) return true;
        return false;
    }

    /** a "remember this about me / note that …" statement - a memory intent, never a tool task. Pure + static. */
    static boolean isMemoryStatement(String g) {
        if (g == null) return false;
        if (extractUrl(g) != null) return false;
        for (String s : MEM_REF) if (g.contains(s)) return true;
        return g.endsWith("remember that") || g.endsWith("remember this");
    }

    /**
     * Hindi / Hinglish greetings and "how are you" equivalents, matched loosely because STT romanizes
     * the same phrase many ways ("kaise ho" / "kaisе ho" / "kaise hain") and may hand back Devanagari.
     * These are conversational, so - like the English GREET list - they answer directly (SIMPLE tier,
     * no planner, no web, no cross-check). Without this a spoken "kya chal raha hai" fell through to the
     * full planner and took a minute-plus of stacked model calls to answer a hello.
     */
    private static final String[] GREET_HI = {
        // romanized
        "kaise ho", "kaisе ho", "kaise hain", "kaisi ho", "kaisa hai", "kaise hai", "kese ho",
        "kya haal", "kya hal", "kya haal hai", "kya chal raha", "kya chal rha", "kya chalra",
        "kya kar raha", "kya kar rahe", "kya kar rahi", "kya scene", "kya scene hai",
        "sab theek", "sab thik", "sab badhiya", "sab changa", "kya hua", "kya hua bhai",
        "namaste", "namaskar", "kaise chal raha", "aur sunao", "aur batao", "kya khabar",
        // devanagari
        "कैसे हो", "कैसे हैं", "कैसी हो", "क्या हाल", "क्या चल रहा", "क्या कर रहे", "क्या कर रहा",
        "सब ठीक", "क्या हुआ", "नमस्ते", "नमस्कार", "और सुनाओ", "और बताओ", "क्या खबर", "क्या स्सीन"
    };

    /**
     * Genuine small talk - a greeting, thanks, or social line, in English or Hindi - that should be answered
     * INSTANTLY and LOCALLY: no cloud call, no web grounding, no cross-check, no re-triage. This is the "lite
     * path" gate. Deliberately narrow: anything carrying a lookup signal ("latest", "who is", a number, a URL)
     * is NOT casual and still takes the full grounded pipeline, so we never trade correctness for speed on a
     * real question. Pure + static.
     */
    public static boolean isCasualChat(String goalRaw) {
        if (goalRaw == null) return false;
        String g = goalRaw.strip().toLowerCase();
        if (g.isEmpty() || g.length() > 80) return false;      // a long message is rarely just chit-chat
        for (String s : LOOKUP_SIGNALS) if (g.contains(s)) return false;   // needs data -> not casual
        if (extractUrl(g) != null) return false;
        if (g.matches(".*\\d.*")) return false;                 // a number -> likely specific, not chatter
        if (isHindiGreeting(g)) return true;
        return isGreeting(g);
    }

    /**
     * A greeting / social opener - exact OR loose (elongations and typos: "hii", "heyy", "helloo", "yooo",
     * "heya"). The reflex gate: a greeting skips the whole proactive-context enrichment stack (world-state,
     * mood, focus arc, …), so it reads as a greeting and nothing else. This widening is the fix for a bare
     * "hii" missing the exact-match list and getting the battery line injected. Research: P4 (default-closed)
     * + BRAIN-ROADMAP §B.2 rule 3 (greeting = reflex). Pure + static.
     */
    public static boolean isGreeting(String goalRaw) {
        if (goalRaw == null) return false;
        String g = goalRaw.strip().toLowerCase();
        if (g.isEmpty() || g.length() > 40) return false;
        // exact multi-word openers and the full GREET phrases keep working ("good morning", "how are you")
        for (String w : GREET) if (g.equals(w) || g.startsWith(w + " ") || g.startsWith(w + ",")) return true;
        // loose single-word match: collapse letter-elongation and compare the FIRST token to a greeting stem
        String firstWord = g.replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").strip();
        if (firstWord.isEmpty()) return false;
        int sp = firstWord.indexOf(' ');
        String tok = sp < 0 ? firstWord : firstWord.substring(0, sp);
        String collapsed = collapseRuns(tok);
        for (String stem : GREET_STEMS) if (collapsed.equals(collapseRuns(stem))) return true;
        return false;
    }

    /** collapse runs of the same letter to one ("hiii"->"hi", "heyy"->"hey", "hello"->"helo"). The matching
     *  key for loose greeting detection; applied to BOTH sides so elongations line up. Pure + static. */
    static String collapseRuns(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        char prev = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != prev) b.append(c);
            prev = c;
        }
        return b.toString();
    }

    /** a Hindi/Hinglish greeting or "how's it going" - conversational, answered directly. Pure + static. */
    static boolean isHindiGreeting(String g) {
        if (g == null) return false;
        for (String w : GREET_HI) if (g.contains(w)) return true;
        return false;
    }

    /** true if the goal is a simple greeting/social line or a general-concept question we can
     *  answer directly without planning or a web lookup. Anything factual/specific -> false. */
    private static boolean isDirectAsk(String g) {
        if (isGreeting(g)) return true;                         // exact OR loose ("hii", "heya", elongations)
        if (isHindiGreeting(g)) return true;
        boolean concept = false;
        for (String s : CONCEPT_STARTS) if (g.startsWith(s)) { concept = true; break; }
        if (!concept) return false;
        if (g.matches(".*\\d.*")) return false;                 // any digit -> likely specific
        for (String s : LOOKUP_SIGNALS) if (g.contains(s)) return false;
        return true;
    }

    // "display it" verbs - allowed ANYWHERE in the goal (not just the start), with natural synonyms, so Vyom
    // reads the intent from context instead of demanding one magic word ("can I see my selfie", "the dog pic,
    // pull it up"). PLAY_VERB is the video variant (adds play/watch).
    private static final java.util.regex.Pattern SHOW_VERB = java.util.regex.Pattern.compile(
        "\\b(show|see|view|display|open|preview|pull up|bring up|put up|lemme see|let me see)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // "<photoword> of <subject>" - an explicit request to SEE a real-world subject ("images of mars",
    // "a picture of the eiffel tower"). photo.show finds one on the web and displays it, so acquisition verbs
    // (get/download/find/search/save) must NOT veto this - only a genuinely different operation does.
    private static final java.util.regex.Pattern PHOTO_SUBJECT = java.util.regex.Pattern.compile(
        "\\b(?:photos?|images?|pictures?|pics?)\\s+of\\s+(.+?)(?:\\s+(?:please|now|for me|online|from the web))?[.!?]*$",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // MAKE-an-image ops -> image.generate, not photo.show ("generate/draw a picture of a dragon").
    private static final java.util.regex.Pattern GEN_OP = java.util.regex.Pattern.compile(
        "\\b(generate|create|make|draw|render|produce|design|imagine|paint|sketch)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // other operations that are NOT "just show it" - these DO belong to another tool (delete/send/edit/analyse/
    // count), so they always veto the show-a-subject shortcut. Excludes get/download/find/search/save (those are
    // compatible with "show me one from the web").
    private static final java.util.regex.Pattern OTHER_MEDIA_OP = java.util.regex.Pattern.compile(
        "\\b(delete|remove|trash|erase|move|rename|copy|send|email|e-mail|share|upload|post|attach"
      + "|analy[sz]e|describe|identify|caption|edit|crop|resize|rotate|compress|convert"
      + "|how many|count|list|where (?:is|are)|read the text|what(?:'s| is|s)? in)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // an explicit "I want a REAL one" signal - beats the make-an-image veto ("get me a real photo of mars" shows
    // a genuine one, never generates). Bare "photo"/"picture" are NOT signals (they're neutral photo-words).
    private static final java.util.regex.Pattern REAL_PHOTO = java.util.regex.Pattern.compile(
        "\\b(real|actual|genuine|authentic|true|real-life|reallife|photograph|photographs)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern POSSESSIVE = java.util.regex.Pattern.compile(
        "\\b(my|mine|our|your|yours)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern PLAY_VERB = java.util.regex.Pattern.compile(
        "\\b(play|watch|show|see|view|display|open|preview|pull up|bring up|put up|lemme see|let me see)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // the user wants to DO something to the media OTHER than view it -> not a plain show/play (let the planner
    // route it: generate/edit an image, delete/move/send a file, analyse a photo, list/count them, …).
    private static final java.util.regex.Pattern COMPETING_MEDIA = java.util.regex.Pattern.compile(
        "\\b(generate|create|make|draw|render|produce|design"
      + "|delete|remove|trash|erase|move|rename|copy"
      + "|send|email|e-mail|share|upload|post|attach|download|save|export"
      + "|analy[sz]e|describe|identify|caption|edit|crop|resize|rotate|compress|convert"
      + "|what(?:'s| is|s)? in|what does it (?:say|show)|read the text"
      + "|find|locate|search|list|count|how many|where (?:is|are))\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);

    /** true if the goal wants an action on the media other than viewing it (so FastRouter must NOT hijack it to a
     *  plain show/play - the planner picks the right tool). Pure + static. */
    static boolean hasCompetingMediaIntent(String g) {
        return g != null && COMPETING_MEDIA.matcher(g).find();
    }

    /** Extract the file the user wants shown: an explicit "<name>.<imgext>" token if present, else the
     *  goal minus the leading view-verb/filler and any trailing generic photo noun ("beach photo" -> "beach"). */
    private static String photoQuery(String goal) {
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("(\\S+\\.(?:jpg|jpeg|png|gif|webp))", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(goal);
        if (m.find()) return m.group(1);

        String s = goal.toLowerCase().strip();
        // lead-ins are stripped from the FRONT, repeatedly, so "can i see my selfie" -> "selfie" (verb can be
        // anywhere the request naturally puts it, not just a rigid leading command word).
        String[] verbs = {"can you ", "could you ", "can i ", "could i ", "please ", "i want to see ", "i wanna see ",
                          "i want to ", "i wanna ", "lemme see ", "let me see ", "let me ", "lemme ", "pull up ",
                          "bring up ", "put up ", "show me ", "show ", "open ", "display ", "view ", "see ", "preview "};
        boolean changed = true;
        while (changed) { changed = false;
            for (String v : verbs) if (s.startsWith(v)) { s = s.substring(v.length()).strip(); changed = true; } }
        String[] fillers = {"the ", "my ", "a ", "an ", "that ", "this ", "some "};
        changed = true;
        while (changed) { changed = false;
            for (String f : fillers) if (s.startsWith(f)) { s = s.substring(f.length()).strip(); changed = true; } }
        s = s.replaceAll("\\s+(for me|please|now)\\.?$", "").strip();     // trailing politeness
        String noNoun = s.replaceAll("\\b(?:photos?|images?|pictures?|pics?|screenshot|selfie|wallpaper)\\b", "")
                         .replaceAll("\\s+", " ").strip();
        return noNoun.isEmpty() ? s : noNoun;
    }

    /** "<name> latest/recent/newest video" -> YouTube channel mode, WITHOUT stealing local video. Requires a
     *  freshness word + "video", no file extension, no "my" (local signal), and a real channel name left over
     *  after stripping the verb/freshness/"video"/"youtube"/leading determiner. Ambiguous (no name) -> local. */
    private static boolean isChannelFreshness(String g, String goalRaw){
        if (!g.matches(".*\\b(?:latest|recent|newest)\\b.*")) return false;
        if (!g.matches(".*\\bvideos?\\b.*")) return false;
        if (g.matches(".*\\.(?:mp4|mov|m4v|mkv|avi|webm|wmv|flv|hevc|mpg|mpeg)\\b.*")) return false;  // a local file
        if (g.matches(".*\\bmy\\b.*")) return false;   // "my ..." -> prefer local (safer)
        return !channelNameGuess(goalRaw).isEmpty();
    }

    /** what's left of the goal after removing the verb, freshness words, "video(s)", "youtube", and a leading
     *  determiner - i.e. the channel/creator name (empty if there is none). */
    private static String channelNameGuess(String goal){
        String s = goal.toLowerCase().strip();
        s = s.replaceAll("^(?:can you |could you |please |let me see |pull up )+", "");
        s = s.replaceAll("^(?:play|watch|show me|show|open|view|find)\\s+", "");
        s = s.replaceAll("\\b(?:latest|recent|newest)\\b", "");
        s = s.replaceAll("\\bvideos?\\b", "");
        s = s.replaceAll("\\b(?:on|from)\\s+youtube\\b", "").replaceAll("\\byoutube\\b", "");
        s = s.replaceAll("^\\s*(?:the|a|an|this|that)\\s+", "");
        return s.replaceAll("\\s+", " ").strip();
    }

    /** Extract the video the user wants played: an explicit "<name>.<vidext>" token if present, else the
     *  goal minus the leading view-verb/filler and any trailing generic video noun ("beach clip" -> "beach"). */
    private static String videoQuery(String goal) {
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("(\\S+\\.(?:mp4|mov|m4v|mkv|avi|webm|wmv|flv|hevc|mpg|mpeg))", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(goal);
        if (m.find()) return m.group(1);

        String s = goal.toLowerCase().strip();
        String[] verbs = {"can you ", "could you ", "can i ", "could i ", "please ", "i want to watch ", "i wanna watch ",
                          "i want to ", "i wanna ", "lemme see ", "let me see ", "let me ", "lemme ", "pull up ",
                          "bring up ", "put up ", "show me ", "show ", "play ", "watch ", "open ", "view ", "see "};
        boolean changed = true;
        while (changed) { changed = false;
            for (String v : verbs) if (s.startsWith(v)) { s = s.substring(v.length()).strip(); changed = true; } }
        String[] fillers = {"the ", "my ", "a ", "an ", "that ", "this ", "some "};
        changed = true;
        while (changed) { changed = false;
            for (String f : fillers) if (s.startsWith(f)) { s = s.substring(f.length()).strip(); changed = true; } }
        s = s.replaceAll("\\s+(for me|please|now)\\.?$", "").strip();
        String noNoun = s.replaceAll("\\b(?:videos?|movies?|clips?|films?|footage)\\b", "")
                         .replaceAll("\\s+", " ").strip();
        return noNoun.isEmpty() ? s : noNoun;
    }

    private static List<Step> one(String tool) {
        List<Step> s = new ArrayList<>(); s.add(new Step(tool, new LinkedHashMap<>())); return s;
    }
    private static List<Step> one(String tool, String k, String v) {
        Map<String, Object> args = new LinkedHashMap<>(); args.put(k, v);
        List<Step> s = new ArrayList<>(); s.add(new Step(tool, args)); return s;
    }

    // code/text/doc extensions Vyom can read + summarise (media exts are handled by photo/video rules earlier).
    private static final java.util.regex.Pattern READABLE_FILE = java.util.regex.Pattern.compile(
        "([\\w./~-]*[\\w~-]\\.(?:java|py|js|ts|tsx|jsx|txt|md|json|xml|html|css|scss|c|cpp|cc|h|hpp|go|rs|rb|php|sh|bash|zsh|yml|yaml|toml|sql|log|csv|tsv|kt|swift|gradle|properties|cfg|ini|conf|env|lock|gitignore|dockerfile|make|mk|pdf|docx|doc|rtf|odt|xlsx|pptx))\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern READ_VERB = java.util.regex.Pattern.compile(
        "\\b(read|open|cat|show|display|view|print|summari[sz]e|explain|what(?:'s| is| does)|contents? of)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Deterministic plan for "read/open/summarise a specific FILE" - so it never depends on the flaky LLM planner
     * (which sometimes bare-asks and then falsely claims it can't access files). A bare filename is FOUND first
     * (fs.find -> fs.read ${1}); a path is read directly. If the goal also asks ABOUT the file, a synthesis ask is
     * chained. Returns null when the goal isn't a file-read. Pure + static (unit-testable).
     */
    static List<Step> fileReadPlan(String g, String goalRaw) {
        if (!READ_VERB.matcher(g).find()) return null;
        java.util.regex.Matcher fm = READABLE_FILE.matcher(goalRaw);
        if (!fm.find()) return null;
        String file = fm.group(1);
        boolean wantsSummary = g.matches(".*\\b(tell me|summari[sz]|what (?:does|is|it|'s)|explain|describe"
            + "|in one|one sentence|one line|purpose|does it do)\\b.*");
        List<Step> plan = new ArrayList<>();
        String readRef;
        if (file.contains("/")) {                              // an explicit path -> read directly
            plan.add(new Step("fs.read", mapOf("path", file)));
            readRef = "${1}";
        } else {                                               // a bare filename -> locate it, then read it
            plan.add(new Step("fs.find", mapOf("name", file)));
            plan.add(new Step("fs.read", mapOf("path", "${1}")));
            readRef = "${2}";
        }
        if (wantsSummary)
            plan.add(new Step("ask", mapOf("question",
                "In one or two sentences, say plainly what this file does or contains - no code dump, no filler:\n" + readRef)));
        return plan;
    }

    private static Map<String, Object> mapOf(String k, String v) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put(k, v); return m;
    }

    // a URL that points at an image / video file (extension test - all we can know before fetching).
    static final java.util.regex.Pattern IMG_URL = java.util.regex.Pattern.compile(
        ".*\\.(?:jpg|jpeg|png|gif|webp|bmp|svg|tiff?|ico|avif|heic)$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern VIDEO_URL = java.util.regex.Pattern.compile(
        ".*\\.(?:mp4|mov|m4v|webm|mkv|avi|wmv|flv|mpe?g)$", java.util.regex.Pattern.CASE_INSENSITIVE);
    // verbs that mean "read the CONTENT of this URL to me" (not "open it in a browser window").
    private static final java.util.regex.Pattern READ_URL_VERB = java.util.regex.Pattern.compile(
        "\\b(read|fetch|scrape|summari[sz]e|extract|contents? of|text of|what(?:'s| is| does)|whats)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // vision intent - the user wants the image ANALYSED, not merely displayed (defer to the planner's image.look).
    private static final java.util.regex.Pattern ANALYSE_VERB = java.util.regex.Pattern.compile(
        "\\b(what(?:'s| is| are)?\\s*in|describe|analy[sz]e|identify|caption|read the text|what does it (?:say|show))\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // INTERACTIVE, multi-step browsing - the user wants Vyom to OPERATE a site (log in, click, fill, buy…), not
    // just read/open it. These MUST go to the agentic planner (which drives with web.goto/web.click/web.type): a
    // fast-path plan does NOT loop, so a single deterministic step would open the page and stop mid-task. We
    // detect the intent and DEFER (return null) rather than mis-route it to web.fetch/web.open.
    private static final java.util.regex.Pattern INTERACTIVE_BROWSE = java.util.regex.Pattern.compile(
        "\\b(log ?in|log ?into|sign ?in|sign ?into|click|press the|fill (?:in|out)|type (?:in|into)|enter my"
      + "|select the|choose the|check ?out|add to (?:cart|basket|bag)|book (?:a|the|my)|apply for|apply to"
      + "|submit (?:the|this|my)?|post (?:a|the|this|my)|upload|compose|reply to|search (?:for .+ )?on"
      + "|and (?:then )?(?:click|type|fill|select|submit|log ?in|sign ?in|search|add|buy|book|download))\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // the page needs JavaScript to render (an SPA / dynamic page) - so read it via the LIVE browser (web.read),
    // which reads the rendered DOM after JS, not the static HTML web.fetch sees.
    private static final java.util.regex.Pattern LIVE_RENDER = java.util.regex.Pattern.compile(
        "\\b(render(?:ed)?|live|dynamic|spa|single[- ]page|javascript|js[- ]?rendered|after it loads"
      + "|once it loads|fully loaded|the actual page|as it appears)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // a bare "take me to <site>" opener with NO trailing action - open a page Vyom can then DRIVE. One-shot and
    // complete, so it's a safe fast-path; anything with a trailing " and <do> " is multi-step -> planner.
    private static final java.util.regex.Pattern BROWSE_OPENER = java.util.regex.Pattern.compile(
        "^(?:can you |could you |please |now )*(?:browse to|browse|go to|goto|take me to|navigate to|visit|pull up|open up|drive|operate)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);

    // A token is a real WEB address (so "read node.js docs", "read main.py", "read syllabus.pdf" are NOT web
    // fetches - they fall through to file handling). True when it has a scheme/www, OR a domain ending in a real
    // TLD (optionally with a path), OR a two-label ccTLD like ac.in / co.uk. Bare filenames like *.pdf/*.py fail.
    private static final java.util.regex.Pattern WEB_URLISH = java.util.regex.Pattern.compile(
        "(?i)^(?:https?://|www\\.).+"
      + "|(?i)^[a-z0-9.-]+\\.(?:com|org|net|edu|gov|mil|int|io|co|in|ai|dev|app|info|biz|me|us|uk|ca|au|de|fr|jp|cn|ru|br|xyz|tech|online|site|cloud|news|tv|gg|so|sh|edu)(?:[/?#].*)?$"
      + "|(?i)^[a-z0-9.-]+\\.(?:ac|co|gov|edu|org|net)\\.[a-z]{2}(?:[/?#].*)?$");

    /**
     * Deterministic plan for a request that carries a URL - intent read from CONTEXT, not a required command word:
     *   - a photo link  -> photo.show (download + preview)   [shown BY DEFAULT; no "show" word needed]
     *   - a video link  -> web.open (Chromium plays it)      [played BY DEFAULT]
     *   - anything else with a read/summarise intent -> web.fetch (reads pages, PDFs/docs, JSON/CSV/text alike)
     * An image link with an ANALYSE intent ("what's in this photo") is left to the planner (image.look), and a
     * plain "open &lt;page&gt;" with no read intent falls through (the planner may open it in Chromium). Pure + static.
     */
    static List<Step> webUrlPlan(String g, String goalRaw) {
        java.util.List<String> urls = extractUrls(goalRaw);
        if (urls.isEmpty()) return null;
        String url = urls.get(0);
        if (!WEB_URLISH.matcher(url).matches()) return null;   // a filename / version number, not a web URL
        String bare = url.replaceAll("[?#].*$", "");
        String withScheme = url.matches("(?i)^https?://.*") ? url : "https://" + url;

        // interactive, multi-step task on a site -> the agentic planner drives it (web.goto/click/type). Deferring
        // FIRST means "log into x.com and post …" or "… and click …" is never mis-routed to a one-shot read/open.
        if (INTERACTIVE_BROWSE.matcher(g).find()) return null;

        // a photo link -> SHOW it. If they asked to ANALYSE it ("what's in this photo"), that's a vision task:
        // defer (return null) so the planner routes it to image.look, rather than falling through to a read.
        if (IMG_URL.matcher(bare).matches())
            return ANALYSE_VERB.matcher(g).find() ? null : one("photo.show", "query", withScheme);

        // a video link -> PLAY it in Chromium
        if (VIDEO_URL.matcher(bare).matches())
            return one("web.open", "url", withScheme);

        // a read/summarise intent -> read its content. A "live/rendered/SPA" cue routes to the LIVE browser
        // (web.read reads the post-JS DOM); otherwise the lighter static reader (web.fetch: pages, PDFs, JSON…).
        if (READ_URL_VERB.matcher(g).find()) {
            String about = goalRaw.replace(url, " ").replaceAll("\\s+", " ").strip();
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("url", url);
            if (!about.isBlank()) a.put("about", about);
            List<Step> s = new ArrayList<>();
            s.add(new Step(LIVE_RENDER.matcher(g).find() ? "web.read" : "web.fetch", a));
            // SYNTHESIZE, don't dump: without this the fast-path returned only the fetched step, so "summarize
            // <url>" spat raw page text / infobox tables back at the user. Add an ask step that turns the fetched
            // content (${1}) into a clean answer in Vyom's words.
            Map<String, Object> ask = new LinkedHashMap<>();
            String req = about.isBlank() ? "summarize this page clearly" : about;
            ask.put("question", "From this page content, answer the user's request in your own words - clear and "
                    + "concise. Do NOT paste raw text, tables, HTML, or URLs back. Request: " + req + "  PAGE: ${1}");
            s.add(new Step("ask", ask));
            return s;
        }

        // a bare "browse to <site>" opener (no trailing action) -> open a page Vyom can DRIVE. One-shot + complete,
        // so it's fast-path safe; a trailing " and <action>" is multi-step and already deferred above/below.
        if (BROWSE_OPENER.matcher(g).find() && !g.contains(" and "))
            return one("web.goto", "url", withScheme);

        return null;
    }

    // ---- B1: image-analysis input routing --------------------------------------------------------------
    // A VISION verb means "read/understand this image", not "put it on screen" — so it routes to image.look
    // (analysis), never photo.show (display). Kept deliberately narrow so plain questions ("what is the
    // capital of france") and file reads ("read main.py") don't match without an actual image reference.
    private static final java.util.regex.Pattern VISION_VERB = java.util.regex.Pattern.compile(
        "\\b(look(?:ing)? at|read|analy[sz]e|analy[sz]ing|describe|identif(?:y|ies)|caption|examine|inspect"
      + "|interpret|what(?:'s| is| does| are|s)|tell me (?:what|about)|extract)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // a LOCAL image path/filename token (http(s) image URLs are pulled out separately, full, by extractUrls).
    static final java.util.regex.Pattern IMAGE_PATH = java.util.regex.Pattern.compile(
        "(\\S*[\\w~./-]\\.(?:jpe?g|png|gif|webp|bmp|tiff?|heic|heif|avif|svg))\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    // an explicit image NOUN — the only signal that lets a verb-but-no-file goal ("analyse this image") be
    // treated as a vision ask (honest "give me one") rather than a normal question. "screen" is excluded so
    // "what's on my screen" still reaches screen.read.
    static final java.util.regex.Pattern IMAGE_NOUN = java.util.regex.Pattern.compile(
        "\\b(image|images|photo|photos|photograph|picture|pictures|pic|pics|screenshot|snapshot)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);

    /** true unless VYOM_VISION_INPUT is explicitly turned off (reversible flag, default ON). */
    private static boolean visionInputOn() {
        String v = Env.get("VYOM_VISION_INPUT");
        return v == null || !(v.equalsIgnoreCase("0") || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("false"));
    }

    /**
     * Deterministic plan for an image-ANALYSIS request on a typed path or URL (B1). Returns:
     *   - image.look(path=&lt;url|path&gt;[, question]) when a vision verb meets an image URL or local path,
     *   - image.look (no path) when a vision verb NAMES an image but none is attached/typed → VisionTool
     *     answers with an honest ask (never a fabrication),
     *   - null otherwise (display intents, non-image reads, plain questions → the existing routes/planner).
     * Pure + static (unit-testable). The attachment block is handled earlier by VyomEngine, so a goal that
     * still carries one is left alone here.
     */
    static List<Step> imageAnalysisPlan(String g, String goalRaw) {
        if (!visionInputOn()) return null;
        if (goalRaw == null || goalRaw.contains("Attached file")) return null;   // attachments: handled upstream
        if (!VISION_VERB.matcher(g).find()) return null;

        // 1) an image URL the user wants analysed -> fetch + image.look (VisionTool downloads it). Only a REAL
        //    URL (scheme or www.) takes this branch — extractUrls also yields a bare "x.jpg" fragment out of a
        //    local path like /tmp/x.jpg, which must fall through to the local-path branch below, not be prefixed.
        for (String u : extractUrls(goalRaw)) {
            if (!u.matches("(?i)^(https?://|www\\.).*")) continue;
            String bare = u.replaceAll("[?#].*$", "");
            if (IMG_URL.matcher(bare).matches()) {
                String url = u.matches("(?i)^https?://.*") ? u : "https://" + u;
                return lookPlan(url, visionQuestion(goalRaw, u));
            }
        }

        // 2) a local image path/filename the user wants analysed -> image.look directly.
        java.util.regex.Matcher m = IMAGE_PATH.matcher(goalRaw);
        if (m.find()) {
            String path = m.group(1);
            if (!path.matches("(?i)^https?://.*"))   // URLs were handled above (full, with any query string)
                return lookPlan(path, visionQuestion(goalRaw, path));
        }

        // 3) a vision ask that NAMES an image but carries none -> honest ask via image.look (no path).
        if (IMAGE_NOUN.matcher(g).find()) return one("image.look");

        return null;   // vision verb but no image reference (e.g. "read main.py", "what is the capital") -> defer
    }

    /** An image.look step, with an optional question (null/blank -> VisionTool's thorough default). */
    private static List<Step> lookPlan(String path, String question) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("path", path);
        if (question != null && !question.isBlank()) a.put("question", question);
        List<Step> s = new ArrayList<>(); s.add(new Step("image.look", a)); return s;
    }

    /** The user's actual question with the path/URL token and leading vision verb peeled off, or null when
     *  what remains is just a generic "look at this image" (so the thorough default question is used). */
    private static String visionQuestion(String goalRaw, String token) {
        String q = goalRaw.replace(token, " ").replaceAll("\\s+", " ").strip();
        q = q.replaceAll("(?i)^(please\\s+|can you\\s+|could you\\s+)?"
              + "(look(?:ing)? at|analy[sz]e|analy[sz]ing|describe|read|examine|inspect|interpret|see|view)"
              + "(?:\\s+(?:and\\s+)?|$)", "")
             .strip();
        String low = q.toLowerCase();
        if (q.isEmpty() || low.matches("^(please\\s+)?(this|that|the|my|it)?\\s*"
                + "(image|photo|photograph|picture|pic|screenshot|snapshot|file|one)?\\s*(please|now|for me)?[.!?]*$"))
            return null;
        return q;
    }

    // ======================================================================
    // 2) COMPLEXITY - so the smallest capable model wins
    // ======================================================================

    public enum Complexity { SIMPLE, NORMAL, CODE, COMPLEX }

    private static final String[] CODE_WORDS = {
        "code", "program", "debug", "script", "function", "refactor", "algorithm",
        "regex", "compile", "java", "python", "javascript", "sql", "bug in", "stack trace"};
    private static final String[] HEAVY_WORDS = {
        "explain", "detail", "in depth", "analyz", "analyse", "compare", "why ", "how does",
        "how do", "complex", "essay", "summar", "step by step", "research", "deeply",
        "prove", "reason", "calculate", "solve", "list all", "evaluate", "design", "difference between"};
    private static final String[] FACTUAL_STARTS = {
        "who", "what", "when", "where", "which", "whose", "how many", "how much", "how old",
        "how tall", "how far"};

    /** deterministic difficulty read used to pick the smallest capable model. */
    public static Complexity complexity(String goalRaw) {
        String g = goalRaw == null ? "" : goalRaw.toLowerCase().trim();
        int words = g.isEmpty() ? 0 : g.split("\\s+").length;
        if (contains(g, CODE_WORDS)) return Complexity.CODE;
        if (words > 12 || contains(g, HEAVY_WORDS)) return Complexity.COMPLEX;
        // The tiny 3B is for SPEED, not thought - reserve it for greetings/acknowledgements only.
        if (Habits.trivial(g) || isGreeting(g)) return Complexity.SIMPLE;
        // A follow-up needs MORE understanding, not less - it must be resolved against the conversation, so it
        // must NEVER fall to the 3B. This is the fix for a terse "about mission mars" being answered dumbly.
        if (isContextual(goalRaw)) return Complexity.NORMAL;
        // Otherwise: a 1-2 word non-question fragment is light chit-chat (3B); anything with real content that
        // asks or tells something gets the 7B brain. (Old rule sent every <=4-word message to the 3B.)
        boolean factual = startsWithAny(g, FACTUAL_STARTS);
        boolean trivialShort = !factual && words <= 2;
        return trivialShort ? Complexity.SIMPLE : Complexity.NORMAL;
    }

    // ======================================================================
    // 3) CONTEXT BUDGET - only spend tokens on history when it's referenced
    // ======================================================================

    private static final String[] REFERENCE_WORDS = {
        " it", "it ", "that", "this", "those", "these", "previous", "prior", "earlier",
        "last one", "before", "again", "continue", "same", "the code", "the file",
        "the design", "the plan", "we discussed", "we decided", "you said", "make it",
        "change it", "fix it", "improve", "instead", "rewrite", "redo", "as above",
        "more", "another", "next", "go on", "keep going", "what did we", "what was",
        " its ", " their ", " his ", " her "};   // possessive references to the thing under discussion

    // Phrases that OPEN a follow-up even without a pronoun - "about its budget", "what about the cost",
    // "tell me about the mars one", "and the crew?". These lean on the topic just discussed.
    private static final String[] FOLLOWUP_LEADS = {
        "about ", "what about", "how about", "and ", "also ", "then ", "what of ", "more on ",
        "tell me about", "tell me more", "elaborate", "expand", "explain that", "what else",
        "which one", "why ", "how so", "for example", "such as", "in that case", "same for",
        "same with", "do it for", "its ", "their "};

    // verbs that START a self-contained COMMAND ("open safari", "play lofi", "scan the port") - a short message
    // led by one of these is a fresh instruction, NOT a topic-fragment follow-up.
    private static final java.util.Set<String> COMMAND_VERBS = java.util.Set.of(
        "open", "close", "launch", "start", "quit", "kill", "run", "exec", "execute", "play", "show", "display",
        "find", "locate", "search", "look", "read", "write", "save", "create", "make", "generate", "draw",
        "render", "take", "scan", "crack", "connect", "set", "turn", "delete", "remove", "send", "email", "call",
        "text", "list", "count", "check", "download", "install", "update", "build", "compile", "deploy",
        "restart", "reboot", "mute", "pause", "stop", "click", "type", "add", "remind", "schedule", "translate");

    /**
     * true if the goal leans on the recent dialogue - so the planner/answerer should get the conversation to
     * RESOLVE it (coreference / query rewriting) instead of answering a fragment generically. Signals: an explicit
     * reference word/possessive, a follow-up opener, or a short topic-fragment (≤5 words) that is NOT a
     * self-contained command and not a greeting - a bare subject like "mission mars" leans on what was just said.
     */
    public static boolean isContextual(String goalRaw) {
        String raw = goalRaw == null ? "" : goalRaw.trim();
        if (raw.isEmpty()) return false;
        String t = raw.toLowerCase();
        String g = " " + t + " ";
        for (String w : REFERENCE_WORDS) if (g.contains(w)) return true;
        for (String lead : FOLLOWUP_LEADS) if (t.startsWith(lead)) return true;
        String[] words = t.split("\\s+");
        String first = words[0].replaceAll("[^a-z]", "");
        return words.length <= 5 && !COMMAND_VERBS.contains(first) && !Habits.trivial(raw);
    }

    // ======================================================================
    // 4) MODEL CAPABILITY REGISTRY  (14B is offline-only, enforced)
    // ======================================================================

    /** capability metadata for one model. ratings are 1 (weak/slow) .. 5 (strong/fast). */
    public static final class Model {
        public final String name; public final boolean online;
        public final int speed, reasoning, coding;
        Model(String name, boolean online, int speed, int reasoning, int coding) {
            this.name = name; this.online = online;
            this.speed = speed; this.reasoning = reasoning; this.coding = coding;
        }
    }

    private static final Map<String, Model> REGISTRY = new LinkedHashMap<>();
    static {
        // Offline tiers are the dedicated Vyom models (base + instructions, raw bases deleted),
        // plus the general qwen2.5:7b as the normal tier / universal local fallback.
        reg(new Model("vyom-fast:3b",      false, 5, 2, 2));   // offline fast tier (on qwen2.5:3b)
        reg(new Model("qwen2.5:7b",        false, 3, 3, 3));   // offline normal tier / local fallback
        reg(new Model("vyom-code:7b",      false, 3, 3, 5));   // offline code tier (on qwen2.5-coder:7b)
        reg(new Model("vyom-think:30b",    false, 3, 5, 5));   // dedicated planner on Qwen3-30B-A3B MoE - OFFLINE ONLY (bigger + faster than the old 14b)
        reg(new Model("mistral-small",     true,  5, 3, 3));   // online fast tier
        reg(new Model("gemini",            true,  4, 4, 4));   // online balanced
        reg(new Model("mistral",           true,  3, 4, 4));   // online strong
        reg(new Model("gemini-pro",        true,  2, 5, 5));   // online strongest
        reg(new Model("groq",              true,  5, 4, 4));   // gpt-oss-120b on Groq - fast + strong
        reg(new Model("groq-instant",      true,  5, 2, 2));   // gpt-oss-20b - ultra fast
        reg(new Model("groq-gemma",        true,  5, 3, 3));
        reg(new Model("or-deepseek",       true,  3, 5, 5));   // OpenRouter reasoning + code
        reg(new Model("or-qwen",           true,  3, 4, 4));
        reg(new Model("or-super",          true,  2, 5, 4));   // nemotron-120b
        reg(new Model("or-ultra",          true,  1, 5, 5));   // nemotron-550b - deepest
        reg(new Model("or-gemma",          true,  3, 3, 3));
    }
    private static void reg(Model m) { REGISTRY.put(m.name, m); }

    public static Model model(String name) { return REGISTRY.get(name); }
    public static List<Model> models() { return new ArrayList<>(REGISTRY.values()); }

    /**
     * THE HARD CONSTRAINT: the heavy local brain is offline-only and must never run while online
     * (the cloud is far better there, and it's slow enough that a wrong local answer isn't worth it).
     * Catches the current heavy tier (vyom-think:30b, Qwen3-30B-A3B) via the "vyom-think" name, plus
     * any legacy 14B tag, regardless of rename. Matching is by intent (the think tier or a 14B/30B
     * class model), not one incidental substring, so a future rename can't silently disable the guard.
     */
    public static boolean isOfflineOnly(String modelName) {
        if (modelName == null) return false;
        String m = modelName.toLowerCase();
        return m.contains("vyom-think")    // the heavy planner tier, whatever its base
            || m.contains(":14b") || m.contains("14b")   // legacy 14B tag
            || m.contains(":30b") || m.contains("30b");   // Qwen3-30B-A3B heavy tier
    }

    /**
     * How long Ollama should hold THIS model resident after a call ({@code keep_alive}).
     *
     * RAM efficiency without losing everyday speed: the small, fast models (3B/7B/coder/embed) carry the common
     * path and cost little memory, so they stay WARM for snappy follow-ups. The HEAVY tier (vyom-think:30b and the
     * legacy 14B - the multi-GB models flagged by {@link #isOfflineOnly}) is the real RAM hog and is used only for
     * the occasional complex ask, so it unloads PROMPTLY once idle instead of parking several GB for five minutes.
     *
     * The heavy window is 30s (not 0): a single complex goal drives the model over several agentic steps within
     * seconds, and back-to-back complex questions are common, so 30s keeps it warm ACROSS one line of work while
     * still freeing the memory soon after you move on. Both windows are env-tunable so a bigger box can hold models
     * longer and a tighter one can let go sooner: VYOM_OLLAMA_KEEPALIVE (default 5m) and
     * VYOM_OLLAMA_KEEPALIVE_HEAVY (default 30s). Values use Ollama's own duration syntax ("30s", "5m", "0" to
     * unload immediately, "-1" to pin).
     */
    public static String keepAlive(String model) { return keepAlive(model, false); }

    /**
     * Online-aware variant. {@code cloudPrimary} is true when the cloud is the brain right now (online AND not
     * LOCAL-pinned), which is the answer to "why is RAM high while online":
     *
     *   - cloudPrimary: any local model reached here was only a FALLBACK - a cloud call came back empty or
     *     rate-limited - and the very next call goes straight back to the cloud. Keeping a 5 GB stopgap resident
     *     for five minutes is pure waste, so it unloads PROMPTLY (heavy window) to reclaim the memory. This is the
     *     case that made RAM stay high online: a transient cloud hiccup loaded the local 7B and the old 5m
     *     keep_alive pinned it long after the cloud recovered.
     *   - !cloudPrimary (offline / LOCAL pin): local IS the brain, so the small fast tiers stay WARM for
     *     responsiveness and only the heavy tier unloads quickly.
     *
     * Windows are env-tunable (VYOM_OLLAMA_KEEPALIVE default 5m, VYOM_OLLAMA_KEEPALIVE_HEAVY default 30s), using
     * Ollama's duration syntax ("30s", "5m", "0" = unload now, "-1" = pin).
     */
    public static String keepAlive(String model, boolean cloudPrimary) {
        // Every Ollama request that asks a model to stay resident passes through here, so this is where Lifecycle
        // learns which models WE loaded (OllamaModels) — only those are ever released on an offline→online flip.
        OllamaModels.noteOurs(model);
        boolean unloadFast = cloudPrimary || isOfflineOnly(model);
        String env = Env.get(unloadFast ? "VYOM_OLLAMA_KEEPALIVE_HEAVY" : "VYOM_OLLAMA_KEEPALIVE");
        if (env != null && !env.isBlank()) return env.trim();
        return unloadFast ? "30s" : "5m";
    }

    /**
     * Tier-aware Ollama context window ({@code num_ctx}) for THIS goal. A greeting/ack (SIMPLE) needs almost no
     * context, so a small window means a smaller KV cache (RAM) and faster prompt eval; CODE/COMPLEX keep the
     * full window they genuinely use. {@code VYOM_OLLAMA_CTX} overrides everything (back-compat with the old flag).
     */
    public static int numCtx(String goal) {
        String env = Env.get("VYOM_OLLAMA_CTX");
        if (env != null && !env.isBlank()) try { return Integer.parseInt(env.trim()); } catch (Exception ignored) {}
        // A1: one window for every tier. 2048 looked cheap for a greeting, but the casual answer prompt is ~2.5-5k
        // tokens, so Ollama silently TRUNCATED it to its last ~1k tokens (dropping the persona) and — since the kept
        // window starts somewhere new each turn — nothing was ever reusable from the KV cache. It also differed from
        // the 8192 the Modelfile, the Powertrain warm ping and AiRouter use, so the runner RELOADED (~1.6 s, cache
        // wiped) whenever those interleaved. 8192 everywhere = one resident runner whose cached prefix survives.
        // VYOM_PROMPT_CACHE=0 restores the old 2048 SIMPLE window.
        if (PromptCache.enabled()) return 8192;
        return complexity(goal) == Complexity.SIMPLE ? 2048 : 8192;
    }

    /**
     * Tier-aware output cap ({@code num_predict}). Only SIMPLE (greetings/acknowledgements) is capped — it never
     * needs a long answer and the cap stops a small local model over-generating; everything else is uncapped
     * ({@code -1}) so a real answer is never truncated. {@code VYOM_OLLAMA_NUM_PREDICT} overrides.
     */
    public static int numPredict(String goal) {
        String env = Env.get("VYOM_OLLAMA_NUM_PREDICT");
        if (env != null && !env.isBlank()) try { return Integer.parseInt(env.trim()); } catch (Exception ignored) {}
        return complexity(goal) == Complexity.SIMPLE ? 384 : -1;
    }

    // ======================================================================
    // 4b) RATE-LIMIT PRESSURE - a rolling count of recent 429s, so the OPTIONAL cloud passes (background
    //     answer-polish, live cross-checks, idle Gyan/Manthan gathering) can YIELD and preserve the scarce
    //     free-tier quota for the actual answer when the provider buckets are running dry. Self-decaying: once
    //     the window passes with no fresh 429, the next check reads clear again. Fed by CloudModel on every 429.
    // ======================================================================

    private static final java.util.concurrent.atomic.AtomicLong    last429At  = new java.util.concurrent.atomic.AtomicLong(0);
    private static final java.util.concurrent.atomic.AtomicInteger recent429  = new java.util.concurrent.atomic.AtomicInteger(0);
    private static final long PRESSURE_WINDOW_MS = 60_000;   // "recent" = the last minute
    private static final int  PRESSURE_TRIP      = 3;        // >= this many 429s inside the window = under pressure

    /** Record one 429 (rate-limit) hit. Restarts the count when the previous 429 fell outside the window. */
    public static void note429() {
        long now = System.currentTimeMillis();
        long prev = last429At.getAndSet(now);
        if (now - prev > PRESSURE_WINDOW_MS) recent429.set(1);   // window lapsed -> fresh burst
        else recent429.incrementAndGet();
    }

    /** True when the cloud has thrown several 429s in the last minute - a signal for OPTIONAL passes to back off
     *  so the live answer keeps the quota. Time-guarded, so it clears itself once the throttling stops. */
    public static boolean underPressure() {
        return recent429.get() >= PRESSURE_TRIP
            && System.currentTimeMillis() - last429At.get() <= PRESSURE_WINDOW_MS;
    }

    /** test seam: clear the pressure signal so unit tests start from a known-quiet state. */
    static void resetPressure() { recent429.set(0); last429At.set(0); }

    // ======================================================================
    // 5) LATENCY STATS (lightweight, in-memory) - observability + tie-breaks
    // ======================================================================

    private static final Map<String, double[]> STATS = new ConcurrentHashMap<>();  // name -> [emaMs, calls, oks]

    /** record one call's latency and outcome for a model (EMA over recent calls). */
    public static void record(String model, long ms, boolean ok) {
        if (model == null || model.isBlank()) return;
        STATS.compute(model, (k, v) -> {
            if (v == null) return new double[]{ ms, 1, ok ? 1 : 0 };
            v[0] = v[0] * 0.7 + ms * 0.3;   // exponential moving average
            v[1] += 1; if (ok) v[2] += 1;
            return v;
        });
    }
    /** recent average latency for a model in ms, or -1 if never measured. */
    public static double avgMs(String model) {
        double[] v = STATS.get(model);
        return v == null ? -1 : v[0];
    }
    public static String statsReport() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, double[]> e : STATS.entrySet()) {
            double[] v = e.getValue();
            b.append(String.format("%-18s ~%5.0fms  calls=%d  ok=%.0f%%%n",
                    e.getKey(), v[0], (long) v[1], v[1] == 0 ? 0 : v[2] / v[1] * 100));
        }
        return b.toString();
    }

    // ---- tiny helpers ----
    /** Golden Eye product command — not the Bond film. */
    static boolean isGoldenEye(String g) {
        if (g == null || g.isEmpty()) return false;
        String n = g.replace('_', ' ').replace('-', ' ').replaceAll("\\s+", " ").strip();
        if (n.matches(".*\\b(movie|film|bond|brosnan|pierce)\\b.*")) return false;
        return n.matches("^(open |show |launch |start |run |pull up )?(the )?(golden gods eye|golden eye|goldeneye|gods eye|godseye|world view)$");
    }

    private static boolean contains(String g, String[] words) {
        for (String w : words) if (g.contains(w)) return true; return false;
    }
    private static boolean startsWithAny(String g, String[] words) {
        for (String w : words) if (g.equals(w) || g.startsWith(w + " ") || g.startsWith(w + ",")) return true;
        return false;
    }
}
