package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One open layout: its values, its interface state, and what its controls do. The server and the studio both
 * run this class, so a layout behaves the same in both. Not thread-safe; a session belongs to one player.
 *
 * <p>Three kinds of state are kept apart: {@link #data} comes from the application and is only read,
 * {@link #values} and {@link #draft} are what the player sets, and {@link #ui} is which dropdown, tab or page is open.
 */
public final class Session {
    public static final int MAX_BOXES = 4000, MAX_EFFECTS = 50;

    public final Layout layout;
    public final Host host;
    /** Where reusable components without a namespace are looked up after the layout's own; "" for nowhere. */
    final String namespace;
    public final Map<String, Object> data = new LinkedHashMap<>();
    /** Values that are set for good, and changes that still wait for a submit. */
    private final Map<String, Object> values = new LinkedHashMap<>(), draft = new LinkedHashMap<>();
    /** Values of controls nobody has touched. */
    final Map<String, Object> defaults = new LinkedHashMap<>();
    final Map<String, Object> ui = new LinkedHashMap<>();
    private final boolean drafts;
    private List<Click> clicks = List.of();
    List<Builder.Origin> origins = List.of();
    private Frame frame;
    private Frame.Edit editing;
    private int revision;

    /** What a click does: changes this session and adds what is left to do to {@code out}. */
    interface Click { void run(List<Frame.Effect> out); }

    public Session(Layout layout, Host host) { this(layout, host, ""); }

    /** @param id the layout's id; components of the same namespace can be used by their name alone */
    public Session(Layout layout, Host host, String id) {
        namespace = id.indexOf(':') < 0 ? "" : id.substring(0, id.indexOf(':'));
        this.layout = layout;
        this.host = host;
        data.putAll(Values.map(layout.props.get("data")));
        values.putAll(Values.map(layout.props.get("state")));
        Object d = layout.props.get("draft");
        drafts = d instanceof Boolean b ? b : submits(layout.body) || submits(layout.actions) || layout.components.values().stream().anyMatch(t -> submits(t.body()));
    }

    private static boolean submits(List<Node> nodes) {
        for (Node n : nodes) {
            for (Object a : Values.list(Values.map(n.props().get("on")).get("click"))) if (Values.map(a).containsKey("submit")) return true;
            if (submits(n.children()) || submits(n.otherwise())) return true;
        }
        return false;
    }

    /** Draws the current state. Everything drawn earlier stops being clickable. */
    public Frame render() {
        revision++;
        Builder b = new Builder(this);
        frame = b.build();
        clicks = b.clicks;
        origins = b.origins;
        return frame;
    }

    public Frame frame() { return frame; }

    /** Counts up with every render; a click has to name the revision it was made on. */
    public int revision() { return revision; }

    public boolean drafts() { return drafts; }

    /** Runs a click of the last render. Unknown numbers do nothing. */
    public List<Frame.Effect> click(int action) {
        List<Frame.Effect> out = new ArrayList<>();
        if (action >= 0 && action < clicks.size()) clicks.get(action).run(out);
        return out;
    }

    /** Whether the last render had something with this action number. */
    public boolean offers(int action) { return action >= 0 && action < clicks.size(); }

    /** Id of the button or card behind a click of the last render, or null when it belongs to another control. */
    public String clicked(int action) { return action >= 0 && action < origins.size() ? origins.get(action).id() : null; }

    /** Runs the actions of a layout event such as {@code open} or {@code submit}. */
    public List<Frame.Effect> event(String name) {
        List<Frame.Effect> out = new ArrayList<>();
        run(Values.list(Values.map(layout.props.get("on")).get(name)), new Env(this), "", out);
        return out;
    }

    // ---- values ----

    public Object get(String key) {
        if (draft.containsKey(key)) return draft.get(key);
        if (values.containsKey(key)) return values.get(key);
        return defaults.get(key);
    }

    boolean known(String key) { return draft.containsKey(key) || values.containsKey(key) || defaults.containsKey(key); }

    /** Sets a value from the server's side; it replaces a draft of the same name. */
    public void set(String key, Object value) { draft.remove(key); values.put(key, value); }

    void change(String key, Object value) { (drafts ? draft : values).put(key, value); }

    /** Every value: defaults, then set values, then drafts. */
    public Map<String, Object> all() {
        Map<String, Object> m = new LinkedHashMap<>(defaults);
        m.putAll(values);
        m.putAll(draft);
        return m;
    }

    /** Changes that were not submitted yet. */
    public Map<String, Object> pending() { return new LinkedHashMap<>(draft); }

    /** The edit that is waiting for Minecraft's own input, or null. */
    public Frame.Edit editing() { return editing; }

    void edit(Frame.Edit e, List<Frame.Effect> out) { editing = e; out.add(new Frame.Effect(Frame.Effect.Kind.EDIT, e.control(), e.key(), e.value())); }

    /**
     * Takes the result of an edit. The value comes from the client, so it is checked here.
     *
     * @param value null when the player cancelled
     */
    public List<Frame.Effect> finishEdit(Object value) {
        List<Frame.Effect> out = new ArrayList<>();
        Frame.Edit e = editing;
        editing = null;
        if (e == null || value == null) return out;
        if (e.number()) {
            Double d = Values.number(value);
            if (d == null || d.isNaN() || d.isInfinite()) return out;
            value = Builder.snap(d, e.min(), e.max(), e.step());
        } else {
            String s = Values.text(value).replace("\r", "");
            StringBuilder b = new StringBuilder();
            s.codePoints().filter(c -> c >= ' ' && c != 127 || c == '\n' && e.multiline()).limit(e.maxLength()).forEach(b::appendCodePoint);
            value = b.toString();
        }
        changed(e.control(), e.key(), value, editActions, editEnv, out);
        return out;
    }

    List<Object> editActions = List.of();
    Env editEnv;
    private int depth;

    void changed(String control, String key, Object value, List<Object> actions, Env env, List<Frame.Effect> out) {
        if (Values.same(get(key), value)) return;
        change(key, value);
        out.add(new Frame.Effect(Frame.Effect.Kind.CHANGE, control, key, value));
        Env e = (env == null ? new Env(this) : env).with(Map.of("value", value));
        if (depth >= 8) return; // a change action that sets values causes changes itself
        depth++;
        run(actions, e, control, out);
        run(Values.list(Values.map(layout.props.get("on")).get("change")), e, control, out);
        depth--;
    }

    // ---- actions ----

    void run(List<Object> actions, Env env, String control, List<Frame.Effect> out) {
        for (Object o : actions) {
            if (out.size() >= MAX_EFFECTS) return;
            Map<String, Object> a = Values.map(o);
            if (a.isEmpty()) continue;
            String kind = a.keySet().iterator().next();
            Object v = a.get(kind);
            switch (kind) {
                case "set" -> Values.map(v).forEach((k, x) -> changed(control, k, env.deep(x), List.of(), env, out));
                case "toggle" -> { String k = env.text(v); changed(control, k, !Values.truthy(get(k)), List.of(), env, out); }
                case "emit", "function" -> out.add(new Frame.Effect(Frame.Effect.Kind.valueOf(kind.toUpperCase()), control, env.text(v), env.deep(a.get("args") == null ? Map.of() : a.get("args"))));
                case "submit" -> {
                    values.putAll(draft);
                    draft.clear();
                    out.add(new Frame.Effect(Frame.Effect.Kind.SUBMIT, control, v == null || v instanceof Boolean ? "" : env.text(v), all()));
                    run(Values.list(Values.map(layout.props.get("on")).get("submit")), env, control, out);
                }
                case "cancel" -> {
                    draft.clear();
                    out.add(new Frame.Effect(Frame.Effect.Kind.CANCEL, control, "", null));
                    run(Values.list(Values.map(layout.props.get("on")).get("cancel")), env, control, out);
                    out.add(new Frame.Effect(Frame.Effect.Kind.CLOSE, control, "", null));
                }
                default -> out.add(new Frame.Effect(Frame.Effect.Kind.valueOf(kind.toUpperCase()), control, v instanceof Boolean ? "" : env.text(v), null));
            }
        }
    }
}
