package dev.trellis.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Finds a flat 16 × 16 picture for every item a resource pack (or the game's own assets) defines, by
 * following item definition → model → texture. Block items show one face of the block. Items the client
 * only draws with special code (chests, banners, heads …) have no such texture and are left out.
 */
public final class IconFinder {
    /** Pixels of one texture, 0xAARRGGBB. */
    public record Image(int width, int height, int[] argb) {}

    /** Access to a pack's files by path, such as {@code assets/minecraft/items/apple.json}. */
    public interface Files {
        Collection<String> paths();
        /** File text, or null. */
        String text(String path);
        /** A decoded PNG, or null. */
        Image image(String path);
    }

    private static final String[] FACES = {"layer0", "front", "side", "all", "texture", "pattern", "cross", "end", "top", "particle"};
    private final Files pack, base;
    private final Icons out;
    private final boolean custom;

    private IconFinder(Files pack, Files base, Icons out, boolean custom) { this.pack = pack; this.base = base; this.out = out; this.custom = custom; }

    /**
     * Adds every item icon and small GUI sprite in {@code pack} to {@code out}.
     *
     * @param base where models and textures are looked up when the pack itself doesn't have them, or null
     * @param custom whether the textures are missing on a client that only has this pack's base
     * @return ids without a picture
     */
    public static List<String> find(Files pack, Files base, Icons out, boolean custom) {
        IconFinder f = new IconFinder(pack, base, out, custom);
        List<String> missing = new ArrayList<>();
        for (String p : new TreeSet<>(pack.paths())) {
            String[] s = p.split("/", 4);
            if (s.length < 4 || !s[0].equals("assets")) continue;
            String ns = s[1], prefix = ns.equals("minecraft") ? "" : ns + ":";
            if (s[2].equals("items") && s[3].endsWith(".json")) {
                String id = prefix + s[3].substring(0, s[3].length() - 5);
                List<Icons.Layer> layers;
                try {
                    layers = f.item(Values.map(Source.parse(pack.text(p))).get("model"), ns, 0);
                } catch (Source.ParseException e) {
                    layers = List.of();
                }
                if (layers.isEmpty()) missing.add(id); else out.add(id, layers);
            } else if (s[2].equals("textures") && s[3].startsWith("gui/sprites/") && s[3].endsWith(".png")) {
                Image i = pack.image(p);
                Icons.Layer l = i == null || i.width > 32 || i.height > 32 || i.height < 7 || pack.text(p + ".mcmeta") != null ? null
                    : f.natural(ns + ":" + s[3], i);
                if (l != null) out.add("sprite:" + prefix + s[3].substring(12, s[3].length() - 4), List.of(l));
            }
        }
        return missing;
    }

    /** One texture at its own size, or null when it is empty. */
    private Icons.Layer natural(String texture, Image i) {
        int a = advance(i, i.height, 1);
        return a == 0 ? null : out.layer(texture, i.width, i.height, 1, 0xFFFFFF, a, custom);
    }

    /** A picture a server owner adds, drawn at its own size; it has to be 7 to 256 pixels high and at most 256 wide. */
    public static void addImage(Icons out, String id, String texture, Image i) {
        if (i.height < 7 || i.height > 256 || i.width > 256) return;
        Icons.Layer l = new IconFinder(null, null, out, true).natural(texture, i);
        if (l != null) out.add(id, List.of(l));
    }

    private static int advance(Image i, int frame, double scale) {
        for (int x = i.width - 1; x >= 0; x--)
            for (int y = 0; y < frame; y++)
                if (i.argb[y * i.width + x] >>> 24 != 0) return (int) (0.5 + (x + 1) * scale) + 1;
        return 0;
    }

    private List<Icons.Layer> item(Object model, String ns, int depth) {
        Map<String, Object> m = Values.map(model);
        if (depth > 20 || m.isEmpty()) return List.of();
        switch (local(String.valueOf(m.get("type")))) {
            case "model": return layers(String.valueOf(m.get("model")), Values.list(m.get("tints")));
            case "composite": {
                List<Icons.Layer> all = new ArrayList<>();
                for (Object o : Values.list(m.get("models"))) all.addAll(item(o, ns, depth + 1));
                return all;
            }
            case "condition": return item(m.get("on_false"), ns, depth + 1);
            case "select", "range_dispatch": {
                // items that look different in an inventory than in a hand
                for (Object c : Values.list(m.get("cases"))) {
                    Object when = Values.map(c).get("when");
                    if ("gui".equals(when) || Values.list(when).contains("gui")) return item(Values.map(c).get("model"), ns, depth + 1);
                }
                if (m.get("fallback") != null) return item(m.get("fallback"), ns, depth + 1);
                List<Object> l = Values.list(m.get(m.containsKey("cases") ? "cases" : "entries"));
                return l.isEmpty() ? List.of() : item(Values.map(l.get(0)).get("model"), ns, depth + 1);
            }
            case "special":
                // only shulker boxes have a texture that looks like the item
                return String.valueOf(m.get("base")).contains("shulker") ? layers(String.valueOf(m.get("base")), List.of()) : List.of();
            default: return List.of();
        }
    }

    private static String local(String id) { return id.substring(id.indexOf(':') + 1); }

    private static String path(String id, String kind, String end) {
        int c = id.indexOf(':');
        return "assets/" + (c < 0 ? "minecraft" : id.substring(0, c)) + "/" + kind + "/" + id.substring(c + 1) + end;
    }

    private List<Icons.Layer> layers(String model, List<Object> tints) {
        SMap textures = new SMap();
        for (int i = 0; i < 20 && model != null; i++) {
            String p = path(model, "models", ".json"), t = pack.text(p);
            if (t == null && base != null) t = base.text(p);
            if (t == null) break;
            Map<String, Object> m = Values.map(Source.parse(t));
            Values.map(m.get("textures")).forEach(textures::putIfAbsent);
            Object parent = m.get("parent");
            model = parent == null ? null : parent.toString();
        }
        List<Icons.Layer> out = new ArrayList<>();
        for (int i = 0; i < 5 && textures.containsKey("layer" + i); i++) {
            Icons.Layer l = square(texture(textures, "layer" + i), tint(tints, i));
            if (l != null) out.add(l);
        }
        for (int i = 1; i < FACES.length && out.isEmpty(); i++) {
            Icons.Layer l = square(texture(textures, FACES[i]), i == 2 ? 0xFFFFFF : tint(tints, 0));
            if (l != null) out.add(l);
        }
        return out;
    }

    private static String texture(Map<String, Object> all, String key) {
        for (int i = 0; i < 10; i++) {
            Object v = all.get(key);
            if (v instanceof Map<?, ?> m) v = m.get("sprite");
            if (v == null) return null;
            if (!v.toString().startsWith("#")) return v.toString();
            key = v.toString().substring(1);
        }
        return null;
    }

    private Icons.Layer square(String id, int tint) {
        if (id == null) return null;
        String p = path(id, "textures", ".png");
        Image i = pack.image(p);
        boolean own = custom && i != null;
        if (i == null && base != null) i = base.image(p);
        if (i == null || i.width == 0 || i.height % i.width != 0) return null;
        int a = advance(i, i.width, 16.0 / i.width);
        if (a == 0) return null;
        int c = id.indexOf(':');
        return out.layer((c < 0 ? "minecraft:" + id : id) + ".png", 16, 16, i.height / i.width, tint, a, own);
    }

    private static int tint(List<Object> tints, int i) {
        if (i >= tints.size()) return 0xFFFFFF;
        Map<String, Object> t = Values.map(tints.get(i));
        Object v = t.containsKey("value") ? t.get("value") : t.get("default");
        if (v instanceof Number n) return n.intValue() & 0xFFFFFF;
        return local(String.valueOf(t.get("type"))).equals("grass") ? 0x7CBD6B : 0xFFFFFF;
    }
}
