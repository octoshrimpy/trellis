package dev.trellis.core;

import static dev.trellis.core.LayoutTest.ICONS;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.Test;

class ExportTest {
    static VanillaExport.Result export(String yaml) { return VanillaExport.export(Layout.parse(yaml, new Problems("")), () -> ICONS); }

    @Test void levels() throws Exception {
        assertEquals(VanillaExport.Level.STATIC, export("body: [text: Hi]\nactions: [button: Close]").level());
        assertEquals(VanillaExport.Level.STATIC, export("body: [text: Hi]").level());
        assertEquals(VanillaExport.Level.NATIVE, export(Files.readString(Path.of(System.getProperty("trellis.root"), "examples/rules.yml"))).level());
        assertEquals(VanillaExport.Level.NATIVE, export("body: [text: Hi]\nactions: [{button: Go, command: spawn}]").level());
        var r = export(Files.readString(Path.of(System.getProperty("trellis.root"), "examples/settings.yml")));
        assertEquals(VanillaExport.Level.RUNTIME, r.level());
        assertNull(r.dialog());
        assertTrue(r.reasons().contains("body[1]: 'toggle' remembers what the player chose"), r.reasons().toString());
        assertTrue(r.reasons().contains("actions[0]: the action 'submit' runs on the server"), r.reasons().toString());
        assertTrue(export("body: [{button: x, close: true}]").reasons().get(0).contains("only buttons in 'actions'"));
    }

    @Test void nativeButtons() {
        var d = export("title: <red>T\nbody: [{button: B, command: 'a b'}]\nactions: [{button: Go, open: 'x:y', width: 80}, button: Close]").dialog();
        assertEquals("{\"text\":\"T\",\"color\":\"#ff5555\"}", Writer.json(d.get("title")));
        assertEquals("[{\"label\":\"Go\",\"width\":80,\"action\":{\"type\":\"show_dialog\",\"dialog\":\"x:y\"}}]", Writer.json(d.get("actions")));
        assertEquals("{\"label\":\"Close\",\"width\":150}", Writer.json(d.get("exit_action")));
        assertEquals("minecraft:notice", export("body: [text: Hi]").dialog().get("type"));
        assertTrue(Writer.json(d.get("body")).contains("\"click_event\":{\"action\":\"run_command\",\"command\":\"a b\"}"));
        assertTrue(VanillaExport.datapack(Map.of("a:b/c", d)).containsKey("data/a/dialog/b/c.json"));
    }

    @Test void zips() throws Exception {
        Map<String, byte[]> m = new LinkedHashMap<>(Map.of("a/b.txt", new byte[] {1, 2, 3}));
        byte[] z = Zip.write(m);
        assertArrayEquals(z, Zip.write(m));
        assertArrayEquals(new byte[] {1, 2, 3}, Zip.read(z, 100).get("a/b.txt"));
        for (String bad : new String[] {"../x", "/x", "a/../../x", "C:/x", "a\\b"}) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (ZipOutputStream s = new ZipOutputStream(o)) { s.putNextEntry(new ZipEntry(bad)); s.write(1); }
            assertThrows(IOException.class, () -> Zip.read(o.toByteArray(), 100), bad);
        }
        byte[] bomb = Zip.write(Map.of("zeros", new byte[5_000_000]));
        assertTrue(bomb.length < 10_000);
        assertThrows(IOException.class, () -> Zip.read(bomb, 1_000_000));
    }
}
