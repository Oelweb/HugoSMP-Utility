package de.hugoutility.gui;

import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Modules;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Look inspired by HugoSMP: red cracked stone blocks, thick black outlines, purple as accent. The main color can be changed. */
public final class Theme {
    public static final int BLACK = 0xFF000000;
    public static final int PANEL = 0xF2130E16;
    public static final int SIDEBAR = 0xFF0C090E;
    public static final int CARD = 0xFF1F1824;
    /** List rows of the new design. */
    public static final int ROW = 0xFF19131D;
    public static final int HOVER = 0xFF30243A;
    public static final int LINE = 0xFF3A2C40;
    public static final int RED = 0xFFE3121B;
    public static final int RED_LIGHT = 0xFFFF6A55;
    public static final int PURPLE = 0xFFB04AF0;
    public static final int GREEN = 0xFF5BE36B;
    public static final int YELLOW = 0xFFFFC83D;
    public static final int TEXT = 0xFFF4EEF6;
    public static final int MUTED = 0xFFA396AB;
    /** Color chosen by the user; RED stays for warnings and losses. */
    public static int accent = RED, accentDark = 0xFF8E0812, accentLight = RED_LIGHT;
    private static final Identifier TITLE = HugoUtility.id("title.png");

    private Theme() {}

    /** Once per frame: applies the chosen color. */
    public static void update() {
        int base = switch (Modules.COLOR.value) {
            case "Purple" -> 0xFF9A35E0;
            case "Blue" -> 0xFF2478F0;
            case "Green" -> 0xFF1FA645;
            case "Custom" -> 0xFF000000 | Mth.hsvToRgb((float) (Modules.HUE.value / 360), 0.85f, 0.88f);
            default -> RED;
        };
        if (base == accent) return;
        accent = base;
        accentDark = mix(base, BLACK, 0.4f);
        accentLight = mix(base, 0xFFFFFFFF, 0.35f);
    }

