package dev.trellis.paper;

import dev.trellis.core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** /layout show|hologram|reload|validate|list|inspect|export */
final class LayoutCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("show", "hologram", "list", "inspect", "validate", "export", "reload");
    private final TrellisPlugin plugin;

    LayoutCommand(TrellisPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender to, Command c, String label, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (!SUBS.contains(sub)) { say(to, "/" + label + " show <player> <layout>, hologram <player> [layout] [scale], list, inspect <layout>, validate [layout], export <layout>, reload"); return true; }
        if (!to.hasPermission("trellis.command." + sub)) { bad(to, "You may not use /" + label + " " + sub + "."); return true; }
        Trellis t = plugin.trellis();
        try {
            switch (sub) {
                case "show" -> {
                    if (a.length != 3) { bad(to, "/" + label + " show <player> <layout>"); return true; }
                    List<Player> players = new ArrayList<>();
                    if (Bukkit.getPlayerExact(a[1]) != null) players.add(Bukkit.getPlayerExact(a[1]));
                    else for (var e : Bukkit.selectEntities(to, a[1])) if (e instanceof Player p) players.add(p); // @a, @p …
                    if (players.isEmpty()) bad(to, "There is no player '" + a[1] + "'.");
                    LayoutDraft d = t.layout(a[2]);
                    for (Player p : players) if (d.open(p) == null) bad(to, p.getName() + " doesn't have the permission this layout asks for.");
                }
                case "hologram" -> {
                    if (a.length < 2 || a.length > 4) { bad(to, "/" + label + " hologram <player> [layout] [scale]; without a layout it goes away"); return true; }
                    Player p = Bukkit.getPlayerExact(a[1]);
                    if (p == null) { bad(to, "There is no player '" + a[1] + "'."); return true; }
                    if (a.length == 2) {
                        LayoutView v = t.view(p);
                        if (v != null && v.display instanceof Holograms.Panel) v.close();
                        return true;
                    }
                    double scale = a.length == 4 ? Double.parseDouble(a[3]) : 0.23;
                    if (!(scale >= 0.05 && scale <= 4)) { bad(to, "The scale must be from 0.05 to 4."); return true; }
                    LayoutDraft d = t.layout(a[2]);
                    if (t.open(p, d, false, plugin.holograms.new Panel(t.display, (float) scale)) == null) bad(to, p.getName() + " doesn't have the permission this layout asks for.");
                    else say(to, "Placed " + d.id() + " in front of " + p.getName() + ".");
                }
                case "list" -> {
                    say(to, t.layouts().size() + " layouts:");
                    for (String id : t.layouts()) {
                        Library.Entry e = t.library.layouts.get(id);
                        to.sendMessage(Component.text("  " + id, e != null && e.broken() ? NamedTextColor.RED : NamedTextColor.WHITE)
                            .append(Component.text("  " + (e == null ? "from a plugin" : e.origin()), NamedTextColor.DARK_GRAY)));
                    }
                }
                case "reload" -> {
                    Library l = plugin.reload();
                    long broken = l.layouts.values().stream().filter(Library.Entry::broken).count();
                    say(to, "Read " + l.layouts.size() + " layouts, " + l.components.size() + " components and " + l.themes.size() + " themes.");
                    if (broken > 0 || !l.problems.isEmpty()) bad(to, "There are mistakes; see /" + label + " validate.");
                }
                case "validate" -> {
                    List<String> ids = a.length > 1 ? List.of(a[1]) : List.copyOf(t.library.layouts.keySet());
                    int n = 0;
                    for (String id : ids) {
                        Library.Entry e = t.library.layouts.get(id);
                        if (e == null) { t.layout(id); say(to, id + " comes from a plugin."); continue; }
                        List<Problems.Problem> all = new ArrayList<>(e.problems());
                        if (!e.broken()) all.addAll(new Session(e.layout(), t.host, id).render().problems()); // with its example data
                        for (Problems.Problem p : all) { n++; to.sendMessage(Component.text(e.origin() + ": " + p, p.error() ? NamedTextColor.RED : NamedTextColor.YELLOW)); }
                    }
                    if (a.length == 1) for (String p : t.library.problems) { n++; bad(to, p); }
                    if (n == 0) say(to, a.length > 1 ? a[1] + " has no mistakes." : "No mistakes found.");
                }
                case "inspect" -> {
                    LayoutDraft d = t.layout(need(a, label));
                    Session s = new Session(d.layout(), t.host, d.id());
                    Frame f = s.render();
                    VanillaExport.Result r = VanillaExport.export(d.layout(), t.host, d.id());
                    Library.Entry e = t.library.layouts.get(d.id());
                    say(to, d.id() + " (" + (e == null ? "from a plugin" : e.origin()) + ")");
                    to.sendMessage("  Title: " + Markup.plain(f.title()));
                    to.sendMessage("  Size: " + f.width() + " x " + f.height() + " of at most " + Encoder.MAX_HEIGHT + " px high");
                    to.sendMessage("  Values: " + s.all() + (s.drafts() ? ", kept back until submitted" : ""));
                    to.sendMessage("  Controls: " + String.join(", ", f.controls().stream().map(x -> x.type() + " " + x.id()).toList()));
                    to.sendMessage("  Example data: " + s.data.keySet());
                    to.sendMessage("  Without the plugin: " + switch (r.level()) { case STATIC -> "works"; case NATIVE -> "works, with Minecraft's own click actions"; case RUNTIME -> "doesn't work, because"; });
                    r.reasons().forEach(x -> to.sendMessage("    " + x));
                }
                case "export" -> {
                    LayoutDraft d = t.layout(need(a, label));
                    VanillaExport.Result r = VanillaExport.export(d.layout(), t.host, d.id());
                    if (r.dialog() == null) { bad(to, d.id() + " needs the plugin, because"); r.reasons().forEach(x -> bad(to, "  " + x)); return true; }
                    Path dir = plugin.getDataPath().resolve("exports");
                    Files.createDirectories(dir);
                    Path zip = dir.resolve(d.id().replaceAll("[:/]", "_") + "-datapack.zip");
                    Files.write(zip, Zip.write(VanillaExport.datapack(Map.of(d.id(), r.dialog()))));
                    say(to, "Wrote " + zip + ". Players also need the resource pack " + plugin.packs.file() + ".");
                    r.notes().forEach(x -> to.sendMessage("  " + x));
                }
            }
        } catch (NumberFormatException e) {
            bad(to, "The scale must be a number.");
        } catch (IllegalArgumentException e) {
            bad(to, Character.toUpperCase(e.getMessage().charAt(0)) + e.getMessage().substring(1) + ".");
        } catch (IOException e) {
            bad(to, "The file can't be written: " + e.getMessage());
        }
        return true;
    }

    private static String need(String[] a, String label) {
        if (a.length != 2) throw new IllegalArgumentException("/" + label + " " + a[0] + " <layout>");
        return a[1];
    }

    private static void say(CommandSender to, String s) { to.sendMessage(Component.text(s, NamedTextColor.GRAY)); }
    private static void bad(CommandSender to, String s) { to.sendMessage(Component.text(s, NamedTextColor.RED)); }

    @Override
    public List<String> onTabComplete(CommandSender from, Command c, String label, String[] a) {
        Stream<String> all = Stream.of();
        if (a.length == 1) all = SUBS.stream().filter(s -> from.hasPermission("trellis.command." + s));
        else if ((a[0].equals("show") || a[0].equals("hologram")) && a.length == 2) all = Stream.concat(Stream.of("@s", "@a"), Bukkit.getOnlinePlayers().stream().map(Player::getName));
        else if (a[0].equals("show") || a[0].equals("hologram") ? a.length == 3 : a.length == 2 && List.of("inspect", "validate", "export").contains(a[0])) all = plugin.trellis().layouts().stream();
        String typed = a[a.length - 1].toLowerCase(Locale.ROOT);
        return all.filter(s -> s.toLowerCase(Locale.ROOT).startsWith(typed) || s.contains(":") && s.substring(s.indexOf(':') + 1).startsWith(typed)).toList();
    }
}
