package dev.trellis.studio;

import dev.trellis.core.*;
import java.util.*;
import org.teavm.jso.JSExport;

/**
 * What the studio's page calls. Everything is plain text (JSON) both ways. The page itself knows nothing
 * about layouts: checking, drawing, clicking and exporting is done by the same classes the server runs.
 */
public final class Bridge {
    private static Icons icons = new Icons(), vanilla = new Icons();
    private static final Map<String, byte[]> pictures = new TreeMap<>();
    private static final Map<String, Layout.Template> components = new HashMap<>();
    private static final Map<String, Theme> themes = new HashMap<>();
    private static Session session;

    private Bridge() {}

    public static void main(String[] args) {}

    private static final Host HOST = new Host() {
        @Override public Icons icons() { return icons; }
        @Override public Layout.Template template(String id) { return components.get(id); }
        @Override public Theme theme(String id) { Theme t = themes.get(id); return t != null || id.contains(":") ? t : themes.get("trellis:" + id); }
    };

    // ---- values ----

    /** JavaScript moves names that are numbers to the front of an object; this invisible mark keeps them in place. */
    private static final String MARK = "⁠";

    private static Object mark(Object v, boolean in) {
        if (v instanceof Map<?, ?> m) {
            SMap out = new SMap();
            m.forEach((k, x) -> {
                String s = String.valueOf(k);
                if (in) s = s.startsWith(MARK) ? s.substring(1) : s;
                else if (number(s)) s = MARK + s;
                out.put(s, mark(x, in));
            });
            return out;
        }
        if (v instanceof List<?> l) { List<Object> out = new ArrayList<>(); for (Object x : l) out.add(mark(x, in)); return out; }
        return v;
    }

    private static boolean number(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return !s.isEmpty();
    }

    private static Object in(String json) { return mark(Source.parse(json), true); }
    private static String out(Object v) { return Writer.json(mark(v, false)); }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static List<Object> problems(List<Problems.Problem> l) {
        List<Object> out = new ArrayList<>();
        for (Problems.Problem p : l) out.add(map("error", p.error(), "line", (long) p.line(), "path", p.path(), "message", p.message()));
        return out;
    }

    // ---- what there is ----

    @JSExport
    public static void init(String iconTable) { vanilla = Icons.parse(iconTable); icons = vanilla.copy(); }

    private static List<Object> props(Collection<Components.Prop> all) {
        List<Object> out = new ArrayList<>();
        for (Components.Prop p : all) out.add(map("name", p.name(), "kind", p.kind().name(), "def", p.def(), "choices", p.choices(), "doc", p.doc()));
        return out;
    }

    /** Components, properties, actions, theme, font and icon names, for the page to build its lists from. */
    @JSExport
    public static String info() {
        List<Object> comps = new ArrayList<>(), font = new ArrayList<>(), symbols = new ArrayList<>();
        for (Components.Comp c : Components.all()) comps.add(map("name", c.name(), "group", c.group(), "main", c.main(), "children", c.children(), "control", c.control(), "doc", c.doc(), "props", props(c.props().values())));
        for (Font.Glyph g : Font.glyphs()) { List<Object> rows = new ArrayList<>(); for (int r : g.rows()) rows.add((long) r); font.add(List.of((long) g.codepoint(), rows)); }
        for (String s : Font.symbolNames()) symbols.add(s);
        return Writer.json(map("components", comps, "shared", props(Components.SHARED.values()), "layout", props(Components.LAYOUT.values()), "actions", Components.ACTIONS,
            "tokens", Theme.VANILLA.tokens, "frameBlocks", Theme.BLOCKS, "styles", new ArrayList<>(Theme.VANILLA.styles.keySet()), "font", font, "symbols", symbols, "space", (long) Font.SPACE, "maxHeight", (long) Encoder.MAX_HEIGHT));
    }

    @JSExport
    public static String iconIds() { return Writer.json(new ArrayList<>(icons.ids())); }

    /** The textures of one icon, for lists of icons. */
    @JSExport
    public static String icon(String id) {
        Icons.Icon i = icons.get(id);
        List<Object> l = new ArrayList<>();
        if (i != null) for (Icons.Layer x : i.layers()) l.add(List.of(x.texture(), (long) x.width(), (long) x.height(), (long) x.tint()));
        return Writer.json(l);
    }

