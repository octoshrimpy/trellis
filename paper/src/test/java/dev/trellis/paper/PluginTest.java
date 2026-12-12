package dev.trellis.paper;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.bukkit.event.*;
import org.junit.jupiter.api.*;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** The whole plugin with its files, commands and events, on a pretend server. */
class PluginTest {
    static final RuntimeTest.Screen SCREEN = new RuntimeTest.Screen();

    public static class Plugin extends TrellisPlugin { 
        @Override Display display(Settings s) { return SCREEN; }
        @Override List<DataFiles.Pack> datapacks() { return List.of(DataFiles.read("example", Path.of(System.getProperty("trellis.root"), "examples/datapack"))); }
        /** MockBukkit's players have no address to download a pack from. */
        @Override public org.bukkit.configuration.file.FileConfiguration getConfig() { var c = super.getConfig(); c.set("pack.delivery", "manual"); return c; }
    }

    ServerMock server;
    TrellisPlugin plugin;
    PlayerMock op;

    static org.bukkit.plugin.PluginDescriptionFile description() throws Exception {
        return new org.bukkit.plugin.PluginDescriptionFile(new java.io.StringReader(Files.readString(Path.of("src/main/resources/plugin.yml"))
            .replace("${version}", "1").replace("dev.trellis.paper.TrellisPlugin", Plugin.class.getName())));
    }

    @BeforeEach void up() throws Exception {
        server = MockBukkit.mock();
        plugin = MockBukkit.loadWith(Plugin.class, description());
        op = server.addPlayer("Rod");
        op.setOp(true);
    }

    @AfterEach void down() { MockBukkit.unmock(); }

    String run(String command) {
        while (op.nextMessage() != null) { }
        op.performCommand(command);
        StringBuilder b = new StringBuilder();
        for (String m; (m = op.nextMessage()) != null; ) b.append(m.replaceAll("§.", "")).append('\n');
        return b.toString();
    }

    @Test void installAndOpenTheFirstLayout() throws Exception {
        assertTrue(Files.exists(plugin.getDataPath().resolve("trellis-pack.zip")));
        assertTrue(run("layout list").contains("trellis:hello"));
        assertTrue(run("layout list").contains("shop:merchant  example"));
        assertEquals("No mistakes found.\n", run("layout validate"));
        assertEquals("trellis:hello has no mistakes.\n", run("layout validate trellis:hello"));
        assertEquals("", run("layout show Rod trellis:hello"));
        assertEquals("trellis:hello", Trellis.get().view(op).id());
        assertTrue(run("layout show Rod trellis:helo").contains("did you mean 'trellis:hello'"));
        assertTrue(run("layout inspect trellis:hello").contains("'toggle' remembers what the player chose"));

        Files.writeString(plugin.getDataPath().resolve("layouts/new.yml"), "title: New\nbody: [text: Hi]");
        Files.writeString(plugin.getDataPath().resolve("layouts/bad.yml"), "body:\n  - txt: Hi");
        assertTrue(run("layout reload").contains("There are mistakes"));
        assertTrue(run("layout validate").contains("bad.yml:2"));
        assertTrue(run("layout show Rod trellis:bad").contains("has mistakes"));
        assertTrue(run("layout export trellis:new").contains("trellis_new-datapack.zip"));
        assertTrue(Files.exists(plugin.getDataPath().resolve("exports/trellis_new-datapack.zip")));
        assertTrue(run("layout export trellis:hello").contains("needs the plugin"));
        assertNotNull(Trellis.get().view(op), "a reload doesn't close what is open");
    }

    @Test void commandsNeedPermission() {
        op.setOp(false);
        for (String c : List.of("show Rod trellis:hello", "list", "inspect trellis:hello", "validate", "export trellis:hello", "reload")) assertTrue(run("layout " + c).contains("You may not use"), c);
        assertNull(Trellis.get().view(op));
    }

    @Test void listenersOfOtherPluginsAndCleanUp() {
        List<String> got = new ArrayList<>();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler public void open(LayoutEvent.Open e) { got.add("open " + e.getLayoutId()); }
            @EventHandler public void close(LayoutEvent.Close e) { got.add("close " + e.getReason()); }
        }, MockBukkit.createMockPlugin());
        run("layout show Rod trellis:hello");
        op.disconnect();
        assertEquals(List.of("open trellis:hello", "close QUIT"), got);
        op.reconnect();
        run("layout show Rod trellis:hello");
        server.getPluginManager().disablePlugin(plugin);
        assertEquals("close PLUGIN", got.get(got.size() - 1));
        assertThrows(IllegalStateException.class, Trellis::get);
    }
}
