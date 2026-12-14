# Component reference

Made from the component table in `core/.../Components.java` by `gradle :core:reference`. Don't edit by hand.

Write a component as `name: value`, followed by its other properties. **Value** below is what stands after the name. The long form is `type: name` with every property by its own name. Any property can hold `{{ }}`.

## Layout

| Property | Kind | Default | |
|---|---|---|---|
| `title` | text |  | Title at the top of the screen. |
| `width` | int | `320` | Width in pixels. |
| `gap` | int | `8` | Space between the parts of the body. |
| `body` | components |  | The components. |
| `actions` | components |  | Buttons at the bottom, drawn by Minecraft itself. A button without an action closes the dialog. |
| `actionColumns` | int | `2` | Most buttons next to each other at the bottom. |
| `theme` | key | `vanilla` | Theme name. |
| `tokens` | any |  | Changes to the theme's tokens. |
| `styles` | any |  | Named styles. A style named like a component applies to all of them. |
| `state` | any |  | Starting values for `bind`. |
| `data` | any |  | Example data, used until the server gives its own. |
| `sources` | any |  | Data the server looks up before every redraw: a map of names to `score <objective>` or `storage <id> <path>`. |
| `components` | any |  | Reusable components of this layout. |
| `draft` | bool |  | Whether changes wait for a submit. Without it: yes when the layout has a submit action. |
| `escape` | bool | `true` | Whether Escape closes the dialog. If so and no bottom button leaves the dialog, a Close button is added, because only a button can tell the server about Escape. |
| `pause` | bool | `false` | Whether the dialog pauses a singleplayer game. |
| `permission` | key |  | Permission a player needs to open the layout and to use it. |
| `on` | any |  | Actions per event: `open`, `close`, `submit`, `cancel` or `change`. |

## Properties of every component

| Property | Kind | Default | |
|---|---|---|---|
| `id` | key |  | Name of this component. Events report it, and servers can read and change the control by it. |
| `style` | style |  | One named style, or a list of them. |
| `visible` | bool | `true` | Whether the component is there at all. |
| `enabled` | bool | `true` | Whether the component reacts to clicks. |
| `tooltip` | text |  | Text shown while the mouse is over the component. |
| `width` | size | `auto` | Pixels, `auto`, `fill` or a percentage such as `50%`. |
| `height` | size | `auto` | Pixels, `auto` or `fill`. |
| `minWidth` | int |  | Smallest width in pixels. |
| `maxWidth` | int |  | Largest width in pixels. |
| `minHeight` | int |  | Smallest height in pixels. |
| `maxHeight` | int |  | Largest height in pixels. |
| `padding` | insets | `0` | Space inside the component: one number, `[vertical, horizontal]` or `[top, right, bottom, left]`. |
| `margin` | insets | `0` | Space around the component, written like padding. |
| `gap` | int |  | Space between children. |
| `align` | start, center, end, stretch |  | Position across the direction of the container. On text: which side lines stick to. |
| `justify` | start, center, end, between | `start` | Position along the direction of the container. |
| `grow` | number |  | Share of the free space this component takes. |
| `shrink` | bool |  | Whether the component may get smaller than it wants to be. |
| `background` | color |  | Fill color. |
| `border` | color |  | Color of a 1 px frame. |
| `columnSpan` | int | `1` | Grid columns this component covers. |
| `rowSpan` | int | `1` | Grid rows this component covers. |
| `x` | int | `0` | Distance from the left of a canvas. |
| `y` | int | `0` | Distance from the top of a canvas. |
| `on` | any |  | Actions per event: `click` or `change`. |

## Actions

Use them in `on`, or directly on a `button` or `card`.

| Action | What it does |
|---|---|
| `close` | Closes the dialog. |
| `back` | Returns to the layout before this one, or closes. |
| `open` | Opens another layout by its id. |
| `set` | Sets values: a map of value names to new values. |
| `toggle` | Turns a true/false value around. |
| `emit` | Sends a named event with `args` to the server's handlers. |
| `submit` | Commits the draft values and sends a submit event. |
| `cancel` | Drops the draft values, sends a cancel event and closes. |
| `command` | Runs a command as the player. |
| `console` | Runs a command as the console; the server's config has to allow it. |
| `function` | Runs a datapack function as the player, with `args` as its macro arguments; the server's config has to allow it. |
| `refresh` | Draws the dialog again with current data. |

