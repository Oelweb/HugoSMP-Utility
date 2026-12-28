package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.feature.Live;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** The current page of /ah or /order as a clear list. */
public final class LiveScreen extends BaseScreen {
    private static final int ROW = 26, FULL = 92;
    private final boolean first = !Live.open();
    private EditBox searchBox;
    private int x, y, w, h, scroll, scrollMax;

    public LiveScreen() {
        super("HugoUtility live");
        if (first) Live.end(); // Offers of a page that is gone would be out of date.
    }

    @Override
    protected boolean popIn() {
        return first; // Not again for every page.
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 500);
        h = Math.min(height - 16, 290);
        x = (width - w) / 2;
        y = (height - h) / 2;
        searchBox = addRenderableWidget(new EditBox(font, x + 9, y + 43, w - 18 - 74 - FULL - 3, 14, Component.literal("Search")));
        searchBox.setHint(Component.literal(t("Search item…")));
        searchBox.setValue(Live.query);
        searchBox.setResponder(s -> Live.query = s.strip());
        if (first) setFocused(searchBox);
    }

    private void ask() {
        scroll = 0;
        Live.ask();
    }

    private void turn(int direction) {
        scroll = 0;
        Live.turn(direction);
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        List<Live.Offer> offers = Live.offers();
        int lx = x + 8, lw = w - 16;
        Theme.window(d, x, y, w, h);
        Theme.logo(d, lx - 1, y + 7, 20);
        int tab = (lw - 24 - 6 - 60) / 2;
        button(d, lx + 24, y + 9, tab, 16, t("Live auctions"), !Live.orders, mx, my, () -> mode(false));
        button(d, lx + 27 + tab, y + 9, tab, 16, t("Live orders"), Live.orders, mx, my, () -> mode(true));
        button(d, lx + lw - 60, y + 9, 60, 16, t("Market"), false, mx, my, () -> {
            Live.end();
            Compat.open(new MarketScreen());
        });
        if (Live.checking()) d.clipped(t("Price check %s of %s · everything together %s", Live.done(), Live.size(), Live.total()), lx, y + 30, lw, Theme.GREEN);
        else d.clipped(status(offers), lx, y + 30, lw, Live.otherPage() != 0 ? Theme.YELLOW : Theme.MUTED);
        if (!Live.checking()) button(d, lx + lw - 73 - FULL, y + 42, FULL, 16, t("Best enchanted"), Live.enchanted(), mx, my, () -> {
            scroll = 0;
            Live.toggleEnchanted();
        });
        button(d, lx + lw - 70, y + 42, 70, 16, t("Search"), true, mx, my, this::ask);

        int top = y + 63, right = lx + lw - 6, priceWidth = 66, middle = Live.orders ? 0 : 56;
        if (!offers.isEmpty()) {
            d.text(t("Item"), lx + 29, top, Theme.MUTED);
            if (!Live.orders) right(d, t("vs. usual"), right - priceWidth, top, Theme.MUTED);
            right(d, Live.orders ? t("They pay") : t("Each"), right, top, Theme.MUTED);
        }
        int ly = top + 11, lh = y + h - 26 - ly;
        scrollMax = Math.max(0, offers.size() * ROW - lh);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = Math.max(0, shown / ROW); i < offers.size() && i * ROW - shown < lh; i++) {
            Live.Offer o = offers.get(i);
            int ry = ly + i * ROW - shown;
            float glow = anim.to("row" + i, hit(lx, ry, lw, ROW - 1, mx, my, () -> Live.show(o)));
            d.fill(lx, ry, lw, ROW - 2, Theme.BLACK);
            d.fill(lx + 1, ry + 1, lw - 2, ROW - 4, Theme.mix(Theme.CARD, Theme.HOVER, glow));
            d.item(o.stack(), lx + 6, ry + 3, 18);
            right(d, Money.format(o.unit()), right, ry + 8, Live.orders ? Theme.PURPLE : Theme.GREEN);
            if (!Live.orders && o.usual() > 0) {
                long percent = Math.round((o.unit() / o.usual() - 1) * 100);
                boolean deal = PriceBook.isDeal(o.unit(), o.usual());
                right(d, (deal ? "★ " : "") + (percent > 0 ? "+" : "") + percent + " %", right - priceWidth, ry + 8,
                        deal ? Theme.YELLOW : percent > 0 ? Theme.RED_LIGHT : Theme.GREEN);
            }
            int space = right - priceWidth - middle - lx - 29, count = o.stack().getCount();
            String amount = o.remaining() >= 0 ? t("%,d wanted", o.remaining()) : Live.orders ? "" : count > 1 ? t("%sx for %s", count, Money.format(o.unit() * count)) : t("Single item");
            d.clipped((count > 1 && !Live.orders ? count + "x " : "") + MarketScreen.plain(o.key(), o.name()), lx + 29, ry + 3, space, Theme.TEXT);
            String maxed = o.maxed().total() == 0 ? "" : (o.maxed().full() ? "★ " + t("full") : t("%s of %s", o.maxed().count(), o.maxed().total())) + " · ";
            d.clipped(maxed + MarketScreen.variant(o.key(), amount), lx + 29, ry + 13, space, o.maxed().full() ? Theme.YELLOW : Theme.MUTED);
        }
        endClip(d);
        if (offers.isEmpty()) {
            boolean searching = Live.searching() || Live.loaded() && Live.age() < 1500;
            d.centered(searching ? t("Searching…") : Live.loaded() ? Live.enchanted() ? t("Nothing well enchanted on this page") : t("Nothing found") : Live.unanswered() ? t("The server opened nothing") : t("What are you looking for?"), lx + lw / 2, ly + 30, Theme.TEXT);
            if (!searching) d.centered(Live.loaded() && Live.canTurn(1) ? t("Try the next page") : Live.loaded() || Live.unanswered() ? t("Try another name") : t("Type an item and press Enter"), lx + lw / 2, ly + 42, Theme.MUTED);
        }

        int bw = (lw - 9) / 4, by = y + h - 22;
        if (Live.checking()) {
            String next = Live.upcoming();
            button(d, lx + 2 * (bw + 3), by, 2 * bw + 3, 16, next == null ? t("Done") : t("Next: %s", next), true, mx, my, next == null ? this::onClose : () -> {
                scroll = 0;
                Live.next();
                searchBox.setValue(Live.query);
            });
        }
        if (!Live.loaded()) return;
        button(d, lx, by, bw, 16, t("Refresh"), false, mx, my, this::ask);
        if (Live.open()) button(d, lx + bw + 3, by, bw, 16, t("Original"), false, mx, my, () -> Live.show(null));
        if (Live.checking()) return;
        if (Live.canTurn(-1)) button(d, lx + 2 * (bw + 3), by, bw, 16, "< " + t("Page"), false, mx, my, () -> turn(-1));
        if (Live.canTurn(1)) button(d, lx + 3 * (bw + 3), by, bw, 16, t("Page") + " >", false, mx, my, () -> turn(1));
    }

    private void mode(boolean orders) {
        if (Live.orders == orders) return;
        Live.orders = orders;
        ask();
    }

    private static String status(List<Live.Offer> offers) {
        int other = Live.otherPage();
        // Worth going back for.
        if (Live.best() > 0 && (other != 0 || Live.enchanted())) {
            String where = other == 0 ? t("on this page") : t("on page %s", other);
            return t(Live.enchanted() ? "Best full one so far: %s" : "Best price so far: %s", Money.format(Live.best())) + " · " + where;
        }
        if (offers.isEmpty()) return Live.orders ? t("What other players pay right now") : t("What is for sale right now");
        long seconds = Live.age() / 1000;
        String age = seconds < 60 ? t("%s s ago", seconds) : t("%s min ago", seconds / 60);
        if (Live.enchanted()) return t("%s of %s on this page are fully enchanted", offers.stream().filter(o -> o.maxed().full()).count(), offers.size()) + " · " + age;
        String best = Money.format(offers.getFirst().unit());
        return (Live.orders ? t("Best: %s", best) : t("From %s", best)) + " · " + t("%s on this page", offers.size()) + " · " + age + " · " + t("click shows it in the original");
    }

    private void right(Draw d, String s, int right, int ty, int color) {
        d.text(s, right - font.width(s), ty, color);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER) {
            ask();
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
    public void onClose() {
        Live.end();
        super.onClose();
    }
}
