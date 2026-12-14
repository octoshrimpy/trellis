package dev.trellis.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Glyphs and metrics of the Trellis font. Widths follow the client's own rule for bitmap fonts: the
 * rightmost column that has a pixel, plus one column of spacing; bold adds one more pixel.
 */
public final class Font {
    private Font() {}

    /** Height of a text line, and of a glyph cell in the texture. */
    public static final int LINE = 10, CELL = FontData.CELL_HEIGHT, CELL_WIDTH = FontData.CELL_WIDTH;
    /** A text line starts this many pixels below the top of its glyph cells (accents reach above). */
    public static final int ABOVE = 2;
    public static final int SPACE = 4;
    /** Shown for characters the font doesn't have. */
    public static final int UNKNOWN = 0xE2FF;

    /** rows[y] bit x = pixel (x, y). */
    public record Glyph(int codepoint, int[] rows, int width) {}

    private static final Map<Integer, Glyph> GLYPHS = new LinkedHashMap<>();
    private static final Map<String, Integer> SYMBOLS = new LinkedHashMap<>();

    static {
        String d = FontData.GLYPHS;
        int step = 4 + CELL * 3;
        for (int i = 0; i < d.length(); i += step) {
            int cp = Integer.parseInt(d.substring(i, i + 4), 16);
            int[] rows = new int[CELL];
            for (int r = 0; r < CELL; r++) rows[r] = Integer.parseInt(d.substring(i + 4 + r * 3, i + 7 + r * 3), 16);
            add(cp, rows);
        }
        int[] box = new int[CELL];
        Arrays.fill(box, 3, 10, 0b10001);
        box[3] = box[9] = 0b11111;
        add(UNKNOWN, box);
        int n = 0;
        for (String s : FontData.SYMBOLS.split(" ")) SYMBOLS.put(s, 0xE200 + n++);
    }

    private static void add(int cp, int[] rows) {
        int all = 0;
        for (int r : rows) all |= r;
        GLYPHS.put(cp, new Glyph(cp, rows, 32 - Integer.numberOfLeadingZeros(all)));
    }

    public static Iterable<Glyph> glyphs() { return GLYPHS.values(); }

    public static Glyph glyph(int cp) { return GLYPHS.get(cp); }

    public static Iterable<String> symbolNames() { return SYMBOLS.keySet(); }

    /** The character of a widget symbol, or null. */
    public static String symbol(String name) {
        Integer cp = SYMBOLS.get(name);
        return cp == null ? null : new String(Character.toChars(cp));
    }

    public static boolean has(int cp) { return cp == ' ' || GLYPHS.containsKey(cp) && cp != UNKNOWN; }