## Display

### text

Text that wraps at the available width. `<yellow>`, `<#ff8800>`, `<b>`, `<i>` and their closing tags style parts of it.

Value: `text`

| Property | Kind | Default | |
|---|---|---|---|
| `text` (value) | text |  | The text. |
| `color` | color |  | Text color. |
| `bold` | bool | `false` | Bold text. |
| `italic` | bool | `false` | Italic text. |
| `maxLines` | int |  | Cuts the text after this many lines, with an ellipsis. |

### heading

A title line.

Value: `text`

| Property | Kind | Default | |
|---|---|---|---|
| `text` (value) | text |  | The text. |
| `color` | color |  | Text color. |
| `bold` | bool | `false` | Bold text. |
| `italic` | bool | `false` | Italic text. |
| `maxLines` | int |  | Cuts the text after this many lines, with an ellipsis. |

### paragraph

Longer, quieter text.

Value: `text`

| Property | Kind | Default | |
|---|---|---|---|
| `text` (value) | text |  | The text. |
| `color` | color |  | Text color. |
| `bold` | bool | `false` | Bold text. |
| `italic` | bool | `false` | Italic text. |
| `maxLines` | int |  | Cuts the text after this many lines, with an ellipsis. |

### icon

A flat 16 px picture of an item or block, or a small game sprite such as `sprite:hud/heart/full`.

Value: `icon`

| Property | Kind | Default | |
|---|---|---|---|
| `icon` (value) | item |  | Item id, sprite id, or a server's own picture. |
| `size` | 16 | `16` | Icons are always 16 px; game sprites keep their own size. |

### image

A picture from the server's `images` folder, at its own size.

Value: `image`

| Property | Kind | Default | |
|---|---|---|---|
| `image` (value) | item |  | Picture id. |

### item

An item with its amount and, when the server knows it, its real tooltip.

Value: `item`

| Property | Kind | Default | |
|---|---|---|---|
| `item` (value) | item |  | Item id or item. |
| `count` | int |  | Amount shown on the item. |
| `slot` | bool | `false` | Draws an inventory slot behind it. |

### symbol

One of the small widget symbols.

Value: `symbol`

| Property | Kind | Default | |
|---|---|---|---|
| `symbol` (value) | name |  | Symbol name. |
| `color` | color |  | Text color. |

### entry

An icon with a heading and a description next to it.

Value: `heading`

| Property | Kind | Default | |
|---|---|---|---|
| `heading` (value) | text |  | The heading. |
| `icon` | item |  | Icon on the left. |
| `text` | text |  | The description. |

### divider

A thin line, with an optional label.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text in the line. |
| `color` | color |  | Text color. |
| `vertical` | bool | `false` | Draws the line from top to bottom. |

### spacer

Empty space: a number of pixels, or whatever is left.

Value: `size`

| Property | Kind | Default | |
|---|---|---|---|
| `size` (value) | int |  | Pixels; without it the spacer takes the free space. |

### badge

A short label on a colored background.

Value: `text`

| Property | Kind | Default | |
|---|---|---|---|
| `text` (value) | text |  | The text. |
| `color` | color |  | Text color. |

### progress

A bar that fills up.

Value: `value`

| Property | Kind | Default | |
|---|---|---|---|
| `value` (value) | number | `0` | Current value. |
| `max` | number | `100` | Value of a full bar. |
| `label` | text |  | Text on the bar. |
| `color` | color |  | Text color. |

### meter

A row of icons, like hearts.

Value: `value`

| Property | Kind | Default | |
|---|---|---|---|
| `value` (value) | number | `0` | Current value. |
| `max` | number | `10` | Number of icons. |
| `icon` | item | `sprite:hud/heart/full` | A filled place. |
| `half` | item | `sprite:hud/heart/half` | A half filled place. |
| `empty` | item | `sprite:hud/heart/container` | An empty place. |

## Layout

### row

