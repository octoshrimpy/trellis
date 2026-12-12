package dev.trellis.tools;

import dev.trellis.core.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Puts the studio's page, the compiled core, the icon table and the examples into one HTML file. Arguments: project folder, trellis-core.js, output. */
public final class StudioPage {
    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]), web = root.resolve("studio/src/web");
        String core = Files.readString(Path.of(a[1]));
        Matcher tail = Pattern.compile("export\\{([^}]*)\\};?\\s*$").matcher(core);
        if (!tail.find()) throw new IllegalStateException("the compiled core has no exports at its end");
        // the core's short names must not meet the page's, so it gets a scope of its own
        String names = tail.group(1).replaceAll("([\\w$]+) as ([\\w$]+)", "$2:$1");
        String code = "const T=(()=>{" + core.substring(0, tail.start()) + "\nreturn{" + names + "};})();\n" + Files.readString(web.resolve("app.js"));
        Map<String, Object> examples = new LinkedHashMap<>();
        for (String n : List.of("changelog", "settings", "merchant", "mob-card", "skill-tree", "quest-journal", "profile", "rules")) examples.put(n, Source.parse(Files.readString(root.resolve("examples/" + n + ".yml"))));
        String page = Files.readString(web.resolve("index.html"))
            .replace("/*STYLE*/", Files.readString(web.resolve("style.css")))
            .replace("/*ICONS*/", Files.readString(root.resolve("core/src/main/resources/vanilla-icons.txt")))
            .replace("/*EXAMPLES*/", Writer.json(examples).replace("<", "\\u003c"))
            .replace("/*CODE*/", code.replace("</script", "<\\/script"));
        Path out = Path.of(a[2]);
        Files.createDirectories(out.getParent());
        Files.writeString(out, page);
        System.out.println(out + ": " + page.length() / 1000 + " kB");
    }
}
