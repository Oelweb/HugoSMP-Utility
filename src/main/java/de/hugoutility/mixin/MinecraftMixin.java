package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.hugoutility.core.Modules;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    /** Blendet im Streamer-Modus die Koordinaten in F3 aus. */
    @ModifyReturnValue(method = "showOnlyReducedInfo", at = @At("RETURN"))
    private boolean hugoutility$hideCoordinates(boolean reduced) {
        return reduced || Modules.STREAMER.on;
    }
}
