package de.hugoutility.compat;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.feature.Toasts;
import de.hugoutility.gui.Anim;
import de.hugoutility.gui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Screen whose clickable areas are registered while drawing. */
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

    /** Click area; parts outside a scroll area do not count. */
    protected boolean hit(int x, int y, int w, int h, int mx, int my, Runnable click) {
        return add(x, y, w, h, mx, my, click, null);
    }

    /** Drag area, reports the mouse position as a fraction 0..1 of the width. */
    protected boolean slider(int x, int y, int w, int h, int mx, int my, DoubleConsumer drag) {
        return add(x, y, w, h, mx, my, null, drag);
    }

    /** Clickable button with a soft hover. */
    protected void button(Draw d, int x, int y, int w, int h, String text, boolean active, int mx, int my, Runnable click) {
        boolean hover = hit(x, y, w, h, mx, my, click);
        String key = text + "@" + x + "," + y;
        Theme.button(d, x, y, w, h, text, anim.to(key, hover), active ? 1 : 0);
    }

    /** Button as wide as its text that ends at right. Returns where the next one to the left ends. */
    protected int buttonLeft(Draw d, int right, int y, String text, boolean active, int mx, int my, Runnable click) {
        int w = font.width(text) + 12;
        button(d, right - w, y, w, 16, text, active, mx, my, click);
        return right - w - 3;
    }

    /** Top of a window in the new design: logo and tabs. @param right where the tabs have to end */
    protected void tabs(Draw d, int x, int y, int w, int right, List<String> titles, int active, int mx, int my, IntConsumer choose) {
        Theme.rings(d, x + 20, y + 17, 15, 8);
        Theme.logo(d, x + 10, y + 7, 20);
        int tx = x + 40, gap = Math.clamp((right - tx - titles.stream().mapToInt(font::width).sum()) / titles.size(), 4, 14);
        for (int i = 0; i < titles.size(); i++) {
            int index = i, tw = font.width(titles.get(i));
            float hover = anim.to("tab" + i, hit(tx, y + 6, tw + gap, 22, mx, my, () -> choose.accept(index))), on = anim.to("tab on" + i, i == active);
            d.text(titles.get(i), tx + gap / 2, y + 13, Theme.mix(Theme.MUTED, Theme.TEXT, Math.max(on, hover)));
            int line = Math.round(tw * on);
            d.fill(tx + gap / 2 + (tw - line) / 2, y + 24, line, 2, Theme.accent);
            tx += tw + gap;
        }
        d.fill(x + 10, y + 30, w - 20, 1, Theme.LINE);
    }

    /** Text field in the look of the chosen design; place() puts it on the screen. */
    protected EditBox input(String hint) {
        EditBox box = new EditBox(font, 0, 0, 100, Theme.modern() ? 10 : 14, Component.literal(hint));
        box.setBordered(!Theme.modern());
        box.setHint(Component.literal(hint));
        return addRenderableWidget(box);
    }

    /** Puts a field from input() into a space 16 high. */
    protected void place(Draw d, EditBox box, int x, int y, int w) {
        boolean own = Theme.modern();
        if (own) frameField(d, x, y, w, getFocused() == box);
        box.setPosition(x + (own ? 5 : 1), y + (own ? 4 : 1));
        box.setWidth(w - (own ? 10 : 2));
    }

    protected void frameField(Draw d, int x, int y, int w, boolean focused) {
        d.fill(x, y, w, 16, Theme.BLACK);
        d.fill(x + 1, y + 1, w - 2, 14, Theme.CARD);
        d.fill(x + 1, y + 14, w - 2, 1, Theme.mix(Theme.LINE, Theme.accent, anim.to("field" + x + w, focused)));
    }

    protected static void scrollBar(Draw d, int x, int top, int height, double at, int max) {
        if (max <= 0) return;
        int bar = Math.max(12, height * height / (height + max));
        d.fill(x, top, 2, height, Theme.BLACK);
        d.fill(x, top + (int) ((height - bar) * Math.min(at, max) / max), 2, bar, Theme.accent);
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

    /** Draws content and text fields; on opening the window briefly grows to full size. */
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
