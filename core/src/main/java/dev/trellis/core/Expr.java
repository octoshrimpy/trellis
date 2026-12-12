package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The expression language inside {@code {{ }}}: literals, property access, arithmetic, comparisons,
 * and/or/not and {@code a ? b : c}. There are no calls, so an expression can only read the values it is given.
 */
public sealed interface Expr {
    record Lit(Object value) implements Expr {}
    record Name(String name) implements Expr {}
    /** {@code of.key}, or {@code of[key]} where a missing key is expected and not reported. */
    record Get(Expr of, Expr key, boolean quiet) implements Expr {}
    record Unary(char op, Expr a) implements Expr {}
    record Binary(String op, Expr a, Expr b) implements Expr {}
    record Cond(Expr c, Expr a, Expr b) implements Expr {}

    /** Looks names up. */
    interface Scope {
        /** Marks a name nobody defined, so it can be told apart from a value that is null. */
        Object MISSING = new Object();

        Object get(String name);
    }

    final class ExprException extends RuntimeException {
        ExprException(String m) { super(m); }
    }

    int MAX_LENGTH = 500;
    int MAX_TEXT = 10_000;

    static Expr parse(String s) {
        if (s.length() > MAX_LENGTH) throw new ExprException("expression is longer than " + MAX_LENGTH + " characters");
        Parser p = new Parser(s);
        Expr e = p.cond(0);
        p.ws();
        if (p.i < s.length()) throw new ExprException("unexpected '" + s.substring(p.i) + "'");
        return e;
    }

    static Object eval(Expr e, Scope s, List<String> missing) {
        return switch (e) {
            case Lit l -> l.value();
            case Name n -> {
                Object v = s.get(n.name());
                if (v == Scope.MISSING) { missing.add(n.name()); yield null; }
                yield v;
            }
            case Get g -> get(eval(g.of(), s, missing), eval(g.key(), s, missing), g, missing);
            case Unary u -> {
                Object a = eval(u.a(), s, missing);
                if (u.op() == '!') yield !Values.truthy(a);
                yield Values.normal(-num(a));
            }
            case Cond c -> Values.truthy(eval(c.c(), s, missing)) ? eval(c.a(), s, missing) : eval(c.b(), s, missing);
            case Binary b -> {
                Object a = eval(b.a(), s, missing);
                if (b.op().equals("&&")) yield Values.truthy(a) ? eval(b.b(), s, missing) : a;
                if (b.op().equals("||")) yield Values.truthy(a) ? a : eval(b.b(), s, missing);
                yield binary(b.op(), a, eval(b.b(), s, missing));
            }
        };
    }

    private static Object get(Object of, Object key, Get g, List<String> missing) {
        if (of instanceof Map<?, ?> m) {
            String k = Values.text(key);
            if (m.containsKey(k)) return m.get(k);
            if (k.equals("size")) return (long) m.size();
            if (!g.quiet()) missing.add(path(g));
            return null;
        }
        if (of instanceof List<?> l) {
            if ("size".equals(key)) return (long) l.size();
            Double i = Values.number(key);
            if (i != null && i >= 0 && i < l.size()) return l.get(i.intValue());
            if (!g.quiet()) missing.add(path(g));
            return null;
        }
        if (of instanceof String t && "size".equals(key)) return (long) t.length();
        if (of != null && !g.quiet()) missing.add(path(g));
        return null;
    }

    private static String path(Expr e) {
        if (e instanceof Name n) return n.name();
        if (e instanceof Get g) return path(g.of()) + (g.key() instanceof Lit l ? "." + Values.text(l.value()) : "[...]");
        return "...";
    }

    private static double num(Object v) {
        Double d = Values.number(v);
        return d == null ? 0 : d;
    }

    private static Object binary(String op, Object a, Object b) {
        switch (op) {
            case "==": return Values.same(a, b);
            case "!=": return !Values.same(a, b);
            case "+":
                if (a instanceof String || b instanceof String) {
                    String t = Values.text(a) + Values.text(b);
                    if (t.length() > MAX_TEXT) throw new ExprException("text is longer than " + MAX_TEXT + " characters");
                    return t;
                }
                return Values.normal(num(a) + num(b));
            default:
        }
        if (op.length() <= 2 && (op.charAt(0) == '<' || op.charAt(0) == '>')) {
            int c = a instanceof String x && b instanceof String y && Values.number(x) == null ? x.compareTo(y) : Double.compare(num(a), num(b));
            return switch (op) { case "<" -> c < 0; case "<=" -> c <= 0; case ">" -> c > 0; default -> c >= 0; };
        }
        double x = num(a), y = num(b);
        double r = switch (op) { case "-" -> x - y; case "*" -> x * y; case "/" -> y == 0 ? 0 : x / y; default -> y == 0 ? 0 : x % y; };
        return Values.normal(r);
    }

