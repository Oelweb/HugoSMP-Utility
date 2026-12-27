package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Copy;
import de.hugoutility.feature.ItemPrices;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Shopping;
import de.hugoutility.feature.Toasts;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.PriceRule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Live auction house, orders, flips, price alerts and shopping list from the recorded prices. */
public final class MarketScreen extends BaseScreen {
    private enum Tab {
        AH("Auctions"), ORDERS("Orders"), FLIPS("Flips"), ALERTS("Alerts"), WANTS("List");

        final String title;

        Tab(String title) {
            this.title = title;
        }
    }

    private enum Sort {
        NEWEST("Newest"), CHEAP("Cheapest"), EXPENSIVE("Priciest"), NAME("Name");

        final String title;

        Sort(String title) {
            this.title = title;
        }
    }

    /** Lower part of the right side. */
    private enum Detail {
        CHART("Chart"), ALERT("Alert"), WANT("List");

        final String title;

        Detail(String title) {
            this.title = title;
        }
    }

    private record Line(String key, String name, ItemStack icon, String left, String right, int color, double price, long seen, double trend, boolean deal, Config.Alert alert) {
        Line(String key, String name, ItemStack icon, String left, String right, int color, double price, long seen, double trend, boolean deal) {
            this(key, name, icon, left, right, color, price, seen, trend, deal, null);
        }
    }

    private static final int ROW = 26, RULES = 117, CATALOG_MAX = 40;
    private static Tab tab = Tab.AH;
    private static Sort sort = Sort.NEWEST;
    private static String query = "", priceQuery = "";
    private static PriceRule filterRule = PriceRule.BELOW, alertRule = PriceRule.BELOW;
    private static String selected;
    private static Detail detail = Detail.CHART;
    private static String sound = Toasts.SOUNDS.getFirst();
    private static final List<PriceRule> CHOICES = List.of(PriceRule.ANY, PriceRule.BELOW, PriceRule.ABOVE, PriceRule.ABOUT);

    private List<Line> lines = List.of();
    private long builtAt;
    private final Map<String, String> catalog = ItemPrices.catalog();
    private double missingCost;
    /** Alert shown in the form, null for a new one. */
    private Config.Alert editing;
    private EditBox alertBox, priceBox, amountBox;
    private String message = "";
    private long pageSince = System.currentTimeMillis();
    private int x, y, w, h, scroll, scrollMax;

