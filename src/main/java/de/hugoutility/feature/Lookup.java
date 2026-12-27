package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class Lookup {
    private static final double RANGE = 64;

    private Lookup() {}

    public static void run() {
        String command = Modules.LOOKUP_COMMAND.value.strip().replaceFirst("^/", "");
        Player target = lookedAt();
        if (target != null) Copy.send(command + " " + target.getGameProfile().name());
        else Compat.openNextTick(new ChatScreen("/" + command + " ", false));
    }

    /** Only visible players near the crosshair, never through walls. */
    private static Player lookedAt() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
        Player best = null;
        double bestDot = 0.99;
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.isInvisible()) continue;
            Vec3 to = p.getBoundingBox().getCenter().subtract(eye);
            if (to.length() > RANGE) continue;
            double dot = to.normalize().dot(look);
            if (dot > bestDot && mc.player.hasLineOfSight(p)) {
                best = p;
                bestDot = dot;
            }
        }
        return best;
    }
}
