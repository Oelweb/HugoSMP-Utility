package de.hugoutility.logic;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;

class LogicTest {
    private static double find(String s) {
        return Money.find(Money.clean(s)).orElse(-1);
    }

    @Test
    void readsMoney() {
        assertEquals(1500, find("Preis: $1,5K"));
        assertEquals(1500, find("$1.5k"));
        assertEquals(47000, find("AH: $47.000 (vor 3 Min)"));
        assertEquals(47000, find("47,000$"));
        assertEquals(1234567, find("$1.234.567"));
        assertEquals(1234.5, find("$1.234,50"));
        assertEquals(1234.5, find("$1,234.50"));
        assertEquals(1.79e9, find("§a$1.79B"), 1);
        assertEquals(12e6, find("12 Mio $"), 1);
        assertEquals(500, find("$500 bezahlt"));
        assertEquals(500, find("$500 mal"));
        assertEquals(-1, find("Diamant x64"));
        assertEquals("geld: 5", Money.clean("§aɢᴇʟᴅ: 5"));
        assertEquals(250000, Money.parse("250k").orElse(-1));
        assertTrue(Money.parse("abc").isEmpty());
        assertTrue(Money.parse("12abc").isEmpty());
    }

    @Test
    void knowsOurServers() {
        for (String s : List.of("hugosmp.net", "HugoPvP.net", " java.hugosmp.net:25565", "hugosmp.net.")) assertTrue(Servers.ours(s), s);
        for (String s : List.of("", "localhost", "nothugosmp.net", "hugosmp.net.example.com", "example.com:25565")) assertFalse(Servers.ours(s), s);
    }

    @Test
    void formatsMoney() {
        assertEquals("$0", Money.format(0));
        assertEquals("$100", Money.format(100));
        assertEquals("$1K", Money.format(1000));
        assertEquals("$1,5K", Money.format(1500));
        assertEquals("$1M", Money.format(999_999));
        assertEquals("-$2,25M", Money.format(-2_250_000));
        assertEquals("$0,5", Money.format(0.5));
        Money.locale = java.util.Locale.US;
        try {
            assertEquals("$1.5K", Money.format(1500));
            assertEquals("$100", Money.format(100));
            assertEquals("$1K", Money.format(1000));
        } finally {
            Money.locale = java.util.Locale.GERMANY;
        }
    }

    @Test
    void readsListing() {
        var l = LoreParser.listing(List.of("Wert: $10", "Preis: $6.400", "Verkäufer: Steve", "Noch 23h"), 64);
        assertEquals(100, l.unit());
        assertEquals("steve", l.seller());
        // The total price wins even if a unit price is listed too.
        assertEquals(6400, LoreParser.listing(List.of("Preis: $6.400", "Stückpreis: $100"), 64).total());
        assertEquals(6400, LoreParser.listing(List.of("$100 pro Stück"), 64).total());
        assertNull(LoreParser.listing(List.of("Klicke zum Sortieren"), 1));
        assertNull(LoreParser.listing(List.of("Kontostand: $500"), 1));
        assertNull(LoreParser.listing(List.of("> Alle Auktionen anzeigen", "Insgesamt ausgegeben: $18,47M", "Insgesamt verdient: $2,11M"), 1));
        assertEquals("Elytra", Typo.closest("Eyltra", List.of("Bow", "Elytra", "Diamond")));
        assertEquals("Diamond Sword", Typo.closest("dimond swrod", List.of("Diamond", "Diamond Sword")));
        assertNull(Typo.closest("bew", List.of("Bow")));
        var items = java.util.Map.of("mace", "minecraft:mace", "diamondsword", "minecraft:diamond_sword", "diamond", "minecraft:diamond", "book", "minecraft:book");
        var enchantments = java.util.Map.of("windburst", "wind_burst", "windstoß", "wind_burst", "density", "density", "vanishingcurse", "vanishing_curse");
        for (String s : List.of("Windburst 3", "wind burst III", "Book Wind Burst 3", "windstoß 3")) assertEquals("minecraft:enchanted_book|wind_burst=3", Wish.parse(s, items, enchantments).key());
        Wish mace = Wish.parse("Mace density 5 wind burst", items, enchantments);
        assertEquals("minecraft:mace|density=5,wind_burst=0", mace.key());
        assertTrue(mace.matches("minecraft:mace|density=5,unbreaking=3,wind_burst=1"));
        assertFalse(mace.matches("minecraft:mace|density=4,wind_burst=1"));
        assertEquals("minecraft:diamond_sword", Wish.parse("diamond sword vanishing curse", items, enchantments).item());
        for (String s : List.of("mace", "mace foo", "", "windburst mace diamond")) assertNull(Wish.parse(s, items, enchantments));
        assertEquals(1, LoreParser.sorted("Filter", List.of("Älteste Auktionen", "> Niedrigster Preis"), false));
        assertEquals(0, LoreParser.sorted("Filter", List.of("> Neueste Orders", "Am meisten Geld pro Item"), true));
        assertEquals(-1, LoreParser.sorted("Suche", List.of("> Niedrigster Preis"), false));
        assertNull(Typo.closest("Crossbow", List.of("Bow", "Elytra")));
    }

