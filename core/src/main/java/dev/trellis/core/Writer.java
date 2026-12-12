package dev.trellis.core;

import java.util.List;
import java.util.Map;

/** Writes plain values as JSON or YAML. Reading the result back gives equal values. */
public final class Writer {
    private Writer() {}

    public static String json(Object v) { StringBuilder b = new StringBuilder(); json(b, v, -1); return b.toString(); }

    public static String prettyJson(Object v) { StringBuilder b = new StringBuilder(); json(b, v, 0); return b.append('\n').toString(); }

    private static void json(StringBuilder b, Object v, int ind) {
        if (v == null || v instanceof Boolean) b.append(v);
        else if (v instanceof Number) b.append(number(v));
        else if (v instanceof Map<?, ?> m) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                nl(b, ind < 0 ? -1 : ind + 1);
                quote(b, String.valueOf(e.getKey()));
                b.append(ind < 0 ? ":" : ": ");
                json(b, e.getValue(), ind < 0 ? -1 : ind + 1);
            }
            if (!first) nl(b, ind);
            b.append('}');
        } else if (v instanceof List<?> l) {
            boolean flat = ind < 0 || l.stream().noneMatch(x -> x instanceof Map || x instanceof List);
            b.append('[');
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) b.append(flat && ind >= 0 ? ", " : ",");
                if (!flat) nl(b, ind + 1);
                json(b, l.get(i), ind < 0 ? -1 : ind + 1);
            }
            if (!flat && !l.isEmpty()) nl(b, ind);
            b.append(']');
        } else quote(b, v.toString());
    }

    private static void nl(StringBuilder b, int ind) { if (ind >= 0) { b.append('\n'); b.append("  ".repeat(ind)); } }

    private static String number(Object v) {
        double d = ((Number) v).doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) return "null";
        return v instanceof Double || v instanceof Float ? Double.toString(d) : v.toString();
    }

    public static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\t') b.append("\\t");
            else if (c < ' ' || c >= '\uE000' && c <= '\uF8FF' || c == '\u2028' || c == '\u2029') {
                String h = Integer.toHexString(c);
                b.append("\\u").append("0000", 0, 4 - h.length()).append(h);
            } else b.append(c);
        }
        b.append('"');
    }

    public static String yaml(Object v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof Map<?, ?> m && !m.isEmpty()) yamlMap(b, m, 0, false);
        else if (v instanceof List<?> l && !l.isEmpty()) yamlList(b, l, 0);
        else b.append(yamlScalar(v)).append('\n');
        return b.toString();
    }

    private static void yamlMap(StringBuilder b, Map<?, ?> m, int ind, boolean firstInline) {
        boolean first = firstInline;
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (!first) b.append("  ".repeat(ind));
            first = false;
            String k = String.valueOf(e.getKey());
            b.append(yamlScalar(k)).append(':');
            yamlValue(b, e.getValue(), ind);
        }
    }

    private static void yamlValue(StringBuilder b, Object v, int ind) {
        if (v instanceof Map<?, ?> m && !m.isEmpty()) { b.append('\n'); yamlMap(b, m, ind + 1, false); }
        else if (v instanceof List<?> l && !l.isEmpty()) {
            if (l.size() <= 8 && l.stream().noneMatch(x -> x instanceof Map || x instanceof List)) b.append(' ').append(flowList(l)).append('\n');
            else { b.append('\n'); yamlList(b, l, ind + 1); }
        } else b.append(' ').append(yamlScalar(v)).append('\n');
    }

    private static String flowList(List<?> l) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) b.append(i > 0 ? ", " : "").append(yamlScalar(l.get(i)));
        return b.append(']').toString();
    }

    private static void yamlList(StringBuilder b, List<?> l, int ind) {
        for (Object v : l) {
            b.append("  ".repeat(ind)).append("- ");
            if (v instanceof Map<?, ?> m && !m.isEmpty()) yamlMap(b, m, ind + 1, true);
            else if (v instanceof List<?> x && !x.isEmpty()) b.append(json(x)).append('\n');
            else b.append(yamlScalar(v)).append('\n');
        }
    }

    private static String yamlScalar(Object v) {
        if (v instanceof Map) return "{}";
        if (v instanceof List) return "[]";
        if (v == null || v instanceof Boolean) return String.valueOf(v);
        if (v instanceof Number) return number(v);
        String s = v.toString();
        boolean plain = !s.isEmpty() && Values.scalar(s) == (Object) s && s.equals(s.trim()) && "-?:,[]{}#&*!|>'\"%@`~".indexOf(s.charAt(0)) < 0;
        for (int i = 0; plain && i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < ' ' || c == ',' || c == '[' || c == ']' || c == '{' || c == '}' || c >= '\uE000' && c <= '\uF8FF') plain = false;
            else if (c == ':' && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) plain = false;
            else if (c == '#' && s.charAt(i - 1) == ' ') plain = false;
        }
        if (plain) return s;
        StringBuilder b = new StringBuilder();
        quote(b, s);
        return b.toString();
    }
}
