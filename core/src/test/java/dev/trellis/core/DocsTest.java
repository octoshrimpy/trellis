package dev.trellis.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.junit.jupiter.api.Test;

/** Every whole layout, theme and component in the documentation has to work. */
class DocsTest {
    @Test void yamlInTheDocs() throws Exception {
        Path root = Path.of(System.getProperty("trellis.root"));
        int n = 0;
        for (String f : List.of("README.md", "docs/layouts.md", "examples/skript/README.md")) {
            Matcher m = Pattern.compile("(?m)^( *)```yaml\\n([\\s\\S]*?)^ *```").matcher(Files.readString(root.resolve(f)));
            while (m.find()) {
                String text = m.group(2).replaceAll("(?m)^" + m.group(1), "");
                Problems p = new Problems(f);
                if (text.startsWith("tokens:")) Theme.read(Source.parse(text), p);
                else if (text.startsWith("params:")) Layout.template("ware", Source.parse(text), "ware", 1, p);
                else if (!text.startsWith("- ")) {
                    Layout l = Layout.parse(text, p);
                    Session s = new Session(l, () -> LayoutTest.ICONS);
                    s.data.put("player", Map.of("name", "Steve", "level", 3L));
                    p.addAll(s.render().problems());
                }
                assertEquals(List.of(), p.list(), text);
                n++;
            }
        }
        assertTrue(n >= 10, n + " examples found");
    }
}
