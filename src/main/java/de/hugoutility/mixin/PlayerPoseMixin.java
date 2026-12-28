package de.hugoutility.mixin;

import de.hugoutility.shell.Shell;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes only change how a player is drawn; the server does not notice. */
@Mixin(AvatarRenderer.class)
abstract class PlayerPoseMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void hugoutility$pose(Avatar player, AvatarRenderState state, float delta, CallbackInfo ci) {
        Shell.hooks.pose(player, state);
    }
}
