package dev.trellis.paper;

import dev.trellis.core.*;
import java.util.*;
import org.bukkit.entity.Player;

/** A layout one player has open. Ends when it is closed; use it on the server thread only. */
public final class LayoutView {
    /** One layout on the way the player took here. */
    static final class Page {
        final LayoutDraft draft;
        final Session session;
        Page(LayoutDraft d, Session s) { draft = d; session = s; }
    }

    static final int MAX_HISTORY = 20;
    final Trellis trellis;
    final Display display;
    final Player player;
    /** Part of every click's key, so that clicks of other or older dialogs never match. */
    final String token;
    final Deque<Page> history = new ArrayDeque<>();
    Page page;
    boolean open = true, busy, redraw;
    /** Whether the current drawing was clicked already. */
    boolean used;
    long lastUse = System.currentTimeMillis();

    LayoutView(Trellis trellis, Display display, Player player, String token, Page page) { this.trellis = trellis; this.display = display; this.player = player; this.token = token; this.page = page; }

    private long second;
    private int clicks;

    /** Counts a click; false when there were too many in this second. */
    boolean allow(long now, int perSecond) {
        lastUse = now;
        if (now / 1000 != second) { second = now / 1000; clicks = 0; }
        return ++clicks <= perSecond;
    }

    public Player player() { return player; }
    public String id() { return page.draft.id; }
    public Layout layout() { return page.draft.layout; }
    public boolean isOpen() { return open; }
    /** Whether it stands in the world; see {@link LayoutDraft#openInWorld(Player)}. */
    public boolean isInWorld() { return display instanceof Holograms.Panel; }

    /** The value of a control, by its {@code bind} or id; unsaved changes included. Null when there is none. */
    public Object value(String name) { return page.session.get(name); }

    /** Every value, unsaved changes included. */
    public Map<String, Object> values() { return page.session.all(); }

    /** Sets a value. The player sees it after {@link #refresh()}, which happens by itself after an event. */
    public LayoutView value(String name, Object value) { page.session.set(name, value); return this; }

    /** A piece of data, or null: what was given to the layout, else what a provider or the layout's example said when it was drawn last. */
    public Object data(String name) { return page.session.data.get(name); }

    /** Gives new data; see {@link LayoutDraft#data}. */
    public LayoutView data(String name, Object value) { LayoutDraft.put(page.session.data, name, value); page.draft.data.put(root(name), page.session.data.get(root(name))); return this; }

    private static String root(String name) { int d = name.indexOf('.'); return d < 0 ? name : name.substring(0, d); }

    /** Draws the layout again. Inside an event it is drawn once, after all handlers
     * ran; while the player types into Minecraft's own input, once they are done. */
    public void refresh() { if (!open || page.session.editing() != null) return; if (busy) redraw = true; else trellis.draw(this); }

    public void close() { trellis.close(this, LayoutEvent.Close.Reason.PLUGIN); }

    /** Opens another layout on top; {@link #back()} returns here with all values kept. */
    public LayoutView open(LayoutDraft next) { return trellis.open(player, next, true); }

    /** Returns to the layout before this one, or closes. */
    public void back() { trellis.back(this); }
}
