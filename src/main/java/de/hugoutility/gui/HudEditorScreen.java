package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.feature.Hud;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.input.MouseButtonEvent;

/** Move displays with the mouse; the wheel changes the size, right click resets. */
public final class HudEditorScreen extends BaseScreen {
    private static final double SNAP = 5;
    private Hud.Widget dragged;
    private double grabX, grabY;
    private int guideX = -1, guideY = -1;

    public HudEditorScreen() {
        super("HUD editor");
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        Hud.Widget hovered = at(mx, my);
        int cx = width / 2, cy = height / 2;
        if (Theme.modern() && dragged == null) { // Behind the displays, so that none of them is hidden.
            int pw = Math.min(width - 8, 40 + Math.max(font.width(t("Turn something on in the menu under HUD or Money")), font.width(t("Drag: move · Wheel: size"))));
            Theme.window(d, cx - pw / 2, cy - 48, pw, 101);
            Theme.rings(d, cx, cy - 29, 20, 11);
            Theme.logo(d, cx - 12, cy - 41, 24);
            button(d, cx - 40, cy + 31, 80, 16, t("Done"), true, mx, my, this::onClose);
        }
        if (guideX >= 0) d.fill(guideX, 0, 1, height, 0x90B04AF0);
        if (guideY >= 0) d.fill(0, guideY, width, 1, 0x90B04AF0);
        for (Hud.Widget w : Hud.WIDGETS) {
            if (!w.active()) continue;
            Hud.drawForEditor(d, w);
            int[] b = w.bounds;
            d.outline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, w == dragged || w == hovered ? Theme.accent : 0x80B04AF0);
        }
        if (dragged != null) return;
        if (Hud.WIDGETS.stream().noneMatch(Hud.Widget::active)) {
            d.centered(t("No display turned on yet"), cx, cy - 10, Theme.TEXT);
            d.centered(t("Turn something on in the menu under HUD or Money"), cx, cy + 2, Theme.MUTED);
            return;
        }
        d.centered(t("Drag: move · Wheel: size"), cx, cy - 10, Theme.TEXT);
        d.centered(t("Right click: reset · Esc: done"), cx, cy + 2, Theme.MUTED);
        if (hovered != null) d.centered(t(hovered.name), cx, cy + 17, Theme.accentLight);
    }

    @Override
    protected boolean popIn() {
        return false;
    }

    /** Snaps to the screen edge, the center and the edges of other displays. Remembers the guide line. */
    private double snap(double pos, int size, int screen, int axis) {
        List<double[]> targets = new ArrayList<>(); // Position, guide line
        targets.add(new double[] {2, 2});
        targets.add(new double[] {screen - size - 2, screen - 2});
        targets.add(new double[] {(screen - size) / 2d, screen / 2d});
        for (Hud.Widget o : Hud.WIDGETS) {
            if (o == dragged || !o.active()) continue;
            int start = o.bounds[axis], end = start + o.bounds[axis + 2];
            targets.add(new double[] {start, start});
            targets.add(new double[] {end - size, end});
            targets.add(new double[] {end + 2, end});
            targets.add(new double[] {start - size - 2, start});
        }
        double best = SNAP, result = pos;
        for (double[] t : targets) {
            double distance = Math.abs(t[0] - pos);
            if (distance >= best) continue;
            best = distance;
            result = t[0];
            if (axis == 0) guideX = (int) t[1];
            else guideY = (int) t[1];
        }
        return result;
    }

    private static Hud.Widget at(double mx, double my) {
        for (Hud.Widget w : Hud.WIDGETS.reversed()) {
            int[] b = w.bounds;
            if (w.active() && mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3]) return w;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        Hud.Widget w = at(e.x(), e.y());
        if (w == null) return super.mouseClicked(e, doubleClick);
        if (e.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            w.reset();
        } else if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragged = w;
            grabX = e.x() - w.bounds[0];
            grabY = e.y() - w.bounds[1];
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragged == null) return super.mouseDragged(e, dx, dy);
        int[] b = dragged.bounds;
        guideX = guideY = -1;
        double nx = snap(e.x() - grabX, b[2], width, 0), ny = snap(e.y() - grabY, b[3], height, 1);
        dragged.move(nx / Math.max(1, width - b[2]), ny / Math.max(1, height - b[3]), dragged.position()[2]);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragged = null;
        guideX = guideY = -1;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        Hud.Widget w = at(mx, my);
        if (w == null) return false;
        double[] p = w.position();
        w.move(p[0], p[1], p[2] + Math.signum(dy) * 0.1);
        return true;
    }

    @Override
    public void onClose() {
        Compat.open(new MenuScreen());
    }

    @Override
    public void removed() {
        Config.save();
    }
}
