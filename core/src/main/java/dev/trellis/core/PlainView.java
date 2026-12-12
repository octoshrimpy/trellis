package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * The same frame for players without the resource pack: its texts as lines, and everything that can be
 * clicked as Minecraft's own buttons. Action numbers are those of the frame, so clicks mean the same.
 */
public record PlainView(List<String> lines, List<Button> buttons) {
    public record Button(String label, int action) {}

    private static final int MAX_BUTTONS = 60;

    public static PlainView of(Frame f) {
        PlainView v = new PlainView(new ArrayList<>(), new ArrayList<>());
        v.walk(f.root());
        // dropdown entries, slider places and the like are click areas without a box of their own
        java.util.Set<Integer> known = new java.util.HashSet<>();
        v.buttons.forEach(b -> known.add(b.action));
        for (int i = 0; i < f.prims().size() && v.buttons.size() < MAX_BUTTONS; i++) {
            if (!(f.prims().get(i) instanceof Prim.Hit h) || h.action() < 0 || !known.add(h.action())) continue;
            StringJoiner t = new StringJoiner(" ");
            for (Prim p : f.prims().subList(i, f.prims().size())) if (p instanceof Prim.Text x && h.overlaps(p)) add(t, x.span().text());
            if (t.length() == 0) for (Prim p : f.prims().subList(0, i)) if (p instanceof Prim.Text x && h.w() < f.width() && h.overlaps(p)) add(t, x.span().text());
            String label = h.tooltip() instanceof String s ? s : t.toString();
            if (!label.isBlank() && h.w() < f.width()) v.buttons.add(new Button(label, h.action()));
        }
        return v;
    }

    private static void add(StringJoiner t, String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().filter(c -> c < 0xE000 || c > 0xF8FF).forEach(b::appendCodePoint);
        if (!b.toString().isBlank()) t.add(b.toString().trim());
    }

    private static void text(Box b, StringJoiner into) {
        if (b.text != null) for (Font.Span s : b.text) add(into, s.text());
        for (Box c : b.children) text(c, into);
    }

    private void walk(Box b) {
        if (b.action >= 0) {
            StringJoiner t = new StringJoiner(" ");
            text(b, t);
            if (t.length() > 0 && buttons.size() < MAX_BUTTONS) buttons.add(new Button(t.toString(), b.action));
            return;
        }
        if (b.text != null) {
            StringJoiner t = new StringJoiner(" ");
            text(b, t);
            if (t.length() > 0) lines.add(t.toString());
        }
        for (Box c : b.children) walk(c);
    }
}
