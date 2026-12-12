package dev.trellis.core;

import java.util.List;
import java.util.Map;

/**
 * A component as authored, after shorthand is resolved. Property values may still contain {@code {{ }}}.
 *
 * @param path where it is in the file, such as {@code body[0].children[2]}
 */
public record Node(String type, Map<String, Object> props, List<Node> children, List<Node> otherwise, String path, int line) {
    /** Back to the form people write: the component's name first, then its other properties. */
    public SMap toMap() {
        SMap m = new SMap();
        Components.Comp c = Components.get(type);
        List<Object> kids = list(children);
        m.put(type, c.main().equals("children") ? kids : props.get(c.main()));
        props.forEach((k, v) -> { if (!k.equals(c.main())) m.put(k, v); });
        if (!c.main().equals("children") && !children.isEmpty()) m.put("children", kids);
        if (!otherwise.isEmpty()) m.put("else", list(otherwise));
        return m;
    }

    static List<Object> list(List<Node> l) { return new java.util.ArrayList<>(l.stream().map(Node::toMap).toList()); }
}
