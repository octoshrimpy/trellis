package dev.trellis.paper;

import dev.trellis.core.*;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.*;
import java.util.function.Function;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.event.HoverEventSource;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

/** Shows layouts with Paper's dialog API. */
final class PaperDisplay implements Display {
    private final String noPack;

    /** @param noPack line above a dialog for players without the resource pack, or "" */
    PaperDisplay(String noPack) { this.noPack = noPack; }

    @Override
    public void show(Player player, Frame f, Function<Object, String> keys, boolean plain) {
        List<DialogBody> body = new ArrayList<>();
        List<ActionButton> buttons = new ArrayList<>();
        if (plain) {
            PlainView v = PlainView.of(f);
            if (!noPack.isEmpty()) body.add(DialogBody.plainMessage(markup(noPack), 300));
            for (String l : v.lines()) body.add(DialogBody.plainMessage(Component.text(l), 300));
            for (PlainView.Button b : v.buttons()) buttons.add(button(Component.text(b.label()), null, 150, b.action(), keys));
        } else {
            body.add(DialogBody.plainMessage(text(f.encode(), keys), Math.min(1024, f.width() + NativeText.SLACK)));
        }
        Frame.Footer exit = f.exit();
        ActionButton leave = null;
        for (Frame.Footer b : f.footer()) {
            Component label = markup(b.label());
            if (b.action() < 0) label = Component.text(Markup.plain(b.label()), TextColor.color(0x777777));
            ActionButton a = button(label, b.tooltip(), b.width(), b.action(), keys);
            if (b == exit) leave = a; else buttons.add(a);
        }
        // Minecraft wants at least one button that isn't the exit button
        DialogType type = !buttons.isEmpty() ? DialogType.multiAction(buttons, leave, f.footerColumns())
            : leave != null ? DialogType.notice(leave) : DialogType.notice(ActionButton.create(Component.empty(), null, 1, null));
        send(player, markup(f.title()), f.escape() && leave != null, body, List.of(), type);
    }

    @Override
    public void edit(Player player, Frame.Edit e, String title, Function<Object, String> keys) {
        Component label = markup(e.label());
        DialogInput input;
        if (e.number()) {
            double now = Values.number(e.value()) == null ? e.min() : Values.number(e.value());
            input = DialogInput.numberRange("value", label, (float) e.min(), (float) Math.max(e.max(), e.min() + 1)).width(300).step(e.step() > 0 ? (float) e.step() : 1f).initial((float) now).build();
        } else {
            String s = Values.text(e.value());
            var b = DialogInput.text("value", label).width(300).maxLength(e.maxLength()).initial(s.length() > e.maxLength() ? s.substring(0, e.maxLength()) : s);
            if (e.multiline()) b.multiline(TextDialogInput.MultilineOptions.create(null, 100));
            input = b.build();
        }
        send(player, markup(title), true, List.of(), List.of(input), DialogType.confirmation(
            ActionButton.create(Component.translatable("gui.done"), null, 150, DialogAction.customClick(Key.key(keys.apply("edit")), null)),
            ActionButton.create(Component.translatable("gui.cancel"), null, 150, DialogAction.customClick(Key.key(keys.apply("cancel")), null))));
    }

    @Override
    public void close(Player player) { player.closeDialog(); }

    @Override
    public Object tooltip(org.bukkit.inventory.ItemStack item) { return item.asHoverEvent(); }

    private static void send(Player p, Component title, boolean escape, List<DialogBody> body, List<DialogInput> inputs, DialogType type) {
        // "none": the server sends the next dialog or closes it, so the player never drops back into the game in between
        p.showDialog(Dialog.create(b -> b.empty()
            .base(DialogBase.builder(title).canCloseWithEscape(escape).pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).inputs(inputs).build())
            .type(type)));
    }

    private static ActionButton button(Component label, String tooltip, int width, int action, Function<Object, String> keys) {
        return ActionButton.create(label, tooltip == null ? null : markup(tooltip), Math.max(1, Math.min(1024, width)),
            action < 0 ? null : DialogAction.staticAction(ClickEvent.custom(Key.key(keys.apply(action)))));
    }

    static Component text(Encoder.Encoded e, Function<Object, String> keys) {
        TextComponent.Builder out = Component.text();
        Map<String, Key> fonts = new HashMap<>();
        Map<Object, HoverEventSource<?>> hovers = new IdentityHashMap<>();
        for (int i = 0; i < e.lines().size(); i++) {
            if (i > 0) out.append(Component.newline());
            for (Encoder.Run r : e.lines().get(i)) {
                TextComponent.Builder c = Component.text().content(r.text()).font(fonts.computeIfAbsent(r.font(), Key::key));
                if (r.color() >= 0) c.color(TextColor.color(r.color()));
                if (!r.shadow()) c.shadowColor(ShadowColor.none());
                if (r.bold()) c.decorate(TextDecoration.BOLD);
                if (r.italic()) c.decorate(TextDecoration.ITALIC);
                if (r.action() >= 0) c.clickEvent(ClickEvent.custom(Key.key(keys.apply(r.action()))));
                if (r.tooltip() != null) c.hoverEvent(hovers.computeIfAbsent(r.tooltip(), PaperDisplay::hover));
                out.append(c);
            }
        }
        return out.build();
    }

    private static HoverEventSource<?> hover(Object tooltip) {
        return tooltip instanceof HoverEventSource<?> h ? h : HoverEvent.showText(markup(Values.text(tooltip)));
    }

    static Component markup(String s) {
        TextComponent.Builder out = Component.text();
        for (Font.Span x : Markup.parse(s, Theme.VANILLA, 0xFFFFFF, false, false)) {
            TextComponent.Builder c = Component.text().content(x.text());
            if (x.color() != 0xFFFFFF) c.color(TextColor.color(x.color()));
            if (x.bold()) c.decorate(TextDecoration.BOLD);
            if (x.italic()) c.decorate(TextDecoration.ITALIC);
            out.append(c);
        }
        return out.build();
    }
}
