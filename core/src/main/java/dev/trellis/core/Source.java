package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads layout files. One reader covers JSON and the part of YAML that layouts need: block and flow
 * maps and lists, plain and quoted text, {@code |} and {@code >} blocks, and comments. Anchors, aliases,
 * tags, directives and several documents per file are refused, so a file can't expand into something
 * bigger than it is.
 */
public final class Source {
    public static final int MAX_LENGTH = 1_000_000;
    private static final int MAX_DEPTH = 200;

    public static final class ParseException extends RuntimeException {
        public final int line;

        ParseException(int line, String message) { super(message); this.line = line; }
    }

    private record Line(int no, int indent, String text) {}

    private final List<Line> lines = new ArrayList<>();
    private final String[] raw;
    private int at;
    // flow parsing: position in the whole text
    private final String all;
    private final int[] lineStart;
    private int p;

    private Source(String text) {
        all = text;
        raw = text.split("\n", -1);
        lineStart = new int[raw.length + 1];
        int pos = 0;
        for (int i = 0; i < raw.length; i++) {
            lineStart[i] = pos;
            pos += raw[i].length() + 1;
        }
        lineStart[raw.length] = pos;
        for (int i = 0; i < raw.length; i++) {
            String s = raw[i];
            int ind = 0;
            while (ind < s.length() && s.charAt(ind) == ' ') ind++;
            if (ind == s.length() || s.charAt(ind) == '#' || s.substring(ind).isBlank()) continue;
            lines.add(new Line(i + 1, ind, s.substring(ind)));
        }
    }

    /** Parses a file; the result is an SMap, List, String, Long, Double, Boolean or null. */
    public static Object parse(String text) {
        if (text.length() > MAX_LENGTH) throw new ParseException(1, "file is larger than " + MAX_LENGTH + " characters");
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        Source s = new Source(text);
        if (s.lines.isEmpty()) return null;
        if (s.lines.get(0).text.equals("---")) s.lines.remove(0);
        if (s.lines.isEmpty()) return null;
        char c = s.lines.get(0).text.charAt(0);
        if (c == '{' || c == '[') {
            s.p = s.lineStart[s.lines.get(0).no - 1] + s.lines.get(0).indent;
            Object v = s.flow(0);
            s.skip();
            if (s.p < s.all.length()) throw s.flowError("unexpected text after the end");
            return v;
        }
        Object v = s.block(s.lines.get(0).indent, 0);
        if (s.at < s.lines.size()) throw new ParseException(s.lines.get(s.at).no, "unexpected indentation");
        return v;
    }

    // ---- block style ----

    private Object block(int indent, int depth) {
        Line l = lines.get(at);
        if (depth > MAX_DEPTH) throw new ParseException(l.no, "nested too deeply");
        if (l.text.startsWith("\t")) throw new ParseException(l.no, "indent with spaces, not tabs");
        if (isItem(l.text)) return blockList(indent, depth);
        if (keyEnd(l.text, l.no) >= 0) return blockMap(indent, depth);
        at++;
        return inline(l, 0, depth, indent);
    }

    private static boolean isItem(String t) { return t.equals("-") || t.startsWith("- "); }

    private List<Object> blockList(int indent, int depth) {
        List<Object> out = new ArrayList<>();
        while (at < lines.size()) {
            Line l = lines.get(at);
            if (l.indent < indent || !isItem(l.text)) break;
            if (l.indent > indent) throw new ParseException(l.no, "unexpected indentation");
            int skip = 1;
            while (skip < l.text.length() && l.text.charAt(skip) == ' ') skip++;
            String rest = l.text.substring(skip);
            if (rest.isEmpty() || rest.startsWith("#")) {
                at++;
                out.add(at < lines.size() && lines.get(at).indent > indent ? block(lines.get(at).indent, depth + 1) : null);
            } else {
                lines.set(at, new Line(l.no, indent + skip, rest));
                out.add(block(indent + skip, depth + 1));
            }
            if (at < lines.size() && lines.get(at).indent > indent)
                throw new ParseException(lines.get(at).no, "unexpected indentation");
        }
        return out;
    }

