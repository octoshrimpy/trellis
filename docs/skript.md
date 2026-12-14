# Skript

Needs Skript 2.17 or newer. Whole scripts are in [examples/skript](../examples/skript).

## Building a layout

Components and properties have the same names as in files, written as words: `max length 16`, not `maxLength`.

```skript
command /uihello:
    trigger:
        create layout dialog "Hello" with id "hello":
            width 320
            grid with 2 columns:
                card:
                    heading "Your items"
                    loop all items in player's inventory:
                        item loop-item
                card:
                    text "Hello %player%"
                    toggle "Particles":
                        bind to "particles"
                        default true
                    select "Size":
                        bind to "size"
                        option "s" labelled "Small"
                        option "l" labelled "Large"
            actions:
                button "Greet":
                    click to emit "greet"
                    with argument "to" as "everyone"
                button "Close":
                    click to close
        show last created layout to player

on layout action "greet" in "hello":
    broadcast "%player% greets %layout argument "to"%, and chose %layout value "size"%."
```

Loops, conditions and variables work inside. `wait` doesn't: wait before or after. If two players run this at
the same time, each gets a layout of their own.

| Inside a layout | |
|---|---|
| `text "…" with id "x"`, `button "Buy":` | Components, with more lines below them if needed |
| `grid with 2 columns:` `range from 1 to 10` `at 10, 20` `bind to "x"` | Short forms |
| `property "columnSpan" is 2` | Any property by its name in the reference |
| `token "frameBlock" is "red_stained_glass"` | Changes a [theme token](components.md#theme-tokens) for this layout, such as the colors of the border |
| `data "shop.name" is "…"` `value "x" starts as 5` | Data and starting values |
| `when "points > 3":` … `otherwise:` | A condition that is checked again at every click, as in `{{ }}` |
| `with argument "x" as 5` | Next to `click to emit "…"` what the event carries; next to `run function "…"` its macro arguments |
| `click to close`, `go back`, `cancel`, `refresh`, `submit`, `emit "x"`, `open "my:layout"`, `toggle "x"`, `set "x" to 5`, `run player command "…"`, `run console command "…"`, `run function "…"` | Actions |

An ordinary Skript `if` decides once, while the layout is built.

## Layouts from files

```skript
command /uigoods:
    trigger:
        load layout "shop:merchant" into {_ui}
        set layout data "merchant.name" of {_ui} to "Blacksmith"
        set layout data "balance" of {_ui} to 12
        set {_items::1::id} to "lantern"
        set {_items::1::name} to "Lantern"
        set {_items::1::price} to 5
        set layout data "items" of {_ui} to {_items::*}
        show layout {_ui} to player
```

`show layout "shop:merchant" to player` is enough when nothing has to be filled in. Add `on top` to let `go back`
return to the layout before. `if player has the layout fonts` says whether they have the resource pack; Bedrock players never do. Skript sorts the names in a list variable, so number them if order matters.

Add `as a hologram`, or `as a hologram with scale 0.3`, to place it in the world in front of the player:

```skript
command /uiholo:
    trigger:
        load layout "shop:merchant" into {_ui}
        set layout data "balance" of {_ui} to 12
        show layout {_ui} to player as a hologram with scale 0.3
```

## Events

`on layout open`, `close`, `click`, `change`, `submit`, `cancel`, and `on layout action "name"`, each with
`in "id"` if only one layout is meant.

| In an event | |
|---|---|
| `player`, `layout id`, `control id` | |
| `layout value "x"` | The current value; outside events, `layout value "x" of player` |
| `new layout value`, `layout value name` | In `change` |
| `layout action name`, `layout argument "x"`, `layout arguments "x"` (a list) | In `action` |
| `layout close reason` | `player`, `replaced`, `quit`, `expired` or `plugin` |

`cancel event` in `on layout click` skips what the click would do.

Change what an open dialog shows with `set layout value "x" of player to …`, `set layout data "x" of player to …`,
`refresh layout of player`, `close layout of player` and `go back in layout of player`. Changes made in a layout event are drawn
by themselves afterwards.
