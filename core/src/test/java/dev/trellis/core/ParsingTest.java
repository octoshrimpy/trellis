package dev.trellis.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class ParsingTest {
    static Object yaml(String s) { return Source.parse(s); }

    @Test void yamlAndJsonGiveTheSame() {
        Object y = yaml("title: Hi\nbody:\n- text: 'it''s'\n  bold: true\n- row:\n    - icon: a:b\n  gap: 4\nn: [1, 2.5, -3, null, \"x\"]\nlong: |-\n  a\n   b\n\n  c\nfold: >-\n  one\n  two\n# note\nempty:\n");
        Object j = yaml("{\"title\":\"Hi\",\"body\":[{\"text\":\"it's\",\"bold\":true},{\"row\":[{\"icon\":\"a:b\"}],\"gap\":4}],\"n\":[1,2.5,-3,null,\"x\"],\"long\":\"a\\n b\\n\\nc\",\"fold\":\"one two\",\"empty\":null}");
        assertEquals(j, y);
    }

    @Test void pairsInFlowLists() {
        assertEquals(yaml("a: [{b: c}, {d: }, e]"), yaml("a: [b: c, d: , e]"));
        assertEquals(yaml("a: [{b: [1]}]"), yaml("a: ['b': [1]]"));
    }

    @Test void keepsTypesAndLines() {
        SMap m = (SMap) yaml("a: 1\nb: '1'\n\nc: yes\nd: 1.0\ne: \"\\u0041\"\nf: 10:30\ng: a # comment\nh: a#b");
        assertEquals(List.of(1L, "1", "yes", 1.0, "A", "10:30", "a", "a#b"), new ArrayList<>(m.values()));
        assertEquals(4, m.lineOf("c"));
    }

    @Test void errorsNameTheLine() {
        for (String[] c : new String[][] {{"a: 1\na: 2", "2"}, {"a:\n   b: 1\n  c: 2", "3"}, {"a: [1, 2", "1"}, {"a: \"x", "1"}, {"a: &x 1", "1"}, {"a: *x", "1"}, {"\tb: 1", "1"}, {"a: 1\nnonsense", "2"}, {"{\"a\":1} x", "1"}, {"a: !!java x", "1"}}) {
            var e = assertThrows(Source.ParseException.class, () -> yaml(c[0]), c[0]);
            assertEquals(Integer.parseInt(c[1]), e.line, c[0]);
        }
    }

    @Test void hostileFilesFailCleanly() {
        assertThrows(Source.ParseException.class, () -> yaml("[".repeat(50_000)));
        assertThrows(Source.ParseException.class, () -> yaml("- ".repeat(50_000) + "a"));
        assertThrows(Source.ParseException.class, () -> yaml("a".repeat(Source.MAX_LENGTH + 1)));
        Random r = new Random(1);
        String chars = "ab:- \n{}[]\"'#|>,\\&1\t";
        for (int i = 0; i < 20_000; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(30); k >= 0; k--) b.append(chars.charAt(r.nextInt(chars.length())));
            try { yaml(b.toString()); } catch (Source.ParseException ok) { /* the only exception allowed */ }
        }
    }

    @Test void writersRoundTrip() {
        Random r = new Random(2);
        for (int i = 0; i < 3000; i++) {
            Object v = random(r, 0);
            if (!(v instanceof Map<?, ?> m) || m.isEmpty()) continue;
            assertEquals(v, yaml(Writer.json(v)));
            assertEquals(v, yaml(Writer.prettyJson(v)));
            assertEquals(v, yaml(Writer.yaml(v)), () -> Writer.yaml(v));
        }
    }

    static Object random(Random r, int d) {
        String[] s = {"", "a", "true", "1", "null", "- x", "a: b", "# c", " pad ", "l\nm", "\"q\"", "it's", "{{ a }}", "\uE200", "é", "~", "x #y", "[1]", "0x1", "1e5", "-", "a,b"};
        return switch (d > 3 ? 2 + r.nextInt(4) : r.nextInt(6)) {
            case 0 -> { Map<String, Object> m = new LinkedHashMap<>(); for (int i = r.nextInt(4); i > 0; i--) m.put(s[r.nextInt(s.length)], random(r, d + 1)); yield m; }
            case 1 -> { List<Object> l = new ArrayList<>(); for (int i = r.nextInt(4); i > 0; i--) l.add(random(r, d + 1)); yield l; }
            case 2 -> (long) r.nextInt(100) - 50;
            case 3 -> r.nextInt(100) / 8.0 + 0.0625;
            case 4 -> r.nextBoolean() ? null : (Object) r.nextBoolean();
            default -> s[r.nextInt(s.length)];
        };
    }

    static Object eval(String e, Map<String, Object> m) {
        return Expr.template(e, n -> m.containsKey(n) ? m.get(n) : Expr.Scope.MISSING, new ArrayList<>());
    }

    @Test void expressions() {
        Map<String, Object> m = Map.of("a", 7L, "s", "x", "t", true, "o", Map.of("k", 2.5, "l", List.of(10L, 20L)), "i", 1L, "n", "12");
        Object[][] c = {{"{{ a }}", 7L}, {"{{a}}!", "7!"}, {"{{ a / 2 }}", 3.5}, {"{{ a * 2 + 1 }}", 15L}, {"{{ (a + 1) % 3 }}", 2L}, {"{{ -a }}", -7L},
            {"{{ o.l[i] }}", 20L}, {"{{ o.l.size }}", 2L}, {"{{ o['k'] }}", 2.5}, {"{{ t ? 'yes' : 'no' }}", "yes"}, {"{{ not t }}", false}, {"{{ !t || a > 5 }}", true},
            {"{{ t and s == 'x' }}", true}, {"{{ a != 7 }}", false}, {"{{ 'a' + a }}", "a7"}, {"{{ a >= 7 }}", true}, {"{{ a / 0 }}", 0L}, {"{{ '}}' }}", "}}"}, {"{{ missing }}", null},
            {"{{ missing.x.y }}", null}, {"{{ n + 1 }}", "121"}, {"{{ n * 1 }}", 12L}, {"plain", "plain"}, {"{{ t }}{{ a }}", "true7"}, {"{{ missing || 'none' }}", "none"}, {"{{ ordinary }}", null}};
        for (Object[] x : c) assertEquals(x[1], eval((String) x[0], m), (String) x[0]);
    }

    @Test void expressionsCantDoMore() {
        for (String e : new String[] {"{{ a( }}", "{{ a() }}", "{{ new X }}", "{{ a = 1 }}", "{{ }}", "{{ a", "{{ a.b() }}", "{{ 'x }}", "{{ " + "(".repeat(100) + " }}", "{{ " + "1+".repeat(400) + "1 }}", "{{ 1..2 }}"})
            assertThrows(Expr.ExprException.class, () -> eval(e, Map.of("a", 1L)), e);
        // property access reads maps and lists only, never Java objects
        assertNull(eval("{{ a.class }}", Map.of("a", new Object())));
    }

    @Test void shorthandBecomesOneForm() {
        Problems p = new Problems("t");
        Layout a = Layout.parse("body:\n- Hello\n- button: Buy\n  emit: purchase\n  args: {n: 1}\n- button: X\n  on: {click: close}", p);
        Layout b = Layout.parse("{\"body\":[{\"type\":\"text\",\"text\":\"Hello\"},{\"type\":\"button\",\"label\":\"Buy\",\"on\":{\"click\":[{\"emit\":\"purchase\",\"args\":{\"n\":1}}]}},{\"button\":\"X\",\"close\":true}]}", p);
        assertEquals(List.of(), p.list());
        assertEquals(a.toMap(), b.toMap());
        assertEquals(a.toMap(), Layout.read(a.toMap(), p).toMap());
    }

    @Test void diagnosticsSayWhatAndWhere() {
        Problems p = new Problems("shop.yml");
        Layout.parse("title: x\nwidht: 3\nbody:\n- buton: Hi\n- text: a\n  colour: red\n- row: []\n  gap: big\n- button: x\n  on: {klick: close}\n- button: y\n  on: {click: {opn: a}}\n- text: '{{ a b }}'\n- slider: x\n  range: 3", p);
        String all = String.join("\n", p.list().stream().map(Object::toString).toList());
        for (String want : new String[] {"shop.yml:2 widht: unknown layout property 'widht'; did you mean 'width'?", "shop.yml:4 body[0]: unknown component 'buton'; did you mean 'button'?",
            "shop.yml:6 body[1]: unknown property 'colour'; did you mean 'color'? on 'text'", "shop.yml:8 body[2].gap: expected a whole number, not 'big'", "unknown event 'klick'; did you mean 'click'?",
            "unknown action 'opn'; did you mean 'open'?", "shop.yml:13 body[5].text: unexpected 'b '", "shop.yml:15 body[6].range: expected two numbers, such as [0, 10], not '3'"})
            assertTrue(all.contains(want), want + "\n---\n" + all);
    }
}
