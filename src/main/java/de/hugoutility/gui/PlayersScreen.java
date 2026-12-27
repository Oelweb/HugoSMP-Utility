package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.core.PlayerTag;
import de.hugoutility.feature.Players;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Tag players and write notes: the list on the left, the selected player on the right. */
public final class PlayersScreen extends BaseScreen {
    private static final int ROW = 20;

    private String query = "", selected;
    private EditBox note;
    private List<String> names = List.of();
    private long builtAt;
    private int x, y, w, h, scroll, scrollMax;

    public PlayersScreen() {
        super("HugoUtility players");
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 400);
        h = Math.min(height - 16, 240);
        x = (width - w) / 2;
        y = (height - h) / 2;
        EditBox search = addRenderableWidget(new EditBox(font, x + 9, y + 31, w / 2 - 18, 14, Component.literal("Search")));
        search.setHint(Component.literal(t("Search name…")));
        search.setMaxLength(20);
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            scroll = 0;
            builtAt = 0;
        });
        note = addRenderableWidget(new EditBox(font, x + w / 2 + 9, y + 125, w / 2 - 18, 14, Component.literal("Note")));
        note.setHint(Component.literal(t("Note…")));
        note.setMaxLength(80);
        fillNote();
        note.setResponder(s -> {
            Config.Player p = Players.get(selected);
            if (p != null) p.note = s.strip();
        });
        builtAt = 0;
    }

    private void fillNote() {
        Config.Player p = Players.get(selected);
        note.setValue(p == null ? "" : p.note);
    }

    /** Tagged players first, then everyone online. Unknown names can be typed in. */
    private void build() {
        builtAt = System.currentTimeMillis();
        String q = query.strip().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        Config.players.values().forEach(p -> out.add(p.name));
        TreeSet<String> online = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (minecraft.player != null) minecraft.player.connection.getListedOnlinePlayers().forEach(i -> online.add(i.getProfile().name()));
        // Servers often fill the tab list with placeholders that are not player names.
        online.stream().filter(n -> valid(n) && Players.get(n) == null).forEach(out::add);
        out.removeIf(n -> !n.toLowerCase(Locale.ROOT).contains(q));
        if (valid(query.strip()) && out.stream().noneMatch(n -> n.equalsIgnoreCase(q))) out.add(query.strip());
        names = out;
    }

    private static boolean valid(String name) {
        return name.matches("\\.?\\w{3,20}");
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        if (System.currentTimeMillis() - builtAt > 1000) build();
        Theme.window(d, x, y, w, h);
        d.fill(x + w / 2, y + 4, 2, h - 4, Theme.BLACK);
        Theme.logo(d, x + 7, y + 8, 18);
        d.text(t("Players"), x + 31, y + 13, Theme.TEXT);
        int lx = x + 8, ly = y + 51, lw = w / 2 - 16, lh = h - 59;
        scrollMax = Math.max(0, names.size() * ROW - lh);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = shown / ROW; i < names.size() && i * ROW - shown < lh; i++) {
            String name = names.get(i);
            Config.Player p = Players.get(name);
            int ry = ly + i * ROW - shown;
            boolean active = name.equalsIgnoreCase(selected);
            boolean over = hit(lx, ry, lw, ROW - 1, mx, my, () -> {
                selected = name;
                fillNote();
            });
            d.fill(lx, ry, lw, ROW - 2, Theme.BLACK);
            d.fill(lx + 1, ry + 1, lw - 2, ROW - 4, Theme.mix(Theme.CARD, Theme.HOVER, anim.to("row" + name, over || active)));
            if (active) d.fill(lx + 1, ry + 1, 3, ROW - 4, Theme.accent);
            if (p != null) d.text(p.tag.symbol, lx + 8, ry + 5, p.tag.color);
            int nw = Math.min(font.width(name), lw - 26);
            d.clipped(name, lx + 20, ry + 5, lw - 26, Theme.TEXT);
            if (p != null && lw - nw > 50) d.clipped(p.note, lx + 26 + nw, ry + 5, lw - nw - 32, Theme.MUTED);
        }
        endClip(d);
        if (names.isEmpty()) d.centered(t("Type a name above"), lx + lw / 2, ly + 20, Theme.MUTED);
        drawDetail(d, x + w / 2 + 8, w / 2 - 16, mx, my);
    }

    private void drawDetail(Draw d, int dx, int dw, int mx, int my) {
        Config.Player p = Players.get(selected);
        note.setVisible(p != null);
        if (selected == null) {
            d.clipped(t("Select a player on the left"), dx, y + 13, dw, Theme.MUTED);
            return;
        }
        d.push(dx, y + 12, 1.3f);
        d.clipped(selected, 0, 0, (int) (dw / 1.3f), Theme.TEXT);
        d.pop();
        d.text(t("Tag as"), dx, y + 36, Theme.MUTED);
        int bw = (dw - 3) / 2;
        for (PlayerTag t : PlayerTag.values()) {
            int bx = dx + t.ordinal() % 2 * (bw + 3), by = y + 48 + t.ordinal() / 2 * 21;
            button(d, bx, by, bw, 18, t.symbol + " " + t(t.title), p != null && p.tag == t, mx, my, () -> {
                Config.Player target = Config.players.computeIfAbsent(selected.toLowerCase(Locale.ROOT), k -> new Config.Player());
                target.name = selected;
                target.tag = t;
                builtAt = 0;
            });
        }
        if (p == null) return;
        d.text(t("Note"), dx, y + 112, Theme.MUTED);
        button(d, dx, y + 146, dw, 16, t("Remove tag"), false, mx, my, () -> {
            Config.players.remove(selected.toLowerCase(Locale.ROOT));
            note.setValue("");
            builtAt = 0;
        });
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (!(getFocused() instanceof EditBox) && Keys.matches(Modules.PLAYERS_KEY, e)) {
            onClose();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.clamp(scroll + (int) Math.round(-dy * ROW), 0, scrollMax);
        return true;
    }

    @Override
    public void removed() {
        Config.save();
    }
}
