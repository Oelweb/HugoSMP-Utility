package de.hugoutility.core;

import static de.hugoutility.core.Lang.t;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.reflect.TypeToken;
import de.hugoutility.HugoUtility;
import de.hugoutility.feature.Toasts;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.PriceRule;
import de.hugoutility.logic.ShareCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;

public final class Config {
    /** Item being looked for. */
    public static class Wanted {
        public String key, name;
        /** Every variant counts, e.g. with and without enchantments. */
        public boolean any;

        public boolean is(String stackKey) {
            return PriceBook.same(key, any, stackKey);
        }
    }

    public static final class Alert extends Wanted {
        /** Target price; still called max so that old alerts stay valid. */
        public double max;
        public PriceRule rule = PriceRule.BELOW;
        /** Already reported while the price stays above the limit (ABOVE only). */
        public transient boolean reported;
        /** Last ping, so that ANY does not ring for every further listing. */
        public transient long pinged;
        /** Last chat line; an AH page with many matches should not flood the chat. */
        public transient long chatted;
        public String sound = "Pling";
        /** Also ping for offers far above the usual price. */
        public boolean jokes = true;
        /** Null for items without enchantments and for alerts from before 1.11; then only the key counts. */
        public EnchantMatch match;
        /** Wanted enchantments, ID → level. */
        public Map<String, Integer> enchantments;

        @Override
        public boolean is(String stackKey) {
            if (match == null || enchantments == null) return super.is(stackKey);
            return PriceBook.same(key, true, stackKey) && match.matches(enchantments, EnchantMatch.parse(stackKey));
        }
    }

    /** Shopping list entry; max 0 = any price. */
    public static final class Want extends Wanted {
        public long amount;
        public double max;
    }

    public static final class Player {
        public String name, note = "";
        public PlayerTag tag = PlayerTag.NOTE;
    }

    /** Conversation with a friend. */
    public static final class Talk {
        public List<Line> lines = new ArrayList<>();
        public int unread;
    }

    /** @param id number on the server for received lines, 0 for our own */
    public record Line(long id, boolean mine, String text, boolean wave, long at) {}

    public static final class Profile {
        public String name;
        public JsonObject modules;
    }

    /** A schematic somewhere in a world. */
    public static final class Build {
        public String id, file, name, server = "", dimension = "";
        public int x, y, z, turn, layer, done, total;
        public boolean mirror, finished;
        /** Show everything at once; otherwise only one layer, which follows the progress. */
        public boolean all = true, follow = true;
        public long seconds, usedAt;
        /** Number on our server if it is built together with friends, and whose it is. */
        public String shared, owner;
        /** Items the player wants to get for everyone. */
        public Set<String> claims = new TreeSet<>();
        /** Blocks that are built instead of those in the file, as items: from the file → instead. "@x/y/z" → "id/facing.north" is for one place only. The same for everyone in a shared build. */
        public Map<String, String> swaps = new TreeMap<>();
        /** When each of them was changed, in seconds. */
        public Map<String, Long> swapTimes = new TreeMap<>();
        /** Only up to 1.33.0: what friends chose, by name. */
        public Map<String, Map<String, String>> theirs = new TreeMap<>();
        /** Chests the player has opened there: position → item → amount. */
        public Map<String, Map<String, Integer>> chests = new TreeMap<>();
        /** What was last seen at every place, packed, and what it belongs to: servers send blocks far away wrong on purpose. */
        public String known, knownFor;
    }

    public static final class Day {
        public double in, out, sell;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Gson COMPACT = new Gson();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir();
    private static final Path SETTINGS = DIR.resolve("hugoutility.json");
    private static final Path TALKS = DIR.resolve("hugoutility-friends.json");
    private static final Path BUILDS = DIR.resolve("hugoutility-builds.json");
    private static final Path PRICES = DIR.resolve("hugoutility-prices.json");

    /** Widget ID → x fraction, y fraction, scale. */
    public static Map<String, double[]> hud = new TreeMap<>();
    public static List<Alert> alerts = new ArrayList<>();
    public static List<Want> wants = new ArrayList<>();
    /** Lower-case name → tag. */
    public static Map<String, Player> players = new TreeMap<>();
    public static List<Profile> profiles = new ArrayList<>();
    /** Has the player decided about the friend server? Nothing is sent before that. */
    public static boolean friendsAsked;
    /** The same for sharing prices. */
    public static boolean sharingAsked;
    /** Lower-case name → conversation. */
    public static Map<String, Talk> talks = new TreeMap<>();
    /** Lower-case names of friends at the top. */
    public static Set<String> pinned = new TreeSet<>();
    public static Map<String, Day> days = new TreeMap<>();
    public static List<Build> builds = new ArrayList<>();
    /** The build on the screen, null if none. */
    public static String building;
    public static PriceBook prices = new PriceBook();

