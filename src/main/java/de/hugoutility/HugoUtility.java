package de.hugoutility;

import de.hugoutility.shell.Shell;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Registers everything once and passes it on to the current version, see {@link Shell}. */
public final class HugoUtility implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("HugoUtility");
    public static final Identifier LOGO = id("logo.png");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("hugoutility", path);
    }

    @Override
    public void onInitializeClient() {
        Shell.start();
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> Shell.hooks.screen(screen));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Shell.hooks.tick());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> Shell.hooks.joined());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> Shell.hooks.save()));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Shell.hooks.save();
            Shell.swapOnExit();
        });
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> Shell.hooks.allowMessage(message, overlay));
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, type, time) -> Shell.hooks.allowMessage(message, false));
        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> Shell.hooks.message(message, overlay));
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> Shell.hooks.allowCommand(command));
        ClientSendMessageEvents.COMMAND.register(command -> Shell.hooks.command(command));
        ItemTooltipCallback.EVENT.register((stack, ctx, flag, lines) -> Shell.hooks.tooltip(stack, lines));

        //? if >=26.4 {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("hud"), g -> Shell.hooks.hud(g));
        //?} else
        /*HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("hud"), (g, delta) -> Shell.hooks.hud(g));*/
        HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD, old ->
            //? if >=26.4 {
            g -> { if (!Shell.hooks.hideScoreboard()) old.extractRenderState(g); }
            //?} else if >=26.1 {
            /*(g, delta) -> { if (!Shell.hooks.hideScoreboard()) old.extractRenderState(g, delta); }
            *///?} else
            /*(g, delta) -> { if (!Shell.hooks.hideScoreboard()) old.render(g, delta); }*/
        );
    }
}
