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
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Commands as a wheel: move the mouse in a direction and click. A click on the logo switches to the ring of emotes and back. */
public final class CommandScreen extends BaseScreen {
    private static final int W = 72, H = 18, DEAD_ZONE = 22;
    /** The emotes lie in the fields of a ring; fields without one stay dark. */
    private static final int FIELDS = 8, HOLE = 38, FIGURE = 60, NOTHING = -2;
    private final List<String> commands = CommandList.parse(Modules.COMMANDS_LIST.value).stream().limit(CommandList.MAX).toList();
    private static final List<Emote> EMOTES = List.of(new Emote("Sit", Emotes::sit, CommandScreen::sitting));
    private long since = System.currentTimeMillis(), selectedAt = since;
    private int selected = -1;
    private boolean emotes;

    private record Emote(String name, Runnable start, Preview preview) {}

    /** Draws the figure into the box. */
    private interface Preview {
        /** @param hover 0 to 1 @param playing milliseconds since the mouse is on it, -1 without the mouse */
        void draw(Draw d, int cx, int cy, float hover, long playing);
    }

    /** Sits still; with the mouse on it, it sits down again and again. */
    private static void sitting(Draw d, int cx, int cy, float hover, long playing) {
        long at = playing % 2600;
        boolean stands = playing >= 0 && at < 500;
        float fall = playing < 0 ? 1 : stands ? 0 : Math.min(1, (at - 500) / 180f);
        float turn = playing < 0 ? 30 : 30 * (float) Math.cos(playing / 700d);
        // Without the mouse a little higher, because nobody stands up there.
        Figure.draw(d, cx - FIGURE / 2, cy - FIGURE / 2 - Math.round(6 * (1 - hover)), FIGURE, FIGURE, 23 + 5 * hover, turn, !stands, Emotes.SIT_DOWN * fall * fall);
    }

    /** One piece of a field, relative to the center. */
    private record Strip(int field, int x, int y, int w) {}

    private List<Strip> ring = List.of();

    private int radius() {
        return Math.min(Math.min(width, height) / 2 - 6, 116);
    }

    private static int field(double dx, double dy) {
        return Math.floorMod(Math.round((Math.atan2(dy, dx) + Math.PI / 2) * FIELDS / (2 * Math.PI)), FIELDS);
    }

    @Override
    protected void init() {
        int radius = radius();
        List<Strip> out = new ArrayList<>();
        for (int y = -radius; y < radius; y += 2) {
            int start = 0, last = -1;
            for (int x = -radius; x <= radius; x += 2) {
                double far = Math.hypot(x + 1, y + 1), angle = (Math.atan2(y + 1, x + 1) + Math.PI / 2) * FIELDS / (2 * Math.PI);
                // The gap between two fields is equally wide everywhere.
                boolean gap = (0.5 - Math.abs(angle - Math.round(angle))) * 2 * Math.PI / FIELDS * far < 1.5;
                int now = far < HOLE || far >= radius || gap ? -1 : field(x + 1, y + 1);
                if (now == last) continue;
                if (last >= 0) out.add(new Strip(last, start, y, x - start));
                start = x;
                last = now;
            }
        }
        ring = out;
    }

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
        if (Math.hypot(dx, dy) < (emotes ? HOLE : DEAD_ZONE)) return -1;
        if (emotes) return field(dx, dy) < EMOTES.size() ? field(dx, dy) : NOTHING;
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
        int now = pick(mx, my);
        if (now != selected) selectedAt = System.currentTimeMillis();
        selected = now;
        int cx = width / 2, cy = height / 2;
        if (emotes) {
            drawEmotes(d, cx, cy);
            return;
        }
        float open = Anim.since(since, 0, 200);
        Theme.rings(d, cx, cy, 34 * open, 24 * open);
        int logo = 28 + Math.round(6 * anim.to("logo", selected == -1));
        Theme.logo(d, cx - logo / 2, cy - logo / 2, logo);
        d.centered(t("Emotes"), cx, cy + 22, selected == -1 ? Theme.TEXT : Theme.MUTED);
        for (int i = 0; i < commands.size(); i++) {
            float out = Anim.since(since, i * 12, 200), hover = anim.to(i, i == selected);
            int bx = cx + (int) Math.round(Math.cos(angle(i)) * radiusX() * out), by = cy + (int) Math.round(Math.sin(angle(i)) * radiusY() * out);
            d.push(bx, by, (0.6f + 0.4f * out) * (1 + 0.12f * hover));
            String command = commands.get(i);
            Theme.button(d, -W / 2, -H / 2, W, H, "/" + CommandList.plain(command) + (CommandList.asks(command) ? " …" : ""), hover, hover);
            d.pop();
        }
        if (commands.isEmpty()) d.centered(t("No commands entered"), cx, cy + 34, Theme.MUTED);
    }

    private void drawEmotes(Draw d, int cx, int cy) {
        float open = Anim.since(since, 0, 200);
        int[] colors = new int[FIELDS];
        for (int i = 0; i < FIELDS; i++) {
            float hover = anim.to("field" + i, i == selected);
            colors[i] = Theme.alpha(Theme.mix(i < EMOTES.size() ? Theme.CARD : Theme.BLACK, Theme.accent, 0.75f * hover), (i < EMOTES.size() ? 0.8f : 0.45f) * open);
        }
        d.push(cx, cy, 0.8f + 0.2f * open);
        for (Strip s : ring) d.fill(s.x, s.y, s.w, 2, colors[s.field]);
        d.pop();
        int logo = 26 + Math.round(4 * anim.to("logo", selected == -1));
        Theme.logo(d, cx - logo / 2, cy - 6 - logo / 2, logo);
        d.centered(selected >= 0 ? t(EMOTES.get(selected).name) : t("Commands"), cx, cy + 12, selected >= -1 ? Theme.TEXT : Theme.MUTED);
        double middle = (HOLE + radius()) / 2d;
        for (int i = 0; i < EMOTES.size(); i++) {
            double angle = -Math.PI / 2 + 2 * Math.PI * i / FIELDS;
            EMOTES.get(i).preview.draw(d, cx + (int) Math.round(Math.cos(angle) * middle), cy + (int) Math.round(Math.sin(angle) * middle), anim.to("figure" + i, i == selected), i == selected ? System.currentTimeMillis() - selectedAt : -1);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        int i = pick(e.x(), e.y());
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            onClose();
            return true;
        }
        if (i == NOTHING) return true;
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
