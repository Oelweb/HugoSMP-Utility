package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.LiveScreen;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.LoreParser;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.Typo;
import de.hugoutility.logic.Wish;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Shows the page of /ah or /order that is open on the server in our own window. Every request is one click of the
 * player; nothing repeats by itself, because the server forbids macros.
 */
public final class Live {
    /** @param slot null for an offer on another page @param remaining open amount of an order, -1 if unknown @param usual median, -1 with too few offers */
    public record Offer(Slot slot, ItemStack stack, String key, String name, double unit, long remaining, double usual, EnchantMatch.Maxed maxed) {
        /** Stays the same while the list is read again and again. */
        public Object id() {
            return slot != null ? slot : key + "@" + unit + "x" + stack.getCount();
        }
    }

    private static final long TIMEOUT = 8000, PAUSE = 1000, JUST_NOW = 2 * 60_000;
    public static boolean orders;
    /** Only enchanted items, the most complete ones first. */
    private static boolean enchanted;
    /** Best price of this search over all pages opened so far. @param page counted from the first one */
    private record Best(double unit, int page) {}
    private static Best best;
    private static int pageNumber = 1;
    /** Name that was searched for, if it is the full name of an item; otherwise null. */
    private static String exact, itemId, meant;
    /** Item with enchantments that was searched for, otherwise null. */
    private static Wish wish;
    /** Offer from another page the player wants to get to, and whether the search is already narrowed down to it. */
    private static Offer target;
    private static boolean narrowed;
    public static String query = "";
    private static AbstractContainerScreen<?> page;
    private static boolean waiting;
    private static long askedAt, readAt, loadedAt, searchedAt;
    private static List<Offer> offers = List.of();
    private static Slot markedSlot;
    private static String markedKey = "";
    /** Price check of a chest: its items, and what still has to be searched. */
    private static List<ItemStack> checked = List.of(), queue = List.of();
    private static int done;
    private static String total = "";
    private static long totalAt;

    private Live() {}

    /** Sends /ah or /order once, as if typed. */
    public static boolean ask() {
        long now = System.currentTimeMillis();
        if (now - askedAt < PAUSE) return false;
        close();
        best = null;
        pageNumber = 1;
        Item item = BuiltInRegistries.ITEM.stream().filter(i -> named(i, query)).findFirst().orElse(null);
        exact = item == null ? null : query;
        wish = item != null ? null : ItemPrices.wish(query);
        itemId = item != null ? BuiltInRegistries.ITEM.getKey(item).toString() : wish != null ? wish.item() : null;
        target = null;
        narrowed = false;
        meant = itemId != null ? null : Typo.closest(query, BuiltInRegistries.ITEM.stream().flatMap(i -> Stream.of(Language.getInstance().getOrDefault(i.getDescriptionId()), Copy.translate(i.getDescriptionId()))).toList());
        searchedAt = now;
        if (itemId != null) Sharing.lookUp(wish == null ? itemId : wish.key(), orders);
        expect(now);
        Copy.send(((orders ? "order " : "ah ") + (wish == null ? query : ItemPrices.searchTerm(wish.key()))).strip());
        return true;
    }

    /**
     * One step towards an offer on another page: first search for exactly this variant, then sort by price, then turn the page.
     * Every step is one click of the player. Once the offer is there, its page opens by itself with the offer marked.
     */
    public static void goTo(Offer offer) {
        long now = System.currentTimeMillis();
        if (now - askedAt < PAUSE) return;
        target = offer;
        if (!narrowed || !open()) {
            close();
            best = null;
            pageNumber = 1;
            narrowed = true;
            expect(now);
            Copy.send((orders ? "order " : "ah ") + ItemPrices.searchTerm(offer.key));
            return;
        }
        for (Slot s : lastRow()) {
            if (LoreParser.sorted(s.getItem().getHoverName().getString(), ItemPrices.lore(s.getItem()), orders) != 0) continue;
            expect(now);
            pageNumber = 1;
            Market.onCommand(orders ? "order" : "ah");
            Compat.click(page.getMenu().containerId, s.index);
            return;
        }
        turn(1);
    }

    /** Offer the player is on the way to, or null. */
    public static Offer target() {
        return target;
    }

    private static boolean same(Offer a, Offer b) {
        return a.key.equals(b.key) && Math.abs(a.unit - b.unit) <= b.unit / 1000 && (orders || a.stack.getCount() == b.stack.getCount());
    }

    private static void expect(long now) {
        askedAt = loadedAt = now;
        readAt = 0;
        waiting = true;
    }

    /** Our window takes over the page it asked for. */
    static void take(AbstractContainerScreen<?> screen, boolean list) {
        boolean ours = waiting && list && System.currentTimeMillis() - askedAt < TIMEOUT;
        waiting = false;
        if (!ours) return;
        page = screen;
        loadedAt = System.currentTimeMillis();
        readAt = 0;
        Compat.openNextTick(new LiveScreen());
    }

