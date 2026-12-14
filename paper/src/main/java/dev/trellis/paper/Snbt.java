package dev.trellis.paper;

import java.util.*;

/** Reads the game's text form of NBT, such as {@code {name: "Rod", price: 5b, ids: [I; 1, 2]}}. */
final class Snbt {
    private final String s;
    private int p;

    private Snbt(String s) { this.s = s; }

    static Object parse(String text) {
        Snbt n = new Snbt(text);
        Object v = n.value(0);
        n.skip();
        if (n.p < text.length()) throw new IllegalArgumentException("unexpected '" + text.charAt(n.p) + "' in NBT");
        return v;
    }

    /** The text form of a value. Unlike the game's own commands, it fits on one line whatever the value is. */
    static String write(Object v) {
        return switch (v) {
            case null -> "\"\"";
            case Map<?, ?> m -> { StringJoiner j = new StringJoiner(",", "{", "}"); m.forEach((k, x) -> j.add(quote(k.toString()) + ":" + write(x))); yield j.toString(); }
            case Collection<?> c -> { StringJoiner j = new StringJoiner(",", "[", "]"); c.forEach(x -> j.add(write(x))); yield j.toString(); }
            case Boolean b -> b.toString();
            case Long l when l != l.intValue() -> l + "L";
            case Long l -> l.toString();
            case Double d when !d.isNaN() && !d.isInfinite() -> d + "d";
            default -> quote(dev.trellis.core.Values.text(v));
        };
    }

    private static String quote(String s) {
        return '"' + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replaceAll("\\p{Cntrl}", "") + '"';
    }

    private void skip() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; }

    private boolean eat(char c) { skip(); if (p < s.length() && s.charAt(p) == c) { p++; return true; } return false; }

    private void need(char c) { if (!eat(c)) throw new IllegalArgumentException("expected '" + c + "' in NBT"); }

    private Object value(int depth) {
        if (depth > 100) throw new IllegalArgumentException("NBT is nested too deeply");
        if (eat('{')) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (eat('}')) return m;
            do { skip(); String k = quoted() ? string() : word(); need(':'); m.put(k, value(depth + 1)); } while (eat(','));
            need('}');
            return m;
        }
        if (eat('[')) {
            List<Object> l = new ArrayList<>();
            if (p + 1 < s.length() && "BIL".indexOf(s.charAt(p)) >= 0 && s.charAt(p + 1) == ';') p += 2;
            if (eat(']')) return l;
            do l.add(value(depth + 1)); while (eat(','));
            need(']');
            return l;
        }
        skip();
        if (quoted()) return string();
        String w = word();
        if (w.equals("true") || w.equals("false")) return w.equals("true");
        if (w.matches("[+-]?[0-9]+[bBsSlLiI]?")) return Long.parseLong(w.replaceAll("[a-zA-Z]", ""));
        if (w.matches("[+-]?([0-9]+\\.?[0-9]*|\\.[0-9]+)([eE][+-]?[0-9]+)?[fFdD]?")) return Double.parseDouble(w);
        return w;
    }

    private boolean quoted() { return p < s.length() && (s.charAt(p) == '"' || s.charAt(p) == '\''); }

    private String string() {
        char q = s.charAt(p++);
        StringBuilder b = new StringBuilder();
        while (p < s.length() && s.charAt(p) != q) {
            char c = s.charAt(p++);
            if (c == '\\' && p < s.length()) { c = s.charAt(p++); if (c == 'n') c = '\n'; else if (c == 't') c = '\t'; }
            b.append(c);
        }
        if (p++ >= s.length()) throw new IllegalArgumentException("unfinished text in NBT");
        return b.toString();
    }

    private String word() {
        int from = p;
        while (p < s.length() && (Character.isLetterOrDigit(s.charAt(p)) || "_-.+".indexOf(s.charAt(p)) >= 0)) p++;
        if (from == p) throw new IllegalArgumentException("expected a value in NBT");
        return s.substring(from, p);
    }
}
