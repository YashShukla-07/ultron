import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VaaniLex - wake / barge-in / echo language for the voice module.
 * Pure string logic so Tests can pin it without a mic or a model.
 */
public final class VaaniLex {

    private static final Pattern WAKE = Pattern.compile(
            "(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom|vium|bium)");
    private static final Pattern WAKE_STRIP = Pattern.compile(
            "^(hey\\s+|ok\\s+|okay\\s+)?(vyom|viom|vayom|vyaom|byom|beyom|vium|bium)[\\s,\\.!]*");
    private static final Pattern INTERRUPT = Pattern.compile(
            "\\b(stop|wait|cancel|enough|quiet|silence|shut up|hold on|never mind|nvm)\\b");
    private static final Pattern BACKCHANNEL = Pattern.compile(
            "^(yeah|yep|yes|ok|okay|right|sure|got it|uh\\s*-?huh|mm[\\s-]?h+m+|mhm|uhuh|alright)[.!?\\s]*$");

    public enum Barge { IGNORE, DUCK, STOP, SPEECH }

    private VaaniLex() {}

    /** index of the wake word if it starts the utterance (first 14 chars), else -1. */
    public static int wakeIndex(String t) {
        if (t == null || t.isBlank()) return -1;
        Matcher m = WAKE.matcher(t.toLowerCase(Locale.ROOT).strip());
        if (!m.find()) return -1;
        return m.start() <= 14 ? m.start() : -1;
    }

    /** strip a leading "hey vyom" (and misspellings) from a transcript. */
    public static String stripWake(String t) {
        if (t == null) return "";
        return WAKE_STRIP.matcher(t.toLowerCase(Locale.ROOT).strip()).replaceFirst("").strip();
    }

    /** barge-in: user is cutting Vyom off. */
    public static boolean isInterrupt(String t) {
        if (t == null || t.isBlank()) return false;
        String s = t.toLowerCase(Locale.ROOT).strip();
        if (INTERRUPT.matcher(s).find()) return true;
        int i = wakeIndex(s);
        if (i < 0) return false;
        String rest = stripWake(s);
        return rest.isEmpty() || INTERRUPT.matcher(rest).find();
    }

    /** acknowledgements while Vyom talks — duck only, do not flush TTS. */
    public static boolean isBackchannel(String t) {
        if (t == null || t.isBlank()) return false;
        String s = t.toLowerCase(Locale.ROOT).strip().replaceAll("[^a-z\\s'-]", "");
        s = s.replaceAll("\\s+", " ").strip();
        if (s.isEmpty() || s.split(" ").length > 4) return false;
        return BACKCHANNEL.matcher(s).matches();
    }

    /** cough / lip-smack / "ah" — not a turn, not a backchannel. */
    public static boolean isNoiseBurst(String t) {
        if (t == null || t.isBlank()) return true;
        String s = t.toLowerCase(Locale.ROOT).replaceAll("[^a-z'\\s]", " ").replaceAll("\\s+", " ").strip();
        if (s.isEmpty()) return true;
        String[] w = s.split(" ");
        if (w.length > 2) return false;
        if (isInterrupt(s) || isBackchannel(s)) return false;
        if (w.length == 1 && (w[0].equals("no") || w[0].equals("nah") || w[0].equals("nope")))
            return false;
        if (w.length == 1 && w[0].length() <= 3) return true;   // ah, um, huh, eh
        return false;
    }

    /**
     * What to do with mic text while TTS is playing.
     * IGNORE = echo/noise (resume if parked). DUCK = backchannel. STOP = cut speech.
     * SPEECH = a real new utterance.
     */
    public static Barge classifyBarge(String heard, String spoken) {
        if (heard == null || heard.isBlank()) return Barge.IGNORE;
        if (isEcho(heard, spoken)) return Barge.IGNORE;
        if (isInterrupt(heard)) return Barge.STOP;
        if (isBackchannel(heard)) return Barge.DUCK;
        if (isNoiseBurst(heard)) return Barge.IGNORE;
        return Barge.SPEECH;
    }

