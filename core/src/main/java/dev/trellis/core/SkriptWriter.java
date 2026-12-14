package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes a layout as a Skript command that builds it. The result is a starting point to edit; Skript code
 * is never read back, because it can do things a layout file can't say.
 */
public final class SkriptWriter {
    /** @param problems what Skript can't express; when there are any, {@code code} is null */
    public record Result(String code, List<String> problems) {}

    private final StringBuilder out = new StringBuilder(), variables = new StringBuilder();
    private final List<String> problems = new ArrayList<>();

    private SkriptWriter() {}

    public static Result write(Layout layout, String id) {
        SkriptWriter w = new SkriptWriter();
        w.layout(layout);
        if (!w.problems.isEmpty()) return new Result(null, w.problems);
        String name = id.substring(id.indexOf(':') + 1).replaceAll("[^a-z0-9_-]", "-");
        return new Result("command /" + (name.isEmpty() ? "layout" : name) + ":\n    trigger:\n" + w.variables
            + "        create layout dialog " + text(Values.text(layout.props.get("title"))) + " with id " + text(id) + ":\n" + w.out
            + "        show last created layout to player\n", List.of());
    }

    private void layout(Layout l) {
        for (var e : l.props.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k.equals("title") || v == null) continue;
            if (k.equals("state") || k.equals("data")) {
                Values.map(v).forEach((n, x) -> {
                    if (x == null) return;
                    boolean state = k.equals("state");
                    line(3, (state ? "value " : "data ") + text(n) + (state ? " starts as " : " is ") + (complex(x) ? variable(n, x, k + "." + n) : scalar(x)));
                });
            } else if (k.equals("tokens") && Values.map(v).values().stream().noneMatch(SkriptWriter::complex)) {
                Values.map(v).forEach((n, x) -> line(3, "token " + text(n) + " is " + scalar(x)));
            } else if (k.equals("on")) problems.add("on: actions for events of the whole layout; use 'on layout open' and so on instead");
            else property(3, k, v, k, true);
        }
        if (!l.components.isEmpty()) problems.add("components: reusable components inside the layout; put them into files and use them by their id");
        for (Node n : l.body) node(3, n);
        if (!l.actions.isEmpty()) { line(3, "actions:"); for (Node n : l.actions) node(4, n); }
    }

    private void line(int indent, String s) { out.append("    ".repeat(indent)).append(s).append('\n'); }

    private void node(int in, Node n) {
        Components.Comp c = Components.get(n.type());
        if (n.type().equals("slot")) { problems.add(n.path() + ": 'slot' only means something inside a reusable component"); return; }
        Object main = c.main().equals("children") ? null : n.props().get(c.main());
        StringBuilder head = new StringBuilder(n.type().equals("if") ? "when" : SkriptWriter.words(n.type()));
        if (main != null) {
            if (n.type().equals("if")) head.append(' ').append(text(Values.text(main)));
            else if (main instanceof List<?> l && !l.isEmpty() && l.stream().noneMatch(SkriptWriter::complex)) head.append(' ').append(join(l));
            else head.append(' ').append(complex(main) ? variable(n.type(), main, n.path()) : scalar(main));
        }
        Object id = n.props().get("id");
        if (id != null) head.append(" with id ").append(text(Values.text(id)));
        int at = out.length();
        for (var e : n.props().entrySet()) {
            String k = e.getKey();
            if (k.equals(c.main()) || k.equals("id") || e.getValue() == null) continue;
            if (k.equals("on")) actions(in + 1, n, Values.map(e.getValue()));
            else property(in + 1, k, e.getValue(), n.path() + "." + k, c.props().containsKey(k) || Components.SHARED.containsKey(k));
        }
        for (Node x : n.children()) node(in + 1, x);
        boolean body = out.length() > at;
        if (!body && n.type().equals("if")) { problems.add(n.path() + ": an 'if' without children"); return; }
        out.insert(at, "    ".repeat(in) + head + (body ? ":" : "") + "\n");
        if (!n.otherwise().isEmpty()) { line(in, "otherwise:"); for (Node x : n.otherwise()) node(in + 1, x); }
    }

    private void property(int in, String k, Object v, String path, boolean known) {
        if (!known) { line(in, "property " + text(k) + " is " + (complex(v) ? variable(k, v, path) : scalar(v))); return; }
        if (k.equals("bind")) { line(in, "bind to " + text(Values.text(v))); return; }
        if (k.equals("range") && v instanceof List<?> l && l.size() == 2 && l.get(0) instanceof Number && l.get(1) instanceof Number) {
            line(in, "range from " + scalar(l.get(0)) + " to " + scalar(l.get(1)));
            return;
        }
        if (k.equals("options") && v instanceof Map<?, ?> m && m.values().stream().noneMatch(SkriptWriter::complex)) {
            m.forEach((a, b) -> line(in, "option " + text(Values.text(a)) + " labelled " + text(Values.text(b))));
            return;
        }
        if (!complex(v)) { line(in, words(k) + " " + scalar(v)); return; }
        if (v instanceof List<?> l && !l.isEmpty() && l.stream().noneMatch(SkriptWriter::complex) && (l.size() > 1 || k.equals("options"))) { line(in, words(k) + " " + join(l)); return; }
        line(in, "property " + text(k) + " is " + variable(k, v, path));
    }

    private void actions(int in, Node n, Map<String, Object> on) {
        for (String event : on.keySet()) if (!event.equals("click")) problems.add(n.path() + ".on." + event + ": use 'on layout change' instead");
        List<String> seen = new ArrayList<>();
        for (Object o : Values.list(on.get("click"))) {
            Map<String, Object> a = Values.map(o);
            String kind = a.keySet().iterator().next();
            Object v = a.get(kind);
            String s = v instanceof Boolean || v == null || complex(v) ? "" : text(Values.text(v));
            if (!n.type().equals("button") && !n.type().equals("card")) { problems.add(n.path() + ": a click action on a '" + n.type() + "'"); return; }
            if (seen.contains(kind)) { problems.add(n.path() + ": the action '" + kind + "' twice in one click"); return; }
            seen.add(kind);
            switch (kind) {
                case "back" -> line(in, "click to go back");
                case "command" -> line(in, "click to run command " + s);
                case "console" -> line(in, "click to run console command " + s);
                case "set" -> Values.map(v).forEach((k, x) -> line(in, "click to set " + text(k) + " to " + (complex(x) ? variable(k, x, n.path()) : scalar(x))));
                case "emit", "function" -> {
                    line(in, "click to " + (kind.equals("emit") ? "emit " : "run function ") + s);
                    Values.map(a.get("args")).forEach((k, x) -> line(in, "with argument " + text(k) + " as " + (complex(x) ? variable(k, x, n.path()) : scalar(x))));
                }
                default -> line(in, "click to " + kind + (s.isEmpty() ? "" : " " + s));
            }
        }
    }

    private static boolean complex(Object v) { return v instanceof List || v instanceof Map; }

    /** Fills a list variable with a list or map, and returns it. */
    private String variable(String name, Object v, String path) {
        String n = "_" + name.replaceAll("[^A-Za-z0-9_]", "_");
        while (variables.indexOf("{" + n + "::") >= 0) n += "_";
        // Skript has no empty lists; it sorts the names of a map, which only matters where an order is meant
        fill(n, v, path);
        return "{" + n + "::*}";
    }

    private void fill(String at, Object v, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (v instanceof List<?> l) for (int i = 0; i < l.size(); i++) m.put(String.valueOf(i + 1), l.get(i));
        else m.putAll(Values.map(v));
        if (m.isEmpty()) problems.add(path + ": an empty list or map");
        for (var e : m.entrySet()) {
            if (!e.getKey().matches("[A-Za-z0-9_ .-]+") || v instanceof Map && e.getKey().matches("[0-9]+") && m.keySet().stream().allMatch(k -> k.matches("[0-9]+"))) { problems.add(path + ": the name '" + e.getKey() + "' can't be part of a Skript list"); continue; }
            String to = at + "::" + e.getKey();
            if (complex(e.getValue())) fill(to, e.getValue(), path);
            else if (e.getValue() != null) variables.append("        set {").append(to).append("} to ").append(scalar(e.getValue())).append('\n');
        }
    }

    private static String join(List<?> l) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) b.append(i == 0 ? "" : i == l.size() - 1 ? " and " : ", ").append(scalar(l.get(i)));
        return b.toString();
    }

    private static String scalar(Object v) { return v instanceof Number || v instanceof Boolean ? Values.text(v) : text(Values.text(v)); }

    private static String text(String s) { return "\"" + s.replace("\"", "\"\"").replace("%", "%%").replace("\r", "").replace("\n", "%nl%") + "\""; }

    static String words(String name) {
        StringBuilder b = new StringBuilder();
        for (char c : name.toCharArray()) { if (c >= 'A' && c <= 'Z') b.append(' ').append((char) (c + 32)); else b.append(c); }
        return b.toString();
    }
}