    @Test
    void readsOrder() {
        var o = LoreParser.order(List.of("Preis pro Stück: $4,1K", "Geliefert: 1.000/2.560", "Gesamt: $8,78M"));
        assertEquals(4100, o.unit(), 0.01);
        assertEquals(1560, o.remaining());
        assertEquals(100, LoreParser.order(List.of("Gesamt: $5.000", "$100 each", "Menge: 50")).unit());
        assertEquals(-1, LoreParser.order(List.of("Preis: $5")).remaining());
    }

    @Test
    void findsFlipsAndMedian() {
        PriceBook b = new PriceBook();
        long now = 10 * PriceBook.HOUR;
        assertTrue(b.addListing("a", "a", "A", new LoreParser.Listing(10, 100, "x"), 10, now));
        assertFalse(b.addListing("a", "a", "A", new LoreParser.Listing(10, 100, "x"), 10, now + 1));
        b.addListing("a", "a", "A", new LoreParser.Listing(30, 300, "y"), 10, now);
        b.addListing("a", "a", "A", new LoreParser.Listing(12, 12000, "z"), 1000, now); // larger than the order
        b.addOrder("a", "a", "A", new LoreParser.Order(20, 50), now);
        PriceBook.Entry e = b.items.get("a");
        assertEquals(12, PriceBook.median(e, now, PriceBook.HOUR));
        var f = b.flips(now, PriceBook.HOUR);
        assertEquals(1, f.size());
        assertEquals(10, f.getFirst().amount());
        assertEquals(98, f.getFirst().profit(), 0.01);
        assertTrue(b.flips(now + 2 * PriceBook.HOUR, PriceBook.HOUR).isEmpty());
        b.prune(now + 40L * 24 * PriceBook.HOUR);
        assertTrue(b.items.isEmpty());
    }

    @Test
    void showsTrendAndDeals() {
        PriceBook b = new PriceBook();
        long now = 100 * PriceBook.HOUR;
        b.addListing("a", "a", "A", new LoreParser.Listing(100, 100, "x"), 1, now);
        assertTrue(Double.isNaN(PriceBook.trend(b.items.get("a"), now)));
        b.addListing("a", "a", "A", new LoreParser.Listing(150, 150, "y"), 1, now + 5 * PriceBook.HOUR);
        assertEquals(50, PriceBook.trend(b.items.get("a"), now + 5 * PriceBook.HOUR), 0.01);
        assertTrue(PriceBook.isDeal(80, 100));
        assertFalse(PriceBook.isDeal(81, 100));
        assertFalse(PriceBook.isDeal(-1, -1));
    }

