package dev.trellis.paper;

import dev.trellis.core.Frame;
import org.bukkit.entity.Player;

/** Puts a drawn layout on a player's screen. The only part that depends on how Minecraft's dialogs work. */
interface Display {
    /** @param keys makes the click key for an action, which is a number, {@code "edit"} or {@code "cancel"} */
    void show(Player player, Frame frame, java.util.function.Function<Object, String> keys, boolean plain);

    /** Asks for one value with Minecraft's own input; the answer comes back under the name {@code value}. */
    void edit(Player player, Frame.Edit edit, String title, java.util.function.Function<Object, String> keys);

    void close(Player player);

    /** An item's real tooltip, in the form that {@link #show} understands. */
    Object tooltip(org.bukkit.inventory.ItemStack item);
}
