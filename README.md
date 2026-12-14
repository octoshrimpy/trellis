# Trellis

Layouts for Minecraft's dialogs: columns, grids, cards, item icons, toggles, sliders, tabs, lists and
more. You describe what goes next to what; Trellis works out the pixels. Write layouts in YAML, JSON,
Skript or Java, or draw them in the browser studio.

![A two-column changelog](docs/proof-changelog.png)

| | |
|---|---|
| Server | Paper 26.3 with Java 25 (other versions are untested; dialogs need a matching client) |
| Players | Unmodified Minecraft 26.3, with the server's resource pack |
| Optional | CraftEngine, Skript 2.17 |

## Five-minute start

1. Put `Trellis-1.0.0.jar` into the server's `plugins` folder and start the server.
2. Players get the fonts as a resource pack. Trellis offers it on port **8127**, so open that port.
   With CraftEngine nothing has to be opened: the fonts go into its pack (run `/ce reload pack` once).
   Other ways are in [Server](docs/server.md#the-resource-pack).
3. Save this as `plugins/Trellis/layouts/welcome.yml`:

   ```yaml
   title: Welcome
   width: 340
   body:
     - grid: 2
       children:
         - entry: Critter buckets
           icon: water_bucket
           text: Carry small animals in buckets.
         - entry: Mob cards
           icon: name_tag
           text: View mob health, age and equipment.
         - entry: Drinkable XP
           icon: experience_bottle
           text: Bottles drink in half the time.
         - entry: Uncrafting
           icon: honeycomb
           text: Honeycomb, quartz and wool go back.
   actions:
     - button: Close
   ```

4. Run `/layout reload`, then `/layout show <your name> trellis:welcome`.

Made a mistake? `/layout validate` names the file, the line and the likely fix.

## Documentation

- [Writing layouts](docs/layouts.md): layout properties, values, data, events, themes, reusable components
- [Component reference](docs/components.md): every component, property, action and theme token
- [Server](docs/server.md): commands, permissions, config, resource pack, CraftEngine, datapacks, troubleshooting
- For developers: [Datapacks](docs/datapacks.md), [Skript](docs/skript.md) and [Java](docs/java.md)
- [Studio](docs/studio.md): the visual editor, and what each export can do
- [Limitations](docs/limitations.md)
- [Acceptance checklist](docs/acceptance.md): what to look at in the game before relying on a new version

Examples: [layouts](examples), a [datapack](examples/datapack), and [Skript](examples/skript/README.md), with a guide to borders.

## Building

Needs JDK 25, Gradle 9.3 and, for comparing the studio with the server, Node.js.

```sh
gradle build             # everything, with all tests
gradle :paper:jar        # paper/build/libs/Trellis-1.0.0.jar
gradle :studio:page      # studio/build/trellis-studio.html, one file that works offline
gradle :core:reference   # docs/components.md and schema/layout.schema.json
node tools/studio-test.mjs <chromium>   # clicks through the built studio
tools/preview.sh <folder> <layouts…>    # draws layouts to PNG
```

## How it works

- `core` reads layouts, measures and arranges them, keeps the values of controls, and turns the result
  into text in small bitmap fonts whose characters sit at exact pixels. It has no dependencies.
- `paper` runs `core` on the server, sends the dialog, and checks every click against what it sent.
- `studio` is the same `core` compiled to JavaScript plus a page around it. The build compares both.

## Licences

Trellis is under the [MIT licence](LICENSE). The letters are drawn from
[monogram](assets/font/LICENSE-monogram-CC0.txt) (CC0). One test class is adapted from MockBukkit (MIT; see
its header). Nothing from Minecraft is included: item pictures come from the player's own game.
