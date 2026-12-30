package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.compat.Compat;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.BlueprintScreen;
import de.hugoutility.gui.Theme;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Marks something in the world with two corners and saves it as a schematic. */
public final class Capture {
    private static final int MAX = 2_000_000, REACH = 40, AIR_REACH = 5;

    private static boolean marking;
    private static BlockPos first, second, aim;
    private static int lift;
    private static String world = "";

    private Capture() {}

    public static void begin() {
        if (Minecraft.getInstance().player == null) {
            Toasts.info(t("Join a world first"));
            return;
        }
        if (Builds.placing()) Builds.cancel();
        Modules.BLUEPRINT.on = true;
        marking = true;
        first = second = null;
        lift = 0;
        world = Builds.place() + Builds.dimension();
    }

    /** Are the corners being chosen right now? */
    public static boolean marking() {
        return marking;
    }

    /** Both corners are there, only the name is missing. */
    public static boolean ready() {
        return !marking && second != null;
    }

    public static void cancel() {
        marking = false;
        first = second = null;
    }

    static void tick(LocalPlayer player) {
        if (!marking) return;
        if (!world.equals(Builds.place() + Builds.dimension())) {
            cancel();
            return;
        }
        HitResult hit = player.pick(REACH, 1, false);
        if (hit.getType() != HitResult.Type.BLOCK) hit = player.pick(AIR_REACH, 1, false);
        aim = (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : BlockPos.containing(hit.getLocation())).above(lift);
    }

    static void corner() {
        if (aim == null) return;
        if (first == null) {
            first = aim;
            lift = 0;
            return;
        }
        second = aim;
        marking = false;
        int[] s = size();
        if ((long) s[0] * s[1] * s[2] > MAX) {
            second = null;
            marking = true;
            Toasts.warn(t("That is too big, %s x %s x %s blocks", s[0], s[1], s[2]));
            return;
        }
        Compat.openNextTick(BlueprintScreen.files());
    }

    private static void back() {
        if (first == null) cancel();
        else first = null;
    }

    static boolean key(int key) {
        if (key == InputConstants.KEY_RETURN) corner();
        else if (key == InputConstants.KEY_BACKSPACE) back();
        else if (key == InputConstants.KEY_UP) lift++;
        else if (key == InputConstants.KEY_DOWN) lift--;
        else return false;
        return true;
    }

    static boolean mouse(int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) corner();
        else if (button == InputConstants.MOUSE_BUTTON_RIGHT) back();
        else return false;
        return true;
    }

    static void scroll(int by) {
        lift += by;
    }

    /** What is marked so far, or null. */
    static AABB box() {
        BlockPos a = first != null ? first : marking ? aim : null, b = second != null ? second : marking ? aim : null;
        if (a == null || b == null) return null;
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    /** x, y and z of what is marked. */
    public static int[] size() {
        AABB b = box();
        return b == null ? new int[3] : new int[] {(int) (b.maxX - b.minX), (int) (b.maxY - b.minY), (int) (b.maxZ - b.minZ)};
    }

    static List<Hud.Row> rows() {
        int[] s = size();
        return List.of(Hud.Row.of(Items.WRITABLE_BOOK, t("Save own build") + (first == null ? "" : "  " + s[0] + " x " + s[1] + " x " + s[2])),
                Hud.Row.of(Items.EMERALD, first == null ? t("Left click: first corner") : t("Left click: opposite corner"), Theme.GREEN), Hud.Row.of(Items.LADDER, t("Mouse wheel: higher, lower")),
                Hud.Row.of(Items.BARRIER, first == null ? t("Right click: cancel") : t("Right click: back"), Theme.RED_LIGHT));
    }

    /** @param done gets the path of the new file */
    public static void save(String name, Consumer<String> done) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !ready() || !world.equals(Builds.place() + Builds.dimension())) {
            cancel();
            Toasts.warn(t("You are in another world now, mark it again"));
            return;
        }
        AABB box = box();
        int[] s = size();
        int x0 = (int) box.minX, y0 = (int) box.minY, z0 = (int) box.minZ, now = SharedConstants.getCurrentVersion().dataVersion().version();
        Extras.Reader extras = new Extras.Reader(now, s[0], s[1], s[2]);
        ListTag things = new ListTag(), signs = new ListTag();
        for (Entity e : level.entitiesForRendering()) {
            String id = EntityType.getKey(e.getType()).toString();
            if (e instanceof Player || !box.contains(e.position()) || Materials.egg(id) == null && Materials.item(id) == null) continue;
            CompoundTag t = new CompoundTag();
            ListTag at = new ListTag();
            for (double d : new double[] {e.getX() - x0, e.getY() - y0, e.getZ() - z0}) at.add(DoubleTag.valueOf(d));
            t.putString("id", id);
            t.put("Pos", at);
            things.add(t);
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int[] unloaded = {0};
        Blueprint b = Blueprint.of(name, Minecraft.getInstance().getUser().getName(), s[0], s[1], s[2], (x, y, z) -> {
            at.set(x0 + x, y0 + y, z0 + z);
            if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) {
                unloaded[0]++;
                return Blueprint.ANY;
            }
            if (level.getBlockEntity(at) instanceof SignBlockEntity sign) signs.add(sign.saveWithFullMetadata(level.registryAccess()));
            return level.getBlockState(at);
        }, () -> {
            extras.entities(things, new double[3]);
            extras.tiles(signs);
            return extras.done();
        });
        if (b.blocks() == 0) {
            Toasts.warn(t("There is nothing in there"));
            return;
        }
        Builds.store(b, "own", name, file -> {
            cancel();
            Toasts.info(unloaded[0] > 0 ? t("Saved, but a part was too far away") : t("Saved as %s", file));
            done.accept(file);
        }, Toasts::warn);
    }
}
