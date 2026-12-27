package de.hugoutility.core;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.Compat;
import de.hugoutility.feature.Containers;
import de.hugoutility.feature.Copy;
import de.hugoutility.feature.Lookup;
import de.hugoutility.feature.SellHelp;
import de.hugoutility.gui.CommandScreen;
import de.hugoutility.gui.MarketScreen;
import de.hugoutility.gui.MenuScreen;
import de.hugoutility.gui.PlayersScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

/** Verteilt Tastendrücke an die Module. */
public final class Keys {
    private Keys() {}

    private static boolean matches(Module m, Setting.Key k, KeyEvent e) {
        return m.on && matches(k, e);
    }

    /** Tasten ohne STRG gehen auch beim Sprinten mit gehaltener STRG-Taste; Kombinationen werden zuerst geprüft. */
    public static boolean matches(Setting.Key k, KeyEvent e) {
        return k.bound() && (!k.ctrl() || e.hasControlDown()) && k.key().equals(InputConstants.getKey(e));
    }

    /** @return true, wenn die Taste verbraucht ist */
    public static boolean press(KeyEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        Screen screen = Compat.screen();
        if (screen == null) return inGame(e);
        if (screen instanceof AbstractContainerScreen<?> container && !(screen.getFocused() instanceof EditBox)) return inContainer(container, e);
        return false;
    }

    private static boolean inGame(KeyEvent e) {
        if (matches(Modules.COPY, Modules.COPY_KEY, e)) Copy.block();
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_AH, e)) Copy.searchBlock("ah");
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_ORDER, e)) Copy.searchBlock("order");
        else if (matches(Modules.MENU_KEY, e)) Compat.open(new MenuScreen());
        else if (matches(Modules.MARKET, Modules.MARKET_KEY, e)) Compat.open(new MarketScreen());
        else if (matches(Modules.COMMANDS, Modules.COMMANDS_KEY, e)) Compat.open(new CommandScreen());
        else if (matches(Modules.PLAYERS, Modules.PLAYERS_KEY, e)) Compat.open(new PlayersScreen());
        else if (matches(Modules.SELL_HELP, Modules.SELL_KEY, e)) SellHelp.run();
        else if (matches(Modules.LOOKUP, Modules.LOOKUP_KEY, e)) Lookup.run();
        else return false;
        return true;
    }

    private static boolean inContainer(AbstractContainerScreen<?> screen, KeyEvent e) {
        ItemStack stack = Containers.hoveredStack(screen);
        if (stack.isEmpty()) return false;
        if (matches(Modules.COPY, Modules.COPY_KEY, e)) Copy.item(stack, e.hasShiftDown());
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_AH, e)) Copy.search("ah", stack);
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_ORDER, e)) Copy.search("order", stack);
        else return false;
        return true;
    }
}