    private Config() {}

    public static void load() {
        read(SETTINGS, json -> {
            JsonObject o = json.getAsJsonObject();
            // Up to 1.0 almost everything was on. Settings are kept, but the new default switches apply.
            boolean old = !o.has("version");
            JsonObject modules = o.getAsJsonObject("modules");
            if (old) {
                if (o.has("menuKey")) Modules.MENU_KEY.load(o.get("menuKey"));
                if (modules != null && modules.has("block_copy")) loadSettings(Modules.COPY, modules.getAsJsonObject("block_copy"));
            }
            for (Module m : Modules.ALL) {
                if (modules == null || !modules.has(m.id)) continue;
                JsonObject mo = modules.getAsJsonObject(m.id);
                if (!old) m.on = mo.get("on").getAsBoolean();
                m.favorite = mo.has("favorite") && mo.get("favorite").getAsBoolean();
                loadSettings(m, mo);
                // Up to 1.25 the orders were a choice instead of the AH.
                if (m == Modules.INV_VALUE && mo.has("basis") && Lang.option(List.of("Best order"), mo.get("basis").getAsString()) != null) Modules.VALUE_AH.value = false;
            }
            // Up to 1.12 /tpaccept opened the chat. Only an unchanged list gets the new default.
            if (!old && o.get("version").getAsInt() < 3 && Modules.COMMANDS_LIST.value.equals("/ah, /order, /home, /rtp, /tpa ?, /tpaccept ?, /sell, /shop, /worth, /spawn, /clan home, /settings"))
                Modules.COMMANDS_LIST.value = Modules.COMMANDS_LIST.value.replace("/tpaccept ?", "/tpaccept");
            if (o.has("general")) loadSettings(Modules.GENERAL, o.getAsJsonObject("general"));
            friendsAsked = o.has("friendsAsked") && o.get("friendsAsked").getAsBoolean();
            sharingAsked = o.has("sharingAsked") && o.get("sharingAsked").getAsBoolean();
            if (o.has("hud")) hud = GSON.fromJson(o.get("hud"), new TypeToken<TreeMap<String, double[]>>() {}.getType());
            if (o.has("alerts")) alerts = GSON.fromJson(o.get("alerts"), new TypeToken<ArrayList<Alert>>() {}.getType());
            for (Alert a : alerts) {
                String known = Lang.option(Toasts.SOUNDS, a.sound);
                if (known != null) a.sound = known;
            }
            if (o.has("wants")) wants = GSON.fromJson(o.get("wants"), new TypeToken<ArrayList<Want>>() {}.getType());
            if (o.has("players")) players = GSON.fromJson(o.get("players"), new TypeToken<TreeMap<String, Player>>() {}.getType());
            for (Player p : players.values()) {
                if (p.tag != null) continue;
                // Up to 1.7 "Friend" was also a tag that needed nobody's consent. Keep the entry as a plain note.
                p.tag = PlayerTag.NOTE;
                if (p.note.isEmpty()) p.note = "Friend";
            }
            if (o.has("profiles")) profiles = GSON.fromJson(o.get("profiles"), new TypeToken<ArrayList<Profile>>() {}.getType());
            if (o.has("days")) days = GSON.fromJson(o.get("days"), new TypeToken<TreeMap<String, Day>>() {}.getType());
        });
        read(TALKS, json -> {
            JsonObject o = json.getAsJsonObject();
            talks = COMPACT.fromJson(o.get("talks"), new TypeToken<TreeMap<String, Talk>>() {}.getType());
            pinned = COMPACT.fromJson(o.get("pinned"), new TypeToken<TreeSet<String>>() {}.getType());
        });
        read(BUILDS, json -> {
            JsonObject o = json.getAsJsonObject();
            builds = COMPACT.fromJson(o.get("builds"), new TypeToken<ArrayList<Build>>() {}.getType());
            if (o.has("building")) building = o.get("building").getAsString();
        });
        read(PRICES, json -> prices = COMPACT.fromJson(json, PriceBook.class));
    }

    private static void loadSettings(Module m, JsonObject json) {
        for (Setting<?> s : m.settings) if (json.has(s.id) && s.accepts(json.get(s.id))) s.load(json.get(s.id));
    }

    private static JsonObject saveSettings(Module m) {
        JsonObject json = new JsonObject();
        for (Setting<?> s : m.settings) json.add(s.id, s.save());
        return json;
    }

    // ---- Custom profiles ----

    /** All module switches and settings, without favorites. */
    public static JsonObject snapshot() {
        JsonObject modules = new JsonObject();
        for (Module m : Modules.ALL) {
            JsonObject mo = saveSettings(m);
            mo.addProperty("on", m.on);
            modules.add(m.id, mo);
        }
        return modules;
    }

