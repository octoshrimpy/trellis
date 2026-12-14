package dev.trellis.paper;

import java.util.List;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/** config.yml. */
final class Settings {
    final int clicksPerSecond, expireMinutes, port;
    final String delivery, host, url, prompt, noPack;
    final boolean required;
    private final List<Pattern> player, console, functions, icons;

    Settings(ConfigurationSection c) {
        clicksPerSecond = Math.max(1, c.getInt("clicks-per-second", 10));
        expireMinutes = Math.max(1, c.getInt("expire-minutes", 30));
        delivery = c.getString("pack.delivery", "auto");
        host = c.getString("pack.host", "");
        port = c.getInt("pack.port", 8127);
        url = c.getString("pack.url", "");
        prompt = c.getString("pack.prompt", "");
        required = c.getBoolean("pack.required", false);
        noPack = c.getString("pack.missing-text", "");
        icons = patterns(c.getStringList("pack.icons").stream().map(i -> i.replaceFirst("^minecraft:", "")).toList(), ".*");
        player = patterns(c.getStringList("commands.player"), ".*");
        // one word without selectors, so a value in the command can't become a second argument or reach other players
        console = patterns(c.getStringList("commands.console"), "[A-Za-z0-9_:./+-]+");
        functions = patterns(c.getStringList("commands.functions"), "[a-z0-9_./-]+");
    }

    private static List<Pattern> patterns(List<String> globs, String star) {
        return globs.stream().map(g -> Pattern.compile(Pattern.quote(g).replace("*", "\\E" + star + "\\Q"))).toList();
    }

    private static boolean any(List<Pattern> l, String s) { return l.stream().anyMatch(p -> p.matcher(s).matches()); }

    boolean playerCommand(String c) { return any(player, c); }
    boolean consoleCommand(String c) { return any(console, c); }
    /** Whether an icon is always in the pack. */
    boolean icon(String id) { return any(icons, id); }
    boolean function(String id) { return any(functions, id); }
}
