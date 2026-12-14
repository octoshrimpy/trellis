package dev.trellis.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Pictures that can be drawn as glyphs: vanilla item, block and GUI textures (referenced by path, never
 * shipped) and textures a server adds. Every texture is one glyph; an icon may stack several tinted ones.
 */
public final class Icons {
    /** One texture; {@code frames} > 1 for animation strips, of which the first frame is used. */
    public record Layer(String texture, int width, int height, int frames, int tint, char glyph, boolean custom, int advance) {}

    public record Icon(String id, List<Layer> layers, int width, int height) {}

    private static final char FIRST = '';
    private final Map<String, Icon> icons = new TreeMap<>();
    /** Icons of the game that the pack has no glyph for; see {@link #keep}. */
    private final Map<String, Icon> away = new TreeMap<>();
    private Consumer<String> asked = id -> { };
    private final Map<String, Layer> vanilla = new LinkedHashMap<>(), custom = new LinkedHashMap<>();

    /** Reads lines of {@code id|texture,width,height,frames,tint,advance[;more layers]}. */
    public static Icons parse(String table) {
        Icons out = new Icons();
        for (String line : table.split("\n")) {
            int bar = line.indexOf('|');
            if (bar < 0 || line.startsWith("#")) continue;
            List<Layer> layers = new ArrayList<>();
            for (String l : line.substring(bar + 1).split(";")) {
                String[] f = l.split(",");
                layers.add(out.layer(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                    Integer.parseInt(f[4], 16), Integer.parseInt(f[5]), false));
            }
            out.add(line.substring(0, bar), layers);
        }
        return out;
    }

    /** A copy that servers can add their own icons to. */
    public Icons copy() {
        Icons c = new Icons();
        c.icons.putAll(icons);
        c.away.putAll(away);
        c.asked = asked;
        c.vanilla.putAll(vanilla);
        c.custom.putAll(custom);
        return c;
    }

    /**
     * A copy in which only some of the game's icons can be drawn. The glyphs stay the same, and a server's own icons all stay.
     * @param asked told about every icon of the game that is looked up, there or not
     */
    public Icons keep(Predicate<String> ids, Consumer<String> asked) {
        Icons c = new Icons();
        c.asked = asked;
        c.custom.putAll(custom);
        for (Icon i : icons.values()) {
            if (isVanilla(i) && !ids.test(i.id)) { c.away.put(i.id, i); continue; }
            c.icons.put(i.id, i);
            for (Layer l : i.layers) if (!l.custom) c.vanilla.put(l.texture, vanilla.get(l.texture));
        }
        return c;
    }

    private static boolean isVanilla(Icon i) { return i.layers.stream().noneMatch(Layer::custom); }

    /** Whether the game has this icon, but the pack doesn't yet. */
    public boolean away(String id) { return find(away, id) != null; }

    /** Ids of the game's own icons that can be drawn. */
    public List<String> vanillaIds() { return icons.values().stream().filter(Icons::isVanilla).map(Icon::id).toList(); }

    private static Icon find(Map<String, Icon> in, String id) {
        Icon i = in.get(id);
        return i != null ? i : id.startsWith("minecraft:") ? in.get(id.substring(10)) : null;
    }

    /** {@code advance} is the width the client will measure: rightmost visible column + 1, scaled. */
    public Layer layer(String texture, int w, int h, int frames, int tint, int advance, boolean isCustom) {
        Map<String, Layer> all = isCustom ? custom : vanilla;
        Layer known = all.get(texture);
        if (known == null) {
            // the private use area from U+E400 has room for 5376 textures per font
            if (FIRST + all.size() > '') throw new IllegalStateException("too many textures");
            known = new Layer(texture, w, h, frames, 0xFFFFFF, (char) (FIRST + all.size()), isCustom, advance);
            all.put(texture, known);
        }
        return tint == known.tint ? known : new Layer(texture, w, h, frames, tint, known.glyph, isCustom, advance);
    }

    public void add(String id, List<Layer> layers) {
        int w = 0, h = 0;
        for (Layer l : layers) { w = Math.max(w, l.width); h = Math.max(h, l.height); }
        icons.put(id, new Icon(id, List.copyOf(layers), w, h));
    }

    /** Looks up "minecraft:apple", "apple" or "sprite:hud/heart/full"; null when there is no picture. */
    public Icon get(String id) {
        Icon i = find(icons, id), known = i != null ? i : find(away, id);
        if (known != null && isVanilla(known)) asked.accept(known.id);
        return i;
    }

    public Collection<String> ids() { return icons.keySet(); }

    public Collection<Layer> textures(boolean isCustom) { return (isCustom ? custom : vanilla).values(); }

    public String table() {
        StringBuilder b = new StringBuilder();
        for (Icon i : icons.values()) {
            b.append(i.id).append('|');
            for (int k = 0; k < i.layers.size(); k++) {
                Layer l = i.layers.get(k);
                b.append(k > 0 ? ";" : "").append(l.texture).append(',').append(l.width).append(',').append(l.height).append(',')
                    .append(l.frames).append(',').append(Integer.toHexString(l.tint)).append(',').append(l.advance);
            }
            b.append('\n');
        }
        return b.toString();
    }
}
