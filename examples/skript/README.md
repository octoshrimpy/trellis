# Trellis screens from Skript

Trellis draws Minecraft dialogs with columns, item icons, hearts, bars and buttons. A `.sk` file says what is
on the screen; Trellis places it and tells the script what was clicked.

## What you need

- Paper 26.3, Skript 2.17 or newer, and `Trellis-1.0.0.jar` in `plugins`
- The fonts of Trellis in the resource pack. With CraftEngine they go into its pack by themselves: after the first
  start with Trellis (or a new version of it), run `/ce reload pack` twice, and players rejoin.

A script that uses Trellis doesn't load without it.

## Using a script

1. Put the `.sk` file into `plugins/Skript/scripts`.
2. Run `/sk reload` with its path, for example `/sk reload octo/main/animal-card`.
3. After every change to the file, run that again. Trellis itself needs no reload.

`animal-card.sk`, for example, shows a card when you **sneak and right-click a mob with an empty hand**:
its hearts, age, owner, speed, gear and what it carries. Players without the resource pack and on Bedrock get the chest menu of
`mob-card.sk` instead.

## Changing the border

The border is set with `token` lines, next to `width`. In `animal-card.sk` the values are at the top of the file:

```
options:
    border-glass: brown_stained_glass
    border-color: ##9c6b3f
    border-inside: ##141414
```

In these options a color is written with `##`, because a single `#` starts a comment in Skript. Inside quotes, as in the
examples below, one `#` is right.

| Token | What it changes | Values |
|---|---|---|
| `frameBlock` | What the border is made of | a block from the list below, or `none` for a thin flat line |
| `frameBorder` | The color of the line; on a block, of its edges, and it shines through | `#rrggbb` or a color name such as `gold` |
| `frameBackground` | The color behind the content | the same |
| `frame` | Whether there is a border at all | `true` or `false` |

### A plain colored line

```skript
command /plainborder:
    trigger:
        create layout dialog "Plain" with id "plain-border":
            width 200
            token "frameBorder" is "gold"
            text "A thin gold line."
        show last created layout to player
```

### A 3D border of stained glass

```skript
command /glassborder:
    trigger:
        create layout dialog "Glass" with id "glass-border":
            width 200
            token "frameBlock" is "light_blue_stained_glass"
            token "frameBorder" is "#3ab3da"
            text "A raised border of glass."
        show last created layout to player
```

The top and left edges are lit and the others dark, so it looks raised. You can use:

- `white`, `light_gray`, `gray`, `black`, `brown`, `red`, `orange`, `yellow`, `lime`, `green`, `cyan`, `light_blue`,
  `blue`, `purple`, `magenta` or `pink`, each followed by `_stained_glass`
- `tinted_glass`, `ice`, `slime_block` and `honey_block`

**Glass looks dull?** Set `frameBorder` to about the same color as the glass. With the gray it starts with, the glass
turns grayish. Some pairs that go together:

| `frameBlock` | `frameBorder` |
|---|---|
| `red_stained_glass` | `#b02e26` |
| `light_blue_stained_glass` | `#3ab3da` |
| `lime_stained_glass` | `#80c71f` |
| `purple_stained_glass` | `#8932b8` |
| `brown_stained_glass` | `#9c6b3f` |
| `ice` | `#9cc3ff` |
| `honey_block` | `gold` |

### The same border on many screens

Save this as `plugins/Trellis/themes/glass.yml` and run `/layout reload`:

```yaml
tokens:
  frameBlock: light_blue_stained_glass
  frameBorder: "#3ab3da"
```

Then write `theme "glass"` in a layout instead of the `token` lines.

## Making your own screen

```skript
command /hellocard:
    trigger:
        create layout dialog "Hello" with id "hello-card":
            width 240
            row:
                icon "diamond"
                column:
                    grow 1
                    heading "Hello %player%"
                    text "You are level %player's level%.":
                        style "muted"
            divider "Health"
            meter player's health:
                max player's max health
            actions:
                button "Wave":
                    click to emit "wave"
                button "Close":
                    click to close
        show last created layout to player

on layout action "wave" in "hello-card":
    broadcast "%player% waves!"
```

- Lines inside `create layout dialog` are drawn from top to bottom; `row` puts things side by side.
- `actions` are the buttons below the screen. `click to emit "x"` runs `on layout action "x"`.
- Check again in that event whether the player may do it: time has passed since the screen opened.
- `if`, `loop` and variables work inside, `wait` doesn't.

## If something is wrong

| You see | Do this |
|---|---|
| `Can't understand this condition/effect` on layout lines | Trellis isn't running, or is older than the script: `/plugins` |
| The chest menu instead of the card | The player has no Trellis fonts: accept the resource pack, rejoin; after an update `/ce reload pack` twice |
| Boxes instead of the border or text | The pack is older than the plugin: `/ce reload pack` twice, rejoin |
| `unknown frame block` | Spelling: `red_stained_glass`, with underscores |
