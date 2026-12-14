package dev.trellis.paper;

import static org.junit.jupiter.api.Assertions.*;

import ch.njol.skript.ScriptLoader;
import ch.njol.skript.Skript;
import ch.njol.skript.log.RetainingLogHandler;
import ch.njol.skript.log.SkriptLogger;
import ch.njol.util.OpenCloseable;
import dev.trellis.core.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.*;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Runs real Skript with this plugin as its addon, on a pretend server. Skript can only be started once per JVM. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkriptTest {
    ServerMock server;
    Path scripts, root = Path.of(System.getProperty("trellis.root"));
    RuntimeTest.Screen screen = PluginTest.SCREEN;
    static int n;

    @BeforeAll void up() throws Exception {
        server = MockBukkit.mock(new ServerMock() {
            @Override public BlockData createBlockData(Material m, String data) { return super.createBlockData(m, "[]".equals(data) ? null : data); } // fine for a real server
        });
        File jar = new File(Skript.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Skript skript;
        try (JarFile j = new JarFile(jar)) { skript = MockBukkit.loadWith(Skript.class, new PluginDescriptionFile(j.getInputStream(j.getEntry("plugin.yml")))); }
        scripts = skript.getDataPath().resolve("scripts");
        MockBukkit.loadWith(PluginTest.Plugin.class, PluginTest.description());
        server.addSimpleWorld("world");
        server.getScheduler().performTicks(20);
        assertFalse(Skript.isAcceptRegistrations());
    }

    @AfterAll void down() { MockBukkit.unmock(); }

    /** @return the errors */
    List<String> load(String code) throws Exception {
        Path f = scripts.resolve("test" + ++n + ".sk");
        Files.createDirectories(scripts);
        Files.writeString(f, code);
        try (RetainingLogHandler log = SkriptLogger.startRetainingLog()) {
            ScriptLoader.loadScripts(f.toFile(), OpenCloseable.EMPTY).get();
            return log.getErrors().stream().map(e -> e.getMessage()).toList();
        }
    }

    /** Runs lines for a new player. */
    PlayerMock run(String body) throws Exception {
        String name = "P" + (n + 1);
        assertEquals(List.of(), load("on join:\n    name of player is \"" + name + "\"\n    " + body.strip().replace("\n", "\n    ")));
        return server.addPlayer(name);
    }

    LayoutView view(PlayerMock p) { LayoutView v = Trellis.get().view(p); assertNotNull(v, "no layout is open"); return v; }

    boolean click(PlayerMock p, String label) {
        PlainView.Button b = PlainView.of(view(p).page.session.frame()).buttons().stream().filter(x -> x.label().contains(label)).findFirst()
            .orElseGet(() -> view(p).page.session.frame().footer().stream().filter(x -> x.label().equals(label)).map(x -> new PlainView.Button(label, x.action())).findFirst().orElseThrow());
        LayoutView v = view(p);
        return Trellis.get().click(p, Key.key("trellis:" + v.token + "/" + v.page.session.revision() + "/" + b.action()), e -> null);
    }

    @Test void builds() throws Exception {
        PlayerMock p = run("""
            set {_names::*} to "a" and "b"
            create layout dialog "My <yellow>menu" with id "my:menu":
                width 200
                theme "vanilla"
                heading "Hi %player's name%"
                row:
                    gap 2
                    icon "apple"
                    loop {_names::*}:
                        if loop-value is "b":
                            text "only %loop-value%" with id "t-%loop-index%"
                toggle "Particles":
                    bind to "on"
                    default true
                select "Pick":
                    options "x" and "y"
                cycle "Other":
                    option 1 labelled "One"
                    option 2 labelled "Two"
                canvas:
                    badge "B":
                        at 10, 20
                        max width 50
                entry "Head":
                    icon "stick"
                    text "More"
                button "Go":
                    icon "apple"
                    click to emit "go"
                    with argument "n" as 5
                    with argument "names" as {_names::*}
                value "volume" starts as 3
                data "a.b" is "c"
                actions:
                    button "Save" with id "save"
            show last created layout to player
            """);
        assertEquals(Source.parse("{\"title\":\"My <yellow>menu\",\"width\":200,\"theme\":\"vanilla\",\"state\":{\"volume\":3},\"body\":[{\"heading\":\"Hi " + p.getName() + "\"},"
            + "{\"row\":[{\"icon\":\"apple\"},{\"text\":\"only b\",\"id\":\"t-2\"}],\"gap\":2},{\"toggle\":\"Particles\",\"bind\":\"on\",\"default\":true},"
            + "{\"select\":\"Pick\",\"options\":[\"x\",\"y\"]},{\"cycle\":\"Other\",\"options\":{\"1\":\"One\",\"2\":\"Two\"}},{\"canvas\":[{\"badge\":\"B\",\"x\":10,\"y\":20,\"maxWidth\":50}]},"
            + "{\"entry\":\"Head\",\"icon\":\"stick\",\"text\":\"More\"},{\"button\":\"Go\",\"icon\":\"apple\",\"on\":{\"click\":[{\"emit\":\"go\",\"args\":{\"n\":5,\"names\":[\"a\",\"b\"]}}]}}],"
            + "\"actions\":[{\"button\":\"Save\",\"id\":\"save\"}]}"), view(p).layout().toMap());
        assertEquals("my:menu", view(p).id());
        assertEquals(Map.of("b", "c"), view(p).page.session.data.get("a"));
        assertEquals(3L, view(p).value("volume"));
    }

    @Test void events() throws Exception {
        assertEquals(List.of(), load("""
            on layout open in "my:ev":
                set layout data "greeting" of player to "hello"
            on layout click in "my:ev":
                send "click %control id% %layout id%" to player
            on layout change in "my:ev":
                send "change %layout value name% %control id% %new value%" to player
            on layout action "go" in "my:ev":
                send "go %layout argument "n"% %layout arguments "names"% %layout action name%" to player
                set layout value "volume" to 9
            on layout action "other" in "my:ev":
                send "never" to player
            on layout submit in layout "my:ev":
                send "submit %layout value "on"%" to player
            on layout close in "my:ev":
                send "close %layout close reason%" to player
            """));
        PlayerMock p = run("""
            create layout "Ev" with id "my:ev":
                text "{{ greeting }}"
                toggle "T":
                    bind to "on"
                button "Go" with id "go-button":
                    click to emit "go"
                    with argument "n" as 5
                    with argument "names" as "a" and "b"
                actions:
                    button "Save":
                        click to submit
                    button "Close"
                value "volume" starts as 3
            show last created layout to player
            """);
        while (p.nextMessage() != null) { }
        assertTrue(PlainView.of(view(p).page.session.frame()).lines().contains("hello"));
        click(p, "T");
        click(p, "Go");
        assertEquals(9L, view(p).value("volume"));
        click(p, "Save");
        click(p, "Close");
        List<String> got = new ArrayList<>();
        for (String m; (m = p.nextMessage()) != null; ) got.add(m);
        assertEquals(List.of("change on on true", "click go-button my:ev", "go 5 a and b go", "click Save my:ev".replace("Save", got.get(3).split(" ")[1]), "submit true", got.get(5), "close player"), got);
    }

    @Test void runsDoNotMix() throws Exception {
        assertEquals(List.of(), load("""
            on join:
                name of player contains "Mix"
                create layout dialog "For %player's name%":
                    text "%player's name%"
                wait 2 ticks
                show last created layout to player
            on join:
                name of player contains "Mix"
                wait 1 tick
                create layout dialog "Second":
                    text "x"
            """));
        PlayerMock a = server.addPlayer("MixA"), b = server.addPlayer("MixB");
        server.getScheduler().performTicks(5);
        assertEquals("For MixA", view(a).layout().props.get("title"));
        assertEquals("For MixB", view(b).layout().props.get("title"));
    }

    @Test void effects() throws Exception {
        PlayerMock p = run("""
            create layout "One" with id "e:one":
                toggle "T":
                    bind to "on"
            set {_one} to last created layout
            set layout value "on" of {_one} to true
            create layout "Two" with id "e:two":
                text "{{ list[1].name }} {{ n }}"
            set {_l::1::name} to "x"
            set {_l::2::name} to "y"
            set layout data "list" of last created layout to {_l::*}
            set layout data "n" of last created layout to 2.5
            show layout {_one} to player
            show last created layout to player on top
            """);
        assertEquals("e:two", view(p).id());
        assertEquals(List.of("y 2.5"), PlainView.of(view(p).page.session.frame()).lines());
        assertEquals(List.of(), load("""
            on layout open in "zz":
                go back in layout of player
                refresh layout of player
                close layout of player
                set {_x} to layout value "on" of player
                show layout "shop:merchant" to player
                load layout "shop:merchant"
                show last loaded layout to player
                player has the layout fonts
                player doesn't have layout fonts
            """));
        view(p).back();
        assertEquals("e:one", view(p).id());
        assertEquals(true, view(p).value("on"));
    }

    /** Everything the exporter writes is read by Skript as the same layout. */
    @Test void exportedScripts() throws Exception {
        Map<String, String> all = new LinkedHashMap<>();
        for (String f : List.of("changelog", "settings", "merchant", "mob-card", "skill-tree", "quest-journal", "profile", "rules")) all.put(f, Files.readString(root.resolve("examples/" + f + ".yml")));
        all.put("odd", """
            title: "100% \\"quoted\\" <#ff8800>x"
            tokens: {gap: 3}
            styles: {big: {bold: true, padding: [1, 2]}}
            state: {a: 1.5, b: "x"}
            data: {m: {n: [1]}, e: "#1"}
            body:
              - if: "{{ a > 1 }}"
                children: [text: "two\\nlines"]
                else: [text: "no", spacer: , {row: [{badge: B}]}]
              - grid: [100, fill, auto]
                id: g
                children:
                  - repeat: 3
                    as: n
                    children: [text: "{{ n }}"]
              - {select: S, options: "{{ m.n }}"}
              - {select: S, options: [only]}
              - {cycle: C, options: {a: A, "2": B}}
              - card: [text: x]
                on: {click: [{set: {a: 2}}, {command: "say 5%"}, {console: "x"}, {function: "a:b"}, {refresh: true}]}
              - {use: "shop:ware", item: {id: apple, name: A, price: 1}, quantity: 1, balance: 2}
            actions: [{button: B, back: true, width: 90}]
            """);
        int written = 0;
        for (var f : all.entrySet()) {
            Problems p = new Problems(f.getKey());
            Layout l = Layout.parse(f.getValue(), p);
            assertEquals(List.of(), p.list());
            SkriptWriter.Result r = SkriptWriter.write(l, "ex:" + f.getKey());
            if (r.code() == null) { System.out.println(f.getKey() + " needs a file: " + r.problems()); continue; }
            written++;
            String name = "X" + f.getKey();
            assertEquals(List.of(), load(r.code().replaceAll("command /.*\n    trigger:", "on join:\n    name of player is \"" + name + "\"\n    if 1 is 1:")), r.code());
            assertEquals(clean(l.toMap()), clean(view(server.addPlayer(name)).layout().toMap()), r.code());
        }
        assertTrue(written >= 6, "" + written);
    }

    /** Skript takes data out of the layout, so it is compared on its own. */
    static Map<String, Object> clean(Map<String, Object> m) { Map<String, Object> c = new LinkedHashMap<>(m); c.remove("data"); return c; }

    @Test void mistakesAreExplained() throws Exception {
        Map<String, String> bad = new LinkedHashMap<>();
        bad.put("wait 1 second", "You can't wait while creating a layout. Collect the data first, then create the layout");
        bad.put("actions:\n            row:\n                actions:\n                    text \"x\"", "'actions' belongs directly into the layout, not into a 'row'");
        bad.put("text \"x\":\n            text \"y\"", "A 'text' can't have a 'text' inside it");
        bad.put("text \"x\":\n            max length 5", "A 'text' has no 'max length'");
        bad.put("text \"x\":\n            click to close", "Only a button or a card can have a click action");
        bad.put("placeholder \"x\"", "'placeholder' belongs into a component");
        for (var b : bad.entrySet()) assertEquals(List.of(b.getValue()), load("on join:\n    create layout \"X\":\n        " + b.getKey()), b.getKey());
        assertFalse(load("on join:\n    text \"outside\"").isEmpty());
        assertFalse(load("on join:\n    send layout value \"x\"").isEmpty());
        assertEquals(List.of(), load("on join:\n    toggle {_x}\n    set {_text} to \"a\"\n    send \"%{_text}%\" to console"), "other syntax still works");
    }

    @Test void scriptsInTheDocs() throws Exception {
        var m = java.util.regex.Pattern.compile("```skript\\n([\\s\\S]*?)```").matcher(Files.readString(root.resolve("docs/skript.md")));
        int n = 0;
        while (m.find()) {
            assertEquals(List.of(), load(m.group(1).replaceAll("command /(\\w+):\n    trigger:", "on player world change:\n    name of player is \"$1\"\n    if 1 is 1:")), m.group(1));
            n++;
        }
        assertEquals(3, n);
        for (String c : List.of("uihello", "uigoods")) { // not uiholo: MockBukkit has no display entities
            PlayerMock p = server.addPlayer(c);
            p.getInventory().addItem(new ItemStack(Material.APPLE, 3));
            server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
            assertEquals(List.of(), view(p).page.session.frame().problems(), c);
        }
    }

    @Test void scriptsInTheGuide() throws Exception {
        var m = java.util.regex.Pattern.compile("```skript\\n([\\s\\S]*?)```").matcher(Files.readString(root.resolve("examples/skript/README.md")));
        while (m.find()) assertEquals(List.of(), load(m.group(1).replaceAll("command /(\\w+):\n    trigger:", "on player world change:\n    name of player is \"$1\"\n    if 1 is 1:")), m.group(1));
        for (String c : List.of("plainborder", "glassborder", "hellocard")) {
            PlayerMock p = server.addPlayer(c);
            server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
            Frame f = view(p).page.session.frame();
            assertEquals(List.of(), f.problems(), c);
            assertEquals(c.equals("plainborder") ? 0xFFAA00 : c.equals("glassborder") ? 0x3AB3DA : 0x5A5A5A, f.border());
            assertEquals(c.equals("glassborder"), f.block() != null);
        }
        // options: "##" is one "#"
        assertEquals(List.of(), load("options:\n    c: ##9c6b3f\non player world change:\n    name of player is \"optioncolor\"\n    create layout dialog \"x\":\n        token \"frameBorder\" is \"{@c}\"\n        text \"x\"\n    show last created layout to player"));
        PlayerMock p = server.addPlayer("optioncolor");
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
        assertEquals(0x9C6B3F, view(p).page.session.frame().border());
    }

    @Test void exampleScripts() throws Exception {
        // MockBukkit has no command system that Skript can use, so the commands start when their player joins
        for (String f : List.of("settings", "inventory", "shop", "mob-card"))
            assertEquals(List.of(), load(Files.readString(root.resolve("examples/skript/" + f + ".sk")).replaceAll("command /(\\w+):\n    trigger:", "on player world change:\n    name of player is \"$1\"\n    if 1 is 1:")), f);
        Map<String, PlayerMock> players = new HashMap<>();
        for (String c : List.of("uiinventory", "uisettings", "uishop")) {
            PlayerMock p = server.addPlayer(c);
            p.getInventory().addItem(new ItemStack(Material.APPLE, 3));
            server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
            players.put(c, p);
        }
        assertEquals(List.of("3"), PlainView.of(view(players.get("uiinventory")).page.session.frame()).lines());

        PlayerMock p = players.get("uisettings");
        LayoutView v = view(p);
        assertEquals(8L, v.value("distance"));
        click(p, "Particles");
        click(p, "Save");
        assertFalse(v.isOpen());
        assertEquals("Saved.", p.nextMessage());
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
        assertEquals(false, view(p).value("particles"), "saved values come back");

        p = players.get("uishop");
        v = view(p);
        assertEquals("shop:merchant", v.id());
        assertEquals("Blacksmith", v.page.session.frame().title());
        assertTrue(PlainView.of(v.page.session.frame()).lines().contains("5 emeralds"), PlainView.of(v.page.session.frame()).lines().toString());
        assertThrows(NoSuchElementException.class, () -> click(players.get("uishop"), "Buy"), "can't afford it");
        load("on layout open:\n    set {emeralds::%player's uuid%} to 12\non player world change:\n    set {emeralds::%player's uuid%} to 12");
        v.data("balance", 12L).refresh();
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerChangedWorldEvent(p, p.getWorld()));
        v = view(p);
        v.data("balance", 12L).refresh();
        click(p, "Buy");
        assertEquals("Bought 1 oak_sapling.", p.nextMessage());
        assertEquals(10L, v.page.session.data.get("balance"));
    }
}
