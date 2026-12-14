# Server

## Commands

`/layout` (or `/trellis`), each with the permission `trellis.command.<name>`; operators have all of them.

| | |
|---|---|
| `/layout show <players> <id> [data]` | Opens a layout. Players can be names or selectors such as `@a`. Data is written like NBT and replaces the example data: `/layout show @s shop:merchant {balance: 12}` |
| `/layout hologram <players> [id] [scale] [data]` | Experimental: places a layout in the world, in front of the player. It turns to that player when they start to look at it, and buttons come forward when they point at them. Left and right clicks do what they do in a dialog, and layouts opened by a click appear in the same place. Opening a dialog in any other way replaces it. Without an id it goes away. |
| `/layout close <players>` | Closes their layout, in the world too |
| `/layout refresh <players>` | Draws their layout again, with new data from plugins |
| `/layout list` | All layouts and the file each comes from |
| `/layout inspect <id>` | Size, controls, values, and whether it works without the plugin |
| `/layout validate [id]` | Every mistake, with file and line |
| `/layout export <id>` | Writes a vanilla datapack to `plugins/Trellis/exports` |
| `/layout reload` | Reads config, layouts, components and themes again |

These commands work in datapack functions as well; see [Datapacks](datapacks.md). A layout's own `permission` is checked when it opens and again at every click.

Open dialogs keep working during a reload; they continue with the layout they were opened with.

## Where layouts come from

| Files | Id |
|---|---|
| `plugins/Trellis/layouts/shop/main.yml` | `trellis:shop/main` |
| `data/shop/layouts/main.json` in a datapack | `shop:main` |
| `components` and `themes` next to `layouts` | the same way |

Datapacks can be folders or ZIP files in the world's `datapacks` folder. Later packs replace files of earlier
ones, as everywhere in Minecraft; disabled packs are skipped. `/minecraft:reload` reads layouts again, too.
Copy [examples/datapack](../examples/datapack) into `datapacks` to see `shop:merchant`.

## The resource pack

The fonts are in `plugins/Trellis/trellis-pack.zip`, made when the plugin starts. `pack.delivery` in
`config.yml` says how players get it:

| | |
|---|---|
| `auto` | `craftengine` if it is installed, otherwise `builtin` |
| `craftengine` | CraftEngine puts the fonts into its own pack |
| `builtin` | Trellis offers the pack on `pack.port` (8127). Set `pack.host` if players can't reach the server under the address they joined with, such as behind a proxy |
| `url` | You upload the ZIP and set `pack.url` |
| `manual` | You merge the ZIP into your server's pack |

The pack only has files in `assets/trellis`, so it goes together with any other pack.

Players without the pack get the same texts, with Minecraft's own buttons instead of the drawn controls.
`pack.required: true` turns them away instead.

### CraftEngine

Nothing has to be configured. Run `/ce reload pack` once after installing Trellis, and players get the fonts with
CraftEngine's pack. Its items can be used as icons by their id, such as `icon: default:topaz`. New icons are found when CraftEngine
makes its pack, so after adding items run `/ce reload pack` a **second** time; the server log says when that is needed.

### Pictures of Minecraft's items

Players' memory pays for every picture in the fonts, so the pack only has those your layouts use: the ones named in layout files, and
every one that was asked for while a layout was drawn. The first time a new one is needed, a placeholder is drawn and the log says so.
It is in the next pack: `/ce reload pack` with CraftEngine, otherwise `/layout reload` (or a restart with `builtin`).

- To skip the placeholder, list ids in `pack.icons` in `config.yml`, such as `"*_spawn_egg"`. `"*"` puts in all of them, as older versions did.
- The blocks of `frameBlock` work the same way; until then the frame is a thin line.
- `cache/icons.txt` has the ids that were asked for. Delete it and restart to start over.

### Own pictures

- The icons of your own items are drawn on shared sheets, at most 32 pixels high, because every font entry costs players about 20 KB of memory.
  So after changing the picture of an item, run `/ce reload pack` twice too.
- PNG files in `plugins/Trellis/images` are used as `trellis:<name>`. They have to be 7 to 256 pixels high and at most 256 wide.
- Put the ZIP of another resource pack your server uses into `plugins/Trellis/packs` to use its items as
  icons. Trellis copies only the icons, at most 32 pixels high; players still need that pack for the items themselves.

Run `/layout reload` afterwards; players have to load the new pack once.

## Commands of layouts

A layout's actions can only run what `commands` in `config.yml` allows:

```yaml
commands:
  player: ["*"]                    # as the player, who still needs the permission
  console: ["give * emerald *"]    # as the console; * is one word
  functions: ["shop:*"]            # datapack functions
```

`console` and `functions` are empty at first. Texts a player typed can't smuggle in further words or commands.

## Security

Clicks carry a random number, a counter and the position of the button, nothing else. What it means stays on the
server. A click counts once, only for the player it was sent to, and only for the newest drawing of the dialog.
Values are checked against the control: a slider never gives a number outside its range, and text is never longer than
`maxLength`. `clicks-per-second` limits the rest.

What Trellis can't know is whether a purchase is still right. Check the price and the balance in your handler.

## Troubleshooting

| | |
|---|---|
| Boxes or odd letters instead of the layout | The player has an old or no pack. Trellis normally notices and shows the plain view. With `manual` and `url` it can't; add the newest ZIP again |
| Everybody gets the plain view | The pack can't be downloaded. Open port 8127 or set `pack.host`; look for the player's pack status in the log |
| An icon is missing | `/layout validate` names it. A new one needs the pack to be made again, see above. A few blocks such as chests and beds are drawn specially by Minecraft and have no flat picture; use another item |
| "there is no layout" | `/layout list` shows the ids. Files in `plugins/Trellis` start with `trellis:` |
| A click does nothing | `console` or `functions` isn't allowed in the config; the log says so |
| Minecraft asks to confirm a command | That is the client's own question for commands in exported vanilla dialogs |
| The layout is wider than the window | Use a smaller `width`, or `wrap` instead of `row` |
