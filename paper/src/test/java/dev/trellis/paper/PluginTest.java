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
        @Override public org.bukkit.configuration.file.FileConfiguration getConfig() { var c = super.getConfig(); c.set("pack.delivery", "manual"); c.set("pack.icons", List.of("*")); return c; }
    }

    ServerMock server;
    TrellisPlugin plugin;
    PlayerMock op;

    static org.bukkit.plugin.PluginDescriptionFile description() throws Exception {
        return new org.bukkit.plugin.PluginDescriptionFile("Trellis", "1", Plugin.class.getName());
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
        StringBuilder b = new StringBuilder();
        var all = new com.mojang.brigadier.CommandDispatcher<io.papermc.paper.command.brigadier.CommandSourceStack>(); // the mock can't dispatch Paper's commands
        LayoutCommand.key = () -> r -> { // nor does it know ids
            int from = r.getCursor();
            while (r.canRead() && r.peek() != ' ') r.skip();
            return org.bukkit.NamespacedKey.fromString(r.getString().substring(from, r.getCursor()));
        };
        all.getRoot().addChild(LayoutCommand.tree());
        var source = (io.papermc.paper.command.brigadier.CommandSourceStack) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {io.papermc.paper.command.brigadier.CommandSourceStack.class}, (p, m, x) -> m.getName().equals("getLocation") ? op.getLocation() : op);
        try { all.execute(command, source); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { b.append(e.getMessage()).append('\n'); }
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

    @Test void commandsTakeDataAndReachOpenLayouts() {
        assertEquals("", run("layout show Rod shop:merchant {balance: 99, merchant: {name: \"Ash's \\\"shop\\\"\"}}"));
        LayoutView v = Trellis.get().view(op);
        assertEquals(99L, v.data("balance"));
        assertEquals("Ash's \"shop\"", ((Map<?, ?>) v.data("merchant")).get("name"));
        assertEquals("Merchant", ((Map<?, ?>) Trellis.get().layout("shop:merchant").open(op).data("merchant")).get("name"), "the example isn't changed");
        int before = SCREEN.shown;
        run("layout refresh Rod");
        assertEquals(before + 1, SCREEN.shown);
        run("layout close Rod");
        assertNull(Trellis.get().view(op));
        assertTrue(run("layout show Rod shop:merchant 5").contains("names and values"));
        assertTrue(run("layout show Rod shop:merchant {balance: 5").contains("Expected '}'"));
        assertTrue(run("layout hologram Rod trellis:hello 9").contains("must not be more than 4"));
    }

    @Test void layoutsFromText() {
        Trellis.get().registerLayout("my:text", "title: Hi\nbody: [text: Hello]");
        assertNotNull(Trellis.get().layout("my:text").open(op));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Trellis.get().registerLayout("my:bad", "body: [txt: Hello]")).getMessage().contains("txt"));
    }

    @Test void commandsNeedPermission() {
        op.setOp(false);
        for (String c : List.of("show Rod trellis:hello", "hologram Rod trellis:hello", "close Rod", "refresh Rod", "list", "inspect trellis:hello", "validate", "export trellis:hello", "reload"))
            assertTrue(run("layout " + c).contains("Incorrect argument") || run("layout " + c).contains("Unknown command"), c);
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
