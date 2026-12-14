# Java

Compile against `Trellis-1.0.1.jar` and put `depend: [Trellis]` into your `plugin.yml`. Use everything from the
main thread. The public classes are in `dev.trellis.paper`, and the layout classes in `dev.trellis.core`.

```java
Trellis trellis = Trellis.get();

trellis.layout("shop:merchant")
    .data("merchant.name", "Blacksmith")
    .data("items", List.of(Map.of("id", "lantern", "name", "Lantern", "price", 5)))
    .data("balance", balance(player))
    .value("quantity", 1)
    .on(LayoutEvent.Action.class, e -> {
        if (!e.getName().equals("purchase")) return;
        String item = (String) e.getArgs().get("item");
        long amount = (Long) e.getArgs().get("quantity");
        if (!shop.buy(e.getPlayer(), item, amount)) return;   // checks price and balance itself
        e.getView().data("balance", balance(e.getPlayer()));  // drawn after the handler
    })
    .open(player);
```

Data can be texts, numbers, booleans, lists, maps and `ItemStack`s. Numbers arrive as `Long` or `Double`.
`open` returns the `LayoutView`, or null if the player doesn't have the layout's permission.

`openInWorld(player)` instead of `open(player)` places it in the world, in front of the player; `openInWorld(player, 0.3)` sets
the size of a pixel (0.23 without it). `trellis.hasFonts(player)` says whether a player has the resource pack, so whether
layouts look as designed.

For a layout that belongs to a place, such as a waystone, `inWorldAt(location)` puts the middle of it there instead of three blocks
in front of the player (it turns to them to start with), and `closeWhenLookedAway()` closes it half a second after they stop looking at
it, or three seconds after it opened if they never did. Both go before `openInWorld`.

In a `paper-plugin.yml`, the dependency is `Trellis: {load: BEFORE, required: true, join-classpath: true}` under
`dependencies: server:`.

## Layouts in code

```java
Layout layout = Element.layout("Confirm")
    .with("width", 220)
    .add(Element.of("text", "Delete this home?"))
    .actions(
        Element.of("button", "Delete").with("emit", "delete"),
        Element.of("button", "Keep").with("close", true))
    .build();                                                  // throws with every mistake listed
trellis.layout("homes:confirm", layout).open(player);
```

## The open dialog

`trellis.view(player)` gives the `LayoutView` a player has open, or null: `value(name)`, `values()`, `value(name, new)`,
`data(name)`, `data(name, new)`, `isInWorld()`, `refresh()`, `close()`, `back()`, and `open(draft)` to put another one on top.

## Events

`LayoutEvent.Open`, `Close` (with a reason), `Click` (can be cancelled), `Change`, `Action`, `Submit` and `Cancel`. They are
Bukkit events, so a listener gets them for all layouts; `.on(…)` is only for one. `getLayoutId()` and `getControlId()` say where
they come from.

## Adding things

- `registerLayout("shop:main", text)`: a YAML or JSON file of your plugin. Servers can replace it with a file or datapack that has the same id
- `registerLayout("shop:main", layout)` and `registerComponent("shop:ware", definition)`: used like those from files
- `registerData("balance", player -> …)`: asked again before every drawing, for every layout that uses `{{ balance }}`
- `registerIcons(value -> "my_pack:ruby")`: which icon stands for an item of your own
