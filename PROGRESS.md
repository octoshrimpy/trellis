# Progress

**Current phase:** 7, validation. Everything is built; what's left needs a Minecraft client (see *Remaining*).

## Completed
- Phase 0–1: research, licences, rendering proof (seen in a 26.3 client).
- Phase 2: layout language (YAML and JSON), measuring and arranging, components, vanilla export, JSON Schema, generated reference.
- Phase 3: Paper plugin with sessions, values, drafts, native input, navigation, permissions, limited commands, plain view without the pack.
- Phase 4: datapacks and plugin folder, Java API, CraftEngine, Skript.
- Phase 5: reusable components, themes, conditions, repetition, canvas, tabs, lists, pages.
- Phase 6: studio as one offline HTML file; GitHub Pages workflow, started by hand only.
- Phase 7: load test, documentation, examples, clean build.
- Experiment: layouts in the world (`/layout hologram`), with the same sessions, checks and events as dialogs.

- Frames made of stained glass or another see-through block (`frameBlock`), with lit and dark edges.

## Remaining
- The points marked *open* in `docs/acceptance.md`, in a real client.
- Publishing: nothing was pushed or released.

## Decisions
- **Name:** Trellis (working title).
- **One layout engine.** `core` is dependency-free Java. The server runs it; TeaVM (build time only) compiles the same classes to
  JavaScript for the studio.
- **MIT references only.** DialogEngine and CraftEngine are GPL-3.0: used for reference, no code copied.
- **No core shader**, so other packs keep working.
- **Clicks carry no data:** a token, a counter and an index. Their meaning stays on the server.
- **A click always draws the dialog again.** Simple, and stale clicks can be told apart.
- **Escape is a button.** Only the exit button tells a server that the dialog was closed.
- **CraftEngine by reflection** on its public events, so the plugin has no GPL dependency.
- **Skript addon on the 2.17 registries;** structure mistakes are reported while the script loads.

## Findings
- Bitmap advance = `(int)(0.5 + actualWidth * scale) + 1`; actualWidth runs to the rightmost column with a non-zero alpha.
- The last glyph under the mouse that has a click event gets the click.
- `plain_message` is a centred text widget; lines are centred one by one, so all must end at the same x.
- A dialog body is one scrollable list; native inputs can't be placed inside a drawn layout.
- A clicked message gets a white focus outline from the client, 10 px outside the layout (seen on the test server). Text is drawn
  after it, so the frame covers it.
- The client works out a message's height by breaking its text again at the width of the longest line. A pen that goes past that for a
  moment adds a line, and the outline ends 9 px too low (seen on the test server). The last line is longer to prevent it.
- `after_action: none` is only allowed with `pause: false`.
- CraftEngine's pack can only be read after it was made, so new icons need a second build.
- The client keeps about 20 KB of heap for every bitmap provider of every font, used or not. With 1,600 items of a server's own and nine
  fonts for icons that was 650 MB, so those icons share sheets. Vanilla icons can't, as that would ship
  Mojang's textures, so only those that layouts ask for are in the pack (`cache/icons.txt`, `pack.icons`); their glyphs never change.
- 400 separate buttons: about 0.1 s to draw on the development machine, 0.7 MB of text.
- Text displays put lines 10 px apart, not 9, and characters at the same depth flicker. So overlapping parts go on sheets of their own.
- The client always picks an interaction entity that its player is inside of. One around the head catches clicks without lag.
- An entity's turn reaches the client before its other changes of the same tick.

- Commands from `plugin.yml` don't exist yet when the server reads functions, so a function with `/layout` didn't load. That is why
  the command is registered by the bootstrapper of a `paper-plugin.yml`.

## Known limitations
See `docs/limitations.md`.

## Tests performed
- `gradle build`: JUnit tests of `core` and `paper` (MockBukkit, and real Skript inside it). A skipped test fails the build.
- All YAML and Skript examples in the documentation are run by these tests; the Java ones were compiled by hand.
- `gradle :studio:parity`: the JVM and the JavaScript give the same answers for all examples.
- `tools/studio-test.mjs`: the built studio in headless Chromium, including import, export, undo and bad files; no requests to anywhere.
- In a 26.3 client, with the proof of concept: metrics, positions, layers, item pictures, click areas, tooltips.

- On a real server, with players without a client: `/layout` in datapack functions (also as an advancement reward of a player without
  permissions), functions with arguments, layouts in the world from a function and from Skript, next to CraftEngine and Skript.

## Tests that could not be performed
- The finished plugin loads on a real Paper server with all examples, and dialogs were opened and clicked there. Not confirmed yet: scroll
  position after a redraw, native input, a declined pack, command storage, and the frame over the focus outline.
- Browsers other than Chromium.
