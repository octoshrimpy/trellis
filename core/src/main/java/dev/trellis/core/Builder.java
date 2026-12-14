package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws one state of a session: components become boxes, boxes get places, places become shapes. */
final class Builder {
    private final Session s;
    private final Problems problems = new Problems("");
    private final List<Prim> prims = new ArrayList<>();
    private final List<Frame.Control> controls = new ArrayList<>();
    private final List<Runnable> popups = new ArrayList<>();
    final List<Session.Click> clicks = new ArrayList<>();
    /** Where every click comes from, and its actions when it only runs actions: the exporter needs to know. */
    final List<Origin> origins = new ArrayList<>();
    private Node current;

    /** @param id the button or card that was clicked, or null for a control's own click */
    record Origin(Node node, List<Object> actions, String id) {}
    private Theme theme;
    private int boxes, contentHeight;

    private static final List<String> LEAVING = List.of("close", "cancel", "back");

    Builder(Session s) { this.s = s; }

    Frame build() {
        Env env = new Env(s);
        Map<String, Object> p = s.layout.props;
        String name = p.containsKey("theme") ? env.text(p.get("theme")) : "vanilla";
        theme = name.equals("vanilla") ? null : s.host.theme(name);
        if (theme == null) {
            if (!name.equals("vanilla")) problems.error(Layout.line(p, "theme"), "theme", "there is no theme '" + name + "'");
            theme = Theme.VANILLA;
        }
        theme = theme.with(Values.map(p.get("tokens")), Values.map(p.get("styles")));

        Box root = new Box(Box.Dir.COLUMN);
        root.path = "body";
        root.type = "column";
        root.gap = number(p.get("gap"), 8, env);
        int width = Math.max(40, Math.min(1000, number(p.get("width"), 320, env)));
        fill(root, s.layout.body, env);
        root.layout(width);
        root.check(problems);
        contentHeight = root.h;
        paint(root);
        for (int i = 0; i < popups.size(); i++) popups.get(i).run();
        int height = root.h;
        for (Prim x : prims) height = Math.max(height, x.y() + x.h());
        if (height > Encoder.MAX_HEIGHT) problems.error(0, "body", "the layout is " + height + " px high; the most that can be drawn is " + Encoder.MAX_HEIGHT + ". Use a list, tabs or pages");

        List<Frame.Footer> footer = new ArrayList<>();
        for (Node n : s.layout.actions) footer(n, env, footer);
        boolean escape = !Boolean.FALSE.equals(env.value(p.get("escape")));
        if (escape && footer.stream().noneMatch(b -> b.leaves() && b.action() >= 0))
            footer(new Node("close", Map.of("id", "close"), List.of(), List.of(), "actions", 0), env, footer);
        missing(env);
        String block = Theme.block(theme.tokens.get("frameBlock"));
        if (block == null) problems.error(Layout.line(p, "tokens"), "tokens.frameBlock", Layout.unknown("frame block", Values.text(theme.tokens.get("frameBlock")), Theme.BLOCKS));
        Icons.Icon glass = block == null ? null : s.host.icons().get(block);
        if (block != null && s.host.icons().away(block)) problems.warn(Layout.line(p, "tokens"), "tokens.frameBlock", "the picture of '" + block + "' isn't in the resource pack yet; it will be when the pack is made again");
        return new Frame(env.text(p.get("title")), width, height, List.copyOf(prims), footer, Math.max(1, number(p.get("actionColumns"), 2, env)), escape, Boolean.TRUE.equals(env.value(p.get("pause"))), theme.flag("frame") ? Math.max(0, theme.color("frameBorder")) : -1, Math.max(0, theme.color("frameBackground")), glass == null ? null : glass.layers().get(0), root, controls, problems.list());
    }

    private void missing(Env env) {
        for (String m : env.missing) problems.warn(0, "", "nothing is called '" + m + "'; it counts as empty");
    }

    private static int number(Object v, int def, Env env) {
        Double d = Values.number(env.value(v));
        return d == null ? def : d.intValue();
    }

    // ---- properties ----

    /** The properties of one component with styles and bindings applied. */
    private final class Props {
        final Node n;
        final Env env;
        final Components.Comp comp;
        final List<Map<String, Object>> layers = new ArrayList<>();

        Props(Node n, Env env) {
            this.n = n;
            this.env = env;
            comp = Components.get(n.type());
            layers.add(n.props());
            Object st = env.value(n.props().get("style"));
            List<Object> names = st instanceof List<?> l ? Values.list(l) : st == null ? List.of() : List.of(st);
            for (int i = names.size() - 1; i >= 0; i--) {
                Object m = theme.styles.get(Values.text(names.get(i)));
                if (m == null) problem("style", "there is no style '" + Values.text(names.get(i)) + "'");
                else layers.add(Values.map(m));
            }
            layers.add(Values.map(theme.styles.get(n.type())));
        }

        boolean has(String k) { for (Map<String, Object> m : layers) if (m.get(k) != null) return true; return false; }

        Object get(String k) {
            Components.Prop p = comp.props().containsKey(k) ? comp.props().get(k) : Components.SHARED.get(k);
            for (Map<String, Object> m : layers) {
                if (m.get(k) == null) continue;
                Object v = m.get(k);
                try {
                    v = p.kind() == Components.Kind.EXPR ? env.expression(v) : p.kind() == Components.Kind.RANGE || p.kind() == Components.Kind.OPTIONS || p.kind() == Components.Kind.LIST ? env.deep(v) : env.value(v);
                } catch (Expr.ExprException e) {
                    problem(k, e.getMessage());
                    return p.def();
                }
                if (v == null) return p.def();
                if (p.kind() == Components.Kind.BOOL) return Values.truthy(v);
                if ((p.kind() == Components.Kind.INT || p.kind() == Components.Kind.NUMBER) && v instanceof String) { Double d = Values.number(v); if (d != null) v = Values.normal(d); }
                if (p.kind() == Components.Kind.INT && v instanceof Double d) v = (long) Math.floor(d);
                String want = Layout.mismatch(p, v);
                if (want != null) { problem(k, "expected " + want + ", not '" + Values.text(v) + "'"); return p.def(); }
                return v;
            }
            return p.def();
        }

        void problem(String k, String message) { problems.error(n.line(), n.path() + (k.isEmpty() ? "" : "." + k), message); }

        String text(String k) { Object v = get(k); return v == null ? null : Values.text(v); }

        boolean flag(String k) { return Values.truthy(get(k)); }