    /** Is the page still open on the server? */
    public static boolean open() {
        Minecraft mc = Minecraft.getInstance();
        return page != null && mc.player != null && mc.player.containerMenu == page.getMenu();
    }

    public static boolean searching() {
        return waiting && page == null && System.currentTimeMillis() - askedAt < TIMEOUT;
    }

    /** Item name that was probably meant, or null. */
    public static String meant() {
        return meant;
    }

    /** Asked, but the server opened nothing. */
    public static boolean unanswered() {
        return waiting && page == null && !searching();
    }

    public static boolean loaded() {
        return page != null;
    }

    public static long age() {
        return System.currentTimeMillis() - loadedAt;
    }

    /** Best price first. */
    public static List<Offer> offers() {
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        if (!open() || now - readAt < 250) return offers;
        readAt = now;
        List<Offer> out = new ArrayList<>();
        for (Slot slot : chest()) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || exact != null && !named(stack.getItem(), exact) || wish != null && !wish.matches(ItemPrices.key(stack))) continue;
            List<String> lore = ItemPrices.lore(stack);
            LoreParser.Listing listing = orders ? null : LoreParser.listing(lore, stack.getCount());
            LoreParser.Order order = orders ? LoreParser.order(lore) : null;
            if (listing == null && order == null) continue;
            EnchantMatch.Maxed maxed = enchanted() ? ItemPrices.maxed(stack) : EnchantMatch.Maxed.NONE;
            if (enchanted() && maxed.count() == 0) continue;
            PriceBook.Entry e = ItemPrices.entry(stack);
            double usual = e == null || PriceBook.samples(e, now, window) < 3 ? -1 : PriceBook.median(e, now, window);
            out.add(new Offer(slot, stack, ItemPrices.key(stack), ItemPrices.name(stack), orders ? order.unit() : listing.unit(), orders ? order.remaining() : -1, usual, maxed));
        }
        Offer arrived = target == null ? null : out.stream().filter(o -> same(o, target)).findFirst().orElse(null);
        if (arrived != null) {
            mark(arrived);
            Compat.openNextTick(page);
        }
        if (itemId != null && !checking()) addElsewhere(out, now, window);
        Comparator<Offer> cheap = Comparator.comparingDouble(Offer::unit);
        out.sort(Comparator.comparingDouble((Offer o) -> -o.maxed.share()).thenComparing(orders ? cheap.reversed() : cheap));
        for (Offer o : out) {
            if (o.slot == null || enchanted() && !o.maxed.full()) continue;
            if (best == null || (orders ? o.unit > best.unit : o.unit < best.unit)) best = new Best(o.unit, pageNumber);
        }
        return offers = out;
    }

    /** What the bot, other players or an earlier page showed since shortly before this search, without what is on the open page. */
    private static void addElsewhere(List<Offer> out, long now, long window) {
        List<Offer> here = List.copyOf(out);
        Config.prices.items.forEach((key, e) -> {
            if (!PriceBook.same(itemId, true, key) || wish != null && !wish.matches(key)) return;
            EnchantMatch.Maxed maxed = enchanted() ? ItemPrices.maxed(ItemPrices.icon(itemId), key) : EnchantMatch.Maxed.NONE;
            if (enchanted() && maxed.count() == 0) return;
            double usual = PriceBook.samples(e, now, window) < 3 ? -1 : PriceBook.median(e, now, window);
            Map<Object, Offer> found = new LinkedHashMap<>();
            if (orders) e.orders.stream().filter(o -> now - o.seen <= recent(now) && o.remaining != 0).map(o -> elsewhere(key, 1, o.unit, o.remaining, usual, maxed)).forEach(o -> found.put(o.id(), o));
            else e.listings.stream().filter(l -> now - l.seen <= recent(now)).map(l -> elsewhere(key, l.count, l.unit, -1, usual, maxed)).forEach(o -> found.put(o.id(), o));
            for (Offer o : found.values()) {
                if (here.stream().noneMatch(h -> same(h, o))) out.add(o);
            }
        });
    }

    private static Offer elsewhere(String key, int count, double unit, long remaining, double usual, EnchantMatch.Maxed maxed) {
        ItemStack stack = ItemPrices.icon(itemId);
        stack.setCount(count);
        return new Offer(null, stack, key, ItemPrices.nameOf(key), unit, remaining, usual, maxed);
    }

    /** Counts from the search on, so that nothing disappears while somebody reads the list. */
    private static long recent(long now) {
        return now - searchedAt + JUST_NOW;
    }

    /** Best price of all pages opened in this search, -1 without one. With the enchantment filter only complete items count. */
    public static double best() {
        return best == null ? -1 : best.unit;
    }

    /** Best price on any page a moment ago, if it beats everything opened here; otherwise -1. */
    public static double elsewhere() {
        if (itemId == null || enchanted()) return -1;
        PriceBook.Entry all = wish == null ? Config.prices.find(itemId, true) : Config.prices.find(wish::matches);
        if (all == null) return -1;
        long now = System.currentTimeMillis();
        PriceBook.Order order = PriceBook.bestOrder(all, now, recent(now));
        double price = !orders ? PriceBook.low(all, now, recent(now)) : order == null ? -1 : order.unit;
        return price > 0 && (best == null || (orders ? price > best.unit : price < best.unit)) ? price : -1;
    }

    /** Page with the best price, 0 if it is the open one. */
    public static int otherPage() {
        return best == null || best.page == pageNumber ? 0 : best.page;
    }

    /** The server also finds a crossbow for "Bow"; with the full name of an item only that item is wanted. */
    private static boolean named(Item item, String name) {
        return name.equalsIgnoreCase(Copy.translate(item.getDescriptionId())) || name.equalsIgnoreCase(Language.getInstance().getOrDefault(item.getDescriptionId()));
    }

    /** A price check needs every offer. */
    public static boolean enchanted() {
        return enchanted && !checking();
    }

    public static void toggleEnchanted() {
        enchanted = !enchanted;
        best = null;
        readAt = 0;
    }

    private static List<Slot> chest() {
        return page.getMenu().slots.stream().filter(s -> s.container != Minecraft.getInstance().player.getInventory()).toList();
    }

    private static List<Slot> lastRow() {
        List<Slot> chest = chest();
        return chest.subList(Math.max(0, chest.size() - 9), chest.size());
    }

    /** The button of the server for the next (1) or previous (-1) page, or null. */
    private static Slot arrow(int direction) {
        if (!open()) return null;
        // Only the last row, and nothing with a price: a listing may carry any name.
        for (Slot s : lastRow()) {
            ItemStack stack = s.getItem();
            if (stack.isEmpty() || LoreParser.page(stack.getHoverName().getString()) != direction) continue;
            List<String> lore = ItemPrices.lore(stack);
            if (LoreParser.listing(lore, 1) == null && LoreParser.order(lore) == null) return s;
        }
        return null;
    }

    public static boolean canTurn(int direction) {
        return arrow(direction) != null;
    }

    public static void turn(int direction) {
        Slot arrow = arrow(direction);
        long now = System.currentTimeMillis();
        if (arrow == null || now - askedAt < PAUSE / 2) return;
        expect(now);
        pageNumber += direction;
        Market.onCommand(orders ? "order" : "ah"); // The new page may have a title that gives nothing away.
        Compat.click(page.getMenu().containerId, arrow.index);
    }

    /** Back to the window of the server with the offer marked; buying stays a click there. */
    public static void show(Offer offer) {
        if (!open()) return;
        mark(offer);
        Compat.open(page);
    }

    private static void mark(Offer offer) {
        waiting = false;
        target = null;
        markedSlot = offer == null ? null : offer.slot;
        markedKey = offer == null ? "" : offer.key;
    }

    static boolean marked(Slot slot) {
        return slot == markedSlot && ItemPrices.key(slot.getItem()).equals(markedKey);
    }

    /** Our window is not a container for the game, so the server has to be told. */
    public static void close() {
        waiting = false;
        page = null;
        offers = List.of();
        var player = Minecraft.getInstance().player;
        if (player == null || player.containerMenu == player.inventoryMenu) return;
        player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        player.containerMenu = player.inventoryMenu;
    }

    public static void end() {
        checked = queue = List.of();
        target = null;
        close();
    }

    // ---- Price check ----

    /** Looks up everything in a chest, one search per click. */
    static void check(List<ItemStack> chest) {
        LiveScreen screen = new LiveScreen(); // Ends an older check.
        checked = chest.stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
        Map<String, ItemStack> items = new LinkedHashMap<>();
        for (ItemStack s : checked) {
            List<ItemStack> inside = ItemPrices.contents(s).toList();
            // One search by name finds every variant, so each item is needed only once.
            for (ItemStack i : inside.isEmpty() ? List.of(s) : inside) items.putIfAbsent(ItemPrices.id(i), i);
        }
        queue = List.copyOf(items.values());
        done = 0;
        orders = !Modules.VALUE_AH.value;
        Compat.open(screen);
        next();
    }

    public static void next() {
        if (done >= queue.size()) return;
        String before = query;
        query = Copy.searchName(queue.get(done));
        if (ask()) done++;
        else query = before;
    }

    public static boolean checking() {
        return !queue.isEmpty();
    }

    public static int done() {
        return done;
    }

    public static int size() {
        return queue.size();
    }

    /** Name of the next item, or null at the end. */
    public static String upcoming() {
        return done < queue.size() ? Copy.searchName(queue.get(done)) : null;
    }

    /** Value of the chest with the prices known by now; "+" means that some are missing. */
    public static String total() {
        long now = System.currentTimeMillis();
        if (now - totalAt < 500) return total;
        totalAt = now;
        return total = Money.format(checked.stream().mapToDouble(ItemPrices::value).sum()) + (checked.stream().flatMap(ItemPrices::unpriced).findAny().isPresent() ? "+" : "");
    }
}
