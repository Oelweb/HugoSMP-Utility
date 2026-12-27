package de.hugoutility.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Alle im Auktionshaus und bei den Orders gesehenen Preise. Wird als JSON gespeichert. */
public final class PriceBook {
    public static final long HOUR = 3_600_000L;
    private static final long KEEP_LIVE = 24 * HOUR;
    private static final long KEEP_HISTORY = 30 * 24 * HOUR;

    public static final class Listing {
        public double unit, total;
        public int count;
        public String seller = "";
        public long seen;
    }

    public static final class Order {
        public double unit;
        public long remaining;
        public long seen;
    }

    public static final class Point {
        public long time;
        public double low, median;
    }

    public static final class Entry {
        public String name = "";
        public String item = "";
        public List<Listing> listings = new ArrayList<>();
        public List<Order> orders = new ArrayList<>();
        public List<Point> history = new ArrayList<>();
    }

    public record Flip(String key, Entry entry, double buy, double sell, long amount, double profit) {}

    public Map<String, Entry> items = new TreeMap<>();

    private Entry entry(String key, String item, String name) {
        Entry e = items.computeIfAbsent(key, k -> new Entry());
        e.item = item;
        e.name = name;
        return e;
    }

    /** @return true, wenn das Angebot neu ist */
    public boolean addListing(String key, String item, String name, LoreParser.Listing p, int count, long now) {
        Entry e = entry(key, item, name);
        Listing found = null;
        for (Listing l : e.listings) {
            if (l.total == p.total() && l.count == count && l.seller.equals(p.seller())) found = l;
        }
        boolean isNew = found == null;
        if (isNew) {
            found = new Listing();
            found.unit = p.unit();
            found.total = p.total();
            found.count = count;
            found.seller = p.seller();
            e.listings.add(found);
        }
        found.seen = now;
        updateHistory(e, now);
        return isNew;
    }

    public void addOrder(String key, String item, String name, LoreParser.Order p, long now) {
        Entry e = entry(key, item, name);
        // Fortschritt ändert sich ständig, deshalb zählt der Stückpreis als Identität.
        // shortcut: zwei Orders mit exakt gleichem Preis zählen als eine, trennen sobald die Lore einen Besteller liefert.
        e.orders.removeIf(o -> o.unit == p.unit());
        Order o = new Order();
        o.unit = p.unit();
        o.remaining = p.remaining();
        o.seen = now;
        e.orders.add(o);
    }

    private static void updateHistory(Entry e, long now) {
        long bucket = now - now % HOUR;
        Point p = e.history.isEmpty() ? null : e.history.getLast();
        if (p == null || p.time != bucket) {
            p = new Point();
            p.time = bucket;
            e.history.add(p);
        }
        p.low = low(e, now, HOUR);
        p.median = median(e, now, HOUR);
    }

    /** @param any alle Varianten zusammen (z. B. jede Verzauberung); null, wenn nichts bekannt ist */
    public Entry find(String key, boolean any) {
        if (!any) return items.get(key);
        Entry all = null;
        for (Map.Entry<String, Entry> me : items.entrySet()) {
            if (!same(key, true, me.getKey())) continue;
            if (all == null) all = new Entry();
            all.name = me.getValue().name;
            all.item = me.getValue().item;
            all.listings.addAll(me.getValue().listings);
            all.orders.addAll(me.getValue().orders);
        }
        return all;
    }

    public static boolean same(String wanted, boolean any, String key) {
        return key.equals(wanted) || any && key.startsWith(wanted + "|");
    }

    /**
     * Verkaufspreis pro Stück knapp unter dem günstigsten Angebot, aber nie unter 60 % vom Median, damit ein
     * einzelnes Schleuderangebot den Preis nicht mitzieht. Ohne Angebote zählt die beste Order, sonst -1.
     */
    public static double suggest(Entry e, double undercutPercent, long now, long window) {
        double low = low(e, now, window);
        if (low > 0) return Math.max(low, median(e, now, window) * 0.6) * (1 - undercutPercent / 100);
        Order o = bestOrder(e, now, window);
        return o == null ? -1 : o.unit;
    }

    /** Günstigster Stückpreis im Zeitfenster oder -1. */
    public static double low(Entry e, long now, long window) {
        return e.listings.stream().filter(l -> now - l.seen <= window).mapToDouble(l -> l.unit).min().orElse(-1);
    }