    private SMap blockMap(int indent, int depth) {
        SMap out = new SMap(lines.get(at).no);
        while (at < lines.size()) {
            Line l = lines.get(at);
            if (l.indent < indent || isItem(l.text)) break;
            if (l.indent > indent) throw new ParseException(l.no, "unexpected indentation");
            int end = keyEnd(l.text, l.no);
            if (end < 0) throw new ParseException(l.no, "expected 'name: value'");
            String key = unquote(l.text.substring(0, end).trim(), l.no);
            if (out.containsKey(key)) throw new ParseException(l.no, "'" + key + "' is given twice");
            int v = end + 1;
            while (v < l.text.length() && l.text.charAt(v) == ' ') v++;
            at++;
            Object value;
            if (v >= l.text.length() || l.text.charAt(v) == '#') {
                // a list may sit at the same indentation as its key
                boolean nested = at < lines.size() && (lines.get(at).indent > indent || lines.get(at).indent == indent && isItem(lines.get(at).text));
                value = nested ? block(lines.get(at).indent, depth + 1) : null;
            } else {
                value = inline(l, v, depth, indent);
            }
            out.put(key, value, l.no);
        }
        return out;
    }

    /** Index of the ':' that ends a key, or -1 when the line isn't 'key: value'. */
    private static int keyEnd(String t, int no) {
        int i = 0;
        char q = t.charAt(0);
        if (q == '{' || q == '[') return -1;
        if (q == '"' || q == '\'') {
            i = 1;
            while (i < t.length() && t.charAt(i) != q) i += t.charAt(i) == '\\' && q == '"' ? 2 : 1;
            i++;
            while (i < t.length() && t.charAt(i) == ' ') i++;
            return i < t.length() && t.charAt(i) == ':' && (i + 1 == t.length() || t.charAt(i + 1) == ' ') ? i : -1;
        }
        for (; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == ':' && (i + 1 == t.length() || t.charAt(i + 1) == ' ')) return i;
            if (c == '#' && i > 0 && t.charAt(i - 1) == ' ') return -1;
        }
        return -1;
    }

    /** The value that starts at column {@code from} of line l; at already points to the next line. */
    private Object inline(Line l, int from, int depth, int indent) {
        char c = l.text.charAt(from);
        if (c == '|' || c == '>') return literal(l, from, indent);
        if (c == '&' || c == '*' || c == '!' || c == '%' || c == '@' || c == '`')
            throw new ParseException(l.no, "'" + c + "' can't start a value; put the text in quotes");
        if (c == '{' || c == '[' || c == '"' || c == '\'') {
            p = lineStart[l.no - 1] + l.indent + from;
            Object v = flow(depth);
            while (p < all.length() && all.charAt(p) == ' ') p++;
            if (p < all.length() && all.charAt(p) != '\n' && all.charAt(p) != '#') throw flowError("unexpected text after the value");
            int line = lineAt(p);
            while (at < lines.size() && lines.get(at).no <= line) at++;
            return v;
        }
        String t = l.text.substring(from);
        int hash = t.indexOf(" #");
        if (hash >= 0) t = t.substring(0, hash);
        t = t.trim();
        // plain text may continue on deeper lines
        if (at < lines.size() && lines.get(at).indent > indent && from > 0) {
            StringBuilder b = new StringBuilder(t);
            while (at < lines.size() && lines.get(at).indent > indent) {
                Line m = lines.get(at);
                if (isItem(m.text) || keyEnd(m.text, m.no) >= 0) throw new ParseException(m.no, "unexpected indentation");
                b.append(' ').append(m.text.trim());
                at++;
            }
            return b.toString();
        }
        return Values.scalar(t);
    }

    private String literal(Line l, int from, int indent) {
        String head = l.text.substring(from);
        int hash = head.indexOf(" #");
        head = (hash >= 0 ? head.substring(0, hash) : head).trim();
        boolean fold = head.charAt(0) == '>';
        boolean strip = head.equals("|-") || head.equals(">-");
        if (head.length() > 1 && !strip) throw new ParseException(l.no, "use | or > or |- or >-");
        List<String> body = new ArrayList<>();
        int ind = -1, i = l.no;
        for (; i < raw.length; i++) {
            String s = raw[i];
            int k = 0;
            while (k < s.length() && s.charAt(k) == ' ') k++;
            if (k == s.length()) { body.add(""); continue; }
            if (ind < 0) { if (k <= indent) break; ind = k; }
            if (k < ind) break;
            body.add(s.substring(ind));
        }
        while (!body.isEmpty() && body.get(body.size() - 1).isEmpty()) body.remove(body.size() - 1);
        while (at < lines.size() && lines.get(at).no <= i) at++;
        StringBuilder b = new StringBuilder();
        for (int j = 0; j < body.size(); j++) {
            if (j > 0) b.append(fold && !body.get(j).isEmpty() && !body.get(j - 1).isEmpty() ? ' ' : '\n');
            b.append(body.get(j));
        }
        return b.toString();
    }

    private static String unquote(String s, int no) {
        if (s.length() < 2 || s.charAt(0) != '"' && s.charAt(0) != '\'') return s;
        Source f = new Source(s);
        try {
            return (String) f.flow(0);
        } catch (ParseException e) {
            throw new ParseException(no, e.getMessage());
        }
    }

    // ---- flow style and JSON ----

    private int lineAt(int pos) {
        int lo = 0, hi = raw.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (lineStart[mid] <= pos) lo = mid; else hi = mid - 1;
        }
        return lo + 1;
    }

    private ParseException flowError(String m) { return new ParseException(lineAt(Math.min(p, all.length())), m); }

    private void skip() {
        while (p < all.length()) {
            char c = all.charAt(p);
            if (c == ' ' || c == '\n' || c == '\t') p++;
            else if (c == '#' && (p == 0 || all.charAt(p - 1) <= ' ')) while (p < all.length() && all.charAt(p) != '\n') p++;
            else break;
        }
    }

    private Object flow(int depth) {
        if (depth > MAX_DEPTH) throw flowError("nested too deeply");
        skip();
        if (p >= all.length()) throw flowError("the file ends too early");
        char c = all.charAt(p);
        if (c == '{') {
            SMap m = new SMap(lineAt(p));
            p++;
            for (skip(); ; skip()) {
                if (p >= all.length()) throw flowError("missing '}'");
                if (all.charAt(p) == '}') { p++; return m; }
                int line = lineAt(p);
                Object k = quoted() ? string() : plain(true);
                skip();
                if (p >= all.length() || all.charAt(p) != ':') throw flowError("expected ':' after '" + k + "'");
                p++;
                String key = Values.text(k);
                if (m.containsKey(key)) throw flowError("'" + key + "' is given twice");
                skip();
                boolean none = p < all.length() && (all.charAt(p) == ',' || all.charAt(p) == '}');
                m.put(key, none ? null : flow(depth + 1), line);
                comma('}');
            }
        }
        if (c == '[') {
            List<Object> l = new ArrayList<>();
            p++;
            for (skip(); ; skip()) {
                if (p >= all.length()) throw flowError("missing ']'");
                if (all.charAt(p) == ']') { p++; return l; }
                int line = lineAt(p);
                Object v = flow(depth + 1);
                skip();
                if (p < all.length() && all.charAt(p) == ':' && !(v instanceof Map) && !(v instanceof List)) { // [name: value]
                    p++;
                    skip();
                    boolean none = p < all.length() && (all.charAt(p) == ',' || all.charAt(p) == ']');
                    SMap one = new SMap(line);
                    one.put(Values.text(v), none ? null : flow(depth + 1), line);
                    v = one;
                }
                l.add(v);
                comma(']');
            }
        }
        if (quoted()) return string();
        return Values.scalar(plain(false));
    }

    private void comma(char end) {
        skip();
        if (p < all.length() && all.charAt(p) == ',') p++;
        else if (p >= all.length() || all.charAt(p) != end) throw flowError("expected ',' or '" + end + "'");
    }

    private boolean quoted() { return p < all.length() && (all.charAt(p) == '"' || all.charAt(p) == '\''); }

    private String plain(boolean key) {
        int s = p;
        while (p < all.length()) {
            char c = all.charAt(p);
            if (c == ',' || c == '}' || c == ']' || c == '{' || c == '[' || c == '\n') break;
            if (c == ':' && (key || p + 1 < all.length() && all.charAt(p + 1) == ' ')) break;
            p++;
        }
        String t = all.substring(s, p).trim();
        if (t.isEmpty()) throw flowError("expected a value");
        return t;
    }

    private String string() {
        char q = all.charAt(p++);
        StringBuilder b = new StringBuilder();
        while (true) {
            if (p >= all.length()) throw flowError("text is missing its closing " + q);
            char c = all.charAt(p++);
            if (c == q) {
                if (q == '\'' && p < all.length() && all.charAt(p) == '\'') { b.append('\''); p++; continue; }
                return b.toString();
            }
            if (c != '\\' || q == '\'') { b.append(c); continue; }
            if (p >= all.length()) throw flowError("text is missing its closing " + q);
            c = all.charAt(p++);
            switch (c) {
                case 'n' -> b.append('\n');
                case 't' -> b.append('\t');
                case 'r', '0' -> {}
                case 'b', 'f' -> b.append(' ');
                case 'u' -> {
                    int v = 0;
                    for (int i = 0; i < 4; i++) {
                        int d = p < all.length() ? Character.digit(all.charAt(p++), 16) : -1;
                        if (d < 0) throw flowError("\\u needs four hex digits");
                        v = v * 16 + d;
                    }
                    b.append((char) v);
                }
                case '"', '\\', '/', '\'' -> b.append(c);
                default -> throw flowError("unknown escape \\" + c);
            }
        }
    }
}
