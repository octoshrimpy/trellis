package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/** Writes encoded runs as Minecraft's JSON text. */
public final class NativeText {
    private NativeText() {}

    /** @param click the click event for an action number, or null when it has none */
    public static List<Object> component(Encoder.Encoded e, IntFunction<Map<String, Object>> click) {
        List<Object> out = new ArrayList<>();
        out.add("");
        for (int i = 0; i < e.lines().size(); i++) {
            if (i > 0) out.add("\n");
            for (Encoder.Run r : e.lines().get(i)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("text", r.text());
                m.put("font", r.font());
                if (r.color() >= 0) m.put("color", color(r.color()));
                if (!r.shadow()) m.put("shadow_color", 0L);
                if (r.bold()) m.put("bold", true);
                if (r.italic()) m.put("italic", true);
                Map<String, Object> c = r.action() < 0 ? null : click.apply(r.action());
                if (c != null) m.put("click_event", c);
                if (r.tooltip() instanceof String t) m.put("hover_event", Map.of("action", "show_text", "value", t));
                else if (r.tooltip() instanceof Map<?, ?> t) m.put("hover_event", t);
                out.add(m);
            }
        }
        return out;
    }

    public static String color(int rgb) {
        String h = Integer.toHexString(rgb & 0xFFFFFF);
        return "#" + "000000".substring(h.length()) + h;
    }
}