    // ---- text and tree ----

    /** Reads YAML or JSON. {@code kind} is layout, component, theme or any. Gives the tree in its normal form, and the mistakes. */
    @JSExport
    public static String read(String text, String kind) {
        Problems p = new Problems("");
        try {
            Object v = Source.parse(text);
            switch (kind) {
                case "layout" -> v = Layout.read(v, p).toMap();
                case "component" -> v = Layout.template("", v, "", 1, p).toMap();
                case "theme" -> Theme.read(v, p);
                default -> { }
            }
            return out(map("value", v, "problems", problems(p.list())));
        } catch (Source.ParseException e) {
            p.error(e.line, "", e.getMessage());
            return out(map("value", null, "problems", problems(p.list())));
        }
    }

    @JSExport
    public static String yaml(String json) { return Writer.yaml(in(json)); }

    @JSExport
    public static String json(String json) { return Writer.prettyJson(in(json)); }

    // ---- preview ----

    /** Opens a layout of a project: {@code {layouts, components, themes}}, each a map of ids. */
    @JSExport
    public static String open(String project, String id, String kept) {
        Map<String, Object> m = Values.map(in(project));
        components.clear();
        themes.clear();
        Problems p = new Problems("");
        Values.map(m.get("components")).forEach((k, v) -> components.put(k, Layout.template(k, v, k, 0, p)));
        Values.map(m.get("themes")).forEach((k, v) -> themes.put(k, Theme.read(v, p)));
        Layout l = Layout.read(Values.map(m.get("layouts")).get(id), p);
        session = new Session(l, HOST, id);
        Values.map(in(kept)).forEach(session::set);
        return frame(p);
    }

    private static String frame(Problems more) {
        Frame f;
        try { f = session.render(); }
        catch (RuntimeException e) { return out(map("failed", String.valueOf(e.getMessage()), "problems", problems(more.list()))); }
        List<Object> ops = new ArrayList<>(), boxes = new ArrayList<>(), footer = new ArrayList<>(), controls = new ArrayList<>();
        Encoder.Encoded e = f.encode();
        Decoder.replay(e, icons, new Decoder.Target() {
            public void rect(int x, int y, int w, int h, int color) { ops.add(Arrays.asList("r", (long) x, (long) y, (long) w, (long) h, (long) color)); }
            public void glyph(Font.Glyph g, int x, int y, int color, boolean shadow, boolean bold, boolean italic) {
                ops.add(Arrays.asList("g", (long) x, (long) y, (long) g.codepoint(), (long) color, (shadow ? 1L : 0L) + (bold ? 2L : 0L) + (italic ? 4L : 0L)));
            }
            public void texture(Icons.Layer l, int x, int y, int tint) { ops.add(Arrays.asList("t", (long) x, (long) y, l.texture(), (long) l.width(), (long) l.height(), (long) tint)); }
            public void hit(int x, int y, int w, int h, int action, Object tooltip) { ops.add(Arrays.asList("h", (long) x, (long) y, (long) w, (long) h, (long) action, tooltip instanceof String s ? s : null)); }
        });
        boxes(f.root(), boxes);
        Frame.Footer exit = f.exit();
        for (Frame.Footer b : f.footer()) footer.add(map("label", Markup.plain(b.label()), "tooltip", b.tooltip() == null ? null : Markup.plain(b.tooltip()), "width", (long) b.width(), "action", (long) b.action(), "exit", b == exit));
        for (Frame.Control c : f.controls()) controls.add(map("id", c.id(), "type", c.type(), "key", c.key(), "value", c.value(), "enabled", c.enabled()));
        more.addAll(session.layout == null ? List.of() : f.problems());
        return out(map("title", Markup.plain(f.title()), "width", (long) f.width(), "height", (long) f.height(), "outer", (long) e.height() + 8, "ops", ops, "boxes", boxes, "footer", footer, "footerColumns", (long) f.footerColumns(),
            "controls", controls, "values", session.all(), "pending", session.pending(), "drafts", session.drafts(), "problems", problems(more.list())));
    }

    private static void boxes(Box b, List<Object> out) {
        out.add(Arrays.asList(b.path, b.type, b.id, (long) b.x, (long) b.y, (long) b.w, (long) b.h));
        for (Box c : b.children) boxes(c, out);
    }

