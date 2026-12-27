package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.hugoutility.shell.Shell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//? if >=26.1 {
@Mixin(net.minecraft.client.Camera.class)
abstract class ZoomMixin {
    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float hugoutility$zoom(float fov) {
        return fov / Shell.hooks.zoom();
    }
}
//?} else {
/*@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class ZoomMixin {
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private float hugoutility$zoom(float fov, net.minecraft.client.Camera camera, float delta, boolean useFovSetting) {
        // false = hand, which should not zoom along
        return useFovSetting ? fov / Shell.hooks.zoom() : fov;
    }
}
*///?}
