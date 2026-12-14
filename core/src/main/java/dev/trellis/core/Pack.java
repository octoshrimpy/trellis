package dev.trellis.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/** Builds the resource pack: fonts, and the few small textures they need. No Minecraft texture is included. */
public final class Pack {
    private Pack() {}

    /** Resource pack format of Minecraft 26.3. */
    public static final int FORMAT = 97;
    /** Data pack format of Minecraft 26.3. */
    public static final int DATA_FORMAT = 121;

    /** A texture and the glyphs on it. */
    private record Sheet(String texture, int height, String glyphs) {}

    public static Map<String, byte[]> build(Icons icons, Map<String, byte[]> customTextures, boolean meta) { return build(icons, customTextures, Map.of(), meta); }

    /**
     * @param pixels textures of the server's own icons, by {@link Icons.Layer#texture}. These are drawn on shared sheets:
     *               the client keeps about 20 KB for every texture of every font, however small it is
     * @param meta   whether to add pack.mcmeta (not wanted when another pack takes these files in)
     */
    public static Map<String, byte[]> build(Icons icons, Map<String, byte[]> customTextures, Map<String, IconFinder.Image> pixels, boolean meta) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        if (meta) out.put("pack.mcmeta", utf8("{\"pack\":{\"description\":\"Trellis dialog fonts\",\"min_format\":" + FORMAT + ",\"max_format\":" + FORMAT + ",\"pack_format\":" + FORMAT + "}}"));
        out.putAll(customTextures);

        List<String> adv = new ArrayList<>();
        for (int k = 0; k < 10; k++) {
            adv.add(escape((char) (0xE000 + k)) + ":" + (1 << k));
            adv.add(escape((char) (0xE010 + k)) + ":" + -(1 << k));
        }
        font(out, "space", List.of("{\"type\":\"space\",\"advances\":{" + String.join(",", adv) + "}}"));
        String spaces = "{\"type\":\"reference\",\"id\":\"trellis:space\"}";

        // rectangles: piece heights 1 … 64; the taller ones are small textures drawn larger
        List<String[]> shapes = new ArrayList<>();
        for (int k = 0; k <= 6; k++) {
            int scale = k <= 3 ? 0 : k - 3;
            shapes.add(shape(out, "rect" + (1 << k), k, scale, Encoder.MIN[k], Encoder.MAX[k], Encoder.RECT + k * 16, 0xFF));
        }
        shapes.add(shape(out, "hit8", 3, 3, 3, 7, Encoder.HIT, 1));
        shapes.add(shape(out, "hit32", 5, 5, 5, 7, Encoder.HIT + 16, 1));
        // the upper edge of the frame, above the first line; see Encoder.MARGIN
        for (int y : new int[] {Encoder.TOP - Encoder.MARGIN, Encoder.TOP - Encoder.MARGIN + 1, Encoder.TOP - Encoder.GAP - 1, Encoder.TOP - Encoder.GAP})
            font(out, "r" + y, List.of(spaces, bitmap(shapes.get(4)[0], Integer.parseInt(shapes.get(4)[1]), 7 - y, shapes.get(4)[2])));
        for (int y = Encoder.TOP; y < Encoder.ROWS; y++) {
            List<String> p = new ArrayList<>(List.of(spaces));
            for (String[] s : shapes) p.add(bitmap(s[0], Integer.parseInt(s[1]), 7 - y, s[2]));
            font(out, "r" + y, p);
        }

        // frames made of a block
        for (int y : Encoder.blockRows()) {
            List<String> p = new ArrayList<>(List.of(spaces, bitmap(shapes.get(4)[0], Integer.parseInt(shapes.get(4)[1]), 7 - y, shapes.get(4)[2])));
            for (Icons.Layer l : blocks(icons)) p.add(bitmap(l.texture(), l.height(), 7 - y, glyphs(l)));
            font(out, "g" + y, p);
        }

