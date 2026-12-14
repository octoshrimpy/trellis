package dev.trellis.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class LayoutTest {
    static final Icons ICONS = load();

    static Icons load() {
        try (var in = LayoutTest.class.getResourceAsStream("/vanilla-icons.txt")) { return Icons.parse(new String(in.readAllBytes())); }
        catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static Session session(String yaml) {
        Problems p = new Problems("t");
        Session s = new Session(Layout.parse(yaml, p), () -> ICONS);
        assertEquals(List.of(), p.list());
        return s;
    }

    static Box find(Box b, String id) {
        if (id.equals(b.id)) return b;
        for (Box c : b.children) { Box f = find(c, id); if (f != null) return f; }
        return null;
    }

    static void at(Frame f, String id, int x, int y, int w, int h) {
        Box b = find(f.root(), id);
        assertNotNull(b, id);
        assertEquals(List.of(x, y, w, h), List.of(b.x, b.y, b.w, b.h), id);
    }

    @Test void measuresLikeTheClient() {
        assertEquals(5, Font.width("A", false));
        assertEquals(1, Font.width("|", false));
        assertEquals(5 + 1 + 4 + 1 + 5 - 1, Font.width("A A", false) );
        assertEquals(Font.width("Hello", false) + 5, Font.width("Hello", true));
        assertEquals(0, Font.width("", false));
        assertEquals("漢", Font.clean("漢")); // handed to the client's own font
        assertEquals(new String(Character.toChars(Font.UNKNOWN)), Font.clean("\u0001"));
        assertEquals("a b'c", Font.clean("a\u00A0b\u2019c".replace('\u2019', '\u2018')));
    }

    @Test void wraps() {
        Font.Span s = new Font.Span("one two  three\n\nfour", 0, false, false);
        List<String> l = new ArrayList<>();
        for (var line : Font.wrap(List.of(s), Font.width("one two", false))) l.add(line.stream().map(Font.Span::text).reduce("", String::concat));
        assertEquals(List.of("one two", "three", "", "four"), l);
        var split = Font.wrap(List.of(new Font.Span("a", 1, false, false), new Font.Span("bcdefghijkl mn", 2, true, false)), 20);
        for (var line : split) assertTrue(Font.width(line) <= 20);
        assertEquals("abcdefghijklmn", split.stream().flatMap(List::stream).map(Font.Span::text).reduce("", String::concat).replace(" ", ""));
        Random r = new Random(3);
        for (int i = 0; i < 2000; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(60); k > 0; k--) b.append(" abiWM—\n".charAt(r.nextInt(8)));
            int max = 10 + r.nextInt(100);
            for (var line : Font.wrap(List.of(new Font.Span(b.toString(), 0, r.nextBoolean(), false)), max)) assertTrue(Font.width(line) <= max);
        }
    }

    @Test void spaceGlyphsAddUp() {
        for (int n = -2500; n <= 2500; n++) {
            int sum = 0;
            for (char c : Encoder.space(n).toCharArray()) sum += (c >= 0xE010 ? -1 : 1) << (c & 15);
            assertEquals(n, sum);
        }
    }

    @Test void rowsShareSpace() {
        Frame f = session("width: 200\nbody:\n- row:\n  - {card: [], id: a, width: 50}\n  - {card: [], id: b, width: fill}\n  - {card: [], id: c, width: fill, grow: 2}\n  gap: 10\n  id: r").render();
        at(f, "a", 0, 0, 50, 12); at(f, "b", 60, 0, 43, 12); at(f, "c", 113, 0, 87, 12);
    }

    @Test void percentMinMaxMargin() {
        Frame f = session("width: 200\nbody:\n- row:\n  - {card: [], id: a, width: 25%}\n  - {card: [], id: b, width: fill, maxWidth: 40}\n  - {card: [], id: c, width: fill, margin: [2, 5]}\n  gap: 0\n  align: start").render();
        at(f, "a", 0, 0, 47, 12); at(f, "b", 47, 0, 40, 12); at(f, "c", 92, 2, 103, 12);
    }

    @Test void justifyAndAlign() {
        Frame f = session("width: 100\nbody:\n- row:\n  - {icon: apple, id: a}\n  - {icon: apple, id: b}\n  - {spacer: 1, id: s, height: 30}\n  justify: between\n  gap: 0\n- column:\n  - {icon: apple, id: c}\n  align: end").render();
        at(f, "a", 0, 7, 16, 16); at(f, "s", 99, 0, 1, 30); at(f, "c", 84, 38, 16, 16);
    }

    @Test void gridSpans() {
        Frame f = session("width: 320\nbody:\n- grid: 3\n  gap: 10\n  children:\n  - {card: [], id: a, columnSpan: 2, height: 20}\n  - {card: [], id: b, rowSpan: 2, height: 70}\n  - {card: [], id: c, height: 20}\n  - {card: [], id: d, height: 10}\n  - {card: [], id: e}").render();
        at(f, "a", 0, 0, 210, 20); at(f, "b", 220, 0, 100, 70); at(f, "c", 0, 30, 100, 20); at(f, "d", 110, 30, 100, 10); at(f, "e", 0, 80, 100, 12);
        f = session("width: 300\nbody:\n- grid: [40, auto, fill]\n  gap: 0\n  children: [{card: [], id: a}, {icon: apple, id: b}, {card: [], id: c}]").render();
        at(f, "a", 0, 0, 40, 16); at(f, "b", 40, 0, 16, 16); at(f, "c", 56, 0, 244, 16);
    }

    @Test void fillHeightStackWrapCanvas() {
        Frame f = session("width: 100\nbody:\n- column:\n  - {card: [], id: a}\n  - {card: [], id: b, height: fill}\n  height: 60\n  gap: 0").render();
        at(f, "b", 0, 12, 100, 48);
        f = session("width: 100\nbody:\n- wrap:\n  - {card: [], width: 40, id: a}\n  - {card: [], width: 40, id: b}\n  - {card: [], width: 40, id: c}\n  gap: 5").render();
        at(f, "b", 45, 0, 40, 12); at(f, "c", 0, 17, 40, 12);
        f = session("width: 100\nbody:\n- canvas:\n  - {card: [], width: 10, x: 7, y: 9, id: a}\n  - {card: [], width: 10, x: 50, y: 30, id: b}\n- {divider: , id: d}").render();
        at(f, "a", 7, 9, 10, 12); at(f, "d", 0, 50, 100, 1);
        f = session("width: 100\nbody:\n- stack:\n  - {card: [], height: 40, id: a}\n  - {icon: apple, id: b}\n  align: center\n  justify: center").render();
        at(f, "b", 42, 12, 16, 16);
    }

    @Test void overflowIsReported() {
        Frame f = session("width: 100\nbody:\n- row:\n  - {card: [], width: 80, id: a}\n  - {card: [], width: 80, id: b}").render();
        assertTrue(f.problems().toString().contains("is 66 px wider than the space it has"), f.problems().toString());
        f = session("width: 100\nbody:\n- repeat: 60\n  children: [{button: x}]").render();
        assertTrue(f.problems().toString().contains("px high; the most that can be drawn"), f.problems().toString());
        f.encode();
    }

    @Test void textShrinksAndEllipsizes() {
        Frame f = session("width: 100\nbody:\n- row:\n  - {text: 'a long text that has to wrap somewhere', id: t}\n  - {button: OK, id: b}").render();
        Box t = find(f.root(), "t"), b = find(f.root(), "b");
        assertEquals(100, b.x + b.w);
        assertTrue(t.lines.size() > 2);
        f = session("width: 60\nbody:\n- {text: 'a long text that has to wrap', maxLines: 1, id: t}").render();
        t = find(f.root(), "t");
        assertEquals(1, t.lines.size());
        assertTrue(t.lines.get(0).getLast().text().endsWith("…"));
    }

    /** What the encoder writes has to come out of the decoder as the shapes that went in. */
    static int[] painted(List<Prim> prims, int w, int h) {
        int[] px = new int[w * h];
        Prim[] top = new Prim[w * h];
        for (Prim p : prims) if (p instanceof Prim.Rect r) fill(px, w, h, r.x(), r.y(), r.w(), r.h(), r.color());
        return px;
    }

    static void fill(int[] px, int w, int h, int x, int y, int rw, int rh, int c) {
        for (int j = Math.max(0, y); j < Math.min(h, y + rh); j++) for (int i = Math.max(0, x); i < Math.min(w, x + rw); i++) px[j * w + i] = c + 1;
    }

    @Test void encodingIsExact() {
        Random r = new Random(4);
        for (int n = 0; n < 300; n++) {
            int w = 320, h = 200;
            List<Prim> prims = new ArrayList<>();
            List<List<Object>> texts = new ArrayList<>(), hits = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                int x = r.nextInt(300), y = r.nextInt(190);
                switch (r.nextInt(4)) {
                    case 0 -> { Prim p = new Prim.Text(x, y, new Font.Span("Abc j", i, r.nextBoolean(), false), true); if (y <= h - 10) { prims.add(p); texts.add(List.of(x, y - 2, i)); } }
                    case 1 -> { if (y <= h - 16) { prims.add(new Prim.Icon(x, y, ICONS.get("apple"))); texts.add(List.of(x, y, 0xFFFFFF)); } }
                    case 2 -> { int a = 8 + r.nextInt(w - x > 8 ? w - x - 7 : 1), b = 8 + r.nextInt(Math.max(1, h - y - 7)); prims.add(new Prim.Hit(x, y, a, b, i, null)); hits.add(List.of(x, y, a, b, i)); }
                    default -> { Prim.Rect p = new Prim.Rect(x, y, 1 + r.nextInt(w - x), 1 + r.nextInt(h - y), r.nextInt(0xFFFFFF)); prims.add(0, p); }
                }
            }
            int[] got = new int[w * h];
            Map<Integer, int[]> area = new HashMap<>();
            Set<List<Object>> seen = new HashSet<>();
            Decoder.replay(Encoder.encode(prims, w, h), ICONS, new Decoder.Target() {
                boolean first;
                public void rect(int x, int y, int a, int b, int c) { fill(got, w, h, x, y, a, b, c); }
                public void glyph(Font.Glyph g, int x, int y, int c, boolean s, boolean b, boolean i) { if (g.codepoint() == 'A') seen.add(List.of(x, y, c)); }
                public void texture(Icons.Layer l, int x, int y, int tint) { seen.add(List.of(x, y, tint)); }
                public void hit(int x, int y, int a, int b, int action, Object t) {
                    int[] z = area.computeIfAbsent(action, k -> new int[] {x, y, x + a, y + b});
                    z[0] = Math.min(z[0], x); z[1] = Math.min(z[1], y); z[2] = Math.max(z[2], x + a); z[3] = Math.max(z[3], y + b);
                }
            });
            assertLinesStay(Encoder.encode(prims, w, h));
            assertArrayEquals(painted(prims, w, h), got);
            assertEquals(new HashSet<>(texts), seen);
            for (List<Object> z : hits) { int[] a = area.get((int) z.get(4)); assertEquals(z.subList(0, 4), List.of(a[0], a[1], a[2] - a[0], a[3] - a[1])); }
        }
    }

    @Test void rectanglesHideWhatIsBelow() {
        List<Prim> p = List.of(new Prim.Text(10, 10, new Font.Span("below", 1, false, false), true), new Prim.Rect(0, 5, 50, 20, 5), new Prim.Text(10, 10, new Font.Span("above", 2, false, false), true));
        StringBuilder b = new StringBuilder();
        for (var l : Encoder.encode(p, 100, 40).lines()) for (var r : l) if (r.font().startsWith("trellis:t")) b.append(r.text());
        assertEquals("above", b.toString().replaceAll("[\uE000-\uE019]", ""));
    }

    @Test void packHasEveryFontTheEncoderUses() {
        Map<String, byte[]> pack = Pack.build(ICONS, Map.of(), true);
        for (var e : pack.entrySet()) if (e.getKey().endsWith(".json")) {
            Map<String, Object> m = Values.map(Source.parse(new String(e.getValue()).replace("\\u0000", "")));
            for (Object o : Values.list(m.get("providers"))) {
                Map<String, Object> q = Values.map(o);
                if (!"bitmap".equals(q.get("type"))) continue;
                // the client throws a whole font away when one ascent is larger than its height
                assertTrue(((Number) q.get("ascent")).intValue() <= ((Number) q.get("height")).intValue(), e.getKey() + " " + q.get("file"));
                String f = q.get("file").toString();
                if (f.startsWith("trellis:")) assertTrue(pack.containsKey("assets/trellis/textures/" + f.substring(8)), f);
            }
        }
        for (int y = Encoder.TOP; y < Encoder.ROWS; y++) assertTrue(pack.containsKey("assets/trellis/font/r" + y + ".json"));
        for (int y = 0; y < 9; y++) assertTrue(pack.containsKey("assets/trellis/font/t" + y + ".json") && pack.containsKey("assets/trellis/font/i" + y + ".json"));
    }

    /**
     * Breaks the text as the client does, at the message's width and again at that of the longest line: the first is
     * what it draws, the second is how tall it thinks the message is. Neither may find more lines than there are.
     */
    static void assertLinesStay(Encoder.Encoded e) {
        int longest = 0;
        for (int limit : new int[] {e.width() + NativeText.SLACK - 8, -1}) {
            if (limit < 0) limit = longest;
            for (int i = 0; i < e.lines().size(); i++) {
                int x = 0;
                boolean any = false;
                for (Encoder.Run r : e.lines().get(i)) for (int k = 0; k < r.text().length(); k++) {
                    int c = r.text().charAt(k), w = advance(r, c);
                    x += w;
                    assertFalse(any && x > limit, "line " + i + " of " + e.lines().size() + " breaks at " + x + ", limit " + limit);
                    any |= w != 0;
                }
                longest = Math.max(longest, x);
            }
        }
    }

    private static int advance(Encoder.Run r, int c) {
        if (c >= 0xE000 && c <= 0xE019) return ((c >= 0xE010 ? -1 : 1) << (c & 15)) + (r.bold() ? 1 : 0);
        return switch (r.font().charAt(8)) {
            case 'g' -> 17;
            case 'r' -> (1 << (c & 15)) + 1;
            case 't' -> Font.advance(c, r.bold());
            default -> ICONS.textures(r.font().charAt(8) == 'c').stream().filter(l -> l.glyph() == c).findFirst().orElseThrow().advance();
        };
    }

    /** The frame has to lie on every pixel of the client's focus outline: one around (lines · 9 + 8) × (width + 20). */
    @Test void frameCoversTheFocusOutline() {
        for (int w : new int[] {40, 41, 320, 333, 1000}) for (int h : new int[] {1, 12, 100, 101, 107, Encoder.MAX_HEIGHT}) {
            Encoder.Encoded e = Encoder.encode(List.of(), w, h, 0x112233, 0x445566, null);
            int left = -NativeText.SLACK / 2, right = w + NativeText.SLACK / 2, top = -Encoder.TOP - 4, bottom = e.lines().size() * 9 - Encoder.TOP + 4, W = right - left, H = bottom - top;
            int[] got = new int[W * H];
            Decoder.replay(e, ICONS, new Decoder.Target() {
                public void rect(int x, int y, int a, int b, int c) {
                    assertTrue(x >= left && y >= top && x + a <= right && y + b <= bottom, "outside the message, where the client would cut it off");
                    for (int j = y; j < y + b; j++) for (int i = x; i < x + a; i++) got[(j - top) * W + i - left] = c;
                }
                public void glyph(Font.Glyph g, int x, int y, int c, boolean s, boolean b, boolean i) {}
                public void texture(Icons.Layer l, int x, int y, int tint) {}
                public void hit(int x, int y, int a, int b, int action, Object t) {}
            });
            for (int j = 0; j < H; j++) for (int i = 0; i < W; i++)
                assertEquals(i == 0 || j == 0 || i == W - 1 || j == H - 1 ? 0x112233 : 0x445566, got[j * W + i], w + "x" + h + " at " + i + "," + j);
            assertLinesStay(e);
            assertTrue(bottom >= Math.min(h, Encoder.MAX_HEIGHT) + 7);
        }
    }

    /** A frame of blocks covers the same pixels, stays off the layout, and its last blocks don't shine through each other. */
    @Test void blockFrames() {
        Icons.Layer glass = ICONS.get("red_stained_glass").layers().get(0);
        for (int w : new int[] {40, 41, 240, 333, 1000}) for (int h : new int[] {1, 12, 27, 100, 101, 107, Encoder.MAX_HEIGHT}) {
            Encoder.Encoded e = Encoder.encode(List.of(), w, h, 0x808080, 0x445566, glass);
            int left = -10, right = w + 10, top = -10, bottom = e.lines().size() * 9 - 2, W = right - left;
            int[] got = new int[W * (bottom - top)], panes = new int[got.length];
            Decoder.replay(e, ICONS, new Decoder.Target() {
                void put(int x, int y, int a, int b, int c) {
                    assertTrue(x >= left && y >= top && x + a <= right && y + b <= bottom, "outside the message");
                    for (int j = y; j < y + b; j++) for (int i = x; i < x + a; i++) { int k = (j - top) * W + i - left; got[k] = c; panes[k] = c < 0 ? panes[k] + 1 : 0; }
                }
                public void rect(int x, int y, int a, int b, int c) { put(x, y, a, b, c); }
                public void texture(Icons.Layer l, int x, int y, int tint) { assertEquals(glass, l); put(x, y, 16, 16, -1); }
                public void glyph(Font.Glyph g, int x, int y, int c, boolean s, boolean b, boolean i) {}
                public void hit(int x, int y, int a, int b, int action, Object t) {}
            });
            for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) {
                int c = got[(y - top) * W + x - left], edge = Math.min(Math.min(x - left, right - 1 - x), Math.min(y - top, bottom - 1 - y));
                String at = w + "x" + h + " at " + x + "," + y;
                if (edge > 0 && edge < 7) { assertEquals(-1, c, at); assertEquals(1, panes[(y - top) * W + x - left], at); }
                else if (edge > 7) assertEquals(0x445566, c, at);
                else assertTrue(c == 0xB9B9B9 || c == 0x333333, at + " " + Integer.toHexString(c));
            }
            assertLinesStay(e);
            assertTrue(bottom - 10 >= Math.min(h, Encoder.MAX_HEIGHT), w + "x" + h);
        }
        Problems p = new Problems("");
        assertNotNull(new Session(Layout.parse("tokens: {frameBlock: 'minecraft:ice'}\nbody: []", p), () -> ICONS).render().block());
        assertFalse(p.hasErrors());
        assertTrue(new Session(Layout.parse("tokens: {frameBlock: dirt}\nbody: []", p), () -> ICONS).render().problems().toString().contains("frame block"));
    }

    /** Every icon of a server looks the same on its sheet as on its own, and there are far fewer textures. */
    @Test void sheetsKeepEveryPixel() throws Exception {
        Icons icons = new Icons();
        Map<String, IconFinder.Image> pixels = new HashMap<>();
        Random r = new Random(1);
        int[][] sizes = {{16, 16, 1, 16}, {32, 32, 1, 16}, {16, 64, 4, 16}, {9, 20, 1, 20}, {256, 256, 1, 256}, {128, 128, 1, 16}};
        for (int n = 0; n < 700; n++) {
            int[] z = sizes[n < 680 ? n % 4 : n < 690 ? 5 : 4];
            pixels.put("a:" + n + ".png", new IconFinder.Image(z[0], z[1], r.ints((long) z[0] * z[1]).toArray()));
            icons.add("a:" + n, List.of(icons.layer("a:" + n + ".png", z[3] * z[0] * z[2] / z[1], z[3], z[2], 0xFFFFFF, 17, true)));
        }
        icons.add("a:gone", List.of(icons.layer("a:gone.png", 16, 16, 1, 0xFFFFFF, 17, true)));
        Map<String, byte[]> pack = Pack.build(icons, Map.of(), pixels, false);
        for (int y : new int[] {0, 8}) {
            Map<Character, Map<String, Object>> where = new HashMap<>();
            Map<Character, int[]> cell = new HashMap<>();
            List<Object> all = Values.list(Values.map(Source.parse(new String(pack.get("assets/trellis/font/c" + y + ".json")).replace("\\u0000", " "))).get("providers"));
            assertTrue(all.size() < 20, all.size() + " textures");
            for (Object o : all) {
                Map<String, Object> q = Values.map(o);
                if (!"bitmap".equals(q.get("type"))) continue;
                List<Object> rows = Values.list(q.get("chars"));
                for (int j = 0; j < rows.size(); j++) for (int i = 0; i < rows.get(j).toString().length(); i++) {
                    assertEquals(rows.get(0).toString().length(), rows.get(j).toString().length());
                    char c = rows.get(j).toString().charAt(i);
                    if (c != ' ') { assertNull(where.put(c, q)); cell.put(c, new int[] {i, j, rows.get(0).toString().length(), rows.size()}); }
                }
            }
            for (Icons.Layer l : icons.textures(true)) {
                Map<String, Object> q = where.get(l.glyph());
                assertEquals(l.height(), ((Number) q.get("height")).intValue());
                assertEquals(7 - y, ((Number) q.get("ascent")).intValue());
                if (l.texture().equals("a:gone.png")) { assertEquals("a:gone.png", q.get("file")); continue; }
                IconFinder.Image i = pixels.get(l.texture());
                var sheet = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(pack.get("assets/trellis/textures/" + q.get("file").toString().substring(8))));
                int[] at = cell.get(l.glyph());
                int w = i.width(), h = i.height() / l.frames();
                int sw = sheet.getWidth() / at[2], sh = sheet.getHeight() / at[3];
                assertEquals(w * sh, h * sw, "same shape");
                assertTrue(sh <= 2 * l.height() && (sh == h || h > 2 * l.height()), l.texture());
                if (sh == h) assertArrayEquals(Arrays.copyOf(i.argb(), w * h), sheet.getRGB(at[0] * w, at[1] * h, w, h, null, 0, w), l.texture());
            }
        }
    }

    @Test void pngsAreReadable() throws Exception {
        for (var e : Pack.build(ICONS, Map.of(), false).entrySet()) if (e.getKey().endsWith(".png")) assertNotNull(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(e.getValue())), e.getKey());
        var i = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(Pack.png(new int[] {0x01FFFFFF, 0xFF112233}, 2, 1)));
        assertEquals(0xFF112233, i.getRGB(1, 0));
        assertEquals(1, i.getRGB(0, 0) >>> 24);
    }

    /** 400 cards with a button each on one page; only a runaway cost should fail this. */
    @Test void hundredsOfElements() {
        StringBuilder y = new StringBuilder("width: 800\nbody:\n  - grid: 20\n    gap: 1\n    children:\n      - repeat: 400\n        as: n\n        children: [{button: '{{ n }}', emit: x}]\n");
        Session s = new Session(Layout.parse(y.toString(), new Problems("")), () -> ICONS);
        s.render().encode();
        long t = System.nanoTime();
        int n = 0;
        for (int i = 0; i < 20; i++) n = Writer.json(NativeText.component(s.render().encode(), a -> Map.of("action", "custom", "id", "trellis:abcdefghijkl/1/" + a))).length();
        long ms = (System.nanoTime() - t) / 20_000_000;
        System.out.println("400 buttons: " + ms + " ms, " + n / 1000 + " kB of text");
        assertTrue(s.offers(399));
        assertTrue(ms < 500, ms + " ms");
    }
}
