package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One layout as authored: the same normal form for JSON, YAML, Skript, Java and the studio. Immutable. */
public final class Layout {
    /** A reusable component: parameters with their defaults, and a body that can use them. */
    public record Template(String name, Map<String, Object> params, List<Node> body, int line) {
        public SMap toMap() {
            SMap m = new SMap();
            boolean plain = params.values().stream().allMatch(v -> v == null);
            m.put("params", plain ? new ArrayList<Object>(params.keySet()) : new LinkedHashMap<>(params));
            m.put("body", Node.list(body));
            return m;
        }
    }

    public final Map<String, Object> props;
    public final List<Node> body, actions;
    public final Map<String, Template> components;

    private Layout(Map<String, Object> props, List<Node> body, List<Node> actions, Map<String, Template> components) {
        this.props = props; this.body = body; this.actions = actions; this.components = components;
    }

    /** Reads a layout from parsed JSON or YAML. Mistakes go to {@code problems}; what is usable is kept. */
    public static Layout read(Object source, Problems problems) {
        Reader r = new Reader(problems);
        if (!(source instanceof Map<?, ?>)) {
            problems.error(1, "", "a layout is a map with a title and a body");
            return new Layout(Map.of(), List.of(), List.of(), Map.of());
        }
        Map<String, Object> m = Values.map(source), props = new LinkedHashMap<>();
        for (var e : m.entrySet()) {
            String k = e.getKey();
            Components.Prop p = Components.LAYOUT.get(k);
            if (p == null) { problems.error(line(m, k), k, unknown("layout property", k, Components.LAYOUT.keySet())); continue; }
            if (p.kind() == Components.Kind.NODES || k.equals("components")) continue;
            r.check(p, e.getValue(), k, line(m, k));
            props.put(k, k.equals("on") ? r.events(e.getValue(), List.of("open", "close", "submit", "cancel", "change"), "on", line(m, k)) : e.getValue());
        }
        if (m.get("styles") instanceof Map<?, ?> s) checkStyles(Values.map(s), problems);
        return new Layout(props, r.nodes(m.get("body"), "body", line(m, "body"), 0), r.nodes(m.get("actions"), "actions", line(m, "actions"), 0),
            templates(m.get("components"), problems));
    }

    public static Layout parse(String text, Problems problems) {
        try {
            return read(Source.parse(text), problems);
        } catch (Source.ParseException e) {
            problems.error(e.line, "", e.getMessage());
            return new Layout(Map.of(), List.of(), List.of(), Map.of());
        }
    }

    static void checkStyles(Map<String, Object> styles, Problems problems) {
        Reader r = new Reader(problems);
        for (var s : styles.entrySet()) {
            String at = "styles." + s.getKey();
            int line = line(styles, s.getKey());
            if (!(s.getValue() instanceof Map<?, ?>)) { problems.error(line, at, "a style is a map of properties"); continue; }
            Map<String, Object> m = Values.map(s.getValue());
            for (var e : m.entrySet()) {
                Components.Prop p = Components.SHARED.get(e.getKey());
                for (Components.Comp c : Components.all()) if (p == null) p = c.props().get(e.getKey());
                if (p == null) problems.error(line(m, e.getKey()), at, unknown("property", e.getKey(), Components.SHARED.keySet()));
                else r.check(p, e.getValue(), at + "." + e.getKey(), line(m, e.getKey()));
            }
        }
    }

    /** Reads a map of reusable components: {@code name: {params: […], body: […]}}. */
    public static Map<String, Template> templates(Object source, Problems problems) {
        Map<String, Template> out = new LinkedHashMap<>();
        if (source == null) return out;
        if (!(source instanceof Map<?, ?>)) { problems.error(0, "components", "expected a map of component names"); return out; }
        Map<String, Object> m = Values.map(source);
        for (var e : m.entrySet()) out.put(e.getKey(), template(e.getKey(), e.getValue(), "components." + e.getKey(), line(m, e.getKey()), problems));
        return out;
    }

    public static Template template(String name, Object source, String path, int line, Problems problems) {
        Reader r = new Reader(problems);
        Map<String, Object> m = Values.map(source), params = new LinkedHashMap<>();
        if (!(source instanceof Map<?, ?>)) problems.error(line, path, "expected params and a body");
        Object ps = m.get("params");
        if (ps instanceof List<?> l) for (Object o : l) params.put(Values.text(o), null);
        else if (ps instanceof Map<?, ?> d) params.putAll(Values.map(d));
        else if (ps != null) problems.error(line(m, "params"), path + ".params", "expected a list of names, or a map of names to defaults");
        for (String k : m.keySet()) if (!k.equals("params") && !k.equals("body")) problems.error(line(m, k), path, unknown("property", k, List.of("params", "body")));
        return new Template(name, params, r.nodes(m.get("body"), path + ".body", line(m, "body"), 0), line);
    }

