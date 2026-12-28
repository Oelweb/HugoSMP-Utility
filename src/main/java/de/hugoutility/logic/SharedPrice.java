package de.hugoutility.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A price from /ah or /order as it goes to our server and back.
 *
 * @param amount items in a listing, or the open amount of an order (-1 if unknown)
 * @param price of the whole listing, or per item for an order
 * @param twin number among listings with the same amount and price; tells them apart without the seller
 * @param age seconds since somebody saw it, 0 when sending
 */
public record SharedPrice(boolean order, String key, long amount, double price, int twin, long age) {
    /** Item, enchantments, potion. Heads, spawners and filled boxes have free text or a price of their own and stay here. */
    private static final Pattern KEY = Pattern.compile("minecraft:[a-z0-9_]{1,60}(\\|[a-z0-9_.:/-]{1,60}=\\d{1,3}(,[a-z0-9_.:/-]{1,60}=\\d{1,3}){0,40})?(\\|minecraft:[a-z0-9_]{1,60})?");
    private static final int TWINS = 10;

    /** @param next where the next request continues @param more there is more to fetch right away @param bot can prices be looked up on request? */
    public record Answer(long next, boolean more, boolean bot, boolean searching, List<SharedPrice> prices) {}

    public boolean valid() {
        // Special items of the server are paper with another look, and versions before 1.23.1 took a statistics button for an offer.
        return !key.equals("minecraft:paper") && KEY.matcher(key).matches() && Double.isFinite(price) && price > 0 && price <= 1e15 && twin >= 0 && twin < TWINS && age >= 0
                && (order ? amount >= -1 : amount >= 1 && amount <= 99);
    }

    public JsonArray json() {
        JsonArray a = new JsonArray();
        a.add(order);
        a.add(key);
        a.add(amount);
        a.add(price);
        a.add(twin);
        return a;
    }

    /** Anything odd is left out. */
    public static Answer parse(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        List<SharedPrice> prices = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("prices")) {
            JsonArray a = e.getAsJsonArray();
            SharedPrice p = new SharedPrice(a.get(0).getAsBoolean(), a.get(1).getAsString(), a.get(2).getAsLong(), a.get(3).getAsDouble(), a.get(4).getAsInt(), a.get(5).getAsLong());
            if (p.valid()) prices.add(p);
        }
        return new Answer(o.get("next").getAsLong(), o.get("more").getAsBoolean(), o.has("bot") && o.get("bot").getAsBoolean(), o.has("searching") && o.get("searching").getAsBoolean(), prices);
    }
}
