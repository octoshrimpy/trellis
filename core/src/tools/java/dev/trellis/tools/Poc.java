package dev.trellis.tools;

import dev.trellis.core.*;
import java.nio.file.*;
import java.util.*;

/** Phase 1 proof: two columns, icons, wrapped text, overlap, click areas, tooltips. */
public final class Poc {
    public static void main(String[] a) throws Exception {
        Icons icons = Icons.parse(Files.readString(Path.of("core/src/main/resources/vanilla-icons.txt")));
        Path pack = Path.of(a[0]);
        for (var f : Pack.build(icons, Map.of(), true).entrySet()) {
            Path p = pack.resolve(f.getKey());
            Files.createDirectories(p.getParent());
            Files.write(p, f.getValue());
        }
        String[][] e = {{"bucket", "Critter buckets", "Carry small animals in buckets. Release them without water."}, {"name_tag", "Mob cards", "View mob health, age and equipment."},
            {"experience_bottle", "Drinkable XP", "Bottles drink in half the time."}, {"feather", "Feather compost", "One in ten feathers raises the composter."},
            {"honeycomb", "Uncrafting", "Honeycomb, quartz, honey and wool go back."}, {"egg", "Egg variants", "Cold and warm chickens, by egg."},
            {"oak_planks", "Golem carry", "Copper golems carry your chests around."}, {"lava_bucket", "Cauldron washing", "Wash colour out of wool, beds and candles."}};
        List<Prim> p = new ArrayList<>();
        int w = 360, y = 0;
        for (int i = 0; i < 8; i += 2) {
            int h = 0;
            for (int c = 0; c < 2; c++) {
                int x = c * 184;
                p.add(new Prim.Icon(x, y + 1, icons.get(e[i + c][0])));
                p.add(new Prim.Text(x + 22, y, new Font.Span(e[i + c][1], 0xFFFF55, false, false), true));
                int ty = y + Font.LINE;
                for (var line : Font.wrap(List.of(new Font.Span(e[i + c][2], 0xAAAAAA, false, false)), 154)) { p.add(new Prim.Text(x + 22, ty, line.get(0), true)); ty += Font.LINE; }
                h = Math.max(h, ty - y);
            }
            y += h + 8;
        }
        // exact edges: a 1 px frame around everything, and overlapping boxes with text
        p.add(new Prim.Rect(0, y, w, 1, 0xFF5555));
        p.add(new Prim.Rect(0, y, 1, 60, 0xFF5555)); p.add(new Prim.Rect(w - 1, y, 1, 60, 0xFF5555)); p.add(new Prim.Rect(0, y + 59, w, 1, 0xFF5555));
        int[] col = {0x000000, 0x6F6F6F, 0x3A7D34};
        for (int i = 0; i < 3; i++) {
            int x = 10 + i * 110;
            p.add(new Prim.Rect(x, y + 10, 100, 20, 0)); p.add(new Prim.Rect(x + 1, y + 11, 98, 18, 0xAAAAAA)); p.add(new Prim.Rect(x + 2, y + 12, 97, 17, 0x565656)); p.add(new Prim.Rect(x + 2, y + 12, 96, 16, col[i]));
            p.add(new Prim.Text(x + 20, y + 15, new Font.Span("Button " + i + " gjpÅ", 0xFFFFFF, i == 2, i == 1), true));
            p.add(new Prim.Hit(x, y + 10, 100, 20, i, "Tooltip " + i));
        }
        p.add(new Prim.Text(30, y + 40, new Font.Span("hidden under the box", 0xFFFFFF, false, false), true));
        p.add(new Prim.Icon(60, y + 37, icons.get("apple")));
        p.add(new Prim.Rect(50, y + 34, 90, 20, 0x224466));
        p.add(new Prim.Text(56, y + 39, new Font.Span("On top " + Font.symbol("down") + Font.symbol("heart") + Font.symbol("check") + Font.symbol("ring"), 0x55FFFF, false, false), true));
        for (int i = 0; i < 9; i++) p.add(new Prim.Rect(160 + i * 9, y + 38 + i, 8, 8, 0xFF0000 + i * 28));
        p.add(new Prim.Icon(260, y + 37, icons.get("sprite:hud/heart/full"))); p.add(new Prim.Icon(270, y + 37, icons.get("sprite:hud/heart/half")));
        y += 60;
        Encoder.Encoded enc = Encoder.encode(p, w, y);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("type", "minecraft:multi_action");
        d.put("title", "What's new");
        d.put("after_action", "none");
        d.put("pause", false);
        d.put("body", List.of(Map.of("type", "minecraft:plain_message", "width", (long) (w + 12), "contents",
            NativeText.component(enc, i -> Map.of("action", "run_command", "command", "say clicked " + i)))));
        d.put("actions", List.of(Map.of("label", "Close")));
        String json = Writer.json(d);
        Files.writeString(Path.of(a[1]), json);
        System.out.println("height " + y + ", json " + json.length() + " chars");
    }
}