    public static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int x = a >>> shift & 255, y = b >>> shift & 255;
            out |= Math.round(x + (y - x) * t) << shift;
        }
        return out;
    }

    public static int alpha(int color, float a) {
        return color & 0xFFFFFF | Math.round(Math.clamp(a, 0f, 1f) * 255) << 24;
    }

    /** The new design, or the classic one with thick frames? */
    public static boolean modern() {
        return Modules.DESIGN.value.equals("New");
    }

    public static void window(Draw d, int x, int y, int w, int h) {
        if (modern()) {
            d.fill(x - 1, y - 1, w + 2, h + 2, BLACK);
            d.fill(x, y, w, h, 0xF7110C15);
            return;
        }
        d.fill(x - 3, y - 3, w + 6, h + 6, BLACK);
        d.fill(x, y, w, h, PANEL);
        stone(d, x, y, w, 4, accent);
    }

    /** Background of a list row or a box. @param glow 0..1 */
    public static void row(Draw d, int x, int y, int w, int h, float glow) {
        if (modern()) {
            d.fill(x, y, w, h, mix(ROW, HOVER, glow));
            return;
        }
        d.fill(x, y, w, h, BLACK);
        d.fill(x + 1, y + 1, w - 2, h - 2, mix(CARD, HOVER, glow));
    }

    /** Stone block: bright top edge, dark bottom edge, fixed spots and a crack. */
    public static void stone(Draw d, int x, int y, int w, int h, int color) {
        d.fill(x, y, w, h, color);
        int dark = mix(color, BLACK, 0.45f);
        if (h >= 10) {
            d.fill(x, y, w, h * 2 / 5, mix(color, BLACK, 0.22f));
            for (int i = 0; i * 29 + 12 < w - 6; i++) d.fill(x + i * 29 + 8 + i * i % 7, y + 3 + i * 5 % Math.max(1, h - 8), 3, 3, dark);
            if (w > 40) {
                int cx = x + w * 3 / 4;
                d.fill(cx, y, 1, h / 2, BLACK);
                d.fill(cx, y + h / 2, 5, 1, BLACK);
                d.fill(cx + 4, y + h / 2, 1, h / 4, BLACK);
            }
        }
        d.fill(x, y, w, 1, mix(color, 0xFFFFFFFF, 0.35f));
        int edge = h >= 10 ? 2 : 1;
        d.fill(x, y + h - edge, w, edge, dark);
    }

    /** @param hover 0..1 @param active 0..1 */
    public static void button(Draw d, int x, int y, int w, int h, String text, float hover, float active) {
        d.fill(x, y, w, h, BLACK);
        if (active > 0.5f) {
            stone(d, x + 1, y + 1, w - 2, h - 2, mix(accentDark, accent, 0.3f + hover * 0.5f));
        } else {
            d.fill(x + 1, y + 1, w - 2, h - 2, mix(CARD, HOVER, hover));
            int line = Math.round((w - 2) * hover);
            d.fill(x + 1, y + h - 2, w - 2, 1, LINE);
            d.fill(x + (w - line) / 2, y + h - 2, line, 1, accent);
        }
        int tw = Math.min(Draw.font().width(text), w - 6);
        d.clipped(text, x + (w - tw) / 2, y + (h - 8) / 2, w - 6, TEXT);
    }

    /** @param on 0..1; in between the toggle glows briefly */
    public static void toggle(Draw d, int x, int y, float on) {
        float glow = 4 * on * (1 - on);
        if (glow > 0.05f) d.fill(x - 2, y - 2, 26, 15, alpha(accentLight, glow * 0.45f));
        d.fill(x, y, 22, 11, BLACK);
        d.fill(x + 1, y + 1, 20, 9, mix(0xFF2B2231, accentDark, on));
        int kx = x + 1 + Math.round(11 * on);
        d.fill(kx, y + 1, 9, 9, mix(MUTED, mix(accent, 0xFFFFFFFF, glow * 0.6f), on));
        d.fill(kx, y + 1, 9, 1, mix(0xFFC9BFCE, accentLight, on));
    }

    /** Small padlock, 7 x 9. */
    public static void lock(Draw d, int x, int y, int color) {
        d.fill(x + 1, y, 5, 1, color);
        d.fill(x + 1, y + 1, 1, 3, color);
        d.fill(x + 5, y + 1, 1, 3, color);
        d.fill(x, y + 4, 7, 5, color);
        d.fill(x + 3, y + 5, 1, 2, BLACK);
    }

    public static void chip(Draw d, String text, int x, int y) {
        d.fill(x, y, Draw.font().width(text) + 6, 11, BLACK);
        d.text(text, x + 3, y + 2, MUTED);
    }

    public static void logo(Draw d, int x, int y, int size) {
        d.image(HugoUtility.LOGO, x, y, size, size);
    }

    public static void title(Draw d, int cx, int y, int w) {
        rings(d, cx, y + w * 172 / 314 / 2, w * 0.56f, w * 0.27f);
        d.image(TITLE, cx - w / 2, y, w, w * 172 / 314);
    }

    /** Purple energy rings like in the HugoSMP logo, made of small dots with a fading tail. */
    public static void rings(Draw d, int cx, int cy, float rx, float ry) {
        double time = Modules.ANIMATIONS.value ? System.currentTimeMillis() % 1_000_000 / 1000d : 0;
        for (int ring = 0; ring < 3; ring++) {
            double tilt = ring * 1.05 - 0.5, start = time * (1.1 + ring * 0.35) * (ring == 1 ? -1 : 1);
            int dir = ring == 1 ? 1 : -1;
            for (int i = 0; i < 34; i++) {
                double a = start + dir * i * 0.07 + ring * 2;
                double px = Math.cos(a) * rx, py = Math.sin(a) * ry * 0.7;
                double sx = px * Math.cos(tilt * 0.35) - py * Math.sin(tilt * 0.35), sy = px * Math.sin(tilt * 0.35) + py * Math.cos(tilt * 0.35);
                float fade = 1 - i / 34f;
                int size = i < 6 ? 2 : 1;
                d.fill(cx + (int) Math.round(sx), cy + (int) Math.round(sy), size, size, alpha(i < 3 ? 0xFFF3C6FF : PURPLE, fade * 0.85f));
            }
        }
    }
}
