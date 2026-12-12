package dev.trellis.core;

/** What a session needs from its surroundings: the server, the exporter or the studio. */
public interface Host {
    /** A reusable component by {@code namespace:name}, or null. */
    default Layout.Template template(String id) { return null; }

    /** A theme by name; {@code vanilla} is always there. Null when unknown. */
    default Theme theme(String id) { return null; }

    Icons icons();

    /** The icon id of an application's own item object; null when {@code v} is not an item. */
    default String itemId(Object v) { return null; }

    /** Amount of an item object. */
    default int itemCount(Object v) { return 1; }

    /** The tooltip of an item object or id in whatever form the host shows it, or null for a plain name. */
    default Object itemTooltip(Object v) { return null; }
}
