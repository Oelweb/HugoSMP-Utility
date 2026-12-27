package de.hugoutility.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Accessor("leftPos")
    int hugoutility$left();

    @Accessor("topPos")
    int hugoutility$top();

    @Accessor("imageHeight")
    int hugoutility$height();
}
