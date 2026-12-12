package dev.trellis.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The layout engine: boxes that are first measured and then given a place. All numbers are whole GUI pixels.
 *
 * <p>Widths go from the outside in: a fixed or percentage width wins, {@code fill} takes a share of what is
 * left, everything else is as wide as its content and gets narrower (text wraps) when there is no room.
 * Heights follow from the widths, from the inside out. Minimum and maximum sizes are applied last.
 */
public final class Box {
    public enum Dir { ROW, COLUMN, GRID, STACK, WRAP, CANVAS, TEXT, LEAF }

    public enum Align { START, CENTER, END, STRETCH, BETWEEN }

    /** Paints a widget's own content into its finished place. */
    public interface Draw { void draw(Box b); }

    public final Dir dir;
    public String path = "", id, type = "";
    public int line;
    public Layout.Size width = Layout.Size.AUTO, height = Layout.Size.AUTO;
    public int minW, maxW = 10_000, minH, maxH = 10_000;
    /** top, right, bottom, left */
    public int[] pad = new int[4], margin = new int[4];
    public int gap, gapY = -1;
    public Align align = Align.STRETCH, justify = Align.START;
    public double grow;
    /** Null: text and containers shrink, things with an exact size don't. */
    public Boolean shrink;
    /** Keeps its own width instead of filling a column. */
    public boolean intrinsic;
    public int colSpan = 1, rowSpan = 1, cx, cy;
    public List<Layout.Size> columns = List.of();
    public final List<Box> children = new ArrayList<>();
    // content of leaves
    public int leafW, leafH, leafMin;
    public List<Font.Span> text;
    public int maxLines = Integer.MAX_VALUE;
    public List<List<Font.Span>> lines;
    // looks
    public int background = -1, border = -1;
    public Draw draw;
    public int action = -1;
    public Object tooltip;
    // result, relative to the layout
    public int x, y, w, h;

    private final Map<Integer, Integer> heights = new HashMap<>();
    private int naturalW = -1, minimalW = -1;

    public Box(Dir dir) { this.dir = dir; }

    public static Box text(List<Font.Span> spans) {
        Box b = new Box(Dir.TEXT);
        b.text = spans;
        return b;
    }

    /** Something with a size of its own. */
    public static Box leaf(int w, int h, Draw draw) {
        Box b = new Box(Dir.LEAF);
        b.leafW = b.leafMin = w;
        b.leafH = h;
        b.draw = draw;
        b.intrinsic = true;
        return b;
    }

    public Box add(Box... more) { children.addAll(List.of(more)); return this; }

    private int padX() { return pad[1] + pad[3]; }
    private int padY() { return pad[0] + pad[2]; }
    private int marginX() { return margin[1] + margin[3]; }
    private int marginY() { return margin[0] + margin[2]; }
    private int rowGap() { return gapY >= 0 ? gapY : gap; }
    private int clampW(int v) { return Math.max(minW, Math.min(maxW, v)); }
    private int clampH(int v) { return Math.max(minH, Math.min(maxH, v)); }

    // ---- measuring ----

    /** Width with everything on as few lines as possible. */
    int natural() {
        if (naturalW >= 0) return naturalW;
        if (width.px() >= 0) return naturalW = clampW(width.px());
        int w = 0;
        switch (dir) {
            case TEXT -> { for (List<Font.Span> l : Font.wrap(text, 100_000)) w = Math.max(w, Font.width(l)); }
            case LEAF -> w = leafW;
            case ROW, WRAP -> { for (Box c : children) w += c.natural() + c.marginX(); w += gap * Math.max(0, children.size() - 1); }
            case COLUMN, STACK -> { for (Box c : children) w = Math.max(w, c.natural() + c.marginX()); }
            case CANVAS -> { for (Box c : children) w = Math.max(w, c.cx + c.natural() + c.marginX()); }
            case GRID -> w = gridTotal(false);
        }
        return naturalW = clampW(w + padX());
    }

