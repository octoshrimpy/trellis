package dev.trellis.core;

import java.util.Map;
import java.util.HashMap;

/**
 * Replays encoded text the way the 26.3 client does: advances add up along a line, glyphs hang from the line
 * by their font's ascent, later glyphs cover earlier ones. The studio's preview and the tests use it, so they
 * show what was encoded and not what was meant.
 */
public final class Decoder {
    /** Receives the shapes in paint order; positions are relative to the layout. */
    public interface Target {
        void rect(int x, int y, int w, int h, int color);
        /** (x, y) is the top left of the glyph's cell. */
        void glyph(Font.Glyph glyph, int x, int y, int color, boolean shadow, boolean bold, boolean italic);
        void texture(Icons.Layer layer, int x, int y, int tint);
        void hit(int x, int y, int w, int h, int action, Object tooltip);
    }

    private Decoder() {}

    public static void replay(Encoder.Encoded e, Icons icons, Target t) {
        Map<Character, Icons.Layer> vanilla = new HashMap<>(), custom = new HashMap<>();
        for (Icons.Layer l : icons.textures(false)) vanilla.put(l.glyph(), l);
        for (Icons.Layer l : icons.textures(true)) custom.put(l.glyph(), l);
        for (int i = 0; i < e.lines().size(); i++) {
            int reach = i == e.lines().size() - 1 ? Encoder.REACH : 0, x = -reach, top = i * Encoder.GRID - Encoder.TOP;
            for (Encoder.Run r : e.lines().get(i)) {
                String font = r.font().substring(8);
                int y = font.equals("space") ? 0 : top + Integer.parseInt(font.substring(1));
                for (int k = 0; k < r.text().length(); ) {
                    int c = r.text().codePointAt(k);
                    k += Character.charCount(c);
                    if (c >= 0xE000 && c <= 0xE019) { int n = 1 << (c & 15); x += (c >= 0xE010 ? -n : n) + (r.bold() ? 1 : 0); continue; }
                    switch (font.charAt(0)) {
                        case 'r' -> {
                            boolean hit = c >= Encoder.HIT;
                            int h = hit ? c - Encoder.HIT >= 16 ? 32 : 8 : 1 << (c - Encoder.RECT >> 4), w = 1 << (c & 15);
                            if (hit) t.hit(x, y, w, h, r.action(), r.tooltip()); else t.rect(x, y, w, h, r.color());
                            x += w + 1;
                        }
                        case 't' -> {
                            Font.Glyph g = Font.glyph(c);
                            if (g != null) t.glyph(g, x, y, r.color(), r.shadow(), r.bold(), r.italic());
                            x += Font.advance(c, r.bold());
                        }
                        case 'g' -> {
                            Icons.Layer l = vanilla.get((char) c);
                            if (l == null) t.rect(x, y, 16, 16, r.color()); else t.texture(l, x, y, r.color());
                            x += 17;
                        }
                        default -> {
                            Icons.Layer l = (font.charAt(0) == 'c' ? custom : vanilla).get((char) c);
                            t.texture(l, x, y, r.color());
                            x += l.advance();
                        }
                    }
                }
            }
            if (x != e.width() + reach) throw new IllegalStateException("line " + i + " ends at " + x + ", not " + e.width());
        }
    }
}
