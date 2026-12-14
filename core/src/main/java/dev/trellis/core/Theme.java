package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tokens (colors and sizes the widgets use) and named styles. Immutable. */
public final class Theme {
    public static final Map<String, Integer> COLORS = new LinkedHashMap<>();
    private static final Map<String, Object> TOKENS = new LinkedHashMap<>(), STYLES = new LinkedHashMap<>();

    static {
        String[] names = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};
        int[] rgb = {0, 0xAA, 0xAA00, 0xAAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
        for (int i = 0; i < names.length; i++) COLORS.put(names[i], rgb[i]);

        Object[][] t = {
            {"text", "#ffffff"}, {"heading", "#ffff55"}, {"muted", "#aaaaaa"}, {"danger", "#ff5555"}, {"success", "#55ff55"}, {"accent", "#55ffff"},
            {"panel", "#1b1b1b"}, {"panelBorder", "#3f3f3f"}, {"card", "#262626"}, {"cardBorder", "#3f3f3f"},
            {"button", "#6f6f6f"}, {"buttonText", "#ffffff"}, {"buttonLight", "#aaaaaa"}, {"buttonDark", "#565656"}, {"buttonBorder", "#000000"},
            {"selected", "#3c7a3a"}, {"selectedText", "#ffffff"}, {"selectedLight", "#6cb567"}, {"selectedDark", "#255024"},
            {"disabled", "#2b2b2b"}, {"disabledText", "#8b8b8b"}, {"disabledBorder", "#000000"},
            {"field", "#000000"}, {"fieldBorder", "#a0a0a0"}, {"fieldText", "#e0e0e0"}, {"placeholder", "#8b8b8b"},
            {"track", "#3a3a3a"}, {"fill", "#4c9a48"}, {"knob", "#dcdcdc"}, {"badge", "#3f5f8f"}, {"divider", "#5a5a5a"}, {"slot", "#8b8b8b"},
            {"gap", 6L}, {"padding", 6L}, {"controlHeight", 20L}, {"controlWidth", 50L}, {"textShadow", true},
            {"frame", true}, {"frameBorder", "#5a5a5a"}, {"frameBackground", "#141414"}, {"frameBlock", "none"},
        };
        for (Object[] x : t) TOKENS.put((String) x[0], x[1]);
        STYLES.put("heading", new LinkedHashMap<>(Map.of("color", "heading")));
        STYLES.put("paragraph", new LinkedHashMap<>(Map.of("color", "muted")));
        STYLES.put("muted", new LinkedHashMap<>(Map.of("color", "muted")));
        STYLES.put("danger", new LinkedHashMap<>(Map.of("color", "danger")));
        STYLES.put("success", new LinkedHashMap<>(Map.of("color", "success")));
        STYLES.put("panel", new LinkedHashMap<>(Map.of("background", "panel", "border", "panelBorder", "padding", 8L)));
        STYLES.put("card", new LinkedHashMap<>(Map.of("background", "card", "border", "cardBorder", "padding", 6L)));
    }

    /** See-through blocks a frame can be made of; {@code none} is a plain line. */
    public static final List<String> BLOCKS = blocks();

    private static List<String> blocks() {
        List<String> out = new ArrayList<>(List.of("none"));
        for (String c : "white light_gray gray black brown red orange yellow lime green cyan light_blue blue purple magenta pink".split(" ")) out.add(c + "_stained_glass");
        out.addAll(List.of("tinted_glass", "ice", "slime_block", "honey_block"));
        return List.copyOf(out);
    }

    public static final Theme VANILLA = new Theme(TOKENS, STYLES);

    public final Map<String, Object> tokens, styles;

    private Theme(Map<String, Object> tokens, Map<String, Object> styles) { this.tokens = tokens; this.styles = styles; }

    /** This theme with some tokens and styles changed. Styles of the same name are merged. */
    public Theme with(Map<String, Object> tokens, Map<String, Object> styles) {
        if (tokens.isEmpty() && styles.isEmpty()) return this;
        Map<String, Object> t = new LinkedHashMap<>(this.tokens), s = new LinkedHashMap<>(this.styles);
        t.putAll(tokens);
        styles.forEach((k, v) -> {
            Map<String, Object> m = new LinkedHashMap<>(Values.map(s.get(k)));
            m.putAll(Values.map(v));
            s.put(k, m);
        });
        return new Theme(t, s);
    }

    /** Reads a theme file: {@code {tokens: {…}, styles: {…}}}, on top of the vanilla theme. */
    public static Theme read(Object source, Problems problems) {
        Map<String, Object> m = Values.map(source), t = Values.map(m.get("tokens"));
        for (String k : m.keySet()) if (!k.equals("tokens") && !k.equals("styles")) problems.error(Layout.line(m, k), k, Layout.unknown("property", k, List.of("tokens", "styles")));
        checkTokens(t, problems);
        Layout.checkStyles(Values.map(m.get("styles")), problems);
        return VANILLA.with(t, Values.map(m.get("styles")));
    }

    static void checkTokens(Map<String, Object> t, Problems problems) {
        for (var e : t.entrySet()) {
            Object known = TOKENS.get(e.getKey());
            String at = "tokens." + e.getKey();
            if (e.getKey().equals("frameBlock")) {
                if (block(e.getValue()) == null) problems.error(Layout.line(t, e.getKey()), at, Layout.unknown("frame block", Values.text(e.getValue()), BLOCKS));
                continue;
            }
            // a new token is allowed: it is a color that styles can use
            if (known instanceof Long ? !(e.getValue() instanceof Number) : known instanceof Boolean ? !(e.getValue() instanceof Boolean) : hex(e.getValue()) < 0 && !COLORS.containsKey(Values.text(e.getValue())))
                problems.error(Layout.line(t, e.getKey()), at, "expected " + (known instanceof Long ? "a number" : known instanceof Boolean ? "true or false" : "a color"));
        }
    }

    /** A color as 0xRRGGBB: a token, a Minecraft color name or {@code #rrggbb}; -1 when it is none of them. */
    public int color(Object v) {
        for (int i = 0; i < 5; i++) {
            int c = hex(v);
            if (c >= 0) return c;
            Object t = tokens.get(Values.text(v));
            if (t == null) return COLORS.getOrDefault(Values.text(v), -1);
            if (t.equals(v)) return COLORS.getOrDefault(Values.text(v), -1);
            v = t;
        }
        return -1;
    }

    /** The name in {@link #BLOCKS} that is meant, or null; "minecraft:" may be in front. */
    static String block(Object v) {
        String s = Values.text(v);
        if (s.startsWith("minecraft:")) s = s.substring(10);
        return BLOCKS.contains(s) ? s : null;
    }

    static int hex(Object v) {
        if (v instanceof Number n) return n.intValue() & 0xFFFFFF;
        String s = Values.text(v);
        if (s.isEmpty() || s.charAt(0) != '#' || s.length() != 7 && s.length() != 4) return -1;
        int c = 0;
        for (int i = 1; i < s.length(); i++) {
            int d = Character.digit(s.charAt(i), 16);
            if (d < 0) return -1;
            c = s.length() == 4 ? c << 8 | d * 17 : c << 4 | d;
        }
        return c;
    }

    public int size(String token) {
        Object v = tokens.get(token);
        return v instanceof Number n ? Math.max(0, Math.min(200, n.intValue())) : 0;
    }

    public boolean flag(String token) { return Boolean.TRUE.equals(tokens.get(token)); }
}