        int integer(String k, int def) { Double d = Values.number(get(k)); return d == null ? def : (int) Math.max(-100_000, Math.min(100_000, d)); }

        double number(String k, double def) { Double d = Values.number(get(k)); return d == null || d.isNaN() ? def : d; }

        int color(String k, String token) {
            Object v = get(k);
            if (v == null) return token == null ? -1 : theme.color(token);
            if (v.equals("none")) return -1;
            int c = theme.color(v);
            if (c < 0) problem(k, Layout.unknown("color", Values.text(v), theme.tokens.keySet()));
            return c;
        }

        int[] insets(String k) {
            Object v = get(k);
            if (v instanceof List<?> l) {
                int[] a = l.stream().mapToInt(x -> Values.number(x).intValue()).toArray();
                return a.length == 4 ? a : new int[] {a[0], a[1], a[0], a[1]};
            }
            int a = v instanceof Number x ? x.intValue() : 0;
            return new int[] {a, a, a, a};
        }

        List<Object> actions(String event) { return Values.list(Values.map(n.props().get("on")).get(event)); }

        String id() {
            String id = text("id");
            if (id != null) return id;
            String b = comp.props().containsKey("bind") ? text("bind") : null;
            return b != null ? b : n.path() + env.key;
        }
    }

    // ---- components to boxes ----

    private void fill(Box into, List<Node> nodes, Env env) { for (Node n : nodes) add(into, n, env); }

    private void add(Box into, Node n, Env env) {
        if (++boxes > Session.MAX_BOXES) {
            if (boxes == Session.MAX_BOXES + 1) problems.error(n.line(), n.path(), "the layout grows to more than " + Session.MAX_BOXES + " components");
            return;
        }
        Props p = new Props(n, env);
        if (!p.flag("visible")) return;
        switch (n.type()) {
            case "repeat" -> { for (Env e : elements(p, p.get("repeat"))) fill(into, n.children(), e); return; }
            case "if" -> { fill(into, Values.truthy(p.get("condition")) ? n.children() : n.otherwise(), env); return; }
            case "slot" -> { if (env.slotEnv != null) fill(into, env.slot, env.slotEnv); return; }
            case "use" -> { use(into, p); return; }
            default -> {}
        }
        Node outer = current;
        current = n;
        Box b = switch (n.type()) {
            case "text", "heading", "paragraph" -> text(p, p.text("text"));
            case "icon" -> icon(p, p.get("icon"));
            case "image" -> icon(p, p.get("image"));
            case "item" -> item(p);
            case "symbol" -> symbol(p.text("symbol"), p.color("color", "text"));
            case "entry" -> entry(p);
            case "divider" -> divider(p);
            case "spacer" -> spacer(p);
            case "badge" -> badge(p);
            case "progress" -> progress(p);
            case "meter" -> meter(p);
            case "row" -> container(p, Box.Dir.ROW, Box.Align.CENTER);
            case "wrap" -> container(p, Box.Dir.WRAP, Box.Align.START);
            case "stack" -> container(p, Box.Dir.STACK, Box.Align.START);
            case "canvas" -> container(p, Box.Dir.CANVAS, Box.Align.START);
            case "grid" -> grid(p);
            case "panel" -> panel(p);
            case "button" -> button(p, p.text("label"), p.actions("click"));
            case "back" -> button(p, p.text("label"), List.of(Map.of("back", true)));
            case "close" -> button(p, p.text("label"), List.of(Map.of("close", true)));
            case "toggle", "checkbox" -> toggle(p);
            case "select" -> select(p);
            case "cycle" -> cycle(p);
            case "radio" -> radio(p);
            case "segmented" -> segmented(p);
            case "slider" -> slider(p);
            case "stepper" -> stepper(p);
            case "input", "textarea" -> input(p);
            case "tabs" -> tabs(p);
            case "list" -> list(p);
            case "pagination" -> pagination(p);
            case "breadcrumbs" -> breadcrumbs(p);
            default -> container(p, Box.Dir.COLUMN, Box.Align.STRETCH); // column, card, and a tab outside of tabs
        };
        shared(b, p);
        if (n.type().equals("card") && !p.actions("click").isEmpty() && p.flag("enabled")) b.action = click(out -> s.run(p.actions("click"), env, p.id(), out), evaluated(p.actions("click"), env), p.id());
        current = outer;
        into.add(b);
    }

    /** Applies the properties every component has. */
    private void shared(Box b, Props p) {
        b.path = p.n.path();
        b.type = p.n.type();
        b.line = p.n.line();
        b.id = p.text("id");
        if (p.has("width")) b.width = Layout.Size.parse(p.get("width"));
        if (p.has("height")) b.height = Layout.Size.parse(p.get("height"));
        b.minW = Math.max(b.minW, p.integer("minWidth", 0));
        b.maxW = Math.max(b.minW, p.integer("maxWidth", b.maxW));
        b.minH = Math.max(b.minH, p.integer("minHeight", 0));
        b.maxH = Math.max(b.minH, p.integer("maxHeight", b.maxH));
        if (p.has("padding")) b.pad = p.insets("padding");
        if (p.has("margin")) b.margin = p.insets("margin");
        if (p.has("grow")) b.grow = Math.max(0, p.number("grow", 0));
        if (p.has("shrink")) b.shrink = p.flag("shrink");
        if (p.has("background")) b.background = p.color("background", null);
        if (p.has("border")) b.border = p.color("border", null);
        b.colSpan = p.integer("columnSpan", 1);
        b.rowSpan = p.integer("rowSpan", 1);
        b.cx = p.integer("x", 0);
        b.cy = p.integer("y", 0);
        String t = p.text("tooltip");
        if (t != null && !t.isEmpty()) b.tooltip = t;
    }

    private Box container(Props p, Box.Dir dir, Box.Align align) {
        Box b = new Box(dir);
        flow(b, p, align);
        fill(b, p.n.children(), p.env);
        return b;
    }

    private void flow(Box b, Props p, Box.Align align) {
        b.gap = p.integer("gap", theme.size("gap"));
        b.align = p.has("align") ? align(p, "align") : align;
        b.justify = align(p, "justify");
    }

    private static Box.Align align(Props p, String k) { return Box.Align.valueOf(p.text(k).toUpperCase()); }