    public static double median(Entry e, long now, long window) {
        double[] v = e.listings.stream().filter(l -> now - l.seen <= window).mapToDouble(l -> l.unit).sorted().toArray();
        if (v.length == 0) return -1;
        return v.length % 2 == 1 ? v[v.length / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
    }

    /** Mindestens 20 % unter dem üblichen Preis. */
    public static boolean isDeal(double unit, double median) {
        return unit > 0 && unit <= median * 0.8;
    }

    /** Änderung des Medians in Prozent gegenüber dem ältesten Wert der letzten 7 Tage; NaN ohne Vergleichswert. */
    public static double trend(Entry e, long now) {
        List<Point> p = e.history.stream().filter(x -> x.median > 0 && now - x.time <= 7 * 24 * HOUR).toList();
        return p.size() < 2 ? Double.NaN : (p.getLast().median / p.getFirst().median - 1) * 100;
    }

    public static int samples(Entry e, long now, long window) {
        return (int) e.listings.stream().filter(l -> now - l.seen <= window).count();
    }

    public static long lastSeen(Entry e) {
        return e.listings.stream().mapToLong(l -> l.seen).max().orElse(0);
    }

    public static Order bestOrder(Entry e, long now, long window) {
        return e.orders.stream().filter(o -> now - o.seen <= window && o.remaining != 0)
                .max(Comparator.comparingDouble(o -> o.unit)).orElse(null);
    }

    /**
     * Preis, der einen Alarm erfüllt, oder -1. ABOVE vergleicht den günstigsten AH-Preis und die beste Order,
     * sonst würde jedes einzelne überteuerte Angebot zählen.
     */
    public static double reached(Entry e, PriceRule rule, double target, double tolerance, long now, long window) {
        if (rule == PriceRule.ABOVE) {
            Order o = bestOrder(e, now, window);
            double best = Math.max(low(e, now, window), o == null ? -1 : o.unit);
            return rule.matches(best, target, tolerance) ? best : -1;
        }
        return e.listings.stream().filter(l -> now - l.seen <= window && rule.matches(l.unit, target, tolerance))
                .mapToDouble(l -> l.unit).min().orElse(-1);
    }

    /** Liefersteuer laut Ingame-Guide: 1 % bis 10.000, 2 % bis 1 Mio., darüber 3 %. */
    public static double afterTax(double amount) {
        return amount * (amount <= 10_000 ? 0.99 : amount <= 1_000_000 ? 0.98 : 0.97);
    }

    /** Angebote, die billiger sind, als die beste Order nach Steuer zahlt. */
    public List<Flip> flips(long now, long window) {
        List<Flip> out = new ArrayList<>();
        for (Map.Entry<String, Entry> me : items.entrySet()) {
            Entry e = me.getValue();
            Order o = bestOrder(e, now, window);
            if (o == null) continue;
            long left = o.remaining < 0 ? Long.MAX_VALUE : o.remaining;
            long amount = 0;
            double cost = 0;
            List<Listing> cheap = e.listings.stream().filter(l -> now - l.seen <= window && l.unit < o.unit)
                    .sorted(Comparator.comparingDouble(l -> l.unit)).toList();
            for (Listing l : cheap) {
                if (l.count > left) continue; // Nur ganze Angebote sind kaufbar.
                if (afterTax(l.count * o.unit) <= l.total) continue;
                amount += l.count;
                left -= l.count;
                cost += l.total;
            }
            double profit = afterTax(amount * o.unit) - cost;
            if (amount > 0 && profit > 0) out.add(new Flip(me.getKey(), e, cost / amount, o.unit, amount, profit));
        }
        out.sort(Comparator.comparingDouble(Flip::profit).reversed());
        return out;
    }

    public void prune(long now) {
        for (Entry e : items.values()) {
            e.listings.removeIf(l -> now - l.seen > KEEP_LIVE);
            e.orders.removeIf(o -> now - o.seen > KEEP_LIVE);
            e.history.removeIf(p -> now - p.time > KEEP_HISTORY);
        }
        items.values().removeIf(e -> e.listings.isEmpty() && e.orders.isEmpty() && e.history.isEmpty());
    }
}