    /** Width below which something would stick out. */
    int minimal() {
        if (minimalW >= 0) return minimalW;
        if (width.px() >= 0 && !Boolean.TRUE.equals(shrink)) return minimalW = clampW(width.px());
        if (Boolean.FALSE.equals(shrink)) return minimalW = natural();
        int w = 0;
        switch (dir) {
            case TEXT -> w = maxLines < Integer.MAX_VALUE ? Math.min(12, natural()) : longestWord();
            case LEAF -> w = leafMin;
            case ROW -> { for (Box c : children) w += c.minimal() + c.marginX(); w += gap * Math.max(0, children.size() - 1); }
            case COLUMN, STACK, WRAP -> { for (Box c : children) w = Math.max(w, c.minimal() + c.marginX()); }
            case CANVAS -> w = natural() - padX();
            case GRID -> w = gridTotal(true);
        }
        return minimalW = clampW(w + padX());
    }

    private int longestWord() {
        int max = 0;
        for (Font.Span s : text) for (String word : s.text().split("[ \n]")) max = Math.max(max, Font.width(word, s.bold()));
        return Math.min(max, 80); // longer words may be split
    }

    private int gridTotal(boolean min) {
        int n = Math.max(1, columns.size()), each = 0;
        int[] w = new int[n];
        for (Cell c : cells()) {
            int need = (min ? c.box.minimal() : c.box.natural()) + c.box.marginX();
            if (c.cols == 1) w[c.col] = Math.max(w[c.col], need);
            else for (int i = 0; i < c.cols; i++) w[c.col + i] = Math.max(w[c.col + i], (need - gap * (c.cols - 1)) / c.cols);
        }
        int sum = 0;
        for (int i = 0; i < n; i++) if (columns.get(i).fill()) each = Math.max(each, w[i]);
        for (int i = 0; i < n; i++) sum += columns.get(i).px() >= 0 ? columns.get(i).px() : columns.get(i).fill() ? each : w[i];
        return sum + gap * (n - 1);
    }

    /** Width in a place that is {@code avail} wide. */
    private int fit(int avail, boolean stretch) {
        int room = Math.max(0, avail - marginX());
        if (width.px() >= 0) return clampW(Boolean.TRUE.equals(shrink) ? Math.min(width.px(), room) : width.px());
        if (width.percent() >= 0) return clampW(room * width.percent() / 100);
        if (width.fill() || stretch && !intrinsic) return clampW(room);
        return clampW(Math.max(minimal(), Math.min(natural(), room)));
    }

    private int[] rowWidths(int inner) {
        int n = children.size();
        int free = inner - gap * Math.max(0, n - 1);
        for (Box c : children) free -= c.marginX();
        double[] weight = new double[n];
        int[] base = new int[n], min = new int[n], max = new int[n];
        int all = free;
        for (int i = 0; i < n; i++) {
            Box c = children.get(i);
            weight[i] = c.width.fill() && c.grow <= 0 ? 1 : c.grow;
            min[i] = c.minimal();
            max[i] = c.maxW;
            base[i] = c.width.percent() >= 0 ? c.clampW(all * c.width.percent() / 100) : c.width.fill() ? 0 : c.natural();
        }
        return share(free, base, min, max, weight);
    }

    /** Gives out {@code total} pixels: grows by weight when there is room, shrinks towards the minimum when there isn't. */
    static int[] share(int total, int[] base, int[] min, int[] max, double[] weight) {
        int n = base.length;
        int[] w = base.clone();
        boolean[] done = new boolean[n];
        for (int i = 0; i < n; i++) if (weight[i] <= 0) done[i] = true;
        // growing: whoever would end up outside its limits is fixed there, and the rest share again
        for (int round = 0; round <= n; round++) {
            int left = total;
            double sum = 0;
            for (int i = 0; i < n; i++) { left -= done[i] ? w[i] : base[i]; if (!done[i]) sum += weight[i]; }
            if (sum <= 0) break;
            left = Math.max(0, left);
            double seen = 0;
            int given = 0;
            boolean again = false;
            for (int i = 0; i < n; i++) {
                if (done[i]) continue;
                seen += weight[i];
                int upTo = (int) Math.floor(left * seen / sum + 1e-9);
                w[i] = base[i] + upTo - given;
                given = upTo;
            }
            for (int i = 0; i < n; i++) if (!done[i] && (w[i] < min[i] || w[i] > max[i])) { w[i] = Math.max(min[i], Math.min(max[i], w[i])); done[i] = true; again = true; }
            if (!again) break;
        }
        int over = -total;
        for (int v : w) over += v;
        for (int round = 0; over > 0 && round < 4; round++) {
            long room = 0;
            for (int i = 0; i < n; i++) room += Math.max(0, w[i] - min[i]);
            if (room == 0) break;
            int take = (int) Math.min(over, room), given = 0;
            long seen = 0;
            for (int i = 0; i < n; i++) {
                seen += Math.max(0, w[i] - min[i]);
                int upTo = (int) (take * seen / room);
                w[i] -= upTo - given;
                given = upTo;
            }
            over -= take;
        }
        return w;
    }

