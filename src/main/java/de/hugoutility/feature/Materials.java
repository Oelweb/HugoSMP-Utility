package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.google.common.base.Suppliers;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** What a block costs and whether the block in the world is the right one. */
public final class Materials {
    /** What is wrong with a block; UNKNOWN as long as its chunk was not loaded yet. */
    public enum Check { UNKNOWN, FREE, DONE, MISSING, WRONG, TURN, EXTRA }

    /** What the player decides when placing a block. Everything else (power, growth, connections…) changes by itself. */
    private static final Set<String> CHOSEN = Set.of("facing", "axis", "half", "type", "face", "rotation", "attachment", "delay", "mode", "inverted", "hinge", "orientation",
            "layers", "candles", "pickles", "eggs", "flower_amount", "segment_amount", "hanging", "vertical_direction", "part");
    /** Blocks that stand for the item of another one. */
    private static final Map<String, String> OTHER = Map.ofEntries(Map.entry("farmland", "dirt"), Map.entry("dirt_path", "dirt"), Map.entry("kelp_plant", "kelp"),
            Map.entry("bamboo_sapling", "bamboo"), Map.entry("cave_vines", "glow_berries"), Map.entry("cave_vines_plant", "glow_berries"), Map.entry("weeping_vines_plant", "weeping_vines"),
            Map.entry("twisting_vines_plant", "twisting_vines"), Map.entry("attached_melon_stem", "melon_seeds"), Map.entry("attached_pumpkin_stem", "pumpkin_seeds"),
            Map.entry("big_dripleaf_stem", "big_dripleaf"));
    private static final Set<Block> NOTHING = Set.of(Blocks.PISTON_HEAD, Blocks.MOVING_PISTON, Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.NETHER_PORTAL, Blocks.END_PORTAL, Blocks.END_GATEWAY,
            Blocks.BUBBLE_COLUMN, Blocks.FROSTED_ICE);
    private static final Set<Block> SOIL = Set.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.MYCELIUM, Blocks.PODZOL);

    private Materials() {}

    /** @return the value as text, or null if the block does not have this property */
    static String value(BlockState s, String property) {
        for (Property<?> p : s.getProperties()) if (p.getName().equals(property)) return Blueprint.value(s, p);
        return null;
    }

    /** Items needed for one block; empty if it comes with another block. */
    public static Map<Item, Integer> of(BlockState s) {
        Block b = s.getBlock();
        if (s.isAir() || s == Blueprint.ANY || NOTHING.contains(b)) return Map.of();
        if (b instanceof LiquidBlock) return s.getFluidState().isSource() ? Map.of(b == Blocks.LAVA ? Items.LAVA_BUCKET : Items.WATER_BUCKET, 1) : Map.of();
        // The second half of doors, tall plants and beds is placed along with the first one.
        String part = value(s, "part");
        if ("upper".equals(value(s, "half")) || "head".equals(part)) return Map.of();
        if (b instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) return Map.of(Items.FLOWER_POT, 1, pot.getPotted().asItem(), 1);
        if (b instanceof AbstractCauldronBlock) return Map.of(Items.CAULDRON, 1);
        String other = OTHER.get(BuiltInRegistries.BLOCK.getKey(b).getPath());
        Item item = other == null ? b.asItem() : BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(other));
        if (item == Items.AIR) return Map.of();
        int count = "double".equals(value(s, "type")) ? 2 : 1;
        for (String many : List.of("candles", "pickles", "eggs", "flower_amount", "segment_amount")) {
            String n = value(s, many);
            if (n != null) count = Integer.parseInt(n);
        }
        if (b == Blocks.SNOW) count = Integer.parseInt(Objects.requireNonNull(value(s, "layers")));
        return Map.of(item, count);
    }

    public static Check check(BlockState wanted, BlockState there) {
        if (wanted == Blueprint.ANY) return Check.FREE;
        boolean nothing = there.isAir() || there.canBeReplaced() && !(wanted.getBlock() == there.getBlock());
        if (wanted.isAir()) return nothing ? Check.FREE : Check.EXTRA;
        if (wanted == there) return Check.DONE;
        if (nothing) return Check.MISSING;
        Block a = wanted.getBlock(), b = there.getBlock();
        if (a == b) {
            if (a instanceof LiquidBlock) return there.getFluidState().isSource() || !wanted.getFluidState().isSource() ? Check.DONE : Check.MISSING;
            for (Property<?> p : wanted.getProperties()) if (CHOSEN.contains(p.getName()) && !wanted.getValue(p).equals(there.getValue(p))) return Check.TURN;
            return Check.DONE;
        }
        // Grass grows and dies, plants change their block while growing.
        if (SOIL.contains(a) && SOIL.contains(b)) return Check.DONE;
        String x = BuiltInRegistries.BLOCK.getKey(a).getPath(), y = BuiltInRegistries.BLOCK.getKey(b).getPath();
        if (OTHER.containsKey(x) && OTHER.get(x).equals(OTHER.getOrDefault(y, y)) && !x.equals("farmland") && !x.equals("dirt_path") || x.equals(OTHER.get(y))
                || y.equals("attached_" + x) || x.equals("attached_" + y)) return Check.DONE;
        // Same item, only placed differently (torch on the wall) or not finished yet (dirt instead of farmland).
        Map<Item, Integer> items = of(wanted);
        return !items.isEmpty() && items.equals(of(there)) ? Check.TURN : Check.WRONG;
    }

    // ---- Animals, minecarts and what the file only hints at ----

    /** Things that are placed as an item. */
    private static final Pattern PLACED = Pattern.compile("minecraft:(.*minecart|.*_boat|.*_raft|(glow_)?item_frame|armor_stand|painting|end_crystal)");
    /** What farms are called and whom they do not work without. */
    private static final Map<String, String> FARMS = Map.ofEntries(Map.entry("iron|villager|breeder|trading", "villager"), Map.entry("wool|sheep", "sheep"), Map.entry("cow|leather|beef|steak", "cow"),
            Map.entry("chicken|feather", "chicken"), Map.entry("honey|honeycomb|bees?", "bee"), Map.entry("fox|foxes", "fox"), Map.entry("frog|frogs|froglights?", "frog"), Map.entry("allays?", "allay"),
            Map.entry("snow|snowballs?", "snow_golem"), Map.entry("pigs?|pork|porkchops?", "pig"), Map.entry("rabbits?", "rabbit"), Map.entry("turtles?|scutes?", "turtle"), Map.entry("goats?", "goat"));
    private static final Pattern MACHINE = Pattern.compile(".*(farm|breeder|cooker|factory|generator|hall|auto).*");
    /** Supplies people mention on signs. */
    private static final List<String> SUPPLIES = List.of("bone_meal", "shears", "glass_bottle", "flint_and_steel");

    /** @return the item a minecart, boat or item frame is placed with, or null */
    static Item item(String thing) {
        return PLACED.matcher(thing).matches() ? BuiltInRegistries.ITEM.getOptional(Identifier.parse(thing)).orElse(null) : null;
    }

    /** Minecarts, item frames and everything else that is placed but is no block. */
    static Map<Item, Integer> things(Blueprint b) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (Extras.Thing i : b.extras().things()) if (item(i.id()) instanceof Item item) out.merge(item, 1, Integer::sum);
        return out;
    }

    /** Everything a blueprint takes, as items. */
    public static Map<Item, Integer> cost(Blueprint b) {
        Map<Item, Integer> out = new HashMap<>(things(b));
        int[] counts = b.counts();
        for (int i = 2; i < counts.length; i++) {
            int n = counts[i];
            of(b.palette().get(i)).forEach((item, count) -> out.merge(item, count * n, Integer::sum));
        }
        return out;
    }

    /** @return the spawn egg, which every animal and monster has, or null for anything else */
    public static Item egg(String thing) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(thing + "_spawn_egg")).orElse(null);
    }

    /** @param note the reason, as a text for the player @param count 0 if nobody knows */
    record Hint(String note, int count) {}

    /** "20 foxes", or "foxes go on carpet, 2 each" with the carpets of the build. */
    private static int count(String note, String mob, Map<String, Integer> blocks) {
        String text = " " + note.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ") + " ";
        Matcher direct = Pattern.compile(" (\\d{1,3})x? " + mob.replace('_', ' ') + "(s|es)? ").matcher(text), each = Pattern.compile(" (?:(\\d{1,2})x? (?:each|per)|each (\\d{1,2})) ").matcher(text);
        if (direct.find()) return Integer.parseInt(direct.group(1));
        if (!each.find()) return 0;
        int places = blocks.entrySet().stream().filter(e -> text.matches(".* " + e.getKey().replaceFirst(".*_", "") + "s? .*")).mapToInt(Map.Entry::getValue).sum();
        return places * Integer.parseInt(each.group(1) != null ? each.group(1) : each.group(2));
    }

    /**
     * What a build probably needs although the file does not contain it. Most files are saved without animals.
     *
     * @return animal or item and why
     */
    static Map<String, Hint> hints(Blueprint b) {
        Map<String, Hint> out = new LinkedHashMap<>();
        Extras extras = b.extras();
        Map<String, Integer> blocks = new HashMap<>();
        int[] counts = b.counts();
        for (int i = 2; i < counts.length; i++) blocks.merge(BuiltInRegistries.BLOCK.getKey(b.palette().get(i).getBlock()).getPath(), counts[i], Integer::sum);
        for (String note : extras.notes()) {
            String text = " " + note.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ") + " ";
            // Longer names first, so that a zombie villager is not a villager as well.
            for (String id : MOBS.get()) {
                String shorter = text.replaceAll(" " + id.replace('_', ' ') + "(s|es)? ", "  ");
                if (!shorter.equals(text)) out.putIfAbsent("minecraft:" + id, new Hint(t("On a sign: “%s”", note), count(note, id, blocks)));
                text = shorter;
            }
            for (String id : SUPPLIES) if (text.replace(" ", "").contains(id.replace("_", ""))) out.putIfAbsent("minecraft:" + id, new Hint(t("On a sign: “%s”", note), 0));
        }
        int beds = blocks.entrySet().stream().filter(e -> e.getKey().endsWith("_bed")).mapToInt(Map.Entry::getValue).sum();
        boolean hopper = blocks.containsKey("hopper");
        Hint usual = new Hint(t("Not in the file, but such farms need it"), 0);
        if (hopper && blocks.getOrDefault("sweet_berry_bush", 0) >= 4) out.putIfAbsent("minecraft:fox", usual);
        if (hopper && beds >= 6) out.putIfAbsent("minecraft:villager", usual); // Two blocks each
        if (blocks.containsKey("beehive") || blocks.containsKey("bee_nest")) out.putIfAbsent("minecraft:bee", usual);
        String name = b.name().toLowerCase(Locale.ROOT);
        if (MACHINE.matcher(name).matches()) {
            List<String> words = List.of(name.split("[^a-z]+"));
            FARMS.forEach((farm, mob) -> {
                if (words.stream().anyMatch(w -> w.matches(farm))) out.putIfAbsent("minecraft:" + mob, usual);
            });
        }
        if (blocks.keySet().stream().anyMatch(i -> i.endsWith("rail")) && extras.things().stream().noneMatch(i -> i.id().endsWith("minecart"))) {
            out.putIfAbsent(hopper ? "minecraft:hopper_minecart" : "minecraft:minecart", new Hint(t("There are rails, but the file has no minecart"), 0));
        }
        extras.things().forEach(i -> out.remove(i.id()));
        extras.inside().keySet().forEach(out::remove);
        return out;
    }

    private static final Supplier<List<String>> MOBS = Suppliers.memoize(() -> BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(i -> i.getNamespace().equals("minecraft") && egg(i.toString()) != null)
            .map(Identifier::getPath).sorted(Comparator.comparing(String::length).reversed().thenComparing(Comparator.naturalOrder())).toList());

    /** What cannot be changed after placing. */
    private static final Set<String> WAY = Set.of("facing", "axis", "half", "type", "face", "orientation", "hinge", "attachment", "vertical_direction");

    /** Would this state, placed now, be the right way round? */
    static boolean right(BlockState wanted, BlockState now) {
        if (wanted.getBlock() != now.getBlock()) return false;
        // The two halves of a chest find each other later.
        for (Property<?> p : wanted.getProperties()) if (WAY.contains(p.getName()) && !(wanted.getBlock() instanceof ChestBlock && p.getName().equals("type")) && !wanted.getValue(p).equals(now.getValue(p))) return false;
        return true;
    }

    /** Which way a block looks, or null. */
    static Direction direction(BlockState s) {
        String d = value(s, "facing");
        if (d == null && value(s, "orientation") instanceof String o) d = o.split("_")[0];
        if (d == null && value(s, "axis") instanceof String a) d = a.equals("x") ? "east" : a.equals("y") ? "up" : "south";
        return d == null ? null : Direction.byName(d);
    }

    /** Everything in the inventory and in the shulkers inside it. */
    static Map<Item, Integer> carried() {
        Map<Item, Integer> out = new HashMap<>();
        var inventory = net.minecraft.client.Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack s = inventory.getItem(i);
            if (s.isEmpty()) continue;
            out.merge(s.getItem(), s.getCount(), Integer::sum);
            ItemPrices.contents(s).forEach(c -> out.merge(c.getItem(), c.getCount(), Integer::sum));
        }
        return out;
    }
}
