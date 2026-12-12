package dev.trellis.paper;

import dev.trellis.core.Values;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.scoreboard.Objective;

/** Data the server has anyway: the player, scoreboard scores and command storage. */
final class Sources {
    private Sources() {}

    static Map<String, Object> player(Player p) {
        Map<String, Object> m = new LinkedHashMap<>();
        Location l = p.getLocation();
        m.put("name", p.getName());
        m.put("uuid", p.getUniqueId().toString());
        m.put("display_name", PlainTextComponentSerializer.plainText().serialize(p.displayName()));
        m.put("health", Values.normal(p.getHealth()));
        m.put("food", (long) p.getFoodLevel());
        m.put("level", (long) p.getLevel());
        m.put("gamemode", p.getGameMode().name().toLowerCase(Locale.ROOT));
        m.put("world", p.getWorld().getName());
        m.put("x", (long) l.getBlockX());
        m.put("y", (long) l.getBlockY());
        m.put("z", (long) l.getBlockZ());
        return m;
    }

    /** {@code score <objective>} or {@code storage <id> <path>}. */
    static Object read(Player p, String what) {
        String[] s = what.trim().split("\\s+", 3);
        if (s.length == 2 && s[0].equals("score")) {
            Objective o = Bukkit.getScoreboardManager().getMainScoreboard().getObjective(s[1]);
            if (o == null) throw new IllegalArgumentException("there is no objective '" + s[1] + "'");
            return (long) o.getScoreFor(p).getScore();
        }
        if (s.length == 3 && s[0].equals("storage") && s[1].matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) return storage(s[1], s[2]);
        throw new IllegalArgumentException("expected 'score <objective>' or 'storage <id> <path>', not '" + what + "'");
    }

    /** Paper has no API for command storage, so the game's own command is asked and its answer read. */
    private static Object storage(String id, String path) {
        Object[] out = {null};
        CommandSender ask = Bukkit.createCommandSender((Component c) -> {
            if (c instanceof TranslatableComponent t && t.key().equals("commands.data.storage.query") && t.arguments().size() == 2)
                out[0] = Snbt.parse(PlainTextComponentSerializer.plainText().serialize(t.arguments().get(1).asComponent()));
        });
        Bukkit.dispatchCommand(ask, "data get storage " + id + " " + path.replaceAll("\\p{Cntrl}", " "));
        return out[0];
    }
}