    private Box grid(Props p) {
        Box b = new Box(Box.Dir.GRID);
        flow(b, p, Box.Align.STRETCH);
        Object c = p.get("columns");
        List<Layout.Size> cols = new ArrayList<>();
        if (c instanceof List<?> l) for (Object o : l) {
            Layout.Size z = Layout.Size.parse(o);
            if (z == null) p.problem("columns", "expected pixels, 'auto', 'fill' or a percentage, not '" + Values.text(o) + "'");
            cols.add(z == null ? Layout.Size.FILL : z);
        } else {
            Double d = Values.number(c);
            if (d == null || d < 1 || d > 50) p.problem("columns", "expected a number from 1 to 50, or a list of widths");
            for (int i = 0; i < (d == null ? 1 : Math.max(1, Math.min(50, d))); i++) cols.add(Layout.Size.FILL);
        }
        b.columns = cols;
        fill(b, p.n.children(), p.env);
        return b;
    }

    private Box panel(Props p) {
        Box b = new Box(Box.Dir.COLUMN);
        flow(b, p, Box.Align.STRETCH);
        String t = p.text("title");
        if (t != null && !t.isEmpty()) b.add(label(t, theme.color("heading")));
        fill(b, p.n.children(), p.env);
        return b;
    }

    /** One scope per element of a repeated list. */
    private List<Env> elements(Props p, Object list) {
        List<Object> items = new ArrayList<>();
        if (list instanceof List<?> l) items.addAll(l);
        else if (list instanceof Map<?, ?> m) m.forEach((k, v) -> items.add(new LinkedHashMap<>(Map.of("key", k, "value", v == null ? "" : v))));
        else if (list instanceof Number n) for (long i = 1; i <= Math.min(Session.MAX_BOXES, n.longValue()); i++) items.add(i);
        else if (list != null) p.problem(p.comp.main(), "expected a list or a number, not '" + Values.text(list) + "'");
        String as = p.text("as");
        List<Env> out = new ArrayList<>();
        for (int i = 0; i < Math.min(items.size(), Session.MAX_BOXES); i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put(as, items.get(i));
            m.put(as + "_index", (long) i);
            Env e = p.env.with(m);
            e.key = p.env.key + "#" + i;
            out.add(e);
        }
        return out;
    }

    private void use(Box into, Props p) {
        Env env = p.env;
        String name = Values.text(env.value(p.n.props().get("component")));
        Layout.Template t = name.contains(":") ? s.host.template(name) : env.templates.get(name);
        String ns = name.contains(":") ? name.substring(0, name.indexOf(':')) : env.namespace;
        if (t == null && !name.contains(":") && !env.namespace.isEmpty()) t = s.host.template(env.namespace + ":" + name);
        if (t == null) { p.problem("", Layout.unknown("reusable component", name, env.templates.keySet())); return; }
        if (env.depth >= 20) { p.problem("", "'" + name + "' uses itself, or components are nested too deeply"); return; }
        Map<String, Object> params = new LinkedHashMap<>();
        for (var e : t.params().entrySet()) {
            Object v = p.n.props().get(e.getKey());
            if (v == null) {
                v = e.getValue();
                if (v == null && !p.n.props().containsKey(e.getKey()) ) problems.warn(p.n.line(), p.n.path(), "'" + name + "' gets no '" + e.getKey() + "'; it counts as empty");
            }
            try { params.put(e.getKey(), env.deep(v)); } catch (Expr.ExprException x) { p.problem(e.getKey(), x.getMessage()); }
        }
        for (String k : p.n.props().keySet())
            if (!k.equals("component") && !t.params().containsKey(k) && !Components.SHARED.containsKey(k)) p.problem(k, Layout.unknown("parameter", k, t.params().keySet()) + " of '" + name + "'");
        Env in = env.inside(params);
        in.slot = p.n.children();
        in.slotEnv = env;
        in.key = env.key + "/" + p.n.path();
        in.namespace = ns;
        if (name.contains(":")) in.templates = Map.of();
        // shared properties of the use (width, margin …) apply to a box around the component
        boolean own = p.n.props().keySet().stream().anyMatch(k -> Components.SHARED.containsKey(k) && !k.equals("visible"));
        if (!own) { fill(into, t.body(), in); return; }
        Box b = new Box(Box.Dir.COLUMN);
        b.gap = theme.size("gap");
        fill(b, t.body(), in);
        shared(b, p);
        into.add(b);
    }

    // ---- display ----

    private Box text(Props p, String t) {
        Box b = Box.text(Markup.parse(Font.clean(t), theme, p.color("color", "text"), p.flag("bold"), p.flag("italic")));
        if (p.has("maxLines")) b.maxLines = Math.max(1, p.integer("maxLines", 1));
        b.align = p.has("align") ? align(p, "align") : Box.Align.START;
        if (Font.clean(t).indexOf(Font.UNKNOWN) >= 0) problems.warn(p.n.line(), p.n.path(), "the Trellis font doesn't have every character of '" + (t.length() > 30 ? t.substring(0, 30) + "…" : t) + "'");
        return b;
    }

    private Box label(String t, int color) {
        Box b = Box.text(Markup.parse(Font.clean(t), theme, color, false, false));
        b.align = Box.Align.START;
        return b;
    }

    /** Text on one line, cut with an ellipsis. */
    private Box line(String t, int color) { Box b = label(t.replace('\n', ' '), color); b.maxLines = 1; return b; }

    private Box symbol(String name, int color) {
        String c = Font.symbol(name);
        Font.Glyph g = Font.glyph(c.codePointAt(0));
        int h = 0;
        for (int i = 2; i < g.rows().length; i++) if (g.rows()[i] != 0) h = i - 1;
        return Box.leaf(g.width(), h, b -> symbolAt(name, b.x, b.y, color));
    }

    private void symbolAt(String name, int x, int y, int color) {
        prims.add(new Prim.Text(x, y, new Font.Span(Font.symbol(name), color, false, false), false));
    }

    private Icons.Icon find(Props p, Object v) {
        if (v == null) return null;
        String id = s.host.itemId(v);
        if (id == null) id = Values.text(v);
        if (id.isEmpty() || id.equals("air") || id.equals("minecraft:air")) return null;
        Icons.Icon i = s.host.icons().get(id);
        if (i == null) problems.warn(p.n.line(), p.n.path(), s.host.icons().away(id) ? "the picture of '" + id + "' isn't in the resource pack yet; it will be when the pack is made again"
            : "there is no flat picture for '" + id + "'; a placeholder is drawn");
        return i;
    }

    private Box icon(Props p, Object v) {
        Icons.Icon i = find(p, v);
        if (i != null) return Box.leaf(i.width(), i.height(), b -> prims.add(new Prim.Icon(b.x, b.y, i)));
        boolean empty = v == null || Values.text(v).isEmpty() || Values.text(v).endsWith("air");
        return Box.leaf(16, 16, b -> {
            if (empty) return;
            frame(b.x + 1, b.y + 1, 14, 14, theme.color("field"), theme.color("muted"));
            symbolAt("question", b.x + 5, b.y + 5, theme.color("muted"));
        });
    }