Children next to each other. Has children.

Value: its children

### column

Children below each other. Has children.

Value: its children

### grid

Children in columns, filled row by row. Has children.

Value: `columns`

| Property | Kind | Default | |
|---|---|---|---|
| `columns` (value) | any | `2` | Number of equal columns, or a list of widths such as `[100, fill, auto]`. |

### stack

Children on top of each other; later ones are in front. Has children.

Value: its children

### wrap

Children next to each other, continuing on a new line when there is no room. Has children.

Value: its children

### canvas

Children at exact `x` and `y` positions. Has children.

Value: its children

### panel

A framed area with an optional title. Has children.

Value: `title`

| Property | Kind | Default | |
|---|---|---|---|
| `title` (value) | text |  | Title at the top. |

### card

A small framed area for one thing in a list or grid. Runs `on.click` when it has one. Has children.

Value: its children

## Control

### button

Runs an action. Children replace the label. Has children.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `icon` | item |  | Icon before the label. |
| `selected` | bool | `false` | Draws the button as the active one. |
| `color` | color |  | Text color. |

### toggle

An on/off switch.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `default` | bool | `false` | Value before anything is set. |

### checkbox

A box to tick.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `default` | bool | `false` | Value before anything is set. |

### select

A dropdown list.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `options` | options |  | A list of values, or a map of values to labels. A label can also be `{label: …, enabled: …}`. |
| `default` | any |  | Value before anything is set. |
| `rows` | int | `6` | Options shown at once; longer lists get pages. |
| `placeholder` | text | `Choose…` | Shown while nothing is chosen. |

### cycle

A button that steps through its options.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `options` | options |  | A list of values, or a map of values to labels. A label can also be `{label: …, enabled: …}`. |
| `default` | any |  | Value before anything is set. |

### radio

All options below each other; one can be chosen.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `options` | options |  | A list of values, or a map of values to labels. A label can also be `{label: …, enabled: …}`. |
| `default` | any |  | Value before anything is set. |

### segmented

All options next to each other; one can be chosen.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `options` | options |  | A list of values, or a map of values to labels. A label can also be `{label: …, enabled: …}`. |
| `default` | any |  | Value before anything is set. |

### slider

Click a place on the track to choose a number. Clicking the number opens Minecraft's own slider, which can be dragged.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `range` | range |  | Smallest and largest value, such as `[0, 10]`. |
| `step` | number | `1` | Distance between values. |
| `default` | number |  | Value before anything is set. |

### stepper

A number with − and + buttons.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `range` | range |  | Smallest and largest value, such as `[0, 10]`. |
| `step` | number | `1` | Distance between values. |
| `default` | number |  | Value before anything is set. |

### input

A line of text. Clicking it opens Minecraft's own text field.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `default` | text |  | Value before anything is set. |
| `placeholder` | text |  | Shown while it is empty. |
| `maxLength` | int | `100` | Most characters allowed. |

### textarea

Several lines of text, edited in Minecraft's own text field.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `bind` | key |  | Name of the value this control shows and changes. |
| `default` | text |  | Value before anything is set. |
| `placeholder` | text |  | Shown while it is empty. |
| `maxLength` | int | `500` | Most characters allowed. |
| `lines` | int | `3` | Lines shown. |

## Navigation

### tabs

Shows one `tab` at a time. Has children.

Value: its children

| Property | Kind | Default | |
|---|---|---|---|
| `bind` | key |  | Name of the value this control shows and changes. |

### tab

One page of `tabs`. Has children.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text |  | Text next to the control. |
| `icon` | item |  | Icon on the tab. |

### list

Repeats its children for every element, split into pages. Has children.

Value: `list`

| Property | Kind | Default | |
|---|---|---|---|
| `list` (value) | expr |  | The list to show. |
| `as` | key | `item` | Name of the current element inside the children. |
| `rows` | int | `5` | Elements per page. |
| `empty` | text |  | Text shown when the list is empty. |

### pagination

Buttons to move between pages.

Value: `pages`

| Property | Kind | Default | |
|---|---|---|---|
| `pages` (value) | int | `1` | Number of pages. |
| `bind` | key |  | Name of the value this control shows and changes. |

