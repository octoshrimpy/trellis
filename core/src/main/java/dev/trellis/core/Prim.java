package dev.trellis.core;

/** What a finished layout is made of, in paint order: later ones are on top. Positions are GUI pixels. */
public sealed interface Prim {
    int x();
    int y();
    int w();
    int h();

    /** A filled rectangle. It hides text and icons painted before it. */
    record Rect(int x, int y, int w, int h, int color) implements Prim {}

    /** One line of text in one style; y is the top of the {@link Font#LINE} high text line. */
    record Text(int x, int y, Font.Span span, boolean shadow) implements Prim {
        public int w() { return Font.width(span.text(), span.bold()); }
        public int h() { return Font.LINE; }
    }

    /** A picture from the icon fonts. */
    record Icon(int x, int y, Icons.Icon icon) implements Prim {
        public int w() { return icon.width(); }
        public int h() { return icon.height(); }
    }

    /** An invisible area that can be clicked and can show a tooltip. {@code action} -1 = tooltip only. */
    record Hit(int x, int y, int w, int h, int action, Object tooltip) implements Prim {}

    default Prim moved(int dx, int dy) {
        return switch (this) {
            case Rect r -> new Rect(r.x + dx, r.y + dy, r.w, r.h, r.color);
            case Text t -> new Text(t.x + dx, t.y + dy, t.span, t.shadow);
            case Icon i -> new Icon(i.x + dx, i.y + dy, i.icon);
            case Hit h -> new Hit(h.x + dx, h.y + dy, h.w, h.h, h.action, h.tooltip);
        };
    }

    default boolean contains(Prim o) {
        return x() <= o.x() && y() <= o.y() && o.x() + o.w() <= x() + w() && o.y() + o.h() <= y() + h();
    }

    default boolean overlaps(Prim o) {
        return x() < o.x() + o.w() && o.x() < x() + w() && y() < o.y() + o.h() && o.y() < y() + h();
    }
}