    private Box item(Props p) {
        Object v = p.get("item");
        Box pic = icon(p, v);
        boolean slot = p.flag("slot");
        int count = p.integer("count", v == null ? 1 : s.host.itemCount(v)), o = slot ? 1 : 0;
        Box b = Box.leaf(16 + 2 * o, 16 + 2 * o, x -> {
            if (slot) frame(x.x, x.y, 18, 18, theme.color("slot"), theme.color("buttonBorder"));
            pic.x = x.x + o + (16 - pic.leafW) / 2;
            pic.y = x.y + o + (16 - pic.leafH) / 2;
            pic.draw.draw(pic);
            if (count != 1) {
                String t = String.valueOf(count);
                prims.add(new Prim.Text(x.x + o + 17 - Font.width(t, false), x.y + o + 8, new Font.Span(t, 0xFFFFFF, false, false), true));
            }
        });
        if (v != null) b.tooltip = s.host.itemTooltip(v);
        return b;
    }

    private Box entry(Props p) {
        Box b = new Box(Box.Dir.ROW);
        b.gap = p.integer("gap", theme.size("gap"));
        b.align = p.has("align") ? align(p, "align") : Box.Align.START;
        if (p.get("icon") != null) { Box i = icon(p, p.get("icon")); i.margin = new int[] {1, 0, 0, 0}; b.add(i); }
        Box col = new Box(Box.Dir.COLUMN);
        col.width = Layout.Size.FILL;
        col.add(label(p.text("heading"), theme.color("heading")));
        if (p.get("text") != null) col.add(label(p.text("text"), theme.color("muted")));
        return b.add(col);
    }

    private Box divider(Props p) {
        int c = p.color("color", "divider");
        if (p.flag("vertical")) {
            Box v = Box.leaf(1, 1, b -> prims.add(new Prim.Rect(b.x, b.y, 1, b.h, c)));
            v.height = Layout.Size.FILL;
            return v;
        }
        Box line = Box.leaf(1, 1, b -> prims.add(new Prim.Rect(b.x, b.y, b.w, 1, c)));
        line.intrinsic = false;
        String t = p.text("label");
        if (t == null || t.isEmpty()) return line;
        Box right = Box.leaf(1, 1, line.draw);
        line.width = right.width = Layout.Size.FILL;
        Box row = new Box(Box.Dir.ROW);
        row.gap = theme.size("gap");
        row.align = Box.Align.CENTER;
        return row.add(line, line(t, theme.color("muted")), right);
    }

    private Box spacer(Props p) {
        Object size = p.get("size");
        int n = size == null ? 0 : p.integer("size", 0);
        Box b = Box.leaf(n, n, null);
        if (size == null) b.grow = 1;
        return b;
    }

    private Box badge(Props p) {
        Box b = new Box(Box.Dir.ROW);
        b.intrinsic = true;
        b.pad = new int[] {1, 4, 1, 4};
        b.background = theme.color("badge");
        return b.add(line(p.text("text"), p.color("color", "text")));
    }

    private Box progress(Props p) {
        double max = p.number("max", 100), share = max <= 0 ? 0 : Math.max(0, Math.min(1, p.number("value", 0) / max));
        String t = p.text("label");
        boolean labelled = t != null && !t.isEmpty();
        Box b = labelled ? new Box(Box.Dir.ROW) : Box.leaf(20, 6, null);
        b.intrinsic = false;
        b.minH = labelled ? 13 : 6;
        int c = p.color("color", "fill");
        b.draw = x -> {
            frame(x.x, x.y, x.w, x.h, theme.color("track"), theme.color("buttonBorder"));
            int w = (int) Math.round((x.w - 2) * share);
            if (w > 0) prims.add(new Prim.Rect(x.x + 1, x.y + 1, w, x.h - 2, c));
        };
        if (labelled) {
            b.align = Box.Align.CENTER;
            b.justify = Box.Align.CENTER;
            b.pad = new int[] {1, 4, 1, 4};
            b.add(line(t, theme.color("text")));
        }
        return b;
    }

    private Box meter(Props p) {
        Box b = new Box(Box.Dir.WRAP);
        b.gap = p.integer("gap", -1);
        b.gapY = 1;
        double v = p.number("value", 0);
        int max = Math.max(0, Math.min(100, p.integer("max", 10)));
        Icons.Icon full = find(p, p.get("icon")), half = find(p, p.get("half")), empty = find(p, p.get("empty"));
        int w = full == null ? 9 : full.width(), h = full == null ? 9 : full.height();
        for (int i = 0; i < max; i++) {
            Icons.Icon top = v >= i + 0.75 ? full : v >= i + 0.25 ? half : null;
            b.add(Box.leaf(w, h, x -> {
                if (empty != null) prims.add(new Prim.Icon(x.x, x.y, empty));
                if (top != null) prims.add(new Prim.Icon(x.x, x.y, top));
            }));
        }
        return b;
    }

    // ---- controls ----

    private int click(Session.Click c) { return click(c, null, null); }

    private int click(Session.Click c, List<Object> actions, String id) {
        clicks.add(c);
        origins.add(new Origin(current, actions, id));
        return clicks.size() - 1;
    }

    private static List<Object> evaluated(List<Object> actions, Env env) {
        try { return Values.list(env.deep(actions)); } catch (Expr.ExprException e) { return actions; }
    }

    private void frame(int x, int y, int w, int h, int fill, int border) {
        prims.add(new Prim.Rect(x, y, w, h, border));
        if (w > 2 && h > 2) prims.add(new Prim.Rect(x + 1, y + 1, w - 2, h - 2, fill));
    }

    private enum Look { NORMAL, SELECTED, DISABLED }

    /** A raised button face. */
    private void face(int x, int y, int w, int h, Look look) {
        if (look == Look.DISABLED) { frame(x, y, w, h, theme.color("disabled"), theme.color("disabledBorder")); return; }
        String n = look == Look.SELECTED ? "selected" : "button";
        prims.add(new Prim.Rect(x, y, w, h, theme.color("buttonBorder")));
        prims.add(new Prim.Rect(x + 1, y + 1, w - 2, h - 2, theme.color(n + "Light")));
        prims.add(new Prim.Rect(x + 2, y + 2, w - 3, h - 3, theme.color(n + "Dark")));
        prims.add(new Prim.Rect(x + 2, y + 2, w - 4, h - 4, theme.color(n)));
    }