    private static String after(List<Frame.Effect> effects) {
        List<Object> l = new ArrayList<>();
        for (Frame.Effect e : effects) l.add(map("kind", e.kind().name(), "control", e.control(), "name", e.name(), "value", e.value()));
        Frame.Edit d = session.editing();
        return "{\"effects\":" + out(l) + ",\"edit\":" + (d == null ? "null" : out(map("label", Markup.plain(d.label()), "value", d.value(), "number", d.number(), "multiline", d.multiline(), "maxLength", (long) d.maxLength(), "min", d.min(), "max", d.max(), "step", d.step())))
            + ",\"frame\":" + (d == null ? frame(new Problems("")) : "null") + "}";
    }

    @JSExport
    public static String click(int action) { return after(session.click(action)); }

    /** @param json the entered value, or "null" when the input was cancelled */
    @JSExport
    public static String finish(String json) { return after(session.finishEdit(Values.map(in("{\"v\":" + json + "}")).get("v"))); }

    // ---- exports ----

    @JSExport
    public static String vanillaExport() {
        VanillaExport.Result r = VanillaExport.export(session.layout, HOST, "studio:x");
        return Writer.json(map("level", r.level().name(), "reasons", r.reasons(), "notes", r.notes(), "dialog", r.dialog() == null ? null : Writer.prettyJson(r.dialog())));
    }

    @JSExport
    public static byte[] datapack(String id) { return Zip.write(VanillaExport.datapack(Map.of(id, VanillaExport.export(session.layout, HOST, id).dialog()))); }

    /** The resource pack; without pack.mcmeta it can go into another pack, such as a CraftEngine one. */
    @JSExport
    public static byte[] pack(boolean meta) { return Zip.write(Pack.build(icons, pictures, meta)); }

    /** A datapack with the project's own files, for servers with the plugin. */
    @JSExport
    public static byte[] project(String json) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("pack.mcmeta", ("{\"pack\":{\"description\":\"Made with Trellis\",\"min_format\":" + Pack.DATA_FORMAT + ",\"max_format\":" + Pack.DATA_FORMAT + ",\"pack_format\":" + Pack.DATA_FORMAT + "}}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Map<String, Object> m = Values.map(in(json));
        for (String kind : List.of("layouts", "components", "themes"))
            Values.map(m.get(kind)).forEach((id, v) -> {
                int c = id.indexOf(':');
                files.put("data/" + id.substring(0, c) + "/" + kind + "/" + id.substring(c + 1) + ".json", Writer.prettyJson(v).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            });
        return Zip.write(files);
    }

    @JSExport
    public static String skript(String id) {
        SkriptWriter.Result r = SkriptWriter.write(session.layout, id);
        return Writer.json(map("code", r.code(), "problems", r.problems()));
    }

    // ---- assets from the user's own files ----

    private static final Map<String, String> texts = new HashMap<>();
    private static final Map<String, IconFinder.Image> images = new HashMap<>();

    @JSExport
    public static void packText(String path, String text) { texts.put(path, text); }

    @JSExport
    public static void packImage(String path, int w, int h, int[] argb) { images.put(path, new IconFinder.Image(w, h, argb)); }

    /** Finds the icons in the files given before. @return how many icons there are more */
    @JSExport
    public static int packDone() {
        int before = icons.ids().size();
        Set<String> paths = new TreeSet<>(texts.keySet());
        paths.addAll(images.keySet());
        IconFinder.find(new IconFinder.Files() {
            @Override public Collection<String> paths() { return paths; }
            @Override public String text(String p) { return texts.get(p); }
            @Override public IconFinder.Image image(String p) { return images.get(p); }
        }, null, icons, true);
        texts.clear();
        images.clear();
        return icons.ids().size() - before;
    }

    /** Adds a picture like a file in the plugin's {@code images} folder; {@code png} goes into the exported pack. */
    @JSExport
    public static boolean picture(String name, int w, int h, int[] argb, byte[] png) {
        IconFinder.addImage(icons, "trellis:" + name, "trellis:image/" + name + ".png", new IconFinder.Image(w, h, argb));
        if (icons.get("trellis:" + name) == null) return false;
        pictures.put("assets/trellis/textures/image/" + name + ".png", png);
        return true;
    }
}
