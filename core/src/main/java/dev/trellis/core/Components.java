package dev.trellis.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every component and property a layout may use. Validation, the JSON Schema, the reference docs and the
 * studio's property panel are all made from this one table.
 */
public final class Components {
    private Components() {}

    public enum Kind { TEXT, INT, NUMBER, BOOL, COLOR, SIZE, INSETS, ITEM, CHOICE, OPTIONS, LIST, KEY, EXPR, STYLE, RANGE, NODES, ANY }

    public record Prop(String name, Kind kind, Object def, List<String> choices, String doc) {}

    /** @param main the property that the component's own name sets, as in {@code button: Save}; "children" for containers */
    public record Comp(String name, String group, String main, boolean children, boolean control, Map<String, Prop> props, String doc) {}

    public static final Map<String, Prop> SHARED = new LinkedHashMap<>();
    private static final Map<String, Comp> ALL = new LinkedHashMap<>();
    /** Actions a button or an event can run, with what their value means. */
    public static final Map<String, String> ACTIONS = new LinkedHashMap<>();
    public static final Map<String, Prop> LAYOUT = new LinkedHashMap<>();

    private static Prop p(String name, String kind, Object def, String doc) {
        if (kind.startsWith("=")) return new Prop(name, Kind.CHOICE, def, Arrays.asList(kind.substring(1).split(" ")), doc);
        return new Prop(name, Kind.valueOf(kind.toUpperCase()), def, List.of(), doc);
    }

    private static void comp(String name, String group, String main, String flags, String doc, Prop... props) {
        Map<String, Prop> m = new LinkedHashMap<>();
        for (Prop x : props) m.put(x.name, x);
        ALL.put(name, new Comp(name, group, main, flags.contains("c"), flags.contains("i"), m, doc));
    }

