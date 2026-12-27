package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Modules;
import net.minecraft.client.Minecraft;

public final class Zoom {
    private static float current = 1;
    private static long last;

    private Zoom() {}

    /** Weicher Übergang, unabhängig von der Bildrate. Wird pro Bild beim Berechnen des Sichtfelds aufgerufen. */
    public static float factor() {
        long now = System.nanoTime();
        float seconds = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        boolean active = Modules.ZOOM.on && Modules.ZOOM_KEY.bound() && Minecraft.getInstance().isSameThread()
                && Minecraft.getInstance().player != null && Compat.screen() == null && Compat.isDown(Modules.ZOOM_KEY.key().getValue());
        float target = active ? Modules.ZOOM_FACTOR.value.floatValue() : 1;
        current += (target - current) * Math.min(1, seconds * 14);
        if (Math.abs(target - current) < 0.01f) current = target;
        return current;
    }
}
