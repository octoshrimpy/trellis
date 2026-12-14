package dev.trellis.paper;

import dev.trellis.core.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Opens layouts and keeps track of who has which one open. Other plugins get it with {@link #get()}.
 * Everything here belongs on the server thread.
 *
 * <pre>{@code
 * Trellis.get().layout("shop:main")
 *     .data("balance", 12)
 *     .on(LayoutEvent.Action.class, e -> buy(e.getPlayer(), e.getArgs()))
 *     .open(player);
 * }</pre>
 */
public final class Trellis {
    private static Trellis instance;

    private final Logger log;
    final Settings settings;
    /** Where layouts are shown when nothing else is asked for. */
    final Display display;
    private final Map<UUID, LayoutView> views = new HashMap<>();
    private final Map<String, Layout> addedLayouts = new HashMap<>();
    private final Map<String, Layout.Template> addedComponents = new HashMap<>();
    private final Map<String, Function<Player, Object>> providers = new LinkedHashMap<>();
    private final List<Function<Object, String>> resolvers = new ArrayList<>();
    private final Set<String> reported = new HashSet<>();
    private final SecureRandom random = new SecureRandom();
    Library library = new Library();
    Icons icons;
    final Holograms holograms = new Holograms();
    /** Whether a player's client has the fonts. */
    java.util.function.Predicate<Player> hasPack = p -> true;

    Trellis(Logger log, Settings settings, Display display, Icons icons) {
        this.log = log;
        this.settings = settings;
        this.display = display;
        this.icons = icons;
        providers.put("player", Sources::player);
    }

    /** @throws IllegalStateException when the plugin isn't enabled */
    public static Trellis get() {
        if (instance == null) throw new IllegalStateException("Trellis is not enabled");
        return instance;
    }

    static void set(Trellis t) { instance = t; }

    // ---- what other plugins can add; it survives a reload ----

    /** Adds a layout under an id, such as {@code shop:main}. Files with the same id win. */
    public void registerLayout(String id, Layout layout) { addedLayouts.put(checkId(id), layout); }

    /** Adds a layout from the text of a JSON or YAML file. @throws IllegalArgumentException with every mistake in it */
    public void registerLayout(String id, String text) {
        Problems p = new Problems(checkId(id));
        Layout l = Layout.parse(text, p);
        if (p.hasErrors()) throw new IllegalArgumentException(p.list().toString());
        registerLayout(id, l);
    }

    /** Adds a reusable component, from the same map a file would hold: {@code params} and {@code body}. */
    public void registerComponent(String id, Map<String, Object> definition) {
        Problems p = new Problems(checkId(id));
        Layout.Template t = Layout.template(id, definition, "", 0, p);
        if (p.hasErrors()) throw new IllegalArgumentException(p.list().toString());
        addedComponents.put(id, t);
    }

    /** Makes data available to every layout under a name. It is asked before each drawing; data given to a layout wins. */
    public void registerData(String name, Function<Player, Object> provider) { providers.put(name, provider); }

    /** Teaches layouts which icon an object has. The function returns an icon id, or null when it doesn't know the object. */
    public void registerIcons(Function<Object, String> resolver) { resolvers.add(resolver); }

    private static String checkId(String id) {
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("'" + id + "' is not an id such as shop:main");
        return id;
    }

    // ---- opening ----

    /** Ids of all layouts. */
    public Set<String> layouts() {
        Set<String> s = new TreeSet<>(addedLayouts.keySet());
        s.addAll(library.layouts.keySet());
        return s;
    }

    /** A layout from a datapack, the plugin's folder or another plugin. @throws IllegalArgumentException when there is none */
    public LayoutDraft layout(String id) {
        Library.Entry e = library.layouts.get(id);
        if (e != null && e.broken()) throw new IllegalArgumentException("layout '" + id + "' has mistakes; see /layout validate " + id);
        Layout l = e != null ? e.layout() : addedLayouts.get(id);
        if (l == null) {
            String near = Components.closest(id, layouts());
            throw new IllegalArgumentException("there is no layout '" + id + "'" + (near == null ? "" : "; did you mean '" + near + "'?"));
        }
        return new LayoutDraft(this, id, l);
    }

    /** A layout made in code, for example with {@link Element}. {@code id} is what events report. */
    public LayoutDraft layout(String id, Layout layout) { return new LayoutDraft(this, id, layout); }

    /** Whether this player sees drawn layouts. Without the fonts they get Minecraft's own buttons, and nothing in the world. */
    public boolean hasFonts(Player player) { return hasPack.test(player); }

    /** The layout a player has open, or null. */
    public LayoutView view(Player player) { return views.get(player.getUniqueId()); }

    LayoutView open(Player player, LayoutDraft draft, boolean onTop) { return open(player, draft, onTop, null); }

    /** @param on where to show it, or null: where the layout is whose click opens this one, else as a dialog */
    LayoutView open(Player player, LayoutDraft draft, boolean onTop, Display on) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("layouts can only be opened on the server thread");
        if (!player.isOnline() || !allowed(player, draft.layout)) return null;
        LayoutDraft own = new LayoutDraft(this, draft.id, draft.layout);
        own.data.putAll(draft.data);
        own.handlers.addAll(draft.handlers);
        Session s = new Session(draft.layout, host, draft.id);
        s.data.putAll(draft.data);
        draft.values.forEach(s::set);
        LayoutView.Page page = new LayoutView.Page(own, s);
        LayoutView old = view(player), v;
        if (onTop && old != null) {
            v = old;
            v.history.push(v.page);
            if (v.history.size() > LayoutView.MAX_HISTORY) v.history.removeLast();
            v.page = page;
        } else {
            Display to = on != null ? on : old != null && old.busy ? old.display : display;
            if (old != null) end(old, LayoutEvent.Close.Reason.REPLACED);
            if (old != null && old.display != to) old.display.close(player);
            v = new LayoutView(this, to, player, Long.toString(random.nextLong() & Long.MAX_VALUE, 36), page);
            views.put(player.getUniqueId(), v);
        }
        boolean nested = v.busy;
        v.busy = true;
        fire(v, new LayoutEvent.Open(v));
        if (v.open && v.page == page) run(v, s.event("open"));
        v.busy = nested;
        if (v.open && v.page == page) { if (nested) v.redraw = true; else draw(v); }
        return v;
    }

    private static boolean allowed(Player p, Layout l) {
        String permission = Values.text(l.props.get("permission"));
        return permission.isEmpty() || p.hasPermission(permission);
    }

    void back(LayoutView v) {
        if (!v.open) return;
        if (v.history.isEmpty()) { close(v, LayoutEvent.Close.Reason.PLAYER); return; }
        left(v, LayoutEvent.Close.Reason.PLAYER);
        if (!v.open || v.history.isEmpty()) return;
        v.page = v.history.pop();
        v.refresh();
    }

    /** Closes the dialog on the client too. */
    void close(LayoutView v, LayoutEvent.Close.Reason why) {
        if (!v.open) return;
        v.display.close(v.player);
        end(v, why);
    }

    private void end(LayoutView v, LayoutEvent.Close.Reason why) {
        if (!v.open) return;
        v.open = false;
        views.remove(v.player.getUniqueId(), v);
        left(v, why);
        while (!v.history.isEmpty()) { v.page = v.history.pop(); left(v, why); }
    }

    private void left(LayoutView v, LayoutEvent.Close.Reason why) {
        run(v, v.page.session.event("close"));
        fire(v, new LayoutEvent.Close(v, why));
    }

    void draw(LayoutView v) {
        Session s = v.page.session;
        s.finishEdit(null);
        try {
            providers.forEach((name, f) -> { if (!v.page.draft.data.containsKey(name)) provide(v, name, () -> f.apply(v.player)); });
            Values.map(v.layout().props.get("sources")).forEach((name, what) -> { if (!v.page.draft.data.containsKey(name)) provide(v, name, () -> Sources.read(v.player, Values.text(what))); });
            Frame f = s.render();
            report(v.id(), f.problems());
            v.display.show(v.player, f, key(v), !hasPack.test(v.player));
            v.used = false;
            v.redraw = false;
        } catch (RuntimeException e) {
            log.log(Level.SEVERE, "Could not draw the layout '" + v.id() + "'", e);
            close(v, LayoutEvent.Close.Reason.PLUGIN);
        }
    }

    private void provide(LayoutView v, String name, java.util.function.Supplier<Object> from) {
        try { v.page.session.data.put(name, from.get()); }
        catch (RuntimeException e) { if (reported.add(v.id() + " " + name)) log.log(Level.WARNING, "The data '" + name + "' for the layout '" + v.id() + "' failed: " + e.getMessage()); }
    }

    /** Problems that only show with real data are logged once per layout until the next reload. */
    private void report(String id, List<Problems.Problem> problems) {
        for (Problems.Problem p : problems) if (reported.add(id + p)) log.warning("Layout '" + id + "': " + p);
    }

    private Function<Object, String> key(LayoutView v) {
        String base = "trellis:" + v.token + "/" + v.page.session.revision() + "/";
        return a -> base + a;
    }

    // ---- clicks ----

    /**
     * Handles a click. Everything in it comes from the client: the key has to name this player's open layout,
     * its newest drawing, and an action that drawing offered. What the action does is only known here.
     *
     * @param answer gives what the player entered into Minecraft's own input
     * @return whether the click was accepted
     */
    boolean click(Player player, Key key, Function<Frame.Edit, Object> answer) {
        if (!key.namespace().equals("trellis")) return false;
        String[] k = key.value().split("/", -1);
        LayoutView v = view(player);
        if (v == null || k.length != 3 || !k[0].equals(v.token) || v.busy || v.used) return false;
        Session s = v.page.session;
        if (!k[1].equals(String.valueOf(s.revision()))) return false;
        Frame.Edit edit = s.editing();
        boolean editing = k[2].equals("edit") || k[2].equals("cancel");
        if (editing != (edit != null)) return false;
        int action = -1;
        if (!editing) {
            if (!k[2].matches("[0-9]{1,6}")) return false;
            action = Integer.parseInt(k[2]);
            if (!s.offers(action)) return false;
        }
        long now = System.currentTimeMillis();
        if (!v.allow(now, settings.clicksPerSecond)) return false;
        if (!allowed(player, v.layout())) { close(v, LayoutEvent.Close.Reason.PLUGIN); return false; }

        v.used = true; // a second click on the same drawing, such as a double click on Buy, does nothing
        LayoutView.Page page = v.page;
        v.busy = true;
        v.redraw = true;
        try {
            if (editing) {
                Object value = null;
                if (k[2].equals("edit")) try { value = answer.apply(edit); } catch (RuntimeException e) { value = null; } // a malformed answer counts as cancelled
                run(v, s.finishEdit(value));
            } else {
                String id = s.clicked(action);
                boolean go = true;
                if (id != null) { LayoutEvent.Click e = new LayoutEvent.Click(v, id); fire(v, e); go = !e.isCancelled(); }
                if (go && v.open && v.page == page) run(v, s.click(action));
            }
        } catch (RuntimeException e) {
            log.log(Level.SEVERE, "A click in the layout '" + v.id() + "' failed", e);
        } finally {
            v.busy = false;
        }
        if (!v.open) return true;
        Frame.Edit ask = v.page.session.editing();
        if (ask != null && v.page == page) {
            v.used = false;
            v.display.edit(player, ask, s.frame().title(), key(v));
        } else if (v.redraw) draw(v);
        return true;
    }

    private void run(LayoutView v, List<Frame.Effect> effects) {
        LayoutView.Page page = v.page;
        for (Frame.Effect e : effects) {
            boolean here = v.open && v.page == page;
            switch (e.kind()) {
                case CHANGE -> fire(v, new LayoutEvent.Change(v, e.control(), e.name(), e.value()));
                case EMIT -> fire(v, new LayoutEvent.Action(v, e.control(), e.name(), Values.map(e.value())));
                case SUBMIT -> fire(v, new LayoutEvent.Submit(v, e.control(), e.name(), Values.map(e.value())));
                case CANCEL -> fire(v, new LayoutEvent.Cancel(v, e.control()));
                case CLOSE -> { if (here) close(v, LayoutEvent.Close.Reason.PLAYER); }
                case BACK -> { if (here) back(v); }
                case OPEN -> { if (here) follow(v, e.name()); }
                case REFRESH -> v.redraw = true;
                case EDIT -> { }
                case COMMAND -> command(v, e.name());
                case CONSOLE -> console(v, e.name());
                case FUNCTION -> function(v, e.name(), Values.map(e.value()));
            }
        }
    }

    private void follow(LayoutView v, String id) {
        try {
            if (open(v.player, layout(id), true) == null) v.player.sendMessage(PaperDisplay.markup("<red>You may not open this."));
        } catch (IllegalArgumentException e) {
            if (reported.add(v.id() + " open " + id)) log.warning("Layout '" + v.id() + "': " + e.getMessage());
        }
    }

    private static String oneLine(String c) { return (c.startsWith("/") ? c.substring(1) : c).replaceAll("\\p{Cntrl}", " ").trim(); }

    /** Runs as the player, with the player's own permissions. */
    private void command(LayoutView v, String line) {
        String c = oneLine(line);
        if (c.isEmpty()) return;
        if (settings.playerCommand(c)) v.player.performCommand(c);
        else denied(v, "command", c, "commands.player");
    }

    private void console(LayoutView v, String line) {
        String c = oneLine(line);
        if (settings.consoleCommand(c)) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
        else denied(v, "console", c, "commands.console");
    }

    private void function(LayoutView v, String id, Map<String, Object> args) {
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || !settings.function(id)) { denied(v, "function", id, "commands.functions"); return; }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute as " + v.player.getUniqueId() + " at @s run function " + id + (args.isEmpty() ? "" : " " + Snbt.write(args)));
    }

    private void denied(LayoutView v, String kind, String what, String setting) {
        log.warning("Layout '" + v.id() + "' wanted to run the " + kind + " '" + what + "' for " + v.player.getName() + ", but " + setting + " in config.yml doesn't allow it");
    }

    private void fire(LayoutView v, LayoutEvent e) {
        for (LayoutDraft.Handler<?> h : List.copyOf(v.page.draft.handlers)) {
            try { h.call(e); } catch (RuntimeException x) { log.log(Level.SEVERE, "A handler for the layout '" + v.id() + "' failed", x); }
        }
        Bukkit.getPluginManager().callEvent(e);
    }

    // ---- life cycle ----

    void quit(Player p) { LayoutView v = view(p); if (v != null) end(v, LayoutEvent.Close.Reason.QUIT); }

    /** Closes layouts nobody used for a while; the client doesn't tell when another plugin replaced a dialog. */
    void expire(long now) {
        for (LayoutView v : List.copyOf(views.values())) if (now - v.lastUse > settings.expireMinutes * 60_000L) close(v, LayoutEvent.Close.Reason.EXPIRED);
    }

    void closeAll() { for (LayoutView v : List.copyOf(views.values())) close(v, LayoutEvent.Close.Reason.PLUGIN); }

    /** Uses newly read files. Open layouts stay open with the definition they were opened with. */
    void use(Library l) { library = l; reported.clear(); }

    int openCount() { return views.size(); }

    final Host host = new Host() {
        @Override public Layout.Template template(String id) { Layout.Template t = library.components.get(id); return t != null ? t : addedComponents.get(id); }
        @Override public Theme theme(String id) { Theme t = library.themes.get(id); return t != null || id.contains(":") ? t : library.themes.get("trellis:" + id); }
        @Override public Icons icons() { return icons; }

        @Override public String itemId(Object v) {
            for (Function<Object, String> r : resolvers) { String id = r.apply(v); if (id != null) return id; }
            if (v instanceof Material m) return m.getKey().asString();
            if (!(v instanceof ItemStack i)) return null;
            // custom items of any plugin name their model, and that is what the pack's icons are listed under
            if (i.hasItemMeta() && i.getItemMeta().hasItemModel()) {
                String model = i.getItemMeta().getItemModel().asString();
                if (icons.get(model) != null) return model;
            }
            return i.getType().getKey().asString();
        }

        @Override public int itemCount(Object v) { return v instanceof ItemStack i ? i.getAmount() : 1; }
        @Override public Object itemTooltip(Object v) { return v instanceof ItemStack i && !i.isEmpty() ? display.tooltip(i) : null; }
    };
}
