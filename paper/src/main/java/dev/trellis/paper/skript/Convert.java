package dev.trellis.paper.skript;

import ch.njol.skript.aliases.ItemType;
import ch.njol.skript.classes.Changer;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.Variable;
import ch.njol.skript.registrations.Classes;
import ch.njol.skript.util.slot.Slot;
import dev.trellis.core.Values;
import dev.trellis.paper.LayoutDraft;
import dev.trellis.paper.LayoutView;
import dev.trellis.paper.Trellis;
import java.util.*;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;

/** Skript's values as values of a layout, and back. */
final class Convert {
    private Convert() {}

    /** Numbers, texts, booleans and items stay what they are; anything else becomes the text Skript shows for it. */
    static Object value(Object o) {
        return switch (o) {
            case null -> null;
            case Boolean b -> b;
            case Byte n -> n.longValue();
            case Short n -> n.longValue();
            case Integer n -> n.longValue();
            case Long n -> n;
            case Number n -> Values.normal(n.doubleValue());
            case String s -> s;
            case Material m -> m;
            case ItemStack i -> i.clone();
            case ItemType i -> i.getRandom();
            case Slot s -> { ItemStack i = s.getItem(); yield i == null ? null : i.clone(); }
            case Block b -> b.getType();
            case Map<?, ?> m -> tree(m);
            default -> Classes.toString(o);
        };
    }

    /**
     * An expression's value. A list variable keeps its structure: {@code {_items::1::name}} is the {@code name} of
     * the first element. Indices that are all numbers make a list, other indices make a map.
     */
    static Object value(Expression<?> e, Event event) {
        if (e instanceof Variable<?> v && v.isList()) return v.getRaw(event) instanceof Map<?, ?> m ? tree(m) : new ArrayList<>();
        Object[] all = e.getArray(event);
        if (e.isSingle()) return all.length == 0 ? null : value(all[0]);
        List<Object> l = new ArrayList<>();
        for (Object o : all) l.add(value(o));
        return l;
    }

    static Object tree(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        boolean numbers = true;
        for (var e : m.entrySet()) {
            if (e.getKey() == null) continue; // the variable's own value next to its list
            out.put(e.getKey().toString(), value(e.getValue()));
            numbers &= e.getKey().toString().matches("[0-9]+");
        }
        return numbers ? new ArrayList<>(out.values()) : out;
    }

    /** A layout's value for Skript: lists become several values. */
    static Object[] back(Object o) {
        if (o == null) return new Object[0];
        if (o instanceof Map<?, ?> m) return back(new ArrayList<>(m.values()));
        if (!(o instanceof List<?> l)) return new Object[] {o};
        List<Object> out = new ArrayList<>();
        for (Object x : l) out.addAll(Arrays.asList(back(x)));
        return out.toArray();
    }

    /** Follows a name with dots into maps and lists. */
    static Object path(Object in, String path) {
        for (String k : path.split("\\.")) {
            if (in instanceof Map<?, ?> m) in = m.get(k);
            else if (in instanceof List<?> l && k.matches("[0-9]{1,6}") && Integer.parseInt(k) < l.size()) in = l.get(Integer.parseInt(k));
            else return null;
        }
        return in;
    }

    static LayoutView view(Player p) { return p == null ? null : Trellis.get().view(p); }

    /** A layout given as itself or by its id. @throws IllegalArgumentException when there is none */
    static LayoutDraft draft(Object o) {
        return o instanceof LayoutDraft d ? d : o instanceof String s ? Trellis.get().layout(s) : null;
    }

    static boolean settable(Expression<?> e) { return e.acceptChange(Changer.ChangeMode.SET) != null; }
}
