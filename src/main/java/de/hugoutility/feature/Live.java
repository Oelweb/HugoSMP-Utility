package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.gui.LiveScreen;
import de.hugoutility.logic.LoreParser;
import de.hugoutility.logic.PriceBook;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Shows the page of /ah or /order that is open on the server in our own window. Every request is one click of the
 * player; nothing repeats by itself, because the server forbids macros.
 */
public final class Live {
    /** @param remaining open amount of an order, -1 if unknown @param usual median, -1 with too few offers */
    public record Offer(Slot slot, ItemStack stack, String key, String name, double unit, long remaining, double usual) {}

    private static final long TIMEOUT = 8000, PAUSE = 1000;
    public static boolean orders;
    public static String query = "";
    private static AbstractContainerScreen<?> page;
    private static boolean waiting;
    private static long askedAt, readAt, loadedAt;
    private static List<Offer> offers = List.of();
    private static Slot markedSlot;
    private static String markedKey = "";

    private Live() {}

    /** Sends /ah or /order once, as if typed. */
    public static void ask() {
        long now = System.currentTimeMillis();
        if (now - askedAt < PAUSE) return;
        close();
        expect(now);
        Copy.send(((orders ? "order " : "ah ") + query).strip());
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
            if (stack.isEmpty()) continue;
            List<String> lore = ItemPrices.lore(stack);
            LoreParser.Listing listing = orders ? null : LoreParser.listing(lore, stack.getCount());
            LoreParser.Order order = orders ? LoreParser.order(lore) : null;
            if (listing == null && order == null) continue;
            PriceBook.Entry e = ItemPrices.entry(stack);
            double usual = e == null || PriceBook.samples(e, now, window) < 3 ? -1 : PriceBook.median(e, now, window);
            out.add(new Offer(slot, stack, ItemPrices.key(stack), ItemPrices.name(stack), orders ? order.unit() : listing.unit(), orders ? order.remaining() : -1, usual));
        }
        Comparator<Offer> cheap = Comparator.comparingDouble(Offer::unit);
        out.sort(orders ? cheap.reversed() : cheap);
        return offers = out;
    }

    private static List<Slot> chest() {
        return page.getMenu().slots.stream().filter(s -> s.container != Minecraft.getInstance().player.getInventory()).toList();
    }

    /** The button of the server for the next (1) or previous (-1) page, or null. */
    private static Slot arrow(int direction) {
        if (!open()) return null;
        List<Slot> chest = chest();
        // Only the last row, and nothing with a price: a listing may carry any name.
        for (Slot s : chest.subList(Math.max(0, chest.size() - 9), chest.size())) {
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
        Market.onCommand(orders ? "order" : "ah"); // The new page may have a title that gives nothing away.
        Compat.click(page.getMenu().containerId, arrow.index);
    }

    /** Back to the window of the server with the offer marked; buying stays a click there. */
    public static void show(Offer offer) {
        if (!open()) return;
        waiting = false;
        markedSlot = offer == null ? null : offer.slot;
        markedKey = offer == null ? "" : offer.key;
        Compat.open(page);
    }

    static boolean marked(Slot slot) {
        return slot == markedSlot && ItemPrices.key(slot.getItem()).equals(markedKey);
    }

    /** Our window is not a container for the game, so the server has to be told. */
    public static void close() {
        boolean open = open();
        waiting = false;
        page = null;
        offers = List.of();
        if (!open) return;
        var player = Minecraft.getInstance().player;
        player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        player.containerMenu = player.inventoryMenu;
    }
}
