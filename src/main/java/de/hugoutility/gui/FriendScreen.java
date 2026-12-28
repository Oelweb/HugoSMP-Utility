package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Market;
import de.hugoutility.logic.Circle;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** One friend: profile at the top, conversation below. The messages go through our server, not through the chat. */
public final class FriendScreen extends PeopleScreen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm"), DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private String name;
    private EditBox input;
    private int x, y, w, h;
    /** New design: the whole window; x, y, w and h are the part with the conversation. */
    private int wx, wy, ww, wh, listScroll, listMax;
    private boolean split;
    /** Distance from the newest message. */
    private double scroll;
    private int scrollMax;

    public FriendScreen(String name) {
        super("HugoUtility friend");
        this.name = name;
        friendTab = 0;
        Friends.hurry();
    }

    public boolean with(String other) {
        return name.equalsIgnoreCase(other);
    }

    /** @param brief for the small cards */
    static String state(Circle.Friend f, boolean brief) {
        if (f.online()) return !f.status().isEmpty() ? f.status() : f.busy() ? t("Do not disturb") : "Online";
        if (f.seen() <= 0) return "Offline";
        String age = Market.age(System.currentTimeMillis() - f.seen() * 1000);
        return brief ? "Offline · " + age : t("Last online %s", age);
    }

    @Override
    protected void init() {
        split = Theme.modern() && width - 16 >= 440;
        w = ww = Math.min(width - 16, split ? 500 : 340);
        h = wh = Math.min(height - 16, split ? 290 : 236);
        x = wx = (width - w) / 2;
        y = wy = (height - h) / 2;
        if (split) {
            int list = listWidth();
            x += list + 17;
            w -= list + 19;
            y += 28;
            h -= 28;
        }
        String searched = friendName == null ? "" : friendName.getValue();
        friendName = split ? input(t("Search or add a player…")) : null;
        if (split) {
            friendName.setMaxLength(16);
            friendName.setValue(searched);
            friendName.setResponder(s -> listScroll = 0);
        }
        String typed = input == null ? "" : input.getValue();
        input = addRenderableWidget(new EditBox(font, x + 13, y + h - 19, w - 146, 10, Component.literal("Message")));
        input.setBordered(false);
        input.setHint(Component.literal(t("Write a message…")));
        input.setMaxLength(200);
        input.setValue(typed);
        setFocused(input);
    }

    private int listWidth() {
        return ww * 9 / 20;
    }

    @Override
    protected void talk(String other) {
        if (other.equals(name)) return;
        name = other;
        scroll = 0;
        input.setValue("");
        setFocused(input);
    }

    @Override
    protected boolean talking(String other) {
        return other.equalsIgnoreCase(name);
    }

    private void show(int tab) {
        friendTab = tab;
        listScroll = 0;
        friendName.setValue("");
        pageSince = System.currentTimeMillis();
    }

    private void drawList(Draw d, Circle c, int mx, int my) {
        int right = buttonLeft(d, wx + ww - 10, wy + 8, t("Settings"), false, mx, my, () -> {
            friendTab = 3;
            onClose();
        });
        List<String> titles = List.of(t("Friends"), t("Requests") + (c.incoming().isEmpty() ? "" : " " + c.incoming().size()), t("Players"));
        tabs(d, wx, wy, ww, right, titles, friendTab, mx, my, this::show);
        int lx = wx + 10, lw = listWidth(), top = wy + 38, height = wh - 68;
        listScroll = Math.clamp(listScroll, 0, listMax);
        int shown = (int) Math.round(anim.to("list", listScroll, 0.4));
        beginClip(d, lx, top, lw, height);
        int bottom = people(d, c, lx, top - shown, lw, mx, my);
        endClip(d);
        listMax = Math.max(0, bottom + shown - top - height);
        scrollBar(d, lx + lw + 2, top, height, shown, listMax);
        d.fill(lx + lw + 7, top, 1, height, Theme.LINE);
        place(d, friendName, lx, wy + wh - 23, lw);
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        Circle c = Friends.circle();
        Circle.Friend f = c.friend(name);
        input.setVisible(f != null);
        Theme.window(d, wx, wy, ww, wh);
        if (split) drawList(d, c, mx, my);
        else button(d, x + 7, y + 11, 16, 17, "‹", false, mx, my, this::onClose);
        int hx = x + (split ? 8 : 28), tx = hx + 41, tw = x + w - 7 - tx;
        d.fill(hx, y + 10, 34, 34, Theme.BLACK);
        d.head(c.ids().get(name), hx + 1, y + 11, 32);
        d.push(tx, y + 12, 1.3f);
        d.clipped(name, 0, 0, (int) (tw / 1.3f), Theme.TEXT);
        d.pop();
        if (f == null) {
            String problem = Friends.problem();
            d.clipped(problem != null ? problem : t("You are no longer friends"), tx, y + 26, tw, Theme.YELLOW);
            return;
        }
        if (!f.online()) d.fill(hx + 1, y + 11, 32, 32, 0x90100B14);
        int color = !f.online() ? Theme.MUTED : f.busy() ? Theme.YELLOW : Theme.GREEN;
        d.fill(hx + 28, y + 38, 8, 8, Theme.BLACK);
        d.fill(hx + 29, y + 39, 6, 6, color);
        d.clipped(state(f, false), tx, y + 25, tw, color);
        if (f.since() > 0) d.clipped(t("Friends since %s", DATE.format(time(f.since()))), tx, y + 36, tw, Theme.MUTED);

        String key = name.toLowerCase(Locale.ROOT);
        boolean pinned = Config.pinned.contains(key);
        int pin = split ? 18 : (w - 29) / 4, bw = split ? (w - 29 - pin) / 3 : pin, bx = x + 13 + pin, by = y + 49;
        button(d, x + 10, by, pin, 16, split ? pinned ? "★" : "☆" : pinned ? "★ " + t("Pinned") : "☆ " + t("Pin"), pinned, mx, my, () -> {
            if (!Config.pinned.remove(key)) Config.pinned.add(key);
            Config.saveTalks();
        });
        button(d, bx, by, bw, 16, "TPA", false, mx, my, () -> Compat.open(new ChatScreen("/tpa " + name, false)));
        button(d, bx + bw + 3, by, bw, 16, t("Wave"), false, mx, my, () -> Friends.wave(name));
        button(d, bx + 2 * (bw + 3), by, bw, 16, t("Remove"), false, mx, my, () -> {
            if (!Market.confirmed("friend" + name, t("Remove %s as a friend? Click again.", name))) return;
            Friends.remove(name);
            onClose();
        });

        drawTalk(d, x + 10, y + 70, w - 20, h - 70 - 29);

        int fy = y + h - 24;
        d.fill(x + 8, fy, w - 134, 17, Theme.BLACK);
        d.fill(x + 9, fy + 1, w - 136, 15, Theme.CARD);
        button(d, x + w - 123, fy, 52, 17, t("Coords"), false, mx, my, () -> {
            if (minecraft.player == null) return;
            // Only filled in, so that nobody shares their base by accident.
            input.setValue((input.getValue() + " " + minecraft.player.getBlockX() + " " + minecraft.player.getBlockY() + " " + minecraft.player.getBlockZ()).strip());
            setFocused(input);
        });
        button(d, x + w - 68, fy, 60, 17, t("Send"), !input.getValue().isBlank() && Friends.canSay(), mx, my, this::submit);
    }

    private void drawTalk(Draw d, int tx, int ty, int tw, int th) {
        if (!Theme.modern()) {
            d.fill(tx, ty, tw, th, Theme.BLACK);
            d.fill(tx + 1, ty + 1, tw - 2, th - 2, Theme.SIDEBAR);
        }
        Config.Talk talk = Config.talks.get(name.toLowerCase(Locale.ROOT));
        if (talk == null || talk.lines.isEmpty()) {
            d.centered(t("Say hello to %s!", name), tx + tw / 2, ty + th / 2 - 4, Theme.MUTED);
            return;
        }
        if (talk.unread > 0) {
            talk.unread = 0;
            Config.saveTalks();
        }
        beginClip(d, tx + 1, ty + 1, tw - 2, th - 2);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4)), bottom = ty + th - 5 + shown, total = 5;
        for (Config.Line line : talk.lines.reversed()) {
            String at = time(line.at()).toLocalDate().equals(LocalDate.now()) ? TIME.format(time(line.at())) : DATE.format(time(line.at()));
            if (line.wave()) {
                bottom -= 14;
                total += 14;
                if (bottom < ty + th && bottom > ty - 14) d.centered((line.mine() ? t("You waved") : t("%s waved", name)) + " · " + at, tx + tw / 2, bottom + 2, Theme.YELLOW);
                continue;
            }
            List<FormattedCharSequence> text = font.split(Component.literal(line.text()), tw * 2 / 3);
            int bh = text.size() * 10 + 6, bw = text.stream().mapToInt(font::width).max().orElse(0) + 10, aw = font.width(at);
            bottom -= bh + 3;
            total += bh + 3;
            if (bottom > ty + th || bottom + bh < ty) continue;
            int bx = line.mine() ? tx + tw - 6 - bw : tx + 6;
            d.fill(bx, bottom, bw, bh, Theme.BLACK);
            d.fill(bx + 1, bottom + 1, bw - 2, bh - 2, line.mine() ? Theme.accentDark : Theme.HOVER);
            for (int i = 0; i < text.size(); i++) d.text(text.get(i), bx + 5, bottom + 4 + i * 10, Theme.TEXT);
            d.text(at, line.mine() ? bx - aw - 4 : bx + bw + 4, bottom + bh - 11, Theme.MUTED);
        }
        endClip(d);
        scrollMax = Math.max(0, total - th + 5);
    }

    private static ZonedDateTime time(long seconds) {
        return Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault());
    }

    private void submit() {
        String text = input.getValue().strip();
        if (text.isEmpty() || !Friends.message(name, text)) return; // During the cooldown the text stays.
        input.setValue("");
        scroll = 0;
        setFocused(input);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == InputConstants.KEY_RETURN && getFocused() == input) {
            submit();
            return true;
        }
        if (e.key() == InputConstants.KEY_RETURN && split && getFocused() == friendName && !friendName.getValue().isBlank()) {
            sendRequest();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (split && mx < x) listScroll = Math.clamp(listScroll - (int) Math.round(dy * 26), 0, listMax);
        else scroll = Math.clamp(scroll + dy * 20, 0, scrollMax);
        return true;
    }

    @Override
    public void onClose() {
        Compat.open(MenuScreen.friends());
    }
}
