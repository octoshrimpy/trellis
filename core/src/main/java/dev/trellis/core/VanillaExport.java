package dev.trellis.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a layout into a dialog that Minecraft shows by itself, with only a resource pack. Commands and links
 * to other dialogs keep working; anything that has to remember or decide something needs the plugin, and is
 * named instead of being exported half working.
 */
public final class VanillaExport {
    public enum Level { STATIC, NATIVE, RUNTIME }

    /** @param reasons what needs the plugin; empty unless the level is RUNTIME
     *  @param notes what is different without the plugin
     *  @param dialog the dialog, or null when the plugin is needed */
    public record Result(Level level, List<String> reasons, List<String> notes, Map<String, Object> dialog) {}

    private VanillaExport() {}

    public static Result export(Layout layout, Host host) { return export(layout, host, ""); }

    public static Result export(Layout layout, Host host, String id) {
        Session s = new Session(layout, host, id);
        Frame f = s.render();
        List<String> reasons = new ArrayList<>(), notes = new ArrayList<>();
        for (Problems.Problem p : f.problems()) if (p.error()) reasons.add(p.toString());
        Map<String, Object> on = Values.map(layout.props.get("on"));
        for (String e : on.keySet()) reasons.add("on." + e + ": the layout reacts to an event");

        boolean interactive = false;
        List<Map<String, Object>> events = new ArrayList<>();
        for (Builder.Origin o : s.origins) {
            boolean footer = o.node().path().startsWith("actions");
            Map<String, Object> event = o.actions() == null ? null : event(o, footer, reasons, notes);
            if (o.actions() == null) {
                String r = o.node().path() + ": '" + o.node().type() + "' remembers what the player chose";
                if (!reasons.contains(r)) reasons.add(r);
            }
            if (event != null) interactive = true;
            events.add(event);
        }
        if (uses(layout)) notes.add("Texts with {{ }} keep the values of the example data.");
        if (!reasons.isEmpty()) return new Result(Level.RUNTIME, reasons, notes, null);

        Theme theme = Theme.VANILLA;
        Map<String, Object> d = new LinkedHashMap<>();
        List<Object> buttons = new ArrayList<>();
        Frame.Footer exit = f.exit();
        Map<String, Object> leave = null;
        for (Frame.Footer b : f.footer()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", NativeText.markup(b.label(), theme));
            if (b.tooltip() != null) m.put("tooltip", NativeText.markup(b.tooltip(), theme));
            m.put("width", (long) b.width());
            if (b.action() >= 0 && events.get(b.action()) != null) m.put("action", asAction(events.get(b.action())));
            if (b == exit) leave = m; else buttons.add(m);
        }
        d.put("type", buttons.isEmpty() ? "minecraft:notice" : "minecraft:multi_action");
        d.put("title", NativeText.markup(f.title(), theme));
        d.put("can_close_with_escape", f.escape());
        d.put("pause", f.pause());
        d.put("after_action", "close");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "minecraft:plain_message");
        body.put("contents", NativeText.component(f.encode(), events::get));
        body.put("width", (long) f.width() + NativeText.SLACK);
        d.put("body", List.of(body));
        if (buttons.isEmpty()) { if (leave != null) d.put("action", leave); }
        else {
            d.put("actions", buttons);
            d.put("columns", (long) f.footerColumns());
            if (leave != null) d.put("exit_action", leave);
        }
        return new Result(interactive ? Level.NATIVE : Level.STATIC, reasons, notes, d);
    }

    private static Map<String, Object> event(Builder.Origin o, boolean footer, List<String> reasons, List<String> notes) {
        Map<String, Object> out = null;
        for (Object x : o.actions()) {
            Map<String, Object> a = Values.map(x);
            String kind = a.keySet().iterator().next(), v = Values.text(a.get(kind));
            if (o.actions().size() > 1) { reasons.add(o.node().path() + ": one click runs several actions"); return null; }
            switch (kind) {
                case "command" -> {
                    out = new LinkedHashMap<>(Map.of("action", "run_command"));
                    out.put("command", v);
                    if (!footer) note(notes, "Without the plugin, running a command also closes the dialog, and Minecraft may ask the player to confirm it.");
                }
                case "open" -> { out = new LinkedHashMap<>(Map.of("action", "show_dialog")); out.put("dialog", v); note(notes, "'" + v + "' has to be a dialog in a datapack too."); }
                case "close" -> { if (!footer) reasons.add(o.node().path() + ": only buttons in 'actions' can close a dialog without the plugin"); }
                default -> reasons.add(o.node().path() + ": the action '" + kind + "' runs on the server");
            }
        }
        return out;
    }

    private static void note(List<String> notes, String n) { if (!notes.contains(n)) notes.add(n); }

    /** A click event as the action of a native button: the same, but with "type" as its name. */
    private static Map<String, Object> asAction(Map<String, Object> event) {
        Map<String, Object> m = new LinkedHashMap<>();
        event.forEach((k, v) -> m.put(k.equals("action") ? "type" : k, v));
        return m;
    }

    private static boolean uses(Layout l) { return Writer.json(l.toMap()).contains("{{"); }

    /** A datapack with exported dialogs: id ({@code namespace:path}) to dialog. */
    public static Map<String, byte[]> datapack(Map<String, Map<String, Object>> dialogs) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        out.put("pack.mcmeta", Pack.utf8("{\"pack\":{\"description\":\"Dialogs made with Trellis\",\"min_format\":" + Pack.DATA_FORMAT + ",\"max_format\":" + Pack.DATA_FORMAT + ",\"pack_format\":" + Pack.DATA_FORMAT + "}}"));
        dialogs.forEach((id, d) -> {
            int c = id.indexOf(':');
            out.put("data/" + (c < 0 ? "trellis" : id.substring(0, c)) + "/dialog/" + id.substring(c + 1) + ".json", Pack.utf8(Writer.prettyJson(d)));
        });
        return out;
    }
}