### breadcrumbs

A path such as `Home > Shop`. An element with `open` can be clicked.

Value: `items`

| Property | Kind | Default | |
|---|---|---|---|
| `items` (value) | list |  | Texts, or `{label: …, open: …}`. |

### back

A button that returns to the previous layout.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text | `Back` | Text on the button. |

### close

A button that closes the dialog.

Value: `label`

| Property | Kind | Default | |
|---|---|---|---|
| `label` (value) | text | `Close` | Text on the button. |

## Advanced

### repeat

Repeats its children for every element of a list, or a number of times. Has children.

Value: `repeat`

| Property | Kind | Default | |
|---|---|---|---|
| `repeat` (value) | expr |  | The list or number. |
| `as` | key | `item` | Name of the current element; `<name>_index` counts from 0. |

### if

Shows its children only when a condition holds. Has children.

Value: `condition`

| Property | Kind | Default | |
|---|---|---|---|
| `condition` (value) | expr |  | The condition. |
| `else` | components |  | Children shown otherwise. |

### use

Inserts a reusable component. Every other property is one of its parameters. Has children.

Value: `component`

| Property | Kind | Default | |
|---|---|---|---|
| `component` (value) | key |  | Component name, or `namespace:name`. |

### slot

Inside a reusable component: the place for the children given by `use`.

Value: `name`

| Property | Kind | Default | |
|---|---|---|---|
| `name` (value) | key |  | Not used. |

## Theme tokens

Colors unless marked. Use a color token by name anywhere a color is expected.

| Token | Vanilla theme |
|---|---|
| `text` | `#ffffff` |
| `heading` | `#ffff55` |
| `muted` | `#aaaaaa` |
| `danger` | `#ff5555` |
| `success` | `#55ff55` |
| `accent` | `#55ffff` |
| `panel` | `#1b1b1b` |
| `panelBorder` | `#3f3f3f` |
| `card` | `#262626` |
| `cardBorder` | `#3f3f3f` |
| `button` | `#6f6f6f` |
| `buttonText` | `#ffffff` |
| `buttonLight` | `#aaaaaa` |
| `buttonDark` | `#565656` |
| `buttonBorder` | `#000000` |
| `selected` | `#3c7a3a` |
| `selectedText` | `#ffffff` |
| `selectedLight` | `#6cb567` |
| `selectedDark` | `#255024` |
| `disabled` | `#2b2b2b` |
| `disabledText` | `#8b8b8b` |
| `disabledBorder` | `#000000` |
| `field` | `#000000` |
| `fieldBorder` | `#a0a0a0` |
| `fieldText` | `#e0e0e0` |
| `placeholder` | `#8b8b8b` |
| `track` | `#3a3a3a` |
| `fill` | `#4c9a48` |
| `knob` | `#dcdcdc` |
| `badge` | `#3f5f8f` |
| `divider` | `#5a5a5a` |
| `slot` | `#8b8b8b` |
| `gap` | 6 px |
| `padding` | 6 px |
| `controlHeight` | 20 px |
| `controlWidth` | 50 % |
| `textShadow` | true |
| `frame` | true |
| `frameBorder` | `#5a5a5a` |
| `frameBackground` | `#141414` |
| `frameBlock` | `none`, or `white_stained_glass`, `light_gray_stained_glass`, `gray_stained_glass`, `black_stained_glass`, `brown_stained_glass`, `red_stained_glass`, `orange_stained_glass`, `yellow_stained_glass`, `lime_stained_glass`, `green_stained_glass`, `cyan_stained_glass`, `light_blue_stained_glass`, `blue_stained_glass`, `purple_stained_glass`, `magenta_stained_glass`, `pink_stained_glass`, `tinted_glass`, `ice`, `slime_block`, `honey_block` |

Named styles of the vanilla theme: `heading`, `paragraph`, `muted`, `danger`, `success`, `panel`, `card`.

Symbols: `check`, `cross`, `down`, `up`, `left`, `right`, `dot`, `ring`, `disc`, `heart`, `star`, `plus`, `minus`, `lock`, `pencil`, `question`, `bolt`, `square`.
