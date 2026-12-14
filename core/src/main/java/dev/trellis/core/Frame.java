package dev.trellis.core;

import java.util.List;

/**
 * One drawn state of a layout: everything a client or the studio needs to show it.
 *
 * @param border color of the frame around it, -1 for none
 * @param block  see-through texture the frame is made of, or null for a plain line
 */
public record Frame(String title, int width, int height, List<Prim> prims, List<Footer> footer, int footerColumns, boolean escape, boolean pause,
                    int border, int background, Icons.Layer block, Box root, List<Control> controls, List<Problems.Problem> problems) {
    /**
     * A button Minecraft draws itself, below the layout. {@code action} -1: disabled. Texts may contain markup.
     *
     * @param leaves whether it only leaves the dialog (close, cancel, back); Escape can then do the same
     */
    public record Footer(String id, String label, String tooltip, int width, int action, boolean leaves) {}

    /** The bottom button that Escape presses: the last one that only leaves the dialog. Null when Escape is off. */
    public Footer exit() {
        if (escape) for (int i = footer.size() - 1; i >= 0; i--) if (footer.get(i).leaves() && footer.get(i).action() >= 0) return footer.get(i);
        return null;
    }

    /** A control that was drawn, with the value it showed. */
    public record Control(String id, String type, String key, Object value, boolean enabled, Box box) {}

    /** Something the surroundings have to do after a click. {@code name} is the layout, event or command it is about. */
    public record Effect(Kind kind, String control, String name, Object value) {
        public enum Kind { CHANGE, EMIT, SUBMIT, CANCEL, CLOSE, BACK, OPEN, COMMAND, CONSOLE, FUNCTION, REFRESH, EDIT }
    }

    /** A value that Minecraft's own input has to collect. {@code min}/{@code max}/{@code step} are for numbers. */
    public record Edit(String control, String key, String label, Object value, boolean number, boolean multiline, int maxLength, double min, double max, double step) {}

    public Encoder.Encoded encode() { return Encoder.encode(prims, width, height, border, background, block); }
}
