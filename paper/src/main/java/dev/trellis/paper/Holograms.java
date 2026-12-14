package dev.trellis.paper;

import dev.trellis.core.*;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Layouts in the world, at most one per player. Each sheet is a text display; behind them is a slab of concrete, and
 * every button has four sides that grow out of that when it comes forward. Only the player who opened it can use it.
 */
final class Holograms {
    /** Blocks per pixel of a text display, and between two sheets. */
    private static final float PIXEL = 0.025f, GAP = 0.004f;
    /** The size layouts have when nothing else is asked for. */
    static final double SCALE = 0.23;
    /** How far a button comes forward, in blocks at scale 1, and how many ticks that takes. */
    private static final float POP = 0.134f;
    private static final int POP_TICKS = 3;
    /** Ticks a button takes to go in when it's clicked, and ticks until it comes out again. */
    private static final int PRESS_TICKS = 1, HOLD_TICKS = 3;
    /** Size of the box around a player's head that catches their clicks. */
    private static final float CATCH = 1.5f;
    /** Ticks a layout takes to turn to its player, and how far (in pixels) beside it they must look to have looked away. */
    private static final int TURN_TICKS = 5, EDGE = 12;
    /** How far the slab behind a layout sticks out on each side, and how thick it is, in pixels. */
    private static final int RIM = 4, THICK = 6;
    /** Ticks without looking at a layout after which one that was looked at closes, and one that never was. */
    private static final int AWAY_SEEN = 10, AWAY_NEVER = 60;
    private static final int PADDING = 8, DISTANCE = 3, REACH = 8, BUTTON = 20;

    private record Part(org.bukkit.entity.Display display, Supplier<Transformation> place) {}

    /** A face of a box, as the background of a text display. The shades are ours; the client draws text without any. */
    enum Side {
        LEFT(0, -90, 0.9f), RIGHT(0, 90, 0.9f), TOP(-90, 0, 1.15f), BOTTOM(90, 0, 0.75f);

        /** Where the background of a single space lies, in pixels. */
        static final float X = -2, W = 5, Y = 0, H = 10;
        final Quaternionf turn;
        final float light;

        Side(float x, float y, float light) {
            turn = new Quaternionf().rotationXYZ((float) Math.toRadians(x), (float) Math.toRadians(y), 0);
            this.light = light;
        }

        Transformation of(Transformation box) {
            Vector3f size = box.getScale(), middle = box.getTranslation(), out = turn.transform(new Vector3f(0, 0, 1));
            boolean upright = this == LEFT || this == RIGHT;
            Vector3f scale = new Vector3f((upright ? size.z : size.x) / (W * PIXEL), (upright ? size.y : size.z) / (H * PIXEL), 1);
            Vector3f off = turn.transform(new Vector3f((X + W / 2) * PIXEL * scale.x, (Y + H / 2) * PIXEL * scale.y, 0));
            return new Transformation(new Vector3f(out).mul(size).mul(0.5f).add(middle).sub(off), new Quaternionf(turn), scale, new Quaternionf());
        }

        Color shade(int rgb) {
            return Color.fromARGB(255, part(rgb >> 16), part(rgb >> 8), part(rgb));
        }

        private int part(int c) { return Math.min(255, Math.round((c & 255) * light)); }
    }

    /** Shows one player's layouts in the world, and only what needs Minecraft's own input as a dialog. */
    final class Panel implements Display {
        private final Display dialog;
        private final float scale;
        /** Where the middle goes, or null for in front of the player; and whether it closes when looked away from. */
        private final Location where;
        private final boolean dismiss;
        private boolean dialogOpen;

        Panel(Display dialog, float scale, Location where, boolean dismiss) { this.dialog = dialog; this.scale = scale; this.where = where; this.dismiss = dismiss; }

