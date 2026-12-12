package dev.trellis.tools;

import dev.trellis.core.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

/** Writes the table of vanilla icons from a client jar: paths, sizes and widths, no pictures. */
public final class VanillaIcons {
    public record Zip(ZipFile zip) implements IconFinder.Files {
        public Collection<String> paths() { return zip.stream().map(ZipEntry::getName).toList(); }

        public String text(String path) {
            ZipEntry e = zip.getEntry(path);
            try { return e == null ? null : new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8); }
            catch (IOException x) { throw new UncheckedIOException(x); }
        }

        public IconFinder.Image image(String path) {
            ZipEntry e = zip.getEntry(path);
            try {
                if (e == null) return null;
                BufferedImage i = ImageIO.read(zip.getInputStream(e));
                return new IconFinder.Image(i.getWidth(), i.getHeight(), i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth()));
            } catch (IOException x) { throw new UncheckedIOException(x); }
        }
    }

    public static void main(String[] a) throws Exception {
        Icons icons = new Icons();
        List<String> missing;
        try (ZipFile z = new ZipFile(a[0])) { missing = IconFinder.find(new Zip(z), null, icons, false); }
        Files.writeString(Path.of(a[1]), icons.table());
        System.out.println(icons.ids().size() + " icons, " + icons.textures(false).size() + " textures; no picture: " + missing);
    }
}