    @Test
    void matchesEnchantments() {
        Map<String, Integer> have = EnchantMatch.parse("minecraft:diamond_sword|looting=3,sharpness=4,unbreaking=3");
        assertEquals(Map.of("looting", 3, "sharpness", 4, "unbreaking", 3), have);
        assertEquals(Map.of(), EnchantMatch.parse("minecraft:diamond_sword"));
        assertEquals(Map.of(), EnchantMatch.parse("minecraft:potion|minecraft:strength"));
        assertEquals(Map.of(), EnchantMatch.parse("minecraft:player_head|Head = 5"));

        assertTrue(EnchantMatch.AT_LEAST.matches(Map.of("sharpness", 4), have));
        assertTrue(EnchantMatch.AT_LEAST.matches(Map.of(), have));
        assertFalse(EnchantMatch.AT_LEAST.matches(Map.of("sharpness", 5), have));
        assertTrue(EnchantMatch.ROUGHLY.matches(Map.of("sharpness", 5), have));
        assertFalse(EnchantMatch.ROUGHLY.matches(Map.of("mending", 1), have));
        assertFalse(EnchantMatch.ROUGHLY.matches(Map.of("sharpness", 4, "mending", 1), have));
        assertTrue(EnchantMatch.ROUGHLY.matches(Map.of("sharpness", 5, "looting", 3, "mending", 1), have));
        assertFalse(EnchantMatch.ROUGHLY.matches(Map.of("sharpness", 5, "smite", 5, "mending", 1), have));
        assertTrue(EnchantMatch.EXACTLY.matches(have, have));
        assertFalse(EnchantMatch.EXACTLY.matches(Map.of("sharpness", 4), have));
        assertFalse(EnchantMatch.EXACTLY.matches(Map.of(), have));
    }

    @Test
    void ratesEnchantments() {
        Map<String, Integer> bow = Map.of("power", 5, "punch", 2, "flame", 1, "infinity", 1, "mending", 1, "unbreaking", 3);
        java.util.function.BiPredicate<String, String> together = (a, b) -> !java.util.Set.of(a, b).equals(java.util.Set.of("infinity", "mending"));
        assertTrue(EnchantMatch.maxed(Map.of("power", 5, "punch", 2, "flame", 1, "infinity", 1, "unbreaking", 3), bow, together).full());
        assertTrue(EnchantMatch.maxed(Map.of("power", 6, "punch", 2, "flame", 1, "mending", 1, "unbreaking", 3, "vanishing_curse", 1), bow, together).full());
        assertEquals(new EnchantMatch.Maxed(1, 6, Map.of("power", 5, "punch", 2, "infinity", 1, "mending", 1, "unbreaking", 3)), EnchantMatch.maxed(Map.of("power", 4, "flame", 1), bow, together));
        assertFalse(EnchantMatch.maxed(Map.of(), Map.of(), together).full());
    }

    @Test
    void matchesPriceRules() {
        assertTrue(PriceRule.BELOW.matches(100, 100, 10));
        assertFalse(PriceRule.BELOW.matches(101, 100, 10));
        assertFalse(PriceRule.BELOW.matches(-1, 100, 10));
        assertTrue(PriceRule.ABOUT.matches(90, 100, 10));
        assertTrue(PriceRule.ABOUT.matches(110, 100, 10));
        assertFalse(PriceRule.ABOUT.matches(111, 100, 10));

        PriceBook b = new PriceBook();
        b.addListing("a", "a", "A", new LoreParser.Listing(50, 50, "x"), 1, 0);
        b.addListing("a", "a", "A", new LoreParser.Listing(500, 500, "y"), 1, 0);
        PriceBook.Entry e = b.items.get("a");
        assertEquals(50, PriceBook.reached(e, PriceRule.BELOW, 60, 10, 0, 1));
        assertEquals(500, PriceBook.reached(e, PriceRule.ABOUT, 480, 10, 0, 1));
        // A single expensive listing does not mean that the price has risen.
        assertEquals(-1, PriceBook.reached(e, PriceRule.ABOVE, 100, 10, 0, 1));
        b.addOrder("a", "a", "A", new LoreParser.Order(120, 5), 0);
        assertEquals(120, PriceBook.reached(e, PriceRule.ABOVE, 100, 10, 0, 1));
    }

    @Test
    void sharesProfiles() {
        String code = ShareCode.pack("{\"name\":\"Händler ★\"}");
        assertEquals("{\"name\":\"Händler ★\"}", ShareCode.unpack("  " + code + "\n"));
        assertNull(ShareCode.unpack("hallo"));
        assertNull(ShareCode.unpack("HUGO1:!!!"));
        assertNull(ShareCode.unpack(code.substring(0, code.length() - 8)));
        assertNull(ShareCode.unpack(ShareCode.pack("a".repeat(1_000_000)))); // Zip bomb
    }

