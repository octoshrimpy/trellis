package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where names in expressions are looked up: first what is nearest (the element of a repeat, the parameters of
 * a component), then the layout's values, then the application's data. {@code state} and {@code data} reach
 * the last two by name.
 */
final class Env implements Expr.Scope {
    final Session session;
    private final Env parent;
    private final Map<String, Object> locals;
    /** Children given to the component that is being drawn, with the surroundings they were written in. */
    List<Node> slot = List.of();
    Env slotEnv;
    Map<String, Layout.Template> templates;
    String namespace = "";
    int depth;
    /** Told apart by repeats, so that every copy of a control has its own state. */
    String key = "";
    List<String> missing = new ArrayList<>();

    Env(Session s) { session = s; parent = null; locals = Map.of(); templates = s.layout.components; namespace = s.namespace; }

    private Env(Env p, Map<String, Object> locals) {
        session = p.session; parent = p; this.locals = locals;
        slot = p.slot; slotEnv = p.slotEnv; templates = p.templates; namespace = p.namespace; depth = p.depth; key = p.key; missing = p.missing;
    }

    Env with(Map<String, Object> more) { return new Env(this, more); }

    /** A component's inside: it sees its parameters and the global values, not the names around its use. */
    Env inside(Map<String, Object> params) {
        Env e = new Env(session);
        Env out = new Env(e, params);
        out.depth = depth + 1; out.key = key; out.missing = missing; out.namespace = namespace; out.templates = templates;
        return out;
    }

    @Override
    public Object get(String name) {
        for (Env e = this; e != null; e = e.parent) if (e.locals.containsKey(name)) return e.locals.get(name);
        if (session.known(name)) return session.get(name);
        if (session.data.containsKey(name)) return session.data.get(name);
        if (name.equals("state")) return session.all();
        if (name.equals("data")) return session.data;
        return MISSING;
    }

    /** Evaluates text with {{ }}; other values stay as they are. */
    Object value(Object v) { return v instanceof String s ? Expr.template(s, this, missing) : v; }

    String text(Object v) { return Values.text(value(v)); }

    /** Evaluates every text inside maps and lists. */
    Object deep(Object v) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, x) -> out.put(String.valueOf(k), deep(x)));
            return out;
        }
        if (v instanceof List<?> l) {
            List<Object> out = new ArrayList<>();
            for (Object x : l) out.add(deep(x));
            return out;
        }
        return value(v);
    }

    /** A property that is an expression by itself, with or without {{ }}. */
    Object expression(Object v) {
        if (!(v instanceof String s)) return v;
        return s.contains("{{") ? Expr.template(s, this, missing) : Expr.eval(Expr.parse(s), this, missing);
    }
}
