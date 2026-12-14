package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** {@code lines.get(i)} starts 9·i pixels down and is {@code width} wide; the last one reaches {@link #REACH} further to both sides. */
    public record Encoded(List<List<Run>> lines, int width, int height) {}

    /**
     * Pixel rows the pack has fonts for, and the empty rows above a layout. The client refuses glyphs that
     * reach higher than they are tall, so a 1 px line can't be drawn in the first six rows.
     */
    public static final int ROWS = 400, TOP = 6, GRID = 9;
    /** Tallest layout that can be drawn. */
    public static final int MAX_HEIGHT = ROWS - TOP;

    /**
     * The client draws a white 1 px outline around a message that was clicked, this far outside the layout (on the
     * left, right and top). It can't be turned off, but text covers it, so a frame of our own goes on the same pixels.
     */
    public static final int MARGIN = 10;

    /**
     * The client sizes a message by breaking its text once more, at the width of its longest line. A shape at the
     * right edge takes the pen past that for a moment, and the message would count as a line taller. So the last line
     * is longer; as lines are centred, what is on it stays in place.
     */
    public static final int REACH = 6;

    private final List<Line> lines = new ArrayList<>();
    private int grid = GRID;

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

    public static Encoded encode(List<Prim> prims, int width, int height) { return encode(prims, width, height, -1, -1, null); }

    /**
     * @param border color of the frame around the layout, -1 for none
     * @param block  texture the frame is made of, or null for a plain line
     */
    public static Encoded encode(List<Prim> prims, int width, int height, int border, int background, Icons.Layer block) {
        Encoder e = new Encoder();
        boolean glass = border >= 0 && block != null;
        int below = border < 0 ? 0 : glass ? 6 : 4; // keeps the frame's lower edge away from the content
        e.line(Math.max(glass ? 2 : 0, (Math.min(height, MAX_HEIGHT) + TOP + below + GRID - 1) / GRID - 1));
        if (border >= 0) {
            // the message ends 4 px below its last line
            int bottom = e.lines.size() * GRID - TOP + 4;
            if (glass) e.glass(width, bottom, border, background, block);
            else {
                e.frame(-MARGIN, width + MARGIN, bottom, border);
                e.frame(1 - MARGIN, width + MARGIN - 1, bottom - 1, background);
            }
        }
        e.lines.get(e.lines.size() - 1).x = -REACH; // where its pen starts
        boolean[] hidden = hidden(prims);
        for (int i = 0; i < prims.size(); i++) {
            if (hidden[i]) continue;
            switch (prims.get(i)) {
                case Prim.Rect r -> e.rect(r);
                case Prim.Hit h -> e.hit(h);
                case Prim.Text t -> e.text(t, 0);
                case Prim.Icon p -> e.icon(p, 0, p.icon().layers());
            }
        }
        return e.finish(width);
    }

    private void text(Prim.Text t, int up) {
        if (t.y() < 0 || t.y() + t.h() > MAX_HEIGHT || t.span().text().isEmpty()) return;
        int y = t.y() + TOP - Font.ABOVE - up;
        Line l = line(y / grid);
        Font.Span s = t.span();
        l.move(t.x());
        l.draw(new Run("trellis:t" + y % grid, s.text(), s.color(), t.shadow(), s.bold(), s.italic(), -1, null), Font.width(s.text(), s.bold()) + 1);
    }

    private void icon(Prim.Icon p, int up, List<Icons.Layer> parts) {
        if (p.y() < 0 || p.y() + p.h() > MAX_HEIGHT) return;
        int y = p.y() + TOP - up;
        Line l = line(y / grid);
        for (Icons.Layer k : parts) {
            l.move(p.x() + (p.w() - k.width()) / 2);
            l.draw(new Run((k.custom() ? "trellis:c" : "trellis:i") + y % grid, String.valueOf(k.glyph()), k.tint(), false, false, false, -1, null), k.advance());
        }
    }

    private Encoded finish(int width) {
        List<List<Run>> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            l.move(i == lines.size() - 1 ? width + REACH : width);
            out.add(List.copyOf(l.runs));
        }
        return new Encoded(out, width, lines.size() * grid);
    }

    /** Lines of text in the world are this far apart, not {@link #GRID}. */
    public static final int WORLD_GRID = 10;

    /**
     * One flat sheet of a layout in the world.
     *
     * @param group number of the click area in the layout's parts that this moves with, or -1
     * @param depth 0 for the sheet at the back
     * @param down  pixels the whole sheet has to be moved down
     */
    public record Sheet(int group, int depth, int down, Encoded text) {}

    /**
     * Splits a layout into sheets for text in the world. Characters there have a real depth, and flicker when they
     * share it with others; so things that overlap are on different sheets. What lies in a click area gets sheets of
     * its own, so that it can move. The click areas themselves are left out.
     */
    public static List<Sheet> sheets(List<Prim> prims, int width, int height) {
        Map<Key, Encoder> sheets = new LinkedHashMap<>();
        int[] next = new int[prims.size()]; // the first depth in front of each
        int last = (Math.min(height, MAX_HEIGHT) + TOP + WORLD_GRID - 1) / WORLD_GRID - 1;
        for (int i = 0; i < next.length; i++) {
            Prim p = prims.get(i);
            if (p instanceof Prim.Hit || covered(prims, i)) continue;
            int depth = 0, group = group(prims, p);
            for (int k = 0; k < i; k++) if (next[k] > depth && prims.get(k).overlaps(p)) depth = next[k];
            next[i] = depth + 1;
            switch (p) {
                case Prim.Rect r -> sheet(sheets, new Key(group, depth, 0), last).rect(r);
                case Prim.Text t -> {
                    int down = down(t.y() + TOP - Font.ABOVE);
                    sheet(sheets, new Key(group, depth, down), last).text(t, down);
                }
                case Prim.Icon c -> {
                    int down = down(c.y() + TOP);
                    for (Icons.Layer part : c.icon().layers()) sheet(sheets, new Key(group, depth++, down), last).icon(c, down, List.of(part));
                    next[i] = Math.max(next[i], depth);
                }
                case Prim.Hit h -> {}
            }
        }
        List<Sheet> out = new ArrayList<>();
        sheets.forEach((k, e) -> out.add(new Sheet(k.group, k.depth, k.down, e.finish(width))));
        return out;
    }

    /** The pack has fonts for offsets 0 to 8; offset 9 is 8 on a sheet that is moved. */
    private static int down(int y) { return y % WORLD_GRID == GRID ? 1 : 0; }

    private record Key(int group, int depth, int down) {}

    /** Whether a later rectangle hides something: rectangles only as a whole, the rest as soon as it lies on them. */
    private static boolean covered(List<Prim> prims, int i) {
        Prim p = prims.get(i);
        for (int k = i + 1; k < prims.size(); k++)
            if (prims.get(k) instanceof Prim.Rect r && (p instanceof Prim.Rect ? r.contains(p) : r.overlaps(p))) return true;
        return false;
    }

    /** The color that fills most of a click area, or -1 when it has no face of its own and so can't come forward. */
    public static int face(List<Prim> prims, Prim.Hit h) {
        int c = -1;
        if (h.action() >= 0) for (Prim x : prims) if (x instanceof Prim.Rect q && h.contains(q) && 2 * q.w() * q.h() > h.w() * h.h()) c = q.color();
        return c;
    }

    /** The smallest clickable area with a face around something, or -1. */
    private static int group(List<Prim> prims, Prim p) {
        int best = -1;
        for (int i = 0; i < prims.size(); i++)
            if (prims.get(i) instanceof Prim.Hit h && h.contains(p)
                && (best < 0 || h.w() * h.h() < prims.get(best).w() * prims.get(best).h()) && face(prims, h) >= 0) best = i;
        return best;
    }

    private static Encoder sheet(Map<Key, Encoder> all, Key key, int last) {
        return all.computeIfAbsent(key, k -> {
            Encoder e = new Encoder();
            e.grid = WORLD_GRID;
            e.line(last).x = -REACH;
            return e;
        });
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

    /** A filled rectangle from (x, x) that starts above the first line, where only the 16 px high pieces can be drawn. */
    private void frame(int x, int to, int bottom, int color) {
        int c = Math.min(MAX[4], log(to - x)), pw = 1 << c;
        for (int at = x; at < to; at += pw) piece(Math.min(at, to - pw), x, (char) (RECT + 4 * 16 + c), pw, color, -1, null);
        fill(x, 0, to - x, bottom, color);
    }

    /** Size of a block in a frame, of which only the outer part shows, and the empty pixels between frame and layout. */
    private static final int BLOCK = 16;
    static final int GAP = 2;

    /** The rows that blocks of a frame start in: one below the other from the top, and one at the lower edge. */
    static java.util.SortedSet<Integer> blockRows() {
        var out = new java.util.TreeSet<Integer>();
        for (int y = TOP - MARGIN + 1; y < ROWS; y += BLOCK) out.add(y);
        for (int n = 3; n <= (ROWS + 6 + GRID - 1) / GRID; n++) out.add(n * GRID + 4 - 1 - BLOCK);
        return out;
    }

    /** A raised frame of see-through blocks: light from the top left, so lit edges there and dark ones opposite. */
    private void glass(int width, int bottom, int border, int background, Icons.Layer block) {
        int light = mix(border, 0xFFFFFF, 45), dark = mix(border, 0, 60), under = mix(border, 0, 45), out = 1 - MARGIN, right = width + MARGIN;
        frame(-MARGIN, right, bottom, light);
        frame(out, right, bottom, dark);
        frame(out, right - 1, bottom - 1, under); // shines through
        int x1 = right - 1 - BLOCK, y1 = bottom - 1 - BLOCK;
        for (int y = out; ; y = Math.min(y + BLOCK, y1)) {
            for (int x = out; ; x = y == out || y == y1 ? Math.min(x + BLOCK, x1) : x1) {
                // the last ones lie on others, which must not shine through
                if (x == x1 || y == y1) block(x, y, (char) (RECT + 4 * 16 + 4), under);
                block(x, y, block.glyph(), block.tint());
                if (x == x1) break;
            }
            if (y == y1) break;
        }
        int end = bottom - MARGIN + GAP;
        frame(-GAP - 1, width + GAP + 1, end + 1, light);
        frame(-GAP - 1, width + GAP, end, dark);
        frame(-GAP, width + GAP, end, background);
    }

    private void block(int x, int y, char glyph, int color) {
        Line l = line(0);
        l.move(x);
        l.draw(new Run("trellis:g" + (y + TOP), String.valueOf(glyph), color, false, false, false, -1, null), BLOCK + 1);
    }

    private static int mix(int a, int b, int percent) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= ((a >> s & 255) * (100 - percent) + (b >> s & 255) * percent) / 100 << s;
        return out;
    }

    private void rect(Prim.Rect r) {
        int x0 = Math.max(0, r.x()), y0 = Math.max(0, r.y());
        int w = r.x() + r.w() - x0, h = Math.min(r.y() + r.h(), MAX_HEIGHT) - y0;
        if (w > 0 && h > 0) fill(x0, y0, w, h, r.color());
    }

    private void fill(int x0, int y0, int w, int h, int color) {
        int wide = log(w), k = Math.min(6, log(h));
        while (MIN[k] > wide) k--;
        int c = Math.min(MAX[k], wide), pw = 1 << c, ph = 1 << k;
        for (int y = 0; y < h; y += ph) {
            int py = Math.min(y, h - ph);
            for (int x = 0; x < w; x += pw) piece(x0 + Math.min(x, w - pw), y0 + py, (char) (RECT + k * 16 + c), pw, color, -1, null);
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
