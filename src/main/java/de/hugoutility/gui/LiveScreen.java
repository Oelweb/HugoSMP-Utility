package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.feature.ItemPrices;
import de.hugoutility.feature.Live;
import de.hugoutility.feature.Sharing;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

/** The current page of /ah or /order as a clear list. */
public final class LiveScreen extends BaseScreen {
    private static final int ROW = 26, FULL = 92;
    private final boolean first = !Live.open();
    private EditBox searchBox;
    /** Offer shown next to the list in the new design. */
    private Object selected = Live.target() == null ? null : Live.target().id();
    /** What is still possible on the shown item, looked up once per item. */
    private ItemStack maxedOf;
    private List<ItemPrices.Content> inside = List.of();
    private EnchantMatch.Maxed maxed = EnchantMatch.Maxed.NONE;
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
        searchBox = input(t("Search item…"));
        searchBox.setValue(Live.query);
        searchBox.setResponder(s -> Live.query = s.strip());
        if (first) setFocused(searchBox);
    }

    private void ask() {
        scroll = 0;
        Live.ask();
    }

    private void goTo(Live.Offer offer) {
        scroll = 0;
        Live.goTo(offer);
    }

    private void turn(int direction) {
        scroll = 0;
        Live.turn(direction);
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        List<Live.Offer> offers = Live.offers();
        if (Theme.modern()) {
            drawModern(d, offers, mx, my);
            return;
        }
        int lx = x + 8, lw = w - 16;
        Theme.window(d, x, y, w, h);
        Theme.logo(d, lx - 1, y + 7, 20);
        int tab = (lw - 24 - 6 - 60) / 2;
        button(d, lx + 24, y + 9, tab, 16, t("Live auctions"), !Live.orders, mx, my, () -> mode(false));
        button(d, lx + 27 + tab, y + 9, tab, 16, t("Live orders"), Live.orders, mx, my, () -> mode(true));
        button(d, lx + lw - 60, y + 9, 60, 16, t("Market"), false, mx, my, this::market);
        drawStatus(d, offers, lx, y + 30, lw, mx, my);
        place(d, searchBox, lx, y + 42, lw - 76 - FULL);
        if (!Live.checking()) button(d, lx + lw - 73 - FULL, y + 42, FULL, 16, t("Best enchanted"), Live.enchanted(), mx, my, this::enchanted);
        button(d, lx + lw - 70, y + 42, 70, 16, t("Search"), true, mx, my, this::ask);

        int top = y + 63, right = lx + lw - 6, priceWidth = 66, middle = Live.orders ? 0 : 56;
        if (!offers.isEmpty()) {
            d.text(t("Item"), lx + 29, top, Theme.MUTED);
            if (!Live.orders) right(d, t("vs. usual"), right - priceWidth, top, Theme.MUTED);
            right(d, Live.orders ? t("They pay") : t("Each"), right, top, Theme.MUTED);
        }
        drawRows(d, offers, lx, top + 11, lw, y + h - 37 - top, false, mx, my);

        int bw = (lw - 9) / 4, by = y + h - 22;
        if (Live.checking()) {
            String next = Live.upcoming();
            button(d, lx + 2 * (bw + 3), by, 2 * bw + 3, 16, next == null ? t("Done") : t("Next: %s", next), true, mx, my, next == null ? this::onClose : this::next);
        }
        if (!Live.loaded()) return;
        button(d, lx, by, bw, 16, t("Refresh"), false, mx, my, this::ask);
        if (Live.open()) button(d, lx + bw + 3, by, bw, 16, t("Original"), false, mx, my, () -> Live.show(null));
        if (Live.checking()) return;
        if (Live.canTurn(-1)) button(d, lx + 2 * (bw + 3), by, bw, 16, "< " + t("Page"), false, mx, my, () -> turn(-1));
        if (Live.canTurn(1)) button(d, lx + 3 * (bw + 3), by, bw, 16, t("Page") + " >", false, mx, my, () -> turn(1));
    }

    /** Tabs at the top, search and buttons at the bottom, the list on the left and the clicked offer on the right. */
    private void drawModern(Draw d, List<Live.Offer> offers, int mx, int my) {
        Theme.window(d, x, y, w, h);
        int lx = x + 10, end = x + w - 10, by = y + h - 23, right = buttonLeft(d, end, y + 8, t("Market"), false, mx, my, this::market);
        if (!Live.checking()) right = buttonLeft(d, right, y + 8, t("Best enchanted"), Live.enchanted(), mx, my, this::enchanted);
        tabs(d, x, y, w, right, List.of(t("Auctions"), t("Orders")), Live.orders ? 1 : 0, mx, my, i -> mode(i == 1));

        Live.Offer shown = w < 440 || offers.isEmpty() ? null : offers.stream().filter(o -> o.id().equals(selected)).findFirst().orElse(offers.getFirst());
        int top = y + 38, height = h - 68, lw = shown == null ? w - 20 : w * 9 / 20;
        selected = shown == null ? null : shown.id();
        drawRows(d, offers, lx, top, lw, height - 14, shown != null, mx, my);
        scrollBar(d, lx + lw + 2, top, height - 14, scroll, scrollMax);
        drawStatus(d, offers, lx, top + height - 9, lw, mx, my);
        if (shown != null) {
            d.fill(lx + lw + 7, top, 1, height, Theme.LINE);
            drawOffer(d, shown, lx + lw + 15, end - lx - lw - 15, mx, my);
        }

        int bx = end;
        if (Live.checking()) {
            String next = Live.upcoming();
            bx = buttonLeft(d, bx, by, next == null ? t("Done") : t("Next: %s", next), true, mx, my, next == null ? this::onClose : this::next);
        } else {
            if (Live.canTurn(1)) bx = buttonLeft(d, bx, by, w < 440 ? ">" : t("Page") + " >", false, mx, my, () -> turn(1));
            if (Live.canTurn(-1)) bx = buttonLeft(d, bx, by, w < 440 ? "<" : "< " + t("Page"), false, mx, my, () -> turn(-1));
        }
        if (Live.open() && (w >= 440 || !Live.checking())) bx = buttonLeft(d, bx, by, t("Original"), false, mx, my, () -> Live.show(null));
        bx = buttonLeft(d, bx, by, t("Search"), !Live.loaded(), mx, my, this::ask);
        place(d, searchBox, lx, by, bx - lx);
    }

    /** Price and every enchantment of one offer, also the missing ones. */
    private void drawOffer(Draw d, Live.Offer o, int dx, int dw, int mx, int my) {
        if (o.stack() != maxedOf) {
            maxedOf = o.stack();
            maxed = ItemPrices.maxed(maxedOf, o.key());
            inside = ItemPrices.inside(maxedOf);
        }
        int count = o.stack().getCount(), cy = y + 38, by = y + h - 48;
        d.item(o.stack(), dx, cy, 24);
        d.clipped((count > 1 && !Live.orders ? count + "x " : "") + MarketScreen.plain(o.key(), o.name()), dx + 31, cy + 3, dw - 31, Theme.TEXT);
        boolean started = Live.target() != null && o.id().equals(Live.target().id());
        String about = started ? t("Not here yet, click again") : o.slot() == null ? t("On another page") + times(o) : maxed.full() ? "★ " + t("Fully enchanted") : maxed.total() > 0 ? t("%s of %s at the highest level", maxed.count(), maxed.total()) : amount(o);
        d.clipped(about, dx + 31, cy + 14, dw - 31, o.slot() == null || maxed.full() ? Theme.YELLOW : Theme.MUTED);
        cy += 33;
        boolean stack = stack(o);
        String price = stack ? whole(o) : Money.format(o.unit());
        d.push(dx, cy, 2);
        d.text(price, 0, 0, Live.orders ? Theme.PURPLE : Theme.GREEN);
        d.pop();
        int px = dx + font.width(price) * 2 + 8;
        String each = stack ? t("for all %s", count) : Live.orders ? t("They pay") : t("Each");
        d.clipped(each, px, cy + 5, dx + dw - px, Theme.MUTED);
        cy += 21;
        if (stack) {
            d.clipped(t("%s each", Money.format(o.unit())), dx, cy, dw, Theme.TEXT);
            cy += 12;
        }
        if (o.usual() > 0) {
            String usual = t(inside.isEmpty() ? "Usual price" : "Contents in the AH") + ": " + (stack ? t("%s each", Money.format(o.usual())) : Money.format(o.usual()));
            d.clipped(usual, dx, cy, dw, Theme.MUTED);
            if (!Live.orders) right(d, percent(o), dx + dw, cy, percentColor(o));
        } else {
            d.clipped(t(inside.isEmpty() ? "Too few offers to compare the price" : "No prices known for the contents"), dx, cy, dw, Theme.MUTED);
        }
        cy += 14;
        for (ItemPrices.Content c : inside) {
            if (cy + 12 > by) break;
            String value = c.value() > 0 ? Money.format(c.value()) : "?";
            Theme.row(d, dx, cy, dw, 11, 0);
            right(d, value, dx + dw - 6, cy + 2, c.value() > 0 ? Theme.GREEN : Theme.MUTED);
            d.clipped(c.count() + "x " + MarketScreen.plain(c.key(), c.name()), dx + 6, cy + 2, dw - font.width(value) - 18, Theme.TEXT);
            cy += 12;
        }
        Map<String, Integer> have = EnchantMatch.parse(o.key()), all = new LinkedHashMap<>(have);
        maxed.open().forEach(all::putIfAbsent);
        int row = Math.clamp((by - 4 - cy) / Math.max(1, all.size()), 10, 16);
        for (Map.Entry<String, Integer> e : all.entrySet()) {
            if (cy + row > by) break;
            boolean there = have.containsKey(e.getKey());
            Integer more = maxed.open().get(e.getKey());
            String state = !there ? t("missing") : more != null ? t("up to %s", more) : maxed.total() > 0 ? t("maxed") : "";
            Theme.row(d, dx, cy, dw, row - 2, 0);
            right(d, state, dx + dw - 6, cy + (row - 9) / 2, !there ? Theme.MUTED : more != null ? Theme.YELLOW : Theme.GREEN);
            d.clipped(ItemPrices.enchantmentName(e.getKey()) + (there && e.getValue() > 1 ? " " + e.getValue() : ""), dx + 6, cy + (row - 9) / 2, dw - font.width(state) - 18, there ? Theme.TEXT : Theme.MUTED);
            cy += row;
        }
        // Also when the server closed the page in the meantime.
        if (away(o)) button(d, dx, by, dw, 18, started ? t("Keep looking") : t("Go to the offer"), true, mx, my, () -> goTo(o));
        else button(d, dx, by, dw, 18, Live.orders ? t("Show the order") : t("Show in the AH"), true, mx, my, () -> Live.show(o));
    }

    private static boolean away(Live.Offer o) {
        return o.slot() == null || !Live.open();
    }

    private void drawRows(Draw d, List<Live.Offer> offers, int lx, int ly, int lw, int lh, boolean beside, int mx, int my) {
        int right = lx + lw - 6, priceWidth = 66, middle = Live.orders ? 0 : 56;
        scrollMax = Math.max(0, offers.size() * ROW - lh);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = Math.max(0, shown / ROW); i < offers.size() && i * ROW - shown < lh; i++) {
            Live.Offer o = offers.get(i);
            int ry = ly + i * ROW - shown;
            boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> {
                if (beside) selected = o.id();
                else if (away(o)) goTo(o);
                else Live.show(o);
            });
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("row" + i, hover || beside && o.id().equals(selected)));
            d.item(o.stack(), lx + 6, ry + 3, 18);
            boolean compare = !Live.orders && o.usual() > 0;
            int space = right - priceWidth - middle - lx - 29, count = o.stack().getCount();
            if (beside) {
                String price = stack(o) ? whole(o) : Money.format(o.unit()), percent = compare ? percent(o) : "";
                right(d, price, right, compare ? ry + 3 : ry + 8, Live.orders ? Theme.PURPLE : Theme.GREEN);
                right(d, percent, right, ry + 13, percentColor(o));
                space = right - Math.max(font.width(price), font.width(percent)) - lx - 34;
            } else {
                right(d, Money.format(o.unit()), right, ry + 8, Live.orders ? Theme.PURPLE : Theme.GREEN);
                if (compare) right(d, percent(o), right - priceWidth, ry + 8, percentColor(o));
            }
            d.clipped((count > 1 && !Live.orders ? count + "x " : "") + MarketScreen.plain(o.key(), o.name()), lx + 29, ry + 3, space, Theme.TEXT);
            String maxed = o.maxed().total() == 0 ? "" : (o.maxed().full() ? "★ " + t("full") : t("%s of %s", o.maxed().count(), o.maxed().total())) + " · ";
            d.clipped((o.slot() == null ? "» " : "") + maxed + MarketScreen.variant(o.key(), beside && stack(o) ? t("%s each", Money.format(o.unit())) : amount(o)) + times(o), lx + 29, ry + 13, space, o.maxed().full() ? Theme.YELLOW : Theme.MUTED);
        }
        endClip(d);
        if (!offers.isEmpty()) return;
        boolean searching = Live.searching() || Live.loaded() && Live.age() < 1500;
        d.centered(searching ? t("Searching…") : Live.loaded() ? Live.enchanted() ? t("Nothing well enchanted on this page") : Live.canTurn(1) ? t("Not on this page") : t("Nothing found") : Live.unanswered() ? t("The server opened nothing") : t("What are you looking for?"), lx + lw / 2, ly + 30, Theme.TEXT);
        if (!searching && Live.meant() != null && (Live.loaded() || Live.unanswered())) {
            String text = t("Did you mean %s?", Live.meant());
            int tw = Math.min(lw, font.width(text) + 20);
            button(d, lx + (lw - tw) / 2, ly + 42, tw, 16, text, true, mx, my, () -> {
                searchBox.setValue(Live.meant());
                ask();
            });
        } else if (!searching) d.centered(Live.loaded() && Sharing.lookingUp() ? t("Our bot is searching for the best price…") : Live.loaded() && Live.canTurn(1) ? t("Try the next page") : Live.loaded() || Live.unanswered() ? t("Try another name") : t("Type an item and press Enter"), lx + lw / 2, ly + 42, Theme.MUTED);
    }

    private static boolean stack(Live.Offer o) {
        return !Live.orders && o.stack().getCount() > 1;
    }

    /** What the auction house shows for the stack; $74,990 must not look like $74,985. */
    private static String whole(Live.Offer o) {
        double total = o.unit() * o.stack().getCount();
        return total < 1_000_000 ? String.format(Money.locale, "$%,.0f", total) : Money.format(total);
    }

    /** Nobody shares more than ten equal offers. */
    private static String times(Live.Offer o) {
        return o.times() == 1 ? "" : " · " + t("%s times", o.times() < 10 ? o.times() : "10+");
    }

    private static String amount(Live.Offer o) {
        int count = o.stack().getCount();
        return o.remaining() >= 0 ? t("%,d wanted", o.remaining()) : Live.orders ? "" : count > 1 ? t("%sx for %s", count, Money.format(o.unit() * count)) : t("Single item");
    }

    /** Compared with the usual price. */
    private static String percent(Live.Offer o) {
        long percent = Math.round((o.unit() / o.usual() - 1) * 100);
        return (PriceBook.isDeal(o.unit(), o.usual()) ? "★ " : "") + (percent > 0 ? "+" : "") + percent + " %";
    }

    private static int percentColor(Live.Offer o) {
        return PriceBook.isDeal(o.unit(), o.usual()) ? Theme.YELLOW : o.unit() > o.usual() ? Theme.RED_LIGHT : Theme.GREEN;
    }

    private void drawStatus(Draw d, List<Live.Offer> offers, int lx, int ty, int lw, int mx, int my) {
        if (Live.checking()) d.clipped(t("Price check %s of %s · everything together %s", Live.done(), Live.size(), Live.total()), lx, ty, lw, Theme.GREEN);
        else if (Sharing.off() && (offers.isEmpty() || !Config.sharingAsked)) {
            boolean hover = hit(lx, ty - 2, lw, 12, mx, my, () -> Compat.open(ConsentScreen.prices(this)));
            d.clipped("» " + t("Click to search all pages"), lx, ty, lw, hover ? Theme.TEXT : Theme.YELLOW);
        } else d.clipped(status(offers), lx, ty, lw, Live.otherPage() != 0 || Live.elsewhere() > 0 ? Theme.YELLOW : Theme.MUTED);
    }

    private void market() {
        Live.end();
        Compat.open(new MarketScreen());
    }

    private void enchanted() {
        scroll = 0;
        selected = null;
        Live.toggleEnchanted();
    }

    private void next() {
        scroll = 0;
        Live.next();
        searchBox.setValue(Live.query);
    }

    private void mode(boolean orders) {
        if (Live.orders == orders) return;
        Live.orders = orders;
        ask();
    }

    private static String status(List<Live.Offer> offers) {
        int other = Live.otherPage();
        if (Live.elsewhere() > 0) return t("Best price on all pages: %s", t("%s each", Money.format(Live.elsewhere())));
        if (Live.loaded() && Sharing.lookingUp()) return t("Our bot is searching for the best price…");
        // Worth going back for.
        if (Live.best() > 0 && (other != 0 || Live.enchanted())) {
            String where = other == 0 ? t("on this page") : t("on page %s", other);
            return t(Live.enchanted() ? "Best full one so far: %s" : "Best price so far: %s", t("%s each", Money.format(Live.best()))) + " · " + where;
        }
        List<Live.Offer> here = offers.stream().filter(o -> o.slot() != null).toList();
        if (here.isEmpty()) return Live.orders ? t("What other players pay right now") : t("What is for sale right now");
        long seconds = Live.age() / 1000;
        String age = seconds < 60 ? t("%s s ago", seconds) : t("%s min ago", seconds / 60);
        if (Live.enchanted()) return t("%s of %s on this page are fully enchanted", here.stream().filter(o -> o.maxed().full()).count(), here.size()) + " · " + age;
        String best = t("%s each", Money.format(here.getFirst().unit()));
        return (Live.orders ? t("Best: %s", best) : t("From %s", best)) + " · " + t("%s on this page", here.size()) + " · " + age + " · " + t("click shows it in the original");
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