    /** Height for a given outer width. */
    int heightFor(int w) {
        Integer known = heights.get(w);
        if (known != null) return known;
        int h, inner = Math.max(0, w - padX());
        if (height.px() >= 0) h = height.px();
        else {
            h = padY() + switch (dir) {
                case TEXT -> Math.min(maxLines, Font.wrap(text, inner).size()) * Font.LINE;
                case LEAF -> leafH;
                case ROW -> {
                    int[] ws = rowWidths(inner);
                    int m = 0;
                    for (int i = 0; i < ws.length; i++) m = Math.max(m, children.get(i).heightFor(ws[i]) + children.get(i).marginY());
                    yield m;
                }
                case COLUMN -> {
                    int m = gap * Math.max(0, children.size() - 1);
                    for (Box c : children) m += c.heightFor(c.fit(inner, align == Align.STRETCH)) + c.marginY();
                    yield m;
                }
                case STACK -> {
                    int m = 0;
                    for (Box c : children) m = Math.max(m, c.heightFor(c.fit(inner, align == Align.STRETCH)) + c.marginY());
                    yield m;
                }
                case CANVAS -> {
                    int m = 0;
                    for (Box c : children) m = Math.max(m, c.cy + c.heightFor(c.fit(inner - c.cx, false)) + c.marginY());
                    yield m;
                }
                case WRAP -> {
                    int m = 0;
                    List<List<Box>> rows = wrapRows(inner);
                    for (List<Box> r : rows) m += rowHeight(r, inner);
                    yield m + rowGap() * Math.max(0, rows.size() - 1);
                }
                case GRID -> {
                    int m = 0;
                    int[] hs = gridHeights(gridWidths(inner));
                    for (int v : hs) m += v;
                    yield m + rowGap() * Math.max(0, hs.length - 1);
                }
            };
        }
        h = clampH(h);
        heights.put(w, h);
        return h;
    }

    private List<List<Box>> wrapRows(int inner) {
        List<List<Box>> rows = new ArrayList<>();
        int used = 0;
        for (Box c : children) {
            int w = c.fit(inner, false) + c.marginX();
            if (rows.isEmpty() || used + gap + w > inner) { rows.add(new ArrayList<>()); used = w; }
            else used += gap + w;
            rows.get(rows.size() - 1).add(c);
        }
        return rows;
    }

    private static int rowHeight(List<Box> row, int inner) {
        int m = 0;
        for (Box c : row) m = Math.max(m, c.heightFor(c.fit(inner, false)) + c.marginY());
        return m;
    }

    // ---- grid ----

    private record Cell(Box box, int col, int row, int cols, int rows) {}

    private List<Cell> cells;

    private List<Cell> cells() {
        if (cells != null) return cells;
        cells = new ArrayList<>();
        int n = Math.max(1, columns.size()), row = 0, col = 0;
        List<boolean[]> used = new ArrayList<>();
        for (Box c : children) {
            int cs = Math.max(1, Math.min(n, c.colSpan)), rs = Math.max(1, Math.min(50, c.rowSpan));
            while (true) {
                if (col + cs > n) { col = 0; row++; continue; }
                boolean free = true;
                for (int r = row; r < row + rs && free; r++) for (int k = col; k < col + cs; k++) if (r < used.size() && used.get(r)[k]) free = false;
                if (free) break;
                col++;
            }
            while (used.size() < row + rs) used.add(new boolean[n]);
            for (int r = row; r < row + rs; r++) for (int k = col; k < col + cs; k++) used.get(r)[k] = true;
            cells.add(new Cell(c, col, row, cs, rs));
            col += cs;
        }
        return cells;
    }