    private static Look look(boolean enabled, boolean selected) { return !enabled ? Look.DISABLED : selected ? Look.SELECTED : Look.NORMAL; }

    private int ink(Look l) { return theme.color(l == Look.DISABLED ? "disabledText" : l == Look.SELECTED ? "selectedText" : "buttonText"); }

    /** An empty button with centred content; {@code action} may be null. */
    private Box face(Look look, Session.Click action) {
        Box b = new Box(Box.Dir.ROW);
        b.gap = 4;
        b.align = b.justify = Box.Align.CENTER;
        b.pad = new int[] {3, 6, 3, 6};
        b.minH = theme.size("controlHeight");
        b.draw = x -> face(x.x, x.y, x.w, x.h, look);
        if (action != null && look != Look.DISABLED) b.action = click(action);
        return b;
    }

    private Box button(Props p, String label, List<Object> actions) {
        boolean on = p.flag("enabled");
        Look look = look(on, p.n.type().equals("button") && p.flag("selected"));
        String id = p.id();
        Box b = face(look, null);
        if (on) b.action = click(out -> s.run(actions, p.env, id, out), evaluated(actions, p.env), id);
        if (p.has("align")) b.justify = align(p, "align");
        if (!p.n.children().isEmpty()) fill(b, p.n.children(), p.env);
        else {
            if (p.n.type().equals("button") && p.get("icon") != null) b.add(icon(p, p.get("icon")));
            if (label != null && !label.isEmpty()) b.add(line(label, on && p.n.type().equals("button") && p.has("color") ? p.color("color", "buttonText") : ink(look)));
        }
        controls.add(new Frame.Control(id, p.n.type(), null, null, on, b));
        return b;
    }

    /** Everything the value controls have in common. */
    private final class Value {
        final Props p;
        final String id, key;
        final boolean on;

        Value(Props p, Object def) {
            this.p = p;
            id = p.id();
            String b = p.text("bind");
            key = b != null ? b : id;
            on = p.flag("enabled");
            Object d = p.has("default") ? p.get("default") : def;
            if (d != null) s.defaults.putIfAbsent(key, d);
        }

        Object get() {
            Object v = s.get(key);
            return v;
        }

        void set(Object v, List<Frame.Effect> out) { s.changed(id, key, v, p.actions("change"), p.env, out); }

        Session.Click to(Object v) { return out -> set(v, out); }

        Box done(Box b) { controls.add(new Frame.Control(id, p.n.type(), key, s.get(key), on, b)); return b; }

        /** A label on the left with the control on the right, or only the control. */
        Box labelled(Box control) {
            String t = p.text("label");
            if (t == null || t.isEmpty()) return done(control);
            Box row = new Box(Box.Dir.ROW);
            row.gap = theme.size("gap");
            row.align = Box.Align.CENTER;
            Box l = label(t, theme.color(on ? "text" : "disabledText"));
            l.width = Layout.Size.FILL;
            if (control.width.auto() && !control.intrinsic) control.width = new Layout.Size(-1, Math.max(10, Math.min(90, theme.size("controlWidth"))), false);
            return done(row.add(l, control));
        }
    }

    private Box toggle(Props p) {
        boolean box = p.n.type().equals("checkbox");
        Value v = new Value(p, false);
        boolean is = Values.truthy(v.get());
        Look look = look(v.on, is);
        Box mark = box ? Box.leaf(13, 13, b -> {
            frame(b.x, b.y, 13, 13, theme.color(v.on ? "field" : "disabled"), theme.color(v.on ? "fieldBorder" : "disabledText"));
            if (is) symbolAt("check", b.x + 2, b.y + 3, theme.color(v.on ? "success" : "disabledText"));
        }) : Box.leaf(26, 14, b -> {
            frame(b.x, b.y, 26, 14, theme.color(!v.on ? "disabled" : is ? "fill" : "track"), theme.color("buttonBorder"));
            prims.add(new Prim.Rect(is ? b.x + 14 : b.x + 2, b.y + 2, 10, 10, theme.color(v.on ? "knob" : "disabledText")));
        });
        Box b = new Box(Box.Dir.ROW);
        b.gap = theme.size("gap");
        b.align = Box.Align.CENTER;
        b.minH = box ? 14 : 16;
        String t = p.text("label");
        Box l = label(t == null ? "" : t, theme.color(v.on ? "text" : "disabledText"));
        if (box) { b.add(mark); if (t != null) b.add(l); }
        else { if (t != null && !t.isEmpty()) { l.width = Layout.Size.FILL; b.add(l); } b.add(mark); }
        if (look != Look.DISABLED) b.action = click(v.to(!is));
        return v.done(b);
    }

    private record Option(Object value, String label, boolean enabled) {}

    private List<Option> options(Props p) {
        List<Option> out = new ArrayList<>();
        Object o = p.get("options");
        if (o instanceof List<?> l) for (Object x : l) {
            if (x instanceof Map<?, ?> m) {
                Object val = m.get("value");
                out.add(option(val == null ? m.get("label") : val, m));
            } else out.add(new Option(x, Values.text(x), true));
        }
        else Values.map(o).forEach((k, x) -> out.add(x instanceof Map<?, ?> m ? option(Values.scalar(k) == null ? k : Values.scalar(k), m) : new Option(Values.scalar(k) == null ? k : Values.scalar(k), Values.text(x), true)));
        if (out.isEmpty()) p.problem("options", "there is nothing to choose from");
        return out;
    }

    private static Option option(Object value, Map<?, ?> m) {
        Object l = m.get("label"), e = m.get("enabled");
        return new Option(value, Values.text(l == null ? value : l), e == null || Values.truthy(e));
    }

    private static int chosen(List<Option> options, Object v) {
        for (int i = 0; i < options.size(); i++) if (Values.same(options.get(i).value, v)) return i;
        return -1;
    }