    public MarketScreen() {
        super("HugoUtility market");
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 500);
        h = Math.min(height - 16, 290);
        x = (width - w) / 2;
        y = (height - h) / 2;
        EditBox search = new EditBox(font, x + 8, y + 30, listWidth() - 78, 14, Component.literal("Search"));
        search.setHint(Component.literal(t("Search item…")));
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            scroll = 0;
            builtAt = 0;
        });
        addRenderableWidget(search);
        priceBox = addRenderableWidget(new EditBox(font, x + 8 + RULES, y + 48, listWidth() - 6 - RULES, 14, Component.literal("Unit price")));
        priceBox.setHint(Component.literal(t("Unit price")));
        priceBox.setValue(priceQuery);
        priceBox.setResponder(s -> {
            priceQuery = s;
            scroll = 0;
            builtAt = 0;
        });
        alertBox = addRenderableWidget(new EditBox(font, 0, y + h - 42, half() - 2, 14, Component.literal("Unit price")));
        amountBox = addRenderableWidget(new EditBox(font, detailX() + 1, y + h - 42, half() - 2, 14, Component.literal("Amount")));
        amountBox.setHint(Component.literal("64"));
        fillForm();
        builtAt = 0;
    }

    private int listWidth() {
        return w * 58 / 100;
    }

    private int detailX() {
        return x + listWidth() + 10;
    }

    private int detailWidth() {
        return x + w - detailX() - 8;
    }

    private int half() {
        return (detailWidth() - 3) / 2;
    }

    private void select(String key) {
        edit(key, null);
    }

    private void edit(String key, Config.Alert alert) {
        selected = key;
        editing = alert;
        if (alert != null) {
            detail = Detail.ALERT;
            alertRule = alert.rule;
            sound = alert.sound;
        }
        message = "";
        fillForm();
    }

    private void fillForm() {
        Config.Want w = detail == Detail.WANT ? want() : null;
        amountBox.setValue(w == null ? "" : String.valueOf(w.amount));
        double price = w != null ? w.max : detail == Detail.ALERT && editing != null ? editing.max : 0;
        alertBox.setHint(Component.literal(detail == Detail.ALERT ? t("Unit price") : t("Any price")));
        alertBox.setValue(price <= 0 ? "" : number(price));
    }

    private static String number(double price) {
        return String.format(Money.locale, price % 1 == 0 ? "%.0f" : "%.2f", price);
    }

    private static Config.Want want() {
        return Config.wants.stream().filter(w -> w.key.equals(selected)).findFirst().orElse(null);
    }

    private String nameOf(String key) {
        PriceBook.Entry e = Config.prices.items.get(key);
        return e != null ? e.name : catalog.getOrDefault(itemId(key), key);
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
                    out.add(new Line(me.getKey(), e.name, ItemPrices.icon(e.item), t("%s listings", PriceBook.samples(e, now, window)) + " · " + Market.age(now - PriceBook.lastSeen(e)),
                            Money.format(low), Theme.GREEN, low, PriceBook.lastSeen(e), PriceBook.trend(e, now),
                            PriceBook.samples(e, now, window) >= 3 && PriceBook.isDeal(low, PriceBook.median(e, now, window))));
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
                    String wanted = o.remaining < 0 ? "" : t("%,d open · ", o.remaining);
                    out.add(new Line(me.getKey(), me.getValue().name, ItemPrices.icon(me.getValue().item), wanted + Market.age(now - o.seen),
                            Money.format(o.unit), Theme.PURPLE, o.unit, o.seen, Double.NaN, false));
                }
                order = Comparator.comparingDouble(Line::price).reversed();
            }
            case FLIPS -> {
                for (PriceBook.Flip f : Config.prices.flips(now, window)) {
                    out.add(new Line(f.key(), f.entry().name, ItemPrices.icon(f.entry().item),
                            f.amount() + "x · " + Money.format(f.buy()) + " → " + Money.format(f.sell()), "+" + Money.format(f.profit()), Theme.GREEN, f.profit(), now, Double.NaN, false));
                }
            }
            case ALERTS -> {
                for (Config.Alert a : Config.alerts) {
                    PriceBook.Entry e = known(a);
                    double low = PriceBook.low(e, now, window), match = PriceBook.reached(e, a.rule, a.max, Modules.MARKET_ABOUT.value, now, window), price = match > 0 ? match : low;
                    out.add(new Line(a.key, a.name, ItemPrices.icon(itemId(a.key)), Market.label(a), price > 0 ? Money.format(price) : "–",
                            match > 0 ? Theme.GREEN : Theme.MUTED, price, now, Double.NaN, match > 0, a));
                }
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
                            tab == Tab.AH ? t("not in the AH right now") : t("click to add"), "+", Theme.MUTED, 0, 0, Double.NaN, false)));
        }
        lines = out;
    }

    private static String itemId(String key) {
        return key.split("\\|")[0];
    }

    private static PriceBook.Entry known(Config.Wanted w) {
        PriceBook.Entry e = Config.prices.find(w.key, w.any);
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
        Theme.logo(d, x + 6, y + 7, 20);
        int tx = x + 32;
        for (Tab t : Tab.values()) {
            String title = t(t.title);
            int tw = font.width(title) + 10;
            button(d, tx, y + 9, tw, 16, title, t == tab, mx, my, () -> {
                tab = t;
                if (t == Tab.ALERTS) detail = Detail.ALERT;
                if (t == Tab.WANTS) detail = Detail.WANT;
                editing = null;
                fillForm();
                scroll = 0;
                builtAt = 0;
                pageSince = System.currentTimeMillis();
            });
            tx += tw + 3;
        }
        drawList(d, mx, my);
        drawDetail(d, mx, my);
    }

    private void drawList(Draw d, int mx, int my) {
        int lx = x + 7, lw = listWidth() - 4;
        if (tab == Tab.AH) {
            button(d, lx + lw - 66, y + 29, 66, 16, t(sort.title), false, mx, my, () -> {
                sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length];
                builtAt = 0;
            });
        } else if (tab == Tab.ORDERS) {
            button(d, lx + lw - 66, y + 29, 66, 16, t("Only mine"), Modules.ORDERS_OWNED.value, mx, my, () -> {
                Modules.ORDERS_OWNED.value = !Modules.ORDERS_OWNED.value;
                builtAt = 0;
            });
        }
        priceBox.setVisible(priced());
        if (priced()) {
            rules(d, lx, y + 47, RULES - 2, filterRule, mx, my, r -> {
                filterRule = r;
                scroll = 0;
                builtAt = 0;
            });
        }
        boolean overview = tab == Tab.ALERTS && !Config.alerts.isEmpty();
        if (overview) d.clipped(t("%s of %s fit · checked while you browse /ah", lines.stream().filter(Line::deal).count(), Config.alerts.size()), lx + 1, y + 50, lw, Theme.MUTED);
        int ly = y + (priced() ? 67 : overview ? 62 : 49), lh = y + h - 24 - ly;
        scrollMax = Math.max(0, lines.size() * ROW - lh);
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll", scroll, 0.4));
        beginClip(d, lx, ly, lw, lh);
        for (int i = Math.max(0, shown / ROW); i < lines.size() && i * ROW - shown < lh; i++) {
            Line l = lines.get(i);
            int ry = ly + i * ROW - shown + Math.round(14 * (1 - Anim.since(pageSince, Math.min(i, 12) * 18, 180)));
            boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> edit(l.key, l.alert));
            boolean active = l.alert == null ? l.key.equals(selected) : l.alert == editing;
            float glow = anim.to("row" + l.key + (l.alert == null ? "" : l.left), hover || active);
            d.fill(lx, ry, lw, ROW - 2, Theme.BLACK);
            d.fill(lx + 1, ry + 1, lw - 2, ROW - 4, Theme.mix(Theme.CARD, Theme.HOVER, glow));
            if (active) d.fill(lx + 1, ry + 1, 3, ROW - 4, Theme.accent);
            d.item(l.icon, lx + 6, ry + 3, 18);
            int pw = font.width(l.right), right = lx + lw - 6;
            if (l.alert != null) {
                right -= 14;
                remove(d, lx + lw - 16, ry, ROW - 2, l.alert, mx, my);
            }
            int space = right - lx - 35;
            d.text(l.right, right - pw, ry + 4, l.color);
            String badge = l.alert != null ? l.deal ? t("fits!") : t("waiting") : l.deal ? "★ DEAL" : trend(l.trend);
            int bw = font.width(badge);
            d.text(badge, right - bw, ry + 14, l.alert != null ? l.color : l.deal ? Theme.YELLOW : l.trend > 0 ? Theme.GREEN : Theme.RED_LIGHT);
            d.clipped(l.name, lx + 29, ry + 4, space - pw, Theme.TEXT);
            d.clipped(l.left, lx + 29, ry + 14, space - bw, Theme.MUTED);
        }
        endClip(d);
        if (lines.isEmpty() && (!query.isBlank() || priced() && !priceQuery.isBlank())) {
            d.centered(t("Nothing found"), lx + lw / 2, ly + 30, Theme.TEXT);
            d.centered(t("Change search or price"), lx + lw / 2, ly + 42, Theme.MUTED);
        } else if (lines.isEmpty()) {
            boolean search = tab == Tab.ALERTS || tab == Tab.WANTS;
            d.centered(tab == Tab.ALERTS ? t("No alerts yet") : tab == Tab.WANTS ? t("Shopping list is empty") : t("No prices seen yet"), lx + lw / 2, ly + 30, Theme.TEXT);
            d.centered(search ? t("Search for an item above") : t("Open /ah or /order"), lx + lw / 2, ly + 42, Theme.MUTED);
        }
        int by = y + h - 20;
        button(d, lx, by, 76, 15, t("Open /ah"), false, mx, my, () -> Copy.send("ah"));
        if (tab == Tab.WANTS) d.clipped(t("Missing: ~%s", Money.format(missingCost)), lx + 84, by + 4, lw - 84, Theme.TEXT);
        else button(d, lx + 79, by, 86, 15, t("Open /order"), false, mx, my, () -> Copy.send("order"));
    }

    /** Choice of below / above / about. */
    private void rules(Draw d, int rx, int ry, int rw, PriceRule active, int mx, int my, Consumer<PriceRule> choose) {
        int bw = (rw - 4) / 3;
        for (PriceRule r : PriceRule.values()) {
            if (r == PriceRule.ANY) continue; // For that the price field stays empty.
            button(d, rx + r.ordinal() * (bw + 2), ry, bw, 16, t(r.title), r == active, mx, my, () -> choose.accept(r));
        }
    }

    private void remove(Draw d, int bx, int by, int bh, Config.Alert a, int mx, int my) {
        boolean over = hit(bx, by, 16, bh, mx, my, () -> {
            Config.alerts.remove(a);
            if (editing == a) editing = null;
            changed("");
        });
        d.text("x", bx + 5, by + bh / 2 - 5, over ? Theme.RED_LIGHT : Theme.MUTED);
    }

    /** Empty if there is nothing to compare with or no noticeable change. */
    private static String trend(double percent) {
        return Double.isNaN(percent) || Math.abs(percent) < 1 ? "" : (percent > 0 ? "▲ " : "▼ ") + Math.round(Math.abs(percent)) + " %";
    }

    private void drawDetail(Draw d, int mx, int my) {
        int dx = detailX(), dw = detailWidth(), top = w < 440 ? 16 : 0, cy = y + 14 + top; // Narrow: leave room for the tabs.
        d.fill(dx - 6, y + 2 + top * 2, 1, h - 2 - top * 2, 0xFF000000);
        alertBox.setVisible(selected != null && (detail == Detail.WANT || detail == Detail.ALERT && alertRule != PriceRule.ANY));
        alertBox.setY(y + h - 42);
        amountBox.setVisible(selected != null && detail == Detail.WANT);
        if (selected == null) {
            d.clipped(t("Select an item on the left"), dx, cy, dw, Theme.MUTED);
            return;
        }
        PriceBook.Entry e = Config.prices.find(selected, anyVariant(selected));
        ItemStack icon = ItemPrices.icon(itemId(selected));
        d.fill(dx, cy - 1, 26, 26, Theme.BLACK);
        d.fill(dx + 1, cy, 24, 24, Theme.CARD);
        d.item(icon, dx + 3, cy + 2, 20);
        d.clipped(nameOf(selected), dx + 31, cy + 8, dw - 31, Theme.TEXT);
        cy += 30;
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        PriceBook.Order o = e == null ? null : PriceBook.bestOrder(e, now, window);
        cy = stat(d, dx, cy, dw, t("Lowest price"), e == null ? -1 : PriceBook.low(e, now, window), Theme.GREEN);
        cy = stat(d, dx, cy, dw, "Median", e == null ? -1 : PriceBook.median(e, now, window), Theme.TEXT);
        cy = stat(d, dx, cy, dw, t("Best order"), o == null ? -1 : o.unit, Theme.PURPLE) + 3;
        button(d, dx, cy, half(), 15, t("AH search"), false, mx, my, () -> Copy.search("ah", icon));
        button(d, dx + half() + 3, cy, half(), 15, t("Order search"), false, mx, my, () -> Copy.search("order", icon));
        cy += 19;
        int tw = (dw - 4) / 3;
        for (Detail t : Detail.values()) {
            button(d, dx + t.ordinal() * (tw + 2), cy, tw, 15, t(t.title), t == detail, mx, my, () -> {
                detail = t;
                select(selected);
            });
        }
        cy += 19;
        int bottom = y + h - 9;
        switch (detail) {
            case CHART -> drawChart(d, e, dx, cy, dw, bottom - cy);
            case ALERT -> drawAlerts(d, e == null ? -1 : PriceBook.low(e, now, window), dx, cy, dw, bottom, mx, my);
            case WANT -> drawWant(d, dx, cy, dw, bottom, mx, my);
        }
    }

    private int stat(Draw d, int dx, int cy, int dw, String label, double value, int color) {
        String v = value > 0 ? Money.format(value) : "–";
        d.clipped(label, dx, cy, dw - font.width(v) - 4, Theme.MUTED);
        d.text(v, dx + dw - font.width(v), cy, color);
        return cy + 11;
    }

    private void drawAlerts(Draw d, double low, int dx, int cy, int dw, int bottom, int mx, int my) {
        d.clipped(message.isEmpty() ? t("Ping me when it is:") : message, dx, cy, dw, message.isEmpty() ? Theme.MUTED : Theme.RED_LIGHT);
        cy += 11;
        for (PriceRule r : CHOICES) {
            int i = CHOICES.indexOf(r);
            button(d, dx + i % 2 * (half() + 3), cy + i / 2 * 17, half(), 16, t(r.choice), r == alertRule, mx, my, () -> {
                alertRule = r;
                message = "";
            });
        }
        cy += 35;
        boolean any = alertRule == PriceRule.ANY;
        alertBox.setPosition(dx + 1, cy + 1);
        button(d, any ? dx : dx + half() + 3, cy, any ? dw : half(), 16, t(sound), false, mx, my, () -> {
            sound = Toasts.SOUNDS.get((Toasts.SOUNDS.indexOf(sound) + 1) % Toasts.SOUNDS.size());
            Toasts.play(sound);
        });
        cy += 17;
        // One click instead of typing: the current price or a bit better.
        if ((alertRule == PriceRule.BELOW || alertRule == PriceRule.ABOVE) && low > 0 && cy + 33 <= bottom) {
            int bw = (dw - 4) / 3;
            for (int i = 0; i < 3; i++) {
                int percent = (alertRule == PriceRule.BELOW ? -10 : 10) * i;
                button(d, dx + i * (bw + 2), cy, bw, 15, i == 0 ? t("Now") : (percent > 0 ? "+" : "") + percent + " %", false, mx, my,
                        () -> alertBox.setValue(number(Math.round(low * (100 + percent)) / 100d)));
            }
            cy += 17;
        }
        button(d, dx, cy, dw, 16, editing == null ? t("Set alert") : t("Save"), true, mx, my, this::saveAlert);
        cy += 20;
        for (Config.Alert a : Config.alerts.stream().filter(a -> a.key.equals(selected)).toList()) {
            if (cy + 13 > bottom) break; // The rest is in the Alerts tab.
            hit(dx, cy, dw, 13, mx, my, () -> edit(a.key, a));
            d.fill(dx, cy, dw, 13, Theme.BLACK);
            d.fill(dx + 1, cy + 1, dw - 2, 11, a == editing ? Theme.HOVER : Theme.CARD);
            d.clipped(Market.label(a) + " · " + t(a.sound), dx + 4, cy + 3, dw - 22, Theme.TEXT);
            remove(d, dx + dw - 16, cy, 13, a, mx, my);
            cy += 15;
        }
    }

    private void saveAlert() {
        OptionalDouble price = alertRule == PriceRule.ANY ? OptionalDouble.of(0) : price();
        if (price.isEmpty()) return;
        double max = price.getAsDouble();
        if (max <= 0 && alertRule != PriceRule.ANY) {
            message = t("Price e.g. 1.5k");
            return;
        }
        if (Config.alerts.stream().anyMatch(o -> o != editing && o.key.equals(selected) && o.rule == alertRule && o.max == max)) {
            message = t("That alert already exists");
            return;
        }
        Config.Alert a = new Config.Alert();
        a.key = selected;
        a.name = nameOf(selected);
        a.any = editing == null ? anyVariant(selected) : editing.any;
        a.max = max;
        a.rule = alertRule;
        a.sound = sound;
        // A changed alert starts fresh, so it can ping again right away.
        int old = Config.alerts.indexOf(editing);
        if (old < 0) Config.alerts.add(a);
        else Config.alerts.set(old, a);
        editing = null;
        fillForm();
        changed("");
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

    private void changed(String text) {
        message = text;
        builtAt = 0;
        Config.save();
    }

    private void drawWant(Draw d, int dx, int cy, int dw, int bottom, int mx, int my) {
        Config.Want old = want();
        int form = bottom - 52;
        d.clipped(!message.isEmpty() ? message : old == null ? t("Not on the list") : t("On the list"), dx, cy + 1, dw, Theme.MUTED);
        d.clipped(t("Amount"), dx, form + 7, half(), Theme.MUTED);
        d.clipped(t("Max. each"), dx + half() + 3, form + 7, half(), Theme.MUTED);
        alertBox.setX(dx + half() + 4);
        button(d, dx, form + 36, old == null ? dw : half(), 16, old == null ? t("Add to list") : t("Save"), false, mx, my, () -> {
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
            changed(t("Saved"));
            fillForm();
        });
        if (old != null) button(d, dx + half() + 3, form + 36, half(), 16, t("Remove"), false, mx, my, () -> {
            Config.wants.remove(old);
            changed("");
            fillForm();
        });
    }

    /** Median (purple) and lowest price (green) over time. */
    private void drawChart(Draw d, PriceBook.Entry e, int cx, int cy, int cw, int ch) {
        if (ch < 40) return;
        d.fill(cx, cy, cw, ch, Theme.SIDEBAR);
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
        d.clipped(Money.format(max), cx + 3, cy + 2, cw / 2, Theme.MUTED);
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
        if (!(getFocused() instanceof EditBox) && Keys.matches(Modules.MARKET_KEY, e)) {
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
}
