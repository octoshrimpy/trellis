package dev.trellis.core;

import static dev.trellis.core.LayoutTest.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class SessionTest {
    /** Clicks like the client: the last click area under the pointer that has an action wins. */
    static List<Frame.Effect> clickAt(Session s, int x, int y) {
        int[] hit = {-1};
        Decoder.replay(s.frame().encode(), ICONS, new Decoder.Target() {
            public void rect(int a, int b, int w, int h, int c) {}
            public void glyph(Font.Glyph g, int a, int b, int c, boolean d, boolean e, boolean f) {}
            public void texture(Icons.Layer l, int a, int b, int t) {}
            public void hit(int a, int b, int w, int h, int action, Object t) { if (action >= 0 && x >= a && x < a + w && y >= b && y < b + h) hit[0] = action; }
        });
        List<Frame.Effect> e = s.click(hit[0]);
        s.render();
        return e;
    }

    static List<Frame.Effect> click(Session s, String id) {
        Box b = null;
        for (Frame.Control c : s.frame().controls()) if (c.id().equals(id)) b = c.box();
        if (b == null) b = find(s.frame().root(), id);
        assertNotNull(b, id);
        return clickAt(s, b.x + b.w / 2, b.y + b.h / 2);
    }

    static Session open(String yaml) { Session s = session(yaml); s.render(); return s; }

    @Test void toggleAndEffects() {
        Session s = open("body:\n- {toggle: A, bind: a, default: true}\n- {checkbox: B, id: b, enabled: false}");
        assertEquals(true, s.get("a"));
        assertEquals("[Effect[kind=CHANGE, control=a, name=a, value=false]]", click(s, "a").toString());
        assertEquals(false, s.get("a"));
        assertEquals(List.of(), click(s, "b"));
    }

    @Test void selectOpensChoosesAndKeepsClicksToItself() {
        Session s = open("body:\n- {select: D, bind: d, options: {a: Ay, b: Bee, c: {label: Sea, enabled: false}}, default: a}\n- {toggle: Below, bind: t}\n- {spacer: 60}");
        Box field = s.frame().controls().get(0).box().children.get(1);
        clickAt(s, field.x + 5, field.y + 5);
        assertEquals(false, s.get("t"));
        assertEquals(List.of(), clickAt(s, field.x + 5, field.y + 20 + 14 * 2 + 5)); // disabled option
        assertEquals("a", s.get("d"));
        assertEquals("b", clickAt(s, field.x + 5, field.y + 20 + 14 + 5).get(0).value());
        // open again and click outside, on the toggle: the list closes and the toggle stays
        clickAt(s, field.x + 5, field.y + 5);
        assertEquals(List.of(), clickAt(s, 5, 35));
        assertEquals(false, s.get("t"));
        assertEquals(1, clickAt(s, 5, 35).size());
        assertEquals(true, s.get("t"));
    }

    @Test void longSelectsHavePagesAndOpenUpwards() {
        Session s = open("body:\n- {spacer: 120}\n- {select: '', bind: d, options: [1,2,3,4,5,6,7,8,9,10], rows: 4}");
        Box f = s.frame().controls().get(0).box();
        clickAt(s, 5, f.y + 5);
        assertEquals(140 + 8, s.frame().height());
        int top = f.y - (4 * 14 + 2 + 14) + 1;
        clickAt(s, s.frame().width() - 10, top + 1 + 4 * 14 + 5); // next page
        assertEquals(6L, clickAt(s, 5, top + 1 + 14 + 5).get(0).value());
    }

    @Test void choicesAndNumbers() {
        Session s = open("body:\n- {radio: R, bind: r, options: [x, y]}\n- {segmented: '', bind: g, options: [x, y], default: x}\n- {cycle: '', bind: c, options: [x, y, z], default: z}\n- {stepper: '', bind: n, range: [0, 1], step: 0.5}\n- {slider: '', bind: v, range: [0, 10]}");
        assertEquals("x", click(s, "c").get(0).value());
        Box g = s.frame().controls().stream().filter(c -> c.id().equals("g")).findFirst().get().box();
        assertEquals("y", clickAt(s, g.x + g.w - 5, g.y + 5).get(0).value());
        Box n = s.frame().controls().stream().filter(c -> c.id().equals("n")).findFirst().get().box();
        assertEquals(0.5, clickAt(s, n.x + n.w - 5, n.y + 5).get(0).value());
        assertEquals(1L, clickAt(s, n.x + n.w - 5, n.y + 5).get(0).value());
        assertEquals(List.of(), clickAt(s, n.x + n.w - 5, n.y + 5));
        Box v = s.frame().controls().stream().filter(c -> c.id().equals("v")).findFirst().get().box().children.get(0);
        assertEquals(10L, clickAt(s, v.x + v.w - 3, v.y + 5).get(0).value());
        assertEquals(0L, clickAt(s, v.x + 3, v.y + 5).get(0).value());
    }

    @Test void editsAreCheckedAndKeepEverythingElse() {
        Session s = open("draft: true\nbody:\n- {toggle: A, bind: a}\n- {input: N, bind: n, maxLength: 5}\n- {slider: V, bind: v, range: [0, 10], step: 2}");
        click(s, "a");
        Box b = s.frame().controls().get(1).box();
        var e = clickAt(s, b.x + b.w - 20, b.y + 5);
        assertEquals(Frame.Effect.Kind.EDIT, e.get(0).kind());
        assertEquals(5, s.editing().maxLength());
        assertEquals("abcde", s.finishEdit("ab\ncdefgh\u0007").get(0).value());
        assertEquals(List.of(), s.finishEdit("again"));
        assertEquals(Map.of("a", true, "n", "abcde"), s.pending());
        s.render();
        Box v = s.frame().controls().get(2).box();
        clickAt(s, v.x + v.w - 5, v.y + v.h / 2);
        assertTrue(s.editing().number());
        assertEquals(10L, s.finishEdit("999").get(0).value());
        assertEquals(List.of(), s.finishEdit(null));
    }

    @Test void drafts() {
        Session s = open("state: {a: false}\nbody:\n- {toggle: A, bind: a}\n- {button: Save, id: save, submit: form}\n- {button: No, id: no, cancel: true}");
        assertTrue(s.drafts());
        click(s, "a");
        assertEquals(Map.of("a", true), s.pending());
        var e = click(s, "save");
        assertEquals(Frame.Effect.Kind.SUBMIT, e.get(0).kind());
        assertEquals("form", e.get(0).name());
        assertEquals(Map.of("a", true), e.get(0).value());
        assertEquals(Map.of(), s.pending());
        click(s, "a");
        assertEquals("[CANCEL, CLOSE]", click(s, "no").stream().map(Frame.Effect::kind).toList().toString());
        assertEquals(true, s.get("a"));
    }

    @Test void actionsCarryTypedArguments() {
        Session s = open("data: {item: {id: x, price: 3}}\nstate: {q: 2}\nbody:\n- {button: Buy, id: b, emit: purchase, args: {item: '{{ item.id }}', total: '{{ item.price * q }}', list: ['{{ q }}']}}\n- {button: Set, id: c, on: {click: [{set: {q: '{{ q + 1 }}'}}, {toggle: t}, {open: 'a:b'}, {command: 'say {{ q }}'}]}}");
        assertEquals(Map.of("item", "x", "total", 6L, "list", List.of(2L)), click(s, "b").get(0).value());
        assertEquals("[q=3, t=true, a:b=null, say 3=null]", click(s, "c").stream().map(e -> e.name() + "=" + e.value()).toList().toString());
    }

    @Test void changeActionsDontLoop() {
        Session s = open("on:\n  change: {set: {n: '{{ n + 1 }}'}}\nstate: {n: 0}\nbody:\n- {toggle: A, bind: a}");
        assertTrue(click(s, "a").size() < 60);
    }

    @Test void repeatsKeepTheirOwnState() {
        Session s = open("body:\n- repeat: 3\n  as: i\n  children: [{toggle: 'T{{ i }}'}]");
        var c = s.frame().controls();
        assertEquals(3, c.stream().map(Frame.Control::id).distinct().count());
        click(s, c.get(1).id());
        assertEquals("[false, true, false]", s.frame().controls().stream().map(Frame.Control::value).toList().toString());
    }

    @Test void conditionsComponentsAndSlots() {
        Session s = open("state: {show: false}\ncomponents:\n  box: {params: {title: Hi}, body: [{card: [{text: '{{ title }}', id: t}, {slot: }]}]}\nbody:\n- {text: a, id: a, visible: '{{ show }}'}\n- if: show\n  children: [{text: b, id: b}]\n  else: [{text: c, id: c}]\n- {use: box, title: Yo, children: [{text: in, id: in}]}");
        Box root = s.frame().root();
        assertNull(find(root, "a"));
        assertNull(find(root, "b"));
        assertNotNull(find(root, "c"));
        assertNotNull(find(root, "in"));
        assertEquals("Yo", find(root, "t").text.get(0).text());
    }

    @Test void hostileLayoutsStayBounded() {
        Session s = open("components:\n  a: {params: [], body: [{use: a}]}\nbody:\n- use: a");
        assertTrue(s.frame().problems().toString().contains("uses itself"));
        long t = System.nanoTime();
        s = open("body:\n- repeat: 1000000\n  children: [{repeat: 1000000, children: [{repeat: 1000000, children: [{text: x}]}]}]");
        assertTrue(s.frame().problems().toString().contains("more than 4000"));
        assertTrue(System.nanoTime() - t < 5_000_000_000L);
        StringBuilder b = new StringBuilder("body:\n- ");
        Map<String, Object> m = new LinkedHashMap<>(Map.of("text", "deep"));
        for (int i = 0; i < 55; i++) m = new LinkedHashMap<>(Map.of(i % 2 == 0 ? "row" : "column", List.of(m)));
        t = System.nanoTime();
        open(Writer.json(Map.of("body", List.of(m))));
        assertTrue(System.nanoTime() - t < 2_000_000_000L, "deep nesting is slow");
    }

    @Test void typedTextIsNotMarkup() {
        Session s = open("state: {n: '<red>x'}\nbody:\n- {input: '', bind: n}");
        assertTrue(s.frame().prims().stream().anyMatch(p -> p instanceof Prim.Text t && t.span().text().equals("<red>x")));
    }

    @Test void stylesFollowTheirOrder() {
        Session s = open("styles:\n  text: {color: red, bold: true}\n  loud: {color: green}\nbody:\n- {text: a, id: a}\n- {text: b, style: loud, id: b}\n- {text: c, style: loud, color: '#123456', bold: false, id: c}");
        assertEquals(new Font.Span("a", 0xFF5555, true, false), find(s.frame().root(), "a").text.get(0));
        assertEquals(new Font.Span("b", 0x55FF55, true, false), find(s.frame().root(), "b").text.get(0));
        assertEquals(new Font.Span("c", 0x123456, false, false), find(s.frame().root(), "c").text.get(0));
    }

    /** Pins down what every example looks like. Run gradle test -PupdateFixtures after an intended change and look at the diff. */
    @Test void examplesMatchTheirFixtures() throws Exception {
        Path root = Path.of(System.getProperty("trellis.root")), dir = root.resolve("core/src/test/resources/golden");
        boolean update = Boolean.getBoolean("trellis.update");
        Files.createDirectories(dir);
        try (var files = Files.list(root.resolve("examples"))) {
            for (Path f : files.filter(x -> x.toString().endsWith(".yml")).sorted().toList()) {
                Problems p = new Problems(f.getFileName().toString());
                Layout l = Layout.parse(Files.readString(f), p);
                assertEquals(l.toMap(), Layout.parse(Writer.yaml(l.toMap()), p).toMap(), f.toString());
                assertEquals(l.toMap(), Layout.parse(Writer.prettyJson(l.toMap()), p).toMap(), f.toString());
                Session s = new Session(l, () -> ICONS);
                Frame frame = s.render();
                p.addAll(frame.problems());
                LayoutTest.assertLinesStay(frame.encode());
                assertEquals(List.of(), p.list(), f.toString());
                String got = frame.width() + "x" + frame.height() + "\n" + String.join("\n", frame.prims().stream().map(SessionTest::show).toList()) + "\n";
                Path g = dir.resolve(f.getFileName().toString().replace(".yml", ".txt"));
                if (update) Files.writeString(g, got); else assertEquals(Files.readString(g), got, f.toString());
            }
        }
    }

    static String show(Prim p) {
        String at = p.x() + "," + p.y() + " " + p.w() + "x" + p.h() + " ";
        return switch (p) {
            case Prim.Rect r -> "rect " + at + NativeText.color(r.color());
            case Prim.Text t -> "text " + at + NativeText.color(t.span().color()) + (t.span().bold() ? " bold " : " ") + t.span().text();
            case Prim.Icon i -> "icon " + at + i.icon().id();
            case Prim.Hit h -> "hit " + at + h.action() + (h.tooltip() == null ? "" : " " + h.tooltip());
        };
    }
}
