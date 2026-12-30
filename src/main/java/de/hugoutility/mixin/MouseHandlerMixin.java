package de.hugoutility.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.shell.Shell;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void hugoutility$button(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == InputConstants.PRESS && Shell.hooks.mouse(info.button())) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void hugoutility$scroll(long window, double x, double y, CallbackInfo ci) {
        if (y != 0 && Shell.hooks.scroll(y)) ci.cancel();
    }
}