        @Override public void show(Player p, Frame f, Function<Object, String> keys, boolean plain) {
            if (plain) { // without the fonts there is nothing to see
                remove(p.getUniqueId());
                dialog.show(p, f, keys, true);
                dialogOpen = true;
                return;
            }
            closeDialog(p);
            Hologram g = shown.get(p.getUniqueId());
            if (g == null || !g.at.getWorld().equals(p.getWorld()) || !g.slab.isValid()) {
                remove(p.getUniqueId());
                shown.put(p.getUniqueId(), g = new Hologram(p, scale, where));
            }
            g.dismiss = dismiss;
            g.draw(f, keys);
        }

        @Override public void edit(Player p, Frame.Edit e, String title, Function<Object, String> keys) { dialog.edit(p, e, title, keys); dialogOpen = true; busy(p, true); }
        @Override public void close(Player p) { closeDialog(p); remove(p.getUniqueId()); }
        @Override public Object tooltip(ItemStack item) { return dialog.tooltip(item); }

        private void closeDialog(Player p) {
            if (dialogOpen) dialog.close(p);
            dialogOpen = false;
            busy(p, false);
        }

        /** While Minecraft's own input is open, the player isn't expected to look at the layout. */
        private void busy(Player p, boolean on) {
            Hologram g = shown.get(p.getUniqueId());
            if (g != null) { g.busy = on; g.away = 0; }
        }
    }

    private static final class Hologram {
        final Location at;
        final float scale;
        /** Where the player stood, and the height the middle has unless the layout would reach into the ground. */
        final double ground, level;
        /** Displays are kept when the layout is drawn again, so that nothing blinks. */
        final List<TextDisplay> sheets = new ArrayList<>(), faces = new ArrayList<>();
        final ItemDisplay slab;
        final List<Part> parts = new ArrayList<>();
        /**
         * Text displays can't be clicked, and a click would go to what is behind them. The client always picks a box
         * that its player is inside of, so this one is around their head while they point at the layout.
         */
        final Interaction catcher;
        long lastClick;
        boolean looking;
        /** Closes when looked away from; whether it has been looked at; for how many ticks it hasn't been; and Minecraft's own input is open. */
        boolean dismiss, seen, busy;
        int away;

        Function<Object, String> keys;
        List<Prim> prims = List.of();
        /** Of the layout. {@code height} is that of the sheets, which are a little taller. */
        int width, tall, height;
        /** What a click beside an open list does, or -1. */
        int beside = -1;
        /** The buttons that come forward. */
        List<Prim.Hit> hovered = List.of();
        /** The button that is in because of a click, or null; for how many ticks it stays in; and what it does. */
        Prim.Hit pressed;
        int hold;
        String pending;

        Hologram(Player p, float scale, Location where) {
            this.scale = scale;
            if (where != null && where.getWorld().equals(p.getWorld())) {
                at = where.clone();
                at.setDirection(p.getEyeLocation().toVector().subtract(at.toVector())); // turned to the player
                at.setPitch(0);
            } else {
                at = p.getEyeLocation();
                at.setPitch(0);
                at.add(at.getDirection().multiply(DISTANCE));
                at.setYaw(at.getYaw() + 180);
            }
            ground = p.getLocation().getY();
            level = at.getY();
            slab = at.getWorld().spawn(at, ItemDisplay.class, d -> {
                common(d);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE); // a cube around the middle
            });
            catcher = at.getWorld().spawn(p.getEyeLocation(), Interaction.class, e -> {
                e.setPersistent(false);
                e.setVisibleByDefault(false); // others can still hit the player
                e.setResponsive(true); // the arm swings
                e.setInteractionWidth(0);
                e.setInteractionHeight(0);
            });
            p.showEntity(JavaPlugin.getProvidingPlugin(Holograms.class), catcher);
        }

