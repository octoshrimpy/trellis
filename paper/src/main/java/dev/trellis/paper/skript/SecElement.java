package dev.trellis.paper.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.config.SectionNode;
import ch.njol.skript.lang.EffectSection;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.TriggerItem;
import ch.njol.skript.lang.TriggerSection;
import ch.njol.skript.lang.parser.ParserInstance;
import ch.njol.skript.util.LiteralUtils;
import ch.njol.skript.variables.Variables;
import ch.njol.util.Kleenean;
import dev.trellis.core.Components;
import dev.trellis.core.Components.Comp;
import dev.trellis.core.Components.Kind;
import dev.trellis.core.Components.Prop;
import dev.trellis.core.Layout;
import dev.trellis.core.Problems;
import dev.trellis.core.SMap;
import dev.trellis.core.Values;
import dev.trellis.paper.Trellis;
import java.util.*;
import org.bukkit.event.Event;

/**
 * Everything that builds a layout: {@code create layout dialog}, and the components and properties inside it.
 * The lines run like any other Skript code, so loops, conditions and variables work between them. What is
 * being built is kept in the running trigger's local variables and never shared with another run.
 */
public final class SecElement extends EffectSection {
    private static final String STACK = "trellis building", LAST = "trellis last layout";
    /** Type of the sections that aren't components. */
    private static final String LAYOUT = "layout", ACTIONS = "actions";

    static final List<String> PATTERNS = new ArrayList<>();
    /** What a pattern builds: the name of a component or property, or a word with a space for the special ones below. */
    private static final List<String> WHAT = new ArrayList<>();

    private static void add(String what, String pattern) { WHAT.add(what); PATTERNS.add(pattern); }

    static {
        add(" create", "(create|make) [a] [new] layout [dialog] %string% [with id %-string%]");
        add(" actions", "[the] (actions|bottom buttons)");
        add(" when", "when %string%");
        add(" otherwise", "otherwise");
        add(" grid", "[a] grid with %number% column[s]");
        add(" bind", "bind[ed] to %string%");
        add(" range", "range [from] %number% to %number%");
        add(" at", "at %number%(,| and) %number%");
        add(" option", "[an] option %object% (labelled|labeled) %string%");
        add(" property", "property %string% [(is|to)] %objects%");
        add(" data", "data %string% is %objects%");
        add(" tokens", "[theme] token %string% (is|to) %objects%");
        add(" state", "value %string% starts as %objects%");
        add(" close", "click to close");
        add(" back", "click to go back");
        add(" cancel", "click to cancel");
        add(" refresh", "click to refresh");
        add(" submit", "click to submit [%-string%]");
        add(" emit", "click to emit %string%");
        add(" arg", "with argument %string% (as|being) %objects%");
        add(" open", "click to open [layout] %string%");
        add(" command", "click to run [the] [player] command %string%");
        add(" console", "click to run [the] console command %string%");
        add(" function", "click to run [the] function %string%");
        add(" toggle", "click to toggle %string%");
        add(" set", "click to set %string% to %object%");
        Set<String> names = new LinkedHashSet<>();
        for (Comp c : Components.all()) if (!Set.of("if", "slot").contains(c.name())) names.add(c.name());
        for (Comp c : Components.all()) names.addAll(c.props().keySet());
        names.addAll(Components.SHARED.keySet());
        names.addAll(Components.LAYOUT.keySet());
        names.removeAll(Set.of("on", "else", "bind", "range", "columns", "body", "actions", "components", "styles", "tokens", "state", "data", "sources", "title", "condition"));
        for (String n : names) add(n, "[a[n]] " + words(n) + " [%-objects%] [with id %-string%]");
    }

    /** {@code maxLines} as Skript authors write it: {@code max lines}. */
    static String words(String name) { return name.replaceAll("([A-Z])", " $1").toLowerCase(Locale.ROOT); }

    private String what, type;
    private boolean component;
    private Prop prop;
    private Expression<?>[] args;

