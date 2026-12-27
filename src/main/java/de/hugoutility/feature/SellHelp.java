package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Modules;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemStack;

/** Suggests a selling price. You always send the command yourself. */
public final class SellHelp {
    private SellHelp() {}

    /** Suggestion for the whole stack or -1. */
    public static double total(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        if (ItemPrices.contents(stack).findAny().isPresent()) {
            double value = ItemPrices.value(stack);
            return value > 0 ? value : -1;
        }
        PriceBook.Entry e = ItemPrices.entry(stack);
        double unit = e == null ? -1 : PriceBook.suggest(e, Modules.SELL_UNDERCUT.value, System.currentTimeMillis(), ItemPrices.window());
        return unit > 0 ? unit * stack.getCount() : -1;
    }

    public static void run() {
        ItemStack hand = Minecraft.getInstance().player.getMainHandItem();
        if (hand.isEmpty()) {
            Toasts.info(t("Hold the item in your hand first"));
            return;
        }
        double total = total(hand);
        if (total < 1) {
            Toasts.info(t("No price known yet, look the item up in the AH first"));
            return;
        }
        Toasts.info(t("Suggestion: %s for %sx. Press Enter to list it.", Money.format(total), hand.getCount()));
        Compat.openNextTick(new ChatScreen("/" + Modules.SELL_COMMAND.value.strip().replaceFirst("^/", "") + " " + (long) total, false));
    }
}
