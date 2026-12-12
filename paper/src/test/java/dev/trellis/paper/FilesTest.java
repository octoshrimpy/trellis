package dev.trellis.paper;

import static org.junit.jupiter.api.Assertions.*;

import dev.trellis.core.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilesTest {
    @TempDir Path dir;

    static void write(Path p, String s) throws Exception { Files.createDirectories(p.getParent()); Files.writeString(p, s); }

    @Test void packsOverrideEachOther() throws Exception {
        write(dir.resolve("a/data/shop/layouts/main.json"), "{\"title\": \"A\", \"body\": [{\"use\": \"row_of\", \"n\": 1}]}");
        write(dir.resolve("a/data/shop/layouts/deep/er.yml"), "title: Deep\nbody: [text: x]");
        write(dir.resolve("a/data/shop/components/row_of.json"), "{\"params\": [\"n\"], \"body\": [{\"text\": \"{{ n }}\"}]}");
        write(dir.resolve("a/data/shop/themes/dark.yml"), "tokens: {text: '#111111'}");
        write(dir.resolve("a/data/shop/function/main.mcfunction"), "say no");
        write(dir.resolve("a/data/shop/layouts/Bad Name.json"), "{}");
        Files.write(dir.resolve("b.zip"), Zip.write(Map.of("data/shop/layouts/main.yml", "title: B\nbody: [txt: x]".getBytes(), "pack.mcmeta", new byte[0])));
        write(dir.resolve("own/layouts/shop/x.yml"), "title: Own\nbody: []");
        DataFiles.Pack a = DataFiles.read("a", dir.resolve("a")), b = DataFiles.read("b.zip", dir.resolve("b.zip")), own = DataFiles.own(dir.resolve("own"));

        Library l = Library.read(List.of(a, b, own));
        assertEquals(Set.of("shop:main", "shop:deep/er", "trellis:shop/x"), l.layouts.keySet());
        assertEquals("B", l.layouts.get("shop:main").layout().props.get("title"));
        assertTrue(l.layouts.get("shop:main").broken());
        assertEquals("b.zip", l.layouts.get("shop:main").origin());
        assertEquals("error: data/shop/layouts/main.yml:2 body[0]: unknown component 'txt'; did you mean 'text'? (the first name in a component is its type)", l.layouts.get("shop:main").problems().get(0).toString());
        assertTrue(l.problems.toString().contains("Bad Name.json: names may only have"), l.problems.toString());

        l = Library.read(List.of(b, a));
        assertEquals("A", l.layouts.get("shop:main").layout().props.get("title"));
        assertEquals(Set.of("shop:row_of"), l.components.keySet());
        assertEquals(0x111111, l.themes.get("shop:dark").color("text"));
    }

    @Test void badPacksDoNotStopOthers() throws Exception {
        Files.write(dir.resolve("x.zip"), new byte[] {1, 2, 3});
        assertEquals(1, DataFiles.read("x.zip", dir.resolve("x.zip")).problems().size());
        write(dir.resolve("big/data/a/layouts/big.yml"), "a".repeat(Source.MAX_LENGTH + 1));
        Files.createSymbolicLink(dir.resolve("big/data/a/layouts/link.yml"), Files.writeString(dir.resolve("secret.yml"), "title: Secret"));
        DataFiles.Pack p = DataFiles.read("big", dir.resolve("big"));
        assertEquals(Map.of(), p.files());
        assertTrue(p.problems().toString().contains("larger than 1 MB"));
    }

    Packs packs(String config, boolean ce) { return new Packs(dir, new Settings(YamlConfiguration.loadConfiguration(new java.io.StringReader(config))), ce, Logger.getAnonymousLogger()); }

    @Test void packWithOwnPicturesIsServed() throws Exception {
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(20, 10, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        i.setRGB(19, 0, -1);
        Files.createDirectories(dir.resolve("images/a"));
        javax.imageio.ImageIO.write(i, "png", dir.resolve("images/a/logo.png").toFile());
        Files.write(dir.resolve("images/broken.png"), new byte[] {1});
        Packs p = packs("pack: {port: 0}", false);
        Map<String, byte[]> textures = new TreeMap<>();
        Icons icons = p.icons(textures);
        assertEquals(20, icons.get("trellis:a/logo").width());
        assertEquals(Set.of("assets/trellis/textures/image/a/logo.png"), textures.keySet());
        p.build(icons, textures);
        Map<String, byte[]> zip = Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES);
        assertTrue(zip.containsKey("pack.mcmeta") && zip.containsKey("assets/trellis/font/c0.json"));
        assertTrue(new String(zip.get("assets/trellis/font/c0.json")).contains("trellis:image/a/logo.png"));
        for (var f : zip.entrySet()) if (f.getKey().endsWith(".json")) Source.parse(new String(f.getValue()));

        p.start();
        try (HttpClient c = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:" + p.port() + "/";
            var ok = c.send(HttpRequest.newBuilder(URI.create(base + p.hash() + ".zip")).build(), HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, ok.statusCode());
            assertArrayEquals(Files.readAllBytes(p.file()), ok.body());
            for (String bad : List.of("", "config.yml", "../config.yml", "%2e%2e/config.yml"))
                assertEquals(404, c.send(HttpRequest.newBuilder(URI.create(base + bad)).build(), HttpResponse.BodyHandlers.discarding()).statusCode(), bad);
        } finally { p.stop(); }
    }

    @Test void craftEngineIconsNeedOneMoreBuild() throws Exception {
        Path ce = dir.resolve("ce");
        write(ce.resolve("assets/everhaven/items/ruby.json"), "{\"model\": {\"type\": \"minecraft:model\", \"model\": \"everhaven:item/ruby\"}}");
        write(ce.resolve("assets/everhaven/models/item/ruby.json"), "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"everhaven:item/ruby\"}}");
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        i.setRGB(15, 0, -1);
        Files.createDirectories(ce.resolve("assets/everhaven/textures/item"));
        javax.imageio.ImageIO.write(i, "png", ce.resolve("assets/everhaven/textures/item/ruby.png").toFile());
        Packs p = packs("", true);
        assertEquals("craftengine", p.delivery());
        assertTrue(p.craftEngine(ce));
        assertFalse(p.craftEngine(ce), "nothing new the second time");
        Map<String, byte[]> textures = new TreeMap<>();
        Icons icons = p.icons(textures);
        assertNotNull(icons.get("everhaven:ruby"));
        assertEquals(Map.of(), textures, "CraftEngine's textures aren't copied");
        p.build(icons, textures);
        Map<String, byte[]> zip = Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES);
        assertFalse(zip.containsKey("pack.mcmeta"));
        assertTrue(zip.keySet().stream().allMatch(f -> f.startsWith("assets/trellis/")), "only our own namespace");
        assertTrue(new String(zip.get("assets/trellis/font/c0.json")).contains("everhaven:item/ruby.png"));
        var time = Files.getLastModifiedTime(p.file());
        p.build(icons, textures);
        assertEquals(time, Files.getLastModifiedTime(p.file()), "an unchanged pack isn't written again");
    }
}