    @Test
    void suggestsPriceAndMergesVariants() {
        PriceBook b = new PriceBook();
        b.addListing("sword", "sword", "S", new LoreParser.Listing(100, 100, "x"), 1, 0);
        b.addListing("sword|sharpness=5", "sword", "S", new LoreParser.Listing(80, 80, "y"), 1, 0);
        b.addListing("sword_block", "sword_block", "S", new LoreParser.Listing(1, 1, "z"), 1, 0);
        assertEquals(80, PriceBook.low(b.find("sword", true), 0, 1));
        assertEquals(100, PriceBook.low(b.find("sword", false), 0, 1));
        assertNull(b.find("elytra", true));
        assertTrue(PriceRule.ANY.matches(5, 0, 10));
        assertFalse(PriceRule.ANY.matches(-1, 0, 10));

        assertEquals(99, PriceBook.suggest(b.items.get("sword"), 1, 0, 1), 1e-9);
        b.addListing("sword", "sword", "S", new LoreParser.Listing(110, 110, "v"), 1, 0);
        b.addListing("sword", "sword", "S", new LoreParser.Listing(5, 5, "w"), 1, 0);
        assertEquals(60, PriceBook.suggest(b.items.get("sword"), 0, 0, 1), 1e-9); // A dumping offer does not count fully
        assertEquals(-1, PriceBook.suggest(new PriceBook.Entry(), 0, 0, 1));
    }

    @Test
    void picksUpdate() throws Exception {
        String json = """
                {"tag_name":"v1.5.0","assets":[
                {"name":"hugoutility-1.5.0+26.4.1.jar","size":5,"digest":"sha256:%1$s","browser_download_url":"https://github.com/Oelweb/HugoSMP-Utility/releases/download/v1.5.0/b.jar"},
                {"name":"hugoutility-1.5.0+26.4.jar","size":5,"digest":"sha256:%1$s","browser_download_url":"https://github.com/Oelweb/HugoSMP-Utility/releases/download/v1.5.0/a.jar"}]}
                """.formatted("a".repeat(64));
        assertTrue(Release.parse(json, "26.4").url().endsWith("a.jar"));
        assertEquals("hugoutility-1.5.0+26.4.1.jar", Release.parse(json, "26.4.1").fileName());
        assertNull(Release.parse(json, "26.5"));
        assertNull(Release.parse(json.replace("v1.5.0\"", "v../../x\""), "26.4"));
        assertNull(Release.parse(json.replace("github.com/Oelweb", "evil.example"), "26.4"));
        assertThrows(java.io.IOException.class, () -> Release.parse("{}", "26.4"));
    }

    private static void offers(PriceBook b, String key, long now, double... prices) {
        for (double p : prices) b.addListing(key, key.split("\\|")[0], key, new LoreParser.Listing(p, p, "s" + p), 1, now);
    }

    @Test
    void ignoresJokeOffers() {
        long now = 1_000 * PriceBook.HOUR, window = PriceBook.HOUR;
        PriceBook b = new PriceBook();
        assertEquals(0, b.usual("axe", now, window));
        // Many offers this morning, a single joke right now.
        offers(b, "plate|protection=1", now - 12 * PriceBook.HOUR, 19_000, 27_000, 39_000);
        offers(b, "plate|protection=1", now, 100_000_000);
        assertEquals(33_000, b.usual("plate|protection=1", now, window));
        // Nothing to compare with, or far above the other variants.
        offers(b, "axe|efficiency=1", now, 90_000_000);
        assertEquals(0, b.usual("axe|efficiency=1", now, window));
        offers(b, "plate|thorns=3", now, 50_000_000);
        assertEquals(0, b.usual("plate|thorns=3", now, window));
        offers(b, "plate|unbreaking=1", now, 40_000);
        assertEquals(40_000, b.usual("plate|unbreaking=1", now, window));
        // Never more than a better one costs.
        offers(b, "plate|protection=4", now, 20_000);
        assertEquals(20_000, b.usual("plate|protection=1", now, window));
        // An alert can ignore jokes, but only when there is something to compare with.
        assertTrue(b.jokeLimit("plate|thorns=3", now, window) < 50_000_000);
        assertTrue(b.jokeLimit("plate|protection=1", now, window) > 39_000);
        assertEquals(Double.MAX_VALUE, b.jokeLimit("axe|efficiency=1", now, window));
        assertEquals(50_000_000, PriceBook.low(b.find("plate|thorns=3"::equals), now, window));
        assertEquals(-1, PriceBook.low(b.findSerious("plate|thorns=3"::equals, now, window), now, window));
        assertEquals(20_000, PriceBook.low(b.findSerious(k -> k.startsWith("plate"), now, window), now, window));
        // Plain items and old prices still count.
        offers(b, "elytra", now, 1_200);
        assertEquals(1_200, b.usual("elytra", now, window));
        PriceBook.Point p = new PriceBook.Point();
        p.median = 70;
        PriceBook.Entry old = new PriceBook.Entry();
        old.history.add(p);
        b.items.put("old", old);
        assertEquals(70, b.usual("old", now, window));
    }