        List<Sheet> vanilla = sheets(out, icons.textures(false), Map.of()), custom = sheets(out, icons.textures(true), pixels);
        String chars = textSheet(out);
        for (int y = 0; y < Encoder.GRID; y++) {
            font(out, "t" + y, List.of(spaces, "{\"type\":\"space\",\"advances\":{\" \":" + Font.SPACE + "}}", bitmap("trellis:font/text.png", Font.CELL, 7 - y, chars),
                "{\"type\":\"reference\",\"id\":\"minecraft:include/default\"}")); // what Monogram lacks comes from the client's font
            icons(out, "i" + y, spaces, vanilla, y);
            icons(out, "c" + y, spaces, custom, y);
        }
        return out;
    }

    private static void icons(Map<String, byte[]> out, String name, String spaces, List<Sheet> sheets, int y) {
        if (sheets.isEmpty()) return;
        List<String> p = new ArrayList<>(List.of(spaces));
        for (Sheet s : sheets) p.add(bitmap(s.texture, s.height, 7 - y, s.glyphs));
        font(out, name, p);
    }

    /** Most texture pixels for one pixel of an icon. Every text row has its own copy of the sheets, so large ones cost players memory. */
    static final int DETAIL = 2;

    /** The first frame, made smaller by whole steps when it has more than {@link #DETAIL}. */
    private static IconFinder.Image shrink(IconFinder.Image i, Icons.Layer l) {
        int w = i.width(), h = i.height() / l.frames(), n = 1;
        while (h / n > l.height() * DETAIL && w % (n * 2) == 0 && h % (n * 2) == 0) n *= 2;
        if (n == 1) return new IconFinder.Image(w, h, i.argb());
        int[] out = new int[w / n * (h / n)];
        for (int y = 0; y < h / n; y++) for (int x = 0; x < w / n; x++) {
            long a = 0, red = 0, green = 0, blue = 0;
            for (int b = 0; b < n; b++) for (int c = 0; c < n; c++) {
                int p = i.argb()[(y * n + b) * w + x * n + c], o = p >>> 24;
                a += o; red += (long) o * (p >> 16 & 255); green += (long) o * (p >> 8 & 255); blue += (long) o * (p & 255);
            }
            // a pixel that was there at all stays, so that the icon is as wide as its listed advance
            if (a > 0) out[y * (w / n) + x] = (int) Math.max(1, a / (n * n)) << 24 | (int) (red / a) << 16 | (int) (green / a) << 8 | (int) (blue / a);
        }
        return new IconFinder.Image(w / n, h / n, out);
    }

    /** Puts textures of the same size on sheets of up to 256; those without pixels are used where they are. */
    private static List<Sheet> sheets(Map<String, byte[]> out, Collection<Icons.Layer> layers, Map<String, IconFinder.Image> pixels) {
        List<Sheet> all = new ArrayList<>();
        Map<List<Integer>, List<Icons.Layer>> sizes = new LinkedHashMap<>();
        Map<String, IconFinder.Image> small = new HashMap<>();
        for (Icons.Layer l : layers) {
            IconFinder.Image i = pixels.get(l.texture());
            // the pack may have changed since the icons were listed
            if (i != null && i.height() % l.frames() == 0) i = shrink(i, l);
            else i = null;
            if (i == null || i.width() > 256 || i.height() > 256) { all.add(new Sheet(l.texture(), l.height(), glyphs(l))); continue; }
            small.put(l.texture(), i);
            sizes.computeIfAbsent(List.of(i.width(), i.height(), l.height()), k -> new ArrayList<>()).add(l);
        }
        int n = 0;
        for (var e : sizes.entrySet()) {
            int cw = e.getKey().get(0), ch = e.getKey().get(1), cols = Math.min(16, 1024 / cw), most = cols * Math.min(16, 1024 / ch);
            for (int from = 0; from < e.getValue().size(); from += most) {
                List<Icons.Layer> part = e.getValue().subList(from, Math.min(from + most, e.getValue().size()));
                int wide = Math.min(cols, part.size()), rows = (part.size() + wide - 1) / wide;
                int[] px = new int[wide * cw * rows * ch];
                StringBuilder chars = new StringBuilder("\"");
                for (int i = 0; i < wide * rows; i++) {
                    if (i > 0 && i % wide == 0) chars.append("\",\"");
                    if (i >= part.size()) { chars.append("\\u0000"); continue; }
                    chars.append(escapeRaw(part.get(i).glyph()));
                    int[] argb = small.get(part.get(i).texture()).argb();
                    for (int y = 0; y < ch; y++) System.arraycopy(argb, y * cw, px, (i / wide * ch + y) * wide * cw + i % wide * cw, cw);
                }
                String name = "font/icons" + n++ + ".png";
                out.put("assets/trellis/textures/" + name, png(px, wide * cw, rows * ch));
                all.add(new Sheet("trellis:" + name, e.getKey().get(2), chars.append('"').toString()));
            }
        }
        return all;
    }

    private static String glyphs(Icons.Layer l) { return "\"" + escapeRaw(l.glyph()) + "\"" + ",\"\\u0000\"".repeat(l.frames() - 1); }

    private static List<Icons.Layer> blocks(Icons icons) {
        return Theme.BLOCKS.stream().map(icons::get).filter(java.util.Objects::nonNull).map(i -> i.layers().get(0)).toList();
    }

    private static String[] shape(Map<String, byte[]> out, String name, int k, int scale, int min, int max, int first, int alpha) {
        int cw = 1 << max - scale, ch = 1 << k - scale, n = max - min + 1;
        int[] px = new int[cw * ch * n];
        List<String> chars = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int w = 1 << min + i - scale;
            for (int y = 0; y < ch; y++) for (int x = 0; x < w; x++) px[(i * ch + y) * cw + x] = alpha << 24 | 0xFFFFFF;
            chars.add("\"" + escapeRaw((char) (first + min + i)) + "\"");
        }
        out.put("assets/trellis/textures/font/" + name + ".png", png(px, cw, ch * n));
        return new String[] {"trellis:font/" + name + ".png", String.valueOf(1 << k), String.join(",", chars)};
    }

    private static String textSheet(Map<String, byte[]> out) {
        List<Font.Glyph> g = new ArrayList<>();
        Font.glyphs().forEach(g::add);
        int cols = 16, rows = (g.size() + cols - 1) / cols, cw = Font.CELL_WIDTH, ch = Font.CELL;
        int[] px = new int[cols * cw * rows * ch];
        StringBuilder chars = new StringBuilder();
        for (int i = 0; i < rows * cols; i++) {
            if (i % cols == 0) chars.append(i == 0 ? "\"" : "\",\"");
            if (i >= g.size()) { chars.append("\\u0000"); continue; }
            chars.append(escapeRaw((char) g.get(i).codepoint()));
            for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++)
                if ((g.get(i).rows()[y] >> x & 1) != 0) px[(i / cols * ch + y) * cols * cw + i % cols * cw + x] = -1;
        }
        out.put("assets/trellis/textures/font/text.png", png(px, cols * cw, rows * ch));
        return chars.append('"').toString();
    }

    private static String bitmap(String file, int height, int ascent, String chars) {
        return "{\"type\":\"bitmap\",\"file\":\"" + file + "\",\"height\":" + height + ",\"ascent\":" + ascent + ",\"chars\":[" + chars + "]}";
    }

    private static void font(Map<String, byte[]> out, String name, List<String> providers) {
        out.put("assets/trellis/font/" + name + ".json", utf8("{\"providers\":[" + String.join(",", providers) + "]}"));
    }

    private static String escape(char c) { return "\"" + escapeRaw(c) + "\""; }

    private static String escapeRaw(char c) {
        String h = Integer.toHexString(c);
        return "\\u" + "0000".substring(h.length()) + h;
    }

    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** An RGBA PNG without compression; these textures are tiny and the pack itself is compressed. */
    static byte[] png(int[] argb, int w, int h) {
        byte[] raw = new byte[h * (w * 4 + 1)];
        int p = 0;
        for (int y = 0; y < h; y++) {
            raw[p++] = 0;
            for (int x = 0; x < w; x++) {
                int c = argb[y * w + x];
                raw[p++] = (byte) (c >> 16); raw[p++] = (byte) (c >> 8); raw[p++] = (byte) c; raw[p++] = (byte) (c >>> 24);
            }
        }
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        z.write(0x78); z.write(1);
        for (int at = 0; at < raw.length; at += 65535) {
            int n = Math.min(65535, raw.length - at);
            z.write(at + n == raw.length ? 1 : 0);
            z.write(n); z.write(n >> 8); z.write(~n); z.write(~n >> 8);
            z.write(raw, at, n);
        }
        int a = 1, b = 0;
        for (byte v : raw) { a = (a + (v & 255)) % 65521; b = (b + a) % 65521; }
        int4(z, b << 16 | a);

        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] sig = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        o.write(sig, 0, 8);
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int4(head, w); int4(head, h);
        head.write(8); head.write(6); head.write(0); head.write(0); head.write(0);
        chunk(o, "IHDR", head.toByteArray());
        chunk(o, "IDAT", z.toByteArray());
        chunk(o, "IEND", new byte[0]);
        return o.toByteArray();
    }

    private static void int4(ByteArrayOutputStream o, int v) { o.write(v >> 24); o.write(v >> 16); o.write(v >> 8); o.write(v); }

    private static void chunk(ByteArrayOutputStream o, String type, byte[] data) {
        int4(o, data.length);
        byte[] t = utf8(type);
        CRC32 crc = new CRC32();
        crc.update(t, 0, 4); crc.update(data, 0, data.length);
        o.write(t, 0, 4); o.write(data, 0, data.length);
        int4(o, (int) crc.getValue());
    }
}
