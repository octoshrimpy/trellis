# Acceptance checklist

Automated tests cover the layout rules, the generated text and pack, sessions, files and Skript, all without a Minecraft client.
The points below need eyes on a real one. **Seen** was confirmed in a 26.3 client with an early build of the renderer. Everything
marked **open** has not been checked in the game with the finished plugin.

Setup: Paper 26.3, the plugin, Skript for part 4, `examples/datapack` in `datapacks`, the files of `examples` in
`plugins/Trellis/layouts`, `examples/skript` in Skript's scripts.

## 1. Drawing

- [x] seen: letters, columns, item pictures and panels are on their pixels, also in front of each other
- [x] seen: click areas and tooltips belong to the right component
- [ ] open: `/layout show <you> trellis:hello` right after installing: two columns, a toggle, a Close button
- [ ] open: every file of `examples` looks like its preview in the studio
- [ ] open: GUI scales 1 to 4 and a small window; contents taller than the window scroll
- [ ] open: "Force Unicode Font" on, and another resource pack on top: the layout doesn't change

## 2. Controls (`trellis:settings`)

- [ ] open: every control reacts where it is drawn; a click doesn't close the dialog or flicker badly
- [ ] open: `tokens: {frameBlock: red_stained_glass}` shows panes all around, see-through, without gaps or darker spots where the last ones meet
- [ ] open: no white outline blinks around the layout after a click; the frame stays as it is
- [ ] open: where the scroll position and the keyboard focus are after a click in a scrolled dialog
- [ ] open: clicking the text field opens Minecraft's own field; Done and Cancel both return with all other values kept
- [ ] open: Save, Cancel and Escape each end the dialog once (`on layout submit/cancel/close` in Skript)
- [ ] open: clicking very fast doesn't buy or submit twice
- [ ] open: leave the server with the dialog open and join again: nothing is left over

## 3. Resource pack

- [ ] open: `builtin`: the pack is offered when joining, and the layout is right without joining again
- [ ] open: declined: the plain view with Minecraft's buttons appears and works
- [ ] open: `/layout show` before the pack has finished loading
- [ ] open: CraftEngine: after `/ce reload pack` the fonts are in its pack; a CraftEngine item as an icon is right after the second one
- [ ] open: a picture in `plugins/Trellis/images`, after `/layout reload`

## 4. Files and Skript

- [ ] open: `/layout show <you> shop:merchant` from the datapack; change its title, `/minecraft:reload`, show it again
- [ ] open: a reload while the dialog is open: it keeps working
- [ ] open: `sources` with a score and with command storage
- [ ] open: `/uisettings`, `/uiinventory`, `/uishop`, and sneak + right-click on a mob with an empty hand
- [ ] open: `/layout export trellis:changelog`, then the ZIP in a world **without** the plugin: `/dialog show`