    @Test
    void switchesSingleCommands() {
        String list = "/ah, tpa ?,, /tpaccept ?, ?";
        assertEquals(List.of("ah", "tpa ?", "tpaccept ?"), CommandList.parse(list));
        assertEquals("/ah, /tpa ?, /tpaccept", CommandList.toggle(list, 2));
        assertEquals("/ah ?, /tpa ?, /tpaccept ?", CommandList.toggle(list, 0));
        assertEquals("tpa", CommandList.plain("tpa ?"));
        assertEquals(List.of(), CommandList.parse(" , "));
    }

    @Test
    void recognizesPageButtons() {
        for (String s : List.of("§aNächste Seite", "Next Page »", "Weiter")) assertEquals(1, LoreParser.page(s), s);
        for (String s : List.of("Vorherige Seite", "« Previous page")) assertEquals(-1, LoreParser.page(s), s);
        for (String s : List.of("Zurück", "Schließen", "Diamant", "Aktualisieren")) assertEquals(0, LoreParser.page(s), s);
    }

    @Test
    void recognizesTheLastPage() {
        assertFalse(LoreParser.lastPage(54, i -> i >= 36 && i < 45), "the row above the buttons is always empty");
        assertTrue(LoreParser.lastPage(54, i -> i >= 12 && i < 45));
        assertFalse(LoreParser.lastPage(54, i -> i < 45), "still loading");
    }

    @Test
    void knowsWhatTheServerPays() {
        assertEquals(25_000, Worth.of("minecraft:elytra"));
        assertEquals(0.03, Worth.of("minecraft:cobblestone_slab"));
        assertEquals(0, Worth.of("minecraft:bedrock"));
    }

    @Test
    void recognizesEnderChests() {
        for (String title : List.of("Ender Chest", "Endertruhe", "§5ᴇɴᴅᴇʀᴄʜᴇѕᴛ".replace('ѕ', 's'), "Ender-Chest (Seite 1)", "ENDERCHEST #2")) assertTrue(LoreParser.enderChest(title), title);
        for (String title : List.of("Chest", "Truhe", "Shulker Box", "Ender")) assertFalse(LoreParser.enderChest(title), title);
    }