    /** Text with everything the font can't draw replaced: odd spaces by a space, the rest by a box. */
    public static String clean(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i), n = Character.charCount(cp);
            int to = has(cp) || cp == '\n' ? cp : switch (cp) {
                case '\t', 0xA0, 0x202F, 0x2009 -> ' ';
                case 0x2018 -> '\'';
                case 0x201C, 0x201D -> '"';
                case 0x2013, 0x2212 -> '-';
                case 0x2022 -> 0xB7;
                case 0x200B, 0x200D, 0xFE0F, '\r' -> -1;
                default -> fallback(cp) ? cp : UNKNOWN;
            };
            if (to != cp && b == null) b = new StringBuilder(s.substring(0, i));
            if (b != null && to >= 0) b.appendCodePoint(to);
            i += n;
        }
        return b == null ? s : b.toString();
    }

    /** Width the client's own font is assumed to give a character Monogram lacks (emoji and the like), spacing included. */
    public static final int FALLBACK = 9;

    /** Characters the font doesn't have but the client's default font may: the pack's fonts hand those on to it. */
    public static boolean fallback(int cp) {
        return cp >= 0x80 && Character.isDefined(cp) && !Character.isISOControl(cp) && Character.getType(cp) != Character.PRIVATE_USE;
    }

    public static int advance(int cp, boolean bold) {
        int b = bold ? 1 : 0;
        if (cp == ' ') return SPACE + b;
        if (!GLYPHS.containsKey(cp) && fallback(cp)) return FALLBACK + b;
        Glyph g = GLYPHS.get(cp);
        return (g == null ? GLYPHS.get(UNKNOWN) : g).width + 1 + b;
    }

    /** Width of one line, without the spacing column after the last character. */
    public static int width(String s, boolean bold) {
        int w = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            w += advance(cp, bold);
            i += Character.charCount(cp);
        }
        return Math.max(0, w - 1);
    }

    /** A piece of text in one style; {@code color} is 0xRRGGBB. */
    public record Span(String text, int color, boolean bold, boolean italic) {
        public Span with(String t) { return new Span(t, color, bold, italic); }
    }

    public static int width(List<Span> line) {
        int w = 0;
        for (Span s : line) if (!s.text.isEmpty()) w += width(s.text, s.bold) + 1;
        return Math.max(0, w - 1);
    }

    /**
     * Breaks text into lines of at most {@code max} pixels. Breaks at spaces and line breaks; a word
     * that is longer than a line is split between characters.
     */
    public static List<List<Span>> wrap(List<Span> text, int max) {
        Wrapper w = new Wrapper(Math.max(1, max));
        for (Span s : text) {
            String t = s.text;
            int from = 0;
            for (int i = 0; i <= t.length(); i++) {
                char c = i < t.length() ? t.charAt(i) : 0;
                if (i < t.length() && c != ' ' && c != '\n') continue;
                if (i > from) w.word(s.with(t.substring(from, i)));
                if (i < t.length()) {
                    if (c == '\n') w.newline(); else w.space(s.with(" "));
                }
                from = i + 1;
            }
        }
        return w.finish();
    }

    private static final class Wrapper {
        final int max;
        final List<List<Span>> lines = new ArrayList<>();
        List<Span> line = new ArrayList<>(), spaces = new ArrayList<>(), word = new ArrayList<>();
        // all widths here include the spacing column, so they add up
        int lineW, spaceW, wordW;

        Wrapper(int max) { this.max = max + 1; }

        static int full(Span s) { return width(s.text, s.bold) + 1; }

        void word(Span s) { word.add(s); wordW += full(s); }

        void space(Span s) { flush(); spaces.add(s); spaceW += full(s); }

        void flush() {
            if (word.isEmpty()) return;
            if (lineW + spaceW + wordW > max) {
                if (lineW > 0) end(); else { spaces.clear(); spaceW = 0; }
            }
            if (wordW > max) split();
            else {
                for (Span s : spaces) add(s);
                for (Span s : word) add(s);
                lineW += spaceW + wordW;
            }
            spaces.clear(); spaceW = 0;
            word.clear(); wordW = 0;
        }

        private void split() {
            for (Span s : word) {
                int from = 0, w = lineW;
                for (int i = 0; i < s.text.length(); ) {
                    int cp = s.text.codePointAt(i), a = advance(cp, s.bold);
                    if (w + a > max && w > 0) {
                        if (i > from) add(s.with(s.text.substring(from, i)));
                        end();
                        from = i;
                        w = 0;
                    }
                    w += a;
                    i += Character.charCount(cp);
                }
                add(s.with(s.text.substring(from)));
                lineW = w;
            }
        }

        private void add(Span s) {
            Span last = line.isEmpty() ? null : line.get(line.size() - 1);
            if (last != null && last.color == s.color && last.bold == s.bold && last.italic == s.italic)
                line.set(line.size() - 1, s.with(last.text + s.text));
            else line.add(s);
        }

        /** Ends the line; spaces around the break disappear. */
        private void end() {
            lines.add(line);
            line = new ArrayList<>();
            lineW = 0;
            spaces.clear(); spaceW = 0;
        }

        void newline() { flush(); end(); }

        List<List<Span>> finish() { flush(); lines.add(line); return lines; }
    }

    /** Shortens one line to {@code max} pixels, ending in "…" when something was cut. */
    public static List<Span> ellipsize(List<Span> line, int max) {
        if (width(line) <= max) return line;
        List<Span> out = new ArrayList<>();
        int left = max;
        for (Span s : line) {
            int dots = advance(0x2026, s.bold), i = 0, w = 0;
            while (i < s.text.length()) {
                int cp = s.text.codePointAt(i), a = advance(cp, s.bold);
                if (w + a + dots - 1 > left) { out.add(s.with(s.text.substring(0, i) + "…")); return out; }
                w += a;
                i += Character.charCount(cp);
            }
            out.add(s);
            left -= w;
        }
        return out;
    }
}
