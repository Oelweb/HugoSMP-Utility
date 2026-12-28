package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Lang;
import de.hugoutility.core.Module;
import de.hugoutility.core.Modules;
import de.hugoutility.core.Setting;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Toasts;
import de.hugoutility.feature.Updater;
import de.hugoutility.feature.Wallet;
import de.hugoutility.logic.Circle;
import de.hugoutility.logic.CommandList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Main menu: categories on the left, module cards or the settings of one module on the right. */
public final class MenuScreen extends BaseScreen {
    private static final int SIDE = 96, CARD_H = 46, GAP = 6;
    private static final int FAVORITES = -1;

    /** Position in Category.values() or FAVORITES. */
    private static int category = 0;
    /** Opened module; null = card view. */
    private static Module opened;
    /** Friends, requests, players, settings. */
    private static int friendTab;

    private final Map<Setting.Text, EditBox> boxes = new HashMap<>();
    private EditBox search, profileName, friendName;
    /** Profile that is being renamed. */
    private Config.Profile renaming;
    private String query = "";
    private Setting.Key binding;
    private long pageSince = System.currentTimeMillis();
    private int x, y, w, h, navH, scrollMax;
    private double scroll, scrollShown;

    public MenuScreen() {
        super("HugoUtility");
    }

    static MenuScreen friends() {
        opened = Modules.FRIENDS;
        return new MenuScreen();
    }