    @Test
    void readsFriends() throws Exception {
        String json = "{\"friends\":[{\"name\":\"Alex\",\"online\":%s}],\"incoming\":[%s],\"outgoing\":[%s],\"users\":[\"Alex\"]}";
        Circle off = Circle.parse(json.formatted(false, "", "")), on = Circle.parse(json.formatted(true, "\"Ben\"", ""));
        assertTrue(on.friendNames().contains("alex") && on.userNames().contains("alex"));
        assertEquals(List.of("Alex"), on.cameOnline(off));
        assertEquals(List.of(), on.cameOnline(on));
        assertEquals(List.of(), on.cameOnline(Circle.EMPTY));
        assertEquals(List.of("Ben"), on.newRequests(off));
        assertEquals(List.of(), on.newRequests(on));
        Circle asked = Circle.parse("{\"friends\":[],\"incoming\":[],\"outgoing\":[\"Alex\"],\"users\":[]}");
        assertEquals(List.of("Alex"), on.newlyAccepted(asked));
        assertEquals(List.of(), on.cameOnline(asked));
        for (String bad : List.of("", "null", "{}", "[]", "<html>")) assertThrows(java.io.IOException.class, () -> Circle.parse(bad));
        Circle.Message m = Circle.parse("{\"friends\":[],\"incoming\":[],\"outgoing\":[],\"users\":[],\"messages\":[{\"id\":7,\"from\":\"Alex\",\"text\":\"hi\",\"wave\":false,\"at\":5}]}").messages().getFirst();
        assertEquals(new Circle.Message(7, "Alex", "hi", false, 5), m);
        assertEquals("Alex", on.friend("ALEX").name());
        assertNull(on.friend("Ben"));
        String id = "069a79f444e94726a5befca90e38aaf5";
        assertEquals("069a79f4-44e9-4726-a5be-fca90e38aaf5", Circle.parse("{\"friends\":[],\"incoming\":[],\"outgoing\":[],\"users\":[],\"ids\":{\"Alex\":\"" + id + "\"}}").ids().get("Alex").toString());
        // The server calculates the same value in join_id().
        assertEquals("9e29a1c7e189f8085e28348bc0efba1ea1bdbaa2", Circle.joinId("abc"));
    }

    @Test
    void filtersOnlyPlayerSpam() {
        ChatRules r = new ChatRules();
        List<String> none = List.of();
        assertTrue(r.hide("[VIP] Alex: kommt auf discord.gg/abc", "Ich", true, false, 0, none, 0));
        assertTrue(r.hide("Alex » verkaufe Elytra /ah Alex", "Ich", false, true, 0, none, 0));
        assertFalse(r.hide("Alex hat dir $500 überwiesen", "Ich", true, true, 1000, none, 0));
        assertFalse(r.hide("Alex: ich hab dir $500 überwiesen www.x.de", "Ich", true, true, 1000, none, 0));
        assertFalse(r.hide("Ich: verkaufe Dias", "Ich", true, true, 1000, none, 0));
        assertFalse(r.hide("Alex: hallo", "Ich", true, true, 1000, none, 0));
        assertTrue(r.hide("Alex: hallo", "Ich", true, true, 1000, none, 500));
        assertFalse(r.hide("Alex: hallo", "Ich", true, true, 1000, none, 5000));
        assertTrue(r.hide("Alex: BLÖD hier", "Ich", false, false, 0, List.of("blöd"), 0));
        assertEquals("Alex", ChatRules.sender("[VIP] Alex: hi"));
        assertNull(ChatRules.sender("Willkommen auf dem Server!"));
    }

    @Test
    void takesSharedPrices() {
        long now = 10 * PriceBook.HOUR;
        PriceBook b = new PriceBook();
        String bow = "minecraft:bow|power=5";
        SharedPrice first = new SharedPrice(false, bow, 2, 100, 0, 60), second = new SharedPrice(false, bow, 2, 100, 1, 0);
        assertTrue(b.addShared(first, "minecraft:bow", "Bow", now));
        assertFalse(b.addShared(first, "minecraft:bow", "Bow", now));
        assertTrue(b.addShared(second, "minecraft:bow", "Bow", now));
        var listings = b.items.get(bow).listings;
        assertEquals(java.util.List.of(now - 60_000, now), listings.stream().map(l -> l.seen).toList());
        assertEquals(50, listings.getFirst().unit);
        // Seen with our own eyes: no duplicates, no second alert, and the sellers are known now.
        for (String seller : java.util.List.of("a", "b")) assertFalse(b.addListing(bow, "minecraft:bow", "Bow", new LoreParser.Listing(50, 100, seller), 2, now));
        assertTrue(b.addListing(bow, "minecraft:bow", "Bow", new LoreParser.Listing(50, 100, "c"), 2, now));
        assertEquals(3, listings.size());
        assertEquals(java.util.Set.of(0, 1, 2), java.util.stream.Stream.of("a", "b", "c").map(s -> b.twin(bow, new LoreParser.Listing(50, 100, s), 2, now)).collect(java.util.stream.Collectors.toSet()));
        assertEquals(1, b.items.get(bow).history.size());

        b.addShared(new SharedPrice(true, bow, 5, 70, 0, 0), "minecraft:bow", "Bow", now);
        assertFalse(b.addShared(new SharedPrice(true, bow, 9, 70, 0, 30), "minecraft:bow", "Bow", now)); // Older than what we know
        assertEquals(5, PriceBook.bestOrder(b.items.get(bow), now, PriceBook.HOUR).remaining);
    }

