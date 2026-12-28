package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.LoreParser;
import de.hugoutility.logic.Money;
import de.hugoutility.mixin.ContainerScreenAccessor;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Overlays on inventories and chests. */
public final class Containers {
    private static int mouseX, mouseY;
    private static long valuedAt, markedAt;
    private static int[] marks = {};
    private static double own, other;
    /** Items in the chest without a known price: key → item. */
    private static final Map<String, ItemStack> UNKNOWN = new LinkedHashMap<>();
    /** Keys already searched for by click; an item nobody sells must not block the others. */
    private static final Set<String> SEARCHED = new HashSet<>();
    /** Value in the ender chest title: x, y, width. */
    private static int[] label;

    private Containers() {}

    public static void onScreen(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container)) return;
        valuedAt = markedAt = 0;
        label = null;
        Compat.afterDraw(screen, (d, mx, my) -> {
            mouseX = mx;
            mouseY = my;
            draw(container, d);
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !(e.button() == InputConstants.MOUSE_BUTTON_LEFT && searchNext(e.x(), e.y())) && (
                e.button() == InputConstants.MOUSE_BUTTON_MIDDLE || Market.allowClick(container, slotAt(container, e.x(), e.y()))));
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
        boolean ender = Market.context() == Market.Context.NONE && enderChest(screen);
        if ((Modules.INV_VALUE.on || ender) && !(screen instanceof CreativeModeInventoryScreen)) count(screen);
        if (Modules.INV_VALUE.on && !(screen instanceof CreativeModeInventoryScreen)) drawValue(screen, d, ender);
        if (ender) drawEnderChest(screen, d);
        if (Modules.HIGHLIGHT.on || Market.context() != Market.Context.NONE) drawMarks(screen, d);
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
            marks = slots.stream().mapToInt(s -> s.container == Minecraft.getInstance().player.getInventory() ? 0 : Live.marked(s) ? Theme.TEXT : !Modules.HIGHLIGHT.on ? 0 : Market.highlight(screen, s.getItem(), open)).toArray();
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

    private static boolean enderChest(AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        // The second check covers every other game language.
        return LoreParser.enderChest(title) || title.equals(Component.translatable("container.enderchest").getString());
    }

    private static void count(AbstractContainerScreen<?> screen) {
        long now = System.currentTimeMillis();
        if (now - valuedAt <= 500) return;
        valuedAt = now;
        own = other = 0;
        UNKNOWN.clear();
        for (Slot s : screen.getMenu().slots) {
            double value = ItemPrices.value(s.getItem());
            if (s.container == Minecraft.getInstance().player.getInventory()) {
                own += value;
            } else {
                other += value;
                ItemPrices.unpriced(s.getItem()).forEach(i -> UNKNOWN.putIfAbsent(ItemPrices.key(i), i));
            }
        }
    }

    /** Always there, in the title row of the ender chest; "+" means that some prices are missing. */
    private static void drawEnderChest(AbstractContainerScreen<?> screen, Draw d) {
        ContainerScreenAccessor pos = (ContainerScreenAccessor) screen;
        String text = other <= 0 && !UNKNOWN.isEmpty() ? t("No prices yet") : Money.format(other) + (UNKNOWN.isEmpty() ? "" : "+");
        int w = Draw.font().width(text) + 8, x = pos.hugoutility$left() + 169 - w, y = pos.hugoutility$top() + 4;
        // Long titles from plugins need the row for themselves.
        if (Draw.font().width(screen.getTitle()) + w > 156) y = Math.max(0, pos.hugoutility$top() - 13);
        d.fill(x, y, w, 12, Theme.PANEL);
        d.text(text, x + 4, y + 2, other > 0 ? Theme.GREEN : Theme.MUTED);
        label = new int[] {x, y, w};
        if (UNKNOWN.isEmpty() || !onLabel(mouseX, mouseY)) return;
        hint(d, t("%s items without a known price", UNKNOWN.size()), x + w, y + 13);
        hint(d, t("Click: search %s in the AH", next().getHoverName().getString()), x + w, y + 25);
    }

    private static void hint(Draw d, String hint, int right, int y) {
        int hw = Draw.font().width(hint) + 8, hx = Math.clamp(right - hw, 0, Math.max(0, d.screenWidth() - hw));
        d.layer();
        d.fill(hx, y, hw, 12, Theme.BLACK);
        d.text(hint, hx + 4, y + 2, Theme.TEXT);
    }

    private static boolean onLabel(double mx, double my) {
        return label != null && mx >= label[0] && mx < label[0] + label[2] && my >= label[1] && my < label[1] + 12;
    }

    private static ItemStack next() {
        if (SEARCHED.containsAll(UNKNOWN.keySet())) SEARCHED.clear();
        return UNKNOWN.entrySet().stream().filter(e -> !SEARCHED.contains(e.getKey())).findFirst().orElseThrow().getValue();
    }

    /** One click = one search, never by itself. */
    private static boolean searchNext(double mx, double my) {
        if (UNKNOWN.isEmpty() || !onLabel(mx, my)) return false;
        ItemStack stack = next();
        SEARCHED.add(ItemPrices.key(stack));
        Copy.search("ah", stack);
        return true;
    }

    private static void drawValue(AbstractContainerScreen<?> screen, Draw d, boolean ender) {
        // In market and sell menus a "chest value" would be misleading; the ender chest shows it in its title row.
        boolean chest = !ender && other > 0 && Market.context() == Market.Context.NONE;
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
