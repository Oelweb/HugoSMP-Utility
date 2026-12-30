package de.hugoutility.feature;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
