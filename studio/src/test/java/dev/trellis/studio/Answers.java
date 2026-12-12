package dev.trellis.studio;

import java.nio.file.*;
import java.util.*;

/** Writes what the JVM answers for every example; tools/parity.mjs compares it with the JavaScript. */
public final class Answers {
    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]);
        Bridge.init(Files.readString(root.resolve("core/src/main/resources/vanilla-icons.txt")));
        List<String> out = new ArrayList<>(List.of(Bridge.info()));
        List<Path> files;
        try (var s = Files.list(root.resolve("examples"))) { files = s.filter(p -> p.toString().endsWith(".yml")).sorted().toList(); }
        for (Path f : files) {
            String read = Bridge.read(Files.readString(f), "layout"), value = read.substring("{\"value\":".length(), read.lastIndexOf(",\"problems\":"));
            out.add(f.getFileName().toString());
            out.add(value);
            out.add(Bridge.yaml(value).replace("\n", "\\n"));
            out.add(Bridge.open("{\"layouts\":{\"a:b\":" + value + "}}", "a:b", "{}"));
            for (int i = 0; i < 12; i++) out.add(Bridge.click(i));
            out.add(Bridge.vanillaExport());
            out.add(Bridge.skript("a:b"));
        }
        Files.writeString(Path.of(a[1]), String.join("\n", out));
    }
}