    public SMap toMap() {
        SMap m = new SMap();
        for (String k : Components.LAYOUT.keySet()) {
            if (props.containsKey(k)) m.put(k, props.get(k));
            else if (k.equals("body")) m.put("body", Node.list(body));
            else if (k.equals("actions") && !actions.isEmpty()) m.put("actions", Node.list(actions));
            else if (k.equals("components") && !components.isEmpty()) {
                SMap c = new SMap();
                components.forEach((n, t) -> c.put(n, t.toMap()));
                m.put("components", c);
            }
        }
        return m;
    }

    static int line(Map<String, Object> m, String key) { return m instanceof SMap s ? s.lineOf(key) : 0; }

    static String unknown(String what, String name, Iterable<String> known) {
        String near = Components.closest(name, known);
        return "unknown " + what + " '" + name + "'" + (near == null ? "" : "; did you mean '" + near + "'?");
    }

    static final class Reader {
        private final Problems problems;
        private int count;

        Reader(Problems problems) { this.problems = problems; }

        List<Node> nodes(Object v, String path, int line, int depth) {
            if (v == null) return List.of();
            List<Node> out = new ArrayList<>();
            if (v instanceof List<?> l) {
                for (int i = 0; i < l.size(); i++) { Node n = node(l.get(i), path + "[" + i + "]", line, depth); if (n != null) out.add(n); }
            } else {
                Node n = node(v, path, line, depth);
                if (n != null) out.add(n);
            }
            return List.copyOf(out);
        }

        private Node node(Object v, String path, int line, int depth) {
            if (depth > 60) { problems.error(line, path, "components are nested too deeply"); return null; }
            if (++count > 5000) { if (count == 5001) problems.error(line, path, "more than 5000 components"); return null; }
            if (v instanceof String || v instanceof Number) {
                return new Node("text", new SMap(Map.of("text", v)), List.of(), List.of(), path, line);
            }
            if (!(v instanceof Map<?, ?>) || ((Map<?, ?>) v).isEmpty()) { problems.error(line, path, "expected a component, such as 'text: Hello'"); return null; }
            Map<String, Object> m = Values.map(v);
            if (m instanceof SMap s && s.line > 0) line = s.line;
            String first = m.keySet().iterator().next(), type;
            boolean expanded = m.containsKey("type");
            if (expanded) type = Values.text(m.get("type"));
            else type = first;
            Components.Comp c = Components.get(type);
            if (c == null) {
                problems.error(line, path, unknown("component", type, Components.all().stream().map(Components.Comp::name).toList())
                    + (expanded ? "" : " (the first name in a component is its type)"));
                return null;
            }
            Map<String, Object> props = new LinkedHashMap<>();
            Object kids = null, other = null;
            SMap on = new SMap(line);
            for (var e : m.entrySet()) {
                String k = e.getKey();
                Object x = e.getValue();
                int at = line(m, k);
                if (expanded && k.equals("type")) continue;
                if (!expanded && k.equals(type) && k.equals(first)) {
                    if (c.main().equals("children")) { kids = x; continue; }
                    k = c.main();
                    if (x == null) continue;
                }
                if (k.equals("children") || k.equals("template")) {
                    if (kids != null) problems.error(at, path, "children are given twice");
                    if (!c.children()) problems.error(at, path, "'" + type + "' can't have children");
                    else kids = x;
                } else if (k.equals("else") && type.equals("if")) other = x;
                else if (k.equals("on")) on.putAll(events(x, List.of("click", "change"), path + ".on", at));
                else if (c.props().containsKey(k) || Components.SHARED.containsKey(k)) {
                    Components.Prop p = c.props().containsKey(k) ? c.props().get(k) : Components.SHARED.get(k);
                    check(p, x, path + "." + k, at);
                    props.put(k, x);
                } else if (Components.ACTIONS.containsKey(k) && (type.equals("button") || type.equals("card"))) {
                    SMap one = new SMap(at);
                    one.put(k, x, at);
                    if (m.containsKey("args") && ARGS.contains(k)) one.put("args", m.get("args"));
                    on.put("click", append(on.get("click"), one));
                } else if (k.equals("args") && ARGS.stream().anyMatch(m::containsKey)) continue;
                else if (type.equals("use")) props.put(k, x);
                else {
                    List<String> known = new ArrayList<>(c.props().keySet());
                    known.addAll(Components.SHARED.keySet());
                    if (c.children()) known.add("children");
                    if (type.equals("button")) known.addAll(Components.ACTIONS.keySet());
                    problems.error(at, path, unknown("property", k, known) + " on '" + type + "'");
                }
            }
            if (!on.isEmpty()) props.put("on", on);
            if (kids != null && !c.children()) kids = null;
            return new Node(type, props, nodes(kids, path + ".children", line, depth + 1), nodes(other, path + ".else", line, depth + 1), path, line);
        }

        private static List<Object> append(Object list, Object more) {
            List<Object> l = new ArrayList<>(Values.list(list));
            l.add(more);
            return l;
        }