    @Test
    void readsSharedPrices() {
        SharedPrice p = new SharedPrice(false, "minecraft:potion|minecraft:long_swiftness", 1, 1234.5, 0, 0);
        String json = p.json().toString();
        assertEquals("[false,\"minecraft:potion|minecraft:long_swiftness\",1,1234.5,0]", json);
        SharedPrice.Answer a = SharedPrice.parse("{\"next\":7,\"more\":true,\"prices\":[" + json.replace("]", ",9]") + ",[false,\"minecraft:player_head|Ben\",1,5,0,0],[false,\"minecraft:bow\",0,5,0,0]]}");
        assertEquals(new SharedPrice.Answer(7, true, false, false, java.util.List.of(new SharedPrice(false, p.key(), 1, 1234.5, 0, 9))), a);
        assertFalse(new SharedPrice(false, "minecraft:white_shulker_box|gefüllt", 1, 5, 0, 0).valid());
    }

    @Test
    void knowsHowToGetThings(@org.junit.jupiter.api.io.TempDir java.nio.file.Path data) throws java.io.IOException {
        java.util.Map<String, String> files = java.util.Map.of(
                "tags/item/planks.json", "{\"values\":[\"minecraft:oak_planks\",\"minecraft:spruce_planks\"]}",
                "recipe/oak_planks.json", "{\"type\":\"minecraft:crafting_shapeless\",\"ingredients\":[\"minecraft:oak_log\"],\"result\":{\"id\":\"minecraft:oak_planks\",\"count\":4}}",
                "recipe/chest.json", "{\"type\":\"minecraft:crafting_shaped\",\"key\":{\"#\":\"#minecraft:planks\"},\"pattern\":[\"###\",\"# #\",\"###\"],\"result\":{\"id\":\"minecraft:chest\"}}",
                "recipe/iron_block.json", "{\"type\":\"minecraft:crafting_shaped\",\"key\":{\"#\":\"minecraft:iron_ingot\"},\"pattern\":[\"###\",\"###\",\"###\"],\"result\":{\"id\":\"minecraft:iron_block\"}}",
                "recipe/iron_ingot.json", "{\"type\":\"minecraft:crafting_shapeless\",\"ingredients\":[\"minecraft:iron_block\"],\"result\":{\"id\":\"minecraft:iron_ingot\",\"count\":9}}",
                "recipe/broken.json", "{\"type\":5}",
                "tags/item/fox_food.json", "{\"values\":[\"minecraft:sweet_berries\"]}",
                "worldgen/biome/taiga.json", "{\"spawners\":{\"creature\":[{\"type\":\"minecraft:fox\",\"weight\":8}]}}",
                "worldgen/biome/grove.json", "{\"attributes\":{\"natural_mob_spawns\":{\"argument\":{\"creature\":[{\"type\":\"minecraft:fox\",\"count\":{\"type\":\"uniform\"},\"weight\":8}]}}}}",
                "loot_table/entities/creeper.json", "{\"pools\":[{\"entries\":[{\"type\":\"minecraft:item\",\"name\":\"minecraft:gunpowder\"}]}]}");
        for (var e : files.entrySet()) {
            java.nio.file.Files.createDirectories(data.resolve(e.getKey()).getParent());
            java.nio.file.Files.writeString(data.resolve(e.getKey()), e.getValue());
        }
        Origins o = Origins.load(data);
        assertEquals(java.util.List.of("grove", "taiga"), o.homes("minecraft:fox"));
        assertEquals(java.util.List.of("minecraft:sweet_berries"), o.food("minecraft:fox"));
        assertEquals(8, o.recipes("minecraft:chest").getFirst().parts().getFirst().count());
        assertEquals(java.util.List.of(new Origins.Source("entity", "minecraft:creeper")), o.sources("minecraft:gunpowder"));
        // 3 chests need 24 planks; 5 are there, so 19 more, which are 5 logs. Blocks and ingots must not run in circles.
        assertEquals(java.util.Map.of("minecraft:oak_log", 5L, "minecraft:iron_ingot", 18L),
                o.raw(java.util.Map.of("minecraft:chest", 3L, "minecraft:iron_block", 2L), java.util.Map.of("minecraft:oak_planks", 5L)));
        assertEquals(java.util.Map.of(), Origins.load(data.resolve("nothing")).raw(java.util.Map.of(), java.util.Map.of()));
    }