    @Override
    protected void init() {
        w = Math.min(width - 20, 460);
        h = Math.min(height - 20, 272);
        x = (width - w) / 2;
        y = (height - h) / 2;
        navH = Math.min(18, (h - 108) / (Module.Category.values().length + 3)); // Space between the title and the buttons at the bottom
        search = addRenderableWidget(field(contentX() + 5, y + 15, contentWidth() - 10, t("Search module…")));
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            if (opened != null && !s.isEmpty()) show(null);
            scroll = scrollShown = 0;
        });
        boxes.clear();
        profileName = friendName = null;
        if (opened == null) return;
        if (opened == Modules.GENERAL) {
            profileName = addRenderableWidget(field(0, 0, settingWidth() - 92, t("Name for the new profile")));
            profileName.setMaxLength(20);
            profileName.setVisible(false);
        }
        if (opened == Modules.FRIENDS) {
            friendName = addRenderableWidget(field(0, 0, contentWidth() - 10, t("Search or add a player…")));
            friendName.setMaxLength(16);
            friendName.setVisible(false);
            friendName.setResponder(v -> {
                scroll = scrollShown = 0;
                pageSince = System.currentTimeMillis();
            });
        }
        for (Setting<?> s : opened.settings) {
            if (!(s instanceof Setting.Text t)) continue;
            EditBox box = field(0, 0, settingWidth() - 22, "");
            box.setMaxLength(t == Modules.FRIENDS_STATUS ? 40 : 512);
            box.setValue(t.value);
            box.setResponder(v -> t.value = v);
            box.setVisible(false);
            boxes.put(t, addRenderableWidget(box));
        }
    }

    /** Text field without the vanilla frame; we draw a frame that matches the rest. */
    private EditBox field(int fx, int fy, int fw, String hint) {
        EditBox box = new EditBox(font, fx, fy, fw, 10, Component.literal(hint));
        box.setBordered(false);
        box.setHint(Component.literal(hint));
        return box;
    }

    private void frameField(Draw d, int fx, int fy, int fw, boolean focused) {
        d.fill(fx, fy, fw, 16, Theme.BLACK);
        d.fill(fx + 1, fy + 1, fw - 2, 14, Theme.CARD);
        d.fill(fx + 1, fy + 14, fw - 2, 1, Theme.mix(Theme.LINE, Theme.accent, anim.to("field" + fx + fw, focused)));
    }

    private int contentX() {
        return x + SIDE + 9;
    }

    private int contentWidth() {
        return w - SIDE - 18;
    }

    private int settingWidth() {
        return Math.min(contentWidth(), 270);
    }

    private void show(Module m) {
        opened = m;
        binding = null;
        scroll = scrollShown = 0;
        pageSince = System.currentTimeMillis();
        boolean typing = getFocused() == search;
        rebuildWidgets();
        if (typing) setFocused(search);
    }

    private void category(int index) {
        category = index;
        query = "";
        show(null);
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        boxes.values().forEach(b -> b.setVisible(false));
        if (profileName != null) profileName.setVisible(false);
        if (friendName != null) friendName.setVisible(false);
        Theme.window(d, x, y, w, h);
        drawSidebar(d, mx, my);
        frameField(d, contentX(), y + 11, contentWidth(), getFocused() == search);
        int top = y + 33, height = h - 38;
        scroll = Math.clamp(scroll, 0, scrollMax);
        scrollShown = anim.to("scroll", scroll, 0.4);
        beginClip(d, contentX() - 2, top, contentWidth() + 6, height);
        int bottom = opened == null ? drawCards(d, top - (int) Math.round(scrollShown), mx, my)
                : drawSettings(d, top - (int) Math.round(scrollShown), top, height, mx, my);
        endClip(d);
        scrollMax = Math.max(0, bottom + (int) Math.round(scrollShown) - top - height);
        if (scrollMax > 0) {
            int bar = Math.max(12, height * height / (height + scrollMax));
            d.fill(x + w - 5, top, 2, height, Theme.BLACK);
            d.fill(x + w - 5, top + (int) ((height - bar) * scrollShown / scrollMax), 2, bar, Theme.accent);
        }
    }

    // ---- Sidebar ----

    private void drawSidebar(Draw d, int mx, int my) {
        d.fill(x, y + 4, SIDE, h - 4, Theme.SIDEBAR);
        d.fill(x + SIDE, y + 4, 2, h - 4, Theme.BLACK);
        d.clip(x, y + 4, SIDE, 58);
        Theme.title(d, x + SIDE / 2, y + 12, 78);
        d.unclip();

        int count = Module.Category.values().length, navY = y + 66;
        boolean general = opened == Modules.GENERAL, friends = opened == Modules.FRIENDS;
        int row = general ? count + 2 : friends ? count + 1 : category + 1;
        if (query.isEmpty()) {
            int ny = navY + (int) Math.round(anim.to("nav", row * navH, 0.4));
            d.fill(x, ny, SIDE, navH - 1, Theme.BLACK);
            Theme.stone(d, x, ny + 1, SIDE - 1, navH - 3, Theme.accentDark);
            d.fill(x, ny + 1, 3, navH - 3, Theme.accent);
        }
        nav(d, navY, t("Favorites"), Items.NETHER_STAR, row == 0, mx, my, () -> category(FAVORITES));
        for (Module.Category c : Module.Category.values()) {
            nav(d, navY + (c.ordinal() + 1) * navH, t(c.title), c.icon, row == c.ordinal() + 1, mx, my, () -> category(c.ordinal()));
        }
        int requests = Friends.circle().incoming().size() + Friends.unread();
        nav(d, navY + (count + 1) * navH, t("Friends") + (requests > 0 ? " (" + requests + ")" : ""), Modules.FRIENDS.icon, friends, mx, my, () -> {
            query = "";
            show(Modules.FRIENDS);
        });
        nav(d, navY + (count + 2) * navH, t("General"), Modules.GENERAL.icon, general, mx, my, () -> {
            query = "";
            show(Modules.GENERAL);
        });
        int half = (SIDE - 11) / 2;
        button(d, x + 4, y + h - 40, SIDE - 8, 16, "Live", false, mx, my, () -> Compat.open(new LiveScreen()));
        d.fill(x + SIDE / 2 - 20, y + h - 34, 4, 4, Theme.mix(Theme.RED, Theme.BLACK, Modules.ANIMATIONS.value ? 0.3f + 0.3f * (float) Math.sin(System.currentTimeMillis() % 100_000 / 300.0) : 0));
        button(d, x + 4, y + h - 21, half, 16, t("Market"), false, mx, my, () -> Compat.open(new MarketScreen()));
        button(d, x + 7 + half, y + h - 21, half, 16, "HUD", false, mx, my, () -> Compat.open(new HudEditorScreen()));
    }

    private void nav(Draw d, int ny, String title, Item icon, boolean active, int mx, int my, Runnable run) {
        float hover = anim.to("nav" + title, hit(x, ny, SIDE, navH, mx, my, run));
        int shift = active ? 3 : Math.round(3 * hover);
        d.item(new ItemStack(icon), x + 7 + shift, ny + (navH - 12) / 2, 11);
        d.text(title, x + 23 + shift, ny + (navH - 8) / 2, active ? Theme.TEXT : Theme.mix(Theme.MUTED, Theme.TEXT, hover));
    }

    // ---- Cards ----

    private List<Module> visible() {
        String q = query.strip().toLowerCase(Locale.ROOT);
        return Modules.ALL.stream().filter(m -> !q.isEmpty() ? (t(m.name) + " " + t(m.brief) + " " + t(m.description)).toLowerCase(Locale.ROOT).contains(q)
                : category == FAVORITES ? m.favorite : m.category.ordinal() == category).toList();
    }

    private int drawCards(Draw d, int top, int mx, int my) {
        List<Module> list = visible();
        if (list.isEmpty()) {
            boolean favorites = query.isBlank();
            d.centered(favorites ? t("No favorites yet") : t("Nothing found"), contentX() + contentWidth() / 2, top + 50, Theme.TEXT);
            if (favorites) d.centered(t("Click the star on a card"), contentX() + contentWidth() / 2, top + 63, Theme.MUTED);
            return top;
        }
        int columns = contentWidth() >= 270 ? 2 : 1, cw = (contentWidth() - GAP * (columns - 1)) / columns;
        for (int i = 0; i < list.size(); i++) {
            int slide = Math.round(16 * (1 - Anim.since(pageSince, i * 28, 190)));
            card(d, list.get(i), contentX() + i % columns * (cw + GAP), top + 2 + i / columns * (CARD_H + GAP) + slide, cw, mx, my);
        }
        return top + 2 + (list.size() + columns - 1) / columns * (CARD_H + GAP);
    }

    private void card(Draw d, Module m, int cx, int baseY, int cw, int mx, int my) {
        boolean over = hit(cx, baseY, cw, CARD_H, mx, my, () -> show(m));
        float hover = anim.to("card" + m.id, over), on = anim.to("on" + m.id, m.on);
        int cy = baseY - Math.round(2 * hover);
        d.fill(cx, cy, cw, CARD_H, Theme.BLACK);
        d.fill(cx + 2, cy + 2, cw - 4, CARD_H - 4, Theme.mix(Theme.CARD, Theme.HOVER, hover));
        d.fill(cx + 2, cy + 2, cw - 4, 1, Theme.mix(Theme.LINE, Theme.accentLight, on * 0.8f));
        d.fill(cx + 2, cy + 2, 3, CARD_H - 4, Theme.mix(Theme.LINE, Theme.accent, on));
        d.fill(cx + 9, cy + 7, 22, 22, Theme.BLACK);
        d.fill(cx + 10, cy + 8, 20, 20, Theme.mix(Theme.SIDEBAR, Theme.accentDark, on * 0.55f));
        float size = 16 + 2 * hover;
        d.item(new ItemStack(m.icon), cx + 20 - size / 2, cy + 18 - size / 2, size);
        d.clipped(t(m.name), cx + 36, cy + 8, cw - 54, Theme.mix(Theme.MUTED, Theme.TEXT, 0.4f + 0.6f * Math.max(on, hover)));
        d.clipped(t(m.brief), cx + 36, cy + 19, cw - 42, Theme.MUTED);
        Setting.Key key = m.hotkey();
        if (key != null) Theme.chip(d, key.display(), cx + 36, cy + 31);

        boolean star = hit(cx + cw - 17, baseY + 3, 15, 14, mx, my, () -> m.favorite = !m.favorite);
        d.text(m.favorite ? "★" : "☆", cx + cw - 14, cy + 7, m.favorite || star ? Theme.YELLOW : Theme.LINE);
        hit(cx + cw - 32, baseY + 27, 30, 17, mx, my, () -> m.on = !m.on);
        Theme.toggle(d, cx + cw - 28, cy + 31, on);
    }

    // ---- Settings ----

    private int drawSettings(Draw d, int cy, int top, int height, int mx, int my) {
        Module m = opened;
        if (m == Modules.FRIENDS) return drawFriends(d, cy, top, height, mx, my);
        int sw = settingWidth(), sx = contentX() + Math.round(24 * (1 - Anim.since(pageSince, 0, 190)));
        cy += 2;
        if (m != Modules.GENERAL) {
            button(d, sx, cy, 56, 15, t("‹ Back"), false, mx, my, () -> show(null));
            cy += 21;
        }
        d.fill(sx, cy, 28, 28, Theme.BLACK);
        d.fill(sx + 2, cy + 2, 24, 24, Theme.mix(Theme.SIDEBAR, Theme.accentDark, anim.to("on" + m.id, m.on) * 0.55f));
        d.item(new ItemStack(m.icon), sx + 4, cy + 4, 20);
        d.push(sx + 35, cy + 8, 1.4f);
        d.text(t(m.name), 0, 0, Theme.TEXT);
        d.pop();
        if (m != Modules.GENERAL) {
            hit(sx + sw - 30, cy + 4, 30, 20, mx, my, () -> m.on = !m.on);
            Theme.toggle(d, sx + sw - 24, cy + 9, anim.to("on" + m.id, m.on));
        }
        cy += 34;
        for (FormattedCharSequence line : font.split(Component.literal(t(m.description)), sw)) {
            d.text(line, sx, cy, Theme.MUTED);
            cy += 10;
        }
        cy += 7;
        for (Setting<?> s : m.settings) {
            if (s == Modules.HUE && !Modules.COLOR.value.equals("Custom")) continue;
            cy = drawSetting(d, s, sx, cy, sw, top, height, mx, my) + 4;
        }
        if (m == Modules.COMMANDS) cy = drawCommands(d, sx, cy, sw, mx, my);
        if (m == Modules.PLAYERS) {
            button(d, sx, cy, sw, 18, t("Open player list"), false, mx, my, () -> Compat.open(new PlayersScreen()));
            cy += 22;
        }
        if (m == Modules.WALLET) {
            button(d, sx, cy, sw, 18, t("Reset session"), false, mx, my, Wallet::resetSession);
            cy += 22;
        }
        if (m == Modules.GENERAL) {
            d.fill(sx, cy, sw, 24, Theme.BLACK);
            d.fill(sx + 1, cy + 1, sw - 2, 22, Theme.CARD);
            String action = Updater.action();
            d.clipped(Updater.text(), sx + 7, cy + 7, sw - (action == null ? 14 : 86), Theme.TEXT);
            Updater.bar(d, sx + 7, cy + 18, sw - 14);
            if (action != null) button(d, sx + sw - 74, cy + 3, 71, 18, action, false, mx, my, Updater::act);
            cy += 28;
        }
        if (m == Modules.GENERAL) cy = drawOwnProfiles(d, sx, drawProfiles(d, sx, cy, sw, mx, my), sw, top, height, mx, my);
        return cy;
    }

    /** One row per command: send it right away or open the chat. */
    private int drawCommands(Draw d, int sx, int cy, int sw, int mx, int my) {
        Setting.Text list = Modules.COMMANDS_LIST;
        List<String> commands = CommandList.parse(list.value);
        for (int i = 0; i < Math.min(commands.size(), CommandList.MAX); i++) {
            int index = i;
            boolean asks = CommandList.asks(commands.get(i));
            d.fill(sx, cy, sw, 20, Theme.BLACK);
            d.fill(sx + 1, cy + 1, sw - 2, 18, Theme.CARD);
            d.clipped("/" + CommandList.plain(commands.get(i)), sx + 7, cy + 6, sw / 2 - 12, Theme.TEXT);
            button(d, sx + sw / 2, cy + 2, sw / 2 - 2, 16, asks ? t("Open chat") : t("Send right away"), !asks, mx, my,
                    () -> boxes.get(list).setValue(CommandList.toggle(list.value, index)));
            cy += 22;
        }
        return cy;
    }

    /** Own page instead of plain settings: search field, tabs and cards with heads. */
    private int drawFriends(Draw d, int cy, int top, int height, int mx, int my) {
        Circle c = Friends.circle();
        int fx = contentX(), fw = contentWidth();
        cy += 2;
        d.push(fx, cy + 2, 1.4f);
        d.text(t("Friends"), 0, 0, Theme.TEXT);
        d.pop();
        long online = c.friends().stream().filter(Circle.Friend::online).count();
        String problem = Friends.problem();
        int tx = fx + Math.round(font.width(t("Friends")) * 1.4f) + 8;
        d.clipped(problem != null ? problem : t("%s online", online), tx, cy + 5, fx + fw - 30 - tx, problem != null ? Theme.YELLOW : online > 0 ? Theme.GREEN : Theme.MUTED);
        hit(fx + fw - 30, cy - 2, 30, 18, mx, my, () -> Modules.FRIENDS.on = !Modules.FRIENDS.on);
        Theme.toggle(d, fx + fw - 24, cy + 3, anim.to("onfriends", Modules.FRIENDS.on));
        cy += 19;
        if (Friends.asks()) {
            d.centered(t("Friends need our server"), fx + fw / 2, cy + 26, Theme.TEXT);
            button(d, fx + fw / 2 - 70, cy + 42, 140, 18, t("Read and decide"), true, mx, my, () -> Compat.open(new ConsentScreen(friends())));
            return cy + 60;
        }

        frameField(d, fx, cy, fw, getFocused() == friendName);
        placeBox(friendName, fx + 5, cy, top, height);
        cy += 20;

        String q = friendName.getValue().strip().toLowerCase(Locale.ROOT);
        int tw = (fw - 18 - 9) / 3;
        boolean wide = tw >= 70; // Otherwise there is no space for the numbers.
        String[] tabs = {t("Friends") + count(wide, c.friends().size()), t("Requests") + count(wide, c.incoming().size()), t("Players") + count(wide, c.users().size()), "⚙"};
        for (int i = 0; i < tabs.length; i++) {
            int tab = i;
            button(d, fx + i * (tw + 3), cy, i == 3 ? fw - 3 * (tw + 3) : tw, 17, tabs[i], q.isEmpty() && friendTab == i, mx, my, () -> {
                friendTab = tab;
                friendName.setValue("");
                scroll = scrollShown = 0;
                pageSince = System.currentTimeMillis();
            });
        }
        cy += 22;

        if (q.isEmpty() && friendTab == 3) {
            for (FormattedCharSequence line : font.split(Component.literal(t(Modules.FRIENDS.description)), fw)) {
                d.text(line, fx, cy, Theme.MUTED);
                cy += 10;
            }
            cy += 6;
            for (Setting<?> s : Modules.FRIENDS.settings) cy = drawSetting(d, s, fx, cy, fw, top, height, mx, my) + 4;
            int half = (fw - 3) / 2;
            button(d, fx, cy, half, 18, t("Privacy policy"), false, mx, my, () -> ConsentScreen.privacy(this));
            button(d, fx + half + 3, cy, half, 18, t("Delete my data"), false, mx, my, () -> {
                if (Market.confirmed("friend data", t("Delete your friends, messages and name from the server? Click again."))) Friends.deleteData();
            });
            return cy + 22;
        }

        List<String> friends = c.friends().stream().sorted(Comparator.comparing((Circle.Friend f) -> !Config.pinned.contains(f.name().toLowerCase(Locale.ROOT)))
                .thenComparing(f -> !f.online())).map(Circle.Friend::name).toList();
        Set<String> names = new LinkedHashSet<>();
        if (!q.isEmpty() || friendTab == 1) names.addAll(c.incoming());
        if (!q.isEmpty() || friendTab == 0) names.addAll(friends);
        if (!q.isEmpty() || friendTab == 1) names.addAll(c.outgoing());
        if (!q.isEmpty() || friendTab == 2) names.addAll(c.users());
        names.removeIf(n -> !n.toLowerCase(Locale.ROOT).contains(q));

        String typed = friendName.getValue().strip();
        if (typed.matches("\\w{3,16}") && names.stream().noneMatch(typed::equalsIgnoreCase)) {
            button(d, fx, cy, fw, 20, t("Send a request to %s", typed), true, mx, my, this::sendRequest);
            cy += 25;
        }
        if (names.isEmpty()) {
            if (!q.isEmpty()) return cy;
            d.centered(friendTab == 0 ? t("Nobody here yet") : friendTab == 1 ? t("No open requests") : t("Nobody is online with the mod"), fx + fw / 2, cy + 26, Theme.TEXT);
            d.centered(t("Type a name above to add someone"), fx + fw / 2, cy + 39, Theme.MUTED);
            return cy + 50;
        }
        int columns = fw >= 270 ? 2 : 1, cw = (fw - GAP * (columns - 1)) / columns, i = 0;
        for (String name : names) {
            int slide = Math.round(14 * (1 - Anim.since(pageSince, Math.min(i, 12) * 25, 190)));
            person(d, c, name, fx + i % columns * (cw + GAP), cy + i / columns * 36 + slide, cw, mx, my);
            i++;
        }
        return cy + (names.size() + columns - 1) / columns * 36;
    }

    private static String count(boolean wide, int n) {
        return wide && n > 0 ? " " + n : "";
    }

    private void sendRequest() {
        Friends.add(friendName.getValue().strip());
        friendName.setValue("");
        friendTab = 1;
    }

    /** The buttons depend on how we know this player. */
    private void person(Draw d, Circle c, String name, int px, int py, int pw, int mx, int my) {
        boolean friend = Friends.isFriend(name), incoming = c.incoming().contains(name), outgoing = c.outgoing().contains(name);
        boolean online = Friends.hasMod(name), self = name.equalsIgnoreCase(minecraft.getUser().getName());
        float hover = anim.to("person" + name, hit(px, py, pw, 31, mx, my, () -> {
            if (friend) Compat.open(new FriendScreen(name));
        }));
        d.fill(px, py, pw, 31, Theme.BLACK);
        d.fill(px + 1, py + 1, pw - 2, 29, Theme.mix(Theme.CARD, Theme.HOVER, hover));
        d.fill(px + 1, py + 1, 2, 29, incoming ? Theme.YELLOW : friend && online ? Theme.GREEN : Theme.LINE);
        d.fill(px + 6, py + 4, 23, 23, Theme.BLACK);
        d.head(c.ids().get(name), px + 7, py + 5, 21);
        if (!online) d.fill(px + 7, py + 5, 21, 21, 0x90100B14);
        d.fill(px + 24, py + 22, 7, 7, Theme.BLACK);
        d.fill(px + 25, py + 23, 5, 5, !online ? Theme.MUTED : friend && c.friend(name).busy() ? Theme.YELLOW : Theme.GREEN);

        int right = px + pw - 5;
        if (!self) {
            if (incoming || outgoing) {
                right -= 16;
                button(d, right, py + 7, 16, 17, "x", false, mx, my, () -> Friends.remove(name));
            }
            if (friend) {
                int unread = Friends.unread(name);
                right -= unread > 0 ? 26 : 16;
                button(d, right, py + 7, unread > 0 ? 26 : 16, 17, "✉" + (unread > 0 ? " " + Math.min(99, unread) : ""), unread > 0, mx, my, () -> Compat.open(new FriendScreen(name)));
                if (online) {
                    right -= 27;
                    button(d, right, py + 7, 25, 17, "TPA", false, mx, my, () -> Compat.open(new ChatScreen("/tpa " + name, false)));
                }
            } else if (incoming) {
                right -= 18;
                button(d, right, py + 7, 16, 17, "✔", true, mx, my, () -> Friends.add(name));
            } else if (!friend && !outgoing) {
                right -= 16;
                button(d, right, py + 7, 16, 17, "+", false, mx, my, () -> Friends.add(name));
            }
        }
        int nx = px + 36, nw = right - nx - 3;
        boolean pinned = friend && Config.pinned.contains(name.toLowerCase(Locale.ROOT));
        if (pinned) d.text("★", nx, py + 6, Theme.YELLOW);
        d.clipped(name, nx + (pinned ? 10 : 0), py + 6, nw - (pinned ? 10 : 0), Theme.TEXT);
        Circle.Friend f = c.friend(name);
        d.clipped(self ? t("You") : incoming ? t("Wants to be your friend") : outgoing ? t("Request sent") : friend ? FriendScreen.state(f, true) : t("Has the mod"),
                nx, py + 17, nw, incoming ? Theme.YELLOW : friend && online ? Theme.GREEN : Theme.MUTED);
    }

    private int drawProfiles(Draw d, int sx, int cy, int sw, int mx, int my) {
        cy += 4;
        d.text(t("Profiles"), sx, cy, Theme.accentLight);
        d.clipped(t("turn matching modules on, the rest off"), sx + font.width(t("Profiles")) + 6, cy, sw - font.width(t("Profiles")) - 6, Theme.MUTED);
        cy += 13;
        int pw = (sw - GAP) / 2;
        for (int i = 0; i < Modules.PROFILES.size(); i++) {
            Modules.Profile p = Modules.PROFILES.get(i);
            int px = sx + i % 2 * (pw + GAP), py = cy + i / 2 * 26;
            float hover = anim.to("profile" + p.name(), hit(px, py, pw, 22, mx, my, p::apply));
            Theme.button(d, px, py, pw, 22, t(p.name()), hover, p.active() ? 1 : 0);
            d.item(new ItemStack(p.icon()), px + 5, py + 4, 14);
        }
        return cy + (Modules.PROFILES.size() + 1) / 2 * 26;
    }

    private int drawOwnProfiles(Draw d, int sx, int cy, int sw, int top, int height, int mx, int my) {
        cy += 4;
        d.text(t("My profiles"), sx, cy, Theme.accentLight);
        d.clipped(t("with all settings"), sx + font.width(t("My profiles")) + 6, cy, sw - font.width(t("My profiles")) - 6, Theme.MUTED);
        cy += 13;
        JsonObject now = Config.profiles.isEmpty() ? null : Config.snapshot();
        for (Config.Profile p : List.copyOf(Config.profiles)) {
            int nw = sw - 120;
            button(d, sx, cy, nw, 18, p.name, p.modules.equals(now), mx, my, () -> {
                Config.apply(p);
                Toasts.info(t("Profile loaded: %s", p.name));
            });
            button(d, sx + nw + 2, cy, 18, 18, "✎", renaming == p, mx, my, () -> {
                renaming = renaming == p ? null : p;
                profileName.setValue(renaming == null ? "" : p.name);
                setFocused(profileName);
            });
            button(d, sx + nw + 22, cy, 42, 18, "Update", false, mx, my, () -> {
                if (!Market.confirmed("update" + p.name, t("Overwrite \"%s\" with the current settings? Click again.", p.name))) return;
                p.modules = Config.snapshot();
                Config.save();
                Toasts.info(t("Saved: %s", p.name));
            });
            button(d, sx + nw + 66, cy, 36, 18, t("Share"), false, mx, my, () -> {
                minecraft.keyboardHandler.setClipboard(Config.export(p));
                Toasts.info(t("Code copied, just send it to your friends"));
            });
            button(d, sx + nw + 104, cy, 16, 18, "x", false, mx, my, () -> {
                if (!Market.confirmed("delete" + p.name, t("Delete \"%s\"? Click again.", p.name))) return;
                Config.profiles.remove(p);
                if (renaming == p) renaming = null;
                Config.save();
            });
            cy += 21;
        }
        frameField(d, sx, cy + 1, sw - 82, getFocused() == profileName);
        placeBox(profileName, sx + 5, cy + 1, top, height);
        button(d, sx + sw - 80, cy, 80, 18, renaming == null ? t("Save") : t("Rename"), false, mx, my, () -> {
            String name = profileName.getValue().strip();
            if (renaming != null) {
                if (!name.isEmpty() && !name.equals(renaming.name)) renaming.name = Config.profileName(name);
                renaming = null;
            } else {
                Config.Profile p = new Config.Profile();
                p.name = Config.profileName(name);
                p.modules = Config.snapshot();
                Config.profiles.add(p);
            }
            profileName.setValue("");
            Config.save();
        });
        cy += 21;
        button(d, sx, cy, sw, 18, t("Paste a friend's code"), false, mx, my, () -> {
            Config.Profile p = Config.importProfile(minecraft.keyboardHandler.getClipboard());
            if (p == null) {
                Toasts.info(t("No profile code in the clipboard"));
                return;
            }
            Config.profiles.add(p);
            Config.save();
            Toasts.info(t("Added: %s. Click to load it.", p.name));
        });
        return cy + 22;
    }

    /** The game draws the text field itself and does not know about the scroll area. */
    private static void placeBox(EditBox box, int bx, int frameY, int top, int height) {
        box.setVisible(frameY >= top && frameY + 16 <= top + height);
        box.setX(bx);
        box.setY(frameY + 4);
    }

    private int drawSetting(Draw d, Setting<?> setting, int sx, int cy, int sw, int top, int height, int mx, int my) {
        int rowH = setting instanceof Setting.Text ? 36 : setting instanceof Setting.Num ? 28 : 20;
        d.fill(sx, cy, sw, rowH, Theme.BLACK);
        d.fill(sx + 1, cy + 1, sw - 2, rowH - 2, Theme.CARD);
        switch (setting) {
            case Setting.Bool b -> {
                hit(sx, cy, sw, rowH, mx, my, () -> b.value = !b.value);
                d.clipped(t(b.name), sx + 7, cy + 6, sw - 42, Theme.TEXT);
                Theme.toggle(d, sx + sw - 28, cy + 5, anim.to(b, b.value));
            }
            case Setting.Num n -> {
                int vw = font.width(n.display()), bar = sw - 14;
                d.clipped(t(n.name), sx + 7, cy + 5, bar - vw - 4, Theme.TEXT);
                d.text(n.display(), sx + sw - vw - 7, cy + 5, Theme.accentLight);
                boolean over = slider(sx + 7, cy + 14, bar, 12, mx, my, f -> n.set(n.min + f * (n.max - n.min)));
                int pos = (int) Math.round(anim.to(n, (n.value - n.min) / (n.max - n.min) * (bar - 6), 0.3));
                d.fill(sx + 7, cy + 18, bar, 4, Theme.BLACK);
                d.fill(sx + 7, cy + 19, pos, 2, Theme.accent);
                d.fill(sx + 7 + pos, cy + 15, 6, 10, Theme.mix(Theme.accent, 0xFFFFFFFF, anim.to("drag" + n.id, over) * 0.4f));
            }
            case Setting.Choice c -> {
                d.clipped(t(c.name), sx + 7, cy + 6, sw / 2 - 12, Theme.TEXT);
                button(d, sx + sw / 2, cy + 2, sw / 2 - 2, 16, t(c.value), false, mx, my, () -> {
                    c.next();
                    if (c != Modules.LANGUAGE) return;
                    Lang.update();
                    rebuildWidgets(); // The text fields keep their hints otherwise.
                });
            }
            case Setting.Key k -> {
                d.clipped(t(k.name), sx + 7, cy + 6, sw / 2 - 12, Theme.TEXT);
                button(d, sx + sw / 2, cy + 2, sw / 2 - 2, 16, binding == k ? t("Press a key…") : k.display(), binding == k, mx, my, () -> binding = k);
            }
            case Setting.Text t -> {
                d.clipped(t(t.name), sx + 7, cy + 5, sw - 14, Theme.TEXT);
                EditBox box = boxes.get(t);
                frameField(d, sx + 6, cy + 16, sw - 12, box != null && getFocused() == box);
                if (box != null) placeBox(box, sx + 11, cy + 16, top, height);
            }
            default -> { }
        }
        return cy + rowH;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (binding != null) {
            InputConstants.Key key = InputConstants.getKey(e);
            // Wait after CTRL alone, it becomes a combination.
            if (key.getName().endsWith("control")) return true;
            // Without a menu key the button in the pause menu remains.
            binding.value = e.key() == InputConstants.KEY_ESCAPE ? Setting.Key.NONE : (e.hasControlDown() ? "ctrl+" : "") + key.getName();
            binding = null;
            return true;
        }
        if (e.key() == InputConstants.KEY_RETURN && friendName != null && getFocused() == friendName && !friendName.getValue().isBlank()) {
            sendRequest();
            return true;
        }
        if (e.key() == InputConstants.KEY_ESCAPE && opened != null) {
            show(null);
            return true;
        }
        if (!(getFocused() instanceof EditBox) && Keys.matches(Modules.MENU_KEY, e)) {
            onClose();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.clamp(scroll - dy * 26, 0, scrollMax);
        return true;
    }

    @Override
    public void removed() {
        opened = null; // Start with the cards again next time.
        Config.save();
    }
}
