package dev.trellis.paper;

import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.trellis.core.*;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /layout}. Added before the datapacks are read, so that their functions can use it. Permissions are checked by
 * the tree: the game does that when someone types a command, but not when a function runs one.
 */
public final class LayoutCommand implements PluginBootstrap {
    /** Tests put something else here. */
    static java.util.function.Supplier<com.mojang.brigadier.arguments.ArgumentType<NamespacedKey>> key = ArgumentTypes::namespacedKey;

    private interface Action { int run(CommandContext<CommandSourceStack> c, Trellis t) throws CommandSyntaxException, IOException; }

    @Override
    public void bootstrap(BootstrapContext context) {
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
            e -> e.registrar().register(tree(), "Shows, checks and reloads layouts.", List.of("trellis")));
    }

    static LiteralCommandNode<CommandSourceStack> tree() {
        return literal("layout")
            .then(sub("show").then(players().then(layout().executes(run((c, t) -> show(c, t, Map.of())))
                .then(argument("data", StringArgumentType.greedyString()).executes(run((c, t) -> show(c, t, data(c))))))))
            .then(sub("hologram").then(players().executes(run((c, t) -> each(c, t, v -> { if (v.isInWorld()) v.close(); })))
                .then(layout().executes(run((c, t) -> hologram(c, t, Holograms.SCALE, Map.of())))
                    .then(argument("scale", DoubleArgumentType.doubleArg(0.05, 4)).executes(run((c, t) -> hologram(c, t, scale(c), Map.of())))
                        .then(argument("data", StringArgumentType.greedyString()).executes(run((c, t) -> hologram(c, t, scale(c), data(c)))))))))
            .then(sub("close").then(players().executes(run((c, t) -> each(c, t, LayoutView::close)))))
            .then(sub("refresh").then(players().executes(run((c, t) -> each(c, t, LayoutView::refresh)))))
            .then(sub("list").executes(run(LayoutCommand::list)))
            .then(sub("inspect").then(layout().executes(run(LayoutCommand::inspect))))
            .then(sub("validate").executes(run((c, t) -> validate(c, t, null))).then(layout().executes(run((c, t) -> validate(c, t, id(c))))))
            .then(sub("export").then(layout().executes(run(LayoutCommand::export))))
            .then(sub("reload").executes(run(LayoutCommand::reload)))
            .build();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> sub(String name) {
        return literal(name).requires(s -> s.getSender().hasPermission("trellis.command." + name));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> players() { return argument("players", ArgumentTypes.players()); }

    private static ArgumentBuilder<CommandSourceStack, ?> layout() {
        return argument("layout", key.get()).suggests((c, b) -> {
            String typed = b.getRemainingLowerCase();
            for (String id : Trellis.get().layouts()) if (id.startsWith(typed) || id.substring(id.indexOf(':') + 1).startsWith(typed)) b.suggest(id);
            return b.buildFuture();
        });
    }

    private static com.mojang.brigadier.Command<CommandSourceStack> run(Action a) {
        return c -> {
            CommandSender to = c.getSource().getSender();
            try { return a.run(c, Trellis.get()); }
            catch (IllegalArgumentException | IllegalStateException e) { bad(to, Character.toUpperCase(e.getMessage().charAt(0)) + e.getMessage().substring(1) + "."); }
            catch (IOException e) { bad(to, "The file can't be written: " + e.getMessage()); }
            return 0;
        };
    }

    private static List<Player> chosen(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getArgument("players", PlayerSelectorArgumentResolver.class).resolve(c.getSource());
    }

    private static String id(CommandContext<CommandSourceStack> c) { return c.getArgument("layout", NamespacedKey.class).asString(); }

    private static double scale(CommandContext<CommandSourceStack> c) { return DoubleArgumentType.getDouble(c, "scale"); }

    private static Map<String, Object> data(CommandContext<CommandSourceStack> c) {
        if (Snbt.parse(StringArgumentType.getString(c, "data")) instanceof Map<?, ?> m) return Values.map(m);
        throw new IllegalArgumentException("the data has to be names and values, such as {balance: 12}");
    }

    private static int show(CommandContext<CommandSourceStack> c, Trellis t, Map<String, Object> data) throws CommandSyntaxException {
        LayoutDraft d = t.layout(id(c));
        data.forEach(d::data);
        return open(c, d::open);
    }

    private static int hologram(CommandContext<CommandSourceStack> c, Trellis t, double scale, Map<String, Object> data) throws CommandSyntaxException {
        LayoutDraft d = t.layout(id(c));
        data.forEach(d::data);
        return open(c, p -> d.openInWorld(p, scale));
    }

    private static int open(CommandContext<CommandSourceStack> c, java.util.function.Function<Player, LayoutView> how) throws CommandSyntaxException {
        int n = 0;
        for (Player p : chosen(c)) if (how.apply(p) != null) n++; else bad(c.getSource().getSender(), p.getName() + " doesn't have the permission this layout asks for.");
        return n;
    }

    private static int each(CommandContext<CommandSourceStack> c, Trellis t, java.util.function.Consumer<LayoutView> what) throws CommandSyntaxException {
        int n = 0;
        for (Player p : chosen(c)) if (t.view(p) != null) { what.accept(t.view(p)); n++; }
        return n;
    }

    private static int list(CommandContext<CommandSourceStack> c, Trellis t) {
        CommandSender to = c.getSource().getSender();
        say(to, t.layouts().size() + " layouts:");
        for (String id : t.layouts()) {
            Library.Entry e = t.library.layouts.get(id);
            to.sendMessage(Component.text("  " + id, e != null && e.broken() ? NamedTextColor.RED : NamedTextColor.WHITE)
                .append(Component.text("  " + origin(e), NamedTextColor.DARK_GRAY)));
        }
        return t.layouts().size();
    }

    private static String origin(Library.Entry e) { return e == null ? "from a plugin" : e.origin(); }

    private static int reload(CommandContext<CommandSourceStack> c, Trellis t) {
        CommandSender to = c.getSource().getSender();
        Library l = TrellisPlugin.instance.reload();
        long broken = l.layouts.values().stream().filter(Library.Entry::broken).count();
        say(to, "Read " + l.layouts.size() + " layouts, " + l.components.size() + " components and " + l.themes.size() + " themes.");
        if (broken > 0 || !l.problems.isEmpty()) bad(to, "There are mistakes; see /layout validate.");
        return 1;
    }

    private static int validate(CommandContext<CommandSourceStack> c, Trellis t, String only) {
        CommandSender to = c.getSource().getSender();
        int n = 0;
        for (String id : only != null ? List.of(only) : List.copyOf(t.library.layouts.keySet())) {
            Library.Entry e = t.library.layouts.get(id);
            if (e == null) { t.layout(id); say(to, id + " comes from a plugin."); continue; }
            List<Problems.Problem> all = new ArrayList<>(e.problems());
            if (!e.broken()) all.addAll(new Session(e.layout(), t.host, id).render().problems()); // with its example data
            for (Problems.Problem p : all) { n++; to.sendMessage(Component.text(e.origin() + ": " + p, p.error() ? NamedTextColor.RED : NamedTextColor.YELLOW)); }
        }
        if (only == null) for (String p : t.library.problems) { n++; bad(to, p); }
        if (n == 0) say(to, only != null ? only + " has no mistakes." : "No mistakes found.");
        return n == 0 ? 1 : 0;
    }

    private static int inspect(CommandContext<CommandSourceStack> c, Trellis t) {
        CommandSender to = c.getSource().getSender();
        LayoutDraft d = t.layout(id(c));
        Session s = new Session(d.layout(), t.host, d.id());
        Frame f = s.render();
        VanillaExport.Result r = VanillaExport.export(d.layout(), t.host, d.id());
        say(to, d.id() + " (" + origin(t.library.layouts.get(d.id())) + ")");
        to.sendMessage("  Title: " + Markup.plain(f.title()));
        to.sendMessage("  Size: " + f.width() + " x " + f.height() + " of at most " + Encoder.MAX_HEIGHT + " px high");
        to.sendMessage("  Values: " + s.all() + (s.drafts() ? ", kept back until submitted" : ""));
        to.sendMessage("  Controls: " + String.join(", ", f.controls().stream().map(x -> x.type() + " " + x.id()).toList()));
        to.sendMessage("  Example data: " + s.data.keySet());
        to.sendMessage("  Without the plugin: " + switch (r.level()) { case STATIC -> "works"; case NATIVE -> "works, with Minecraft's own click actions"; case RUNTIME -> "doesn't work, because"; });
        r.reasons().forEach(x -> to.sendMessage("    " + x));
        return 1;
    }

    private static int export(CommandContext<CommandSourceStack> c, Trellis t) throws IOException {
        CommandSender to = c.getSource().getSender();
        LayoutDraft d = t.layout(id(c));
        VanillaExport.Result r = VanillaExport.export(d.layout(), t.host, d.id());
        if (r.dialog() == null) { bad(to, d.id() + " needs the plugin, because"); r.reasons().forEach(x -> bad(to, "  " + x)); return 0; }
        Path dir = TrellisPlugin.instance.getDataPath().resolve("exports");
        Files.createDirectories(dir);
        Path zip = dir.resolve(d.id().replaceAll("[:/]", "_") + "-datapack.zip");
        Files.write(zip, Zip.write(VanillaExport.datapack(Map.of(d.id(), r.dialog()))));
        say(to, "Wrote " + zip + ". Players also need the resource pack " + TrellisPlugin.instance.packs.file() + ".");
        r.notes().forEach(x -> to.sendMessage("  " + x));
        return 1;
    }

    private static void say(CommandSender to, String s) { to.sendMessage(Component.text(s, NamedTextColor.GRAY)); }
    private static void bad(CommandSender to, String s) { to.sendMessage(Component.text(s, NamedTextColor.RED)); }
}
