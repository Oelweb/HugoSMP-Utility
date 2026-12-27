package de.hugoutility.mixin;

import de.hugoutility.feature.Market;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Im Chat angeklickte Befehle lösen das Fabric-Event für gesendete Befehle nicht aus. */
@Mixin(ClientPacketListener.class)
abstract class ClickedCommandMixin {
    @Inject(method = "sendUnattendedCommand", at = @At("HEAD"))
    private void hugoutility$clicked(String command, Screen screen, CallbackInfo ci) {
        Market.onCommand(command);
    }
}
