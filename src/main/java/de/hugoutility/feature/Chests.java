package de.hugoutility.feature;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Remembers what lies in the chests at a build, once the player has opened them. */
final class Chests {
    private static final int RANGE = 32, MAX = 200, RECENT = 40, ARRIVES = 3;

    private static BlockPos used, at;
    private static int usedAt, openedAt;
    private static Screen open;

    private Chests() {}

    static void tick(Config.Build b, Blueprint print, int ticks) {
        Screen screen = Compat.screen();
        if (screen == null) {
            open = null;
            if (Minecraft.getInstance().options.keyUse.isDown() && aimed() instanceof BlockPos p) {
                used = p;
                usedAt = ticks;
            }
            return;
        }
        if (!(screen instanceof AbstractContainerScreen<?> container)) return;
        if (screen != open) {
            open = screen;
            openedAt = ticks;
            // Servers show their menus as chests too; those come without a click on a chest and have a name of their own.
            at = used != null && ticks - usedAt < RECENT ? used : vanilla(screen) ? aimed() : null;
            used = null;
            if (at != null && !near(b, print, at)) at = null;
        }
        // The contents arrive a moment after the window.
        if (at == null || ticks - openedAt < ARRIVES || ticks % 2 != 0) return;
        Map<String, Integer> found = new TreeMap<>();
        for (Slot s : container.getMenu().slots) {
            if (s.container == Minecraft.getInstance().player.getInventory() || s.getItem().isEmpty()) continue;
            add(found, s.getItem());
            ItemPrices.contents(s.getItem()).forEach(i -> add(found, i));
        }
        String key = at.getX() + " " + at.getY() + " " + at.getZ();
        if (found.isEmpty()) b.chests.remove(key);
        else if (b.chests.containsKey(key) || b.chests.size() < MAX) b.chests.put(key, found);
    }

    private static void add(Map<String, Integer> to, ItemStack s) {
        to.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
    }

    private static boolean vanilla(Screen screen) {
        return screen.getTitle().getContents() instanceof TranslatableContents c && c.getKey().startsWith("container.") && !c.getKey().equals("container.enderchest");
    }

    /** The container in the crosshair, or null. */
    private static BlockPos aimed() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof BaseContainerBlockEntity)) return null;
        return first(hit.getBlockPos(), mc.level.getBlockState(hit.getBlockPos()));
    }

    /** Both halves of a double chest are one. */
    static BlockPos first(BlockPos p, BlockState s) {
        String type = s.getBlock() instanceof ChestBlock ? Materials.value(s, "type") : null;
        if (type == null || type.equals("single")) return p;
        Direction facing = s.getValue(ChestBlock.FACING);
        BlockPos other = p.relative(type.equals("left") ? facing.getClockWise() : facing.getCounterClockWise());
        return p.compareTo(other) < 0 ? p : other;
    }

    private static boolean near(Config.Build b, Blueprint print, BlockPos p) {
        return p.getX() >= b.x - RANGE && p.getY() >= b.y - RANGE && p.getZ() >= b.z - RANGE && p.getX() < b.x + print.w() + RANGE && p.getY() < b.y + print.h() + RANGE && p.getZ() < b.z + print.l() + RANGE;
    }

    /** All chests together; those that are gone or too far away since the build was moved do not count. */
    static Map<Item, Integer> stored(Config.Build b, Blueprint print) {
        Map<Item, Integer> out = new HashMap<>();
        var level = Minecraft.getInstance().level;
        b.chests.keySet().removeIf(key -> {
            BlockPos p = position(key);
            return p == null || level.hasChunk(p.getX() >> 4, p.getZ() >> 4) && Builds.close(p) && !(level.getBlockEntity(p) instanceof BaseContainerBlockEntity);
        });
        b.chests.forEach((key, items) -> {
            if (near(b, print, position(key))) items.forEach((id, n) -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).ifPresent(i -> out.merge(i, n, Integer::sum)));
        });
        return out;
    }

    private static BlockPos position(String key) {
        String[] p = key.split(" ");
        return p.length != 3 ? null : new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }
}
