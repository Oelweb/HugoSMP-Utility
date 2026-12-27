package de.hugoutility.gui;

import de.hugoutility.compat.Compat;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Button in the pause menu. */
public final class PauseButton {
    private static final int WIDTH = 204, HEIGHT = 20;

    private PauseButton() {}

    public static void onScreen(Screen screen) {
        if (!(screen instanceof PauseScreen)) return;
        List<AbstractWidget> widgets = Compat.widgets(screen);
        // With F3 + Esc the pause menu has no buttons on purpose (only the title).
        List<Button> buttons = widgets.stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        if (buttons.isEmpty()) return;
        int below = buttons.stream().mapToInt(b -> b.getY() + b.getHeight()).max().orElse(0) + 4;
        boolean fits = below + HEIGHT <= screen.height;
        int width = fits ? WIDTH : 104;
        int x = fits ? (screen.width - width) / 2 : 4, y = fits ? below : 4;
        widgets.add(Button.builder(Component.literal("HugoUtility"), b -> Compat.open(new MenuScreen())).bounds(x, y, width, HEIGHT).build());
        Compat.afterDraw(screen, (d, mx, my) -> Theme.logo(d, x + 3, y + 2, 16));
    }
}
