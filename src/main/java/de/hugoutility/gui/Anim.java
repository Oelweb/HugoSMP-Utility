package de.hugoutility.gui;

import de.hugoutility.core.Modules;
import java.util.HashMap;
import java.util.Map;

/** Smooth transitions, independent of the frame rate. Without animations everything jumps straight to its target. */
public final class Anim {
    private final Map<Object, Double> values = new HashMap<>();
    private long last = System.nanoTime();
    private double seconds;

    /** Call once per frame. */
    public void frame() {
        long now = System.nanoTime();
        seconds = Math.min(0.1, (now - last) / 1e9);
        last = now;
    }

    public float to(Object key, boolean on) {
        return (float) to(key, on ? 1 : 0, 0.005);
    }

    /** Approaches the target; on the first call the value starts right there. */
    public double to(Object key, double target, double snap) {
        double v = values.getOrDefault(key, target);
        v += (target - v) * Math.min(1, seconds * 16);
        if (!Modules.ANIMATIONS.value || Math.abs(target - v) <= snap) v = target;
        values.put(key, v);
        return v;
    }

    /** Progress 0..1 since a point in time, easing out at the end. */
    public static float since(long startMs, int delayMs, int durationMs) {
        if (!Modules.ANIMATIONS.value) return 1;
        float t = Math.clamp((System.currentTimeMillis() - startMs - delayMs) / (float) durationMs, 0f, 1f);
        float inv = 1 - t;
        return 1 - inv * inv * inv;
    }
}
