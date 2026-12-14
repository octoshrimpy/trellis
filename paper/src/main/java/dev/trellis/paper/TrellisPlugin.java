package dev.trellis.paper;

import dev.trellis.core.Frame;
import dev.trellis.core.IconFinder;
import dev.trellis.core.Icons;
import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** The plugin: connects Paper's events, files and commands to {@link Trellis}. */
public class TrellisPlugin extends JavaPlugin implements Listener {
    /** For {@link LayoutCommand}, which is there before the plugin is. */
    static TrellisPlugin instance;
    private Trellis trellis;
    Packs packs;

    Trellis trellis() { return trellis; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        if (!Files.exists(getDataPath().resolve("layouts"))) saveResource("layouts/hello.yml", false);
        Settings settings = new Settings(getConfig());
        boolean ce = Bukkit.getPluginManager().isPluginEnabled("CraftEngine");
        packs = new Packs(getDataPath(), settings, ce, getLogger());
        trellis = new Trellis(getLogger(), settings, display(settings), new Icons());
        trellis.hasPack = packs::has;
        Trellis.set(trellis);
        if (ce) try {
            CraftEngineHook hook = new CraftEngineHook(this);
            trellis.registerIcons(hook::icon);
        } catch (ReflectiveOperationException | RuntimeException e) {
            getLogger().log(Level.WARNING, "This version of CraftEngine doesn't have the API this plugin uses. Set pack.delivery to 'builtin', 'url' or 'manual' in config.yml", e);
        }
        reload();
        try { packs.start(); }
        catch (IOException e) { getLogger().severe("The resource pack can't be offered on port " + settings.port + " (" + e.getMessage() + "). Set another pack.port in config.yml"); }

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> trellis.expire(System.currentTimeMillis()), 1200, 1200);
        Bukkit.getScheduler().runTaskTimer(this, trellis.holograms::tick, 1, 1);
        for (Player p : Bukkit.getOnlinePlayers()) packs.send(p); // after /reload
        if (Bukkit.getPluginManager().isPluginEnabled("Skript")) dev.trellis.paper.skript.Syntax.register(this);
    }

    /** Where layouts are shown; tests put something else here. */
    Display display(Settings settings) { return new PaperDisplay(settings.noPack); }

    /** The active datapacks; tests put something else here. */
    List<DataFiles.Pack> datapacks() { return DataFiles.datapacks(getServer()); }

    @Override
    public void onDisable() {
        if (trellis != null) { trellis.closeAll(); trellis.holograms.clear(); }
        if (packs != null) packs.stop();
        Trellis.set(null);
    }

    /** Reads every file again and rebuilds the pack when pictures changed. */
    Library reload() {
        List<DataFiles.Pack> found = new ArrayList<>(datapacks());
        found.add(DataFiles.own(getDataPath()));
        Library l = Library.read(found);
        trellis.use(l);
        packs.named = l.words;
        rebuild();
        long broken = l.layouts.values().stream().filter(Library.Entry::broken).count();
        getLogger().info("Read " + l.layouts.size() + " layouts, " + l.components.size() + " components and " + l.themes.size() + " themes" + (broken > 0 ? "; " + broken + " layouts have mistakes" : ""));
        l.problems.forEach(getLogger()::warning);
        l.layouts.values().forEach(e -> e.problems().forEach(p -> getLogger().warning(e.origin() + ": " + p)));
        return l;
    }

    private void rebuild() {
        Map<String, IconFinder.Image> pixels = new HashMap<>();
        Icons icons = packs.icons(pixels);
        String before = packs.hash();
        boolean written = false;
        try { written = packs.build(icons, pixels); }
        catch (IOException e) { getLogger().log(Level.SEVERE, "The resource pack can't be written", e); }
        trellis.icons = packs.drawable(icons);
        if (!written) return;
        if (packs.delivery().equals("craftengine")) getLogger().info("The dialog fonts changed. Run /ce reload pack so that players get them");
        else if (packs.delivery().equals("builtin")) { if (!before.isEmpty()) for (Player p : Bukkit.getOnlinePlayers()) packs.send(p); }
        else getLogger().info("The resource pack changed: " + packs.file() + ". Players need the new file");
    }

    /** CraftEngine made a pack with other icons than our fonts know. */
    void newCraftEngineIcons() { rebuild(); }

    @EventHandler public void click(PlayerCustomClickEvent e) {
        if (!e.getIdentifier().namespace().equals("trellis") || !(e.getCommonConnection() instanceof PlayerGameConnection c)) return;
        DialogResponseView answer = e.getDialogResponseView();
        Runnable run = () -> trellis.click(c.getPlayer(), e.getIdentifier(), edit -> answer(answer, edit));
        if (Bukkit.isPrimaryThread()) run.run(); else Bukkit.getScheduler().runTask(this, run);
    }

    private static Object answer(DialogResponseView v, Frame.Edit e) {
        return v == null ? null : e.number() ? v.getFloat("value") == null ? null : (Object) v.getFloat("value").doubleValue() : v.getText("value");
    }

    @EventHandler public void join(PlayerJoinEvent e) { packs.send(e.getPlayer()); }

    @EventHandler public void quit(PlayerQuitEvent e) { trellis.holograms.remove(e.getPlayer().getUniqueId()); trellis.quit(e.getPlayer()); packs.forget(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR) public void pack(PlayerResourcePackStatusEvent e) {
        LayoutView v = packs.status(e) ? trellis.view(e.getPlayer()) : null;
        if (v != null) v.refresh(); // it was drawn without the fonts
    }

    @EventHandler public void reloaded(ServerResourcesReloadedEvent e) { reload(); }
}
