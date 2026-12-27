package de.hugoutility.feature;

import de.hugoutility.core.Config;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/** Shopping list: counts what is already in the inventory (and in shulkers inside it). */
public final class Shopping {
    private Shopping() {}

    public static long have(Config.Want w) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        long sum = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            if (w.is(ItemPrices.key(s))) sum += s.getCount();
            sum += (long) s.getCount() * ItemPrices.contents(s).filter(c -> w.is(ItemPrices.key(c))).mapToInt(ItemStack::getCount).sum();
        }
        return sum;
    }

    public static List<Config.Want> open() {
        return Config.wants.stream().filter(w -> have(w) < w.amount).toList();
    }
}
