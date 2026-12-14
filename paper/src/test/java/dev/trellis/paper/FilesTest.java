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

    /** Someone who loaded a pack while joining. */
    static org.bukkit.entity.Player player(UUID id) {
        return (org.bukkit.entity.Player) java.lang.reflect.Proxy.newProxyInstance(FilesTest.class.getClassLoader(), new Class<?>[] {org.bukkit.entity.Player.class},
            (o, m, a) -> m.getName().equals("getUniqueId") ? id : m.getName().equals("hasResourcePack") ? (Object) true : null);
    }

    Packs packs(String config, boolean ce) { return new Packs(dir, new Settings(YamlConfiguration.loadConfiguration(new java.io.StringReader(config))), ce, Logger.getAnonymousLogger()); }

    @Test void packWithOwnPicturesIsServed() throws Exception {
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(20, 10, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        i.setRGB(19, 0, -1);
        Files.createDirectories(dir.resolve("images/a"));
        javax.imageio.ImageIO.write(i, "png", dir.resolve("images/a/logo.png").toFile());
        Files.write(dir.resolve("images/broken.png"), new byte[] {1});
        Packs p = packs("pack: {port: 0}", false);
        Map<String, IconFinder.Image> pixels = new TreeMap<>();
        Icons icons = p.icons(pixels);
        assertEquals(20, icons.get("trellis:a/logo").width());
        assertEquals(Set.of("trellis:image/a/logo.png"), pixels.keySet());
        p.build(icons, pixels);
        Map<String, byte[]> zip = Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES);
        assertTrue(zip.containsKey("pack.mcmeta") && zip.containsKey("assets/trellis/font/c0.json"));
        assertTrue(new String(zip.get("assets/trellis/font/c0.json")).contains("trellis:font/icons0.png"));
        assertTrue(zip.containsKey("assets/trellis/textures/font/icons0.png"));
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
        var player = player(UUID.randomUUID());
        assertFalse(p.has(player), "CraftEngine's old pack doesn't have the fonts");
        assertTrue(p.craftEngine(ce, List.of()));
        assertFalse(p.craftEngine(ce, List.of()), "nothing new the second time");
        assertFalse(p.has(player), "made without our fonts");
        Files.createDirectories(ce.resolve("assets/trellis/font"));
        p.craftEngine(ce, List.of(player.getUniqueId()));
        assertFalse(p.has(player), "still has the pack from before");
        assertTrue(p.has(player(UUID.randomUUID())), "joined later");
        assertFalse(p.has(player(new UUID(0, 5))), "Bedrock");
        assertTrue(packs("", true).has(player), "remembered after a restart");
        Map<String, IconFinder.Image> pixels = new TreeMap<>();
        Icons icons = p.icons(pixels);
        assertNotNull(icons.get("everhaven:ruby"));
        assertEquals(Set.of("everhaven:item/ruby.png"), pixels.keySet());
        p.build(icons, pixels);
        Map<String, byte[]> zip = Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES);
        assertFalse(zip.containsKey("pack.mcmeta"));
        assertTrue(zip.keySet().stream().allMatch(f -> f.startsWith("assets/trellis/")), "only our own namespace");
        assertTrue(new String(zip.get("assets/trellis/font/c0.json")).contains("trellis:font/icons0.png"));
        var time = Files.getLastModifiedTime(p.file());
        p.build(icons, pixels);
        assertEquals(time, Files.getLastModifiedTime(p.file()), "an unchanged pack isn't written again");
        i.setRGB(15, 0, 0xFF123456);
        javax.imageio.ImageIO.write(i, "png", ce.resolve("assets/everhaven/textures/item/ruby.png").toFile());
        assertTrue(p.craftEngine(ce, List.of()), "the picture changed, though not its name or size");
        Files.delete(dir.resolve("cache/craftengine-textures.zip")); // made by an older version
        pixels.clear();
        p.build(p.icons(pixels), pixels);
        assertEquals(Map.of(), pixels);
        assertTrue(new String(Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES).get("assets/trellis/font/c0.json")).contains("everhaven:item/ruby.png"));
    }

    private static String font(Packs p, String name) throws Exception {
        byte[] b = Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES).get("assets/trellis/font/" + name + ".json");
        return b == null ? "" : new String(b);
    }

    private static String frames(Packs p) throws Exception {
        StringBuilder all = new StringBuilder();
        for (var e : Zip.read(Files.readAllBytes(p.file()), Zip.MAX_BYTES).entrySet()) if (e.getKey().startsWith("assets/trellis/font/g")) all.append(new String(e.getValue()));
        return all.toString();
    }

    @Test void onlyIconsThatAreUsedAreInThePack() throws Exception {
        Packs p = packs("pack: {icons: ['minecraft:*_spawn_egg']}", false);
        p.named = Set.of("bread", "no_such_item");
        Icons all = p.icons(new HashMap<>());
        assertTrue(p.build(all, Map.of()));
        assertTrue(font(p, "i0").contains("item/bread.png") && font(p, "i0").contains("item/cow_spawn_egg.png"));
        assertFalse(font(p, "i0").contains("item/apple.png"));
        assertFalse(frames(p).contains("glass"), "no block for a frame either");
        Icons now = p.drawable(all);
        assertNotNull(now.get("minecraft:bread"));
        assertNull(now.get("minecraft:apple"), "players don't have it yet");
        assertTrue(now.away("minecraft:apple") && !now.away("no_such_item"));
        assertNull(now.get("brown_stained_glass"));
        // after a restart
        p = packs("", false);
        p.build(all, Map.of());
        assertTrue(font(p, "i0").contains("item/apple.png") && font(p, "i0").contains("item/bread.png") && frames(p).contains("brown_stained_glass"));
        assertEquals(all.get("apple").layers(), p.drawable(all).get("apple").layers(), "the glyph stays the same");
        // a pack someone uploads doesn't change by itself
        Packs up = packs("pack: {delivery: manual}", false);
        up.build(all, Map.of());
        assertNull(up.drawable(all).get("stick"));
        assertFalse(packs("pack: {delivery: manual}", false).build(all, Map.of()));
        assertTrue(up.build(all, Map.of()), "/layout reload");
        assertNotNull(up.drawable(all).get("stick"));
    }

    @Test void craftEngineGetsNewIconsWithItsNextPack() throws Exception {
        Path ce = dir.resolve("ce");
        Files.createDirectories(ce.resolve("assets/trellis/font"));
        write(dir.resolve("cache/craftengine-merged"), ""); // from a version that had every icon
        Packs p = packs("", true);
        Icons all = p.icons(new HashMap<>());
        p.build(all, Map.of());
        assertNotNull(p.drawable(all).get("apple"), "the old pack still has it");
        assertEquals(p.file(), p.take());
        assertTrue(font(p, "i0").contains("item/apple.png"));
        assertNotNull(p.drawable(all).get("stick"), "CraftEngine isn't done");
        assertTrue(p.craftEngine(ce, List.of()));
        assertNotNull(p.drawable(all).get("apple"));
        assertNull(p.drawable(all).get("bread"));
        p.take();
        assertTrue(p.craftEngine(ce, List.of()));
        assertNotNull(p.drawable(all).get("bread"));
        assertNotNull(p.drawable(all).get("stick"));
        p.take();
        assertFalse(p.craftEngine(ce, List.of()));
        assertNotNull(packs("", true).drawable(all).get("bread"), "remembered after a restart");
    }
}
