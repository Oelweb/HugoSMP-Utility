package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.compat.Figure;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Copy;
import de.hugoutility.feature.Emotes;
import de.hugoutility.logic.CommandList;
import java.util.List;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Commands as a wheel: move the mouse in a direction and click. A click on the logo switches to the emotes and back. */
public final class CommandScreen extends BaseScreen {
    private static final int W = 72, H = 18, FIGURE = 60, DEAD_ZONE = 22;
    private final List<String> commands = CommandList.parse(Modules.COMMANDS_LIST.value).stream().limit(CommandList.MAX).toList();
    private static final List<Emote> EMOTES = List.of(new Emote("Sit", Emotes::sit, CommandScreen::sitting));
    private long since = System.currentTimeMillis(), selectedAt = since;
    private int selected = -1;
    private boolean emotes;

    private record Emote(String name, Runnable start, Preview preview) {}

    /** Draws the figure into the box. */
    private interface Preview {
        /** @param playing milliseconds since the mouse is on it, -1 without the mouse */
        void draw(Draw d, int x, int y, int w, int h, long playing);
    }

    /** Sits still; with the mouse on it, it sits down again and again. */
    private static void sitting(Draw d, int x, int y, int w, int h, long playing) {
        long at = playing % 2600;
        boolean stands = playing >= 0 && at < 500;
        float fall = playing < 0 ? 1 : stands ? 0 : Math.min(1, (at - 500) / 180f);
        float turn = playing < 0 ? 30 : 30 * (float) Math.cos(playing / 700d);
        Figure.draw(d, x, y, w, h, playing < 0 ? 24 : 29, turn, !stands, Emotes.SIT_DOWN * fall * fall);
    }

    public CommandScreen() {
        super("Commands");
    }

    @Override
    protected boolean popIn() {
        return false; // The commands fly out of the center themselves.
    }

    private int size() {
        return emotes ? EMOTES.size() : commands.size();
    }

    private String label(int i) {
        if (emotes) return t(EMOTES.get(i).name);
        return "/" + CommandList.plain(commands.get(i)) + (CommandList.asks(commands.get(i)) ? " …" : "");
    }

    private int radiusX() {
        return Math.min(width / 2 - W / 2 - 4, 158);
    }

    private int radiusY() {
        return Math.min(height / 2 - H / 2 - 6, 96);
    }

    private double angle(int i) {
        return -Math.PI / 2 + 2 * Math.PI * i / size();
    }

    private int pick(double mx, double my) {
        double dx = mx - width / 2d, dy = my - height / 2d;
        if (Math.hypot(dx, dy) < DEAD_ZONE) return -1;
        double mouse = Math.atan2(dy / radiusY(), dx / radiusX());
        int best = -1;
        double bestDot = -2;
        for (int i = 0; i < size(); i++) {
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
        int now = pick(mx, my);
        if (now != selected) selectedAt = System.currentTimeMillis();
        selected = now;
        int cx = width / 2, cy = height / 2;
        float open = Anim.since(since, 0, 200);
        Theme.rings(d, cx, cy, 34 * open, 24 * open);
        int logo = 28 + Math.round(6 * anim.to("logo", selected < 0));
        Theme.logo(d, cx - logo / 2, cy - logo / 2, logo);
        d.centered(emotes ? t("Commands") : t("Emotes"), cx, cy + 22, selected < 0 ? Theme.TEXT : Theme.MUTED);
        for (int i = 0; i < size(); i++) {
            float out = Anim.since(since, i * 12, 200), hover = anim.to(i, i == selected);
            int bx = cx + (int) Math.round(Math.cos(angle(i)) * radiusX() * out), by = cy + (int) Math.round(Math.sin(angle(i)) * radiusY() * out);
            d.push(bx, by, (0.6f + 0.4f * out) * (1 + 0.12f * hover));
            Theme.button(d, -W / 2, -H / 2, W, H, label(i), hover, hover);
            d.pop();
            // On the side of the center, where there is always room.
            if (emotes) EMOTES.get(i).preview.draw(d, bx - W / 2, by < cy ? by + H / 2 + 2 : by - H / 2 - 2 - FIGURE, W, FIGURE, i == selected ? System.currentTimeMillis() - selectedAt : -1);
        }
        if (!emotes && commands.isEmpty()) d.centered(t("No commands entered"), cx, cy + 34, Theme.MUTED);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        int i = pick(e.x(), e.y());
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            onClose();
            return true;
        }
        if (i < 0) {
            emotes = !emotes;
            selected = -1;
            since = System.currentTimeMillis();
            return true;
        }
        if (emotes) {
            onClose();
            EMOTES.get(i).start.run();
            return true;
        }
        String command = commands.get(i);
        if (CommandList.asks(command)) {
            Compat.open(new ChatScreen("/" + CommandList.plain(command) + " ", false));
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
