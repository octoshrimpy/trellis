package dev.trellis.core;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Conversions between the plain values the engine works with: String, Long, Double, Boolean, List, Map, null.
 * Anything else an application hands in is kept as it is and only turned into text when it is shown.
 */
public final class Values {
    private Values() {}

    public static boolean truthy(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.doubleValue() != 0;
        if (v instanceof String s) return !s.isEmpty() && !s.equals("false");
        if (v instanceof Collection<?> c) return !c.isEmpty();
        if (v instanceof Map<?, ?> m) return !m.isEmpty();
        return true;
    }

    /** Text as shown to players: whole numbers without ".0", null as empty text. */
    public static String text(Object v) {
        if (v == null) return "";
        if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
            double r = Math.rint(d * 10000) / 10000;
            return Double.toString(r);
        }
        return v.toString();
    }

    /** The number in {@code v}, or null. */
    public static Double number(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof Boolean b) return b ? 1.0 : 0.0;
        if (v instanceof String s) {
            Object p = scalar(s.trim());
            if (p instanceof Number n) return n.doubleValue();
        }
        return null;
    }

    public static Object normal(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e15 ? (Object) (long) d : (Object) d;
    }

    public static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) return x.doubleValue() == y.doubleValue();
        if (a == null || b == null) return a == b;
        return a.equals(b) || text(a).equals(text(b)) && !(a instanceof Collection) && !(a instanceof Map);
    }

    /** A bare YAML/JSON word as a typed value. */
    public static Object scalar(String s) {
        switch (s) {
            case "", "~", "null": return null;
            case "true": return Boolean.TRUE;
            case "false": return Boolean.FALSE;
            default:
        }
        int i = 0, n = s.length(), digits = 0, frac = 0;
        if (s.charAt(0) == '-' || s.charAt(0) == '+') i++;
        boolean dot = false, exp = false;
        for (; i < n; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') { digits++; if (dot) frac++; }
            else if (c == '.' && !dot && !exp && digits > 0) dot = true;
            else if ((c == 'e' || c == 'E') && !exp && digits > 0 && i + 1 < n) {
                exp = true;
                if (s.charAt(i + 1) == '-' || s.charAt(i + 1) == '+') i++;
                if (i + 1 >= n) return s;
            } else return s;
        }
        if (digits == 0 || dot && frac == 0) return s;
        try {
            if (!dot && !exp && digits < 18) return Long.parseLong(s.charAt(0) == '+' ? s.substring(1) : s);
            double d = Double.parseDouble(s);
            return Double.isInfinite(d) ? s : (Object) d;
        } catch (NumberFormatException e) {
            return s;
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object v) { return v instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of(); }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object v) { return v instanceof List<?> l ? (List<Object>) l : List.of(); }
}