    @Test
    void drawsBlueprints() {
        // Two blocks next to each other from above, and a cube that stays inside its picture from every side.
        assertEquals(java.util.List.of(new Iso.Bar(0, 0, 3, 3, 1), new Iso.Bar(4, 0, 3, 3, 2)).size(), Iso.plan(2, 1, i -> i + 1, 8, 4).size());
        for (int turn = 0; turn < 4; turn++) {
            var bars = Iso.draw(3, 4, 5, i -> 0xFF336699, turn, 60, 50);
            assertFalse(bars.isEmpty());
            for (Iso.Bar b : bars) assertTrue(b.x() >= 0 && b.y() >= 0 && b.x() + b.w() <= 60 && b.y() + b.h() <= 50);
        }
    }

    /** One player: what they changed and when. */
    private record Player(java.util.Map<String, String> all, java.util.Map<String, Long> times) {
        Player() {
            this(new java.util.TreeMap<>(), new java.util.TreeMap<>());
        }

        void set(String key, String value, long now) {
            Changes.set(all, times, key, value, now);
        }

        java.util.List<String> hear(Player other) {
            return Changes.read(all, times, Changes.write(other.all, other.times));
        }
    }

    @Test
    void everyoneInABuildEndsUpWithTheSame() {
        Player a = new Player(), b = new Player(), c = new Player();
        a.set("minecraft:stone", "minecraft:dirt", 1000);
        a.set("@5/7/13", "minecraft:observer/facing.north", 1000);
        assertEquals(2, b.hear(a).size());
        assertEquals(java.util.List.of(), b.hear(a));
        assertEquals(java.util.List.of(), a.hear(b));
        // The newest change wins, no matter whose it is and even if the clock of the other one is behind.
        b.set("minecraft:stone", "minecraft:bricks", 10);
        assertEquals(java.util.List.of("minecraft:stone"), a.hear(b));
        assertEquals("minecraft:bricks", a.all.get("minecraft:stone"));
        // Going back to the file arrives as well, and c gets everything from b although a is gone.
        a.set("@5/7/13", "", 2000);
        b.hear(a);
        c.hear(b);
        assertEquals(a.all, b.all);
        assertEquals(a.all, c.all);
        assertEquals("", c.all.get("@5/7/13"));
        // Both at the very same time: they agree on one and do not swap back and forth.
        a.set("minecraft:glass", "minecraft:ice", 3000);
        b.set("minecraft:glass", "minecraft:stone", 3000);
        var fromA = Changes.write(a.all, a.times);
        Changes.read(a.all, a.times, Changes.write(b.all, b.times));
        Changes.read(b.all, b.times, fromA);
        assertEquals(a.all, b.all);
        // Changes without a time, from before 1.33.1.
        Player old = new Player();
        old.all.put("minecraft:oak_log", "minecraft:birch_log");
        Changes.read(old.all, old.times, java.util.List.of("hugoutility.swap:1/2/3/stone", "hugoutility.swap.!:1/2/3/dirt", "minecraft:stone", "hugoutility.swap.a:x"));
        assertEquals("minecraft:stone", old.all.get("@1/2/3"));
        assertEquals(2, old.all.size());
        a.hear(old);
        assertEquals("minecraft:birch_log", a.all.get("minecraft:oak_log"));
        // Our server takes only this, and refuses everything if one is wrong.
        for (int i = 0; i < 150; i++) a.set("@" + i + "/2/3", "minecraft:" + "x".repeat(i), 5000 + i);
        var sent = Changes.write(a.all, a.times);
        assertTrue(sent.size() <= 100 && sent.stream().allMatch(s -> s.matches("[a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,80}")));
    }
}
