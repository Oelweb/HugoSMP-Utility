package de.hugoutility.gui;

import de.hugoutility.core.Modules;
import java.util.HashMap;
import java.util.Map;

/** Weiche Übergänge, unabhängig von der Bildrate. Ohne Animationen springt alles sofort ans Ziel. */
public final class Anim {
    private final Map<Object, Double> values = new HashMap<>();
    private long last = System.nanoTime();
    private double seconds;

    /** Einmal pro Bild aufrufen. */
    public void frame() {
        long now = System.nanoTime();
        seconds = Math.min(0.1, (now - last) / 1e9);
        last = now;
    }

    public float to(Object key, boolean on) {
        return (float) to(key, on ? 1 : 0, 0.005);
    }

    /** Nähert sich dem Ziel an; beim ersten Aufruf startet der Wert direkt dort. */
    public double to(Object key, double target, double snap) {
        double v = values.getOrDefault(key, target);
        v += (target - v) * Math.min(1, seconds * 16);
        if (!Modules.ANIMATIONS.value || Math.abs(target - v) <= snap) v = target;
        values.put(key, v);
        return v;
    }

    /** Fortschritt 0..1 seit einem Zeitpunkt, am Ende sanft abgebremst. */
    public static float since(long startMs, int delayMs, int durationMs) {
        if (!Modules.ANIMATIONS.value) return 1;
        float t = Math.clamp((System.currentTimeMillis() - startMs - delayMs) / (float) durationMs, 0f, 1f);
        float inv = 1 - t;
        return 1 - inv * inv * inv;
    }
}
