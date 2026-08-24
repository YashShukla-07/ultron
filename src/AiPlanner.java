import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AiPlanner {

    private final AiRouter router;
    private final Registry registry;
    private final Validator validator;
    private final Memory memory;
    private final Conversation conversation;

    private boolean lastPlanUsedCloud = false;
    public boolean lastPlanUsedCloud() { return lastPlanUsedCloud; }

    public AiPlanner(Registry registry, Memory memory, AiRouter router, Conversation conversation) {
        this.registry = registry;
        this.validator = new Validator(registry);
        this.memory = memory;
        this.router = router;
        this.conversation = conversation;
    }

    private static final List<String> LOCAL_ACTIONS = List.of(
        "open ", "launch ", "start app",
        "find my", "find file", "locate ", "search my", "search for my",
        "read ", "show me my", "what's in", "whats in", "open file",
        "list files", "list my", "what's on my", "whats on my",
        "move ", "rename ", "delete ", "trash ");

    private static final List<String> WEB_WORDS = List.of(
        "web", "internet", "online", "google", "news", "latest",
        "search the", "browse", "current", "weather", "today", "recent");

    private boolean isLocalAction(String goal) {
        String g = goal.toLowerCase();
        if (WEB_WORDS.stream().anyMatch(g::contains)) return false;
        return LOCAL_ACTIONS.stream().anyMatch(g::contains);
    }

    public List<Step> plan(String goal) {

        lastPlanUsedCloud = false;
        String catalog = catalog();
        boolean online = router.online() && !router.clouds().isEmpty();
        boolean localAction = isLocalAction(goal);

        List<String> order = new ArrayList<>();
        if (localAction) {
            order.add("qwen2.5:7b");
            order.add("qwen2.5:7b");
        } else if (online) {
            order.add("__CLOUDS__");
            order.add("qwen2.5:3b");   // light fallback: don't load the 5GB 7B just to plan (RAM/lag)
        } else {
            order.add("qwen2.5:7b");
            order.add("qwen2.5:7b");
        }

        for (int m = 0; m < order.size(); m++) {
            String model = order.get(m);
            String errorNote = "";
            boolean isCloud = model.equals("__CLOUDS__");

            System.out.println("--- using: " + (isCloud ? "clouds" : model) + " ---");

            for (int attempt = 1; attempt <= 2; attempt++) {   // fail over faster, don't hang

                String prompt = buildPrompt(catalog, goal, errorNote);
                String reply = isCloud
                        ? router.askCloudsRace(prompt, CloudPicker.order(goal))
                        : router.askModel(model, prompt);

                if (reply == null || reply.isBlank()) break;

                System.out.println("--- model said (attempt " + attempt + ") ---");
                System.out.println(reply.strip());
                System.out.println("------------------");

                List<Step> steps = parse(reply);
                if (steps.isEmpty()) break;

                List<String> problems = validator.check(steps);
                if (problems.isEmpty()) {
                    lastPlanUsedCloud = isCloud;
                    return steps;
                }

                System.out.println("  plan invalid, asking to fix:");
                StringBuilder note = new StringBuilder("\nYour previous reply had these problems:\n");
                for (String p : problems) {
                    System.out.println("    - " + p);
                    note.append("- ").append(p).append("\n");
                }
                note.append("Fix them and reply again with the corrected steps only.\n");
                errorNote = note.toString();
            }

            if (m + 1 < order.size())
                System.out.println("  falling back to next model...");
        }

        System.out.println("  no model could produce a valid plan");
        // last resort: answer conversationally instead of dead-ending or loading a heavy local
        // model. AskTool routes to the cloud and has the recent flow, so follow-ups still work.
        List<Step> ask = parse("ask | question=" + goal.replace("\n", " "));
        if (!ask.isEmpty()) { lastPlanUsedCloud = online; return ask; }
        return new ArrayList<>();
    }

    private String catalog() {
        StringBuilder c = new StringBuilder();
        for (Tool t : registry.all()) {
            String a = t.argNames().isEmpty() ? "no arguments" : String.join(", ", t.argNames());
            c.append("- ").append(t.name()).append(" (").append(a).append("): ")
             .append(t.description()).append("\n");
        }
        return c.toString();
    }

    private String buildPrompt(String catalog, String goal, String errorNote) {
        return "You convert a goal into steps for a tool-running system.\n\n"
                + "Available tools:\n" + catalog + "\n"
                + memory.forPrompt()
                + conversation.contextFor(goal, 20)  // full 20-turn context when the goal references earlier turns
                + "Example - goal: save a poem to poem.txt\n"
                + "fs.write | path=poem.txt | content=Roses are red\\nviolets are blue\n\n"
                + "Example - goal: explain what a variable is\n"
                + "ask | question=What is a variable in programming?\n\n"
                + "Example - goal: who won the world cup in 2011\n"
                + "ask | question=Who won the Cricket World Cup in 2011?\n\n"
                + "Example - goal: get the latest news about X\n"
                + "web.search | query=X latest news\n"
                + "web.fetch | url=${1} | about=X latest news\n"
                + "ask | question=From this page content, extract ONLY what answers the user's request. Give the key points clearly and concisely. Ignore menus, ads, navigation, and filler. Do not paste raw page text or mention sources: ${2}\n\n"
                + "Example - goal: list all the members/items of a specific factual set X\n"
                + "web.search | query=X full list\n"
                + "web.fetch | url=${1} | about=X list names details\n"
                + "ask | question=The text below contains extracted data from a web page (often TABLE DATA with rows separated by |). Output ONLY a clean numbered list of exactly what the user asked for - one item per line with its key details. No intro, no headers, no commentary. If the data does not clearly contain the full list, say so honestly instead of padding. Here is the data: ${2}\n\n"
                + "Example - goal: scan 192.168.195.1 for open ports with nmap in kali\n"
                + "shell.run | command=nmap -F 192.168.195.1 | where=kali\n\n"
                + "Example - goal: reset the wifi adapter in kali\n"
                + "shell.run | command=sudo modprobe -r rtl8xxxu && sudo modprobe rtl8xxxu | where=kali\n\n"
                + "Example - goal: crack subhash both (or: crack wifi <name>, crack <name> hashcat)\n"
                + "shell.run | command=~/ALPHAP/ultron/scripts/crack-launch.sh subhash both\n\n"
                + "Example - goal: checklink <url> (or: check this link <url>, is this link safe <url>, scan <url>)\n"
                + "shell.run | command=python3 ~/ALPHAP/ultron/scripts/checklink.py <url>\n\n"
                + "Example - goal: connect oppo (or: connect my oppo, oppo, open oppo)\n"
                + "shell.run | command=~/ALPHAP/ultron/scripts/pass.sh\n\n"
                + "Example - goal: what's on my screen (or: read the error on my screen, what does my screen say)\n"
                + "screen.read | question=What is currently shown on the screen? Read all visible text and describe it.\n\n"
                + "Example - goal: find my notes file and tell me what's in it\n"
                + "fs.find | name=notes\n"
                + "fs.read | path=${1}\n"
                + "ask | question=Tell the user what this says: ${2}\n\n"
                + "Rules:\n"
                + "- One step per line. Never put two tools on the same line.\n"
                + "- Line format: toolname | key=value | key=value\n"
                + "- Use only the argument names listed for that tool.\n"
                + "- A tool with no arguments is written as just its name.\n"
                + "- Steps are numbered from 1. To use an earlier step's output, write ${n}.\n"
                + "- When using web.fetch, ALWAYS include an 'about' argument describing what you're looking for on that page. It focuses the extraction.\n"
                + "- For any greeting, chat, or conversational message (hi, hey, how are you, thanks), use the ask tool with the user's message as the question. NEVER use echo.say for talking to the user.\n"
                + "- TRUTH OVER COMPLETENESS. Never invent facts. If you are not confident a specific detail (a name, date, number, or list item) is correct, do not make one up.\n"
                + "- For SPECIFIC factual lists, detailed data, statistics, or anything where being exactly right matters (e.g. 'list all 51 shakti peethas', 'members of X', 'exact figures'), do NOT answer from memory - search first: web.search, then web.fetch the top URL with an about argument, then ask to answer from the real content.\n"
                + "- For well-known general facts you are genuinely sure of (capital of France, what recursion is, how photosynthesis works), answer directly with ask - no search needed.\n"
                + "- If you don't know something and can't look it up, answer honestly that you're not certain rather than guessing. Admitting uncertainty is always better than a confident wrong answer.\n"
                + "- When answering from a fetched web page, EXTRACT only what the user asked for. Give the key points or the list cleanly. Never paste the whole page, menus, ads, or unrelated text. Be concise and organized.\n"
                + "- To run a security tool or ANY command inside Kali Linux (nmap, aircrack-ng, airodump-ng, tshark, gobuster, etc.), use shell.run with where=kali.\n"
                + "- To check if a link/URL is a scam or safe (goal has 'checklink', 'check this link', 'is this link safe', 'scan link'), run: shell.run | command=python3 ~/ALPHAP/ultron/scripts/checklink.py <url>  Pass the actual URL. This analyzes the link safely WITHOUT opening it.\n"
                + "- To crack a wifi password (goal starts with 'crack'), run: console.run | command=~/ALPHAP/ultron/scripts/vyom-crack.sh '<name>' <method> | title=wifi crack <name>  (method = wordlist, rules, hybrid, brute, or both). This runs in a live console INSIDE Vyom that you can type into (for the adapter/ENTER prompts). Do NOT use crack-launch.sh or where=kali.\n"
                + "- For the current time or date, always use clock.now, never ask.\n"
                + "- To locate a file by name, use fs.find with a plain name (no wildcards like *).\n"
                + "- To move or rename a file, use fs.move with from and to. To delete a file, use fs.delete with a path.\n"
                + "- To open a Mac app, use app.open with a name argument, e.g. name=Safari.\n"
                + "- To close/quit a Mac app, use app.close with a name argument, e.g. name=Spotify.\n"
                + "- To look at or read an image, use image.look with a path and a question.\n"
                + "- To DISPLAY/SHOW an existing photo or image file to the user (goal like 'show me my <photo>' or 'open <file>.jpg'), use photo.show with a query argument (the file name or path). This only previews an existing image; it does NOT generate or analyze it.\n"
                + "- To PLAY an existing local video file (goal like 'play <file>.mp4' or 'play my <video>'), use video.show with a query argument (the file name or path). Local mp4/mov/m4v only; NOT for YouTube or web URLs.\n"
                + "- To play or search YOUTUBE (a youtube.com/youtu.be URL, 'recent video of <channel>', or '<q> on youtube'), use youtube.play with a query argument (pass the whole request). It plays a URL directly, or shows a picker for a search.\n"
                + "- To read what is CURRENTLY ON THE SCREEN (goal mentions 'my screen', 'on screen', 'the error on my screen'), use screen.read with a question. It captures the screen and reads it. Do NOT use image.look for the live screen.\n"
                + "- To generate/create an image, use image.generate with a prompt (and optional quality=best or quality=quick).\n"
                + "- To save the answer from ask, use ${n} to reference it. Do not rewrite the answer yourself.\n"
                + "- Do not number your lines. Do not use $(...) or backticks.\n"
                + "- For shell.run, omit 'where' to run locally, where=docker for the container, where=kali for Kali Linux over SSH.\n"
                + "- Only reply NONE if the goal is genuinely impossible with these tools.\n"
                + errorNote
                + "\nGoal: " + goal + "\n";
    }

    static final java.util.Set<String> KNOWN_TOOLS = java.util.Set.of(
        "clock.now","fs.read","fs.write","fs.list","fs.find","fs.move","fs.delete",
        "ask","shell.run","app.open","app.close","web.search","web.fetch","disk.free","echo.say",
        "image.generate","image.look","screen.read","photo.show","video.show","youtube.play","console.run");

    static List<Step> parse(String reply) {
        StringBuilder alt = new StringBuilder();
        for (String t : KNOWN_TOOLS) alt.append(java.util.regex.Pattern.quote(t)).append("|");
        String toolAlt = alt.substring(0, alt.length() - 1);
        reply = reply.replaceAll("\\\\n(?=\\s*(" + toolAlt + ")\\b)", "\n");

        List<Step> steps = new ArrayList<>();
        for (String line : reply.split("\n")) {
            line = line.strip();
            line = line.replaceFirst("^\\s*\\d+[.)]\\s*", "").replaceFirst("^\\s*[-*]\\s*", "").strip();
            if (line.isEmpty() || line.startsWith("```") || line.equalsIgnoreCase("NONE")) continue;
            String[] parts = line.split("\\|");
            String tool = parts[0].strip();
            if (tool.isEmpty()) continue;
            Map<String, Object> args = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                String piece = parts[i].strip();
                int eq = piece.indexOf('=');
                if (eq <= 0) continue;
                String key = piece.substring(0, eq).strip();
                String val = piece.substring(eq + 1).strip().replace("\\n", "\n");
                args.put(key, val);
            }
            steps.add(new Step(tool, args));
        }
        return steps;
    }
}