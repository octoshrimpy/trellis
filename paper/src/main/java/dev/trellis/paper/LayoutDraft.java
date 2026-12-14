package dev.trellis.paper;

import dev.trellis.core.Layout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** A layout with its data, ready to be opened. It can be opened for several players; each gets their own state. */
public final class LayoutDraft {
    record Handler<E extends LayoutEvent>(Class<E> type, Consumer<E> run) {
        void call(LayoutEvent e) { if (type.isInstance(e)) run.accept(type.cast(e)); }
    }

    final Trellis trellis;
    final String id;
    final Layout layout;
    final Map<String, Object> data = new LinkedHashMap<>(), values = new LinkedHashMap<>();
    final List<Handler<?>> handlers = new ArrayList<>();
    /** For {@link #openInWorld}: where the middle goes, and whether it closes when looked away from. */
    Location worldAt;
    boolean closeWhenLookedAway;

    LayoutDraft(Trellis trellis, String id, Layout layout) { this.trellis = trellis; this.id = id; this.layout = layout; }

    public String id() { return id; }
    public Layout layout() { return layout; }

    /**
     * Gives data that expressions can use. Values are strings, numbers, booleans, lists, maps and item stacks.
     * A name with dots, such as {@code merchant.name}, sets a value inside a map.
     */
    public LayoutDraft data(String name, Object value) { put(data, name, value); return this; }

    /** Sets the starting value of a control. */
    public LayoutDraft value(String name, Object value) { values.put(name, value); return this; }

    /** Runs {@code handler} for events of this layout only. Events are also sent to ordinary Bukkit listeners. */
    public <E extends LayoutEvent> LayoutDraft on(Class<E> type, Consumer<E> handler) { handlers.add(new Handler<>(type, handler)); return this; }

    /**
     * Opens the layout for a player, replacing whatever layout they have open.
     *
     * @return the open layout, or null when the player lacks the layout's permission
     */
    public LayoutView open(Player player) { return trellis.open(player, this, false); }

    /**
     * For {@link #openInWorld}: the middle of the layout goes here instead of three blocks in front of the player. It
     * turns to the player to start with. The height is the layout's own, except that it never reaches into the ground.
     */
    public LayoutDraft inWorldAt(Location middle) { worldAt = middle.clone(); return this; }

    /**
     * For {@link #openInWorld}: the layout closes once the player has looked at it and then looks away for half a
     * second, or when they haven't looked at it for three seconds. It stays while Minecraft's own input is open.
     */
    public LayoutDraft closeWhenLookedAway() { closeWhenLookedAway = true; return this; }

    /** Like {@link #open}, but in the world in front of the player instead of as a dialog. */
    public LayoutView openInWorld(Player player) { return openInWorld(player, Holograms.SCALE); }

    /** @param scale size of the layout, from 0.05 to 4; 0.23 is the usual size */
    public LayoutView openInWorld(Player player, double scale) {
        if (!(scale >= 0.05 && scale <= 4)) throw new IllegalArgumentException("the scale must be from 0.05 to 4, not " + scale);
        return trellis.open(player, this, false, trellis.holograms.new Panel(trellis.display, (float) scale, worldAt, closeWhenLookedAway));
    }

    @SuppressWarnings("unchecked")
    static void put(Map<String, Object> into, String name, Object value) {
        int dot = name.indexOf('.');
        if (dot < 0) { into.put(name, value); return; }
        Object inner = into.get(name.substring(0, dot));
        // copied, because it may be the layout's own example data
        Map<String, Object> m = inner instanceof Map<?, ?> x ? new LinkedHashMap<>((Map<String, Object>) x) : new LinkedHashMap<>();
        put(m, name.substring(dot + 1), value);
        into.put(name.substring(0, dot), m);
    }
}
