package de.hugoutility.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.hugoutility.shell.Shell;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabMixin {
    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
    private Component hugoutility$tag(Component shown, PlayerInfo info) {
        return Shell.hooks.tabName(shown, info.getProfile().name());
    }
}