        void draw(Frame f, Function<Object, String> keys) {
            this.keys = keys;
            int oldWidth = width, oldTall = tall;
            build(f);
            if (width != oldWidth || tall != oldTall) hovered = List.of();
            hovered = hovered.stream().map(this::again).filter(Objects::nonNull).toList();
            pressed = pressed == null ? null : again(pressed);

            float px = PIXEL * scale;
            double y = Math.max(level, ground + (tall / 2.0 + RIM) * px + 0.05);
            if (y != at.getY()) {
                at.setY(y);
                for (Part x : parts) x.display.teleport(at);
                if (parts.isEmpty()) slab.teleport(at);
            }
            parts.clear();
            Map<Integer, Integer> buttons = new TreeMap<>(); // and the depth of their back sheets
            int n = 0;
            for (Encoder.Sheet s : Encoder.sheets(prims, width, tall)) {
                height = s.text().height();
                if (s.group() >= 0) buttons.merge(s.group(), s.depth(), Math::min);
                TextDisplay d = text(sheets, n++);
                d.text(PaperDisplay.text(s.text(), k -> "trellis:none"));
                part(d, () -> sheet(s));
            }
            trim(sheets, n);
            n = 0;
            for (var b : buttons.entrySet()) {
                Prim.Hit h = (Prim.Hit) prims.get(b.getKey());
                int color = Encoder.face(prims, h);
                for (Side side : Side.values()) {
                    TextDisplay d = text(faces, n++);
                    d.text(Component.text(" ")); // only its background is seen
                    d.setBackgroundColor(side.shade(color));
                    // from inside the slab to the button; always reaching it, so that they keep up when it moves
                    part(d, () -> side.of(box(h.x(), h.y(), h.w(), h.h(), -GAP - THICK * px / 2, front(b.getKey(), b.getValue()))));
                }
            }
            trim(faces, n);
            slab.setItemStack(new ItemStack(concrete(f.border() < 0 ? 0x3F3F46 : f.border())));
            part(slab, () -> box(-RIM, -RIM, width + 2 * RIM, tall + 2 * RIM, -GAP - THICK * px, -GAP));
        }

        private void part(org.bukkit.entity.Display d, Supplier<Transformation> place) {
            d.setTransformation(place.get());
            parts.add(new Part(d, place));
        }

        private TextDisplay text(List<TextDisplay> pool, int i) {
            if (i == pool.size()) pool.add(at.getWorld().spawn(at, TextDisplay.class, d -> {
                common(d);
                d.setLineWidth(10_000);
                d.setShadowed(true); // runs without a shadow turn it off themselves
                d.setBackgroundColor(Color.fromARGB(0));
            }));
            return pool.get(i);
        }

        private static void trim(List<TextDisplay> pool, int n) {
            while (pool.size() > n) pool.removeLast().remove();
        }

        /** The same button in the new drawing. */
        private Prim.Hit again(Prim.Hit old) {
            for (Prim x : prims) if (x instanceof Prim.Hit h && h.x() == old.x() && h.y() == old.y() && h.w() == old.w() && h.h() == old.h() && h.action() >= 0) return h;
            return null;
        }

