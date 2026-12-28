package de.hugoutility.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** All prices seen in the auction house and at the orders. Stored as JSON. */
public final class PriceBook {
    public static final long HOUR = 3_600_000L;
    private static final long KEEP_LIVE = 24 * HOUR;
    /** So many times the usual price is a joke. */
    private static final double JOKE = 5;
    /** Listings seen within this time belong to the same look through the auction house. */
    private static final long SAME_VISIT = 10 * 60_000;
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

    /** @return true if the listing is new */
    public boolean addListing(String key, String item, String name, LoreParser.Listing p, int count, long now) {
        Entry e = entry(key, item, name);
        Listing found = null;
        for (Listing l : e.listings) {
            if (l.total != p.total() || l.count != count) continue;
            if (l.seller.equals(p.seller())) {
                found = l;
                break;
            }
            if (l.seller.isEmpty()) found = l; // From another player, who does not send the seller.
        }
        boolean isNew = found == null;
        if (isNew) {
            found = new Listing();
            found.unit = p.unit();
            found.total = p.total();
            found.count = count;
            e.listings.add(found);
        }
        found.seller = p.seller();
        found.seen = now;
        updateHistory(e, now);
        return isNew;
    }

    /** Which one of the listings with the same amount and price this is. */
    public int twin(String key, LoreParser.Listing p, int count, long now) {
        int n = 0;
        for (Listing l : items.get(key).listings) {
            if (l.total != p.total() || l.count != count || now - l.seen > SAME_VISIT) continue;
            if (l.seller.equals(p.seller())) break;
            n++;
        }
        return n;
    }

    /** A price another player saw. @return true if it is new here */
    public boolean addShared(SharedPrice p, String item, String name, long now) {
        long seen = now - p.age() * 1000;
        Entry e = entry(p.key(), item, name);
        if (p.order()) {
            if (e.orders.stream().anyMatch(o -> o.unit == p.price() && o.seen >= seen)) return false;
            addOrder(p.key(), item, name, new LoreParser.Order(p.price(), p.amount()), seen);
            return true;
        }
        List<Listing> same = e.listings.stream().filter(l -> l.total == p.price() && l.count == p.amount()).toList();
        boolean isNew = same.size() <= p.twin();
        Listing l = isNew ? new Listing() : same.get(p.twin());
        if (isNew) {
            l.unit = p.price() / p.amount();
            l.total = p.price();
            l.count = (int) p.amount();
            e.listings.add(l);
        }
        l.seen = Math.max(l.seen, seen);
        if (now - seen < HOUR) updateHistory(e, now);
        return isNew;
    }

