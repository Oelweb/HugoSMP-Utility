package de.hugoutility.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** Small picture of a blueprint seen from above at an angle, as rectangles that can be drawn directly. */
public final class Iso {
    public record Bar(int x, int y, int w, int h, int color) {}

    private Iso() {}

    /**
     * @param color ARGB of a cell, 0 if nothing is there; cells count x first, then z, then y
     * @param turn quarter turns of the view
     */
    public static List<Bar> draw(int w, int h, int l, IntUnaryOperator color, int turn, int width, int height) {
        int[] pixels = new int[width * height];
        int a = turn % 2 == 0 ? w : l, b = turn % 2 == 0 ? l : w;
        double s = Math.min(Math.min(width / (double) (a + b), height / ((a + b) / 2.0 + h * 1.1)), 12);
        double left = (width - (a + b) * s) / 2 + b * s, top = (height - ((a + b) * s / 2 + h * s * 1.1)) / 2 + h * s * 1.1;
        int half = Math.max(1, (int) Math.ceil(s)), side = Math.max(1, (int) Math.ceil(s * 1.1));
        for (int y = 0; y < h; y++) for (int u = 0; u < a; u++) for (int v = 0; v < b; v++) {
            int c = color.applyAsInt(cell(w, h, l, turn, u, y, v));
            if (c == 0) continue;
            boolean up = !solid(w, h, l, color, turn, u, y + 1, v), right = !solid(w, h, l, color, turn, u + 1, y, v), front = !solid(w, h, l, color, turn, u, y, v + 1);
            if (!up && !right && !front) continue;
            int cx = (int) Math.round(left + (u - v) * s), cy = (int) Math.round(top + (u + v) * s / 2 - (y + 1) * s * 1.1);
            for (int dx = -half; dx < half; dx++) {
                double edge = Math.abs(dx + 0.5) / 2;
                int from = (int) Math.floor(edge), to = Math.max(from, (int) Math.ceil(half - edge) - 1);
                if (up) for (int dy = from; dy <= to; dy++) set(pixels, width, cx + dx, cy + dy, c);
                if (dx < 0 ? front : right) for (int dy = 1; dy <= side; dy++) set(pixels, width, cx + dx, cy + to + dy, shade(c, dx < 0 ? 0.78 : 0.58));
            }
        }
        return bars(pixels, width, height);
    }

    /** Plan of one layer from above. */
    public static List<Bar> plan(int w, int l, IntUnaryOperator color, int width, int height) {
        int[] pixels = new int[width * height];
        double s = Math.min(Math.min(width / (double) w, height / (double) l), 12);
        int gap = s >= 5 ? 1 : 0, left = (int) (width - w * s) / 2, top = (int) (height - l * s) / 2;
        for (int z = 0; z < l; z++) for (int x = 0; x < w; x++) {
            int c = color.applyAsInt(z * w + x);
            if (c == 0) continue;
            for (int y = (int) (z * s), y1 = Math.max(y + 1, (int) ((z + 1) * s) - gap); y < y1; y++) {
                for (int i = (int) (x * s), x1 = Math.max(i + 1, (int) ((x + 1) * s) - gap); i < x1; i++) set(pixels, width, left + i, top + y, c);
            }
        }
        return bars(pixels, width, height);
    }

    private static boolean solid(int w, int h, int l, IntUnaryOperator color, int turn, int u, int y, int v) {
        int cell = cell(w, h, l, turn, u, y, v);
        return cell >= 0 && color.applyAsInt(cell) != 0;
    }

    /** @return -1 outside */
    private static int cell(int w, int h, int l, int turn, int u, int y, int v) {
        int x = switch (turn & 3) {
            case 0 -> u;
            case 1 -> v;
            case 2 -> w - 1 - u;
            default -> w - 1 - v;
        }, z = switch (turn & 3) {
            case 0 -> v;
            case 1 -> l - 1 - u;
            case 2 -> l - 1 - v;
            default -> u;
        };
        return x < 0 || z < 0 || y < 0 || x >= w || z >= l || y >= h ? -1 : (y * l + z) * w + x;
    }

    private static void set(int[] pixels, int width, int x, int y, int color) {
        if (x >= 0 && y >= 0 && x < width && y * width + x < pixels.length) pixels[y * width + x] = color;
    }

    private static int shade(int c, double f) {
        return c & 0xFF000000 | (int) ((c >> 16 & 255) * f) << 16 | (int) ((c >> 8 & 255) * f) << 8 | (int) ((c & 255) * f);
    }

    /** Equal pixels become one rectangle, because every rectangle costs time in every frame. */
    private static List<Bar> bars(int[] pixels, int width, int height) {
        List<Bar> out = new ArrayList<>();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int c = pixels[y * width + x];
            if (c == 0) continue;
            int w = 1, h = 1;
            while (x + w < width && pixels[y * width + x + w] == c) w++;
            while (y + h < height && row(pixels, width, x, y + h, w, c)) h++;
            for (int i = 0; i < h; i++) java.util.Arrays.fill(pixels, (y + i) * width + x, (y + i) * width + x + w, 0);
            out.add(new Bar(x, y, w, h, c));
        }
        return out;
    }

    private static boolean row(int[] pixels, int width, int x, int y, int w, int c) {
        for (int i = 0; i < w; i++) if (pixels[y * width + x + i] != c) return false;
        return true;
    }
}