        /** Actions that carry {@code args}. */
        private static final List<String> ARGS = List.of("emit", "function");

        /** Normal form of {@code on}: event name → list of actions, each a map that starts with the action's name. */
        SMap events(Object v, List<String> allowed, String path, int line) {
            SMap out = new SMap(line);
            if (!(v instanceof Map<?, ?>)) { problems.error(line, path, "expected event names with actions, such as 'click: close'"); return out; }
            Map<String, Object> m = Values.map(v);
            for (var e : m.entrySet()) {
                int at = line(m, e.getKey());
                if (!allowed.contains(e.getKey())) { problems.error(at, path, unknown("event", e.getKey(), allowed)); continue; }
                List<Object> actions = new ArrayList<>();
                for (Object a : e.getValue() instanceof List<?> l ? l : List.of(e.getValue() == null ? "" : e.getValue())) {
                    if (a instanceof String s) { SMap one = new SMap(at); one.put(s, true, at); a = one; }
                    if (!(a instanceof Map<?, ?> am) || am.isEmpty()) { problems.error(at, path + "." + e.getKey(), "expected an action"); continue; }
                    Map<String, Object> am2 = Values.map(am);
                    String kind = am2.keySet().iterator().next();
                    if (!Components.ACTIONS.containsKey(kind)) { problems.error(at, path + "." + e.getKey(), unknown("action", kind, Components.ACTIONS.keySet())); continue; }
                    for (String k : am2.keySet()) if (!k.equals(kind) && !(k.equals("args") && ARGS.contains(kind)))
                        problems.error(line(am2, k), path + "." + e.getKey(), "'" + k + "' doesn't belong to the action '" + kind + "'; write several actions as a list");
                    if (kind.equals("set") && !(am2.get(kind) instanceof Map)) { problems.error(at, path + "." + e.getKey(), "'set' needs a map of names to values"); continue; }
                    actions.add(a);
                }
                out.put(e.getKey(), actions, at);
            }
            return out;
        }

        /** Checks a value that is already known; values with {{ }} are checked when they are used. */
        void check(Components.Prop p, Object v, String path, int line) {
            if (v == null) return;
            if (v instanceof String s && s.contains("{{")) {
                try { Expr.template(s, n -> null, new ArrayList<>()); }
                catch (Expr.ExprException e) { problems.error(line, path, e.getMessage()); }
                return;
            }
            String want = mismatch(p, v);
            if (want != null) problems.error(line, path, "expected " + want + ", not '" + (v instanceof Map || v instanceof List ? Writer.json(v) : Values.text(v)) + "'");
        }
    }

    /** What the property expects when {@code v} doesn't fit, else null. */
    static String mismatch(Components.Prop p, Object v) {
        return switch (p.kind()) {
            case INT -> v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue()) ? null : "a whole number";
            case NUMBER -> v instanceof Number ? null : "a number";
            case BOOL -> v instanceof Boolean ? null : "true or false";
            case SIZE -> v instanceof Number || Size.parse(v) != null ? null : "pixels, 'auto', 'fill' or a percentage";
            case INSETS -> v instanceof Number || v instanceof List<?> l && (l.size() == 2 || l.size() == 4) && l.stream().allMatch(x -> x instanceof Number) ? null : "a number, or a list of 2 or 4 numbers";
            case CHOICE -> p.choices().contains(Values.text(v)) ? null : "one of " + String.join(", ", p.choices());
            case RANGE -> v instanceof List<?> l && l.size() == 2 && l.stream().allMatch(x -> x instanceof Number || x instanceof String) ? null : "two numbers, such as [0, 10]";
            case OPTIONS -> v instanceof List || v instanceof Map ? null : "a list, or a map of values to labels";
            case LIST -> v instanceof List ? null : "a list";
            case COLOR -> v instanceof String || v instanceof Number ? null : "a color";
            case TEXT, KEY -> v instanceof Map || v instanceof List ? "text" : null;
            case EXPR, ITEM, STYLE, NODES, ANY -> null;
        };
    }

    /** A width or height: {@code px >= 0}, a percentage, or {@code auto}/{@code fill}. */
    public record Size(int px, int percent, boolean fill) {
        public static final Size AUTO = new Size(-1, -1, false), FILL = new Size(-1, -1, true);

        public boolean auto() { return px < 0 && percent < 0 && !fill; }

        static Size parse(Object v) {
            if (v == null || "auto".equals(v)) return AUTO;
            if ("fill".equals(v)) return FILL;
            if (v instanceof Number n) return new Size(Math.max(0, Math.min(1000, n.intValue())), -1, false);
            String s = v.toString();
            if (s.endsWith("%")) { Double d = Values.number(s.substring(0, s.length() - 1)); if (d != null && d >= 0 && d <= 100) return new Size(-1, d.intValue(), false); }
            Double d = Values.number(s);
            return d == null || d < 0 ? null : new Size(Math.min(1000, d.intValue()), -1, false);
        }
    }
}