    public static void apply(Profile p) {
        for (Module m : Modules.ALL) {
            if (!(p.modules.get(m.id) instanceof JsonObject mo)) continue;
            if (mo.get("on") instanceof JsonPrimitive on && on.isBoolean()) m.on = on.getAsBoolean();
            loadSettings(m, mo);
        }
        save();
    }

    public static String export(Profile p) {
        JsonObject o = new JsonObject();
        o.addProperty("name", p.name);
        o.add("modules", withoutTexts(p.modules));
        return ShareCode.pack(o.toString());
    }

    /** @return null if the code is invalid */
    public static Profile importProfile(String code) {
        String json = ShareCode.unpack(code);
        if (json == null) return null;
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            Profile p = new Profile();
            p.name = profileName(o.get("name").getAsString());
            p.modules = withoutTexts(o.getAsJsonObject("modules"));
            return p.modules.isEmpty() ? null : p;
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException | ClassCastException | NullPointerException e) {
            return null;
        }
    }

    /**
     * Texts (commands, trusted players) are left out when sharing and importing: otherwise a stranger's profile
     * could put something like "/pay" on a key.
     */
    private static JsonObject withoutTexts(JsonObject modules) {
        JsonObject out = new JsonObject();
        for (Module m : Modules.ALL) {
            if (!(modules.get(m.id) instanceof JsonObject from)) continue;
            JsonObject to = new JsonObject();
            if (from.has("on")) to.add("on", from.get("on"));
            for (Setting<?> s : m.settings) {
                if (!(s instanceof Setting.Text) && from.has(s.id) && s.accepts(from.get(s.id))) to.add(s.id, from.get(s.id));
            }
            out.add(m.id, to);
        }
        return out;
    }

    /** Shortens the name and appends a number to duplicates. */
    public static String profileName(String wanted) {
        String base = Money.clean(wanted);
        base = base.isEmpty() ? t("Profile") : base.substring(0, Math.min(20, base.length()));
        String name = base;
        for (int i = 2; exists(name); i++) name = base + " " + i;
        return name;
    }

    private static boolean exists(String name) {
        return profiles.stream().anyMatch(p -> p.name.equalsIgnoreCase(name));
    }

    private interface Reader {
        void read(JsonElement json);
    }

    private static void read(Path file, Reader reader) {
        if (!Files.exists(file)) return;
        try {
            JsonElement json = GSON.fromJson(Files.readString(file), JsonElement.class);
            if (json != null && !json.isJsonNull()) reader.read(json);
        } catch (IOException | JsonParseException | IllegalStateException | NullPointerException | UnsupportedOperationException | IllegalArgumentException e) {
            HugoUtility.LOG.error("{} is damaged, a copy is next to it as .bak", file, e);
            try {
                Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copy) {
                HugoUtility.LOG.error("Backup failed", copy);
            }
        }
    }

    public static void save() {
        JsonObject o = new JsonObject();
        o.addProperty("version", 3);
        o.addProperty("friendsAsked", friendsAsked);
        o.addProperty("sharingAsked", sharingAsked);
        o.add("general", saveSettings(Modules.GENERAL));
        JsonObject modules = new JsonObject();
        for (Module m : Modules.ALL) {
            JsonObject mo = saveSettings(m);
            mo.addProperty("on", m.on);
            mo.addProperty("favorite", m.favorite);
            modules.add(m.id, mo);
        }
        o.add("modules", modules);
        o.add("hud", GSON.toJsonTree(hud));
        o.add("alerts", GSON.toJsonTree(alerts));
        o.add("wants", GSON.toJsonTree(wants));
        o.add("players", GSON.toJsonTree(players));
        o.add("profiles", GSON.toJsonTree(profiles));
        o.add("days", GSON.toJsonTree(days));
        write(SETTINGS, GSON.toJson(o));
    }

    public static void saveTalks() {
        JsonObject o = new JsonObject();
        o.add("talks", COMPACT.toJsonTree(talks));
        o.add("pinned", COMPACT.toJsonTree(pinned));
        write(TALKS, COMPACT.toJson(o));
    }

    public static void saveBuilds() {
        JsonObject o = new JsonObject();
        o.add("builds", COMPACT.toJsonTree(builds));
        if (building != null) o.addProperty("building", building);
        write(BUILDS, COMPACT.toJson(o));
    }

    public static void savePrices() {
        prices.prune(System.currentTimeMillis());
        write(PRICES, COMPACT.toJson(prices));
    }

    /** Write next to it first, then replace: a crash halfway never destroys the old file. */
    private static void write(Path file, String content) {
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, content);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            HugoUtility.LOG.error("Could not save {}", file, e);
        }
    }
}