    private int[] gridWidths(int inner) {
        int n = Math.max(1, columns.size()), total = inner - gap * (n - 1);
        int[] base = new int[n], min = new int[n], max = new int[n];
        double[] weight = new double[n];
        for (int i = 0; i < n; i++) {
            Layout.Size s = columns.get(i);
            max[i] = 10_000;
            if (s.px() >= 0) base[i] = min[i] = s.px();
            else if (s.percent() >= 0) base[i] = min[i] = total * s.percent() / 100;
            else if (s.fill()) weight[i] = 1;
        }
        for (Cell c : cells()) {
            if (c.cols > 1 || !columns.get(c.col).auto()) continue;
            base[c.col] = Math.max(base[c.col], c.box.natural() + c.box.marginX());
            min[c.col] = Math.max(min[c.col], c.box.minimal() + c.box.marginX());
        }
        return share(total, base, min, max, weight);
    }

    private static int span(int[] sizes, int from, int count, int gap) {
        int s = gap * (count - 1);
        for (int i = from; i < from + count; i++) s += sizes[i];
        return s;
    }

    private int[] gridHeights(int[] ws) {
        int rows = 0;
        for (Cell c : cells()) rows = Math.max(rows, c.row + c.rows);
        int[] hs = new int[rows];
        for (int pass = 0; pass < 2; pass++)
            for (Cell c : cells()) {
                if (c.rows == 1 != (pass == 0)) continue;
                int need = c.box.heightFor(c.box.fit(span(ws, c.col, c.cols, gap), align == Align.STRETCH)) + c.box.marginY();
                int have = span(hs, c.row, c.rows, rowGap());
                if (need > have) hs[c.row + c.rows - 1] += need - have;
            }
        return hs;
    }

    // ---- placing ----

    /** Lays out a whole tree in a width; its height follows. */
    public void layout(int w) { place(0, 0, w, heightFor(w)); }

    private static int offset(Align a, int free) { return a == Align.CENTER ? Math.floorDiv(free, 2) : a == Align.END ? free : 0; }

