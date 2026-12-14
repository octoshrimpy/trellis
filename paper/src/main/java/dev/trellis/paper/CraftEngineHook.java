package dev.trellis.paper;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

/**
 * Puts our fonts into CraftEngine's resource pack and finds the icons of its items. Uses only CraftEngine's
 * public events and {@code CraftEngineItems}, by name, so that this plugin works without it and isn't
 * compiled against it.
 */
final class CraftEngineHook implements Listener {
    private final TrellisPlugin plugin;
    private final Method byId;
    private Method build;

    @SuppressWarnings("unchecked")
    CraftEngineHook(TrellisPlugin plugin) throws ReflectiveOperationException {
        this.plugin = plugin;
        ClassLoader loader = Bukkit.getPluginManager().getPlugin("CraftEngine").getClass().getClassLoader();
        String api = "net.momirealms.craftengine.bukkit.api.";
        byId = loader.loadClass(api + "CraftEngineItems").getMethod("byId", String.class);

        Class<? extends Event> collect = (Class<? extends Event>) loader.loadClass(api + "event.AsyncResourcePackCacheEvent");
        Method add = collect.getMethod("registerExternalResourcePack", Path.class);
        Bukkit.getPluginManager().registerEvent(collect, this, EventPriority.NORMAL, (l, e) -> {
            if (!collect.isInstance(e)) return;
            try { add.invoke(e, plugin.packs.take()); }
            catch (ReflectiveOperationException | java.io.IOException x) { plugin.getLogger().log(Level.WARNING, "CraftEngine didn't take the dialog fonts", x); }
        }, plugin);

        Class<? extends Event> made = (Class<? extends Event>) loader.loadClass(api + "event.AsyncResourcePackGenerateEvent");
        Method folder = made.getMethod("resourcePackFolder");
        Bukkit.getPluginManager().registerEvent(made, this, EventPriority.MONITOR, (l, e) -> {
            if (!made.isInstance(e)) return;
            try {
                if (plugin.packs.craftEngine((Path) folder.invoke(e), Bukkit.getOnlinePlayers().stream().map(p -> p.getUniqueId()).toList())) Bukkit.getScheduler().runTask(plugin, plugin::newCraftEngineIcons);
            } catch (Exception x) { plugin.getLogger().log(Level.WARNING, "The icons of CraftEngine's pack can't be read", x); }
        }, plugin);
    }

    /** The model id of a CraftEngine item, which is what its icon is listed under; null for other ids. */
    String icon(Object v) {
        if (!(v instanceof String id) || id.indexOf(':') < 0 || id.startsWith("minecraft:") || id.startsWith("sprite:")) return null;
        if (plugin.trellis().icons.get(id) != null) return id;
        try {
            Object item = byId.invoke(null, id);
            if (item == null) return null;
            if (build == null) build = item.getClass().getMethod("buildBukkitItem");
            return build.invoke(item) instanceof ItemStack i ? plugin.trellis().host.itemId(i) : null;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }
}
