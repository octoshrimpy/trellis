# Writing layouts

A layout is one YAML or JSON file; both say the same thing. Every component, property and action is in the
[reference](components.md). For completion in an editor, use [the JSON Schema](../schema/layout.schema.json).

## Components

A component is its name with its main value, followed by other properties:

```yaml
- button: Buy
  enabled: false
  tooltip: Not today
```

Components such as `row`, `column`, `grid`, `card` and `panel` contain others. Those without a main value
take their children directly; the others under `children`:

```yaml
title: Nesting
body:
  - row:
      - icon: diamond
      - text: A row puts things next to each other.
        grow: 1
  - grid: 3
    children:
      - button: One
      - button: Two
      - button: Three
  - panel: A panel has a title
    children:
      - text: and a frame.
```

Sizes are in GUI pixels: `width: 120`, `width: 50%`, `width: fill`, or nothing for the natural size.
`grow: 1` shares what is left over. `gap`, `padding`, `margin`, `align` and `justify` work as in CSS.
Text wraps by itself. For exact positions there is `canvas`, whose children have `x` and `y`.

`body` scrolls when it is taller than the window. `actions` are Minecraft's own buttons below it.

## Layout properties

`title`, `width` (320 unless given), `gap`, `body`, `actions`, `actionColumns`, `theme`, `tokens`, `styles`,
`state`, `data`, `sources`, `components`, `draft`, `escape`, `pause`, `permission` and `on`; all explained in
[the reference](components.md#layout).

Pick a width of at most 400. A server can't find out how large a player's window is, and a window can be
as narrow as 320.

## Values (state)

`bind` gives a control a value with a name. `state` sets where values start; so does `default` on a control.
Anything in `{{ }}` can use them, and is worked out again after every click:

```yaml
title: Values
state:
  particles: true
body:
  - toggle: Particles
    bind: particles
  - slider: Amount
    bind: amount
    range: [1, 10]
    default: 4
    enabled: "{{ particles }}"
  - text: "You chose {{ amount }}."
    visible: "{{ particles and amount > 5 }}"
```

Expressions have `+ - * / %`, `== != < <= > >=`, `and or !`, `yes ? this : that`, `list[0]`, `map.key` and
`map['key']`. There are no functions and no way to reach the server from them. A property that is only
`{{ … }}` keeps its type; mixed with text it becomes text. `state.x` and `data.x` say which one is meant
when a value and a piece of data have the same name.

Values live as long as the dialog is open. Use the [submit event](#events) to keep them.

### Drafts

When a layout has a `submit` button, changes are held back: `layout value` and `getValues()` give the old
values until the player submits, and `cancel` drops the changes. `draft: true` or `false` decides it by hand.

## Data

Data is what the server puts in: a list of goods, a balance, a name. `data` in the file is example data, so
the layout can be drawn in the studio and by `/layout validate`; the server's own data replaces it by name.

```yaml
title: Goods
data:
  goods:
    - {name: Lantern, price: 5}
    - {name: Saddle, price: 24}
body:
  - list: goods
    as: ware
    rows: 5
    empty: Nothing for sale.
    children:
      - row:
          - text: "{{ ware.name }}"
            grow: 1
          - text: "{{ ware.price }} emeralds"
  - if: "{{ player.level >= 10 }}"
    children:
      - text: You have enough levels.
    else:
      - text: Come back at level 10.
        style: muted
```

- `repeat` shows all elements, `list` shows them in pages. `<name>_index` counts from 0.
- `player` is always there on a server: `name`, `display_name`, `uuid`, `health`, `food`, `level`,
  `gamemode`, `world`, `x`, `y`, `z`.
- `sources` asks for scores and command storage before every redraw, without any code:

  ```yaml
  title: Bank
  sources:
    coins: score coins
    prices: storage shop:main prices
  data:
    coins: 12
    prices: {bread: 3}
  body:
    - text: "You have {{ coins }} coins; bread costs {{ prices.bread }}."
  ```

## Events

Controls change their own value. Everything else is an action, written on a button or card or under `on`:

```yaml
title: Actions
state:
  page: 1
body:
  - button: Next page
    set: {page: "{{ page + 1 }}"}
  - button: Buy
    emit: purchase
    args: {item: lantern, quantity: 2}
  - button: Help
    open: my:help
  - slider: Volume
    bind: volume
    range: [0, 10]
    on:
      change:
        - emit: volume_changed
  - card:
      - text: A whole card can be clicked, too.
    on:
      click:
        - set: {page: 1}
        - refresh: true
actions:
  - button: Save
    submit: true
  - button: Cancel
    cancel: true
```

`emit` sends a named event to [Skript](skript.md) or [Java](java.md) with its `args`. **Check prices, balances and
permissions again there.** Players can only click what was sent to them, but what they saw may be out of date.

`command` runs a command as the player, with the player's permissions. `console` and `function` run with more
rights and work only for what [the server's config](server.md#commands-of-layouts) allows.

## Typing text

Minecraft can't put a text field into a drawn layout. `input` and `textarea` show the text in the layout; a
click opens Minecraft's own field, and the layout comes back afterwards with everything else kept. The same
happens when the number of a `slider` is clicked.

## Pictures

- `icon: diamond_sword` is the flat picture of an item; `item:` adds an amount and the real tooltip.
- `icon: sprite:hud/heart/full` is one of the game's small sprites.
- `icon: my_pack:ruby` is an item of CraftEngine or of another pack (see [Server](server.md#own-pictures)).
- `symbol:` is one of Trellis' own small signs, such as `check` or `lock`. They take any `color`.

## Themes

A theme is a file with `tokens` (colors and sizes) and `styles` (named groups of properties). This is
`plugins/Trellis/themes/night.yml`:

```yaml
tokens:
  accent: "#c792ea"
  button: "#34304a"
  card: "#1c1a28"
styles:
  price: {color: gold, bold: true}
  card: {padding: 8}
```

A layout uses it with `theme: night`, and the style with `style: price`. A style named like a component
applies to all of them. A layout can also have its own `tokens` and `styles`.

Every layout has a frame with a dark background. `tokens: {frameBorder: gold, frameBackground: "#202030"}` changes it and
`tokens: {frame: false}` removes it; see [why it is there](limitations.md).

`frameBlock` makes it a raised frame of a see-through block:

```yaml
title: Glass
tokens: {frameBlock: red_stained_glass, frameBorder: "#b02e26"}
body:
  - text: Inside the glass.
```

It takes any `…_stained_glass`, `tinted_glass`, `ice`, `slime_block` and `honey_block`. `frameBorder` colors the edges and shines
through the glass, so a similar color looks strong and another one mixes. Layouts in the world keep the plain frame.

## Reusable components

A component file has `params` and a `body`. This is `plugins/Trellis/components/ware.yml`:

```yaml
params: {name: "", price: 0}
body:
  - card:
      - row:
          - text: "{{ name }}"
            grow: 1
          - text: "{{ price }} emeralds"
      - slot: content
```

Layouts insert it with `use`; children given there appear at `slot`. Components can also be written into
the layout itself:

```yaml
title: Own components
components:
  ware:
    params: {name: "", price: 0}
    body:
      - card:
          - text: "{{ name }}: {{ price }} emeralds"
          - slot: content
body:
  - use: ware
    name: Lantern
    price: 5
    children:
      - text: Lights your way.
        style: muted
```

Inside a component, names in `{{ }}` are its parameters first. `use: shop:ware` takes one from another namespace.
