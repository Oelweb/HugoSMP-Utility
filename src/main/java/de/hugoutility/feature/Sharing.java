package de.hugoutility.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.ConsentScreen;
import de.hugoutility.gui.LiveScreen;
import de.hugoutility.gui.MarketScreen;
import de.hugoutility.logic.SharedPrice;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Prices a player sees in /ah and /order also reach the others with the mod. It only passes on pages somebody opened;
 * it never opens one itself, because the server forbids macros. Searches on request are done by our bot, which the HugoSMP team allowed.
 */
public final class Sharing {
    private static final int PAUSE = 15_000, WATCHING = 5_000, SOON = 1_000, SEARCHING = 60_000, RETRY = 60_000, PAGE = 100, MAX_WAITING = 1000;

    /** Seen, but not sent yet. The key leaves out the open amount of an order, so only the newest one is sent. */
    private static final Map<String, SharedPrice> WAITING = new LinkedHashMap<>();
    private static long since, next;
    private static boolean busy, asked, bot;
    /** The bot was asked to look something up, 0 once it is done. */
    private static long lookedUpAt;
    /** The server knows about that request. */
    private static boolean accepted;

    private Sharing() {}

    /** Turned on, but the player has not agreed yet. */
    static boolean asks() {
        return Modules.MARKET.on && Modules.MARKET_SHARE.value && !Config.sharingAsked;
    }

    static boolean asked() {
        return asked;
    }

    static void ask(Screen title) {
        asked = true;
        Compat.open(ConsentScreen.prices(title));
    }

    public static void answer(boolean on) {
        Modules.MARKET_SHARE.value = on;
        Config.sharingAsked = true;
        Config.save();
    }

    private static boolean active() {
        return Modules.MARKET_SHARE.value && Config.sharingAsked && here();
    }

    /** It would work here, but the player has not agreed or turned it off. */
    public static boolean off() {
        return here() && !active();
    }

    /** Other servers have prices of their own. */
    private static boolean here() {
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null || !Modules.MARKET.on) return false;
        String host = server.ip.toLowerCase(Locale.ROOT).replaceFirst("\\.?(:\\d+)?$", "");
        return host.equals("hugosmp.net") || host.endsWith(".hugosmp.net");
    }

    public static boolean canLookUp() {
        return bot && active();
    }

    public static boolean lookingUp() {
        return System.currentTimeMillis() - lookedUpAt < SEARCHING;
    }

    /** Asks the bot to go through all pages for this item. What it finds arrives like every other shared price. */
    public static void lookUp(String item, boolean order) {
        if (!active()) return;
        lookedUpAt = System.currentTimeMillis();
        accepted = false;
        JsonObject body = new JsonObject();
        body.addProperty("item", item);
        body.addProperty("order", order);
        Friends.call("/want", body, s -> s, s -> {
            accepted = true;
            next = Math.min(next, System.currentTimeMillis() + SOON);
        }, () -> lookedUpAt = 0);
    }

    static void saw(SharedPrice p) {
        if (!p.valid() || !active()) return;
        if (WAITING.size() < MAX_WAITING) WAITING.put(p.order() + p.key() + (p.order() ? "" : "x" + p.amount()) + "=" + p.price() + "#" + p.twin(), p);
    }

    static void tick() {
        if (!active()) {
            WAITING.clear();
            bot = false;
            return;
        }
        if (busy || System.currentTimeMillis() < next) return;
        busy = true;
        List<Map.Entry<String, SharedPrice>> sent = WAITING.entrySet().stream().limit(PAGE).map(Map.Entry::copyOf).toList();
        JsonArray seen = new JsonArray();
        sent.forEach(e -> seen.add(e.getValue().json()));
        JsonObject body = new JsonObject();
        body.addProperty("since", since);
        body.add("seen", seen);
        long search = accepted ? lookedUpAt : -1;
        Friends.call("/prices", body, SharedPrice::parse, answer -> {
            busy = false;
            if (search == lookedUpAt && !answer.searching() && !answer.more()) lookedUpAt = 0;
            sent.forEach(e -> WAITING.remove(e.getKey(), e.getValue()));
            since = answer.next();
            bot = answer.bot();
            boolean watching = Compat.screen() instanceof MarketScreen || Compat.screen() instanceof LiveScreen;
            next = System.currentTimeMillis() + (answer.more() || !WAITING.isEmpty() || lookingUp() ? SOON : watching ? WATCHING : PAUSE);
            if (active()) Market.shared(answer.prices());
        }, () -> {
            busy = bot = false;
            next = System.currentTimeMillis() + RETRY;
        });
    }
}
