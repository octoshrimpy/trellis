package dev.trellis.paper;

import dev.trellis.core.Source;
import dev.trellis.core.Zip;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.bukkit.Server;
import org.bukkit.World;

/**
 * Finds layout files. Minecraft ignores datapack folders it doesn't know, and Paper offers no way to read
 * them, so this class reads them from the world's {@code datapacks} folder. Paper tells which packs are
 * on and in which order. Only this class knows about that folder.
 */
final class DataFiles {
    /** @param files {@code data/<namespace>/<kind>/<name>.<ending>} to text */
    record Pack(String name, Map<String, String> files, List<String> problems) {}

    private static final Set<String> KINDS = Set.of("layouts", "components", "themes");
    private static final int MAX_FILES = 5000;

    private DataFiles() {}

    /** The active datapacks with their layout files, lowest priority first. */
    static List<Pack> datapacks(Server server) {
        Path folder = null;
        try { folder = server.getLevelDirectory().resolve("datapacks"); }
        catch (RuntimeException | LinkageError e) {
            List<World> worlds = server.getWorlds();
            if (!worlds.isEmpty()) folder = worlds.get(0).getWorldFolder().toPath().resolve("datapacks");
        }
        List<Pack> out = new ArrayList<>();
        if (folder == null) return out;
        for (var p : server.getDatapackManager().getEnabledPacks())
            if (p.getName().startsWith("file/")) out.add(read(p.getName().substring(5), folder.resolve(p.getName().substring(5))));
        return out;
    }

    /** Reads one pack: a folder or a ZIP file. */
    static Pack read(String name, Path at) {
        Pack out = new Pack(name, new TreeMap<>(), new ArrayList<>());
        try {
            if (Files.isDirectory(at)) folder(at, at.resolve("data"), "", out);
            else if (Files.isRegularFile(at)) zip(at, out);
        } catch (IOException | RuntimeException e) {
            out.problems.add(name + ": can't be read: " + e.getMessage());
        }
        return out;
    }

    private static void folder(Path base, Path data, String prefix, Pack out) throws IOException {
        if (!Files.isDirectory(data)) return;
        // symbolic links aren't followed, so a pack can't reach outside its folder
        try (Stream<Path> all = Files.walk(data, 24)) {
            for (Path f : (Iterable<Path>) all.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))::iterator) {
                String path = prefix + base.relativize(f).toString().replace('\\', '/');
                if (!wanted(path, out)) continue;
                try (InputStream in = Files.newInputStream(f)) { add(path, in, out); }
            }
        }
    }

    private static void zip(Path at, Pack out) throws IOException {
        try (ZipFile z = new ZipFile(at.toFile())) {
            for (ZipEntry e : (Iterable<ZipEntry>) z.stream().map(x -> (ZipEntry) x)::iterator) {
                if (e.isDirectory() || !Zip.safe(e.getName()) || !wanted(e.getName(), out)) continue;
                try (InputStream in = z.getInputStream(e)) { add(e.getName(), in, out); }
            }
        }
    }

    /** The plugin's own folder: {@code layouts/shop/main.yml} is the layout {@code trellis:shop/main}. */
    static Pack own(Path folder) {
        Pack out = new Pack("plugins/" + folder.getFileName(), new TreeMap<>(), new ArrayList<>());
        for (String kind : KINDS) {
            try { folder(folder, folder.resolve(kind), "data/trellis/", out); }
            catch (IOException | RuntimeException e) { out.problems.add(kind + ": can't be read: " + e.getMessage()); }
        }
        return out;
    }

    private static boolean wanted(String path, Pack out) {
        String[] s = path.split("/", 4);
        if (s.length < 4 || !s[0].equals("data") || !KINDS.contains(s[2])) return false;
        if (!path.endsWith(".json") && !path.endsWith(".yml") && !path.endsWith(".yaml")) return false;
        if (!(s[1] + s[3]).matches("[a-z0-9_./-]+")) { out.problems.add(out.name + ": " + path + ": names may only have a-z, 0-9, _, - and ."); return false; }
        if (out.files.size() >= MAX_FILES) { if (out.files.size() == MAX_FILES) out.problems.add(out.name + ": more than " + MAX_FILES + " files; the rest is ignored"); return false; }
        return true;
    }

    private static void add(String path, InputStream in, Pack out) throws IOException {
        byte[] b = in.readNBytes(Source.MAX_LENGTH + 1);
        if (b.length > Source.MAX_LENGTH) { out.problems.add(out.name + ": " + path + ": larger than 1 MB"); return; }
        out.files.put(path, new String(b, StandardCharsets.UTF_8));
    }
}
