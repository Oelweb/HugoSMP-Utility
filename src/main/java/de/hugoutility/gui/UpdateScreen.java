package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Updater;
import de.hugoutility.shell.Shell;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Asks how an update should be installed: when the game closes, or right away as early access. */
public final class UpdateScreen extends BaseScreen {
    private boolean accepted;

    public UpdateScreen() {
        super("HugoUtility update");
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        int w = Math.min(width - 16, 340), h = Math.min(height - 8, 232), x = (width - w) / 2, y = (height - h) / 2, cx = x + w / 2;
        Theme.window(d, x, y, w, h);
        boolean busy = Updater.working();
        Theme.rings(d, cx, y + 27, busy ? 30 : 24, busy ? 15 : 11);
        Theme.logo(d, cx - 14, y + 13, 28);
        d.centered(Shell.version() + "  →  " + Updater.next(), cx, y + 47, Theme.TEXT);
        int ix = x + 10, iw = w - 20, top = y + 62;
        if (busy) {
            d.centered(Updater.text(), cx, top + 45, Theme.accentLight);
            Updater.bar(d, ix + 20, top + 62, iw - 40);
            d.centered(t("Please do not close the game"), cx, top + 74, Theme.MUTED);
            return;
        }

        int ch = 52;
        box(d, ix, top, iw, ch, Theme.GREEN);
        d.text(t("At the next start"), ix + 9, top + 7, Theme.TEXT);
        text(d, Updater.ready() ? t("Loaded. It is installed as soon as you close the game.") : t("The safe way. It is installed as soon as you close the game."), ix + 9, top + 19, iw - 106);
        button(d, ix + iw - 90, top + 17, 82, 18, Updater.ready() ? t("Quit game") : t("Load"), false, mx, my, () -> {
            if (!Updater.ready()) Updater.download();
            else if (Market.confirmed("quit", t("Really quit the game? Click again."))) minecraft.stop();
        });

        int ey = top + ch + 5, eh = y + h - 25 - ey;
        box(d, ix, ey, iw, eh, Theme.YELLOW);
        d.text(t("Right now in the game"), ix + 9, ey + 7, Theme.TEXT);
        Theme.chip(d, "EARLY ACCESS", ix + 15 + font.width(t("Right now in the game")), ey + 5);
        if (Updater.needsRestart()) {
            text(d, t("Not possible for this update: it changes parts that need a restart. It is installed as soon as you close the game."), ix + 9, ey + 20, iw - 18);
        } else {
            text(d, t("Should work, but it is still new. If something acts up afterwards, just restart the game."), ix + 9, ey + 20, iw - 18);
            int by = ey + eh - 23;
            boolean over = hit(ix + 6, by, iw - 100, 18, mx, my, () -> accepted = !accepted);
            d.fill(ix + 9, by + 4, 11, 11, Theme.BLACK);
            d.fill(ix + 10, by + 5, 9, 9, Theme.mix(over ? Theme.HOVER : Theme.CARD, Theme.accent, anim.to("accepted", accepted)));
            if (accepted) d.text("✔", ix + 11, by + 6, Theme.TEXT);
            d.clipped(t("I know this is early access"), ix + 25, by + 6, iw - 122, over || accepted ? Theme.TEXT : Theme.MUTED);
            if (accepted) button(d, ix + iw - 90, by, 82, 18, t("Install now"), true, mx, my, Updater::installNow);
        }
        button(d, cx - 40, y + h - 21, 80, 16, t("Later"), false, mx, my, this::onClose);
    }

    private static void box(Draw d, int x, int y, int w, int h, int color) {
        Theme.row(d, x, y, w, h, 0);
        int edge = Theme.modern() ? 0 : 1;
        d.fill(x + edge, y + edge, edge + 2, h - 2 * edge, color);
    }

    private void text(Draw d, String s, int x, int y, int w) {
        for (FormattedCharSequence line : font.split(Component.literal(s), w)) {
            d.text(line, x, y, Theme.MUTED);
            y += 10;
        }
    }

    @Override
    public void onClose() {
        Compat.open(minecraft.player == null ? null : new MenuScreen());
    }
}
