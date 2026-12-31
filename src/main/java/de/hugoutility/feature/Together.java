package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.hugoutility.core.Config;
import de.hugoutility.logic.Circle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Building the same schematic with friends. The blocks everyone sees in the world anyway; our server only passes on the
 * schematic, where it stands, who works on which layer and who carries what.
 */
public final class Together {
    /** @param accepted false = only invited so far @param layer -1 = all @param claims items this player gets for everyone */
    public record Mate(String name, boolean owner, boolean accepted, boolean online, int layer, Map<String, Integer> have, Set<String> claims) {}

    private record State(JsonArray place, List<Mate> members) {}

    private record Shared(String name, String owner, JsonArray place, Blueprint print) {}

    /** Marks a pair of blocks, or a place and what was chosen for it, among the claims. shortcut: saves a change of the server, give it its own field when the server changes anyway. */
    private static final String SWAP = "hugoutility.swap:", GAME = "minecraft:";
    private static final int PAUSE = 5_000, RETRY = 30_000, MAX_ITEMS = 250;
    private static List<Mate> mates = List.of();
    private static Map<Item, Integer> carried = Map.of();
    /** Layers the others work on right now. */
    private static Set<Integer> layers = Set.of();
    /** Number of the build the lists above belong to. */
    private static String current;
    private static boolean syncing, busy, moved;
    private static long next;

    private Together() {}

    private static String me() {
        return Minecraft.getInstance().getUser().getName();
    }

    /** Does this build belong to somebody else? Then only they can move it. */
    public static boolean guest(Config.Build b) {
        return b.shared != null && b.owner != null && !b.owner.equalsIgnoreCase(me());
    }

    private static boolean known() {
        Config.Build b = Builds.active();
        return b != null && b.shared != null && b.shared.equals(current);
    }

    /** Everyone else in the build on the screen. */
    public static List<Mate> mates() {
        return known() ? mates : List.of();
    }

