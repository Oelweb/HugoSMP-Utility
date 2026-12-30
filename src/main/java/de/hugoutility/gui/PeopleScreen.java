package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.feature.Builds;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Together;
import de.hugoutility.logic.Circle;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;

/** Friends, requests and players with the mod as a list: for the menu and next to a conversation. */
abstract class PeopleScreen extends BaseScreen {
    private static final int GAP = 6;
    /** Friends, requests, players, settings. */
    protected static int friendTab;
    /** Searches the list and adds players. */
    protected EditBox friendName;
    protected long pageSince = System.currentTimeMillis();

    protected PeopleScreen(String title) {
        super(title);
    }

    protected void talk(String name) {
        Compat.open(new FriendScreen(name));
    }

    /** Is the conversation with this player open next to the list? */
    protected boolean talking(String name) {
        return false;
    }

    /** Returns where the list ends. */
    protected int people(Draw d, Circle c, int fx, int cy, int fw, int mx, int my) {
        String q = friendName.getValue().strip().toLowerCase(Locale.ROOT);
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
            d.centered(t("Type a name to add someone"), fx + fw / 2, cy + 39, Theme.MUTED);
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

    protected void sendRequest() {
        Friends.add(friendName.getValue().strip());
        friendName.setValue("");
        friendTab = 1;
    }

    /** The buttons depend on how we know this player. */
    private void person(Draw d, Circle c, String name, int px, int py, int pw, int mx, int my) {
        boolean friend = Friends.isFriend(name), incoming = c.incoming().contains(name), outgoing = c.outgoing().contains(name);
        boolean online = Friends.hasMod(name), self = name.equalsIgnoreCase(minecraft.getUser().getName());
        boolean talking = talking(name);
        float hover = anim.to("person" + name, hit(px, py, pw, 31, mx, my, () -> {
            if (friend) talk(name);
        }) || talking);
        Theme.row(d, px, py, pw, 31, hover);
        d.fill(px + (Theme.modern() ? 0 : 1), py + (Theme.modern() ? 0 : 1), 2, Theme.modern() ? 31 : 29, incoming ? Theme.YELLOW : friend && online ? Theme.GREEN : Theme.LINE);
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
            if (friend && !talking) {
                int unread = Friends.unread(name);
                right -= unread > 0 ? 26 : 16;
                button(d, right, py + 7, unread > 0 ? 26 : 16, 17, "✉" + (unread > 0 ? " " + Math.min(99, unread) : ""), unread > 0, mx, my, () -> talk(name));
                if (online) {
                    right -= 27;
                    button(d, right, py + 7, 25, 17, "TPA", false, mx, my, () -> Compat.open(new ChatScreen("/tpa " + name, false)));
                }
                // One click builds together.
                if (Together.invite(name) != null || Builds.active() != null && !Builds.placing()) {
                    right -= 18;
                    button(d, right, py + 7, 16, 17, "⛏", Together.invite(name) != null || Together.mate(name) != null, mx, my, () -> BlueprintScreen.click(Builds.active(), name));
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
}
