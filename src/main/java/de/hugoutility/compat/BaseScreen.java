package de.hugoutility.compat;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.feature.Toasts;
import de.hugoutility.gui.Anim;
import de.hugoutility.gui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Screen, dessen klickbare Flächen beim Zeichnen angemeldet werden. */
public abstract class BaseScreen extends Screen {
    private record Hit(int x, int y, int w, int h, Runnable click, DoubleConsumer drag) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    protected final Anim anim = new Anim();
    private final long opened = System.currentTimeMillis();
    private final List<Hit> hits = new ArrayList<>();
    private Hit dragging;
    private int[] clip;

    protected BaseScreen(String title) {
        super(Component.literal(title));
    }

    protected abstract void draw(Draw d, int mx, int my);

    /** Klickfläche; außerhalb eines Scroll-Bereichs liegende Teile zählen nicht. */
    protected boolean hit(int x, int y, int w, int h, int mx, int my, Runnable click) {
        return add(x, y, w, h, mx, my, click, null);
    }

    /** Ziehfläche, liefert die Mausposition als Anteil 0..1 der Breite. */
    protected boolean slider(int x, int y, int w, int h, int mx, int my, DoubleConsumer drag) {
        return add(x, y, w, h, mx, my, null, drag);
    }

    /** Klickbarer Button mit weichem Hover. */
    protected void button(Draw d, int x, int y, int w, int h, String text, boolean active, int mx, int my, Runnable click) {
        boolean hover = hit(x, y, w, h, mx, my, click);
        String key = text + "@" + x;
        Theme.button(d, x, y, w, h, text, anim.to(key, hover), active ? 1 : 0);
    }

    private boolean add(int x, int y, int w, int h, int mx, int my, Runnable click, DoubleConsumer drag) {
        int top = clip == null ? y : Math.max(y, clip[1]);
        int bottom = clip == null ? y + h : Math.min(y + h, clip[1] + clip[3]);
        if (bottom <= top) return false;
        Hit hit = new Hit(x, top, w, bottom - top, click, drag);
        hits.add(hit);
        return hit.contains(mx, my);
    }

    protected void beginClip(Draw d, int x, int y, int w, int h) {
        clip = new int[] {x, y, w, h};
        d.clip(x, y, w, h);
    }

    protected void endClip(Draw d) {
        clip = null;
        d.unclip();
    }

    /** Zeichnet Inhalt und Textfelder; beim Öffnen wächst das Fenster kurz auf volle Größe. */
    private void frame(Draw d, int mx, int my, Runnable widgets) {
        hits.clear();
        anim.frame();
        Theme.update();
        float scale = popIn() ? 0.88f + 0.12f * Anim.since(opened, 0, 170) : 1;
        if (scale < 1) d.push(width / 2f * (1 - scale), height / 2f * (1 - scale), scale);
        draw(d, mx, my);
        widgets.run();
        if (scale < 1) d.pop();
        Toasts.draw(d);
    }

    protected boolean popIn() {
        return true;
    }

    //? if >=26.4 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        frame(new Draw(g), g.mouseX(), g.mouseY(), () -> super.extractRenderState(g));
    }
    //?} else if >=26.1 {
    /*@Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        frame(new Draw(g), mx, my, () -> super.extractRenderState(g, mx, my, delta));
    }
    *///?} else {
    /*@Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        frame(new Draw(g), mx, my, () -> super.render(g, mx, my, delta));
    }
    *///?}

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (super.mouseClicked(e, doubleClick)) return true;
        setFocused(null);
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (Hit h : List.copyOf(hits).reversed()) {
            if (!h.contains(e.x(), e.y())) continue;
            if (h.drag != null) {
                dragging = h;
                h.drag.accept(fraction(h, e.x()));
            } else {
                h.click.run();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(e, dx, dy);
        dragging.drag.accept(fraction(dragging, e.x()));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragging = null;
        return super.mouseReleased(e);
    }

    private static double fraction(Hit h, double x) {
        return Math.clamp((x - h.x) / h.w, 0, 1);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
