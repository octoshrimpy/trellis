package dev.trellis.paper;

import static org.junit.jupiter.api.Assertions.*;

import dev.trellis.core.Prim;
import org.bukkit.Location;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class HologramsTest {
    static double[] at(float yaw, float pitch) { // 3 blocks to the south, 100 x 100 px of 0.01 blocks
        return Holograms.pointer(Holograms.ray(new Location(null, 0, 10, 0, yaw, pitch), new Location(null, 0, 10, 3, 180, 0), 0.01, 100, 100));
    }

    @Test void borderColorPicksConcrete() {
        assertEquals(org.bukkit.Material.PURPLE_CONCRETE, Holograms.concrete(0x7C3AED));
        assertEquals(org.bukkit.Material.GRAY_CONCRETE, Holograms.concrete(0x3F3F46));
    }

    @Test void crosshairFindsThePixel() {
        assertArrayEquals(new double[] {49, 43}, at(0, 0), 1e-6);
        assertTrue(at(5, 0)[0] > 49 && Math.abs(at(5, 0)[1] - 43) < 1e-6, "looking further right");
        assertTrue(at(0, 5)[1] > 43 && Math.abs(at(0, 5)[0] - 49) < 1e-6, "looking further down");
        assertEquals(49 + 300 * Math.tan(Math.toRadians(5)), at(5, 0)[0], 1e-6);
        assertNull(at(180, 0), "behind the player");
        assertNull(Holograms.pointer(Holograms.ray(new Location(null, 0, 10, 0, 0, 0), new Location(null, 0, 10, 3, 0, 0), 0.01, 100, 100)), "its back");
    }

    /** The corners of the background must end up on the corners of the box's face, with the front outwards. */
    @Test void sidesLieOnTheBox() {
        Vector3f middle = new Vector3f(1, 2, 3), size = new Vector3f(4, 6, 0.5f);
        Transformation box = new Transformation(middle, new Quaternionf(), size, new Quaternionf());
        for (Holograms.Side side : Holograms.Side.values()) {
            Transformation t = side.of(box);
            Vector3f out = t.getLeftRotation().transform(new Vector3f(0, 0, 1));
            Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
            for (float x : new float[] {-2, 3}) for (float y : new float[] {0, 10}) {
                Vector3f v = t.getLeftRotation().transform(new Vector3f(x * 0.025f, y * 0.025f, 0).mul(t.getScale())).add(t.getTranslation());
                low.min(v);
                high.max(v);
            }
            for (int i = 0; i < 3; i++) {
                float a = middle.get(i) - size.get(i) / 2, b = middle.get(i) + size.get(i) / 2, o = Math.round(out.get(i));
                assertEquals(o > 0 ? b : a, low.get(i), 1e-4, side + " " + i);
                assertEquals(o < 0 ? a : b, high.get(i), 1e-4, side + " " + i);
            }
        }
    }

    @Test void cornersOfAButtonThatCameForwardCount() {
        Prim.Hit button = new Prim.Hit(40, 40, 20, 10, 0, null);
        double[] over = {50, 290, 240, 0, -84, -80}; // y = 38, but passes over the button's face
        assertEquals(Double.POSITIVE_INFINITY, Holograms.enter(over, button, 0));
        assertTrue(Holograms.enter(over, button, 10) < 3, "it came forward");
        double[] face = {50, 45, 240, 0, 0, -80};
        assertEquals(3, Holograms.enter(face, button, 0), 1e-9);
        assertEquals(2.875, Holograms.enter(face, button, 10), 1e-9);
    }

    @Test void turnedLayoutIsHitInTheMiddle() { // from the side and from above
        Location eye = new Location(null, 2, 13, 1), center = new Location(null, 0, 10, 3);
        center.setDirection(eye.toVector().subtract(center.toVector()));
        eye.setDirection(center.toVector().subtract(eye.toVector()));
        assertArrayEquals(new double[] {49, 43}, Holograms.pointer(Holograms.ray(eye, center, 0.01, 100, 100)), 1e-3);
        eye.setPitch(eye.getPitch() + 2);
        assertTrue(Holograms.pointer(Holograms.ray(eye, center, 0.01, 100, 100))[1] > 50, "looking further down");
    }
}