    /** words the listener would have heard given playback fraction 0..1 of a clause. */
    public static String wordPrefix(String text, double frac) {
        if (text == null || text.isBlank()) return "";
        if (frac >= 0.98) return text.strip();
        if (frac <= 0.02) return "";
        String[] w = text.strip().split("\\s+");
        int n = Math.max(1, (int) Math.ceil(w.length * Math.min(1.0, frac)));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, w.length); i++) {
            if (i > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    /** unheard tail of a clause given the same playback fraction as {@link #wordPrefix}. */
    public static String wordSuffix(String text, double frac) {
        if (text == null || text.isBlank()) return "";
        if (frac >= 0.98) return "";
        if (frac <= 0.02) return text.strip();
        String[] w = text.strip().split("\\s+");
        int n = Math.max(1, (int) Math.ceil(w.length * Math.min(1.0, frac)));
        n = Math.min(n, w.length);
        if (n >= w.length) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = n; i < w.length; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    /**
     * S2S-style barge: the user talked over a live reply. Same turn, not a new chat.
     */
    public static String continueTurn(String heardPlayed, String user) {
        String u = user == null ? "" : user.strip();
        String h = heardPlayed == null ? "" : heardPlayed.strip();
        if (u.isEmpty()) return "";
        if (h.isEmpty()) return u;
        return "The user talked over you mid-reply. You had already said aloud: \"" + h
                + "\". They said: \"" + u + "\". Treat this as a correction or continuation of "
                + "the SAME turn. Do what they want now; do not restart unless they changed the task.";
    }

    /** pick a command transcript: accurate pass wins if it is at least as complete. */
    public static String preferTranscript(String stream, String accurate) {
        if (accurate == null || accurate.isBlank()) return stream == null ? "" : stream.strip();
        if (stream == null || stream.isBlank()) return accurate.strip();
        String a = accurate.strip(), s = stream.strip();
        if (a.equalsIgnoreCase(s)) return a;
        if (a.length() >= s.length() - 4) return a;
        return mergeStream(s, a);
    }

    /** growing streaming STT: keep the longer, don't shrink on a worse partial. */
    public static String mergeStream(String prev, String next) {
        if (next == null || next.isBlank()) return prev == null ? "" : prev.strip();
        String b = next.strip();
        if (prev == null || prev.isBlank()) return b;
        String a = prev.strip();
        String al = a.toLowerCase(Locale.ROOT), bl = b.toLowerCase(Locale.ROOT);
        if (bl.startsWith(al) || (bl.contains(al) && bl.length() >= al.length())) return b;
        if (al.startsWith(bl)) return a;
        return (a + " " + b).replaceAll("\\s+", " ").strip();
    }

    /**
     * Echo of Vyom's own TTS (no AEC): the mic heard a chunk of what we just said.
     * Token overlap against {@code spoken}; short hears that are almost a subset count.
     */
    public static boolean isEcho(String heard, String spoken) {
        if (heard == null || spoken == null || heard.isBlank() || spoken.isBlank()) return false;
        String h = heard.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
        String s = spoken.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
        if (h.length() < 4) return false;
        if (s.contains(h) || (h.contains(s) && h.length() < s.length() + 8)) return true;
        String[] hw = h.split(" "), sw = s.split(" ");
        if (hw.length == 0) return false;
        int hit = 0;
        for (String w : hw) {
            if (w.length() < 3) continue;
            for (String x : sw) if (w.equals(x)) { hit++; break; }
        }
        int meaningful = 0;
        for (String w : hw) if (w.length() >= 3) meaningful++;
        return meaningful > 0 && hit >= Math.max(2, (int) Math.ceil(meaningful * 0.7));
    }

    /** verbs / question words / corrections that mark speech aimed at Vyom rather than the room. */
    private static final Set<String> DIRECTIVE = Set.of(
            "open", "close", "play", "pause", "stop", "search", "find", "show", "run",
            "write", "read", "list", "go", "set", "make", "create", "delete", "remind",
            "call", "send", "tell", "turn", "add", "check",
            "what", "what's", "whats", "where", "who", "when", "why", "how", "which",
            "actually", "instead", "no", "nah", "nope", "don't", "dont", "undo", "again");

    /**
     * Follow-up without a wake word. {@code addressed} is true after “hey vyom” / while
     * a turn is running. Otherwise only command-like or corrective phrases count, so
     * a hot session does not ingest room chatter.
     */
    public static boolean sessionFollowup(String t, boolean addressed) {
        if (t == null || t.isBlank() || isNoiseBurst(t) || isBackchannel(t)) return false;
        if (isInterrupt(t) || wakeIndex(t) >= 0) return true;
        String s = t.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9'\\s]", " ").replaceAll("\\s+", " ").strip();
        String[] w = s.isEmpty() ? new String[0] : s.split(" ");
        if (w.length == 0) return false;
        boolean directive = false;
        for (String tok : w) if (DIRECTIVE.contains(tok)) { directive = true; break; }
        // Explicitly addressed: the user is mid-conversation, so take any real phrase.
        // A bare single word is still ambiguous unless it is directive.
        if (addressed) return directive || w.length >= 2;
        // Only the session is warm - nobody said "vyom". Length is no evidence here
        // (room chatter is usually long), so require something aimed at us.
        return directive;
    }

    /**
     * Hindi written in the English alphabet ("haan sir, main dekh raha hoon").
     *
     * Vyom answers Hinglish in Latin script, so script detection alone cannot see it - and an
     * English voice reading it phonetically is what makes Vyom sound foreign to his own reply.
     * The Kokoro daemon transliterates Hinglish back to Devanagari and has native Hindi voices,
     * but only when the request says lang=hi. This is how we know to say so.
     *
     * Matching is by marker word, not by letters: STRONG words have no English meaning and one
     * is enough; COMMON words carry the grammar but collide with English ("main", "hai", "to"),
     * so those need company before they count.
     */
    private static final Set<String> HINGLISH_STRONG = Set.of(
            "hoon", "hun", "hain", "nahi", "nahin", "kyun", "kyon", "theek", "thik",
            "mujhe", "tujhe", "tumhe", "bahut", "bohot", "accha", "acha", "haan",
            "yaar", "kaise", "kaisa", "kaisi", "matlab", "samajh", "thoda", "zyada",
            "batao", "chalo", "kuchh", "aapka", "tumhara", "hogaya", "kijiye",
            "bilkul", "abhi", "phir", "lekin", "magar", "jaldi", "sirf", "waapas");
    private static final Set<String> HINGLISH_COMMON = Set.of(
            "hai", "main", "mein", "aap", "tum", "kya", "raha", "rahi", "rahe",
            "karo", "karna", "kiya", "karta", "karte", "karti", "bhai", "sab",
            "kuch", "yeh", "woh", "mera", "meri", "mere", "tera", "teri",
            "hum", "humara", "hamara", "liye", "diya", "gaya", "tha", "thi",
            "hoga", "hogi", "jab", "tab", "kab", "yahan", "wahan", "bhi", "toh");

    /** true when the text reads as romanized Hindi rather than English. */
    public static boolean isHinglish(String t) {
        if (t == null || t.isBlank()) return false;
        int strong = 0, common = 0;
        for (String raw : t.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (raw.isEmpty()) continue;
            if (HINGLISH_STRONG.contains(raw)) strong++;
            else if (HINGLISH_COMMON.contains(raw)) common++;
        }
        // One unmistakable word carries a short reply ("haan"); otherwise the grammar words
        // have to agree with each other, so a stray English "main" or "to" cannot trip it.
        return strong >= 1 || common >= 2;
    }

    /**
     * The language a reply is written in, as a two-letter code, or null for plain English.
     *
     * Script is the signal. It is decided per reply, not per word, so one borrowed word cannot
     * flip a sentence - the winning script has to carry at least a fifth of the letters.
     * Romanized Hindi has no script of its own, so {@link #isHinglish} answers for it.
     */
    public static String language(String t) {
        if (t == null || t.isBlank()) return null;
        int deva = 0, han = 0, kana = 0, hangul = 0, arab = 0, cyr = 0, hebr = 0, thai = 0, letters = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            letters++;
            Character.UnicodeScript sc;
            try { sc = Character.UnicodeScript.of(cp); } catch (Exception e) { continue; }
            switch (sc) {
                case DEVANAGARI -> deva++;
                case HAN        -> han++;
                case HIRAGANA, KATAKANA -> kana++;
                case HANGUL     -> hangul++;
                case ARABIC     -> arab++;
                case CYRILLIC   -> cyr++;
                case HEBREW     -> hebr++;
                case THAI       -> thai++;
                default -> { }
            }
        }
        if (letters == 0) return null;
        int need = Math.max(1, letters / 5);
        // Japanese first: its text mixes kana with Han, so any kana settles it.
        if (kana   >= need) return "ja";
        if (deva   >= need) return "hi";
        if (hangul >= need) return "ko";
        if (han    >= need) return "zh";
        if (arab   >= need) return "ar";
        if (cyr    >= need) return "ru";
        if (hebr   >= need) return "he";
        if (thai   >= need) return "th";
        return isHinglish(t) ? "hi" : null;
    }
}
