package dev.trellis.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Layouts in the world. */
class SheetsTest {
    static Prim.Text text(int y, String s) { return new Prim.Text(0, y, new Font.Span(s, 0xFFFFFF, false, false), false); }

    @Test void overlappingThingsAreOnDifferentSheets() {
        List<Encoder.Sheet> s = Encoder.sheets(List.of(new Prim.Rect(0, 0, 100, 50, 1), new Prim.Rect(1, 1, 98, 48, 2), text(5, "hi"),
            new Prim.Rect(0, 60, 20, 20, 3)), 100, 80);
        assertEquals(List.of(0, 1, 2), s.stream().map(Encoder.Sheet::depth).toList()); // the last one is beside the first
        assertEquals(1, s.stream().map(x -> x.text().lines().size()).distinct().count(), "all sheets are equally high");
    }

    @Test void buttonsGetTheirOwnSheets() {
        List<Prim> card = List.of(new Prim.Rect(0, 0, 100, 60, 1), new Prim.Hit(10, 10, 80, 40, 0, null), new Prim.Rect(10, 10, 80, 40, 2),
            new Prim.Hit(60, 20, 20, 20, 1, null), new Prim.Rect(60, 20, 20, 20, 3), new Prim.Hit(0, 0, 100, 60, -1, "only a tooltip"));
        assertEquals(List.of(-1, 1, 3), Encoder.sheets(card, 100, 60).stream().map(Encoder.Sheet::group).toList());
    }

    @Test void whatIsHiddenIsLeftOut() { // an open list over a button; its rows have no face, so they don't come forward
        List<Prim> list = List.of(new Prim.Rect(0, 0, 100, 60, 1), new Prim.Rect(20, 20, 20, 10, 2), text(20, "below"), new Prim.Rect(0, 10, 60, 40, 3),
            new Prim.Hit(1, 11, 58, 14, 0, null), text(13, "row"));
        assertEquals(List.of(-1, -1, -1), Encoder.sheets(list, 100, 60).stream().map(Encoder.Sheet::group).toList());
        assertFalse(Encoder.sheets(list, 100, 60).toString().contains("below"));
        assertEquals(-1, Encoder.face(list, (Prim.Hit) list.get(4)));
    }

    /** Line number, font offset and sheet offset must add up to the place of the text, whatever it is. */
    @Test void everyRowIsReached() {
        for (int y = 0; y < 300; y++) {
            List<Encoder.Sheet> s = Encoder.sheets(List.of(text(y, "x")), 50, 320);
            assertEquals(1, s.size());
            List<List<Encoder.Run>> lines = s.get(0).text().lines();
            int found = -1;
            for (int i = 0; i < lines.size(); i++) for (Encoder.Run r : lines.get(i))
                if (r.font().startsWith("trellis:t")) found = i * Encoder.WORLD_GRID + Integer.parseInt(r.font().substring(9)) + s.get(0).down();
            assertEquals(y + Encoder.TOP - Font.ABOVE, found);
        }
    }
}
