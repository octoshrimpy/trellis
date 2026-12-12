package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Builds layouts in code. It makes the same maps a file would, so both go through the same checks:
 * <pre>{@code
 * Layout l = Element.layout("Shop").with("width", 300)
 *     .add(Element.of("text", "Hello"), Element.of("button", "Buy").with("emit", "buy"))
 *     .actions(Element.of("button", "Close"))
 *     .build();
 * }</pre>
 */
public final class Element {
    private final SMap map = new SMap();
    private final String type;

    private Element(String type) { this.type = type; }

    /** A component; {@code main} is what stands after its name in a file, or null. */
    public static Element of(String type, Object main) {
        Components.Comp c = Components.get(type);
        if (c == null) throw new IllegalArgumentException(Layout.unknown("component", type, Components.all().stream().map(Components.Comp::name).toList()));
        Element e = new Element(type);
        e.map.put(type, c.main().equals("children") ? new ArrayList<>() : main);
        return e;
    }

    public static Element of(String type) { return of(type, null); }

    public static Element layout(String title) {
        Element e = new Element(null);
        e.map.put("title", title);
        return e;
    }

    public Element with(String property, Object value) { map.put(property, value); return this; }

    public Element add(Element... children) {
        String key = type == null ? "body" : Components.get(type).main().equals("children") ? type : "children";
        return into(key, children);
    }

    /** Adds buttons at the bottom of a layout. */
    public Element actions(Element... buttons) { return into("actions", buttons); }

    private Element into(String key, Element... more) {
        List<Object> l = new ArrayList<>(Values.list(map.get(key)));
        for (Element e : more) l.add(e.map);
        map.put(key, l);
        return this;
    }

    public Map<String, Object> toMap() { return map; }

    /** The finished layout. @throws IllegalArgumentException naming every mistake */
    public Layout build() {
        Problems p = new Problems("");
        Layout l = Layout.read(map, p);
        if (p.hasErrors()) throw new IllegalArgumentException(String.join("\n", p.list().stream().map(Object::toString).toList()));
        return l;
    }
}
