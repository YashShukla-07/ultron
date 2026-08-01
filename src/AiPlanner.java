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
            order.add("qwen2.5:14b");
        } else if (online) {
            order.add("__CLOUDS__");
            order.add("qwen2.5:14b");
        } else {
            order.add("qwen2.5:7b");
            order.add("qwen2.5:14b");
        }

        for (int m = 0; m < order.size(); m++) {
            String model = order.get(m);
            String errorNote = "";
            boolean isCloud = model.equals("__CLOUDS__");

            System.out.println("--- using: " + (isCloud ? "clouds" : model) + " ---");

            for (int attempt = 1; attempt <= 3; attempt++) {

                String prompt = buildPrompt(catalog, goal, errorNote);
                String reply = isCloud
                        ? router.askClouds(prompt, CloudPicker.order(goal))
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
                + conversation.forPrompt()
                + "Example - goal: save a poem to poem.txt\n"
                + "fs.write | path=poem.txt | content=Roses are red\\nviolets are blue\n\n"
                + "Example - goal: explain what a variable is\n"
                + "ask | question=What is a variable in programming?\n\n"
                + "Example - goal: list the 51 shakti peethas\n"
                + "ask | question=List all 51 Shakti Peethas with their locations and the body part of Sati associated with each. Give the full list plainly.\n\n"
                + "Example - goal: who won the world cup in 2011\n"
                + "ask | question=Who won the Cricket World Cup in 2011?\n\n"
                + "Example - goal: write or debug some code (no file mentioned)\n"
                + "ask | question=Write clean, correct code for this and briefly explain it: reverse a string in Python\n\n"
                + "Example - goal: get the latest news about X\n"
                + "web.search | query=X latest news\n"
                + "web.fetch | url=${1}\n"
                + "ask | question=Answer the user directly and conversationally. Do not mention sources or links. Just give the answer plainly: ${2}\n\n"
                + "Example - goal: find my notes file and tell me what's in it\n"
                + "Example - goal: generate an image of a sunset over mountains\n"
                + "image.generate | prompt=a beautiful sunset over mountains\n\n"
                + "Example - goal: make a high quality picture of a cat\n"
                + "image.generate | prompt=a photorealistic cat sitting in a garden | quality=best\n\n"
                + "Example - goal: look at my screenshot and tell me what it says\n"
                + "fs.find | name=screenshot\n"
                + "image.look | path=${1} | question=What does this image show? Read any text in it.\n\n"
                + "fs.find | name=notes\n"
                + "fs.read | path=${1}\n"
                + "ask | question=Tell the user what this says: ${2}\n\n"
                + "Rules:\n"
                + "- One step per line. Never put two tools on the same line.\n"
                + "- Line format: toolname | key=value | key=value\n"
                + "- Use only the argument names listed for that tool.\n"
                + "- A tool with no arguments is written as just its name.\n"
                + "- Steps are numbered from 1. To use an earlier step's output, write ${n}.\n"
                + "- IMPORTANT: For general knowledge, facts, lists, history, or explanations that you already know, use ONLY the ask tool and answer it yourself. Do NOT use web.search for things you know.\n"
                + "- For writing or debugging code when NO specific file is mentioned, use ONLY the ask tool. Do NOT use fs.find or fs.read unless the user names a file.\n"
                + "- ONLY use web.search for CURRENT or CHANGING info you cannot know: today's news, weather, prices, recent events. Then web.fetch the top URL and ask to answer plainly.\n"
                + "- When answering, reply plainly and conversationally like a friend. Never list links or mention sources unless asked.\n"
                + "- For the current time or date, always use clock.now, never ask.\n"
                + "- To locate a file by name, use fs.find with a plain name (no wildcards like *).\n"
                + "- To move or rename a file, use fs.move with from and to. To delete a file, use fs.delete with a path.\n"
                + "- To open a Mac app, use app.open with a name argument, e.g. name=Safari.\n"
                + "- To save the answer from ask, use ${n} to reference it. Do not rewrite the answer yourself.\n"
                + "- Do not number your lines. Do not use $(...) or backticks.\n"
                + "- For shell.run, omit 'where' to run locally. Only set where=docker to run inside the container.\n"
                + "- Only reply NONE if the goal is genuinely impossible with these tools.\n"
                + errorNote
                + "\nGoal: " + goal + "\n";
    }

    static final java.util.Set<String> KNOWN_TOOLS = java.util.Set.of(
        "clock.now","fs.read","fs.write","fs.list","fs.find","fs.move","fs.delete",
        "ask","shell.run","app.open","web.search","web.fetch","disk.free","echo.say",
        "image.generate","image.look");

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