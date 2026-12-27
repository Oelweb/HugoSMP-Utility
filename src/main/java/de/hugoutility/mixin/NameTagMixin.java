package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.hugoutility.shell.Shell;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
abstract class NameTagMixin {
    @ModifyReturnValue(method = "getNameTag", at = @At("RETURN"))
    private Component hugoutility$tag(Component shown, Entity entity) {
        return shown != null && entity instanceof Player p ? Shell.hooks.nameTag(shown, p.getGameProfile().name()) : shown;
    }
}
