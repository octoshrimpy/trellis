package dev.trellis.paper;

import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Something that happened in a player's open layout. All of them run on the server thread. The player, the
 * layout and the control are checked before an event is sent, but what the player <i>may do</i> is not:
 * a handler has to look up prices, balances and permissions itself.
 */
public abstract class LayoutEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final LayoutView view;

    LayoutEvent(LayoutView view) { this.view = view; }

    public LayoutView getView() { return view; }
    public Player getPlayer() { return view.player(); }
    /** Id of the layout, such as {@code shop:main}. */
    public String getLayoutId() { return view.id(); }
    /** Id of the control, or "" when the event isn't about one. */
    public String getControlId() { return ""; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }

    /** Before a layout is drawn for the first time: the place to give it data. */
    public static final class Open extends LayoutEvent { Open(LayoutView v) { super(v); } }

    /** After a layout was closed, for whatever reason. */
    public static final class Close extends LayoutEvent {
        public enum Reason { PLAYER, REPLACED, QUIT, EXPIRED, PLUGIN }
        private final Reason reason;
        Close(LayoutView v, Reason r) { super(v); reason = r; }
        public Reason getReason() { return reason; }
    }

    private abstract static class OfControl extends LayoutEvent {
        private final String control;
        OfControl(LayoutView v, String control) { super(v); this.control = control == null ? "" : control; }
        @Override public String getControlId() { return control; }
    }

    /** A button or card was clicked. Cancelling skips its actions. */
    public static final class Click extends OfControl implements Cancellable {
        private boolean cancelled;
        Click(LayoutView v, String control) { super(v, control); }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public void setCancelled(boolean c) { cancelled = c; }
    }

    /** A value was changed by the player. With drafts, nothing is committed before {@link Submit}. */
    public static final class Change extends OfControl {
        private final String key;
        private final Object value;
        Change(LayoutView v, String control, String key, Object value) { super(v, control); this.key = key; this.value = value; }
        /** Name of the value, which is the control's {@code bind}. */
        public String getKey() { return key; }
        /** A String, Long, Double or Boolean. */
        public Object getValue() { return value; }
    }

    /** An {@code emit} action. */
    public static final class Action extends OfControl {
        private final String name;
        private final Map<String, Object> args;
        Action(LayoutView v, String control, String name, Map<String, Object> args) { super(v, control); this.name = name; this.args = args; }
        public String getName() { return name; }
        public Map<String, Object> getArgs() { return args; }
    }

    /** The player saved their changes. */
    public static final class Submit extends OfControl {
        private final String name;
        private final Map<String, Object> values;
        Submit(LayoutView v, String control, String name, Map<String, Object> values) { super(v, control); this.name = name; this.values = values; }
        /** What {@code submit:} says, or "". */
        public String getName() { return name; }
        public Map<String, Object> getValues() { return values; }
    }

    /** The player dropped their changes; a {@link Close} follows. */
    public static final class Cancel extends OfControl { Cancel(LayoutView v, String control) { super(v, control); } }
}
