package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Copy;
import de.hugoutility.feature.ItemPrices;
import de.hugoutility.feature.Live;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Sharing;
import de.hugoutility.feature.Shopping;
import de.hugoutility.feature.Toasts;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.PriceRule;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Live auction house, orders, flips, price alerts and shopping list from the recorded prices. */
public final class MarketScreen extends BaseScreen {
    private enum Tab {
        AH("Auctions", "The cheapest offers you have seen in /ah", "Trend", "Cheapest"),
        ORDERS("Orders", "What other players pay you for items", "", "They pay"),
        FLIPS("Flips", "Buy cheap in the AH, sell to an order", "", "Profit"),
        ALERTS("Alerts", "You get a ping when an item fits", "Status", "Price now"),
        WANTS("List", "What you still want to buy", "", "Cost");

        /** Name, what the tab is for, and the headings of the two right columns (empty = no middle column). */
        final String title, hint, middle, right;

        Tab(String title, String hint, String middle, String right) {
            this.title = title;
            this.hint = hint;
            this.middle = middle;
            this.right = right;
        }
    }

    private enum Sort {
        NEWEST("Newest"), CHEAP("Cheapest"), EXPENSIVE("Priciest"), NAME("Name");

        final String title;

        Sort(String title) {
            this.title = title;
        }
    }

    /** One thing at a time: the list, or one page about the clicked item. */
    private enum Page { LIST, ITEM, ALERT, PICK, WANT }

    private record Line(String key, String name, ItemStack icon, String left, String right, int color, double price, long seen, double trend, boolean deal, Config.Alert alert) {
        Line(String key, String name, ItemStack icon, String left, String right, int color, double price, long seen, double trend, boolean deal) {
            this(key, name, icon, left, right, color, price, seen, trend, deal, null);
        }
    }

    private static final int ROW = 26, PRICE = 66, CATALOG_MAX = 40;
    private static Tab tab = Tab.AH;
    private static Sort sort = Sort.NEWEST;
    private static String query = "", priceQuery = "";
    private static PriceRule filterRule = PriceRule.BELOW, alertRule = PriceRule.BELOW;
    private static String sound = Toasts.SOUNDS.getFirst();
    private static boolean jokes = true;
    private long fitting;
    private static final List<PriceRule> CHOICES = List.of(PriceRule.ANY, PriceRule.BELOW, PriceRule.ABOVE, PriceRule.ABOUT);

    private List<Line> lines = List.of();
    private long builtAt;
    private Page page = Page.LIST;
    private String selected;
    /** The row with the price filter below the search. */
    private boolean filtering = !priceQuery.isBlank();
    private final Map<String, String> catalog = ItemPrices.catalog();
    private double missingCost;
    /** Alert shown in the form, null for a new one. */
    private Config.Alert editing;
    /** Wanted enchantments in the form and what the selected item can have. */
    private Map<String, Integer> enchantments = new TreeMap<>();
    private EnchantMatch match = EnchantMatch.AT_LEAST;
    private List<ItemPrices.Enchantment> possible = List.of();
    private EditBox searchBox, alertBox, priceBox, amountBox;
    private String message = "";
    private long pageSince = System.currentTimeMillis();
    /** Where the page about an item is drawn: the whole window, or next to the list. */
    private int px, py, pw, from, bottom;
    private int x, y, w, h, scroll, scrollMax, pickScroll, pickMax;

