package de.hugoutility.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The own player as a small figure in a window. */
public final class Figure {
    private static final int BRIGHT = 0xF000F0;

    private Figure() {}

    /**
     * @param size pixels per block
     * @param turn degrees to the side, 0 looks at the viewer
     * @param down blocks below standing height
     */
    public static void draw(Draw d, int x, int y, int w, int h, float size, float turn, boolean sitting, float down) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.getEntityRenderDispatcher().getRenderer(mc.player).createRenderState(mc.player, 1) instanceof AvatarRenderState state)) return;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.lightCoords = BRIGHT;
        state.nameTag = null;
        state.bodyRot = 180 + turn;
        state.yRot = 0;
        state.xRot = 0;
        state.pose = Pose.STANDING;
        state.isCrouching = false;
        state.isPassenger = sitting;
        state.walkAnimationSpeed = 0;
        state.boundingBoxWidth /= state.scale;
        state.boundingBoxHeight /= state.scale;
        state.scale = 1;
        Vector3f move = new Vector3f(0, 0.95f + down, 0);
        // Seen slightly from above.
        Quaternionf upright = new Quaternionf().rotateZ((float) Math.PI).rotateX(-0.2f);
        //? if >=26.1 {
        d.g.entity(state, size, move, upright, null, x, y, x + w, y + h);
        //?} else
        /*d.g.submitEntityRenderState(state, size, move, upright, null, x, y, x + w, y + h);*/
    }
}
