package dev.trellis.paper;

import com.sun.net.httpserver.HttpServer;
import dev.trellis.core.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Builds the resource pack with the fonts, and gets it to players when no other plugin does that. */
final class Packs {
    private static final UUID ID = UUID.nameUUIDFromBytes("trellis".getBytes(StandardCharsets.UTF_8));
    private static final long MAX_PACK = 200_000_000;

    private final Path folder;
    private final Settings settings;
    private final Logger log;
    private final Set<UUID> loaded = new HashSet<>();
    private final boolean craftEngine;
    /** Players who joined before CraftEngine's pack had our fonts, until they load a pack again. */
    private final Set<UUID> outdated = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Icons of the game that were asked for while drawing. Players' clients keep about 20 KB for each in every text row, so only these are in the pack. */
    private final Set<String> asked = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Words of the layout files; the ids of icons among them are in the pack from the start. */
    volatile Set<String> named = Set.of();
    /** Icons of the game in {@link #file}, and in the file CraftEngine took last. */
    private volatile Set<String> inFile, taken;
    private HttpServer http;
    private volatile byte[] zip = {};
    private volatile String hash = "";

    Packs(Path folder, Settings settings, boolean craftEngine, Logger log) {
        this.folder = folder; this.settings = settings; this.craftEngine = craftEngine; this.log = log;
        try { if (Files.isRegularFile(askedFile())) asked.addAll(Files.readAllLines(askedFile())); }
        catch (IOException e) { log.warning("cache/icons.txt can't be read: " + e.getMessage()); }
    }

    private Path askedFile() { return folder.resolve("cache/icons.txt"); }

