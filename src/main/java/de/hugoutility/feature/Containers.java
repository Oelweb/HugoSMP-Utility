package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.Money;
import de.hugoutility.mixin.ContainerScreenAccessor;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Overlays on inventories and chests. */
public final class Containers {
    private static int mouseX, mouseY;
    private static long valuedAt, markedAt;
    private static int[] marks = {};
    private static double own, other;

    private Containers() {}

    public static void onScreen(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container)) return;
        valuedAt = markedAt = 0;
        Compat.afterDraw(screen, (d, mx, my) -> {
            mouseX = mx;
            mouseY = my;
            draw(container, d);
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, e) ->
                e.button() == InputConstants.MOUSE_BUTTON_MIDDLE || Market.allowClick(container, slotAt(container, e.x(), e.y())));
    }

    private static Slot slotAt(AbstractContainerScreen<?> screen, double mx, double my) {
        ContainerScreenAccessor pos = (ContainerScreenAccessor) screen;
        double x = mx - pos.hugoutility$left(), y = my - pos.hugoutility$top();
        for (Slot s : screen.getMenu().slots) {
            if (s.isActive() && x >= s.x - 1 && x < s.x + 17 && y >= s.y - 1 && y < s.y + 17) return s;
        }
        return null;
    }

    public static ItemStack hoveredStack(AbstractContainerScreen<?> screen) {
        Slot slot = slotAt(screen, mouseX, mouseY);
        return slot == null ? ItemStack.EMPTY : slot.getItem();
    }

    private static void draw(AbstractContainerScreen<?> screen, Draw d) {
        if (Modules.INV_VALUE.on && !(screen instanceof CreativeModeInventoryScreen)) drawValue(screen, d);
        if (Modules.HIGHLIGHT.on) drawMarks(screen, d);
        ItemStack hovered = hoveredStack(screen);
        if (Modules.SHULKER.on && ItemPrices.contents(hovered).findAny().isPresent()) drawShulker(hovered, d);
        Toasts.draw(d);
    }

    private static void drawMarks(AbstractContainerScreen<?> screen, Draw d) {
        long now = System.currentTimeMillis();
        List<Slot> slots = screen.getMenu().slots;
        if (now - markedAt > 250) {
            markedAt = now;
            List<Config.Want> open = Market.context() == Market.Context.AH ? Shopping.open() : List.of();
            marks = slots.stream().mapToInt(s -> s.container == Minecraft.getInstance().player.getInventory() ? 0 : Market.highlight(screen, s.getItem(), open)).toArray();
        }
        ContainerScreenAccessor pos = (ContainerScreenAccessor) screen;
        float pulse = Modules.ANIMATIONS.value ? 0.75f + 0.25f * (float) Math.sin(now % 100_000 / 250.0) : 1;
        for (int i = 0; i < Math.min(marks.length, slots.size()); i++) {
            if (marks[i] == 0 || !slots.get(i).isActive()) continue;
            int x = pos.hugoutility$left() + slots.get(i).x, y = pos.hugoutility$top() + slots.get(i).y;
            d.outline(x - 1, y - 1, 18, 18, Theme.alpha(marks[i], pulse));
            d.outline(x, y, 16, 16, Theme.alpha(marks[i], pulse * 0.5f));
        }
    }

    private static void drawValue(AbstractContainerScreen<?> screen, Draw d) {
        long now = System.currentTimeMillis();
        if (now - valuedAt > 500) {
            valuedAt = now;
            own = other = 0;
            for (Slot s : screen.getMenu().slots) {
                if (s.container == Minecraft.getInstance().player.getInventory()) own += ItemPrices.value(s.getItem());
                else other += ItemPrices.value(s.getItem());
            }
        }
        // In market and sell menus a "chest value" would be misleading.
        boolean chest = other > 0 && Market.context() == Market.Context.NONE;
        if (own <= 0 && !chest) return;
        String text = (own > 0 ? t("Inventory %s", Money.format(own)) : "") + (own > 0 && chest ? "  ·  " : "") + (chest ? t("Chest %s", Money.format(other)) : "");
        ContainerScreenAccessor pos = (ContainerScreenAccessor) screen;
        int x = pos.hugoutility$left(), y = pos.hugoutility$top() + pos.hugoutility$height() + 3;
        if (y + 13 > d.screenHeight()) y = Math.max(0, pos.hugoutility$top() - 15);
        d.fill(x, y, Draw.font().width(text) + 8, 13, Theme.PANEL);
        d.fill(x, y, 2, 13, Theme.accent);
        d.text(text, x + 5, y + 3, Theme.TEXT);
    }

    private static void drawShulker(ItemStack stack, Draw d) {
        // Keep the gaps so that the preview looks like the shulker itself.
        List<ItemStack> items = Compat.contents(stack.get(DataComponents.CONTAINER)).limit(54).toList();
        int rows = Math.max(3, (items.size() + 8) / 9), w = 9 * 18 + 8, h = rows * 18 + 8;
        int x = Math.clamp(mouseX + 8, 0, Math.max(0, d.screenWidth() - w));
        int y = mouseY - h - 20;
        if (y < 0) y = Math.min(d.screenHeight() - h, mouseY + 60);
        d.layer();
        d.fill(x, y, w, h, 0xFF130E16);
        d.outline(x, y, w, h, Theme.PURPLE);
        for (int i = 0; i < rows * 9; i++) {
            int sx = x + 4 + i % 9 * 18, sy = y + 4 + i / 9 * 18;
            d.fill(sx, sy, 17, 17, 0x30FFFFFF);
            if (i < items.size() && !items.get(i).isEmpty()) d.item(items.get(i), sx, sy, true);
        }
    }
}
