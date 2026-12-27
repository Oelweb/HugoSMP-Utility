package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.gui.Anim;
import de.hugoutility.gui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** Short messages that slide in and out at the top center. */
public final class Toasts {
    private static final int SHOW = 3500, SLIDE = 200;

    /** @param icon and info only for price alerts: item on the left and a second line; they stay longer */
    private record Toast(String text, String info, ItemStack icon, int color, long start) {
        int show() {
            return info == null ? SHOW : SHOW * 2;
        }
    }

    private static final List<Toast> LIST = new ArrayList<>();
    public static final List<String> SOUNDS = List.of("Pling", "Bell", "Chime", "Retro", "Bass", "Silent");
    private static long soundAt;

    private Toasts() {}

    public static void info(String text) {
        add(text, null, null, Theme.PURPLE);
    }

    public static void warn(String text) {
        add(text, null, null, Theme.RED);
        Compat.sound(SoundEvents.NOTE_BLOCK_BELL, 0.6f);
    }

    public static void alarm(String text) {
        alarm(text, "Pling");
    }

    public static void alarm(String text, String sound) {
        alarm(null, text, null, sound);
    }

    public static void alarm(ItemStack icon, String text, String info, String sound) {
        add(text, info, icon, Theme.GREEN);
        // One AH page can have many matches at once; they should not all ring together.
        long now = System.currentTimeMillis();
        if (now - soundAt < 300) return;
        soundAt = now;
        play(sound);
    }

    public static void play(String sound) {
        switch (sound) {
            case "Bell" -> Compat.sound(SoundEvents.NOTE_BLOCK_BELL, 1.2f);
            case "Chime" -> Compat.sound(SoundEvents.NOTE_BLOCK_CHIME, 1f);
            case "Retro" -> Compat.sound(SoundEvents.NOTE_BLOCK_BIT, 1.4f);
            case "Bass" -> Compat.sound(SoundEvents.NOTE_BLOCK_BASS, 0.8f);
            case "Silent" -> { }
            default -> Compat.sound(SoundEvents.NOTE_BLOCK_PLING, 1.6f);
        }
    }

    private static void add(String text, String info, ItemStack icon, int color) {
        LIST.removeIf(t -> t.text.equals(text));
        if (LIST.size() >= 4) LIST.removeFirst();
        LIST.add(new Toast(text, info, icon, color, System.currentTimeMillis()));
    }

    public static void draw(Draw d) {
        long now = System.currentTimeMillis();
        LIST.removeIf(t -> now - t.start > t.show());
        if (LIST.isEmpty()) return;
        d.layer();
        float y = 22;
        for (Toast t : LIST) {
            float visible = Anim.since(t.start, 0, SLIDE) - Anim.since(t.start, t.show() - SLIDE, SLIDE);
            int left = t.icon == null ? 10 : 32, h = t.info == null ? 19 : 30;
            int w = Math.min(Math.max(Draw.font().width(t.text), t.info == null ? 0 : Draw.font().width(t.info)) + left + 8, d.screenWidth() - 8);
            int x = (d.screenWidth() - w) / 2, ty = Math.round(y - 44 * (1 - visible));
            d.fill(x, ty, w, h, Theme.BLACK);
            d.fill(x + 2, ty + 2, w - 4, h - 4, 0xFF1A141E);
            d.fill(x + 2, ty + 2, 3, h - 4, t.color);
            if (t.icon != null) d.item(t.icon, x + 9, ty + 5, 18);
            d.clipped(t.text, x + left, ty + 5, w - left - 6, Theme.TEXT);
            if (t.info != null) d.clipped(t.info, x + left, ty + 16, w - left - 6, t.color);
            float rest = 1 - (now - t.start) / (float) t.show();
            d.fill(x + 5, ty + h - 3, Math.round((w - 7) * rest), 1, t.color);
            y += (h + 2) * visible;
        }
    }
}
