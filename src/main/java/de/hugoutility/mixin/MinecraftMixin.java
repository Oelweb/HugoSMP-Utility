package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.hugoutility.shell.Shell;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    /** Hides the coordinates in F3 in streamer mode. */
    @ModifyReturnValue(method = "showOnlyReducedInfo", at = @At("RETURN"))
    private boolean hugoutility$hideCoordinates(boolean reduced) {
        return reduced || Shell.hooks.hideCoordinates();
    }
}
