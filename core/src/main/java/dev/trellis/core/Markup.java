package dev.trellis.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Styled parts in a text: {@code <yellow>}, {@code <#ff8800>}, {@code <muted>} (any theme color), {@code <b>}
 * and {@code <i>}, each closed by {@code </…>} or by {@code <reset>}. Unknown tags stay as written. The
 * game's own § codes work too, because other plugins and scripts hand them in.
 */
public final class Markup {
    private Markup() {}

    private record Style(int color, boolean bold, boolean italic) {}

    public static List<Font.Span> parse(String s, Theme theme, int color, boolean bold, boolean italic) {
        List<Font.Span> out = new ArrayList<>();
        Style base = new Style(color, bold, italic), now = base;
        Deque<Style> open = new ArrayDeque<>();
        Deque<String> names = new ArrayDeque<>();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            Style next = null;
            int end = i;
            if (c == '§' && i + 1 < s.length()) {
                char k = Character.toLowerCase(s.charAt(i + 1));
                int n = "0123456789abcdef".indexOf(k);
                end = i + 1;
                if (k == 'x' && i + 13 < s.length()) {
                    StringBuilder h = new StringBuilder("#");
                    for (int j = i + 3; j < i + 14; j += 2) h.append(s.charAt(j));
                    int rgb = Theme.hex(h.toString());
                    if (rgb >= 0) { next = new Style(rgb, bold, italic); end = i + 13; }
                }
                if (next == null) next = n >= 0 ? new Style(new ArrayList<>(Theme.COLORS.values()).get(n), bold, italic)
                    : k == 'l' ? new Style(now.color, true, now.italic) : k == 'o' ? new Style(now.color, now.bold, true) : k == 'r' ? base : now;
            } else if (c == '<') {
                int close = s.indexOf('>', i);
                if (close > i + 1 && close - i < 30) {
                    String tag = s.substring(i + 1, close);
                    if (tag.equals("reset")) { next = base; open.clear(); names.clear(); }
                    else if (tag.charAt(0) == '/') {
                        if (!names.isEmpty() && (tag.length() == 1 || names.peek().equals(tag.substring(1)))) { names.pop(); next = open.pop(); }
                    } else {
                        int rgb = theme.color(tag);
                        if (tag.equals("b") || tag.equals("bold")) next = new Style(now.color, true, now.italic);
                        else if (tag.equals("i") || tag.equals("italic")) next = new Style(now.color, now.bold, true);
                        else if (rgb >= 0) next = new Style(rgb, now.bold, now.italic);
                        if (next != null) { open.push(now); names.push(tag); }
                    }
                    if (next != null) end = close;
                }
            }
            if (next == null) { b.append(c); continue; }
            flush(out, b, now);
            now = next;
            i = end;
        }
        flush(out, b, now);
        return out;
    }

    private static void flush(List<Font.Span> out, StringBuilder b, Style s) {
        if (b.isEmpty()) return;
        out.add(new Font.Span(b.toString(), s.color, s.bold, s.italic));
        b.setLength(0);
    }

    public static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (Font.Span x : parse(s, Theme.VANILLA, 0, false, false)) b.append(x.text());
        return b.toString();
    }
}