    public void addOrder(String key, String item, String name, LoreParser.Order p, long now) {
        Entry e = entry(key, item, name);
        // Progress changes all the time, so the unit price serves as identity.
        // shortcut: two orders with exactly the same price count as one, separate them once the lore names a buyer.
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

    /** @param any all variants together (e.g. every enchantment); null if nothing is known */
    public Entry find(String key, boolean any) {
        return any ? find(k -> same(key, true, k)) : items.get(key);
    }

    /** Everything with a matching key together; null if nothing is known. */
    public Entry find(Predicate<String> wanted) {
        Entry all = null;
        for (Map.Entry<String, Entry> me : items.entrySet()) {
            if (!wanted.test(me.getKey())) continue;
            if (all == null) all = new Entry();
            all.name = me.getValue().name;
            all.item = me.getValue().item;
            all.listings.addAll(me.getValue().listings);
            all.orders.addAll(me.getValue().orders);
        }
        return all;
    }

    /** Like find, but without joke offers. */
    public Entry findSerious(Predicate<String> wanted, long now, long window) {
        Entry all = find(wanted);
        if (all == null) return null;
        all.listings.clear();
        items.forEach((key, e) -> {
            if (!wanted.test(key)) return;
            double limit = jokeLimit(key, now, window);
            e.listings.stream().filter(l -> l.unit <= limit).forEach(all.listings::add);
        });
        return all;
    }

    public static boolean same(String wanted, boolean any, String key) {
        return key.equals(wanted) || any && key.startsWith(wanted + "|");
    }

    /**
     * Selling price per item just below the cheapest listing, but never below 60 % of the median, so that a
     * single dumping offer does not drag the price down. Without listings the best order counts, otherwise -1.
     */
    public static double suggest(Entry e, double undercutPercent, long now, long window) {
        double low = low(e, now, window);
        if (low > 0) return Math.max(low, median(e, now, window) * 0.6) * (1 - undercutPercent / 100);
        Order o = bestOrder(e, now, window);
        return o == null ? -1 : o.unit;
    }

    /** Lowest unit price within the time window or -1. */
    public static double low(Entry e, long now, long window) {
        return e.listings.stream().filter(l -> now - l.seen <= window).mapToDouble(l -> l.unit).min().orElse(-1);
    }

    public static double median(Entry e, long now, long window) {
        double[] v = e.listings.stream().filter(l -> now - l.seen <= window).mapToDouble(l -> l.unit).sorted().toArray();
        if (v.length == 0) return -1;
        return v.length % 2 == 1 ? v[v.length / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
    }

    /** At least 20 % below the usual price. */
    public static boolean isDeal(double unit, double median) {
        return unit > 0 && unit <= median * 0.8;
    }

    /** Change of the median in percent compared to the oldest value of the last 7 days; NaN without one. */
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
     * What the item usually costs, 0 if unknown. A single joke offer (a diamond axe for 90 million) must not count:
     * nobody pays more than for a better one, and enchanted items need three offers or a price near their other variants.
     */
    public double usual(String key, long now, long window) {
        return rate(key, now, window)[0];
    }

    /** Offers above this are jokes. Without anything to compare with there is no limit. */
    public double jokeLimit(String key, long now, long window) {
        double[] r = rate(key, now, window);
        return r[0] > 0 ? JOKE * r[0] : r[1] > 0 ? JOKE * r[1] : Double.MAX_VALUE;
    }

    /** Usual price and the median of the other variants, each 0 if unknown. */
    private double[] rate(String key, long now, long window) {
        Entry e = items.get(key);
        if (e == null) return new double[2];
        double price = median(e, now, samples(e, now, window) >= 3 ? window : KEEP_LIVE);
        if (price <= 0) {
            double[] old = e.history.stream().mapToDouble(p -> p.median).filter(m -> m > 0).sorted().toArray();
            price = old.length == 0 ? 0 : old[old.length / 2];
        }
        Map<String, Integer> own = EnchantMatch.parse(key);
        String item = key.split("\\|")[0];
        if (price <= 0 || own.isEmpty() && !key.equals(item)) return new double[] {Math.max(0, price), 0}; // Potions, heads and filled boxes have no better variants.
        List<Double> others = new ArrayList<>();
        for (Map.Entry<String, Entry> me : items.entrySet()) {
            if (me.getKey().equals(key) || !same(item, true, me.getKey())) continue;
            Map<String, Integer> have = EnchantMatch.parse(me.getKey());
            double other = have.isEmpty() && !me.getKey().equals(item) ? -1 : median(me.getValue(), now, KEEP_LIVE);
            if (other <= 0) continue;
            others.add(other);
            if (EnchantMatch.AT_LEAST.matches(own, have)) price = Math.min(price, other);
        }
        others.sort(null);
        double reference = others.isEmpty() ? 0 : others.get(others.size() / 2);
        boolean trusted = own.isEmpty() || samples(e, now, KEEP_LIVE) >= 3 || price <= JOKE * reference;
        return new double[] {trusted ? price : 0, reference};
    }

    /**
     * Price that satisfies an alert, or -1. ABOVE compares the cheapest AH price and the best order,
     * otherwise every single overpriced listing would count.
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

    /** Delivery tax according to the in-game guide: 1 % up to 10,000, 2 % up to 1 million, 3 % above. */
    public static double afterTax(double amount) {
        return amount * (amount <= 10_000 ? 0.99 : amount <= 1_000_000 ? 0.98 : 0.97);
    }

    /** Listings that are cheaper than what the best order pays after tax. */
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
                if (l.count > left) continue; // Only whole listings can be bought.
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
        // Left over from versions before 1.23.1, see SharedPrice.valid.
        if (items.containsKey("minecraft:paper")) items.get("minecraft:paper").listings.removeIf(l -> l.seller.isEmpty());
        for (Entry e : items.values()) {
            e.listings.removeIf(l -> now - l.seen > KEEP_LIVE);
            e.orders.removeIf(o -> now - o.seen > KEEP_LIVE);
            e.history.removeIf(p -> now - p.time > KEEP_HISTORY);
        }
        items.values().removeIf(e -> e.listings.isEmpty() && e.orders.isEmpty() && e.history.isEmpty());
    }
}