    public MarketScreen() {
        super("HugoUtility market");
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 500);
        h = Math.min(height - 16, 290);
        x = (width - w) / 2;
        y = (height - h) / 2;
        boolean beside = split();
        px = beside ? x + 10 + listWidth() + 15 : x + 8;
        pw = x + w - (beside ? 10 : 8) - px;
        py = beside ? y + 28 : y;
        from = py + (beside ? 39 : 44);
        bottom = y + h - (beside ? 24 : 0);
        searchBox = input(t("Search item…"));
        searchBox.setValue(query);
        searchBox.setResponder(s -> {
            query = s;
            scroll = 0;
            builtAt = 0;
            if (split()) page = Page.LIST; // Shows the first result.
        });
        priceBox = input(t("Unit price"));
        priceBox.setValue(priceQuery);
        priceBox.setResponder(s -> {
            priceQuery = s;
            scroll = 0;
            builtAt = 0;
        });
        alertBox = input(t("Unit price"));
        alertBox.setResponder(s -> message = "");
        amountBox = input("64");
        fillForm();
        builtAt = 0;
    }

    private int half() {
        return (pw - 3) / 2;
    }

    /** New design with enough space: the list on the left, the page about the clicked item on the right. */
    private boolean split() {
        return Theme.modern() && w >= 440 && h >= 250;
    }

    private int listWidth() {
        return w * 9 / 20;
    }

    /** What a click in the list of this tab opens. */
    private static Page own() {
        return tab == Tab.ALERTS ? Page.ALERT : tab == Tab.WANTS ? Page.WANT : Page.ITEM;
    }

    /** Is there no way back from here? */
    private boolean root() {
        return page == Page.LIST || split() && page == own();
    }

    private void go(Page to) {
        // The choice of enchantments is part of the alert form: keep what was typed.
        boolean keep = page == Page.PICK || to == Page.PICK;
        page = to;
        message = "";
        if (!split()) pageSince = System.currentTimeMillis();
        setFocused(null);
        if (!keep) fillForm();
    }

    /** One step back; from the tabs Alerts and List their form leads straight back to the list. */
    private void back() {
        if (split() && page != Page.PICK) {
            open(own(), selected, tab == Tab.ALERTS ? editing : null);
            return;
        }
        boolean form = page == Page.ALERT && tab != Tab.ALERTS || page == Page.WANT && tab != Tab.WANTS;
        editing = page == Page.PICK ? editing : null;
        go(page == Page.PICK ? Page.ALERT : form ? Page.ITEM : Page.LIST);
    }

    private void open(Page to, String key, Config.Alert alert) {
        selected = key;
        editing = alert;
        if (alert != null) {
            alertRule = alert.rule;
            sound = alert.sound;
            jokes = alert.jokes;
        }
        loadEnchantments();
        go(to);
    }

    private void loadEnchantments() {
        boolean chosen = editing != null && editing.match != null;
        enchantments = new TreeMap<>(chosen ? editing.enchantments : EnchantMatch.parse(selected));
        match = chosen ? editing.match : editing != null && !editing.any ? EnchantMatch.EXACTLY : EnchantMatch.AT_LEAST;
        // Potions, heads and filled shulkers are told apart by other things.
        possible = selected.contains("|") && enchantments.isEmpty() ? List.of() : ItemPrices.enchantmentsFor(itemId(selected));
    }

    private void fillForm() {
        Config.Want w = page == Page.WANT ? want() : null;
        amountBox.setValue(w == null ? "" : String.valueOf(w.amount));
        double price = w != null ? w.max : page == Page.ALERT && editing != null ? editing.max : 0;
        alertBox.setHint(Component.literal(page == Page.ALERT ? t("Unit price") : t("Any price")));
        alertBox.setValue(price <= 0 ? "" : number(price));
    }

    private static String number(double price) {
        return String.format(Money.locale, price % 1 == 0 ? "%.0f" : "%.2f", price);
    }

    private Config.Want want() {
        return Config.wants.stream().filter(w -> w.key.equals(selected)).findFirst().orElse(null);
    }

    private String nameOf(String key) {
        PriceBook.Entry e = Config.prices.items.get(key);
        return e != null ? e.name : catalog.getOrDefault(itemId(key), key);
    }

    /** Name without the enchantments, which have their own line. */
    static String plain(String key, String name) {
        int bracket = name.indexOf(" [");
        return bracket < 0 || EnchantMatch.parse(key).isEmpty() ? name : name.substring(0, bracket);
    }

    /** Name and enchantments in one line, where they have no line of their own. */
    private static String full(String key, String name) {
        String variant = variant(key, "");
        return variant.isEmpty() ? name : plain(key, name) + " · " + variant;
    }

    /** Enchantments in the game language, or the other text for items without any. */
    static String variant(String key, String otherwise) {
        Map<String, Integer> have = EnchantMatch.parse(key);
        return have.isEmpty() ? otherwise : Market.enchantments(EnchantMatch.AT_LEAST, have);
    }

    /** Without an exactly known price every variant of the item counts. */
    private static boolean anyVariant(String key) {
        return !Config.prices.items.containsKey(key);
    }

    /** The price filter only makes sense for auctions and orders. */
    private static boolean priced() {
        return tab == Tab.AH || tab == Tab.ORDERS;
    }

    private void build() {
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        builtAt = now;
        String q = query.strip().toLowerCase(Locale.ROOT);
        List<Line> out = new ArrayList<>();
        Comparator<Line> order = null;
        switch (tab) {
            case AH -> {
                for (Map.Entry<String, PriceBook.Entry> me : Config.prices.items.entrySet()) {
                    PriceBook.Entry e = me.getValue();
                    double low = PriceBook.low(e, now, window);
                    if (low <= 0) continue;
                    out.add(new Line(me.getKey(), e.name, ItemPrices.icon(e.item), variant(me.getKey(), offers(e, now, window)),
                            Money.format(low), Theme.GREEN, low, PriceBook.lastSeen(e), PriceBook.trend(e, now),
                            PriceBook.samples(e, now, window) >= 3 && !ItemPrices.filled(me.getKey()) && PriceBook.isDeal(low, PriceBook.median(e, now, window))));
                }
                order = switch (sort) {
                    case NEWEST -> Comparator.comparingLong(Line::seen).reversed();
                    case CHEAP -> Comparator.comparingDouble(Line::price);
                    case EXPENSIVE -> Comparator.comparingDouble(Line::price).reversed();
                    case NAME -> Comparator.comparing(l -> l.name.toLowerCase(Locale.ROOT));
                };
            }
            case ORDERS -> {
                Set<String> owned = Modules.ORDERS_OWNED.value ? owned() : null;
                for (Map.Entry<String, PriceBook.Entry> me : Config.prices.items.entrySet()) {
                    PriceBook.Order o = PriceBook.bestOrder(me.getValue(), now, window);
                    if (o == null || (owned != null && !owned.contains(me.getKey()))) continue;
                    String wanted = o.remaining < 0 ? "" : t("%,d wanted", o.remaining) + " · ";
                    out.add(new Line(me.getKey(), me.getValue().name, ItemPrices.icon(me.getValue().item), variant(me.getKey(), wanted + Market.age(now - o.seen)),
                            Money.format(o.unit), Theme.PURPLE, o.unit, o.seen, Double.NaN, false));
                }
                order = Comparator.comparingDouble(Line::price).reversed();
            }
            case FLIPS -> {
                for (PriceBook.Flip f : Config.prices.flips(now, window)) {
                    out.add(new Line(f.key(), f.entry().name, ItemPrices.icon(f.entry().item),
                            t("%sx: buy %s, sell %s", f.amount(), Money.format(f.buy()), Money.format(f.sell())), "+" + Money.format(f.profit()), Theme.GREEN, f.profit(), now, Double.NaN, false));
                }
            }
            case ALERTS -> {
                for (Config.Alert a : Config.alerts) {
                    PriceBook.Entry e = known(a);
                    double low = PriceBook.low(e, now, window), match = PriceBook.reached(e, a.rule, a.max, Modules.MARKET_ABOUT.value, now, window), price = match > 0 ? match : low;
                    out.add(new Line(a.key, a.name, ItemPrices.icon(itemId(a.key)), Market.label(a), price > 0 ? Money.format(price) : "–",
                            match > 0 ? Theme.GREEN : Theme.MUTED, price, now, Double.NaN, match > 0, a));
                }
                fitting = out.stream().filter(Line::deal).count();
                order = Comparator.comparing(Line::deal).reversed();
            }
        }
        if (tab == Tab.WANTS) {
            missingCost = 0;
            for (Config.Want w : Config.wants) {
                long have = Shopping.have(w), missing = Math.max(0, w.amount - have);
                double low = PriceBook.low(known(w), now, window), cost = Math.max(0, low) * missing;
                missingCost += cost;
                String right = missing == 0 ? t("done") : low > 0 ? "~" + Money.format(cost) : t("no price");
                int color = missing == 0 || low > 0 && (w.max <= 0 || low <= w.max) ? Theme.GREEN : low > 0 ? Theme.YELLOW : Theme.MUTED;
                out.add(new Line(w.key, w.name, ItemPrices.icon(itemId(w.key)), t("%s of %s", have, w.amount) + (w.max > 0 ? " · max. " + Money.format(w.max) : ""),
                        right, color, low, now, Double.NaN, false));
            }
        }
        out.removeIf(l -> !q.isEmpty() && !(l.name + " " + l.key).toLowerCase(Locale.ROOT).contains(q));
        OptionalDouble target = Money.parse(priceQuery);
        priceBox.setTextColor(target.isEmpty() ? Theme.RED_LIGHT : Theme.TEXT);
        if (priced() && target.isPresent()) out.removeIf(l -> !filterRule.matches(l.price, target.getAsDouble(), Modules.MARKET_ABOUT.value));
        if (order != null) out.sort(order);
        // While searching, also offer items nobody is selling right now: for alerts and the shopping list.
        if (!q.isEmpty() && (tab == Tab.ALERTS || tab == Tab.WANTS || tab == Tab.AH && target.isEmpty())) {
            Set<String> shown = new HashSet<>();
            out.forEach(l -> shown.add(l.key));
            catalog.entrySet().stream().filter(c -> !shown.contains(c.getKey()) && (c.getValue() + " " + c.getKey()).toLowerCase(Locale.ROOT).contains(q))
                    .sorted(Comparator.comparingInt(c -> c.getValue().length())).limit(CATALOG_MAX)
                    .forEach(c -> out.add(new Line(c.getKey(), c.getValue(), ItemPrices.icon(c.getKey()),
                            tab == Tab.AH ? t("not in the AH right now") : t("click to add"), tab == Tab.AH ? "–" : "+", Theme.MUTED, 0, 0, Double.NaN, false)));
        }
        lines = out;
        if (!split() || page != Page.LIST || out.isEmpty()) return;
        var typing = getFocused();
        open(own(), out.getFirst().key, out.getFirst().alert);
        setFocused(typing);
    }

    private static String offers(PriceBook.Entry e, long now, long window) {
        return t("%s listings", PriceBook.samples(e, now, window)) + " · " + Market.age(now - PriceBook.lastSeen(e));
    }

    private static String itemId(String key) {
        return key.split("\\|")[0];
    }

    private static PriceBook.Entry known(Config.Wanted w) {
        PriceBook.Entry e = w instanceof Config.Alert a ? Market.known(a) : Config.prices.find(w::is);
        return e == null ? new PriceBook.Entry() : e;
    }

    private Set<String> owned() {
        Set<String> keys = new HashSet<>();
        if (minecraft.player == null) return keys;
        for (int i = 0; i < minecraft.player.getInventory().getContainerSize(); i++) {
            ItemStack s = minecraft.player.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            keys.add(ItemPrices.key(s));
            ItemPrices.contents(s).map(ItemPrices::key).forEach(keys::add);
        }
        return keys;
    }

    @Override
    protected void draw(Draw d, int mx, int my) {
        if (System.currentTimeMillis() - builtAt > 1000) build();
        Theme.window(d, x, y, w, h);
        boolean list = page == Page.LIST || split();
        searchBox.setVisible(list);
        priceBox.setVisible(list && priced() && filtering);
        alertBox.setVisible(page == Page.WANT || page == Page.ALERT && alertRule != PriceRule.ANY);
        amountBox.setVisible(page == Page.WANT);
        if (list && Theme.modern()) {
            drawModern(d, mx, my);
        } else if (list) {
            drawTabs(d, x + 8, w - 16, mx, my);
            drawList(d, x + 8, w - 16, mx, my);
        }
        if (page == Page.LIST) return;
        drawHeader(d, px, pw, mx, my);
        switch (page) {
            case ITEM -> drawItem(d, px, pw, mx, my);
            case ALERT -> drawAlert(d, px, pw, mx, my);
            case PICK -> drawPicker(d, px, pw, mx, my);
            default -> drawWant(d, px, pw, mx, my);
        }
    }

    private void choose(Tab t) {
        tab = t;
        scroll = 0;
        builtAt = 0;
        pageSince = System.currentTimeMillis();
        if (page != Page.LIST) go(Page.LIST);
    }

    /** Tabs at the top, search and buttons at the bottom, the list in between. */
    private void drawModern(Draw d, int mx, int my) {
        int lx = x + 10, end = x + w - 10, by = y + h - 23;
        tabs(d, x, y, w, buttonLeft(d, end, y + 8, "Live", false, mx, my, () -> Compat.open(new LiveScreen())),
                Arrays.stream(Tab.values()).map(t -> t(t.title)).toList(), tab.ordinal(), mx, my, i -> choose(Tab.values()[i]));
        boolean beside = page != Page.LIST;
        int lw = beside ? listWidth() : w - 20, top = y + 38, bx = end;
        if (beside) d.fill(lx + lw + 7, top, 1, h - 68, Theme.LINE);
        if (priced()) bx = buttonLeft(d, bx, by, t("Filter"), filtering, mx, my, this::toggleFilter);
        if (tab == Tab.AH) bx = buttonLeft(d, bx, by, t("Sort: %s", t(sort.title)), false, mx, my, this::nextSort);
        if (tab == Tab.ORDERS) bx = buttonLeft(d, bx, by, t("Only my items"), Modules.ORDERS_OWNED.value, mx, my, this::toggleOwned);
        if (tab == Tab.WANTS) {
            String missing = t("Missing: ~%s", Money.format(missingCost));
            rightText(d, missing, bx, by + 4, Theme.TEXT);
            bx -= font.width(missing) + 6;
        }
        if (w >= 400) {
            bx = buttonLeft(d, bx, by, "/order", false, mx, my, () -> Copy.send("order"));
            bx = buttonLeft(d, bx, by, "/ah", false, mx, my, () -> Copy.send("ah"));
        }
        place(d, searchBox, lx, by, bx - lx);
        int lh = h - 68;
        if (priced() && filtering) {
            lh -= 20;
            for (PriceRule r : PriceRule.values()) {
                if (r != PriceRule.ANY) button(d, lx + r.ordinal() * 38, by - 21, 36, 16, t(r.title), r == filterRule, mx, my, () -> filter(r));
            }
            place(d, priceBox, lx + 114, by - 21, Math.min(lw, 240) - 114);
        }
        drawRows(d, lx, top, lw, lh, mx, my);
        scrollBar(d, lx + lw + 2, top, lh, scroll, scrollMax);
    }

    private void toggleFilter() {
        filtering = !filtering;
        if (!filtering) priceBox.setValue(""); // Nothing is ever hidden by a filter you cannot see.
    }

    private void nextSort() {
        sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length];
        builtAt = 0;
    }

    private void toggleOwned() {
        Modules.ORDERS_OWNED.value = !Modules.ORDERS_OWNED.value;
        builtAt = 0;
    }

    private void filter(PriceRule r) {
        filterRule = r;
        scroll = 0;
        builtAt = 0;
    }

    /** The tabs share the whole width. */
    private void drawTabs(Draw d, int lx, int lw, int mx, int my) {
        Theme.logo(d, lx - 1, y + 7, 20);
        int tx = lx + 24, space = lw - 24 + 3;
        for (Tab t : Tab.values()) space -= font.width(t(t.title)) + 11;
        int extra = Math.max(0, space / Tab.values().length);
        for (Tab t : Tab.values()) {
            String title = t(t.title);
            int tw = font.width(title) + 8 + extra;
            button(d, tx, y + 9, tw, 16, title, t == tab, mx, my, () -> choose(t));
            tx += tw + 3;
        }
    }

    private void drawList(Draw d, int lx, int lw, int mx, int my) {
        String hint = tab != Tab.ALERTS || Config.alerts.isEmpty() ? t(tab.hint)
                : t("%s of %s fit · checked while you browse /ah", fitting, Config.alerts.size());
        d.clipped(hint, lx, y + 30, lw, Theme.MUTED);
        // The search uses the space the buttons of this tab leave free.
        int buttons = tab == Tab.AH ? 152 : tab == Tab.ORDERS ? 142 : 0, bx = lx + lw - buttons + 4;
        place(d, searchBox, lx, y + 42, lw - buttons);
        if (tab == Tab.AH) {
            button(d, bx, y + 42, 94, 16, t("Sort: %s", t(sort.title)), false, mx, my, this::nextSort);
        } else if (tab == Tab.ORDERS) {
            button(d, bx, y + 42, 84, 16, t("Only my items"), Modules.ORDERS_OWNED.value, mx, my, this::toggleOwned);
        }
        if (priced()) button(d, lx + lw - 51, y + 42, 51, 16, t("Filter"), filtering, mx, my, this::toggleFilter);
        int top = y + 63;
        if (priced() && filtering) {
            int bw = (w / 2 - 4) / 3;
            for (PriceRule r : PriceRule.values()) {
                if (r == PriceRule.ANY) continue; // For that the price field stays empty.
                button(d, lx + r.ordinal() * (bw + 1), y + 60, bw, 16, t(r.title), r == filterRule, mx, my, () -> filter(r));
            }
            place(d, priceBox, x + 8 + w / 2, y + 60, w / 2 - 16);
            top += 18;
        }
        int right = lx + lw - (tab == Tab.ALERTS ? 20 : 6);
        if (!lines.isEmpty()) {
            d.text(t("Item"), lx + 29, top, Theme.MUTED);
            rightText(d, t(tab.middle), right - PRICE, top, Theme.MUTED);
            rightText(d, t(tab.right), right, top, Theme.MUTED);
        }
        drawRows(d, lx, top + 11, lw, y + h - 37 - top, mx, my);
        int by = y + h - 22;
        button(d, lx, by, 90, 16, t("Open /ah"), false, mx, my, () -> Copy.send("ah"));
        button(d, lx + 93, by, 90, 16, t("Open /order"), false, mx, my, () -> Copy.send("order"));
        if (tab == Tab.WANTS) rightText(d, t("Missing: ~%s", Money.format(missingCost)), lx + lw, by + 4, Theme.TEXT);
    }

    private void drawRows(Draw d, int lx, int ly, int lw, int lh, int mx, int my) {
        boolean beside = page != Page.LIST; // Then there is only space for one column.
        int right = lx + lw - (tab == Tab.ALERTS ? 20 : 6), middleWidth = tab.middle.isEmpty() ? 0 : w < 440 ? 52 : 80;
        scrollMax = Math.max(0, lines.size() * ROW - lh);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = Math.max(0, shown / ROW); i < lines.size() && i * ROW - shown < lh; i++) {
            Line l = lines.get(i);
            int ry = ly + i * ROW - shown + Math.round(14 * (1 - Anim.since(pageSince, Math.min(i, 12) * 18, 180)));
            boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> open(own(), l.key, l.alert));
            boolean active = beside && l.key.equals(selected) && (tab != Tab.ALERTS || l.alert == editing);
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("row" + l.key + (l.alert == null ? "" : l.left), hover || active));
            d.item(l.icon, lx + 6, ry + 3, 18);
            if (l.alert != null) remove(d, lx + lw - 16, ry, ROW - 2, l.alert, mx, my);
            String badge = l.alert != null ? l.deal ? t("fits!") : t("waiting") : l.deal ? "★ DEAL" : trend(l.trend);
            int space = right - PRICE - middleWidth - lx - 29;
            if (beside) {
                String text = l.alert != null ? badge : l.deal ? "★ " + l.right : l.right;
                rightText(d, text, right, ry + 8, l.alert == null && l.deal ? Theme.YELLOW : l.color);
                space = right - font.width(text) - lx - 34;
            } else {
                rightText(d, l.right, right, ry + 8, l.color);
                if (!tab.middle.isEmpty()) rightText(d, badge, right - PRICE, ry + 8, l.alert != null ? l.color : l.deal ? Theme.YELLOW : l.trend > 0 ? Theme.GREEN : Theme.RED_LIGHT);
            }
            d.clipped(priced() ? plain(l.key, l.name) : full(l.key, l.name), lx + 29, ry + 3, space, Theme.TEXT);
            d.clipped(l.left, lx + 29, ry + 13, space, Theme.MUTED);
        }
        endClip(d);
        int cx = lx + lw / 2;
        if (lines.isEmpty() && (!query.isBlank() || priced() && !priceQuery.isBlank())) {
            d.centered(t("Nothing found"), cx, ly + 30, Theme.TEXT);
            d.centered(t("Change search or price"), cx, ly + 42, Theme.MUTED);
        } else if (lines.isEmpty()) {
            boolean search = tab == Tab.ALERTS || tab == Tab.WANTS;
            d.centered(tab == Tab.ALERTS ? t("No alerts yet") : tab == Tab.WANTS ? t("Shopping list is empty") : t("No prices seen yet"), cx, ly + 30, Theme.TEXT);
            d.centered(!search ? t("Open /ah or /order") : Theme.modern() ? t("Search for an item below") : t("Search for an item above"), cx, ly + 42, Theme.MUTED);
        }
    }

    private void rightText(Draw d, String s, int right, int ty, int color) {
        d.text(s, right - font.width(s), ty, color);
    }

    /** Way back and the item this page is about. */
    private void drawHeader(Draw d, int lx, int lw, int mx, int my) {
        boolean beside = split();
        int bw = root() ? -6 : beside ? 16 : font.width(t("Back")) + 20, tx = lx + bw + 36, tw = lx + lw - tx;
        if (!root()) button(d, lx, py + 13, bw, 16, beside ? "‹" : "< " + t("Back"), false, mx, my, this::back);
        if (root() && page != Page.ITEM) tw = buttonLeft(d, lx + lw, py + 12, t("Prices"), false, mx, my, () -> go(Page.ITEM)) - tx;
        if (page == Page.ITEM && (Sharing.canLookUp() || Sharing.off())) tw = lookUp(d, lx + lw, mx, my) - tx;
        d.fill(lx + bw + 6, py + 8, 26, 26, Theme.BLACK);
        d.fill(lx + bw + 7, py + 9, 24, 24, Theme.CARD);
        d.item(ItemPrices.icon(itemId(selected)), lx + bw + 9, py + 11, 20);
        PriceBook.Entry e = Config.prices.find(selected, anyVariant(selected));
        String about = switch (page) {
            case ALERT -> editing == null ? t("New alert") : t("Change alert");
            case PICK -> t("Which enchantments should it have?");
            case WANT -> want() == null ? t("Put on the shopping list") : t("On the shopping list");
            default -> variant(selected, e == null || e.listings.isEmpty() ? "" : offers(e, System.currentTimeMillis(), ItemPrices.window()));
        };
        var wrapped = font.split(Component.literal(about), tw);
        // The alert form lists the enchantments itself, unless they cannot be chosen right now.
        boolean own = page == Page.ITEM || page != Page.WANT && !possible.isEmpty();
        d.clipped(own ? plain(selected, nameOf(selected)) : full(selected, nameOf(selected)), tx, py + (wrapped.size() > 1 ? 8 : 12), tw, Theme.TEXT);
        for (int i = 0; i < Math.min(2, wrapped.size()); i++) d.text(wrapped.get(i), tx, py + (wrapped.size() > 1 ? 18 : 23) + i * 9, Theme.MUTED);
        if (!beside) d.fill(lx, py + 38, lw, 1, Theme.LINE);
    }

    /** Our bot goes through all pages for this item. Returns where the button starts. */
    private int lookUp(Draw d, int right, int mx, int my) {
        boolean running = Sharing.lookingUp();
        return buttonLeft(d, right, py + 12, running ? t("Searching…") : t("Refresh"), running, mx, my, () -> {
            if (Sharing.off()) Compat.open(ConsentScreen.prices(this));
            else if (!running) Sharing.lookUp(EnchantMatch.parse(selected).isEmpty() ? itemId(selected) : selected, tab == Tab.ORDERS);
        });
    }

    /** Everything known about the price, and what you can do with the item. */
    private void drawItem(Draw d, int lx, int lw, int mx, int my) {
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        PriceBook.Entry found = Config.prices.find(selected, anyVariant(selected)), e = found == null ? new PriceBook.Entry() : found;
        PriceBook.Order o = PriceBook.bestOrder(e, now, window);
        double low = PriceBook.low(e, now, window), median = PriceBook.median(e, now, window);
        int samples = PriceBook.samples(e, now, window), cy = from, cw = (lw - 6) / 3;
        String week = trend(PriceBook.trend(e, now));
        boolean beside = split();
        if (beside) {
            big(d, lx, cy, lw / 2 - 4, t("Cheapest now"), low, Theme.GREEN);
            big(d, lx + lw / 2, cy, lw / 2, t("Usual price"), median, Theme.TEXT);
        } else {
            card(d, lx, cy, cw, t("Cheapest now"), low, Theme.GREEN, low > 0 ? t("%s listings", samples) : "");
            card(d, lx + cw + 3, cy, cw, t("Usual price"), median, Theme.PURPLE, week.isEmpty() ? "" : week + " · " + t("7 days"));
            card(d, lx + 2 * (cw + 3), cy, lw - 2 * (cw + 3), t("Best order"), o == null ? -1 : o.unit, Theme.TEXT, o == null || o.remaining < 0 ? "" : t("%,d wanted", o.remaining));
        }
        if (beside) cy -= 14; // The two prices need less space than the cards.
        cy += 43;
        boolean deal = samples >= 3 && !ItemPrices.filled(selected) && PriceBook.isDeal(low, median);
        d.clipped(low <= 0 ? t("No offer seen lately. Open /ah to update.") : samples < 3 ? t("Too few offers to compare the price")
                : deal ? t("Good price: %s %% below usual", Math.round((1 - low / median) * 100)) : t("Usual price, no bargain right now"), lx, cy, lw, deal ? Theme.GREEN : Theme.MUTED);
        cy += 13;
        if (beside) {
            d.clipped(t("Best order") + ": " + (o == null ? "–" : Money.format(o.unit) + (o.remaining < 0 ? "" : " · " + t("%,d wanted", o.remaining))), lx, cy - 2, lw, o == null ? Theme.MUTED : Theme.PURPLE);
            cy += 11;
        }
        ItemStack icon = ItemPrices.icon(itemId(selected));
        long alerts = alertsHere().size();
        int bw = (lw - 6) / 3, by = bottom - (beside ? 58 : 40);
        String[] titles = {alerts > 0 ? t("Alerts (%s)", alerts) : t("Set alert"), want() == null ? t("Add to list") : t("On the list"), t("Live search"), beside ? t("In the AH") : t("Find in AH"), beside ? t("Orders") : t("Find orders"), "hugosmp.net"};
        List<Runnable> actions = List.of(() -> open(Page.ALERT, selected, null), () -> go(Page.WANT), () -> live(ItemPrices.searchTerm(selected)), () -> find(false), () -> find(true), this::website);
        for (int i = 0; i < titles.length; i++) {
            // Next to the list the first two share a row, and the live search gets one of its own.
            if (beside && i < 2) button(d, lx + i * (half() + 3), by, half(), 16, titles[i], false, mx, my, actions.get(i));
            else if (beside && i == 2) button(d, lx, by + 18, lw, 16, titles[i], true, mx, my, actions.get(i));
            else button(d, lx + i % 3 * (bw + 3), by + (beside ? 36 : i / 3 * 18), bw, 16, titles[i], !beside && i == 0, mx, my, actions.get(i));
        }
        drawChart(d, e, lx, cy, lw, by - 5 - cy);
    }

    private void find(boolean orders) {
        Live.find(selected, anyVariant(selected), orders);
    }

    private void live(String name) {
        Live.orders = false;
        Live.query = name;
        Compat.open(new LiveScreen());
        Live.ask();
    }

    /** Official price page in the browser. Its data must not be read automatically (terms of hugosmp.net), so this only opens it. */
    private void website() {
        String path = itemId(selected).replaceFirst("^minecraft:", "").replace('_', '-');
        ConfirmLinkScreen.confirmLinkNow(this, URI.create("https://www.hugosmp.net/market/" + (path.matches("[a-z0-9-]+") ? path + "/" : "")));
    }

    private void big(Draw d, int cx, int cy, int cw, String label, double value, int color) {
        d.clipped(label, cx, cy, cw, Theme.MUTED);
        d.push(cx, cy + 11, 1.5f);
        d.clipped(value > 0 ? Money.format(value) : "–", 0, 0, (int) (cw / 1.5f), color);
        d.pop();
    }

    private void card(Draw d, int cx, int cy, int cw, String label, double value, int color, String note) {
        d.fill(cx, cy, cw, 38, Theme.BLACK);
        d.fill(cx + 1, cy + 1, cw - 2, 36, Theme.CARD);
        d.clipped(label, cx + 5, cy + 5, cw - 8, Theme.MUTED);
        d.clipped(value > 0 ? Money.format(value) : "–", cx + 5, cy + 16, cw - 8, color);
        d.clipped(note, cx + 5, cy + 27, cw - 8, Theme.MUTED);
    }

    private List<Config.Alert> alertsHere() {
        return Config.alerts.stream().filter(a -> a.key.equals(selected) || a.match != null && a.key.equals(itemId(selected))).toList();
    }

    /** Numbered heading of a form. */
    private void step(Draw d, int number, String title, int sx, int sy, int sw) {
        int indent = split() ? 0 : 12; // No space for the numbers.
        if (indent > 0) d.text(number + ".", sx, sy, Theme.accentLight);
        d.clipped(title, sx + indent, sy, sw - indent, Theme.TEXT);
    }

    /** From a form to the prices of the item and to its listings. */
    private void footer(Draw d, int lx, int mx, int my) {
        if (split()) return; // The header leads there.
        button(d, lx, bottom - 22, half(), 16, t("Show prices"), false, mx, my, () -> {
            editing = null;
            go(Page.ITEM);
        });
        button(d, lx + half() + 3, bottom - 22, half(), 16, t("Find in AH"), false, mx, my, () -> find(false));
    }

    /** One row per enchantment with its levels; clicking a chosen level again removes it. */
    private void drawPicker(Draw d, int lx, int lw, int mx, int my) {
        int by = bottom - 22;
        int bw = (lw - 4) / 3;
        for (EnchantMatch m : EnchantMatch.values()) {
            button(d, lx + m.ordinal() * (bw + 2), from, bw, 16, t(m.title), m == match, mx, my, () -> match = m);
        }
        String hint = !enchantments.isEmpty() ? match.hint : match == EnchantMatch.EXACTLY ? "Nothing chosen: only without enchantments" : "Nothing chosen: every enchantment fits";
        d.clipped(t(hint), lx + 1, from + 21, lw - 2, Theme.MUTED);
        int ly = from + 33, lh = by - 4 - ly, row = 18;
        pickMax = Math.max(0, possible.size() * row - lh);
        pickScroll = Math.clamp(pickScroll, 0, pickMax);
        int shown = (int) Math.round(anim.to("picker", pickScroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = Math.max(0, shown / row); i < possible.size() && i * row - shown < lh; i++) {
            ItemPrices.Enchantment e = possible.get(i);
            int ry = ly + i * row - shown, level = enchantments.getOrDefault(e.id(), 0);
            d.fill(lx, ry, lw, row - 1, Theme.BLACK);
            d.fill(lx + 1, ry + 1, lw - 2, row - 3, level > 0 ? Theme.HOVER : Theme.CARD);
            if (level > 0) d.fill(lx + 1, ry + 1, 3, row - 3, Theme.accent);
            // Levels above the normal maximum come from items the server sells.
            int max = Math.max(e.max(), level), cw = max == 1 ? 24 : Math.min(24, (lw - 100) / max), cx = lx + lw - 2 - max * cw;
            d.clipped(e.name(), lx + 8, ry + 5, cx - lx - 11, level > 0 ? Theme.TEXT : Theme.MUTED);
            for (int l = 1; l <= max; l++) {
                int chosen = l;
                button(d, cx + (l - 1) * cw, ry + 1, cw - 1, row - 3, max == 1 ? t("yes") : String.valueOf(l), l == level, mx, my, () -> {
                    if (level == chosen) enchantments.remove(e.id());
                    else enchantments.put(e.id(), chosen);
                });
            }
        }
        endClip(d);
        button(d, lx, by, half(), 16, t("Clear"), false, mx, my, () -> enchantments.clear());
        button(d, lx + half() + 3, by, half(), 16, t("Done"), true, mx, my, this::back);
    }

    private void remove(Draw d, int bx, int by, int bh, Config.Alert a, int mx, int my) {
        boolean over = hit(bx, by, 16, bh, mx, my, () -> {
            Config.alerts.remove(a);
            boolean shown = editing == a;
            if (shown) editing = null;
            changed();
            if (shown && root()) go(Page.LIST);
        });
        d.text("x", bx + 5, by + bh / 2 - 5, over ? Theme.RED_LIGHT : Theme.MUTED);
    }

    /** Empty if there is nothing to compare with or no noticeable change. */
    private static String trend(double percent) {
        return Double.isNaN(percent) || Math.abs(percent) < 1 ? "" : (percent > 0 ? "▲ " : "▼ ") + Math.round(Math.abs(percent)) + " %";
    }

    private void drawAlert(Draw d, int lx, int lw, int mx, int my) {
        int cy = from, number = 1;
        step(d, number++, t("When should it ping?"), lx, cy, lw);
        // As wide as their texts, so that none is cut off next to the list.
        int spare = (lw - 9 - CHOICES.stream().mapToInt(r -> font.width(t(r.choice))).sum()) / CHOICES.size(), choiceX = lx;
        for (PriceRule r : CHOICES) {
            int bw = font.width(t(r.choice)) + spare;
            button(d, choiceX, cy + 10, bw, 16, t(r.choice), r == alertRule, mx, my, () -> {
                alertRule = r;
                message = "";
            });
            choiceX += bw + 3;
        }
        cy += 31;
        if (alertRule != PriceRule.ANY) {
            // The price belongs to the chosen enchantments.
            String base = itemId(selected);
            PriceBook.Entry e = possible.isEmpty() ? Config.prices.find(selected, anyVariant(selected))
                    : Config.prices.find(k -> PriceBook.same(base, true, k) && match.matches(enchantments, EnchantMatch.parse(k)));
            double low = e == null ? -1 : PriceBook.low(e, System.currentTimeMillis(), ItemPrices.window());
            String now = low > 0 ? t("Cheapest now") + ": " + Money.format(low) : "";
            step(d, number++, t("At what price each?"), lx, cy, lw - font.width(now) - 4);
            rightText(d, now, lx + lw, cy, Theme.GREEN);
            place(d, alertBox, lx, cy + 10, half());
            // One click instead of typing: the current price or a bit better.
            for (int i = 0; i < 3 && low > 0 && alertRule != PriceRule.ABOUT; i++) {
                int percent = (alertRule == PriceRule.BELOW ? -10 : 10) * i, qw = (half() - 6) / 3;
                button(d, lx + half() + 3 + i * (qw + 3), cy + 10, qw, 16, i == 0 ? t("Now") : (percent > 0 ? "+" : "") + percent + " %", false, mx, my,
                        () -> alertBox.setValue(number(Math.round(low * (100 + percent)) / 100d)));
            }
            cy += 31;
        }
        // Next to the list one row each: name on the left, choice on the right.
        boolean beside = split();
        int sx = lx, cw = beside || possible.isEmpty() ? half() : (lw - 6) / 3, bx = beside ? lx + half() + 3 : lx, below = beside ? 0 : 10;
        if (!possible.isEmpty()) {
            step(d, number++, t("Enchantments"), lx, cy + (beside ? 4 : 0), cw);
            button(d, bx, cy + below, cw, 16, enchantments.isEmpty() && match != EnchantMatch.EXACTLY ? t("Any (choose…)") : t("%s chosen", enchantments.size()), false, mx, my, () -> {
                pickScroll = 0;
                go(Page.PICK);
            });
            if (beside) cy += 18;
            else sx = bx += cw + 3;
        }
        step(d, number++, t("Sound"), sx, cy + (beside ? 4 : 0), cw);
        button(d, bx, cy + below, cw, 16, t(sound), false, mx, my, () -> {
            sound = Toasts.SOUNDS.get((Toasts.SOUNDS.indexOf(sound) + 1) % Toasts.SOUNDS.size());
            Toasts.play(sound);
        });
        if (beside) cy += 18;
        else sx = bx += cw + 3;
        step(d, number, t("Joke offers"), sx, cy + (beside ? 4 : 0), cw);
        button(d, bx, cy + below, cw, 16, jokes ? t("Ping too") : t("Ignore"), false, mx, my, () -> jokes = !jokes);
        cy += beside ? 21 : 32;
        // The whole alert in one sentence.
        double max = alertRule == PriceRule.ANY ? 0 : Money.parse(alertBox.getValue()).orElse(0);
        boolean ready = alertRule == PriceRule.ANY || max > 0;
        String sentence = !message.isEmpty() ? message : ready ? t("Pings at: %s", Market.label(draft(max))) : t("Enter a price, e.g. 1.5k");
        for (var line : font.split(Component.literal(sentence), lw).stream().limit(2).toList()) {
            d.text(line, lx, cy, !message.isEmpty() ? Theme.RED_LIGHT : ready ? Theme.GREEN : Theme.MUTED);
            cy += 9;
        }
        cy += 3;
        button(d, lx, cy, lw, 16, editing == null ? t("Set alert") : t("Save"), true, mx, my, this::saveAlert);
        cy += 20;
        for (Config.Alert a : alertsHere()) {
            if (cy + 13 > bottom - 24) break; // The rest is in the Alerts tab.
            hit(lx, cy, lw, 13, mx, my, () -> open(Page.ALERT, a.key, a));
            d.fill(lx, cy, lw, 13, Theme.BLACK);
            d.fill(lx + 1, cy + 1, lw - 2, 11, a == editing ? Theme.HOVER : Theme.CARD);
            d.clipped(t("Already set: %s", Market.label(a)), lx + 4, cy + 3, lw - 24, a == editing ? Theme.TEXT : Theme.MUTED);
            remove(d, lx + lw - 16, cy, 13, a, mx, my);
            cy += 15;
        }
        footer(d, lx, mx, my);
    }

    private Config.Alert draft(double max) {
        Config.Alert a = new Config.Alert();
        // With a choice of enchantments the alert belongs to the item itself.
        a.key = possible.isEmpty() ? selected : itemId(selected);
        a.name = nameOf(a.key);
        if (!possible.isEmpty()) {
            a.match = match;
            a.enchantments = new TreeMap<>(enchantments);
        } else if (editing != null) {
            a.match = editing.match;
            a.enchantments = editing.enchantments;
        }
        a.any = editing == null ? anyVariant(selected) : editing.any;
        a.max = max;
        a.rule = alertRule;
        a.sound = sound;
        a.jokes = jokes;
        return a;
    }

    private void saveAlert() {
        OptionalDouble price = alertRule == PriceRule.ANY ? OptionalDouble.of(0) : price();
        if (price.isEmpty()) return;
        double max = price.getAsDouble();
        if (max <= 0 && alertRule != PriceRule.ANY) {
            message = t("Price e.g. 1.5k");
            return;
        }
        Config.Alert a = draft(max);
        if (Config.alerts.stream().anyMatch(o -> o != editing && o.key.equals(a.key) && o.rule == a.rule && o.max == max
                && o.match == a.match && Objects.equals(o.enchantments, a.enchantments))) {
            message = t("That alert already exists");
            return;
        }
        // A changed alert starts fresh, so it can ping again right away.
        int old = Config.alerts.indexOf(editing);
        if (old < 0) Config.alerts.add(a);
        else Config.alerts.set(old, a);
        changed();
        if (root()) open(Page.ALERT, a.key, a);
        else back();
        Toasts.info(t("Alert set: %s", a.name + " · " + Market.label(a)));
    }

    /** Entered price, 0 for an empty field; empty with a message for nonsense. */
    private OptionalDouble price() {
        if (alertBox.getValue().isBlank()) return OptionalDouble.of(0);
        OptionalDouble p = Money.parse(alertBox.getValue());
        if (p.isPresent() && p.getAsDouble() > 0) return p;
        message = t("Price e.g. 1.5k");
        return OptionalDouble.empty();
    }

    private void changed() {
        message = "";
        builtAt = 0;
        Config.save();
    }

    private void drawWant(Draw d, int lx, int lw, int mx, int my) {
        Config.Want old = want();
        int cy = from;
        step(d, 1, t("How many do you need?"), lx, cy, lw);
        place(d, amountBox, lx, cy + 11, half());
        cy += 34;
        step(d, 2, t("Highest price each (optional)"), lx, cy, lw);
        place(d, alertBox, lx, cy + 11, half());
        cy += 34;
        if (!message.isEmpty() || old != null) {
            d.clipped(!message.isEmpty() ? message : t("You already have %s of %s", Shopping.have(old), old.amount), lx, cy, lw, message.isEmpty() ? Theme.MUTED : Theme.RED_LIGHT);
        }
        cy += 13;
        button(d, lx, cy, old == null ? lw : half(), 16, old == null ? t("Add to list") : t("Save"), true, mx, my, () -> {
            OptionalDouble amount = amountBox.getValue().isBlank() ? OptionalDouble.of(64) : Money.parse(amountBox.getValue()), price = price();
            if (amount.isEmpty() || amount.getAsDouble() < 1) message = t("Amount e.g. 64");
            if (price.isEmpty() || amount.isEmpty() || amount.getAsDouble() < 1) return;
            Config.Want w = old == null ? new Config.Want() : old;
            w.key = selected;
            w.name = nameOf(selected);
            if (old == null) w.any = anyVariant(selected);
            w.amount = (long) amount.getAsDouble();
            w.max = price.getAsDouble();
            if (old == null) Config.wants.add(w);
            changed();
            if (root()) go(page);
            else back();
            Toasts.info(t("Saved"));
        });
        if (old != null) button(d, lx + half() + 3, cy, half(), 16, t("Remove"), false, mx, my, () -> {
            Config.wants.remove(old);
            changed();
            if (root()) go(Page.LIST);
            else back();
        });
        footer(d, lx, mx, my);
    }

    /** Median (purple) and lowest price (green) over time. */
    private void drawChart(Draw d, PriceBook.Entry e, int cx, int cy, int cw, int ch) {
        if (ch < 40) return;
        d.fill(cx, cy, cw, ch, Theme.modern() ? Theme.ROW : Theme.SIDEBAR);
        List<PriceBook.Point> points = e == null ? List.of() : e.history.stream().filter(p -> p.low > 0 && p.median > 0).toList();
        if (points.size() < 2) {
            d.clipped(t("Chart needs 2 hours of data"), cx + 4, cy + ch / 2 - 4, cw - 8, Theme.MUTED);
            return;
        }
        double min = points.stream().mapToDouble(p -> p.low).min().orElse(0), max = points.stream().mapToDouble(p -> p.median).max().orElse(1);
        if (max <= min) max = min + 1;
        int top = cy + 13, height = ch - 26;
        long from = points.getFirst().time, span = points.getLast().time - from;
        int index = 0;
        int lastLow = -1, lastMedian = -1;
        for (int px = 0; px < cw; px++) {
            long t = from + span * px / Math.max(1, cw - 1);
            while (index < points.size() - 2 && points.get(index + 1).time <= t) index++;
            PriceBook.Point a = points.get(index), b = points.get(index + 1);
            double f = Math.clamp((double) (t - a.time) / (b.time - a.time), 0, 1);
            int low = top + (int) ((max - (a.low + (b.low - a.low) * f)) / (max - min) * height);
            int median = top + (int) ((max - (a.median + (b.median - a.median) * f)) / (max - min) * height);
            plot(d, cx + px, low, lastLow, Theme.GREEN);
            plot(d, cx + px, median, lastMedian, Theme.PURPLE);
            lastLow = low;
            lastMedian = median;
        }
        d.clipped(Money.format(max), cx + 3, cy + 2, cw / 3, Theme.MUTED);
        String usual = t("Usual price"), cheapest = t("Cheapest");
        rightText(d, usual, cx + cw - 3, cy + 2, Theme.PURPLE);
        rightText(d, cheapest, cx + cw - 11 - font.width(usual), cy + 2, Theme.GREEN);
        d.clipped(Money.format(min), cx + 3, cy + ch - 10, cw / 2, Theme.MUTED);
        long hours = span / PriceBook.HOUR;
        String range = hours >= 48 ? t("%s days", hours / 24) : t("%s h", hours);
        d.text(range, cx + cw - font.width(range) - 3, cy + ch - 10, Theme.MUTED);
    }

    private static void plot(Draw d, int px, int py, int last, int color) {
        int from = last < 0 ? py : Math.min(py, last), to = last < 0 ? py : Math.max(py, last);
        d.fill(px, from, 1, to - from + 1, color);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.isEscape() && !root()) {
            back();
            return true;
        }
        if (!(getFocused() instanceof EditBox) && Keys.matches(Modules.MARKET_KEY, e)) {
            onClose();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int step = (int) Math.round(-dy * ROW);
        if (page == Page.LIST || split() && mx < px - 7) scroll = Math.clamp(scroll + step, 0, scrollMax);
        else if (page == Page.PICK) pickScroll = Math.clamp(pickScroll + step, 0, pickMax);
        return true;
    }
}
