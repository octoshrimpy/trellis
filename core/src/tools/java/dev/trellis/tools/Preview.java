package dev.trellis.tools;

import dev.trellis.core.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Draws a layout file to a PNG through the encoder and decoder. Arguments: client.jar or "", out folder, files. */
public final class Preview {
    /** Paints decoded text into a picture, with textures where a client jar is given. */
    public static final class Painter implements Decoder.Target {
        final BufferedImage img;
        final IconFinder.Files files;
        final int ox, oy;

        Painter(BufferedImage img, IconFinder.Files files, int ox, int oy) { this.img = img; this.files = files; this.ox = ox; this.oy = oy; }

        void dot(int x, int y, int c) { if (x + ox >= 0 && y + oy >= 0 && x + ox < img.getWidth() && y + oy < img.getHeight()) img.setRGB(x + ox, y + oy, 0xFF000000 | c); }

        public void rect(int x, int y, int w, int h, int color) { for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) dot(x + i, y + j, color); }

        public void glyph(Font.Glyph g, int x, int y, int color, boolean shadow, boolean bold, boolean italic) {
            for (int pass = shadow ? 0 : 1; pass < 2; pass++) for (int r = 0; r < g.rows().length; r++) for (int c = 0; c < 12; c++)
                if ((g.rows()[r] >> c & 1) != 0) for (int b = 0; b <= (bold ? 1 : 0); b++) {
                    int o = pass == 0 ? 1 : 0, lean = italic ? (10 - r) / 4 : 0;
                    dot(x + c + b + o + lean, y + r + o, pass == 0 ? (color >> 2) & 0x3F3F3F : color);
                }
        }

        public void texture(Icons.Layer l, int x, int y, int tint) {
            IconFinder.Image i = files == null ? null : files.image("assets/" + l.texture().replace(":", "/textures/"));
            for (int a = 0; a < l.width(); a++) for (int b = 0; b < l.height(); b++) {
                if (i == null) { dot(x + a, y + b, 0x7F7F7F); continue; }
                int p = i.argb()[b * i.width() / l.width() * i.width() + a * i.width() / l.width()];
                if (p >>> 24 > 25) blend(x + a, y + b, mul(p >> 16, tint >> 16) << 16 | mul(p >> 8, tint >> 8) << 8 | mul(p, tint), p >>> 24);
            }
        }

        /** Glass lets what is below shine through. */
        void blend(int x, int y, int c, int alpha) {
            if (x + ox < 0 || y + oy < 0 || x + ox >= img.getWidth() || y + oy >= img.getHeight()) return;
            int b = img.getRGB(x + ox, y + oy), out = 0;
            for (int s = 0; s <= 16; s += 8) out |= ((c >> s & 255) * alpha + (b >> s & 255) * (255 - alpha)) / 255 << s;
            dot(x, y, out);
        }

        private static int mul(int a, int b) { return (a & 255) * (b & 255) / 255; }

        public void hit(int x, int y, int w, int h, int action, Object tooltip) {}
    }

    public static void main(String[] a) throws Exception {
        Icons icons = Icons.parse(new String(Icons.class.getResourceAsStream("/vanilla-icons.txt").readAllBytes()));
        IconFinder.Files files = a[0].isEmpty() ? null : new VanillaIcons.Zip(new ZipFile(a[0]));
        for (String f : Arrays.copyOfRange(a, 2, a.length)) {
            // "file.yml@3,5" clicks the actions 3 and 5 first
            String[] parts = f.split("@");
            Path p = Path.of(parts[0]);
            Problems problems = new Problems(p.getFileName().toString());
            Session s = new Session(Layout.parse(Files.readString(p), problems), () -> icons);
            Frame frame = s.render();
            if (parts.length > 1) for (String c : parts[1].split(",")) { System.out.println("  click " + c + ": " + s.click(Integer.parseInt(c))); frame = s.render(); }
            problems.addAll(frame.problems());
            BufferedImage img = new BufferedImage(frame.width() + 20, frame.height() + 60, BufferedImage.TYPE_INT_RGB);
            Painter t = new Painter(img, files, 10, 10);
            t.rect(-10, -10, img.getWidth(), img.getHeight(), 0x10141A);
            Encoder.Encoded e = frame.encode();
            Decoder.replay(e, icons, t);
            int n = frame.footer().size(), w = n * 100 + (n - 1) * 4, x = (frame.width() - w) / 2;
            for (Frame.Footer b : frame.footer()) {
                t.rect(x, frame.height() + 24, 100, 20, 0x6F6F6F);
                int cx = x + 50 - Font.width(Markup.plain(b.label()), false) / 2;
                for (int cp : Font.clean(Markup.plain(b.label())).codePoints().toArray()) { if (cp != ' ') t.glyph(Font.glyph(cp), cx, frame.height() + 27, b.action() < 0 ? 0x2b2b2b : 0xFFFFFF, true, false, false); cx += Font.advance(cp, false); }
                x += 104;
            }
            BufferedImage big = new BufferedImage(img.getWidth() * 2, img.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            big.createGraphics().drawImage(img, 0, 0, big.getWidth(), big.getHeight(), null);
            ImageIO.write(big, "png", new File(a[1], p.getFileName().toString().replaceAll("\\..*", "") + (parts.length > 1 ? "-" + parts[1] : "") + ".png"));
            System.out.println(p.getFileName() + ": " + frame.width() + "x" + frame.height() + ", " + frame.prims().size() + " shapes, json " + Writer.json(NativeText.component(e, i -> null)).length());
            problems.list().forEach(q -> System.out.println("  " + q));
        }
    }
}
