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
        if (ticks % SAVE_TICKS == 0) save();
        if (Modules.locked()) return;
        Builds.tick();
        if (ticks % 10 == 0) {
            Market.tick();
            Wallet.tick();
            Friends.tick();
            Sharing.tick();
        }
        if (ticks % 20 == 0) Hud.checkDurability();
    }

    @Override
    public void screen(Screen screen) {
        PauseButton.onScreen(screen);
        Updater.onScreen(screen);
        if (Modules.locked()) return;
        Market.onScreen(screen);
        Containers.onScreen(screen);
    }

    @Override
    public void joined() {
        Wallet.reconnect();
    }

    @Override
    public boolean allowMessage(Component message, boolean overlay) {
        return Modules.locked() || Chat.receive(message, overlay);
    }

    @Override
    public Component message(Component message, boolean overlay) {
        return Modules.locked() ? message : Players.chat(message, overlay);
    }

    @Override
    public boolean allowCommand(String command) {
        return Modules.locked() || Chat.allowCommand(command);
    }

    @Override
    public void command(String command) {
        if (!Modules.locked()) Market.onCommand(command);
    }

    @Override
    public void tooltip(ItemStack stack, List<Component> lines) {
        if (!Modules.locked()) Market.tooltip(stack, lines);
    }

    @Override
    //? if >=26.1 {
    public void hud(GuiGraphicsExtractor g) {
    //?} else
    /*public void hud(GuiGraphics g) {*/
        if (!Modules.locked()) Hud.draw(new Draw(g));
    }

    @Override
    public boolean hideScoreboard() {
        return Modules.STREAMER.on && Modules.STREAMER_BOARD.value && !Modules.locked();
    }

    @Override
    public Component tabName(Component shown, String name) {
        return Modules.locked() ? shown : Players.tab(shown, name);
    }

    @Override
    public Component nameTag(Component shown, String name) {
        return Modules.locked() ? shown : Players.nameTag(shown, name);
    }

    @Override
    public boolean key(KeyEvent e) {
        return Keys.press(e);
    }

    @Override
    public boolean mouse(int button) {
        return !Modules.locked() && Builds.mouse(button);
    }

    @Override
    public boolean attack(int clicks) {
        return !Modules.locked() && Builds.attack(clicks);
    }

    @Override
    public boolean scroll(double by) {
        return !Modules.locked() && Builds.scroll(by);
    }

    @Override
    public void world(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        if (!Modules.locked()) Ghosts.draw(pose, out, camera);
    }

    @Override
    public float zoom() {
        return Modules.locked() ? 1 : Zoom.factor();
    }

    @Override
    public boolean fullbright() {
        return Modules.FULLBRIGHT.on && !Modules.locked();
    }

    @Override
    public boolean hideCoordinates() {
        return Modules.STREAMER.on && !Modules.locked();
    }

    @Override
    public void pose(Entity player, AvatarRenderState state) {
        if (!Modules.locked()) Emotes.pose(player, state);
    }
}
