package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.feature.Friends;
import java.net.URI;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Asks before anything is sent to the friend server. Escape leaves the question open, nothing is sent until then. */
public final class ConsentScreen extends BaseScreen {
    private static final String TEXT = "Friends, their messages and the logo next to other players need our server. It stores your player name, your UUID, your friend list and when you were last online. "
            + "Other players with the mod can see that you are online.";
    /** Null = the friend page of the menu. */
    private final Screen back;

    public ConsentScreen(Screen back) {
        super("HugoUtility friends");
        this.back = back;
    }

    /** The page is in the repository, so that every change to it can be seen. */
    static void privacy(Screen from) {
        ConfirmLinkScreen.confirmLinkNow(from, URI.create("https://github.com/Oelweb/HugoSMP-Utility/blob/main/PRIVACY.md"));
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        int w = Math.min(width - 16, 300), x = (width - w) / 2, tw = w - 24;
        var text = font.split(Component.literal(t(TEXT)), tw);
        var free = font.split(Component.literal(t("Everything else works without it. You can change this in the menu at any time.")), tw);
        int h = 96 + (text.size() + free.size()) * 10, y = (height - h) / 2, cy = y + 36;
        Theme.window(d, x, y, w, h);
        Theme.logo(d, x + 11, y + 9, 20);
        d.push(x + 38, y + 14, 1.3f);
        d.clipped(t("Turn on friends?"), 0, 0, (int) ((w - 50) / 1.3f), Theme.TEXT);
        d.pop();
        for (FormattedCharSequence line : text) {
            d.text(line, x + 12, cy, Theme.TEXT);
            cy += 10;
        }
        cy += 5;
        for (FormattedCharSequence line : free) {
            d.text(line, x + 12, cy, Theme.MUTED);
            cy += 10;
        }
        cy += 7;
        int bw = (tw - 4) / 2;
        button(d, x + 12, cy, bw, 18, t("Turn on"), false, mx, my, () -> answer(true));
        button(d, x + 16 + bw, cy, bw, 18, t("No thanks"), false, mx, my, () -> answer(false));
        button(d, x + 12, cy + 22, tw, 14, t("Privacy policy"), false, mx, my, () -> privacy(this));
    }

    private void answer(boolean on) {
        Friends.answer(on);
        onClose();
    }

    @Override
    public void onClose() {
        Compat.open(back == null ? MenuScreen.friends() : back);
    }
}
