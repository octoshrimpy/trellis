package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a finished layout into the text of one dialog message.
 *
 * <p>Sideways movement uses characters that are only an advance, forwards or backwards. Rectangles and
 * click areas all sit on the first text line, in paint order, in fonts that hang lower by whole pixels
 * ({@code trellis:r<y>}). Text and icons sit on the 9 px line they fall into, in one of nine fonts for the
 * rest ({@code trellis:t<0-8>}), so the client needs few copies of the larger textures. As those lines are
 * drawn after the first one, text an opaque rectangle should hide is left out instead.
 */
public final class Encoder {
    /** Text in one style. {@code color} -1 = none; {@code action} -1 = not clickable. */
    public record Run(String font, String text, int color, boolean shadow, boolean bold, boolean italic, int action, Object tooltip) {
        boolean plain() { return !bold && action < 0 && tooltip == null; }
    }

    /** {@code lines.get(i)} starts 9·i pixels down; every line is exactly {@code width} wide. */
    public record Encoded(List<List<Run>> lines, int width, int height) {}

    /**
     * Pixel rows the pack has fonts for, and the empty rows above a layout. The client refuses glyphs that
     * reach higher than they are tall, so a 1 px line can't be drawn in the first six rows.
     */
    public static final int ROWS = 400, TOP = 6, GRID = 9;
    /** Tallest layout that can be drawn. */
    public static final int MAX_HEIGHT = ROWS - TOP;

    private final List<Line> lines = new ArrayList<>();

    private static final class Line {
        final List<Run> runs = new ArrayList<>();
        int x;

        void move(int to) {
            if (to == x) return;
            String s = space(to - x);
            x = to;
            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && last.plain()) runs.set(runs.size() - 1, with(last, last.text + s));
            else runs.add(new Run("trellis:space", s, -1, false, false, false, -1, null));
        }

        void draw(Run r, int advance) {
            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && last.font.equals(r.font) && last.color == r.color && last.shadow == r.shadow && last.bold == r.bold
                && last.italic == r.italic && last.action == r.action && last.tooltip == r.tooltip)
                runs.set(runs.size() - 1, with(last, last.text + r.text));
            else runs.add(r);
            x += advance;
        }

        static Run with(Run r, String t) { return new Run(r.font, t, r.color, r.shadow, r.bold, r.italic, r.action, r.tooltip); }
    }

    /** Characters that move the pen by {@code px}, which may be negative. */
    public static String space(int px) {
        StringBuilder b = new StringBuilder();
        int base = px < 0 ? 0xE010 : 0xE000, n = Math.abs(px);
        for (; n >= 1024; n -= 512) b.append((char) (base + 9));
        for (int k = 9; k >= 0; k--) if ((n >> k & 1) != 0) b.append((char) (base + k));
        return b.toString();
    }

    private Line line(int i) {
        while (lines.size() <= i) lines.add(new Line());
        return lines.get(i);
    }

    public static Encoded encode(List<Prim> prims, int width, int height) {
        Encoder e = new Encoder();
        e.line(Math.max(0, (Math.min(height, MAX_HEIGHT) + TOP + GRID - 1) / GRID - 1));
        boolean[] hidden = hidden(prims);
        for (int i = 0; i < prims.size(); i++) {
            if (hidden[i]) continue;
            switch (prims.get(i)) {
                case Prim.Rect r -> e.rect(r);
                case Prim.Hit h -> e.hit(h);
                case Prim.Text t -> {
                    if (t.y() < 0 || t.y() + t.h() > MAX_HEIGHT || t.span().text().isEmpty()) continue;
                    int y = t.y() + TOP - Font.ABOVE;
                    Line l = e.line(y / GRID);
                    Font.Span s = t.span();
                    l.move(t.x());
                    l.draw(new Run("trellis:t" + y % GRID, s.text(), s.color(), t.shadow(), s.bold(), s.italic(), -1, null), Font.width(s.text(), s.bold()) + 1);
                }
                case Prim.Icon p -> {
                    int y = p.y() + TOP;
                    if (p.y() < 0 || p.y() + p.h() > MAX_HEIGHT) continue;
                    Line l = e.line(y / GRID);
                    for (Icons.Layer k : p.icon().layers()) {
                        l.move(p.x() + (p.w() - k.width()) / 2);
                        l.draw(new Run((k.custom() ? "trellis:c" : "trellis:i") + y % GRID, String.valueOf(k.glyph()), k.tint(), false, false, false, -1, null), k.advance());
                    }
                }
            }
        }
        List<List<Run>> out = new ArrayList<>();
        for (Line l : e.lines) { l.move(width); out.add(List.copyOf(l.runs)); }
        return new Encoded(out, width, e.lines.size() * GRID);
    }

    /** Text and icons that a later rectangle lies on. */
    private static boolean[] hidden(List<Prim> prims) {
        boolean[] out = new boolean[prims.size()];
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < prims.size(); i++) {
            Prim p = prims.get(i);
            if (p instanceof Prim.Text || p instanceof Prim.Icon) seen.add(i);
            else if (p instanceof Prim.Rect && !seen.isEmpty())
                seen.removeIf(k -> { if (!prims.get(k).overlaps(p)) return false; out[k] = true; return true; });
        }
        return out;
    }

    // ---- rectangles ----

    /** Narrowest and widest piece (as powers of two) the pack has for pieces 1, 2, 4 … 64 px high. */
    static final int[] MIN = {0, 0, 0, 0, 1, 2, 3}, MAX = {7, 6, 6, 6, 6, 7, 7};
    static final char RECT = '', HIT = '';

    private void rect(Prim.Rect r) {
        int x0 = Math.max(0, r.x()), y0 = Math.max(0, r.y());
        int w = r.x() + r.w() - x0, h = Math.min(r.y() + r.h(), MAX_HEIGHT) - y0;
        if (w <= 0 || h <= 0) return;
        int wide = log(w), k = Math.min(6, log(h));
        while (MIN[k] > wide) k--;
        int c = Math.min(MAX[k], wide), pw = 1 << c, ph = 1 << k;
        for (int y = 0; y < h; y += ph) {
            int py = Math.min(y, h - ph);
            for (int x = 0; x < w; x += pw) piece(x0 + Math.min(x, w - pw), y0 + py, (char) (RECT + k * 16 + c), pw, r.color(), -1, null);
        }
    }

    /** Click areas are at least 8 × 8 px; that is also the smallest size that is pleasant to hit. */
    private void hit(Prim.Hit r) {
        int w = Math.max(8, r.w()), h = Math.max(8, r.h());
        if (r.x() < 0 || r.y() < 0 || r.y() + h > MAX_HEIGHT) return;
        int k = h >= 32 && w >= 32 ? 1 : 0, ph = k == 1 ? 32 : 8, c = Math.min(7, log(w)), pw = 1 << c;
        for (int y = 0; y < h; y += ph) {
            int py = Math.min(y, h - ph);
            for (int x = 0; x < w; x += pw) piece(r.x() + Math.min(x, w - pw), r.y() + py, (char) (HIT + k * 16 + c), pw, -1, r.action(), r.tooltip());
        }
    }

    private void piece(int x, int y, char glyph, int w, int color, int action, Object tooltip) {
        Line l = line(0);
        l.move(x);
        l.draw(new Run("trellis:r" + (y + TOP), String.valueOf(glyph), color, false, false, false, action, tooltip), w + 1);
    }

    private static int log(int v) { return 31 - Integer.numberOfLeadingZeros(v); }
}
