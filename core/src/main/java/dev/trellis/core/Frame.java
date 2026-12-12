package dev.trellis.core;

import java.util.List;

/** One drawn state of a layout: everything a client or the studio needs to show it. */
public record Frame(String title, int width, int height, List<Prim> prims, List<Footer> footer, int footerColumns, boolean escape, boolean pause,
                    Box root, List<Control> controls, List<Problems.Problem> problems) {
    /** A button Minecraft draws itself, below the layout. {@code action} -1: disabled. Texts may contain markup. */
    public record Footer(String id, String label, String tooltip, int width, int action) {}

    /** A control that was drawn, with the value it showed. */
    public record Control(String id, String type, String key, Object value, boolean enabled, Box box) {}

    /** Something the surroundings have to do after a click. {@code name} is the layout, event or command it is about. */
    public record Effect(Kind kind, String control, String name, Object value) {
        public enum Kind { CHANGE, EMIT, SUBMIT, CANCEL, CLOSE, BACK, OPEN, COMMAND, CONSOLE, FUNCTION, REFRESH, EDIT }
    }

    /** A value that Minecraft's own input has to collect. {@code min}/{@code max}/{@code step} are for numbers. */
    public record Edit(String control, String key, String label, Object value, boolean number, boolean multiline, int maxLength, double min, double max, double step) {}

    public Encoder.Encoded encode() { return Encoder.encode(prims, width, height); }
}
