package dev.trellis.paper;

import static org.junit.jupiter.api.Assertions.*;

import dev.trellis.core.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.*;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Clicks, sessions and life cycle, with a screen that only writes down what it would show. */
class RuntimeTest {
    static final class Screen implements Display {
        Frame frame; Frame.Edit edit; Function<Object, String> keys; boolean plain, closed; int shown;
        public void show(Player p, Frame f, Function<Object, String> k, boolean plain) { frame = f; keys = k; edit = null; closed = false; this.plain = plain; shown++; }
        public void edit(Player p, Frame.Edit e, String t, Function<Object, String> k) { edit = e; keys = k; }
        public void close(Player p) { closed = true; }
        public Object tooltip(ItemStack i) { return i.getType().name(); }
    }

    ServerMock server;
    PlayerMock player;
    Screen screen;
    Trellis t;
    List<String> log = new ArrayList<>();

    @BeforeEach void up() {
        server = MockBukkit.mock();
        player = server.addPlayer("Rod");
        screen = new Screen();
        t = trellis("commands: {player: ['*'], console: ['give * emerald *'], functions: ['shop:*']}\nclicks-per-second: 1000");
    }

    Trellis trellis(String config) {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new java.util.logging.Handler() {
            public void publish(java.util.logging.LogRecord r) { log.add(r.getMessage()); if (r.getThrown() != null && !"oops".equals(r.getThrown().getMessage())) r.getThrown().printStackTrace(); }
            public void flush() {}
            public void close() {}
        });
        return new Trellis(l, new Settings(YamlConfiguration.loadConfiguration(new java.io.StringReader(config))), screen, new Icons());
    }

    @AfterEach void down() { MockBukkit.unmock(); }

    LayoutDraft layout(String id, String yaml) {
        Problems p = new Problems(id);
        Layout l = Layout.parse(yaml, p);
        assertEquals(List.of(), p.list());
        t.registerLayout(id, l);
        return t.layout(id);
    }

    boolean click(Object action) { return click(screen.keys.apply(action), null); }
    boolean click(String key, Object answer) { return t.click(player, Key.key(key), e -> answer); }

    static final String SHOP = "body: [{button: Buy, id: buy, emit: buy, args: {item: apple}}, {toggle: T, bind: on}]\nactions: [{button: Save, submit: s}, {button: Close}]";

    /** What a player typed must stay one text, whatever is in it. */
    @Test void functionArgumentsSurviveTheTextForm() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("name", "a\"}\\ 'b' \nrun op Rod\u0007");
        args.put("n", 3L);
        args.put("big", 5_000_000_000L);
        args.put("half", 0.5);
        args.put("on", true);
        args.put("odd key\"", List.of("x", 1L, Map.of("k", "v")));
        String text = Snbt.write(args);
        assertEquals(-1, text.indexOf('\n'));
        args.put("name", "a\"}\\ 'b' \nrun op Rod");
        assertEquals(args, Snbt.parse(text));
        List<String> ran = new ArrayList<>();
        org.bukkit.command.Command c = new org.bukkit.command.Command("execute") {
            public boolean execute(org.bukkit.command.CommandSender s, String l, String[] a) { ran.add(String.join(" ", a)); return true; }
        };
        server.getCommandMap().register("test", c);
        layout("a:f", "state: {n: 2}\nbody: [{button: A, function: 'shop:buy', args: {item: apple, count: '{{ n + 1 }}'}}, {button: B, function: 'shop:plain'}]").open(player);
        click(0);
        click(1);
        assertEquals(List.of("as " + player.getUniqueId() + " at @s run function shop:buy {\"item\":\"apple\",\"count\":3}", "as " + player.getUniqueId() + " at @s run function shop:plain"), ran);
    }

    @Test void clickRunsOnceAndOnlyWhenItFits() {
        List<String> got = new ArrayList<>();
        LayoutView v = layout("a:shop", SHOP).on(LayoutEvent.Action.class, e -> got.add(e.getName() + e.getArgs() + e.getControlId())).open(player);
        String first = screen.keys.apply(0);
        assertTrue(click(first, null));
        assertEquals(List.of("buy{item=apple}buy"), got);
        assertFalse(click(first, null), "the same click again is stale");
        String good = screen.keys.apply(0);
        for (String bad : List.of("trellis:x/1/0", good.replace("trellis:", "other:"), good + "/0", good.substring(0, good.length() - 1) + "99", good.substring(0, good.length() - 1) + "-1",
            good.substring(0, good.length() - 1) + "edit", good.substring(0, good.length() - 1), good.substring(0, good.length() - 1) + "99999999999"))
            assertFalse(click(bad, "x"), bad);
        PlayerMock other = server.addPlayer("Eve");
        assertFalse(t.click(other, Key.key(good), e -> null), "another player's click");
        layout("a:shop", SHOP).open(other);
        assertFalse(t.click(other, Key.key(good), e -> null), "another player's key");
        assertEquals(1, got.size());
        assertTrue(v.isOpen());
        assertEquals(id(v), "a:shop");
    }

    static String id(LayoutView v) { return v.id(); }

    /** A layout in the world: what its clicks open stays there, anything else goes back to a dialog. */
    @Test void clicksStayOnTheirScreen() {
        Screen world = new Screen();
        layout("a:next", "body: [{button: Two, emit: two}]");
        LayoutDraft first = layout("a:shop", SHOP).on(LayoutEvent.Action.class, e -> t.layout("a:next").open(e.getPlayer()));
        LayoutView v = t.open(player, first, false, world);
        assertEquals(1, world.shown);
        assertTrue(click(world.keys.apply(0), null));
        assertFalse(v.isOpen());
        assertEquals("a:next", t.view(player).id());
        assertEquals(2, world.shown);
        assertFalse(world.closed);
        assertEquals(0, screen.shown);
        t.layout("a:next").open(player);
        assertTrue(world.closed);
        assertEquals(1, screen.shown);
    }

    @Test void doubleClickIsOneEvenBeforeTheRedraw() {
        List<Object> got = new ArrayList<>();
        layout("a:shop", SHOP).on(LayoutEvent.Action.class, e -> { got.add(1); assertFalse(click(0), "while handlers run"); }).open(player);
        click(0);
        assertEquals(1, got.size());
    }

    @Test void valuesDraftsAndSubmit() {
        List<String> got = new ArrayList<>();
        LayoutView v = layout("a:shop", SHOP)
            .on(LayoutEvent.Change.class, e -> got.add(e.getKey() + "=" + e.getValue()))
            .on(LayoutEvent.Submit.class, e -> got.add(e.getName() + e.getValues())).open(player);
        click(1);
        assertEquals(true, v.value("on"));
        click(2);
        assertEquals(List.of("on=true", "s{on=true}"), got);
        click(3);
        assertTrue(screen.closed);
        assertFalse(v.isOpen());
        assertNull(t.view(player));
        assertFalse(click(3), "closed");
    }

    @Test void playersDoNotShareState() {
        PlayerMock eve = server.addPlayer("Eve");
        LayoutDraft d = layout("a:shop", SHOP).data("m.x", 1L);
        LayoutView a = d.open(player);
        Function<Object, String> keys = screen.keys;
        LayoutView b = d.open(eve);
        t.click(player, Key.key(keys.apply(1)), e -> null);
        assertEquals(true, a.value("on"));
        assertEquals(false, b.value("on"));
        a.data("m.x", 2L);
        assertEquals(Map.of("x", 1L), b.page.session.data.get("m"));
        assertEquals(Map.of("x", 1L), d.data.get("m"));
    }

    @Test void navigationKeepsValues() {
        layout("a:two", "body: [text: Two]\nactions: [button: Back, back: true]".replace("[button: Back, back: true]", "[{button: Back, back: true}]"));
        LayoutView v = layout("a:one", "state: {on: false}\nbody: [{toggle: T, bind: on}, {button: Next, open: 'a:two'}, {button: Bad, open: 'a:tow'}]").open(player);
        click(0);
        click(1);
        assertEquals("a:two", v.id());
        click(0);
        assertEquals("a:one", v.id());
        assertEquals(true, v.value("on"));
        click(2);
        assertEquals("a:one", v.id());
        assertTrue(log.toString().contains("did you mean 'a:two'?"), log.toString());
        v.back();
        assertFalse(v.isOpen());
    }

    @Test void nativeInputRoundTrip() throws Exception {
        LayoutView v = layout("a:profile", Files.readString(Path.of(System.getProperty("trellis.root"), "examples/profile.yml"))).open(player);
        v.value("about", "kept");
        v.refresh();
        click(0);
        assertNotNull(screen.edit);
        assertEquals("name", screen.edit.key());
        assertFalse(click(0), "the layout behind the input can't be clicked");
        int shown = screen.shown;
        v.refresh();
        assertEquals(shown, screen.shown, "a refresh doesn't take the input away");
        String key = screen.keys.apply("edit");
        assertTrue(click(key, "Rod \n the Great, longer than sixteen"));
        assertEquals("Rod  the Great, ", v.value("name"));
        assertEquals("kept", v.value("about"));
        assertFalse(click(key, "again"));
        click(0);
        assertTrue(click("cancel"));
        assertEquals("Rod  the Great, ", v.value("name"));
        click(0);
        assertTrue(t.click(player, Key.key(screen.keys.apply("edit")), e -> { throw new IllegalStateException("no text"); }), "a malformed answer");
        assertEquals("Rod  the Great, ", v.value("name"));
    }

    @Test void permissions() {
        LayoutDraft d = layout("a:admin", "permission: a.admin\nbody: [{button: X, emit: x}]");
        assertNull(d.open(player));
        var a = player.addAttachment(MockBukkit.createMockPlugin(), "a.admin", true);
        assertNotNull(d.open(player));
        player.removeAttachment(a);
        assertFalse(click(0), "the permission was taken away meanwhile");
        assertTrue(screen.closed);
    }

    @Test void commandsAreLimited() {
        List<String> ran = new ArrayList<>();
        Settings s = t.settings;
        assertTrue(s.consoleCommand("give Rod emerald 3"));
        for (String bad : List.of("give @a emerald 3", "give Rod emerald 3 4", "op Rod", "give Rod emerald 3\nop Rod", "give Rod x emerald 3", "give  emerald 3")) assertFalse(s.consoleCommand(bad), bad);
        assertTrue(s.function("shop:buy/apple"));
        assertFalse(s.function("other:buy"));
        layout("a:c", "body: [{button: A, console: 'op Rod'}, {button: B, function: 'other:x'}, {button: C, function: 'shop:x run op Rod'}]").open(player);
        click(0); click(1); click(2);
        assertEquals(3, log.stream().filter(l -> l.contains("doesn't allow it")).count(), log.toString());
        assertFalse(player.isOp());
        assertFalse(new Settings(new YamlConfiguration()).consoleCommand("say hi"), "nothing is allowed unless the config says so");
    }

    @Test void limitsAndExpiry() {
        t = trellis("clicks-per-second: 3");
        LayoutView v = layout("a:shop", SHOP).open(player);
        int ok = 0;
        for (int i = 0; i < 50; i++) if (click(1)) ok++;
        assertTrue(ok >= 3 && ok <= 6, "" + ok);
        t.expire(System.currentTimeMillis() + 29 * 60_000L);
        assertTrue(v.isOpen());
        List<Object> why = new ArrayList<>();
        v.page.draft.on(LayoutEvent.Close.class, e -> why.add(e.getReason()));
        t.expire(System.currentTimeMillis() + 31 * 60_000L);
        assertFalse(v.isOpen());
        assertEquals(List.of(LayoutEvent.Close.Reason.EXPIRED), why);
        assertEquals(0, t.openCount());
    }

    @Test void quitReplaceAndFailingHandlers() {
        List<Object> why = new ArrayList<>();
        LayoutDraft d = layout("a:shop", SHOP).on(LayoutEvent.Close.class, e -> why.add(e.getReason())).on(LayoutEvent.Click.class, e -> { throw new IllegalStateException("oops"); });
        d.open(player);
        assertTrue(click(0));
        assertTrue(click(0), "a failing handler doesn't break the dialog");
        d.open(player);
        t.quit(player);
        assertEquals(List.of(LayoutEvent.Close.Reason.REPLACED, LayoutEvent.Close.Reason.QUIT), why);
        assertEquals(0, t.openCount());
    }

    @Test void handlersCanSteer() {
        layout("a:two", "body: [text: Two]");
        LayoutView v = layout("a:shop", "body: [{text: '{{ balance }}'}, {button: A, id: a, emit: x}, {button: B, id: b, emit: x}]")
            .on(LayoutEvent.Open.class, e -> e.getView().data("balance", 5L))
            .on(LayoutEvent.Click.class, e -> e.setCancelled(e.getControlId().equals("b")))
            .on(LayoutEvent.Action.class, e -> { assertEquals("a", e.getControlId()); e.getView().data("balance", 4L).refresh(); e.getView().open(t.layout("a:two")); }).open(player);
        int shown = screen.shown;
        assertEquals("5", ((Prim.Text) screen.frame.prims().get(0)).span().text());
        click(1);
        assertEquals("a:shop", v.id());
        click(0);
        assertEquals("a:two", v.id());
        assertEquals(shown + 2, screen.shown, "one drawing per click");
        v.back();
        assertEquals("4", ((Prim.Text) screen.frame.prims().get(0)).span().text());
    }

    @Test void dataAndItems() {
        t.registerData("online", p -> (long) server.getOnlinePlayers().size());
        t.registerData("broken", p -> { throw new IllegalStateException("no"); });
        t.registerIcons(o -> o instanceof UUID ? "apple" : null);
        t.icons = Icons.parse("apple|item/apple,16,16,1,ffffff,17\nstick|item/stick,16,16,1,ffffff,17\na:ruby|a:item/ruby,16,16,1,ffffff,17");
        ItemStack stick = new ItemStack(Material.STICK, 3);
        layout("a:d", "body: [text: '{{ player.name }} {{ online }}', item: '{{ it }}', icon: '{{ who }}', icon: '{{ mat }}']").data("it", stick).data("who", UUID.randomUUID()).data("mat", Material.APPLE).open(player);
        List<Prim> p = screen.frame.prims();
        assertEquals("Rod 1", ((Prim.Text) p.get(0)).span().text());
        assertEquals(List.of("stick", "apple", "apple"), p.stream().filter(x -> x instanceof Prim.Icon).map(x -> ((Prim.Icon) x).icon().id()).toList());
        assertTrue(p.stream().anyMatch(x -> x instanceof Prim.Text y && y.span().text().equals("3")), "the amount");
        assertTrue(log.toString().contains("'broken'"));
    }

    @Test void withoutThePack() {
        t.hasPack = p -> false;
        layout("a:shop", SHOP).open(player);
        assertTrue(screen.plain);
        PlainView v = PlainView.of(screen.frame);
        assertEquals("Buy", v.buttons().get(0).label());
        assertTrue(click(v.buttons().get(1).action()));
        assertEquals(true, t.view(player).value("on"));
    }

    /** The text sent by the plugin is the same as the one the exporter writes. */
    @Test void paperTextMatchesTheExport() throws Exception {
        Session s = new Session(Layout.parse(Files.readString(Path.of(System.getProperty("trellis.root"), "examples/settings.yml")), new Problems("")), t.host);
        Encoder.Encoded e = s.render().encode();
        var gson = net.kyori.adventure.text.serializer.gson.GsonComponentSerializer.gson();
        var ours = PaperDisplay.text(e, a -> "trellis:t/1/" + a);
        var exported = gson.deserialize(Writer.json(NativeText.component(e, a -> new LinkedHashMap<>(Map.of("action", "custom", "id", "trellis:t/1/" + a)))));
        assertEquals(flat(exported), flat(ours));
        assertTrue(flat(ours).size() > 50);
    }

    static List<String> flat(net.kyori.adventure.text.Component c) {
        List<String> out = new ArrayList<>();
        for (var x : c.children()) if (x instanceof net.kyori.adventure.text.TextComponent t) out.add(t.content() + "|" + t.font() + "|" + t.color() + "|" + (t.shadowColor() == null ? "" : t.shadowColor().value()) + "|" + t.decorations().entrySet().stream().filter(d -> d.getValue() == net.kyori.adventure.text.format.TextDecoration.State.TRUE).toList()
            + "|" + (t.clickEvent() == null ? "" : t.clickEvent().payload() instanceof net.kyori.adventure.text.event.ClickEvent.Payload.Custom p ? p.key() : "?") + "|" + (t.hoverEvent() == null ? "" : "hover"));
        return out;
    }

    @Test void nbt() {
        assertEquals(Map.of("a", 1L, "b", List.of("x'\"", 2.5, true), "c d", List.of(1L, 2L), "e", Map.of()), Snbt.parse("{a: 1b, b: ['x\\'\"', 2.5f, true], \"c d\": [I; 1, 2], e: {}}"));
        for (String bad : List.of("{a", "[1,", "\"x", "{a:1}}", "[".repeat(500))) assertThrows(IllegalArgumentException.class, () -> Snbt.parse(bad), bad);
    }
}
