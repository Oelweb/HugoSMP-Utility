package de.hugoutility.compat;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Alle API-Unterschiede zwischen 1.21.11 und 26.4.1, die nicht direkt mit Zeichnen zu tun haben. */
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

    /** Für Tasten, die ein Fenster mit Textfeld öffnen: Sonst landet der gedrückte Buchstabe gleich im Feld. */
    public static void openNextTick(Screen screen) {
        next = screen;
    }

    public static void tick() {
        if (next == null) return;
        Screen screen = next;
        next = null;
        open(screen);
    }

    public static boolean isDown(int key) {
        //? if >=26.3 {
        return InputConstants.isKeyDown(key);
        //?} else
        /*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);*/
    }

    /** Zeile im eigenen Chat, die sonst niemand sieht. */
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

    public static void hud(Identifier id, Consumer<Draw> renderer) {
        //? if >=26.4 {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, g -> renderer.accept(new Draw(g)));
        //?} else
        /*HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, (g, delta) -> renderer.accept(new Draw(g)));*/
    }

    public static void hideScoreboardWhen(BooleanSupplier hidden) {
        HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD, old ->
            //? if >=26.4 {
            g -> { if (!hidden.getAsBoolean()) old.extractRenderState(g); }
            //?} else if >=26.1 {
            /*(g, delta) -> { if (!hidden.getAsBoolean()) old.extractRenderState(g, delta); }
            *///?} else
            /*(g, delta) -> { if (!hidden.getAsBoolean()) old.render(g, delta); }*/
        );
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
