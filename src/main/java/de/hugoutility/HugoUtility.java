package de.hugoutility;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Lang;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Chat;
import de.hugoutility.feature.Containers;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Hud;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Updater;
import de.hugoutility.feature.Wallet;
import de.hugoutility.gui.PauseButton;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HugoUtility implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("HugoUtility");
    public static final Identifier LOGO = id("logo.png");
    private static final int SAVE_TICKS = 20 * 60 * 5;
    private int ticks;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("hugoutility", path);
    }

    @Override
    public void onInitializeClient() {
        Config.load();
        Updater.cleanUp();
        Market.init();
        Chat.init();
        Hud.init();
        Compat.hideScoreboardWhen(() -> Modules.STREAMER.on && Modules.STREAMER_BOARD.value);

        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            Market.onScreen(screen);
            Containers.onScreen(screen);
            PauseButton.onScreen(screen);
            Updater.onScreen(screen);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Lang.update();
            if (mc.player == null) return;
            ticks++;
            Compat.tick();
            if (ticks % 10 == 0) {
                Market.tick();
                Wallet.tick();
                Friends.tick();
            }
            if (ticks % 20 == 0) Hud.checkDurability();
            if (ticks % SAVE_TICKS == 0) saveAll();
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> Wallet.reconnect());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(HugoUtility::saveAll));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveAll());
    }

    private static void saveAll() {
        Config.save();
        Config.savePrices();
    }
}