        /** The layout with its title, and with the buttons below it that a dialog leaves to the client. */
        private void build(Frame f) {
            int top = PADDING + Font.LINE + 6, columns = Math.max(1, f.footerColumns()), rows = (f.footer().size() + columns - 1) / columns;
            width = f.width() + 2 * PADDING;
            tall = f.height() + top + PADDING + rows * (BUTTON + 4);
            prims = new ArrayList<>();
            beside = -1;
            prims.add(new Prim.Rect(0, 0, width, tall, f.border() < 0 ? 0x3F3F46 : f.border()));
            prims.add(new Prim.Rect(1, 1, width - 2, tall - 2, f.background() < 0 ? 0x18181B : f.background()));
            label(f.title(), PADDING, PADDING, f.width(), true, false);
            for (Prim x : f.prims()) {
                if (x instanceof Prim.Hit h && h.action() >= 0 && h.x() <= 0 && h.y() <= 0 && h.w() >= f.width() && h.h() >= f.height()) {
                    // behind an open list: it closes the list, and keeps clicks from everything drawn before
                    prims.removeIf(o -> o instanceof Prim.Hit);
                    beside = h.action();
                } else prims.add(x.moved(PADDING, top));
            }
            for (int i = 0; i < f.footer().size(); i++) {
                Frame.Footer b = f.footer().get(i);
                int row = i / columns, in = Math.min(columns, f.footer().size() - row * columns), w = Math.min(b.width(), (f.width() - (in - 1) * 4) / in);
                int x = (width - in * (w + 4) + 4) / 2 + i % columns * (w + 4), y = top + f.height() + 4 + row * (BUTTON + 4);
                boolean on = b.action() >= 0;
                prims.add(new Prim.Rect(x, y, w, BUTTON, Theme.VANILLA.color(on ? "buttonBorder" : "disabledBorder")));
                if (on) {
                    prims.add(new Prim.Rect(x + 1, y + 1, w - 2, BUTTON - 2, Theme.VANILLA.color("buttonLight")));
                    prims.add(new Prim.Rect(x + 2, y + 2, w - 3, BUTTON - 3, Theme.VANILLA.color("buttonDark")));
                }
                prims.add(new Prim.Rect(x + 2, y + 2, w - 4, BUTTON - 4, Theme.VANILLA.color(on ? "button" : "disabled")));
                if (on) prims.add(new Prim.Hit(x, y, w, BUTTON, b.action(), null));
                label(b.label(), x + 4, y + 5, w - 8, false, true);
            }
        }

        private void label(String text, int x, int y, int w, boolean bold, boolean centered) {
            List<Font.Span> line = Font.ellipsize(Markup.parse(Font.clean(text), Theme.VANILLA, 0xFFFFFF, bold, false), w);
            if (centered) x += (w - Font.width(line)) / 2;
            for (Font.Span s : line) {
                prims.add(new Prim.Text(x, y, s, centered));
                x += Font.width(s.text(), s.bold()) + 1;
            }
        }

        /** Turns to its player once, when they start to look at it. Then it stands still, however they look or walk. */
        void look(Location eye) {
            Location to = at.clone();
            to.setDirection(eye.toVector().subtract(at.toVector()));
            // a layout seen from the side is hard to hit, so this asks whether they would look at it if it had turned
            boolean now = near(pointer(ray(eye, to, PIXEL * scale, width, height)), looking ? EDGE : RIM);
            if (now && !looking) {
                at.setYaw(to.getYaw());
                at.setPitch(to.getPitch());
                for (Part x : parts) x.display.setRotation(at.getYaw(), at.getPitch());
            }
            looking = now;
        }

        boolean near(double[] px, int edge) {
            return px != null && px[0] >= -edge && px[0] < width + edge && px[1] >= -edge && px[1] < tall + edge;
        }

        /**
         * What a click would hit, or null. Buttons that came forward count with their sides, and cover what is behind
         * them; otherwise a button would go back while its own corner is pointed at.
         */
        Prim.Hit under(double[] ray) {
            Prim.Hit best = null;
            double at = REACH;
            for (Prim x : prims) if (x instanceof Prim.Hit h && h.action() >= 0) {
                double t = enter(ray, h, hovered.stream().filter(o -> o.contains(h)).count() * POP / PIXEL);
                if (t < at + 1e-6) { best = h; at = t; } // at the same distance the later one is on top, as in a dialog
            }
            return best;
        }

        /** The buttons that come forward when something is pointed at: itself and the cards it lies in. */
        List<Prim.Hit> forward(Prim.Hit target) {
            List<Prim.Hit> out = new ArrayList<>();
            if (target != null) for (Prim x : prims) if (x instanceof Prim.Hit h && h.contains(target) && Encoder.face(prims, h) >= 0) out.add(h);
            return out;
        }

        /** A button in a card comes forward with the card, and further when it is pointed at itself. */
        long steps(int group) {
            if (group < 0) return 0;
            long n = hovered.stream().filter(h -> h.contains(prims.get(group))).count();
            return Math.max(0, pressed != null && pressed.contains(prims.get(group)) ? n - 1 : n);
        }

