package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.hugoutility.shell.Shell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only replaces the gamma value while the light map is computed; options.txt stays untouched. */
//? if >=26.1 {
@Mixin(net.minecraft.client.renderer.LightmapRenderStateExtractor.class)
abstract class FullbrightMixin {
    @ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 0))
//?} else {
/*@Mixin(net.minecraft.client.renderer.LightTexture.class)
abstract class FullbrightMixin {
    @ModifyExpressionValue(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 1))
*///?}
    private float hugoutility$gamma(float gamma) {
        return Shell.hooks.fullbright() ? 15f : gamma;
    }
}
