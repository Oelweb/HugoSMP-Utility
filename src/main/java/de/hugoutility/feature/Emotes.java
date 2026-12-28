package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.Compat;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;

/** Poses for the own player, chosen in the command wheel. */
public final class Emotes {
    /** From the feet to the underside of the stretched out legs. */
    private static final double SIT_DOWN = 0.58;
    /** Who is sitting, null if nobody. A new object after every respawn and change of world. */
    private static LocalPlayer sitting;
    private static CameraType before;

    private Emotes() {}

    public static void sit() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        if (sitting != null) {
            stop();
            return;
        }
        // With a command of the server everybody sees it.
        if (Compat.hasCommand("sit")) {
            Copy.send("sit");
            return;
        }
        if (!p.onGround() || p.isPassenger()) {
            Toasts.info(t("Stand on the ground first"));
            return;
        }
        sitting = p;
        before = mc.options.getCameraType();
        if (before.isFirstPerson()) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        Toasts.info(t("Sneak, jump or walk to stand up"));
    }

    static void tick() {
        if (sitting == null) return;
        Minecraft mc = Minecraft.getInstance();
        Options o = mc.options;
        boolean moves = o.keyShift.isDown() || o.keyJump.isDown() || o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
        if (moves || mc.player != sitting || !sitting.isAlive() || !sitting.onGround() || sitting.isPassenger()) stop();
    }

    static void stop() {
        if (sitting == null) return;
        sitting = null;
        // Stays as it is if the player has changed the view meanwhile.
        Options o = Minecraft.getInstance().options;
        if (before.isFirstPerson() && o.getCameraType() == CameraType.THIRD_PERSON_BACK) o.setCameraType(before);
    }

    static void pose(Entity player, AvatarRenderState state) {
        if (sitting == null || player != sitting) return;
        state.isPassenger = true; // The game's own pose for boats and horses, so that armor and elytra fit too.
        state.y -= SIT_DOWN * state.scale;
    }
}