    private static SecElement around(ParserInstance p) {
        List<TriggerSection> all = p.getCurrentSections();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i) instanceof SecElement e) return e;
        return null;
    }

    @Override
    public boolean init(Expression<?>[] e, int pattern, Kleenean delayed, ParseResult result, SectionNode node, List<TriggerItem> items) {
        what = WHAT.get(pattern);
        SecElement parent = around(getParser());
        boolean top = what.equals(" create");
        if (!top && parent == null) return false; // the same words mean nothing to us outside a layout
        if (top && parent != null) { Skript.error("A layout can't be created inside another one. Use 'click to open' to lead from one to the other"); return false; }
        args = e.clone();
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null) continue; // an optional part that isn't there
            args[i] = LiteralUtils.defendExpression(args[i]);
            if (!LiteralUtils.canInitSafely(args[i])) return false;
        }

        if (top) {
            type = LAYOUT;
            if (node == null) return false; // Skript also tries a section's line alone; an error here would hide the real one
        } else if (what.equals(" actions")) {
            if (!parent.type.equals(LAYOUT)) { Skript.error("'actions' belongs directly into the layout, not into a '" + parent.type + "'"); return false; }
            type = ACTIONS;
        } else if (what.equals(" grid")) { type = "grid"; component = true; }
        else if (what.equals(" when")) { type = "if"; component = true; }
        else if (what.equals(" otherwise")) {
            if (node == null) return false;
            type = parent.type; // its lines go where those of 'when' could go
        }
        else if (what.startsWith(" ")) {
            if (node != null) { Skript.error("This line can't have anything below it"); return false; }
            return special(parent);
        } else if (!element(parent, node != null)) return false;

        if (component && !parent.holds()) { Skript.error("A '" + parent.type + "' can't have a '" + type + "' inside it"); return false; }
        if (node == null) return true;
        if (type == null) { Skript.error("A property can't have anything below it"); return false; }

        // the layout is finished in one go, so nothing inside may wait
        Kleenean before = getParser().getHasDelayBefore();
        getParser().setHasDelayBefore(Kleenean.FALSE);
        loadCode(node);
        boolean waits = !getParser().getHasDelayBefore().isFalse();
        getParser().setHasDelayBefore(before);
        if (waits) { Skript.error("You can't wait while creating a layout. Collect the data first, then create the layout"); return false; }
        return true;
    }

    private boolean holds() { return type.equals(LAYOUT) || type.equals(ACTIONS) || Components.get(type).children(); }

    private Prop property(String name) {
        if (type.equals(LAYOUT)) return Components.LAYOUT.get(name);
        if (type.equals(ACTIONS)) return null;
        Prop p = Components.get(type).props().get(name);
        return p != null && !name.equals(Components.get(type).main()) ? p : Components.SHARED.get(name);
    }

    /** Decides whether a name is a property of what is around it, or a component. */
    private boolean element(SecElement parent, boolean section) {
        Prop p = parent.property(what);
        if (p != null && !section && args[1] == null) {
            if (args[0] == null && p.kind() != Kind.BOOL) { Skript.error("'" + words(what) + "' needs a value"); return false; }
            prop = p;
            return true;
        }
        Comp c = Components.get(what);
        if (c == null) { Skript.error(parent.type.equals(LAYOUT) || parent.type.equals(ACTIONS) ? "'" + words(what) + "' belongs into a component" : "A '" + parent.type + "' has no '" + words(what) + "'"); return false; }
        type = what;
        component = true;
        if (args[0] != null && c.main().equals("children")) { Skript.error("A '" + what + "' takes its contents below it, not a value"); return false; }
        return true;
    }

    private boolean special(SecElement parent) {
        String need = switch (what) {
            case " bind", " range", " option" -> what.trim().equals("option") ? "options" : what.trim();
            case " at" -> "x";
            case " data", " state", " tokens" -> null;
            default -> "";
        };
        if (need == null) { if (parent.type.equals(LAYOUT)) return true; Skript.error("This belongs directly into the layout"); return false; }
        if (what.equals(" property")) return true;
        if (need.isEmpty()) { // a click action
            if (parent.type.equals("button") || parent.type.equals("card")) return true;
            Skript.error("Only a button or a card can have a click action");
            return false;
        }
        if (parent.property(need) != null) return true;
        Skript.error("A '" + parent.type + "' has no '" + what.trim() + "'");
        return false;
    }

    // ---- running ----

    @SuppressWarnings("unchecked")
    private static Deque<Map<String, Object>> stack(Event e) { return (Deque<Map<String, Object>>) Variables.getVariable(STACK, e, true); }

    /** The layout this run of the trigger created or loaded last. */
    static Object last(Event e) { return Variables.getVariable(LAST, e, true); }
    static void last(Event e, Object draft) { Variables.setVariable(LAST, draft, e, true); }

    private Object arg(int i, Event e) { return args[i] == null ? null : Convert.value(args[i], e); }
    private String text(int i, Event e) { return Values.text(arg(i, e)); }

    @Override
    protected TriggerItem walk(Event e) {
        if (what.equals(" create")) { create(e); return getNext(); }
        Deque<Map<String, Object>> stack = stack(e);
        if (stack == null || stack.isEmpty()) return getNext();
        Map<String, Object> top = stack.peek();
        if (what.startsWith(" ") && type == null) special(e, top);
        else if (prop != null) {
            Object v = args[0] == null ? true : arg(0, e);
            boolean list = prop.kind() == Kind.OPTIONS || prop.kind() == Kind.LIST || prop.kind() == Kind.RANGE;
            if (list && !(v instanceof List) && !(v instanceof Map) && !(v instanceof String s && s.contains("{{"))) v = new ArrayList<>(Collections.singletonList(v));
            top.put(prop.name(), v);
        } else {
            SMap m = new SMap();
            if (type.equals(ACTIONS)) m.put("", list(stack.peekLast(), "actions"));
            else if (what.equals(" otherwise")) {
                List<Object> before = children(top);
                if (before.isEmpty() || !Values.map(before.getLast()).containsKey("if")) { error("'otherwise' has to follow a 'when'"); return getNext(); }
                m.put("", list(Values.map(before.getLast()), "else"));
            }
            else {
                Comp c = Components.get(type);
                m.put(type, c.main().equals("children") ? new ArrayList<>() : arg(0, e));
                if (args.length > 1 && args[1] != null) m.put("id", text(1, e));
                children(top).add(m);
            }
            if (first != null) { stack.push(m); body(e); stack.pop(); }
        }
        return getNext();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> in, String key) {
        Object l = in.get(key);
        if (!(l instanceof ArrayList)) in.put(key, l = new ArrayList<>());
        return (List<Object>) l;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> children(Map<String, Object> of) {
        String first = of.keySet().iterator().next();
        if (first.isEmpty()) return (List<Object>) of.get(""); // 'actions'
        Comp c = Components.get(first);
        return list(of, c == null ? "body" : c.main().equals("children") ? first : "children");
    }

    /** Runs the lines below this one and comes back, instead of going on with what follows the section. */
    private void body(Event e) {
        TriggerItem after = getNext();
        if (last != null) last.setNext(null);
        try { TriggerItem.walk(first, e); } finally { if (last != null) last.setNext(after); }
    }

    private void create(Event e) {
        SMap layout = new SMap();
        layout.put("title", arg(0, e));
        Deque<Map<String, Object>> stack = new ArrayDeque<>();
        stack.push(layout);
        Variables.setVariable(STACK, stack, e, true);
        last(e, null);
        try { if (first != null) body(e); } finally { Variables.setVariable(STACK, null, e, true); }
        Problems p = new Problems("");
        Map<String, Object> data = Values.map(layout.remove("data"));
        Layout l = Layout.read(layout, p);
        for (Problems.Problem x : p.list()) if (x.error()) error("The layout can't be created: " + x.message() + " (" + x.path() + ")"); else warning(x.message());
        if (p.hasErrors()) return;
        var draft = Trellis.get().layout(args[1] == null ? "skript:" + Values.text(layout.get("title")).toLowerCase(Locale.ROOT).replaceAll("§.", "").replaceAll("[^a-z0-9]+", "_") : text(1, e), l);
        data.forEach(draft::data);
        last(e, draft);
    }

    private void special(Event e, Map<String, Object> top) {
        String kind = what.trim();
        switch (kind) {
            case "bind" -> top.put("bind", text(0, e));
            case "range" -> top.put("range", new ArrayList<>(Arrays.asList(arg(0, e), arg(1, e))));
            case "at" -> { top.put("x", arg(0, e)); top.put("y", arg(1, e)); }
            case "option" -> {
                Map<String, Object> m = new LinkedHashMap<>(Values.map(top.get("options")));
                m.put(text(0, e), arg(1, e));
                top.put("options", m);
            }
            case "property" -> top.put(text(0, e), arg(1, e));
            case "data", "state", "tokens" -> {
                Map<String, Object> m = new LinkedHashMap<>(Values.map(top.get(kind)));
                m.put(text(0, e), arg(1, e));
                top.put(kind, m);
            }
            case "arg" -> {
                Map<String, Object> m = new LinkedHashMap<>(Values.map(top.get("args")));
                m.put(text(0, e), arg(1, e));
                top.put("args", m);
            }
            case "submit" -> top.put(kind, args[0] == null ? true : arg(0, e));
            case "set" -> { Map<String, Object> m = new LinkedHashMap<>(Values.map(top.get(kind))); m.put(text(0, e), arg(1, e)); top.put(kind, m); }
            case "emit", "open", "command", "console", "function", "toggle" -> top.put(kind, text(0, e));
            default -> top.put(kind, true);
        }
    }

    @Override
    public String toString(Event e, boolean debug) { return "layout " + (prop != null ? prop.name() : type != null ? type : what.trim()); }
}