    /** Remembers an icon for the next pack. An uploaded pack only changes on /layout reload, so there it is written down by {@link #build}. */
    private void ask(String id) {
        if (!asked.add(id) || delivery().equals("url") || delivery().equals("manual")) return;
        try {
            Files.createDirectories(askedFile().getParent());
            Files.writeString(askedFile(), id + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) { log.warning("cache/icons.txt can't be written: " + e.getMessage()); }
    }

    private Set<String> wanted(Icons icons) {
        Set<String> out = new TreeSet<>();
        for (String id : icons.vanillaIds()) if (asked.contains(id) || named.contains(id) || settings.icon(id)) out.add(id);
        return out;
    }

    /** The icons that players can see with the pack they get now. */
    Icons drawable(Icons icons) {
        Set<String> there = inFile;
        if (delivery().equals("craftengine")) try {
            // an empty file is from a version that had every icon in the pack
            there = !Files.exists(merged()) || Files.size(merged()) == 0 ? null : new HashSet<>(Files.readAllLines(merged()));
        } catch (IOException e) { log.warning("cache/craftengine-merged can't be read: " + e.getMessage()); }
        return icons.keep(there == null ? id -> true : there::contains, this::ask);
    }

    /** The pack for CraftEngine, with the icons that were asked for since it was made. */
    synchronized Path take() throws IOException {
        Map<String, IconFinder.Image> pixels = new HashMap<>();
        Icons icons = icons(pixels);
        if (!wanted(icons).equals(inFile)) build(icons, pixels);
        taken = inFile;
        return file();
    }

    /** craftengine, builtin, url or manual. */
    String delivery() { return settings.delivery.equals("auto") ? craftEngine ? "craftengine" : "builtin" : settings.delivery; }

    Path file() { return folder.resolve("trellis-pack.zip"); }

    /** Vanilla icons, and those of the {@code images} and {@code packs} folders and CraftEngine. What can be drawn on sheets of ours goes to {@code pixels}. */
    Icons icons(Map<String, IconFinder.Image> pixels) {
        Icons icons;
        try (InputStream in = Icons.class.getResourceAsStream("/vanilla-icons.txt")) {
            icons = Icons.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) { throw new UncheckedIOException(e); }
        Path images = folder.resolve("images"), packs = folder.resolve("packs"), ce = craftEngineIcons();
        try {
            if (Files.isRegularFile(ce)) merge(icons, Files.readString(ce));
            if (Files.isRegularFile(craftEngineTextures())) pixels(icons, new Assets(Zip.read(Files.readAllBytes(craftEngineTextures()), Zip.MAX_BYTES)), pixels);
            for (Path p : list(packs, ".zip")) {
                if (Files.size(p) > MAX_PACK) { log.warning(p.getFileName() + " is larger than 200 MB and was skipped"); continue; }
                try {
                    Assets a = new Assets(Zip.read(Files.readAllBytes(p), Zip.MAX_BYTES));
                    IconFinder.find(a, null, icons, true);
                    pixels(icons, a, pixels);
                }
                catch (IOException | RuntimeException e) { log.warning("packs/" + p.getFileName() + " can't be read: " + e.getMessage()); }
            }
            for (Path p : list(images, ".png")) {
                String name = images.relativize(p).toString().replace('\\', '/');
                name = name.substring(0, name.length() - 4);
                byte[] png = Files.size(p) > 2_000_000 ? null : Files.readAllBytes(p);
                IconFinder.Image i = png == null || !name.matches("[a-z0-9_./-]+") ? null : image(png);
                if (i == null || i.height() < 7 || i.height() > 256 || i.width() > 256) {
                    log.warning("images/" + name + ".png was skipped: it has to be a PNG of 7 to 256 pixels in height and at most 256 in width, named with a-z, 0-9, _ and -");
                    continue;
                }
                IconFinder.addImage(icons, "trellis:" + name, "trellis:image/" + name + ".png", i);
                pixels.put("trellis:image/" + name + ".png", i);
            }
        } catch (IOException | IllegalStateException e) {
            log.warning("Some pictures could not be read: " + e.getMessage());
        }
        return icons;
    }

    /** Is there once CraftEngine has made a pack with our fonts in it. It keeps serving its old pack until someone makes a new one. */
    private Path merged() { return folder.resolve("cache/craftengine-merged"); }

    private Path craftEngineTextures() { return folder.resolve("cache/craftengine-textures.zip"); }

    private static String path(Icons.Layer l) { return "assets/" + l.texture().replaceFirst(":", "/textures/"); }

    private static void pixels(Icons icons, Assets from, Map<String, IconFinder.Image> to) {
        for (Icons.Layer l : icons.textures(true)) {
            IconFinder.Image i = to.containsKey(l.texture()) ? null : from.image(path(l));
            if (i != null) to.put(l.texture(), i);
        }
    }

    private Path craftEngineIcons() { return folder.resolve("cache/craftengine-icons.txt"); }

    /** Adds the lines of another icon table, whose textures are in another pack. */
    static void merge(Icons into, String table) {
        Icons more = Icons.parse(table);
        for (String id : more.ids()) {
            List<Icons.Layer> l = new ArrayList<>();
            for (Icons.Layer x : more.get(id).layers()) l.add(into.layer(x.texture(), x.width(), x.height(), x.frames(), x.tint(), x.advance(), true));
            into.add(id, l);
        }
    }

    /** Reads the icons of the pack CraftEngine just made. @return whether they differ from the ones our fonts were built with */
    boolean craftEngine(Path pack, Collection<UUID> online) throws IOException {
        boolean has = Files.isDirectory(pack.resolve("assets/trellis/font"));
        if (has && !Files.exists(merged())) {
            outdated.addAll(online);
            Files.createDirectories(merged().getParent());
            Files.createFile(merged());
            log.info("The dialog fonts are in CraftEngine's pack");
        } else if (!has) {
            Files.deleteIfExists(merged());
            log.warning("CraftEngine made a pack without the dialog fonts, so players get Minecraft's own buttons");
        }
        boolean others = has && taken != null && changed(merged(), ("# Minecraft's icons in CraftEngine's pack\n" + String.join("\n", taken)).getBytes(StandardCharsets.UTF_8));
        Icons found = new Icons();
        Folder files = new Folder(pack);
        IconFinder.find(files, null, found, true);
        // the game's own items are known already; what a pack changes about them is drawn from its textures anyway
        StringBuilder b = new StringBuilder();
        for (String line : found.table().split("\n")) if (line.substring(0, Math.max(0, line.indexOf('|'))).replace("sprite:", "").contains(":") && !line.startsWith("trellis:")) b.append(line).append('\n');
        Map<String, byte[]> used = new TreeMap<>();
        for (Icons.Layer l : Icons.parse(b.toString()).textures(false)) {
            byte[] png = Zip.safe(path(l)) ? files.bytes(path(l)) : null;
            if (png != null) used.put(path(l), png);
        }
        Files.createDirectories(craftEngineIcons().getParent());
        // both, because a texture can change while the list stays the same
        return others | changed(craftEngineIcons(), b.toString().getBytes(StandardCharsets.UTF_8)) | changed(craftEngineTextures(), Zip.write(used));
    }

    private static boolean changed(Path at, byte[] now) throws IOException {
        if (Files.isRegularFile(at) && Arrays.equals(Files.readAllBytes(at), now)) return false;
        Files.write(at, now);
        return true;
    }

    private static List<Path> list(Path folder, String ending) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> s = Files.walk(folder, 8)) { return s.filter(p -> p.toString().endsWith(ending) && Files.isRegularFile(p)).sorted().limit(2000).toList(); }
    }

    /** Builds the pack, and writes it only when something changed: CraftEngine goes by the file's date. @return whether it did */
    synchronized boolean build(Icons icons, Map<String, IconFinder.Image> pixels) throws IOException {
        Set<String> wanted = wanted(icons);
        Files.createDirectories(askedFile().getParent());
        changed(askedFile(), asked.stream().sorted().map(id -> id + "\n").collect(java.util.stream.Collectors.joining()).getBytes(StandardCharsets.UTF_8));
        byte[] z = Zip.write(Pack.build(icons.keep(wanted::contains, id -> { }), Map.of(), pixels, !delivery().equals("craftengine")));
        zip = z;
        inFile = wanted;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(z)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (Files.isRegularFile(file()) && Arrays.equals(Files.readAllBytes(file()), z)) return false;
        Files.createDirectories(folder);
        Path tmp = folder.resolve("trellis-pack.zip.tmp");
        Files.write(tmp, z);
        Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
        return true;
    }

    void start() throws IOException {
        if (!delivery().equals("builtin")) return;
        http = HttpServer.create(new InetSocketAddress(settings.port), 0);
        // one file, from memory: no path of a request is ever looked up on disk
        http.createContext("/", x -> {
            try (x) {
                byte[] body = zip;
                boolean ok = x.getRequestURI().getPath().equals("/" + hash + ".zip") && (x.getRequestMethod().equals("GET") || x.getRequestMethod().equals("HEAD"));
                if (!ok) { x.sendResponseHeaders(404, -1); return; }
                x.getResponseHeaders().set("Content-Type", "application/zip");
                if (x.getRequestMethod().equals("HEAD")) { x.sendResponseHeaders(200, -1); return; }
                x.sendResponseHeaders(200, body.length);
                x.getResponseBody().write(body);
            }
        });
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.start();
    }

    void stop() { if (http != null) http.stop(0); http = null; }

    int port() { return http == null ? -1 : http.getAddress().getPort(); }

    String hash() { return hash; }

    /** Offers the pack to a player; they can decline it unless it is required. */
    void send(Player p) {
        String d = delivery(), url;
        if (d.equals("url")) url = settings.url;
        else if (d.equals("builtin") && http != null) {
            InetSocketAddress used = p.getVirtualHost(); // the address the player typed to get here
            String host = !settings.host.isEmpty() ? settings.host : used == null ? "127.0.0.1" : used.getHostString();
            url = "http://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + port() + "/" + hash + ".zip";
        } else return;
        try {
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(ResourcePackInfo.resourcePackInfo(ID, URI.create(url), hash))
                .required(settings.required).replace(false).prompt(settings.prompt.isEmpty() ? null : PaperDisplay.markup(settings.prompt)).build());
        } catch (IllegalArgumentException e) {
            log.warning("pack.host or pack.url in config.yml doesn't make a valid address: " + url);
        }
    }

    /** @return whether this player's dialogs can be drawn properly from now on */
    boolean status(PlayerResourcePackStatusEvent e) {
        boolean ours = delivery().equals("craftengine") || e.getID().equals(ID);
        if (!ours) return false;
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> { outdated.remove(e.getPlayer().getUniqueId()); return loaded.add(e.getPlayer().getUniqueId()); }
            case DISCARDED -> { if (e.getID().equals(ID)) loaded.remove(e.getPlayer().getUniqueId()); }
            default -> { }
        }
        return false;
    }

    /** With "manual" the server can't know, and it is the owner who says that everyone has the fonts. */
    boolean has(Player p) {
        // Floodgate gives Bedrock players ids that start with zeros. Geyser says they loaded the pack, but it is none for them
        if (p.getUniqueId().getMostSignificantBits() == 0) return false;
        return switch (delivery()) {
            case "manual" -> true;
            // which pack a player loaded isn't said, and one loaded while joining is only known by hasResourcePack
            case "craftengine" -> Files.exists(merged()) && !outdated.contains(p.getUniqueId()) && (loaded.contains(p.getUniqueId()) || p.hasResourcePack());
            default -> loaded.contains(p.getUniqueId());
        };
    }

    void forget(Player p) { loaded.remove(p.getUniqueId()); outdated.remove(p.getUniqueId()); }

    static IconFinder.Image image(byte[] png) {
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            Iterator<ImageReader> r = ImageIO.getImageReadersByFormatName("png");
            ImageReader reader = r.next();
            try {
                reader.setInput(in);
                // checked before the pixels are unpacked
                if (reader.getWidth(0) > 4096 || reader.getHeight(0) > 4096) return null;
                BufferedImage i = reader.read(0);
                return new IconFinder.Image(i.getWidth(), i.getHeight(), i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth()));
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) { return null; }
    }

    /** A pack that was read into memory. */
    record Assets(Map<String, byte[]> files) implements IconFinder.Files {
        @Override public Collection<String> paths() { return files.keySet(); }
        @Override public String text(String p) { byte[] b = files.get(p); return b == null ? null : new String(b, StandardCharsets.UTF_8); }
        @Override public IconFinder.Image image(String p) { byte[] b = files.get(p); return b == null ? null : Packs.image(b); }
    }

    /** A pack in a folder, which may be in a file system that only exists in memory. */
    record Folder(Path root) implements IconFinder.Files {
        @Override public Collection<String> paths() {
            try (Stream<Path> s = Files.walk(root)) { return s.filter(Files::isRegularFile).limit(Zip.MAX_FILES).map(p -> root.relativize(p).toString().replace('\\', '/')).toList(); }
            catch (IOException e) { throw new UncheckedIOException(e); }
        }
        private byte[] bytes(String p) {
            try { Path f = root.resolve(p); return Files.isRegularFile(f) && Files.size(f) < 10_000_000 ? Files.readAllBytes(f) : null; }
            catch (IOException e) { return null; }
        }
        @Override public String text(String p) { byte[] b = bytes(p); return b == null ? null : new String(b, StandardCharsets.UTF_8); }
        @Override public IconFinder.Image image(String p) { byte[] b = bytes(p); return b == null ? null : Packs.image(b); }
    }
}
