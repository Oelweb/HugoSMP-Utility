package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Copy;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Commands as a wheel: move the mouse in a direction and click. */
public final class CommandScreen extends BaseScreen {
    private static final int MAX = 12, W = 72, H = 18, DEAD_ZONE = 22;
    private final List<String> commands = Arrays.stream(Modules.COMMANDS_LIST.value.split(","))
            .map(s -> s.strip().replaceFirst("^/", "")).filter(s -> !s.isEmpty()).limit(MAX).toList();
    private final long since = System.currentTimeMillis();
    private int selected = -1;

    public CommandScreen() {
        super("Commands");
    }

    @Override
    protected boolean popIn() {
        return false; // The commands fly out of the center themselves.
    }

    private int radiusX() {
        return Math.min(width / 2 - W / 2 - 4, 158);
    }

    private int radiusY() {
        return Math.min(height / 2 - H / 2 - 6, 96);
    }

    private double angle(int i) {
        return -Math.PI / 2 + 2 * Math.PI * i / commands.size();
    }

    private int pick(double mx, double my) {
        double dx = mx - width / 2d, dy = my - height / 2d;
        if (Math.hypot(dx, dy) < DEAD_ZONE) return -1;
        double mouse = Math.atan2(dy / radiusY(), dx / radiusX());
        int best = -1;
        double bestDot = -2;
        for (int i = 0; i < commands.size(); i++) {
            double dot = Math.cos(mouse - angle(i));
            if (dot > bestDot) {
                best = i;
                bestDot = dot;
            }
        }
        return best;
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        selected = pick(mx, my);
        int cx = width / 2, cy = height / 2;
        float open = Anim.since(since, 0, 200);
        Theme.rings(d, cx, cy, 34 * open, 24 * open);
        Theme.logo(d, cx - 14, cy - 14, 28);
        for (int i = 0; i < commands.size(); i++) {
            float out = Anim.since(since, i * 12, 200), hover = anim.to(i, i == selected);
            int bx = cx + (int) Math.round(Math.cos(angle(i)) * radiusX() * out), by = cy + (int) Math.round(Math.sin(angle(i)) * radiusY() * out);
            d.push(bx, by, (0.6f + 0.4f * out) * (1 + 0.12f * hover));
            Theme.button(d, -W / 2, -H / 2, W, H, "/" + commands.get(i).replace("?", "…"), hover, hover);
            d.pop();
        }
        if (commands.isEmpty()) d.centered(t("No commands entered"), cx, cy + 34, Theme.MUTED);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        int i = pick(e.x(), e.y());
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT || i < 0) {
            onClose();
            return true;
        }
        String command = commands.get(i);
        if (command.endsWith("?")) {
            Compat.open(new ChatScreen("/" + command.substring(0, command.length() - 1).strip() + " ", false));
        } else {
            onClose();
            Copy.send(command);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (Keys.matches(Modules.COMMANDS_KEY, e)) {
            onClose();
            return true;
        }
        return super.keyPressed(e);
    }
}
