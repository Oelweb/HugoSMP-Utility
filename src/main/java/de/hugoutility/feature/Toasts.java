package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.gui.Anim;
import de.hugoutility.gui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.sounds.SoundEvents;

/** Kurze Meldungen, die oben in der Mitte rein- und wieder rausgleiten. */
public final class Toasts {
    private static final int SHOW = 3500, SLIDE = 200;

    private record Toast(String text, int color, long start) {}

    private static final List<Toast> LIST = new ArrayList<>();
    public static final List<String> SOUNDS = List.of("Pling", "Glocke", "Klang", "Retro", "Bass", "Stumm");
    private static long soundAt;

    private Toasts() {}

    public static void info(String text) {
        add(text, Theme.PURPLE);
    }

    public static void warn(String text) {
        add(text, Theme.RED);
        Compat.sound(SoundEvents.NOTE_BLOCK_BELL, 0.6f);
    }

    public static void alarm(String text) {
        alarm(text, "Pling");
    }

    public static void alarm(String text, String sound) {
        add(text, Theme.GREEN);
        // Eine AH-Seite kann viele Treffer auf einmal haben, die sollen nicht alle gleichzeitig klingeln.
        long now = System.currentTimeMillis();
        if (now - soundAt < 300) return;
        soundAt = now;
        play(sound);
    }

    public static void play(String sound) {
        switch (sound) {
            case "Glocke" -> Compat.sound(SoundEvents.NOTE_BLOCK_BELL, 1.2f);
            case "Klang" -> Compat.sound(SoundEvents.NOTE_BLOCK_CHIME, 1f);
            case "Retro" -> Compat.sound(SoundEvents.NOTE_BLOCK_BIT, 1.4f);
            case "Bass" -> Compat.sound(SoundEvents.NOTE_BLOCK_BASS, 0.8f);
            case "Stumm" -> { }
            default -> Compat.sound(SoundEvents.NOTE_BLOCK_PLING, 1.6f);
        }
    }

    private static void add(String text, int color) {
        LIST.removeIf(t -> t.text.equals(text));
        if (LIST.size() >= 4) LIST.removeFirst();
        LIST.add(new Toast(text, color, System.currentTimeMillis()));
    }

    public static void draw(Draw d) {
        long now = System.currentTimeMillis();
        LIST.removeIf(t -> now - t.start > SHOW);
        if (LIST.isEmpty()) return;
        d.layer();
        float y = 22;
        for (Toast t : LIST) {
            float visible = Anim.since(t.start, 0, SLIDE) - Anim.since(t.start, SHOW - SLIDE, SLIDE);
            int w = Math.min(Draw.font().width(t.text) + 18, d.screenWidth() - 8);
            int x = (d.screenWidth() - w) / 2, ty = Math.round(y - 44 * (1 - visible));
            d.fill(x, ty, w, 19, Theme.BLACK);
            d.fill(x + 2, ty + 2, w - 4, 15, 0xFF1A141E);
            d.fill(x + 2, ty + 2, 3, 15, t.color);
            d.clipped(t.text, x + 10, ty + 5, w - 16, Theme.TEXT);
            float left = 1 - (now - t.start) / (float) SHOW;
            d.fill(x + 5, ty + 16, Math.round((w - 7) * left), 1, t.color);
            y += 21 * visible;
        }
    }
}