    static {
        for (Prop x : new Prop[] {
            p("id", "key", null, "Name of this component. Events report it, and servers can read and change the control by it."),
            p("style", "style", null, "One named style, or a list of them."),
            p("visible", "bool", true, "Whether the component is there at all."),
            p("enabled", "bool", true, "Whether the component reacts to clicks."),
            p("tooltip", "text", null, "Text shown while the mouse is over the component."),
            p("width", "size", "auto", "Pixels, `auto`, `fill` or a percentage such as `50%`."),
            p("height", "size", "auto", "Pixels, `auto` or `fill`."),
            p("minWidth", "int", null, "Smallest width in pixels."), p("maxWidth", "int", null, "Largest width in pixels."),
            p("minHeight", "int", null, "Smallest height in pixels."), p("maxHeight", "int", null, "Largest height in pixels."),
            p("padding", "insets", 0L, "Space inside the component: one number, `[vertical, horizontal]` or `[top, right, bottom, left]`."),
            p("margin", "insets", 0L, "Space around the component, written like padding."),
            p("gap", "int", null, "Space between children."),
            p("align", "=start center end stretch", null, "Position across the direction of the container. On text: which side lines stick to."),
            p("justify", "=start center end between", "start", "Position along the direction of the container."),
            p("grow", "number", null, "Share of the free space this component takes."),
            p("shrink", "bool", null, "Whether the component may get smaller than it wants to be."),
            p("background", "color", null, "Fill color."), p("border", "color", null, "Color of a 1 px frame."),
            p("columnSpan", "int", 1L, "Grid columns this component covers."), p("rowSpan", "int", 1L, "Grid rows this component covers."),
            p("x", "int", 0L, "Distance from the left of a canvas."), p("y", "int", 0L, "Distance from the top of a canvas."),
            p("on", "any", null, "Actions per event: `click` or `change`."),
        }) SHARED.put(x.name, x);

        String[][] a = {{"close", "Closes the dialog."}, {"back", "Returns to the layout before this one, or closes."}, {"open", "Opens another layout by its id."},
            {"set", "Sets values: a map of value names to new values."}, {"toggle", "Turns a true/false value around."},
            {"emit", "Sends a named event with `args` to the server's handlers."}, {"submit", "Commits the draft values and sends a submit event."},
            {"cancel", "Drops the draft values, sends a cancel event and closes."}, {"command", "Runs a command as the player."},
            {"console", "Runs a command as the console; the server's config has to allow it."}, {"function", "Runs a datapack function as the player, with `args` as its macro arguments; the server's config has to allow it."},
            {"refresh", "Draws the dialog again with current data."}};
        for (String[] x : a) ACTIONS.put(x[0], x[1]);

        Prop color = p("color", "color", null, "Text color."), bold = p("bold", "bool", false, "Bold text."), italic = p("italic", "bool", false, "Italic text.");
        Prop lines = p("maxLines", "int", null, "Cuts the text after this many lines, with an ellipsis.");
        Prop bind = p("bind", "key", null, "Name of the value this control shows and changes.");
        Prop label = p("label", "text", null, "Text next to the control.");
        Prop options = p("options", "options", null, "A list of values, or a map of values to labels. A label can also be `{label: …, enabled: …}`.");
        Prop range = p("range", "range", null, "Smallest and largest value, such as `[0, 10]`."), step = p("step", "number", 1L, "Distance between values.");

        comp("text", "display", "text", "", "Text that wraps at the available width. `<yellow>`, `<#ff8800>`, `<b>`, `<i>` and their closing tags style parts of it.", p("text", "text", "", "The text."), color, bold, italic, lines);
        comp("heading", "display", "text", "", "A title line.", p("text", "text", "", "The text."), color, bold, italic, lines);
        comp("paragraph", "display", "text", "", "Longer, quieter text.", p("text", "text", "", "The text."), color, bold, italic, lines);
        comp("icon", "display", "icon", "", "A flat 16 px picture of an item or block, or a small game sprite such as `sprite:hud/heart/full`.", p("icon", "item", null, "Item id, sprite id, or a server's own picture."), p("size", "=16", "16", "Icons are always 16 px; game sprites keep their own size."));
        comp("image", "display", "image", "", "A picture from the server's `images` folder, at its own size.", p("image", "item", null, "Picture id."));
        comp("item", "display", "item", "", "An item with its amount and, when the server knows it, its real tooltip.", p("item", "item", null, "Item id or item."), p("count", "int", null, "Amount shown on the item."), p("slot", "bool", false, "Draws an inventory slot behind it."));
        comp("symbol", "display", "symbol", "", "One of the small widget symbols.", p("symbol", "=" + FontData.SYMBOLS, null, "Symbol name."), color);
        comp("entry", "display", "heading", "", "An icon with a heading and a description next to it.", p("heading", "text", "", "The heading."), p("icon", "item", null, "Icon on the left."), p("text", "text", null, "The description."));
        comp("divider", "display", "label", "", "A thin line, with an optional label.", p("label", "text", null, "Text in the line."), color, p("vertical", "bool", false, "Draws the line from top to bottom."));
        comp("spacer", "display", "size", "", "Empty space: a number of pixels, or whatever is left.", p("size", "int", null, "Pixels; without it the spacer takes the free space."));
        comp("badge", "display", "text", "", "A short label on a colored background.", p("text", "text", "", "The text."), color);
        comp("progress", "display", "value", "", "A bar that fills up.", p("value", "number", 0L, "Current value."), p("max", "number", 100L, "Value of a full bar."), p("label", "text", null, "Text on the bar."), color);
        comp("meter", "display", "value", "", "A row of icons, like hearts.", p("value", "number", 0L, "Current value."), p("max", "number", 10L, "Number of icons."), p("icon", "item", "sprite:hud/heart/full", "A filled place."), p("half", "item", "sprite:hud/heart/half", "A half filled place."), p("empty", "item", "sprite:hud/heart/container", "An empty place."));

        comp("row", "layout", "children", "c", "Children next to each other.");
        comp("column", "layout", "children", "c", "Children below each other.");
        comp("grid", "layout", "columns", "c", "Children in columns, filled row by row.", p("columns", "any", 2L, "Number of equal columns, or a list of widths such as `[100, fill, auto]`."));
        comp("stack", "layout", "children", "c", "Children on top of each other; later ones are in front.");
        comp("wrap", "layout", "children", "c", "Children next to each other, continuing on a new line when there is no room.");
        comp("canvas", "layout", "children", "c", "Children at exact `x` and `y` positions.");
        comp("panel", "layout", "title", "c", "A framed area with an optional title.", p("title", "text", null, "Title at the top."));
        comp("card", "layout", "children", "c", "A small framed area for one thing in a list or grid. Runs `on.click` when it has one.");

        comp("button", "control", "label", "ci", "Runs an action. Children replace the label.", label, p("icon", "item", null, "Icon before the label."), p("selected", "bool", false, "Draws the button as the active one."), color);
        comp("toggle", "control", "label", "i", "An on/off switch.", label, bind, p("default", "bool", false, "Value before anything is set."));
        comp("checkbox", "control", "label", "i", "A box to tick.", label, bind, p("default", "bool", false, "Value before anything is set."));
        comp("select", "control", "label", "i", "A dropdown list.", label, bind, options, p("default", "any", null, "Value before anything is set."), p("rows", "int", 6L, "Options shown at once; longer lists get pages."), p("placeholder", "text", "Choose…", "Shown while nothing is chosen."));
        comp("cycle", "control", "label", "i", "A button that steps through its options.", label, bind, options, p("default", "any", null, "Value before anything is set."));
        comp("radio", "control", "label", "i", "All options below each other; one can be chosen.", label, bind, options, p("default", "any", null, "Value before anything is set."));
        comp("segmented", "control", "label", "i", "All options next to each other; one can be chosen.", label, bind, options, p("default", "any", null, "Value before anything is set."));
        comp("slider", "control", "label", "i", "Click a place on the track to choose a number. Clicking the number opens Minecraft's own slider, which can be dragged.", label, bind, range, step, p("default", "number", null, "Value before anything is set."));
        comp("stepper", "control", "label", "i", "A number with − and + buttons.", label, bind, range, step, p("default", "number", null, "Value before anything is set."));
        comp("input", "control", "label", "i", "A line of text. Clicking it opens Minecraft's own text field.", label, bind, p("default", "text", "", "Value before anything is set."), p("placeholder", "text", "", "Shown while it is empty."), p("maxLength", "int", 100L, "Most characters allowed."));
        comp("textarea", "control", "label", "i", "Several lines of text, edited in Minecraft's own text field.", label, bind, p("default", "text", "", "Value before anything is set."), p("placeholder", "text", "", "Shown while it is empty."), p("maxLength", "int", 500L, "Most characters allowed."), p("lines", "int", 3L, "Lines shown."));

        comp("tabs", "navigation", "children", "ci", "Shows one `tab` at a time.", bind);
        comp("tab", "navigation", "label", "c", "One page of `tabs`.", label, p("icon", "item", null, "Icon on the tab."));
        comp("list", "navigation", "list", "ci", "Repeats its children for every element, split into pages.", p("list", "expr", null, "The list to show."), p("as", "key", "item", "Name of the current element inside the children."), p("rows", "int", 5L, "Elements per page."), p("empty", "text", null, "Text shown when the list is empty."));
        comp("pagination", "navigation", "pages", "i", "Buttons to move between pages.", p("pages", "int", 1L, "Number of pages."), bind);
        comp("breadcrumbs", "navigation", "items", "i", "A path such as `Home > Shop`. An element with `open` can be clicked.", p("items", "list", null, "Texts, or `{label: …, open: …}`."));
        comp("back", "navigation", "label", "i", "A button that returns to the previous layout.", p("label", "text", "Back", "Text on the button."));
        comp("close", "navigation", "label", "i", "A button that closes the dialog.", p("label", "text", "Close", "Text on the button."));

        comp("repeat", "advanced", "repeat", "c", "Repeats its children for every element of a list, or a number of times.", p("repeat", "expr", null, "The list or number."), p("as", "key", "item", "Name of the current element; `<name>_index` counts from 0."));
        comp("if", "advanced", "condition", "c", "Shows its children only when a condition holds.", p("condition", "expr", null, "The condition."), p("else", "nodes", null, "Children shown otherwise."));
        comp("use", "advanced", "component", "c", "Inserts a reusable component. Every other property is one of its parameters.", p("component", "key", null, "Component name, or `namespace:name`."));
        comp("slot", "advanced", "name", "", "Inside a reusable component: the place for the children given by `use`.", p("name", "key", null, "Not used."));

        for (Prop x : new Prop[] {
            p("title", "text", "", "Title at the top of the screen."), p("width", "int", 320L, "Width in pixels."), p("gap", "int", 8L, "Space between the parts of the body."),
            p("body", "nodes", null, "The components."), p("actions", "nodes", null, "Buttons at the bottom, drawn by Minecraft itself. A button without an action closes the dialog."),
            p("actionColumns", "int", 2L, "Most buttons next to each other at the bottom."),
            p("theme", "key", "vanilla", "Theme name."), p("tokens", "any", null, "Changes to the theme's tokens."), p("styles", "any", null, "Named styles. A style named like a component applies to all of them."),
            p("state", "any", null, "Starting values for `bind`."), p("data", "any", null, "Example data, used until the server gives its own."),
            p("sources", "any", null, "Data the server looks up before every redraw: a map of names to `score <objective>` or `storage <id> <path>`."),
            p("components", "any", null, "Reusable components of this layout."),
            p("draft", "bool", null, "Whether changes wait for a submit. Without it: yes when the layout has a submit action."),
            p("escape", "bool", true, "Whether Escape closes the dialog. If so and no bottom button leaves the dialog, a Close button is added, because only a button can tell the server about Escape."), p("pause", "bool", false, "Whether the dialog pauses a singleplayer game."),
            p("permission", "key", null, "Permission a player needs to open the layout and to use it."),
            p("on", "any", null, "Actions per event: `open`, `close`, `submit`, `cancel` or `change`."),
        }) LAYOUT.put(x.name, x);
    }

    public static Comp get(String name) { return ALL.get(name); }

    public static List<Comp> all() { return new ArrayList<>(ALL.values()); }

    /** The closest known name, for "did you mean". */
    public static String closest(String wrong, Iterable<String> names) {
        String best = null;
        int limit = Math.max(2, wrong.length() / 3) + 1;
        for (String n : names) {
            int d = distance(wrong.toLowerCase(), n.toLowerCase());
            if (d < limit) { limit = d; best = n; }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diag = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int t = Math.min(Math.min(row[j], row[j - 1]) + 1, diag + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diag = row[j];
                row[j] = t;
            }
        }
        return row[b.length()];
    }
}
