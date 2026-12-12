package dev.trellis.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** ZIP files in memory. The same files always give the same bytes, so a pack's hash only changes with its content. */
public final class Zip {
    /** Limits for archives that come from outside. */
    public static final int MAX_FILES = 60_000;
    public static final long MAX_BYTES = 400_000_000L;

    private Zip() {}

    public static byte[] write(Map<String, byte[]> files) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (var f : files.entrySet()) {
                ZipEntry e = new ZipEntry(f.getKey());
                e.setTime(1_767_225_600_000L);
                z.putNextEntry(e);
                z.write(f.getValue());
                z.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    /** Whether a path inside an archive stays inside it. */
    public static boolean safe(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0 || path.indexOf('\0') >= 0) return false;
        for (String s : path.split("/")) if (s.equals("..") || s.equals(".")) return false;
        return true;
    }

    /** Reads an archive, refusing unsafe paths and archives that unpack to more than {@code maxBytes}. */
    public static Map<String, byte[]> read(byte[] zip, long maxBytes) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        long total = 0;
        byte[] buf = new byte[8192];
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                if (!safe(e.getName())) throw new IOException("unsafe path in archive: " + e.getName());
                if (out.size() >= MAX_FILES) throw new IOException("more than " + MAX_FILES + " files in the archive");
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                for (int n; (n = in.read(buf)) > 0; ) {
                    total += n;
                    if (total > maxBytes) throw new IOException("the archive unpacks to more than " + maxBytes / 1_000_000 + " MB");
                    b.write(buf, 0, n);
                }
                out.put(e.getName(), b.toByteArray());
            }
        }
        return out;
    }
}