    public static Mate mate(String name) {
        return mates().stream().filter(m -> m.name.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    static Set<Integer> layers() {
        return known() ? layers : Set.of();
    }

    /** What the others carry, all together. */
    static Map<Item, Integer> carried() {
        return known() ? carried : Map.of();
    }

    public static List<Circle.Invite> invites() {
        return Friends.circle().builds();
    }

    /** @return null if this friend has not invited us */
    public static Circle.Invite invite(String from) {
        return invites().stream().filter(i -> i.from().equalsIgnoreCase(from)).findFirst().orElse(null);
    }

    static void invited(Circle.Invite i) {
        Toasts.alarm(new ItemStack(Items.FILLED_MAP), t("%s wants to build with you", i.from()), t("%s · accept in the build helper", i.name()), "Bell");
    }

    // ---- Share ----

    private static JsonObject body(String action, String id) {
        JsonObject o = new JsonObject();
        o.addProperty("action", action);
        if (id != null) o.addProperty("id", id);
        return o;
    }

    private static JsonArray place(Config.Build b) {
        JsonArray p = new JsonArray();
        p.add(b.server);
        p.add(b.dimension);
        p.add(b.x);
        p.add(b.y);
        p.add(b.z);
        p.add(b.turn);
        p.add(b.mirror);
        return p;
    }

    /** Invites a friend to the build on the screen; the first time it is uploaded as well. */
    public static void invite(Config.Build b, String friend) {
        if (busy) return;
        if (Friends.problem() != null) {
            Toasts.info(Friends.problem());
        } else if (b == null || Builds.placing() || b != Builds.active()) {
            Toasts.info(t("Start a build first"));
        } else if (b.server.startsWith("local:")) {
            Toasts.info(t("Nobody else can get into your own world"));
        } else if (guest(b)) {
            Toasts.info(t("Only %s can invite", b.owner));
        } else if (b.shared != null) {
            ask(b, friend);
        } else {
            busy = true;
            Builds.read(b.file, print -> Builds.work(() -> Base64.getEncoder().encodeToString(print.write()), data -> share(b, data, friend), Together::failed), Together::failed);
        }
    }

    private static void failed(String text) {
        busy = false;
        Toasts.warn(text);
    }

    private static void share(Config.Build b, String data, String friend) {
        JsonObject o = body("share", null);
        o.addProperty("name", b.name.substring(0, Math.min(40, b.name.length())));
        o.add("place", place(b));
        o.addProperty("data", data);
        Friends.call("/build", o, a -> JsonParser.parseString(a).getAsJsonObject().get("id").getAsString(), id -> {
            busy = false;
            b.shared = id;
            b.owner = me();
            Config.saveBuilds();
            ask(b, friend);
        }, code -> failed(problem(code, friend)));
    }

    private static void ask(Config.Build b, String friend) {
        JsonObject o = body("invite", b.shared);
        o.addProperty("name", friend);
        send(b, o, friend, () -> {
            Toasts.info(t("%s is invited", friend));
            next = 0;
        });
    }

    public static void kick(Config.Build b, String friend) {
        JsonObject o = body("kick", b.shared);
        o.addProperty("name", friend);
        send(b, o, friend, () -> next = 0);
    }

    private static void send(Config.Build b, JsonObject o, String friend, Runnable done) {
        busy = true;
        Friends.call("/build", o, a -> a, a -> {
            busy = false;
            done.run();
        }, code -> {
            if (code.equals("gone")) gone(b);
            failed(problem(code, friend));
        });
    }

    private static String problem(String code, String friend) {
        return switch (code) {
            case "no_friend" -> t("You are not friends with %s", friend);
            case "full" -> t("No more than 12 friends in one build");
            case "too_many" -> t("You already share 5 builds, delete one first");
            case "too_large" -> t("This schematic is too big to share");
            case "slow_down" -> t("Too fast, wait a moment");
            case "gone" -> t("This build is no longer shared");
            default -> t("Friend server not reachable");
        };
    }

    // ---- Join ----

    public static void accept(Circle.Invite i) {
        if (busy) return;
        busy = true;
        Friends.call("/build", body("open", i.id()), Together::parse, s -> {
            Config.Build old = Config.builds.stream().filter(b -> i.id().equals(b.shared)).findFirst().orElse(null);
            Friends.hurry();
            if (old != null) {
                busy = false;
                if (Builds.here(old)) Builds.resume(old);
                return;
            }
            Builds.store(s.print, "shared", s.name, file -> {
                busy = false;
                Config.Build b = new Config.Build();
                b.id = UUID.randomUUID().toString();
                b.file = file;
                b.name = s.name;
                b.shared = i.id();
                b.owner = s.owner;
                b.server = s.place.get(0).getAsString();
                b.dimension = s.place.get(1).getAsString();
                b.x = s.place.get(2).getAsInt();
                b.y = s.place.get(3).getAsInt();
                b.z = s.place.get(4).getAsInt();
                b.turn = s.place.get(5).getAsInt();
                b.mirror = s.place.get(6).getAsBoolean();
                b.total = s.print.blocks();
                b.usedAt = System.currentTimeMillis();
                Builds.join(b);
            }, Together::failed);
        }, code -> {
            Friends.hurry();
            failed(problem(code, i.from()));
        });
    }

    private static Shared parse(String answer) {
        JsonObject o = JsonParser.parseString(answer).getAsJsonObject();
        String name = o.get("name").getAsString();
        try {
            return new Shared(name, o.get("owner").getAsString(), o.getAsJsonArray("place"), Blueprint.read(Base64.getDecoder().decode(o.get("data").getAsString()), name + ".schem"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void decline(Circle.Invite i) {
        Friends.call("/build", body("leave", i.id()), a -> a, a -> Friends.hurry(), code -> Friends.hurry());
    }

    /** The owner ends it for everyone, all others only for themselves. */
    public static void leave(Config.Build b) {
        if (b.shared == null) return;
        // Offline, the server forgets it by itself after two months.
        Friends.call("/build", body("leave", b.shared), a -> a, a -> { }, code -> { });
        b.shared = b.owner = null;
        b.claims.clear();
        Config.saveBuilds();
    }

    private static void gone(Config.Build b) {
        if (b.shared == null) return;
        b.shared = b.owner = null;
        b.claims.clear();
        Config.saveBuilds();
        Toasts.info(t("%s is no longer shared, but stays in your list", b.name));
    }

    // ---- Stay up to date ----

    static void moved(Config.Build b) {
        if (b.shared == null || guest(b)) return;
        moved = true;
        next = 0;
    }

    /** Tells the others right away, e.g. that we get something. */
    public static void hurry() {
        next = 0;
    }

    public static void tick() {
        Config.Build b = Builds.active();
        long now = System.currentTimeMillis();
        if (b == null || b.shared == null || Builds.placing() || syncing || now < next && b.shared.equals(current) || Friends.problem() != null) return;
        syncing = true;
        String id = b.shared;
        if (!id.equals(current)) {
            current = id;
            mates = List.of();
            carried = Map.of();
            layers = Set.of();
        }
        if (moved) {
            moved = false;
            JsonObject o = body("move", id);
            o.add("place", place(b));
            Friends.call("/build", o, a -> a, a -> { }, code -> moved = !code.equals("gone"));
        }
        JsonObject o = body("sync", id), have = new JsonObject();
        o.addProperty("layer", b.all ? -1 : b.layer);
        Builds.needs(-1).stream().filter(n -> n.carried() > 0).limit(MAX_ITEMS).forEach(n -> have.addProperty(BuiltInRegistries.ITEM.getKey(n.item()).toString(), n.carried()));
        o.add("have", have);
        JsonArray claims = new JsonArray();
        Stream.concat(b.swaps.entrySet().stream().filter(e -> !e.getKey().equals(e.getValue()) && (e.getKey().startsWith("@") || e.getKey().startsWith(GAME)) && e.getValue().startsWith(GAME))
                .map(e -> SWAP + e.getKey().substring(e.getKey().startsWith("@") ? 1 : GAME.length()) + "/" + e.getValue().substring(GAME.length())).filter(c -> c.length() <= SWAP.length() + 80), b.claims.stream()).limit(100).forEach(claims::add);
        o.add("claims", claims);
        next = now + PAUSE;
        Friends.call("/build", o, a -> new Gson().fromJson(a, State.class), (Consumer<State>) s -> {
            syncing = false;
            if (Builds.active() == b) accept(b, s);
        }, code -> {
            syncing = false;
            if (code.equals("gone")) gone(b);
            else next = System.currentTimeMillis() + RETRY;
        });
    }

    /** Blocks the others chose instead of those in the file. Whoever is offline keeps what we know. */
    private static void swaps(Config.Build b, List<Mate> members) {
        boolean changed = b.theirs.keySet().removeIf(name -> members.stream().noneMatch(m -> m.name.equals(name)));
        for (Mate m : members) {
            if (!m.online) continue;
            Map<String, String> now = new TreeMap<>(), before = b.theirs.getOrDefault(m.name, Map.of());
            for (String c : m.claims) {
                String[] pair = c.startsWith(SWAP) ? c.substring(SWAP.length()).split("/") : new String[0];
                if (pair.length > 3) now.put("@" + pair[0] + "/" + pair[1] + "/" + pair[2], GAME + String.join("/", Arrays.copyOfRange(pair, 3, pair.length)));
                else if (pair.length == 2 && ItemPrices.icon(GAME + pair[0]).getItem() instanceof BlockItem && ItemPrices.icon(GAME + pair[1]).getItem() instanceof BlockItem) now.put(GAME + pair[0], GAME + pair[1]);
            }
            if (now.equals(before)) continue;
            now.forEach((from, to) -> {
                if (!from.startsWith("@") && !to.equals(before.get(from))) Toasts.info(t("%s builds %s instead of %s", m.name, ItemPrices.icon(to).getHoverName().getString(), ItemPrices.icon(from).getHoverName().getString()));
            });
            if (now.keySet().stream().anyMatch(k -> k.startsWith("@") && !now.get(k).equals(before.get(k)))) Toasts.info(t("%s changed something in the build", m.name));
            b.theirs.put(m.name, now);
            changed = true;
        }
        if (changed && !Builds.placing()) Builds.swapped();
    }

    private static void accept(Config.Build b, State s) {
        for (Mate m : s.members) {
            Mate before = mate(m.name);
            if (before != null && !before.online && m.online) Toasts.alarm(t("%s builds with you now", m.name), "Chime");
        }
        mates = s.members.stream().map(m -> new Mate(m.name, m.owner, m.accepted, m.online, m.layer, m.have, m.claims.stream().filter(c -> !c.startsWith(SWAP)).collect(Collectors.toSet()))).toList();
        swaps(b, s.members);
        Set<Integer> now = mates.stream().filter(m -> m.online && m.layer >= 0).map(Mate::layer).collect(Collectors.toSet());
        if (!now.equals(layers)) Builds.dirty = true;
        layers = now;
        Map<Item, Integer> sum = new HashMap<>();
        for (Mate m : mates) m.have.forEach((id, n) -> sum.merge(ItemPrices.icon(id).getItem(), n, Integer::sum));
        carried = sum;
        if (guest(b) && !Builds.placing()) {
            JsonArray p = s.place;
            b.server = p.get(0).getAsString();
            b.dimension = p.get(1).getAsString();
            Builds.moveTo(p.get(2).getAsInt(), p.get(3).getAsInt(), p.get(4).getAsInt(), p.get(5).getAsInt(), p.get(6).getAsBoolean());
        }
    }
}
