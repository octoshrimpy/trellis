# Datapacks

A datapack needs no plugin or script to show a layout and to react to it. [examples/datapack](../examples/datapack) has a
layout, a reusable component and a function that opens the layout.

## Layouts

Put them into `data/<namespace>/layouts/<name>.json`; the id is `<namespace>:<name>`. [Writing layouts](layouts.md) describes
them, and YAML files work too. `/minecraft:reload` reads them again.

## Opening them

`/layout` works in functions, so also in advancement rewards, for players without any permission:

```mcfunction
layout show @s shop:merchant
layout show @s shop:merchant {balance: 12, merchant: {name: "Blacksmith"}}
execute as @a[distance=..5] run layout hologram @s shop:merchant 0.3 {balance: 12}
layout close @a
```

For data that isn't known beforehand, use a macro: `$layout show @s shop:merchant {balance: $(balance)}`.

## Reacting

A button runs a function of yours as the player, where they stand:

```json
{"button": "Buy", "function": "shop:buy", "args": {"item": "lantern", "count": "{{ quantity }}"}}
```

`args` are the macro arguments, so the function is called like `function shop:buy {item: "lantern", count: 5}`:

```mcfunction
$give @s minecraft:$(item) $(count)
```

The server has to allow the functions: `functions: ["shop:*"]` under `commands` in `plugins/Trellis/config.yml`.

Minecraft puts macro arguments into the command as they are. Never use a text that a player typed this way: it could change what
the command does. Numbers, switches and choices from a list are safe, because Trellis only lets through what the control offers.
Check prices in the function; the layout can't.