    private Box select(Props p) {
        Value v = new Value(p, null);
        List<Option> options = options(p);
        int at = chosen(options, v.get()), rows = Math.max(2, Math.min(15, p.integer("rows", 6)));
        String uiKey = "open";
        boolean open = v.on && v.id.equals(s.ui.get(uiKey));
        Box b = new Box(Box.Dir.ROW);
        b.gap = 4;
        b.align = Box.Align.CENTER;
        b.pad = new int[] {3, 5, 3, 5};
        b.minH = theme.size("controlHeight");
        b.draw = x -> frame(x.x, x.y, x.w, x.h, theme.color(v.on ? "field" : "disabled"), theme.color(open ? "text" : v.on ? "fieldBorder" : "disabledBorder"));
        Box t = line(at < 0 ? p.text("placeholder") : options.get(at).label, theme.color(!v.on ? "disabledText" : at < 0 ? "placeholder" : "fieldText"));
        t.width = Layout.Size.FILL;
        b.add(t, symbol(open ? "up" : "down", theme.color(v.on ? "fieldText" : "disabledText")));
        String pageKey = "page:" + v.id;
        if (v.on) b.action = click(out -> {
            if (open) s.ui.remove(uiKey);
            else { s.ui.put(uiKey, v.id); s.ui.put(pageKey, Math.max(0, at) / rows); }
        });
        if (open) popups.add(() -> {
            current = p.n;
            int pages = (options.size() + rows - 1) / rows, page = Math.min(pages - 1, s.ui.get(pageKey) instanceof Integer i ? i : 0);
            int shown = Math.min(rows, options.size()), rh = 14, ph = shown * rh + 2 + (pages > 1 ? rh : 0);
            // below when it fits, else above when it fits there, else below and the layout gets longer
            boolean above = b.y + b.h + ph > contentHeight && b.y - ph >= 0;
            int x = b.x, y = above ? b.y - ph + 1 : b.y + b.h - 1, w = b.w;
            // a click next to the list closes it and reaches nothing below
            prims.add(new Prim.Hit(0, 0, Math.max(8, s.layout.props.get("width") instanceof Number n ? n.intValue() : 320), Math.max(contentHeight, y + ph), click(out -> s.ui.remove(uiKey)), null));
            frame(x, y, w, ph, theme.color("field"), theme.color("text"));
            for (int i = 0; i < shown; i++) {
                int k = page * rows + i;
                if (k >= options.size()) break;
                Option o = options.get(k);
                int ry = y + 1 + i * rh;
                if (k == at) prims.add(new Prim.Rect(x + 1, ry, w - 2, rh, theme.color("selected")));
                spans(Font.ellipsize(Markup.parse(Font.clean(o.label), theme, theme.color(!o.enabled ? "disabledText" : k == at ? "selectedText" : "fieldText"), false, false), w - 10), x + 5, ry + 2);
                prims.add(new Prim.Hit(x + 1, ry, w - 2, rh, click(out -> { if (!o.enabled) return; s.ui.remove(uiKey); v.set(o.value, out); }), null));
            }
            if (pages > 1) {
                int ry = y + 1 + shown * rh;
                prims.add(new Prim.Rect(x + 1, ry, w - 2, 1, theme.color("divider")));
                String n = (page + 1) + " / " + pages;
                spans(List.of(new Font.Span(n, theme.color("muted"), false, false)), x + (w - Font.width(n, false)) / 2, ry + 3);
                symbolAt("left", x + 8, ry + 4, theme.color(page > 0 ? "fieldText" : "disabledText"));
                symbolAt("right", x + w - 12, ry + 4, theme.color(page < pages - 1 ? "fieldText" : "disabledText"));
                prims.add(new Prim.Hit(x + 1, ry, w / 2 - 1, rh, click(out -> s.ui.put(pageKey, Math.max(0, page - 1))), null));
                prims.add(new Prim.Hit(x + w / 2, ry, w - w / 2 - 1, rh, click(out -> s.ui.put(pageKey, Math.min(pages - 1, page + 1))), null));
            }
        });
        return v.labelled(b);
    }

    private Box cycle(Props p) {
        Value v = new Value(p, null);
        List<Option> options = options(p);
        int at = chosen(options, v.get()), next = -1;
        for (int i = 1; i <= options.size() && next < 0; i++) if (options.get((at + i) % options.size()).enabled) next = (at + i) % options.size();
        Look look = look(v.on && next >= 0, false);
        int to = next;
        Box b = face(look, out -> v.set(options.get(to).value, out));
        b.add(line(at < 0 ? "–" : options.get(at).label, ink(look)));
        return v.labelled(b);
    }

