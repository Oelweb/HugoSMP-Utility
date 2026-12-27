package de.hugoutility.gui;

import de.hugoutility.compat.Compat;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Small logo button in the pause menu, to the right of the row with "Options...". */
public final class PauseButton {
    private static final int SIZE = 20, GAP = 4;

    private PauseButton() {}

    public static void onScreen(Screen screen) {
        if (!(screen instanceof PauseScreen)) return;
        List<AbstractWidget> widgets = Compat.widgets(screen);
        // With F3 + Esc the pause menu has no buttons on purpose (only the title).
        List<AbstractWidget> buttons = widgets.stream().filter(Button.class::isInstance).toList();
        if (buttons.isEmpty()) return;
        AbstractWidget options = buttons.stream().filter(b -> b.getMessage().equals(Component.translatable("menu.options"))).findFirst().orElse(buttons.getLast());
        int x = options.getRight() + GAP, y = options.getY();
        // Skip everything already in this row, also buttons of other mods.
        for (Optional<AbstractWidget> taken; (taken = at(buttons, x, y)).isPresent(); ) x = taken.get().getRight() + GAP;
        Button button = Button.builder(Component.empty(), b -> Compat.open(new MenuScreen())).bounds(x, y, SIZE, SIZE)
                .tooltip(Tooltip.create(Component.literal("HugoUtility"))).createNarration(s -> Component.literal("HugoUtility")).build();
        widgets.add(button);
        Compat.afterDraw(screen, (d, mx, my) -> Theme.logo(d, button.getX() + 2, button.getY() + 2, 16));
    }

    private static Optional<AbstractWidget> at(List<AbstractWidget> buttons, int x, int y) {
        return buttons.stream().filter(b -> b.getX() < x + SIZE && b.getRight() > x && b.getY() < y + SIZE && b.getBottom() > y).findFirst();
    }
}
