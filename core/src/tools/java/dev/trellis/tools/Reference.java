package dev.trellis.tools;

import dev.trellis.core.*;
import dev.trellis.core.Components.*;
import java.nio.file.*;
import java.util.*;

/** Writes the JSON Schema and the component reference from the component table. Argument: project folder. */
public final class Reference {
    static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static Map<String, Object> schema(Prop p) {
        // every property may also be text with {{ }}
        Object bound = obj("type", "string", "pattern", "\\{\\{");
        Map<String, Object> m = switch (p.kind()) {
            case INT -> obj("anyOf", List.of(obj("type", "integer"), bound));
            case NUMBER -> obj("anyOf", List.of(obj("type", "number"), bound));
            case BOOL -> obj("anyOf", List.of(obj("type", "boolean"), bound));
            case CHOICE -> obj("anyOf", List.of(obj("enum", p.choices().stream().map(c -> p.name().equals("size") ? (Object) 16L : c).toList()), bound));
            case SIZE -> obj("anyOf", List.of(obj("type", "integer", "minimum", 0L), obj("enum", List.of("auto", "fill")), obj("type", "string", "pattern", "^[0-9]+%$|\\{\\{")));
            case INSETS -> obj("anyOf", List.of(obj("type", "integer"), obj("type", "array", "items", obj("type", "integer"), "minItems", 2L, "maxItems", 4L), bound));
            case RANGE -> obj("type", "array", "minItems", 2L, "maxItems", 2L);
            case OPTIONS -> obj("anyOf", List.of(obj("type", "array"), obj("type", "object"), bound));
            case LIST -> obj("anyOf", List.of(obj("type", "array"), bound));
            case COLOR, KEY -> obj("type", List.of("string", "integer"));
            case TEXT -> obj("type", List.of("string", "number", "boolean", "null"));
            case NODES -> obj("$ref", "#/$defs/components");
            case STYLE -> obj("anyOf", List.of(obj("type", "string"), obj("type", "array", "items", obj("type", "string"))));
            default -> obj();
        };
        m.put("description", p.doc());
        if (p.def() != null && !(p.def() instanceof String s && s.isEmpty())) m.put("default", p.name().equals("size") && p.kind() == Kind.CHOICE ? 16L : p.def());
        return m;
    }

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]);
        List<Object> any = new ArrayList<>(List.of(obj("type", List.of("string", "number"), "description", "Short for a text component.")));
        Map<String, Object> defs = new LinkedHashMap<>();
        defs.put("components", obj("anyOf", List.of(obj("type", "array", "items", obj("$ref", "#/$defs/component")), obj("$ref", "#/$defs/component"))));
        defs.put("component", obj("anyOf", any));
        Map<String, Object> shared = new LinkedHashMap<>(), actions = new LinkedHashMap<>();
        Components.SHARED.values().forEach(p -> shared.put(p.name(), schema(p)));
        Components.ACTIONS.forEach((k, v) -> actions.put(k, obj("description", v)));
        defs.put("shared", shared);
        defs.put("actions", actions);
        for (Comp c : Components.all()) {
            Map<String, Object> props = new LinkedHashMap<>();
            c.props().values().forEach(p -> { if (!p.name().equals(c.main())) props.put(p.name(), schema(p)); });
            Components.SHARED.values().forEach(p -> props.putIfAbsent(p.name(), obj("$ref", "#/$defs/shared/" + p.name())));
            if (c.children()) { props.put("children", obj("$ref", "#/$defs/components")); props.put("template", obj("$ref", "#/$defs/components", "description", "Another name for children.")); }
            if (c.name().equals("button") || c.name().equals("card")) { Components.ACTIONS.forEach((k, v) -> props.putIfAbsent(k, obj("$ref", "#/$defs/actions/" + k))); props.put("args", obj("type", "object", "description", "Arguments of emit.")); }
            Map<String, Object> main = c.main().equals("children") ? obj("$ref", "#/$defs/components") : c.props().containsKey(c.main()) ? schema(c.props().get(c.main())) : obj();
            if (!main.containsKey("$ref")) { if (main.containsKey("anyOf")) { List<Object> l = new ArrayList<>(Values.list(main.get("anyOf"))); l.add(obj("type", "null")); main.put("anyOf", l); } }
            Map<String, Object> shortForm = new LinkedHashMap<>(Map.of(c.name(), main));
            props.forEach(shortForm::putIfAbsent);
            Map<String, Object> longForm = obj("type", obj("const", c.name()));
            if (c.props().containsKey(c.main())) longForm.put(c.main(), schema(c.props().get(c.main())));
            longForm.putAll(props);
            boolean open = c.name().equals("use");
            defs.put(c.name(), obj("description", c.doc(), "anyOf", List.of(
                obj("type", "object", "required", List.of(c.name()), "properties", shortForm, "additionalProperties", open),
                obj("type", "object", "required", List.of("type"), "properties", longForm, "additionalProperties", open))));
            any.add(obj("$ref", "#/$defs/" + c.name()));
        }
        Map<String, Object> top = new LinkedHashMap<>();
        Components.LAYOUT.values().forEach(p -> top.put(p.name(), schema(p)));
        Files.createDirectories(root.resolve("schema"));
        Files.writeString(root.resolve("schema/layout.schema.json"), Writer.json(obj("$schema", "https://json-schema.org/draft/2020-12/schema", "title", "Trellis layout",
            "type", "object", "properties", top, "additionalProperties", false, "$defs", defs)));

        StringBuilder b = new StringBuilder("# Component reference\n\nMade from the component table in `core/.../Components.java` by `gradle :core:reference`. Don't edit by hand.\n\n"
            + "Write a component as `name: value`, followed by its other properties. **Value** below is what stands after the name. "
            + "The long form is `type: name` with every property by its own name. Any property can hold `{{ }}`.\n\n## Layout\n\n");
        table(b, Components.LAYOUT.values(), "");
        b.append("\n## Properties of every component\n\n");
        table(b, Components.SHARED.values(), "");
        b.append("\n## Actions\n\nUse them in `on`, or directly on a `button` or `card`.\n\n| Action | What it does |\n|---|---|\n");
        Components.ACTIONS.forEach((k, v) -> b.append("| `").append(k).append("` | ").append(v).append(" |\n"));
        String group = "";
        for (Comp c : Components.all()) {
            if (!c.group().equals(group)) { group = c.group(); b.append("\n## ").append(Character.toUpperCase(group.charAt(0))).append(group.substring(1)).append("\n"); }
            b.append("\n### ").append(c.name()).append("\n\n").append(c.doc()).append(c.children() ? " Has children." : "").append("\n\n");
            b.append("Value: ").append(c.main().equals("children") ? "its children" : "`" + c.main() + "`").append("\n");
            if (!c.props().isEmpty()) { b.append("\n"); table(b, c.props().values(), c.main()); }
        }
        b.append("\n## Theme tokens\n\nColors unless marked. Use a color token by name anywhere a color is expected.\n\n| Token | Vanilla theme |\n|---|---|\n");
        Theme.VANILLA.tokens.forEach((k, v) -> b.append("| `").append(k).append("` | ").append(k.equals("frameBlock") ? "`none`, or " + String.join(", ", Theme.BLOCKS.subList(1, Theme.BLOCKS.size()).stream().map(s -> "`" + s + "`").toList()) : v instanceof String ? "`" + v + "`" : v + (v instanceof Boolean ? "" : k.equals("controlWidth") ? " %" : " px")).append(" |\n"));
        b.append("\nNamed styles of the vanilla theme: ").append(String.join(", ", Theme.VANILLA.styles.keySet().stream().map(s -> "`" + s + "`").toList())).append(".\n\nSymbols: ")
            .append(String.join(", ", Components.get("symbol").props().get("symbol").choices().stream().map(s -> "`" + s + "`").toList())).append(".\n");
        Files.writeString(root.resolve("docs/components.md"), b.toString());
    }

    static void table(StringBuilder b, Collection<Prop> props, String main) {
        b.append("| Property | Kind | Default | |\n|---|---|---|---|\n");
        for (Prop p : props) b.append("| `").append(p.name()).append('`').append(p.name().equals(main) ? " (value)" : "").append(" | ")
            .append(p.kind() == Kind.CHOICE ? p.choices().size() > 8 ? "name" : String.join(", ", p.choices()) : p.kind().toString().toLowerCase().replace("nodes", "components")).append(" | ")
            .append(p.def() == null || "".equals(p.def()) ? "" : "`" + p.def() + "`").append(" | ").append(p.doc()).append(" |\n");
    }
}
