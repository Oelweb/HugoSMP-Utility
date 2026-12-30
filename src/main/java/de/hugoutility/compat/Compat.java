package de.hugoutility.compat;

//? if >=26.3
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
//? if <26.4
/*import net.minecraft.core.registries.BuiltInRegistries;*/
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
//? if <26.3
/*import net.minecraft.util.Util;*/
//? if >=26.1 {
import net.minecraft.world.inventory.ContainerInput;
//?} else {
/*import net.minecraft.world.inventory.ClickType;
*///?}
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** All API differences between 1.21.11 and 26.4.1 that are not directly about drawing. */
public final class Compat {
    private Compat() {}

    public interface ScreenDraw {
        void draw(Draw d, int mouseX, int mouseY);
    }

    public static Screen screen() {
        //? if >=26.2 {
        return Minecraft.getInstance().gui.screen();
        //?} else
        /*return Minecraft.getInstance().screen;*/
    }

    public static void open(Screen screen) {
        //? if >=26.2 {
        Minecraft.getInstance().gui.setScreen(screen);
        //?} else
        /*Minecraft.getInstance().setScreen(screen);*/
    }

    private static Screen next;

    /** For keys that open a screen with a text field: otherwise the pressed letter ends up in the field. */
    public static void openNextTick(Screen screen) {
        next = screen;
    }

    public static void tick() {
        if (next == null) return;
        Screen screen = next;
        next = null;
        open(screen);
    }

    /** Does the server have this command? */
    public static boolean hasCommand(String name) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return false;
        //? if >=26.4 {
        return !connection.commandSuggestions().parse(name, connection.getSuggestionsProvider()).parseResults().getContext().getNodes().isEmpty();
        //?} else
        /*return connection.getCommands().getRoot().getChild(name) != null;*/
    }

    public static boolean isDown(int key) {
        //? if >=26.3 {
        return InputConstants.isKeyDown(key);
        //?} else
        /*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);*/
    }

    /** Line in your own chat that nobody else sees. */
    public static void chat(Component line) {
        //? if >=26.1 {
        Minecraft.getInstance().player.sendSystemMessage(line);
        //?} else
        /*Minecraft.getInstance().player.displayClientMessage(line, false);*/
    }

    public static void sound(Holder<SoundEvent> sound, float pitch) {
        //? if >=26.4 {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 1f));
        //?} else
        /*Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound.value(), pitch, 1f));*/
    }

    /** For something really finished. */
    public static void fanfare() {
        //? if >=26.4 {
        sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        //?} else
        /*sound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE), 1f);*/
    }

    /** Shows a folder in the file manager. */
    public static void openFolder(Path folder) {
        //? if >=26.3 {
        Blaze3D.openPath(folder);
        //?} else
        /*Util.getPlatform().openPath(folder);*/
    }

    /** Left click on a slot of the open container. */
    public static void click(int container, int slot) {
        Minecraft mc = Minecraft.getInstance();
        //? if >=26.1 {
        mc.gameMode.handleContainerInput(container, slot, 0, ContainerInput.PICKUP, mc.player);
        //?} else
        /*mc.gameMode.handleInventoryMouseClick(container, slot, 0, ClickType.PICKUP, mc.player);*/
    }

    public static Stream<ItemStack> contents(ItemContainerContents c) {
        //? if >=26.3 {
        return c.itemCopies();
        //?} else if >=26.1 {
        /*return c.allItemsCopyStream();
        *///?} else
        /*return c.stream();*/
    }

    public static List<AbstractWidget> widgets(Screen screen) {
        //? if >=26.1 {
        return Screens.getWidgets(screen);
        //?} else
        /*return Screens.getButtons(screen);*/
    }

    public static void afterDraw(Screen screen, ScreenDraw draw) {
        //? if >=26.4 {
        ScreenEvents.afterExtract(screen).register((s, g) -> draw.draw(new Draw(g), g.mouseX(), g.mouseY()));
        //?} else if >=26.1 {
        /*ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> draw.draw(new Draw(g), mx, my));
        *///?} else
        /*ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> draw.draw(new Draw(g), mx, my));*/
    }
}