    private Box radio(Props p) {
        Value v = new Value(p, null);
        List<Option> options = options(p);
        int at = chosen(options, v.get());
        Box col = new Box(Box.Dir.COLUMN);
        col.gap = p.integer("gap", 2);
        String t = p.text("label");
        if (t != null && !t.isEmpty()) col.add(label(t, theme.color(v.on ? "text" : "disabledText")));
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            boolean on = v.on && o.enabled, is = i == at;
            Box mark = Box.leaf(8, 8, b -> {
                symbolAt("ring", b.x, b.y, theme.color(on ? "fieldBorder" : "disabledText"));
                if (is) symbolAt("dot", b.x + 2, b.y + 2, theme.color(on ? "success" : "disabledText"));
            });
            Box row = new Box(Box.Dir.ROW);
            row.gap = 5;
            row.align = Box.Align.CENTER;
            row.minH = 12;
            row.add(mark, label(o.label, theme.color(on ? "text" : "disabledText")));
            if (on) row.action = click(v.to(o.value));
            col.add(row);
        }
        return v.done(col);
    }

    private Box segmented(Props p) {
        Value v = new Value(p, null);
        List<Option> options = options(p);
        int at = chosen(options, v.get());
        Box row = new Box(Box.Dir.ROW);
        row.gap = -1; // neighbours share their border
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            Look look = look(v.on && o.enabled, i == at);
            Box b = face(look, v.to(o.value));
            b.pad = new int[] {3, 4, 3, 4};
            b.width = Layout.Size.FILL;
            row.add(b.add(line(o.label, ink(look))));
        }
        return v.labelled(row);
    }

    static Object snap(double v, double min, double max, double step) {
        if (step > 0) v = min + Math.rint((v - min) / step) * step;
        v = Math.max(min, Math.min(max, v));
        return Values.normal(Math.rint(v * 1e6) / 1e6);
    }

    private final class Range {
        final double min, max, step, now;
        final Value v;

        Range(Props p) {
            List<Object> r = Values.list(p.get("range"));
            Double a = r.size() == 2 ? Values.number(r.get(0)) : null, b = r.size() == 2 ? Values.number(r.get(1)) : null;
            if (a == null || b == null || b < a) p.problem("range", "expected two numbers, the smaller one first");
            min = a == null ? 0 : a;
            max = b == null || b < min ? min : b;
            double st = p.number("step", 1);
            if (st <= 0) p.problem("step", "has to be larger than 0");
            step = st <= 0 ? 1 : st;
            v = new Value(p, Values.normal(min));
            Double n = Values.number(v.get());
            now = n == null ? min : Math.max(min, Math.min(max, n));
        }

        Object snapped(double x) { return snap(x, min, max, step); }

        /** Opens Minecraft's own slider for an exact value. */
        Session.Click exact() {
            return out -> {
                s.editActions = v.p.actions("change");
                s.editEnv = v.p.env;
                s.edit(new Frame.Edit(v.id, v.key, plainLabel(v.p), snapped(now), true, false, 0, min, max, step), out);
            };
        }

        Box number() {
            Box n = line(Values.text(snapped(now)), theme.color(v.on ? "text" : "disabledText"));
            int w = Math.max(Font.width(Values.text(snapped(min)), false), Font.width(Values.text(snapped(max)), false));
            n.minW = Math.max(16, w + 2);
            n.align = Box.Align.CENTER;
            n.shrink = false;
            if (v.on) { n.action = click(exact()); n.tooltip = "Click to set exactly"; }
            return n;
        }
    }

    private static String plainLabel(Props p) { String t = p.text("label"); return t == null || t.isEmpty() ? p.id() : Markup.plain(t); }

    private Box slider(Props p) {
        Range r = new Range(p);
        Box track = Box.leaf(60, 14, b -> {
            int inner = b.w - 8, at = r.max == r.min ? 0 : (int) Math.round(inner * (r.now - r.min) / (r.max - r.min));
            frame(b.x, b.y + 4, b.w, 6, theme.color(r.v.on ? "track" : "disabled"), theme.color("buttonBorder"));
            if (r.v.on && at > 0) prims.add(new Prim.Rect(b.x + 1, b.y + 5, at + 3, 4, theme.color("fill")));
            face(b.x + at, b.y, 8, 14, look(r.v.on, false));
            if (!r.v.on || r.max <= r.min) return;
            current = p.n;
            // one click area per step, or as many as fit at the smallest size that can be clicked
            int n = (int) Math.min(Math.max(2, b.w / 8), Math.floor((r.max - r.min) / r.step + 1e-9) + 1);
            for (int i = 0; i < n; i++) {
                int from = b.w * i / n, to = b.w * (i + 1) / n;
                Object value = r.snapped(n == 1 ? r.min : r.min + (r.max - r.min) * i / (n - 1));
                prims.add(new Prim.Hit(b.x + from, b.y, to - from, b.h, click(r.v.to(value)), Values.text(value)));
            }
        });
        track.intrinsic = false;
        track.leafMin = 40;
        track.width = Layout.Size.FILL;
        Box row = new Box(Box.Dir.ROW);
        row.gap = 4;
        row.align = Box.Align.CENTER;
        row.minH = 16;
        return r.v.labelled(row.add(track, r.number()));
    }

    private Box stepper(Props p) {
        Range r = new Range(p);
        Box row = new Box(Box.Dir.ROW);
        row.gap = 4;
        row.align = Box.Align.CENTER;
        row.intrinsic = true;
        Box less = face(look(r.v.on && r.now > r.min, false), r.v.to(r.snapped(r.now - r.step))), more = face(look(r.v.on && r.now < r.max, false), r.v.to(r.snapped(r.now + r.step)));
        for (Box b : List.of(less, more)) { b.pad = new int[4]; b.width = new Layout.Size(16, -1, false); b.minH = 16; }
        less.add(symbol("minus", ink(look(r.v.on && r.now > r.min, false))));
        more.add(symbol("plus", ink(look(r.v.on && r.now < r.max, false))));
        return r.v.labelled(row.add(less, r.number(), more));
    }

    private Box input(Props p) {
        boolean many = p.n.type().equals("textarea");
        Value v = new Value(p, "");
        String now = Values.text(v.get());
        Box b = new Box(Box.Dir.ROW);
        b.gap = 4;
        b.align = many ? Box.Align.START : Box.Align.CENTER;
        b.pad = many ? new int[] {4, 5, 4, 5} : new int[] {3, 5, 3, 5};
        b.minH = theme.size("controlHeight");
        b.draw = x -> frame(x.x, x.y, x.w, x.h, theme.color(v.on ? "field" : "disabled"), theme.color(v.on ? "fieldBorder" : "disabledBorder"));
        // typed text is shown as it is, without reading tags in it
        int color = theme.color(!v.on ? "disabledText" : now.isEmpty() ? "placeholder" : "fieldText");
        Box t = Box.text(List.of(new Font.Span(Font.clean(now.isEmpty() ? p.text("placeholder") : many ? now : now.replace('\n', ' ')), color, false, false)));
        t.align = Box.Align.START;
        t.width = Layout.Size.FILL;
        t.maxLines = many ? Math.max(1, Math.min(20, p.integer("lines", 3))) : 1;
        if (many) t.minH = t.maxLines * Font.LINE;
        b.add(t, symbol("pencil", theme.color(v.on ? "muted" : "disabledText")));
        if (v.on) b.action = click(out -> {
            s.editActions = p.actions("change");
            s.editEnv = p.env;
            s.edit(new Frame.Edit(v.id, v.key, plainLabel(p), now, false, many, Math.max(1, Math.min(10_000, p.integer("maxLength", 100))), 0, 0, 0), out);
        });
        if (!many) return v.labelled(b);
        String l = p.text("label");
        if (l == null || l.isEmpty()) return v.done(b);
        Box col = new Box(Box.Dir.COLUMN);
        col.gap = 2;
        return v.done(col.add(label(l, theme.color(v.on ? "text" : "disabledText")), b));
    }

    // ---- navigation ----

    private Box tabs(Props p) {
        List<Props> tabs = new ArrayList<>();
        for (Node n : p.n.children()) {
            if (!n.type().equals("tab")) { problems.error(n.line(), n.path(), "tabs can only contain 'tab'"); continue; }
            Props t = new Props(n, p.env);
            if (t.flag("visible")) tabs.add(t);
        }
        String id = p.id(), bind = p.text("bind"), key = "tab:" + id;
        Object now = bind != null ? s.get(bind) : s.ui.get(key);
        int at = 0;
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).id().equals(now)) at = i;
        Box row = new Box(Box.Dir.ROW);
        row.gap = -1;
        for (int i = 0; i < tabs.size(); i++) {
            Props t = tabs.get(i);
            Look look = look(t.flag("enabled"), i == at);
            Box b = face(look, out -> { if (bind != null) s.changed(id, bind, t.id(), List.of(), p.env, out); else s.ui.put(key, t.id()); });
            b.width = Layout.Size.FILL;
            if (t.get("icon") != null) b.add(icon(t, t.get("icon")));
            String l = t.text("label");
            if (l != null && !l.isEmpty()) b.add(line(l, ink(look)));
            if (t.text("tooltip") != null) b.tooltip = t.text("tooltip");
            row.add(b);
        }
        Box col = new Box(Box.Dir.COLUMN);
        col.gap = p.integer("gap", theme.size("gap"));
        col.add(row);
        if (!tabs.isEmpty()) {
            Box body = new Box(Box.Dir.COLUMN);
            body.gap = tabs.get(at).integer("gap", theme.size("gap"));
            fill(body, tabs.get(at).n.children(), p.env);
            body.path = tabs.get(at).n.path();
            col.add(body);
        }
        controls.add(new Frame.Control(id, "tabs", bind, tabs.isEmpty() ? null : tabs.get(at).id(), true, col));
        return col;
    }

    private Box list(Props p) {
        List<Env> all = elements(p, p.get("list"));
        String key = "page:" + p.id();
        int rows = Math.max(1, p.integer("rows", 5)), pages = Math.max(1, (all.size() + rows - 1) / rows);
        int page = Math.min(pages - 1, s.ui.get(key) instanceof Integer i ? i : 0);
        Box col = new Box(Box.Dir.COLUMN);
        col.gap = p.integer("gap", theme.size("gap"));
        if (all.isEmpty() && p.text("empty") != null) col.add(label(p.text("empty"), theme.color("muted")));
        for (Env e : all.subList(page * rows, Math.min(all.size(), (page + 1) * rows))) fill(col, p.n.children(), e);
        if (pages > 1) col.add(pages(page, pages, n -> out -> s.ui.put(key, n)));
        return col;
    }

    private Box pages(int page, int pages, java.util.function.IntFunction<Session.Click> to) {
        Box row = new Box(Box.Dir.ROW);
        row.gap = 8;
        row.align = row.justify = Box.Align.CENTER;
        Look l = look(page > 0, false), r = look(page < pages - 1, false);
        Box less = face(l, to.apply(page - 1)), more = face(r, to.apply(page + 1));
        for (Box b : List.of(less, more)) { b.pad = new int[4]; b.width = new Layout.Size(20, -1, false); b.minH = 16; }
        return row.add(less.add(symbol("left", ink(l))), line((page + 1) + " / " + pages, theme.color("muted")), more.add(symbol("right", ink(r))));
    }

    private Box pagination(Props p) {
        Value v = new Value(p, 1L);
        int pages = Math.max(1, p.integer("pages", 1));
        Double now = Values.number(v.get());
        int page = Math.max(1, Math.min(pages, now == null ? 1 : now.intValue())) - 1;
        return v.done(pages(page, pages, n -> v.to((long) n + 1)));
    }

    private Box breadcrumbs(Props p) {
        Box row = new Box(Box.Dir.WRAP);
        row.gap = 5;
        row.align = Box.Align.CENTER;
        List<Object> items = Values.list(p.get("items"));
        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> m = Values.map(items.get(i));
            if (i > 0) row.add(symbol("right", theme.color("muted")));
            Object open = m.get("open");
            Box t = line(m.isEmpty() ? Values.text(items.get(i)) : Values.text(m.get("label")), theme.color(open != null ? "accent" : i == items.size() - 1 ? "text" : "muted"));
            t.intrinsic = true;
            if (open != null) t.action = click(out -> out.add(new Frame.Effect(Frame.Effect.Kind.OPEN, p.id(), Values.text(open), null)), List.of(Map.of("open", open)), p.id());
            row.add(t);
        }
        return row;
    }

    private void footer(Node n, Env env, List<Frame.Footer> out) {
        Props p = new Props(n, env);
        if (!List.of("button", "close", "back").contains(n.type())) { p.problem("", "'actions' can only contain buttons; '" + n.type() + "' belongs in 'body'"); return; }
        if (!p.flag("visible")) return;
        List<Object> a = n.type().equals("button") ? p.actions("click") : List.of(Map.of(n.type(), true));
        List<Object> actions = a.isEmpty() ? List.of(Map.of("close", true)) : a;
        current = n;
        boolean on = p.flag("enabled");
        String id = p.id(), t = p.text("label"), tip = p.text("tooltip");
        if (!n.children().isEmpty()) p.problem("children", "Minecraft draws the buttons in 'actions' itself, so they can only have a label");
        Layout.Size w = Layout.Size.parse(p.get("width"));
        out.add(new Frame.Footer(id, on ? Values.text(t) : "<dark_gray>" + Markup.plain(Values.text(t)), tip, w != null && w.px() > 0 ? w.px() : 150,
            on ? click(o -> s.run(actions, env, id, o), evaluated(actions, env), id) : -1, actions.stream().allMatch(x -> LEAVING.contains(Values.map(x).keySet().iterator().next()))));
    }

    // ---- painting ----

    private void spans(List<Font.Span> line, int x, int y) {
        for (Font.Span t : line) {
            if (!t.text().isBlank()) prims.add(new Prim.Text(x, y, t, theme.flag("textShadow")));
            x += Font.width(t.text(), t.bold()) + 1;
        }
    }

    private void paint(Box b) {
        if (b.background >= 0 && b.border >= 0) frame(b.x, b.y, b.w, b.h, b.background, b.border);
        else if (b.background >= 0) prims.add(new Prim.Rect(b.x, b.y, b.w, b.h, b.background));
        else if (b.border >= 0 && b.w > 1 && b.h > 1) {
            prims.add(new Prim.Rect(b.x, b.y, b.w, 1, b.border));
            prims.add(new Prim.Rect(b.x, b.y + b.h - 1, b.w, 1, b.border));
            prims.add(new Prim.Rect(b.x, b.y, 1, b.h, b.border));
            prims.add(new Prim.Rect(b.x + b.w - 1, b.y, 1, b.h, b.border));
        }
        if (b.action >= 0 || b.tooltip != null) prims.add(new Prim.Hit(b.x, b.y, b.w, b.h, b.action, b.tooltip));
        if (b.draw != null) b.draw.draw(b);
        if (b.lines != null) {
            int y = b.y + b.pad[0];
            for (List<Font.Span> l : b.lines) {
                int free = b.w - b.pad[1] - b.pad[3] - Font.width(l);
                spans(l, b.x + b.pad[3] + (b.align == Box.Align.CENTER ? Math.floorDiv(free, 2) : b.align == Box.Align.END ? free : 0), y);
                y += Font.LINE;
            }
        }
        for (Box c : b.children) paint(c);
    }
}