        /** Puts the box around the player's head, or makes it too small to be hit. */
        void catchClicks(boolean on, Location eye) {
            catcher.setInteractionWidth(on ? CATCH : 0);
            catcher.setInteractionHeight(on ? CATCH : 0);
            Location to = eye.clone().subtract(0, CATCH / 2, 0);
            if (on && catcher.getLocation().distanceSquared(to) > 1e-4) catcher.teleport(to);
        }

        /** Whether the player clicked since the last time, with either button. */
        boolean clicked() {
            long at = Math.max(time(catcher.getLastAttack()), time(catcher.getLastInteraction()));
            boolean now = at > lastClick;
            lastClick = Math.max(at, lastClick);
            return now;
        }

        private static long time(Interaction.PreviousInteraction x) { return x == null ? 0 : x.getTimestamp(); }

        float front(int group, int depth) { return depth * GAP + steps(group) * POP * scale; }

        Transformation sheet(Encoder.Sheet s) {
            return new Transformation(new Vector3f(0, -(s.text().height() / 2f + s.down()) * PIXEL * scale, front(s.group(), s.depth())),
                new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf());
        }

        /** A cube stretched over some pixels of the layout, between two distances from its back sheet. */
        Transformation box(float x, float y, float w, float h, float back, float front) {
            float px = PIXEL * scale;
            // the client draws text 1 px to the right and 1 px down
            return new Transformation(new Vector3f((1 + x + w / 2 - width / 2f) * px, (height / 2f - 1 - Encoder.TOP - y - h / 2) * px, (back + front) / 2),
                new Quaternionf(), new Vector3f(w * px, h * px, front - back), new Quaternionf());
        }

