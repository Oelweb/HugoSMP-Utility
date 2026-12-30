package de.hugoutility.shell;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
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

/** Everything the game calls in the replaceable part of the mod. */
public interface Hooks {
    void start();

    /** Ends background work; called after a newer version has taken over. */
    void stop();

    void save();

    /** This version has just replaced an older one in the running game. */
    void installed();

    void tick();

    void screen(Screen screen);

    void joined();

    boolean allowMessage(Component message, boolean overlay);

    Component message(Component message, boolean overlay);

    boolean allowCommand(String command);

    void command(String command);

    void tooltip(ItemStack stack, List<Component> lines);

    //? if >=26.1 {
    void hud(GuiGraphicsExtractor g);
    //?} else
    /*void hud(GuiGraphics g);*/

    boolean hideScoreboard();

    Component tabName(Component shown, String name);

    Component nameTag(Component shown, String name);

    boolean key(KeyEvent e);

    /** @return true if the pressed mouse button was used */
    boolean mouse(int button);

    /** Second way for the left click, in case another mod keeps the first one from us. @param clicks 0 while held @return true if it was used */
    boolean attack(int clicks);

    /** @return true if the mouse wheel was used */
    boolean scroll(double by);

    /** Draws into the world, relative to the camera. */
    void world(PoseStack pose, SubmitNodeCollector out, Vec3 camera);

    float zoom();

    boolean fullbright();

    boolean hideCoordinates();

    void pose(Entity player, AvatarRenderState state);
}