    private void place(int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        int ix = x + pad[3], iy = y + pad[0], iw = Math.max(0, w - padX()), ih = Math.max(0, h - padY());
        switch (dir) {
            case LEAF -> {}
            case TEXT -> {
                lines = Font.wrap(text, iw);
                int fits = height.px() >= 0 || maxH < 10_000 ? Math.max(1, ih / Font.LINE) : Integer.MAX_VALUE;
                int keep = Math.min(maxLines, fits);
                if (lines.size() > keep) {
                    List<List<Font.Span>> cut = new ArrayList<>(lines.subList(0, keep));
                    List<Font.Span> last = new ArrayList<>(cut.get(keep - 1));
                    // everything after the cut still belongs to the last line, so that it gets its ellipsis
                    for (List<Font.Span> l : lines.subList(keep, Math.min(lines.size(), keep + 1)))
                        for (Font.Span s : l) last.add(s.with(" " + s.text()));
                    cut.set(keep - 1, cutTo(last, iw));
                    lines = cut;
                }
            }
            case ROW -> {
                int[] ws = rowWidths(iw);
                int used = gap * Math.max(0, ws.length - 1);
                for (int i = 0; i < ws.length; i++) used += ws[i] + children.get(i).marginX();
                int free = Math.max(0, iw - used), at = ix + offset(justify, free);
                for (int i = 0; i < ws.length; i++) {
                    Box c = children.get(i);
                    at += c.margin[3];
                    c.placeCross(at, iy, ws[i], ih, align);
                    at += ws[i] + c.margin[1] + gap + (justify == Align.BETWEEN && ws.length > 1 ? free * (i + 1) / (ws.length - 1) - free * i / (ws.length - 1) : 0);
                }
            }
            case COLUMN -> {
                int n = children.size(), used = gap * Math.max(0, n - 1);
                int[] ws = new int[n], base = new int[n], min = new int[n], max = new int[n];
                double[] weight = new double[n];
                for (int i = 0; i < n; i++) {
                    Box c = children.get(i);
                    ws[i] = c.fit(iw, align == Align.STRETCH);
                    base[i] = min[i] = c.heightFor(ws[i]);
                    max[i] = c.maxH;
                    weight[i] = c.height.fill() && c.grow <= 0 ? 1 : c.grow;
                    used += c.marginY();
                }
                int[] hs = share(ih - used, base, min, max, weight);
                for (int v : hs) used += v;
                int free = Math.max(0, ih - used), at = iy + offset(justify, free);
                for (int i = 0; i < n; i++) {
                    Box c = children.get(i);
                    at += c.margin[0];
                    c.place(ix + c.margin[3] + offset(align, iw - ws[i] - c.marginX()), at, ws[i], hs[i]);
                    at += hs[i] + c.margin[2] + gap + (justify == Align.BETWEEN && n > 1 ? free * (i + 1) / (n - 1) - free * i / (n - 1) : 0);
                }
            }
            case STACK -> {
                for (Box c : children) {
                    int cw = c.fit(iw, align == Align.STRETCH);
                    c.placeCross(ix + c.margin[3] + offset(justify, iw - cw - c.marginX()), iy, cw, ih, align);
                }
            }
            case CANVAS -> {
                for (Box c : children) {
                    int cw = c.fit(iw - c.cx, false);
                    c.place(ix + c.cx + c.margin[3], iy + c.cy + c.margin[0], cw, c.height.fill() ? Math.max(0, ih - c.cy) : c.heightFor(cw));
                }
            }
            case WRAP -> {
                int at = iy;
                for (List<Box> r : wrapRows(iw)) {
                    int rh = rowHeight(r, iw), used = gap * (r.size() - 1);
                    for (Box c : r) used += c.fit(iw, false) + c.marginX();
                    int cx = ix + offset(justify, iw - used);
                    for (Box c : r) {
                        int cw = c.fit(iw, false);
                        c.placeCross(cx + c.margin[3], at, cw, rh, align);
                        cx += cw + c.marginX() + gap;
                    }
                    at += rh + rowGap();
                }
            }
            case GRID -> {
                int[] ws = gridWidths(iw), hs = gridHeights(ws);
                for (Cell c : cells()) {
                    int room = span(ws, c.col, c.cols, gap), cw = c.box.fit(room, align == Align.STRETCH);
                    int left = ix + c.col * gap + offset(justify, room - cw - c.box.marginX()), top = iy + c.row * rowGap();
                    for (int i = 0; i < c.col; i++) left += ws[i];
                    for (int i = 0; i < c.row; i++) top += hs[i];
                    c.box.placeCross(left + c.box.margin[3], top, cw, span(hs, c.row, c.rows, rowGap()), align);
                }
            }
        }
    }

    /** Places this box in a strip that is {@code room} high. */
    private void placeCross(int x, int top, int w, int room, Align a) {
        int h = heightFor(w), space = room - marginY();
        if (height.fill() || a == Align.STRETCH && height.auto() && !intrinsic) h = clampH(Math.max(h, space));
        place(x, top + margin[0] + offset(a, space - h), w, h);
    }

    private static List<Font.Span> cutTo(List<Font.Span> line, int max) {
        List<Font.Span> e = Font.ellipsize(line, max);
        if (e != line) return e;
        // the next word would have fitted on its own line only: mark the cut anyway
        Font.Span s = line.get(line.size() - 1);
        List<Font.Span> more = new ArrayList<>(line);
        more.set(more.size() - 1, s.with(s.text() + "…"));
        return Font.ellipsize(more, max);
    }

    /** Reports children that stick out of their parent. */
    public void check(Problems problems) {
        for (Box c : children) {
            int right = c.x + c.w - (x + w - pad[1]), bottom = c.y + c.h - (y + h - pad[2]);
            if (right > 0) problems.warn(c.line, c.path, "is " + right + " px wider than the space it has");
            if (bottom > 0 && dir != Dir.TEXT) problems.warn(c.line, c.path, "is " + bottom + " px higher than the space it has");
            if (c.x < x || c.y < y) problems.warn(c.line, c.path, "starts outside its container");
            c.check(problems);
        }
    }
}
