package dev.trellis.paper.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.classes.Changer.ChangeMode;
import ch.njol.skript.classes.ClassInfo;
import ch.njol.skript.conditions.base.PropertyCondition;
import ch.njol.skript.classes.Parser;
import ch.njol.skript.lang.*;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.skript.registrations.Classes;
import ch.njol.skript.util.LiteralUtils;
import ch.njol.util.Kleenean;
import dev.trellis.core.Values;
import dev.trellis.paper.*;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.java.JavaPlugin;
import org.skriptlang.skript.addon.SkriptAddon;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValue;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistry;
import org.skriptlang.skript.bukkit.registration.BukkitSyntaxInfos;
import org.skriptlang.skript.registration.DefaultSyntaxInfos;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

/** The Skript addon. {@link SecElement} builds layouts; this class has everything that opens, fills and answers them. */
public final class Syntax {
    private Syntax() {}

    public static void register(JavaPlugin plugin) {
        SkriptAddon addon = Skript.instance().registerAddon(Syntax.class, plugin.getName());
        Classes.registerClass(new ClassInfo<>(LayoutDraft.class, "trellislayout").user("trellis ?layouts?").name("Layout")
            .description("A layout with its data, ready to be shown.").since("1.0.0").parser(new Parser<>() {
                @Override public boolean canParse(ParseContext c) { return false; }
                @Override public String toString(LayoutDraft d, int flags) { return "layout " + d.id(); }
                @Override public String toVariableNameString(LayoutDraft d) { return "layout:" + d.id(); }
            }));
        SyntaxRegistry r = addon.syntaxRegistry();
        r.register(SyntaxRegistry.SECTION, SyntaxInfo.builder(SecElement.class).supplier(SecElement::new).addPatterns(SecElement.PATTERNS).build());
        r.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffLayout.class).supplier(EffLayout::new).addPatterns(EffLayout.PATTERNS).build());
        r.register(SyntaxRegistry.CONDITION, PropertyCondition.infoBuilder(CondFonts.class, PropertyCondition.PropertyType.HAVE, "[the] layout fonts", "players").supplier(CondFonts::new).build());
        expression(r, ExprLast.class, LayoutDraft.class, ExprLast::new, ExprLast.PATTERN);
        expression(r, ExprValue.class, Object.class, ExprValue::new, ExprValue.PATTERNS);
        expression(r, ExprDetail.class, Object.class, ExprDetail::new, ExprDetail.PATTERNS);
        addon.registry(EventValueRegistry.class).register(EventValue.simple(LayoutEvent.class, Player.class, LayoutEvent::getPlayer));
        EvtLayout.EVENTS.forEach((name, type) -> r.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(EvtLayout.class, "Layout " + name)
            .supplier(EvtLayout::new).addEvent(type)
            .addPatterns(name.equals("action") ? "layout action [%-string%] [in [layout] %-string%]" : "layout " + name + " [(in|of) [layout] %-string%]")
            .addDescription("Called when a player's layout gets: " + name + ".").addSince("1.0.0").build()));
    }

    private static <E extends Expression<T>, T> void expression(SyntaxRegistry r, Class<E> c, Class<T> type, java.util.function.Supplier<E> make, String... patterns) {
        r.register(SyntaxRegistry.EXPRESSION, DefaultSyntaxInfos.Expression.builder(c, type).supplier(make).addPatterns(patterns).build());
    }

    /** Whether players see layouts as designed; scripts can show something else to the others. */
    public static final class CondFonts extends PropertyCondition<Player> {
        @Override public boolean check(Player p) { return Trellis.get() != null && Trellis.get().hasFonts(p); }
        @Override protected String getPropertyName() { return "layout fonts"; }
    }

    /** Shows, loads, fills, refreshes and closes layouts. */
    public static final class EffLayout extends Effect {
        static final String[] PATTERNS = {
            "(show|open) [the] layout %string/trellislayout% (to|for) %players% [top:on top [of the current (one|layout)]|world:as [a] hologram [(with|at) scale %-number%]]",
            "(show|open) %trellislayout% (to|for) %players% [top:on top [of the current (one|layout)]|world:as [a] hologram [(with|at) scale %-number%]]",
            "load [the] layout %string% [into %-~object%]",
            "set layout data %string% of %trellislayouts/players% to %objects%",
            "close [the] layout (of|for) %players%",
            "(refresh|redraw) [the] layout (of|for) %players%",
            "go back in [the] layout of %players%",
        };
        private int pattern;
        private boolean top, world;
        private Expression<?>[] e;

        @Override
        public boolean init(Expression<?>[] e, int pattern, Kleenean delayed, ParseResult r) {
            this.pattern = pattern;
            this.e = e.clone();
            top = r.hasTag("top");
            world = r.hasTag("world");
            if (pattern == 3) {
                this.e[2] = LiteralUtils.defendExpression(e[2]);
                return LiteralUtils.canInitSafely(this.e[2]);
            }
            if (pattern == 2 && e[1] != null && !Convert.settable(e[1])) { Skript.error("A layout can only be loaded into a variable"); return false; }
            return true;
        }

        @Override
        protected void execute(Event event) {
            try {
                switch (pattern) {
                    case 0, 1 -> {
                        LayoutDraft d = Convert.draft(e[0].getSingle(event));
                        if (d == null) { error("There is no layout to show"); return; }
                        for (Object p : e[1].getArray(event)) {
                            LayoutView v = Convert.view((Player) p);
                            if (top && v != null) v.open(d);
                            else if (!world) d.open((Player) p);
                            else if (e[2] == null) d.openInWorld((Player) p);
                            else if (e[2].getSingle(event) instanceof Number n) d.openInWorld((Player) p, n.doubleValue());
                        }
                    }
                    case 2 -> {
                        LayoutDraft d = Convert.draft(e[0].getSingle(event));
                        if (d == null) return;
                        SecElement.last(event, d);
                        if (e[1] != null) e[1].change(event, new Object[] {d}, ChangeMode.SET);
                    }
                    case 3 -> {
                        String name = Values.text(e[0].getSingle(event));
                        if (name.isEmpty()) return;
                        for (Object o : e[1].getArray(event)) {
                            Object value = Convert.value(e[2], event);
                            if (o instanceof LayoutDraft d) d.data(name, value);
                            else if (o instanceof Player p && Convert.view(p) != null) Convert.view(p).data(name, value);
                        }
                    }
                    default -> {
                        for (Object p : e[0].getArray(event)) {
                            LayoutView v = Convert.view((Player) p);
                            if (v == null) continue;
                            if (pattern == 4) v.close(); else if (pattern == 5) v.refresh(); else v.back();
                        }
                    }
                }
            } catch (IllegalArgumentException x) { error(x.getMessage()); }
        }

        @Override public String toString(Event event, boolean debug) { return List.of("show layout", "show layout", "load layout", "set layout data", "close layout", "refresh layout", "go back in layout").get(pattern); }
    }

    /** The layout this trigger made or loaded last. */
    public static final class ExprLast extends SimpleExpression<LayoutDraft> {
        static final String PATTERN = "[the] last [created|made|loaded] layout [dialog]";
        @Override public boolean init(Expression<?>[] e, int pattern, Kleenean delayed, ParseResult r) { return true; }
        @Override protected LayoutDraft[] get(Event e) { return SecElement.last(e) instanceof LayoutDraft d ? new LayoutDraft[] {d} : new LayoutDraft[0]; }
        @Override public boolean isSingle() { return true; }
        @Override public Class<LayoutDraft> getReturnType() { return LayoutDraft.class; }
        @Override public String toString(Event e, boolean debug) { return "last created layout"; }
    }

    /** The value of a control, to read and to set; for a layout that isn't open yet, its starting value. */
    public static final class ExprValue extends SimpleExpression<Object> {
        static final String[] PATTERNS = {"[the] layout value %string% [(of|for) %-player/trellislayout%]"};
        private Expression<String> name;
        private Expression<?> of;

        @Override @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] e, int pattern, Kleenean delayed, ParseResult r) {
            name = (Expression<String>) e[0];
            of = e[1];
            if (of == null && !getParser().isCurrentEvent(LayoutEvent.class)) { Skript.error("Outside a layout event, say whose value you mean: layout value \"x\" of player"); return false; }
            return true;
        }

        private Object target(Event e) {
            Object o = of == null ? ((LayoutEvent) e).getView() : of.getSingle(e);
            return o instanceof Player p ? Convert.view(p) : o;
        }

        @Override protected Object[] get(Event e) {
            String n = name.getSingle(e);
            if (n == null || !(target(e) instanceof LayoutView v)) return new Object[0];
            return Arrays.copyOf(Convert.back(v.value(n)), v.value(n) == null ? 0 : 1);
        }

        @Override public Class<?>[] acceptChange(ChangeMode mode) { return mode == ChangeMode.SET ? new Class<?>[] {Object.class} : null; }

        @Override public void change(Event e, Object[] delta, ChangeMode mode) {
            String n = name.getSingle(e);
            if (n == null) return;
            Object v = Convert.value(delta[0]);
            switch (target(e)) {
                case LayoutView view -> { view.value(n, v); view.refresh(); }
                case LayoutDraft draft -> draft.value(n, v);
                case null, default -> { }
            }
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<Object> getReturnType() { return Object.class; }
        @Override public String toString(Event e, boolean debug) { return "layout value " + name.toString(e, debug); }
    }

    /** What a layout event is about. */
    public static final class ExprDetail extends SimpleExpression<Object> {
        static final String[] PATTERNS = {"[the] layout id", "[the] [layout] control id", "[the] new [layout] value", "[the] [changed] layout value name", "[the] layout action name", "[the] layout argument[plural:s] %string%", "[the] layout close reason"};
        private static final List<Class<?>> EVENTS = List.of(LayoutEvent.class, LayoutEvent.class, LayoutEvent.Change.class, LayoutEvent.Change.class, LayoutEvent.class, LayoutEvent.Action.class, LayoutEvent.Close.class);
        private int pattern;
        private boolean plural;
        private Expression<String> name;

        @Override @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] e, int pattern, Kleenean delayed, ParseResult r) {
            this.pattern = pattern;
            plural = r.hasTag("plural");
            if (pattern == 5) name = (Expression<String>) e[0];
            for (Class<? extends Event> c : getParser().getCurrentEvents() == null ? new Class[0] : getParser().getCurrentEvents()) if (EVENTS.get(pattern).isAssignableFrom(c)) return true;
            if (pattern != 2) Skript.error("This can only be used in a layout event that has it, such as 'on layout " + (pattern == 5 ? "action" : pattern == 6 ? "close" : pattern == 3 ? "change" : "click") + "'");
            return false;
        }

        @Override protected Object[] get(Event e) {
            if (!(e instanceof LayoutEvent l)) return new Object[0];
            Object v = switch (pattern) {
                case 0 -> l.getLayoutId();
                case 1 -> l.getControlId();
                case 2 -> l instanceof LayoutEvent.Change c ? c.getValue() : null;
                case 3 -> l instanceof LayoutEvent.Change c ? c.getKey() : null;
                case 4 -> l instanceof LayoutEvent.Action a ? a.getName() : l instanceof LayoutEvent.Submit s ? s.getName() : null;
                case 5 -> l instanceof LayoutEvent.Action a && name.getSingle(e) != null ? Convert.path(a.getArgs(), name.getSingle(e)) : null;
                default -> l instanceof LayoutEvent.Close c ? c.getReason().name().toLowerCase(Locale.ROOT) : null;
            };
            Object[] all = Convert.back(v);
            return plural || all.length < 2 ? all : new Object[] {all[0]};
        }

        @Override public boolean isSingle() { return !plural; }
        @Override public Class<?> getReturnType() { return pattern == 2 || pattern == 5 ? Object.class : String.class; }
        @Override public String toString(Event e, boolean debug) { return List.of("layout id", "control id", "new layout value", "layout value name", "layout action name", "layout argument", "layout close reason").get(pattern); }
    }

    /** {@code on layout click}, {@code on layout action "purchase" in "shop:main"} and so on. */
    public static final class EvtLayout extends SkriptEvent {
        static final Map<String, Class<? extends LayoutEvent>> EVENTS = new LinkedHashMap<>();
        static {
            EVENTS.put("open", LayoutEvent.Open.class);
            EVENTS.put("close", LayoutEvent.Close.class);
            EVENTS.put("click", LayoutEvent.Click.class);
            EVENTS.put("change", LayoutEvent.Change.class);
            EVENTS.put("action", LayoutEvent.Action.class);
            EVENTS.put("submit", LayoutEvent.Submit.class);
            EVENTS.put("cancel", LayoutEvent.Cancel.class);
        }
        private Literal<?> action, layout;

        @Override public boolean init(Literal<?>[] a, int pattern, ParseResult r) {
            layout = a[a.length - 1];
            action = a.length > 1 ? a[0] : null;
            return true;
        }

        @Override public boolean check(Event e) {
            if (!(e instanceof LayoutEvent l) || layout != null && !l.getLayoutId().equals(layout.getSingle(e))) return false;
            return action == null || l instanceof LayoutEvent.Action a && a.getName().equals(action.getSingle(e));
        }

        @Override public String toString(Event e, boolean debug) { return "layout event" + (layout == null ? "" : " in " + layout.toString(e, debug)); }
    }
}