    final class Parser {
        private static final String[][] LEVELS = {{"||", "or"}, {"&&", "and"}, {"==", "!="}, {"<=", ">=", "<", ">"}, {"+", "-"}, {"*", "/", "%"}};
        final String s;
        int i;

        Parser(String s) { this.s = s; }

        void ws() { while (i < s.length() && s.charAt(i) <= ' ') i++; }

        boolean eat(String t) {
            ws();
            if (!s.startsWith(t, i)) return false;
            if (Character.isLetter(t.charAt(0)) && i + t.length() < s.length() && word(s.charAt(i + t.length()))) return false;
            i += t.length();
            return true;
        }

        static boolean word(char c) { return Character.isLetterOrDigit(c) || c == '_'; }

        Expr cond(int d) {
            if (d > 40) throw new ExprException("expression is nested too deeply");
            Expr c = level(0, d);
            if (!eat("?")) return c;
            Expr a = cond(d + 1);
            if (!eat(":")) throw new ExprException("'?' needs a ':'");
            return new Cond(c, a, cond(d + 1));
        }

        Expr level(int l, int d) {
            if (l == LEVELS.length) return unary(d);
            Expr a = level(l + 1, d);
            while (true) {
                String op = null;
                for (String o : LEVELS[l]) if (eat(o)) { op = o; break; }
                if (op == null) return a;
                a = new Binary(op.equals("or") ? "||" : op.equals("and") ? "&&" : op, a, level(l + 1, d));
            }
        }

        Expr unary(int d) {
            if (d > 40) throw new ExprException("expression is nested too deeply");
            ws();
            if (eat("not") || !s.startsWith("!=", i) && eat("!")) return new Unary('!', unary(d + 1));
            if (eat("-")) return new Unary('-', unary(d + 1));
            return postfix(d);
        }

        Expr postfix(int d) {
            Expr e = primary(d);
            while (true) {
                if (i < s.length() && s.charAt(i) == '.') { i++; e = new Get(e, new Lit(name()), false); }
                else if (i < s.length() && s.charAt(i) == '[') {
                    i++;
                    e = new Get(e, cond(d + 1), true);
                    if (!eat("]")) throw new ExprException("missing ']'");
                } else return e;
            }
        }

        String name() {
            int b = i;
            while (i < s.length() && word(s.charAt(i))) i++;
            if (b == i) throw new ExprException(i < s.length() ? "unexpected '" + s.charAt(i) + "'" : "expression ends too early");
            return s.substring(b, i);
        }

        Expr primary(int d) {
            ws();
            if (i >= s.length()) throw new ExprException("expression ends too early");
            char c = s.charAt(i);
            if (c == '(') {
                i++;
                Expr e = cond(d + 1);
                if (!eat(")")) throw new ExprException("missing ')'");
                return e;
            }
            if (c == '"' || c == '\'') {
                int e = s.indexOf(c, i + 1);
                if (e < 0) throw new ExprException("text is missing its closing " + c);
                String t = s.substring(i + 1, e);
                i = e + 1;
                return new Lit(t);
            }
            if (c >= '0' && c <= '9') {
                int b = i;
                while (i < s.length() && (s.charAt(i) >= '0' && s.charAt(i) <= '9' || s.charAt(i) == '.' && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1)))) i++;
                Object v = Values.scalar(s.substring(b, i));
                if (!(v instanceof Number)) throw new ExprException("'" + v + "' is not a number");
                return new Lit(v);
            }
            String n = name();
            return switch (n) { case "true" -> new Lit(true); case "false" -> new Lit(false); case "null" -> new Lit(null); default -> new Name(n); };
        }
    }

    /** A value that may contain {{ }}. Text that is one single {{ }} keeps the type of its value. */
    static Object template(String t, Scope scope, List<String> missing) {
        int open = t.indexOf("{{");
        if (open < 0) return t;
        List<Object> parts = new ArrayList<>();
        int at = 0;
        while (open >= 0) {
            int close = close(t, open + 2);
            if (close < 0) throw new ExprException("'{{' is missing its '}}'");
            if (open > at) parts.add(t.substring(at, open));
            parts.add(parse(t.substring(open + 2, close)));
            at = close + 2;
            open = t.indexOf("{{", at);
        }
        if (at < t.length()) parts.add(t.substring(at));
        if (parts.size() == 1) return eval((Expr) parts.get(0), scope, missing);
        StringBuilder b = new StringBuilder();
        for (Object o : parts) b.append(o instanceof Expr e ? Values.text(eval(e, scope, missing)) : o);
        if (b.length() > MAX_TEXT) throw new ExprException("text is longer than " + MAX_TEXT + " characters");
        return b.toString();
    }

    private static int close(String t, int from) {
        char q = 0;
        for (int i = from; i < t.length(); i++) {
            char c = t.charAt(i);
            if (q != 0) { if (c == q) q = 0; }
            else if (c == '"' || c == '\'') q = c;
            else if (c == '}' && t.startsWith("}}", i)) return i;
        }
        return -1;
    }
}
