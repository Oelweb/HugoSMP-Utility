package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Lookup {
    private static final double RANGE = 64;

    private Lookup() {}

    public static void run() {
        String command = Modules.LOOKUP_COMMAND.value.strip().replaceFirst("^/", "");
        Player target = lookedAt();
        if (target != null) Copy.send(command + " " + target.getGameProfile().name());
        else Toasts.info(t("No player in sight"));
    }

    /** The player under the crosshair, otherwise the visible one closest to it; never through walls. */
    private static Player lookedAt() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
        Player best = null;
        double bestScore = 0.99;
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.isInvisible()) continue;
            AABB box = p.getBoundingBox();
            Vec3 to = box.getCenter().subtract(eye);
            if (to.length() > RANGE) continue;
            // Up close the center of the body is far from the crosshair when you look at the face, so a direct hit always wins.
            boolean direct = box.contains(eye) || box.clip(eye, eye.add(look.scale(RANGE))).isPresent();
            double score = direct ? 3 - to.length() / RANGE : to.normalize().dot(look);
            if (score > bestScore && mc.player.hasLineOfSight(p)) {
                best = p;
                bestScore = score;
            }
        }
        return best;
    }
}
