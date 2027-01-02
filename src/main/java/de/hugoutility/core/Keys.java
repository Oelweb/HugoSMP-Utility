package de.hugoutility.core;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Compat;
import de.hugoutility.feature.Builds;
import de.hugoutility.feature.Containers;
import de.hugoutility.feature.Copy;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Lookup;
import de.hugoutility.feature.SellHelp;
import de.hugoutility.gui.CommandScreen;
import de.hugoutility.gui.MarketScreen;
import de.hugoutility.gui.MenuScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

/** Hands key presses to the modules. */
public final class Keys {
    /** Menu key at the last comparison, null before the first one. */
    private static String menuKey;

    private Keys() {}

    /** The menu key can be changed in our menu and in the controls of the game. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        KeyMapping controls = HugoUtility.MENU_KEY;
        if (sync(controls, Modules.MENU_KEY)) {
            Config.save();
            mc.options.save();
        }
        // Keyboard presses arrive in press(); only mouse buttons, or a key pressed without its CTRL, end up here.
        boolean clicked = false;
        while (controls.consumeClick()) clicked = true;
        if (clicked && !Modules.MENU_KEY.ctrl() && mc.player != null && Compat.screen() == null) Compat.open(new MenuScreen());
    }

    /** The side that changed wins. At the start that is the controls, unless they still have the default. CTRL exists only on our side. */
    static boolean sync(KeyMapping controls, Setting.Key own) {
        String theirs = controls.saveString(), ours = own.key().getName();
        boolean differ = !theirs.equals(ours);
        if (differ && (menuKey == null ? !controls.isDefault() : !theirs.equals(menuKey))) {
            own.value = theirs;
        } else if (differ) {
            controls.setKey(own.key());
            KeyMapping.resetMapping();
        }
        menuKey = controls.saveString();
        return differ;
    }

    private static boolean matches(Module m, Setting.Key k, KeyEvent e) {
        return m.on && matches(k, e);
    }

    /** Keys without CTRL also work while sprinting with CTRL held; combinations are checked first. */
    public static boolean matches(Setting.Key k, KeyEvent e) {
        return k.bound() && (!k.ctrl() || e.hasControlDown()) && k.key().equals(InputConstants.getKey(e));
    }

    /** @return true if the key was used */
    public static boolean press(KeyEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        Screen screen = Compat.screen();
        if (Modules.locked()) {
            if (screen != null || !matches(Modules.MENU_KEY, e)) return false;
            Compat.open(new MenuScreen());
            return true;
        }
        if (screen == null) return inGame(e);
        if (screen instanceof AbstractContainerScreen<?> container && !(screen.getFocused() instanceof EditBox)) return inContainer(container, e);
        return false;
    }

    private static boolean inGame(KeyEvent e) {
        if (Builds.key(e)) return true;
        if (matches(Modules.COPY, Modules.COPY_KEY, e)) Copy.block();
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_AH, e)) Copy.searchBlock("ah");
        else if (matches(Modules.QUICK_SEARCH, Modules.SEARCH_ORDER, e)) Copy.searchBlock("order");
        else if (matches(Modules.MENU_KEY, e)) Compat.open(new MenuScreen());
        else if (matches(Modules.MARKET, Modules.MARKET_KEY, e)) Compat.open(new MarketScreen());
        else if (matches(Modules.BLUEPRINT, Modules.BLUEPRINT_KEY, e)) Builds.open();
        else if (matches(Modules.COMMANDS, Modules.COMMANDS_KEY, e)) Compat.open(new CommandScreen());
        else if (matches(Modules.FRIENDS, Modules.FRIENDS_REPLY, e)) Friends.reply();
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
