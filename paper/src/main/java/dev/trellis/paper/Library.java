package dev.trellis.paper;

import dev.trellis.core.*;
import java.util.*;

/** Every layout, component and theme of the server, read once per reload. Immutable. */
final class Library {
    /** @param origin the pack or folder it comes from */
    record Entry(String id, Layout layout, List<Problems.Problem> problems, String origin) {
        boolean broken() { return problems.stream().anyMatch(Problems.Problem::error); }
    }

    final Map<String, Entry> layouts = new TreeMap<>();
    final Map<String, Layout.Template> components = new TreeMap<>();
    final Map<String, Theme> themes = new TreeMap<>();
    /** Every word in the files, some of which are ids of icons. */
    final Set<String> words = new HashSet<>();
    /** Mistakes in components and themes, and files that could not be read. */
    final List<String> problems = new ArrayList<>();

    /** @param packs lowest priority first; a later pack's file replaces an earlier one of the same id */
    static Library read(List<DataFiles.Pack> packs) {
        Library out = new Library();
        Map<String, Object[]> winners = new TreeMap<>(); // "kind ns:name" → pack name, path, text
        for (DataFiles.Pack pack : packs) {
            out.problems.addAll(pack.problems());
            pack.files().forEach((path, text) -> {
                String[] s = path.split("/", 4); // data/<namespace>/<kind>/<name>.<ending>
                String id = s[1] + ":" + s[3].substring(0, s[3].lastIndexOf('.'));
                Object[] old = winners.put(s[2] + " " + id, new Object[] {pack.name(), path, text});
                if (old != null && old[0].equals(pack.name())) out.problems.add(pack.name() + ": " + old[1] + " and " + path + " are both '" + id + "'; only the second is used");
            });
        }
        winners.forEach((key, w) -> {
            String kind = key.substring(0, key.indexOf(' ')), id = key.substring(key.indexOf(' ') + 1);
            Problems p = new Problems((String) w[1]);
            for (String word : ((String) w[2]).split("[^a-z0-9_:/]+")) out.words.add(word.replaceFirst("^minecraft:", ""));
            try {
                Object source = Source.parse((String) w[2]);
                switch (kind) {
                    case "layouts" -> { Layout l = Layout.read(source, p); out.layouts.put(id, new Entry(id, l, p.list(), (String) w[0])); return; }
                    case "components" -> out.components.put(id, Layout.template(id, source, "", 1, p));
                    default -> out.themes.put(id, Theme.read(source, p));
                }
            } catch (Source.ParseException e) {
                p.error(e.line, "", e.getMessage());
                if (kind.equals("layouts")) { out.layouts.put(id, new Entry(id, Layout.read(Map.of(), new Problems("")), p.list(), (String) w[0])); return; }
            }
            p.list().forEach(x -> out.problems.add(w[0] + ": " + x));
        });
        return out;
    }
}