        void remove() {
            sheets.forEach(Entity::remove);
            faces.forEach(Entity::remove);
            slab.remove();
            catcher.remove();
        }
    }

    private final Map<UUID, Hologram> shown = new HashMap<>();

    private static void common(org.bukkit.entity.Display d) {
        d.setPersistent(false);
        d.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
        d.setTeleportDuration(TURN_TICKS);
        d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
    }

    /** The concrete closest to a color. */
    static Material concrete(int rgb) {
        Color c = Color.fromRGB(rgb);
        DyeColor best = Collections.min(List.of(DyeColor.values()), Comparator.comparingInt(d -> {
            int r = d.getColor().getRed() - c.getRed(), g = d.getColor().getGreen() - c.getGreen(), b = d.getColor().getBlue() - c.getBlue();
            return r * r + g * g + b * b;
        }));
        return Material.valueOf(best.name() + "_CONCRETE");
    }

    /** Turns layouts to a player who starts to look at them, and moves the buttons they point at or click. */
    void tick() {
        for (var e : List.copyOf(shown.entrySet())) { // a click can remove one
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) tick(p, e.getValue());
        }
    }

    private static void tick(Player p, Hologram g) {
        Prim.Hit target = null;
        boolean on = false;
        Location eye = p.getEyeLocation();
        if (p.getWorld().equals(g.at.getWorld())) {
            g.look(eye);
            double[] ray = ray(eye, g.at, PIXEL * g.scale, g.width, g.height);
            target = g.under(ray);
            on = (target != null || g.near(pointer(ray), RIM))
                && p.getWorld().rayTraceBlocks(eye, eye.getDirection(), Math.max(0.01, -ray[2] / ray[5] - 0.1), FluidCollisionMode.NEVER, true) == null;
            if (!on) target = null; // a block is in the way
        } else g.looking = false;
        if (g.dismiss && !g.busy) {
            if (g.looking) { g.seen = true; g.away = 0; }
            else if (++g.away > (g.seen ? AWAY_SEEN : AWAY_NEVER)) {
                LayoutView v = Trellis.get().view(p);
                if (v != null) { v.close(); return; }
            }
        }
        g.catchClicks(on, eye);

        List<Prim.Hit> now = g.forward(target);
        String run = null;
        Prim.Hit pressed = null;
        if (g.hold > 0) {
            g.hold--;
            if (g.hold > 0) pressed = g.pressed;
            if (g.hold == 1) { run = g.pending; g.pending = null; } // once it is seen to be in
        }
        if (g.clicked() && on && g.hold == 0) {
            int action = target != null ? target.action() : g.beside;
            if (action >= 0) {
                p.playSound(p, Sound.UI_BUTTON_CLICK, 0.3f, 1);
                if (now.contains(target)) {
                    pressed = target;
                    g.hold = HOLD_TICKS;
                    g.pending = g.keys.apply(action);
                } else run = g.keys.apply(action);
            }
        }
        if (!now.equals(g.hovered) || pressed != g.pressed) {
            int ticks = pressed != null && pressed != g.pressed ? PRESS_TICKS : POP_TICKS;
            List<Transformation> before = g.parts.stream().map(x -> x.place.get()).toList();
            g.hovered = now;
            g.pressed = pressed;
            for (int i = 0; i < before.size(); i++) {
                Part x = g.parts.get(i);
                Transformation to = x.place.get();
                if (to.equals(before.get(i))) continue;
                x.display.setInterpolationDelay(0);
                x.display.setInterpolationDuration(ticks);
                x.display.setTransformation(to);
            }
        }
        // the same way as a click in a dialog, with all its checks; a key of an older drawing does nothing
        if (run != null) Trellis.get().click(p, Key.key(run), edit -> null);
    }

    /**
     * The line of sight in pixels of the layout: where it starts (x, y, distance in front of the layout), and how
     * far it goes with each block.
     *
     * @param center the middle of the sheets, with the direction they face
     * @param height of the sheets, which have {@link Encoder#TOP} empty rows above the layout
     */
    static double[] ray(Location eye, Location center, double pixel, int width, int height) {
        // the directions of someone who looks straight at the front
        double yaw = Math.toRadians(center.getYaw() + 180), pitch = Math.toRadians(-center.getPitch());
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vector in = new Vector(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vector up = right.getCrossProduct(in), sight = eye.getDirection(), from = eye.toVector().subtract(center.toVector());
        return new double[] {width / 2.0 + from.dot(right) / pixel - 1, height / 2.0 - from.dot(up) / pixel - 1 - Encoder.TOP, -from.dot(in) / pixel,
            sight.dot(right) / pixel, -sight.dot(up) / pixel, -sight.dot(in) / pixel};
    }

    /** The layout pixel under the crosshair, or null when the player is behind the layout, looks elsewhere or is too far away. */
    static double[] pointer(double[] ray) {
        double t = -ray[2] / ray[5];
        return ray[5] < 0 && t > 0 && t <= REACH ? new double[] {ray[0] + t * ray[3], ray[1] + t * ray[4]} : null;
    }

    /** After how many blocks the line of sight enters a block that stands {@code out} pixels out of the layout; infinite if never. */
    static double enter(double[] ray, Prim h, double out) {
        if (ray[5] >= 0) return Double.POSITIVE_INFINITY; // from behind
        double[] low = {h.x(), h.y(), 0}, high = {h.x() + h.w(), h.y() + h.h(), out};
        double from = 0, to = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            double o = ray[i], d = ray[i + 3];
            if (Math.abs(d) < 1e-9) { if (o < low[i] || o > high[i]) return Double.POSITIVE_INFINITY; continue; }
            double a = (low[i] - o) / d, b = (high[i] - o) / d;
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        return from <= to + 1e-9 ? from : Double.POSITIVE_INFINITY;
    }

    void remove(UUID player) {
        Hologram old = shown.remove(player);
        if (old != null) old.remove();
    }

    void clear() { for (UUID u : List.copyOf(shown.keySet())) remove(u); }
}
