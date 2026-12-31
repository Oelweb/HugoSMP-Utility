package de.hugoutility.feature;

import com.mojang.blaze3d.vertex.PoseStack;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Lang;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.MenuScreen;
import de.hugoutility.gui.PauseButton;
import de.hugoutility.shell.Hooks;
import de.hugoutility.shell.Shell;
import java.util.List;
import net.minecraft.client.Minecraft;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Entry into the replaceable part; {@link Shell} creates it by name. Register no global events here, they could not be removed again. */
public final class Core implements Hooks {
    private static final int SAVE_TICKS = 20 * 60 * 5;
    private int ticks;

    @Override
    public void start() {
        // Runs while Minecraft is still being created: no language, player, screen or font here.
        Config.load();
    }

    @Override
    public void stop() {
        Friends.stop();
        Emotes.stop();
        Builds.stop();
    }

    @Override
    public void save() {
        Config.save();
        Config.savePrices();
        Builds.remember();
        Config.saveBuilds();
    }

    @Override
    public void installed() {
        Minecraft mc = Minecraft.getInstance();
        Compat.open(mc.player == null ? null : new MenuScreen());
        Toasts.alarm(Lang.t("HugoUtility %s is running now", Shell.version()), "Chime");
    }

    @Override
    public void tick() {
        Lang.update();
        Keys.tick();
        Friends.askOnce();
        if (Minecraft.getInstance().player == null) return;
        ticks++;
        Compat.tick();
        Emotes.tick();
        Builds.tick();
        if (ticks % 10 == 0) {
            Market.tick();
            Wallet.tick();
            Friends.tick();
            Sharing.tick();
        }
        if (ticks % 20 == 0) Hud.checkDurability();
        if (ticks % SAVE_TICKS == 0) save();
    }

    @Override
    public void screen(Screen screen) {
        Market.onScreen(screen);
        Containers.onScreen(screen);
        PauseButton.onScreen(screen);
        Updater.onScreen(screen);
    }

    @Override
    public void joined() {
        Wallet.reconnect();
    }

    @Override
    public boolean allowMessage(Component message, boolean overlay) {
        return Chat.receive(message, overlay);
    }

    @Override
    public Component message(Component message, boolean overlay) {
        return Players.chat(message, overlay);
    }

    @Override
    public boolean allowCommand(String command) {
        return Chat.allowCommand(command);
    }

    @Override
    public void command(String command) {
        Market.onCommand(command);
    }

    @Override
    public void tooltip(ItemStack stack, List<Component> lines) {
        Market.tooltip(stack, lines);
    }

    @Override
    //? if >=26.1 {
    public void hud(GuiGraphicsExtractor g) {
    //?} else
    /*public void hud(GuiGraphics g) {*/
        Hud.draw(new Draw(g));
    }

    @Override
    public boolean hideScoreboard() {
        return Modules.STREAMER.on && Modules.STREAMER_BOARD.value;
    }

    @Override
    public Component tabName(Component shown, String name) {
        return Players.tab(shown, name);
    }

    @Override
    public Component nameTag(Component shown, String name) {
        return Players.nameTag(shown, name);
    }

    @Override
    public boolean key(KeyEvent e) {
        return Keys.press(e);
    }

    @Override
    public boolean mouse(int button) {
        return Builds.mouse(button);
    }

    @Override
    public boolean attack(int clicks) {
        return Builds.attack(clicks);
    }

    @Override
    public boolean scroll(double by) {
        return Builds.scroll(by);
    }

    @Override
    public void world(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        Ghosts.draw(pose, out, camera);
    }

    @Override
    public float zoom() {
        return Zoom.factor();
    }

    @Override
    public boolean fullbright() {
        return Modules.FULLBRIGHT.on;
    }

    @Override
    public boolean hideCoordinates() {
        return Modules.STREAMER.on;
    }

    @Override
    public void pose(Entity player, AvatarRenderState state) {
        Emotes.pose(player, state);
    }
}
