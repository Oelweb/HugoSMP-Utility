package de.hugoutility.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.shell.Shell;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void hugoutility$keyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        //? if >=26.4
        if (event.repeat()) return;
        if (action == InputConstants.PRESS && Shell.hooks.key(event)) ci.cancel();
    }
}
