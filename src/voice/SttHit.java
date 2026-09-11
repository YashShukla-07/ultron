/** One STT result with optional confidence 0..1 ({@code -1} = unknown). */
final class SttHit {
    final String text;
    final double conf;

    static final SttHit NONE = new SttHit("", -1);

    SttHit(String text, double conf) {
        this.text = text == null ? "" : text;
        this.conf = conf;
    }

    boolean blank() { return text.isBlank(); }

    boolean shaky() { return !blank() && conf >= 0 && conf < 0.42; }

    static SttHit of(String text) { return new SttHit(text == null ? "" : text, -1); }
}
