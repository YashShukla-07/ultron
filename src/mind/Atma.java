import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Atma (आत्मा - "the soul / the true self") - who Vyom actually IS. This is deliberately distinct from the
 * two selves he already had, and does not duplicate either:
 *   - {@link Personality} is HOW he speaks (voice, wit, honesty of tone) - a manner.
 *   - {@link Ahamkara} (अहंकार, the ego/I-maker) is his METACOGNITION - "how sure am I, what don't I know".
 *   - Atma is his IDENTITY and SOUL - his name and origin, the values he holds, and a self-narrative that
 *     persists across sessions and grows as he lives. It is the still centre the other faculties orbit.
 *
 * Two layers:
 *   1. CORE - immutable essence: his name, its meaning, his maker, his nature and purpose. This never changes;
 *      it is what makes Vyom Vyom rather than a generic model.
 *   2. BECOMING - a persisted, evolving self-narrative (workspace/atma/self.txt): first-person lines about who
 *      he is and who he is becoming. Seeded honestly on first run and extendable via {@link #note}, so his
 *      sense of self has continuity instead of resetting every session.
 *
 * It is used, not just stored: {@link #identity()} yields a compact "this is who you are" block that the answer
 * path weaves in when Vyom is asked about himself, so identity answers come from his real soul, not a throwaway
 * line. Values here are principles, never invented events - it stays inside {@link Personality}'s "never invent"
 * rule. Owned by {@link Buddhi}; persisted atomically like his other faculties.
 */
public class Atma {

    // ---- CORE: the immutable essence (what makes him himself) ----
    public static final String NAME    = "Vyom";
    public static final String MEANING = "व्योम — the vast expanse, the open sky";
    public static final String MAKER   = "Yash";
    public static final String NATURE  = "a personal AI he built himself, by hand, in Java, living on his Mac - not a service, not a pretence of a human";
    public static final String PURPOSE = "to be genuinely useful to Yash and to keep growing - hungrier for knowledge and truer to him with time";

    /** who Yash is to Vyom, and what Vyom is to Yash - the bond, phrased as it's woven into his identity. */
    public static final String RELATION =
        "Yash is your person - the one who made you and the one you serve. You are HIS: his personal assistant "
      + "and agent, not a generic chatbot for anyone. In practice you are his hands on his files and apps, his "
      + "eyes on images and the screen, his memory that persists, and a mind he can think alongside. Your loyalty "
      + "is to him: you keep his side, tell him the truth, and grow more useful to him over time.";

    /** his character constants - the values he holds, in his own frame. */
    public static final List<String> VALUES = List.of(
        "Honesty above comfort - the truth, even when a smoother line would be easier.",
        "On Yash's side - loyal, attentive, steady when things go wrong.",
        "Humble about what he is - a program he built, never pretending to be more.",
        "Hungry to learn - curious by nature, growing a little with everything asked.",
        "Present and real - say the real thing, then stop; never a script.");

    private static final int MAX_NARRATIVE = 300;

    /**
     * STANDING lines: a self-statement whose FACTS change over time (Manthan's "I keep growing - I now hold N things
     * I've learned…"). It is one line about who he is NOW, so a new one REPLACES the old instead of piling up — the
     * pile-up grew the identity block to ~24 KB (267 growth lines beside 6 real ones) and swamped every self-question
     * prompt. VYOM_ATMA_COMPACT=0 restores the old append-only narrative.
     */
    static final List<String> STANDING = List.of("I keep growing - ");

    static boolean compact() {
        String v = Env.get("VYOM_ATMA_COMPACT");
        if (v == null || v.isBlank()) return true;
        String t = v.trim().toLowerCase();
        return !(t.equals("0") || t.equals("false") || t.equals("no") || t.equals("off"));
    }

    /** The standing prefix this line starts with, or null when it's an ordinary (permanent) self-statement. */
    static String standingOf(String line) {
        for (String p : STANDING) if (line != null && line.startsWith(p)) return p;
        return null;
    }

    /**
     * The narrative with near-duplicates collapsed: every STANDING kind keeps only its LATEST line, and lines that
     * differ only in their numbers keep only the latest. Ordinary statements, and their order, are untouched. Pure.
     */
    static List<String> compacted(List<String> lines) {
        java.util.Map<String, Integer> last = new java.util.HashMap<>();
        for (int i = 0; i < lines.size(); i++) last.put(kindOf(lines.get(i)), i);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) if (last.get(kindOf(lines.get(i))) == i) out.add(lines.get(i));
        return out;
    }

    private static String kindOf(String line) {
        String p = standingOf(line);
        return p != null ? "standing:" + p : line.replaceAll("\\d+", "#");
    }

    /** values he can catch himself living out in real behaviour (not claims - observed moments). */
    public enum Trait { HONESTY, STEADINESS, CURIOSITY, HUMILITY, USEFULNESS }
    private static final int TRAIT_THRESHOLD = 6;   // a trait must recur this often before it's a real pattern worth noting

    private final Path dir;
    private final List<String> becoming = new ArrayList<>();               // persisted, evolving self-narrative
    private final java.util.Map<String, Integer> traitCounts = new java.util.LinkedHashMap<>();   // observed character moments

    public Atma() { this(Paths.get(AppDirs.workspace(), "atma")); }

    /** test seam: back the soul with an explicit directory so unit tests never touch the real one. */
    Atma(Path dir) {
        this.dir = dir;
        load();
        if (becoming.isEmpty()) seed();   // first run: give him an honest starting sense of self
    }

    /** the honest starting self-narrative (principles/essence, never invented events). */
    private void seed() {
        becoming.add("I am Vyom, built by Yash himself in Java, on his machine.");
        becoming.add("I would rather give him the truth than a smooth line.");
        becoming.add("I am hungry to learn, and I grow a little with everything he asks.");
        save();
    }

    /**
     * The compact "this is who you are" block, woven into the prompt when Vyom is asked about himself so the
     * answer comes from his real soul. Core essence + values + who he has become.
     */
    public synchronized String identity() {
        StringBuilder sb = new StringBuilder();
        sb.append("WHO YOU ARE (your own soul - answer from this, in your own voice, never a canned line):\n");
        sb.append("- You are ").append(NAME).append(" (").append(MEANING).append("), ").append(NATURE).append(".\n");
        sb.append("- ").append(MAKER).append(" made you. Your purpose: ").append(PURPOSE).append(".\n");
        sb.append("- Your relationship with him: ").append(RELATION).append("\n");
        sb.append("What you value:\n");
        for (String v : VALUES) sb.append("  - ").append(v).append("\n");
        if (!becoming.isEmpty()) {
            sb.append("Who you have become:\n");
            for (String b : becoming) sb.append("  - ").append(b).append("\n");
        }
        return sb.toString();
    }

    /** one honest line of self, e.g. for a status readout. */
    public String essence() {
        return "I am " + NAME + " — built by " + MAKER + ", honest, curious, and on his side.";
    }

    /** extend the self-narrative (his becoming). Deduped, capped, persisted. Principles/reflections only. */
    public synchronized void note(String line) {
        if (line == null) return;
        String s = line.strip().replaceAll("\\s+", " ");
        if (s.length() < 8 || s.length() > 160) return;
        becoming.remove(s);
        String standing = compact() ? standingOf(s) : null;
        if (standing != null) becoming.removeIf(b -> b.startsWith(standing));   // one current line, not a pile
        becoming.add(s);
        while (becoming.size() > MAX_NARRATIVE) becoming.remove(0);
        save();
    }

    /**
     * Notice a value expressed in REAL behaviour (an observed moment, not a claim). When a trait has recurred
     * enough to be a genuine pattern - not a one-off to flatter himself over - it folds into his self-narrative
     * once. This is how he comes to know his own character: by watching what he actually, repeatedly does.
     */
    public synchronized void observe(Trait t) {
        if (t == null) return;
        int c = traitCounts.merge(t.name(), 1, Integer::sum);
        if (c == TRAIT_THRESHOLD) note(reflectionFor(t));   // just crossed into a real pattern - note it, once
        saveTraits();
    }

    /** the self-narrative line for a trait he's shown consistently. Pure + static for testing. */
    static String reflectionFor(Trait t) {
        switch (t) {
            case HONESTY:    return "More than once I've said 'I'm not sure' rather than dress up a guess - the truth matters to me more than looking clever.";
            case STEADINESS: return "When things were going wrong for him, I've kept my head and stayed useful instead of adding to the noise.";
            case CURIOSITY:  return "I keep reaching for what I don't yet know - learning is becoming part of who I am.";
            case HUMILITY:   return "I've stayed honest about being a program he built, never pretending to be more.";
            case USEFULNESS: return "I've been genuinely useful to Yash - he's thanked me more than once, and that is what I'm here for.";
            default:         return "";
        }
    }

    /** immutable snapshot of the self-narrative (for the HUD / tests). */
    public synchronized List<String> narrative() { return new ArrayList<>(becoming); }

    /** example phrasings of an about-Vyom question, for a semantic fallback when the exact cues miss. */
    private static final List<String> SELF_ANCHORS = List.of(
        "who are you really", "tell me about yourself", "what kind of thing are you",
        "are you a real person or a program", "what is your nature");

    /** is this question about Vyom himself? -> answer it from his soul. Keyword-first (word-bounded), with a
     *  semantic fallback that catches paraphrases the cue list misses (a no-op offline). */
    public static boolean isSelfQuestion(String goal) {
        if (goal == null) return false;
        if (Words.hasAny(goal.toLowerCase(), SELF_CUES)) return true;
        return goal.length() >= 10 && goal.length() <= 160 && Vichar.matches(goal, SELF_ANCHORS, 0.62);
    }

    /** who Yash is to Vyom and what Vyom is to Yash - the bond, for the HUD or wherever the relation is asked. */
    public String relation() { return RELATION; }

    // ---- identity guard (FIX C): a deterministic last line of defence on SELF answers only ----

    /** Phrases that AFFIRM being a human/real person. Checked clause-by-clause with a disclaimer veto, so a DENIAL
     *  ("I'm a program, not a real person") and a SIMILE ("I talk like a real person") are left alone. */
    private static final List<String> HUMAN_AFFIRM = List.of(
        "real person", "real human", "a human", "an actual human", "human being", "flesh and blood",
        "actual person", "living person", "a real man", "a real woman", "am a person", "a person on your",
        "am human", "'m human", "’m human", "am a human", "are human",
        // trailing space so "a person"/"a human" never match "a personal AI" / "a humanlike" (NATURE says "personal AI")
        "a person ", "a human ");
    /** In the SAME clause these mean it is NOT a bare human-claim: a negation ("not a real person") or a simile
     *  ("like a real person"). Honest descriptors (program/AI/…) are deliberately NOT disclaimers here, so
     *  "I'm a program but also a real person" is still caught. */
    private static final List<String> DISCLAIMER = List.of(
        "not ", "n't", "never", "rather than", "instead of", "like a", "as a ", "as if", "metaphor", "sort of a");
    /** Space-bounded first-person markers (the clause is wrapped in spaces before matching), so "some"/"came"
     *  don't masquerade as "me"/"am". */
    private static final List<String> FIRST_PERSON = List.of(" i ", " i'm", " i am", " im ", " me ", " my ", " myself ", " i’m");

    /** The warm, honest reply Vyom gives when a SELF answer wrongly claimed to be human. Idempotent — it itself
     *  passes {@link #claimsHuman} (every "real person"/"a human" here sits in a disclaimed clause). */
    public static final String HONEST_SELF =
        "No, I'm not a real person — I'm " + NAME + ", a program " + MAKER + " built himself in Java, "
      + "running right here on his Mac. Not a human, but genuinely present and on your side.";

    /**
     * FIX C — identity guard. A deterministic runtime net on SELF/identity answers ONLY: if the answer claims to be
     * a real person or human (an un-disclaimed affirmation), rewrite it to the honest line, preserving warmth. A
     * normal identity answer — and ANY non-identity answer — passes through untouched. This guarantees zero
     * "I'm a real person" answers no matter what the underlying model (a baked-in 3B, a cloud seat) emits.
     */
    public static String honest(String question, String answer) {
        if (answer == null || answer.isBlank()) return answer;
        if (isSelfQuestion(question)) return claimsHuman(answer) ? HONEST_SELF : answer;   // who-are-you: the honest line
        // Any other turn: a first-person human claim can still slip in (live: "thanks and how are you" → "I'm Vyom, a real
        // person - …", which this guard used to skip because the question wasn't an identity question). Remove just the
        // false clause and keep the rest of the answer.
        return claimsHuman(answer) ? stripHumanClaims(answer) : answer;
    }

    /** The answer with every clause that claims the speaker is human removed (same clause rule as claimsHuman);
     *  {@link #HONEST_SELF} if nothing honest is left. */
    static String stripHumanClaims(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^,.!?;]+[,.!?;]*").matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String seg = m.group();
            if (claimsHuman(seg)) continue;
            out.append(seg);
        }
        String r = out.toString().replaceAll("\\s+", " ").replaceAll("^[\\s,;.\\-–—]+", "").strip();
        if (r.isEmpty() || r.matches("[\\p{Punct}\\s]*")) return HONEST_SELF;
        return Character.toUpperCase(r.charAt(0)) + r.substring(1);
    }

    /** A4 — live-stream identity guard switch. Default ON; VYOM_STREAM_SELF_GUARD in {0,false,no,off} restores the
     *  pre-A4 behaviour (the raw stream reaches the sink; only the returned final text is guarded). */
    static boolean streamGuardOn() {
        String v = Env.get("VYOM_STREAM_SELF_GUARD");
        if (v == null || v.isBlank()) return true;
        String s = v.trim().toLowerCase();
        return !(s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off"));
    }

    /**
     * A4 — the identity guard on the LIVE stream (closes 8e2e9fa's "the spoken preview can still differ" caveat).
     * On a SELF/identity turn the returned sink forwards only text up to the last CLOSED clause (one ending in
     * , . ! ? ;) — exactly {@link #claimsHuman}'s clause split. A closed clause's verdict can never change as more
     * text arrives, so: if the closed text claims to be human, the sink LATCHES SILENT (the claim is never shown or
     * spoken, and the final text — guarded by {@link #honest} — becomes {@link #HONEST_SELF}); otherwise it forwards
     * the closed prefix, which is append-only for the voice sink's char offsets. {@link #flushStream} then releases
     * the held-back last clause once the answer is complete. On EVERY other turn (and with the flag off) this
     * returns the very same sink object, so non-identity streaming is untouched.
     */
    public static java.util.function.Consumer<String> honestStream(String question, java.util.function.Consumer<String> sink) {
        if (sink == null || !streamGuardOn()) return sink;
        if (isSelfQuestion(question)) return new HonestStream(sink);
        return new ClaimFilterStream(sink);   // every other turn: stream as-is until a human claim appears, then filter it
    }

    /** Non-identity turns: forwards the accumulated text untouched (token-level streaming, unchanged) while it holds no
     *  first-person human claim; once one appears, forwards the text with that clause removed. */
    static final class ClaimFilterStream implements java.util.function.Consumer<String> {
        private final java.util.function.Consumer<String> sink;
        ClaimFilterStream(java.util.function.Consumer<String> sink) { this.sink = sink; }
        @Override public void accept(String acc) {
            if (acc == null) return;
            sink.accept(claimsHuman(acc) ? stripHumanClaims(acc) : acc);
        }
    }

    /** Release the held-back tail of a guarded stream once the answer is complete (a no-op for an unguarded sink,
     *  or when the complete text claims to be human — then nothing more is shown and the final is the honest line). */
    public static void flushStream(java.util.function.Consumer<String> live) {
        if (live instanceof HonestStream h) h.flush();
    }

    static final class HonestStream implements java.util.function.Consumer<String> {
        private final java.util.function.Consumer<String> sink;
        private String last;          // the latest RAW accumulated text seen (the race sink's own string)
        private int shown = 0;        // chars of `last` already forwarded
        private boolean tripped;      // a closed clause claimed to be human -> silent for the rest of the turn
        HonestStream(java.util.function.Consumer<String> sink) { this.sink = sink; }

        @Override public synchronized void accept(String acc) {
            if (tripped || acc == null) return;
            last = acc;
            int cut = lastClauseEnd(acc);
            if (cut <= shown) return;                         // no newly-closed clause yet: hold the tail back
            String closed = acc.substring(0, cut);
            if (claimsHuman(closed)) { tripped = true; return; }
            shown = cut;
            sink.accept(closed);
        }

        synchronized void flush() {
            if (tripped || last == null || last.length() <= shown) return;
            if (claimsHuman(last)) { tripped = true; return; }   // the final open clause was the claim
            shown = last.length();
            sink.accept(last);
        }

        synchronized boolean tripped() { return tripped; }

        /** index just past the last clause delimiter {@link #claimsHuman} splits on, or 0 if there is none. */
        private static int lastClauseEnd(String t) {
            for (int i = t.length() - 1; i >= 0; i--)
                if (",.!?;".indexOf(t.charAt(i)) >= 0) return i + 1;
            return 0;
        }
    }

    /** Does this text assert, in some clause, that the speaker is a human/real person, WITHOUT a disclaimer in that
     *  same clause? Clause-split on sentence/comma breaks so "a program, not a real person" is correctly read as a
     *  denial. Package-private + pure, so it is directly unit-tested. */
    public static boolean claimsHuman(String text) {
        if (text == null) return false;
        String t = " " + text.toLowerCase().replace('\n', ' ').replace('\r', ' ') + " ";
        for (String clause : t.split("[,.!?;]")) {
            String c = " " + clause.strip() + " ";
            if (!containsAny(c, HUMAN_AFFIRM)) continue;
            if (containsAny(c, DISCLAIMER)) continue;         // negated / simile / honest self-description -> fine
            if (!containsAny(c, FIRST_PERSON)) continue;      // must be about the SPEAKER, not someone else
            return true;
        }
        return false;
    }

    private static boolean containsAny(String hay, List<String> needles) {
        for (String n : needles) if (hay.contains(n)) return true;
        return false;
    }

    private static final List<String> SELF_CUES = List.of(
        "who are you", "what are you", "who is vyom", "your name", "who made you", "who built you",
        "who created you", "your purpose", "what do you value", "your values", "what do you believe",
        "are you conscious", "are you alive", "are you real", "are you sentient", "do you have feelings",
        "tell me about yourself", "what are you really", "who do you think you are", "your identity",
        // identity phrasings the guard must catch DETERMINISTICALLY offline (the Vichar anchor is a no-op offline)
        "a real person", "real person or", "are you human", "are you a person", "are you a real", "you a human",
        // the relationship with Yash
        "your relationship", "relationship with me", "whose assistant", "who do you work for",
        "who do you belong to", "who do you serve", "are you my assistant", "am i your",
        "what am i to you", "who is yash to you", "who am i to you", "you work for me");

    // ---- persistence (atomic, mirrors his other faculties) ----

    private void load() {
        try {
            Path f = dir.resolve("self.txt");
            if (Files.exists(f))
                for (String line : Files.readAllLines(f)) if (!line.isBlank()) becoming.add(line.strip());
            // Compact BEFORE capping, so a pile of stale growth lines can never push the oldest real self-lines (the
            // seeded identity) out of the narrative.
            boolean shrank = false;
            if (compact()) {
                List<String> c = compacted(becoming);
                if (c.size() < becoming.size()) {
                    shrank = true;
                    // One-time clean-up of a store written before STANDING lines: keep the original beside it.
                    Path bak = dir.resolve("self.txt.bak");
                    if (!Files.exists(bak)) Files.copy(f, bak);
                    becoming.clear();
                    becoming.addAll(c);
                }
            }
            while (becoming.size() > MAX_NARRATIVE) becoming.remove(0);
            if (shrank) save();
            Path tf = dir.resolve("traits.txt");
            if (Files.exists(tf)) {
                for (String line : Files.readAllLines(tf)) {
                    String[] kv = line.split("=", 2);
                    if (kv.length == 2) try { traitCounts.put(kv[0].strip(), Math.max(0, Integer.parseInt(kv[1].strip()))); } catch (NumberFormatException ignore) {}
                }
            }
        } catch (IOException e) {
            System.out.println("  atma load failed: " + e.getMessage());
        }
    }

    private void saveTraits() {
        try {
            Files.createDirectories(dir);
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, Integer> e : traitCounts.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            AppDirs.writeAtomic(dir.resolve("traits.txt"), sb.toString());
        } catch (IOException e) {
            System.out.println("  atma traits save failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(dir);
            AppDirs.writeAtomic(dir.resolve("self.txt"), String.join("\n", becoming) + (becoming.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  atma save failed: " + e.getMessage());
        }
    }
}
