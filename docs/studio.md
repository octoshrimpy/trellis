# Studio

Open `studio/build/trellis-studio.html` (made by `gradle :studio:page`) in a current browser. It is one file, needs no
internet and no server, and sends nothing anywhere. `.github/workflows/studio.yml` can put it on GitHub Pages; it only runs
when started by hand.

It runs the plugin's own code, so wrapping, sizes and positions are the server's. The build checks this with all examples.

- **Left:** the files of the project, and the components of the open one. Add, copy, move (`Alt`+arrows), wrap in a container.
- **Middle:** the preview at different window sizes. **Select** picks and, inside a `canvas`, drags components. **Try** uses the
  controls; events are listed below. *Bounds* shows every component's box, *Click areas* what reacts to the mouse.
- **Right:** all properties. `{{ }}` switches a field to an expression. Pointing at a name explains it.
- **Source:** the same as YAML or JSON, editable both ways. Comments in YAML are lost when you change something in the other panels.

`Ctrl`+`Z`, `Ctrl`+`Shift`+`Z`, `Ctrl`+`D`, `Delete` and `Ctrl`+`S` do the usual. The project is kept in this browser;
**Save project** gives you a file.

## Import

Saved projects, layouts (JSON, YAML), datapacks, PNG pictures, and resource packs such as the one CraftEngine makes. Import
Minecraft's client `.jar` (in the launcher's `versions` folder) to see real item pictures; until then they are grey boxes with letters.

## What each export can do

The text next to **Source** says what the layout needs; pointing at it lists the reasons.

| | Plugin needed | Can be imported again |
|---|---|---|
| Layout as YAML or JSON, datapack for the plugin | yes | yes |
| Skript | yes | no |
| Minecraft dialog, vanilla datapack | no, only the resource pack | no |
| Resource pack, files for CraftEngine | | |

A layout works **without the plugin** when it only shows things, closes, opens other dialogs, or runs one command per click.
Values, drafts, lists with pages, `emit` and everything else that remembers something need the plugin, and the studio says which
part it is. Texts with `{{ }}` keep the example data. A vanilla dialog is opened with `/dialog show <player> <id>`.

Skript has no words for a few things, such as components inside the layout; the studio lists them instead of leaving them out.
