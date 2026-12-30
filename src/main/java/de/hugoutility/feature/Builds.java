package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Keys;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Theme;
import de.hugoutility.gui.BlueprintScreen;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Builds from schematic files: where they stand, what is done and what is missing. It only shows things;
 * every block is placed by the player, because the server forbids automation.
 */
public final class Builds {
    /** One material. @param mates what friends in the same build carry */
    public record Need(Item item, int total, int placed, int carried, int mates) {
        public int missing() {
            return Math.max(0, total - placed - carried - mates);
        }

        /** Not in the world yet. */
        public int open() {
            return total - placed;
        }
    }

    /**
     * Something the blocks alone do not tell: an animal, supplies, the filter of a sorter.
     *
     * @param mob an animal or monster; otherwise an item
     * @param need 0 if the file does not say how many
     */
    public record Also(String id, boolean mob, Item icon, int need, int have, String note) {}

    /** Same folder as Litematica, so that existing files show up by themselves. */
    public static final Path FOLDER = FabricLoader.getInstance().getGameDir().toAbsolutePath().resolve("schematics");
    private static final int MAX_FILE = 32 << 20, MAX_FILES = 2000, PER_TICK = 15_000, NEAR = 5, REACH = 40;
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("HugoUtility-Builds").unstarted(r));

    /** The build on the screen right now, or null. */
    private static Config.Build active;
    /** Turned the way it stands. */
    private static Blueprint print;
    private static List<Map<Item, Integer>> costs = List.of();
    private static Materials.Check[] checks = {};
    /** Blocks per palette entry and how many of them stand; open blocks per layer. */
    private static int[] total = {}, placed = {}, open = {};
    private static int next, blocks, done, wrong, extra;
    /** Every block was looked at once since the start. */
    private static boolean scanned;
    static boolean dirty;

    /** Is the build still following the crosshair? */
    private static boolean placing;
    private static int lift;
    private static BlockPos looked;
    /** Position of a standing build while it is moved: x, y, z, quarter turns, mirrored. */
    private static int[] before;

    private static Map<Item, Integer> carried = Map.of();
    /** Animals, minecarts and so on standing in the build right now. */
    private static Map<String, Integer> present = Map.of();
    private static List<Extras.Thing> waiting = List.of();
    private static Blueprint hinted;
    private static Map<String, String> hints = Map.of();
    /** Time stamp of the file that is shown, 0 before the first look. */
    private static long fileTime;
    /** The click that put the build down must not break a block as well. */
    private static boolean held;
    private static List<Hud.Row> rows = List.of();
    private static long workedAt;
    private static int ticks;
    private static boolean loading;

    private Builds() {}

    static void stop() {
        THREAD.shutdown();
    }

    // ---- Files ----

    public static boolean readable(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".litematic") || n.endsWith(".schem") || n.endsWith(".schematic") || n.endsWith(".nbt");
    }

    /** All schematics as paths below the folder, with / between. */
    public static void files(Consumer<List<String>> done) {
        work(() -> {
            List<String> out = new ArrayList<>();
            Files.createDirectories(FOLDER);
            // Not Files.walk: a single folder without permission would end it.
            Files.walkFileTree(FOLDER, java.util.Set.of(), 8, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes about) {
                    if (about.isRegularFile() && readable(file.getFileName().toString())) out.add(FOLDER.relativize(file).toString().replace('\\', '/'));
                    return out.size() < MAX_FILES ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
            out.sort(String.CASE_INSENSITIVE_ORDER);
            return out;
        }, done, e -> done.accept(List.of()));
    }

    /** Copies files or whole folders dropped on the window; existing ones are never replaced. */
    public static void add(List<Path> dropped, Consumer<Integer> done) {
        work(() -> {
            int count = 0;
            for (Path from : dropped) {
                Path base = from.toAbsolutePath().getParent();
                List<Path> all;
                try (var files = Files.walk(from, 6)) {
                    all = files.filter(p -> readable(p.getFileName().toString()) && Files.isRegularFile(p)).limit(MAX_FILES).toList();
                }
                for (Path p : all) {
                    if (p.toAbsolutePath().startsWith(FOLDER) || Files.size(p) > MAX_FILE) continue;
                    Files.copy(p, free(FOLDER.resolve(base.relativize(p.toAbsolutePath()).toString())));
                    count++;
                }
            }
            return count;
        }, done, e -> done.accept(0));
    }

    private static Path free(Path wanted) throws IOException {
        Files.createDirectories(wanted.getParent());
        String name = wanted.getFileName().toString();
        int dot = name.lastIndexOf('.');
        Path p = wanted;
        for (int i = 2; Files.exists(p); i++) p = wanted.resolveSibling(name.substring(0, dot) + " " + i + name.substring(dot));
        return p;
    }

    /** Saves a blueprint a friend shared. @param done gets the path below the folder */
    static void store(Blueprint b, String name, Consumer<String> done, Consumer<String> failed) {
        work(() -> {
            String safe = name.replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
            Path file = free(FOLDER.resolve("shared").resolve((safe.isEmpty() ? "build" : safe) + ".schem"));
            Files.write(file, b.write());
            return FOLDER.relativize(file).toString().replace('\\', '/');
        }, done, failed);
    }

    /** @param failed gets a text for the player */
    public static void read(String file, Consumer<Blueprint> done, Consumer<String> failed) {
        work(() -> {
            Path path = FOLDER.resolve(file).normalize();
            if (!path.startsWith(FOLDER)) throw new Blueprint.Unreadable("This file is gone");
            if (!Files.isRegularFile(path)) throw new Blueprint.Unreadable("This file is gone");
            if (Files.size(path) > MAX_FILE) throw new Blueprint.Unreadable("This schematic is too big");
            return Blueprint.read(Files.readAllBytes(path), file);
        }, done, failed);
    }

    public interface Work<T> {
        T run() throws IOException;
    }

    /** Both answers arrive on the game thread. */
    public static <T> void work(Work<T> work, Consumer<T> done, Consumer<String> failed) {
        Minecraft mc = Minecraft.getInstance();
        THREAD.execute(() -> {
            try {
                T result = work.run();
                mc.execute(() -> done.accept(result));
            } catch (Blueprint.Unreadable e) {
                HugoUtility.LOG.debug("Schematic", e);
                mc.execute(() -> failed.accept(t(e.getMessage())));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                HugoUtility.LOG.warn("Schematic", e);
                mc.execute(() -> failed.accept(t("This file could not be read")));
            }
        });
    }

    // ---- Start, pause, continue ----

    public static Config.Build active() {
        return active;
    }

    public static Blueprint print() {
        return print;
    }

    public static boolean placing() {
        return placing;
    }

    /** Address of the server, or the name of the own world. */
    static String place() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCurrentServer() != null) {
            String ip = mc.getCurrentServer().ip.toLowerCase(Locale.ROOT).replaceFirst("\\.?(:25565)?$", "");
            return ip.contains("hugosmp") ? "hugosmp" : ip; // It has several addresses.
        }
        return mc.getSingleplayerServer() == null ? "" : "local:" + mc.getSingleplayerServer().getWorldData().getLevelName();
    }

    static String dimension() {
        return Minecraft.getInstance().level.dimension().identifier().toString();
    }

    /** Is the player in the world this build stands in? */
    public static boolean here(Config.Build b) {
        return Minecraft.getInstance().level != null && b.server.equals(place()) && b.dimension.equals(dimension());
    }

    /** New build that follows the crosshair until it is put down. */
    public static void begin(String file, Blueprint plain) {
        if (Minecraft.getInstance().player == null) {
            Toasts.info(t("Join a world first"));
            return;
        }
        Config.Build b = new Config.Build();
        b.id = UUID.randomUUID().toString();
        b.file = file;
        b.name = plain.name();
        HugoUtility.LOG.info("Build: placing {}", file);
        show(b, plain, true);
    }

    /** Continue a build from the list. */
    public static void resume(Config.Build b) {
        if (loading) return;
        loading = true;
        read(b.file, plain -> {
            loading = false;
            show(b, plain, false);
        }, error -> {
            loading = false;
            Toasts.warn(b.name + ": " + error);
        });
    }

    static void show(Config.Build b, Blueprint plain, boolean place) {
        pause();
        active = b;
        placing = place;
        lift = 0;
        fileTime = 0;
        Modules.BLUEPRINT.on = true;
        use(plain.turned(b.turn, b.mirror));
        b.usedAt = System.currentTimeMillis();
        workedAt = b.usedAt;
        if (!place) {
            Config.building = b.id;
            Config.saveBuilds();
        }
    }

    /** Someone shared this with us. */
    static void join(Config.Build b) {
        Config.builds.add(b);
        Config.saveBuilds();
        if (here(b)) resume(b);
        else Toasts.info(t("%s is in your list, but stands in another world", b.name));
    }

    /** Hides the build; it stays in the list. */
    public static void pause() {
        if (active == null) return;
        if (!placing) note();
        undo();
        active = null;
        print = null;
        placing = false;
        checks = new Materials.Check[0];
        rows = List.of();
        present = Map.of();
        waiting = List.of();
        looked = null;
        Ghosts.clear();
        Config.building = null;
        Config.saveBuilds();
    }

    public static void delete(Config.Build b) {
        if (b == active) pause();
        Together.leave(b);
        Config.builds.remove(b);
        Config.saveBuilds();
    }

    private static void use(Blueprint turned) {
        print = turned;
        costs = turned.palette().stream().map(Materials::of).toList();
        total = turned.counts();
        placed = new int[total.length];
        open = new int[turned.h()];
        blocks = turned.blocks();
        done = wrong = extra = next = 0;
        scanned = false;
        checks = new Materials.Check[turned.cells().length];
        Arrays.fill(checks, Materials.Check.UNKNOWN);
        for (int i = 0; i < checks.length; i++) if (turned.cells()[i] > 1) open[layerOf(i)]++;
        waiting = turned.extras().things().stream().filter(Extras.Thing::placed).toList();
        looked = null;
        dirty = true;
        Ghosts.clear();
    }

    /** Back to following the crosshair. */
    public static void move() {
        if (active == null || Together.guest(active)) return;
        before = new int[] {active.x, active.y, active.z, active.turn, active.mirror ? 1 : 0};
        placing = true;
        lift = 0;
        Ghosts.clear();
    }

    /** Puts a build that was not put down again back to where it stood. */
    private static void undo() {
        if (before == null) return;
        active.x = before[0];
        active.y = before[1];
        active.z = before[2];
        active.turn = before[3];
        active.mirror = before[4] == 1;
        before = null;
    }

    public static void turn(boolean mirror) {
        if (active == null || Together.guest(active)) return;
        // Turning what is shown, so that no file has to be read again: mirroring something turned reverses the turn.
        use(print.turned(mirror ? 0 : 1, mirror));
        if (mirror) {
            active.mirror = !active.mirror;
            active.turn = -active.turn & 3;
        } else {
            active.turn = active.turn + 1 & 3;
        }
        if (!placing) moved();
    }

    public static void shift(int x, int y, int z) {
        if (active == null || placing || Together.guest(active)) return;
        active.x += x;
        active.y += y;
        active.z += z;
        use(print);
        moved();
    }

    private static void moved() {
        Config.saveBuilds();
        Together.moved(active);
    }

    /** The owner of a shared build has moved it. */
    static void moveTo(int x, int y, int z, int turn, boolean mirror) {
        Config.Build b = active;
        boolean turned = b.turn != turn || b.mirror != mirror;
        if (!turned && b.x == x && b.y == y && b.z == z) return;
        b.x = x;
        b.y = y;
        b.z = z;
        b.turn = turn;
        b.mirror = mirror;
        Toasts.info(t("%s was moved", b.name));
        if (turned) resume(b);
        else use(print);
        Config.saveBuilds();
    }

    /** Puts the build down where it is shown right now. */
    public static void put() {
        if (active == null || !placing || Minecraft.getInstance().level == null) return;
        placing = false;
        held = true;
        before = null;
        active.server = place();
        active.dimension = dimension();
        if (!Config.builds.contains(active)) Config.builds.add(active);
        Config.building = active.id;
        use(print);
        moved();
        HugoUtility.LOG.info("Build: put down at {} {} {} in {}", active.x, active.y, active.z, active.dimension);
        Toasts.alarm(new ItemStack(Items.FILLED_MAP), active.name, t("Placed. Have fun building!"), "Chime");
    }

    public static void cancel() {
        HugoUtility.LOG.info("Build: placing cancelled");
        Config.Build b = active;
        boolean stood = Config.builds.contains(b);
        pause();
        if (stood) resume(b);
    }

    // ---- Keys and mouse ----

    /** While placing, the keys belong to the build. */
    public static boolean key(KeyEvent e) {
        if (active == null || !Modules.BLUEPRINT.on) return false;
        if (placing) {
            int k = e.key();
            if (k == InputConstants.KEY_RETURN) put();
            else if (k == InputConstants.KEY_R) turn(false);
            else if (k == InputConstants.KEY_M) turn(true);
            else if (k == InputConstants.KEY_UP) lift++;
            else if (k == InputConstants.KEY_DOWN) lift--;
            else if (k == InputConstants.KEY_BACKSPACE) cancel();
            else return false;
            return true;
        }
        if (!here(active)) return false;
        if (Keys.matches(Modules.BLUEPRINT_UP, e)) layer(1);
        else if (Keys.matches(Modules.BLUEPRINT_DOWN, e)) layer(-1);
        else if (Keys.matches(Modules.BLUEPRINT_PICK, e)) pick();
        else return false;
        return true;
    }

    public static boolean mouse(int button) {
        if (!busy()) return false;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) put();
        else if (button == InputConstants.MOUSE_BUTTON_RIGHT) cancel();
        else return false;
        return true;
    }

    /** From the attack key itself; only gets here if {@link #mouse} did not. */
    static boolean attack(int clicks) {
        if (held) return true;
        if (!busy()) return false;
        if (clicks > 0) put();
        return true;
    }

    public static boolean scroll(double by) {
        if (!busy()) return false;
        lift += (int) Math.signum(by);
        return true;
    }

    private static boolean busy() {
        return placing && active != null && Modules.BLUEPRINT.on && Compat.screen() == null;
    }

    public static void layer(int by) {
        if (active == null || print == null) return;
        // Coming from the whole build, start where something is missing.
        active.layer = active.all ? lowest() : Math.clamp(active.layer + by, 0, print.h() - 1);
        active.all = false;
        active.follow = false; // Otherwise it would jump back right away.
        changed();
    }

    public static void all(boolean all) {
        if (active == null) return;
        active.all = all;
        changed();
    }

    /** Always shows the lowest layer that is not done. */
    public static void follow(boolean follow) {
        if (active == null) return;
        active.follow = follow;
        if (follow && scanned) advance(false);
        changed();
    }

    private static void changed() {
        dirty = true;
        refresh();
    }

    /** Takes the block of the ghost in the crosshair into the hand; only within the hotbar. */
    private static void pick() {
        BlockState s = looked == null ? null : at(looked);
        if (s == null) {
            Toasts.info(t("Look at a missing block"));
            return;
        }
        var inventory = Minecraft.getInstance().player.getInventory();
        for (Item item : Materials.of(s).keySet()) {
            for (int i = 0; i < 9; i++) {
                if (!inventory.getItem(i).is(item)) continue;
                inventory.setSelectedSlot(i);
                return;
            }
            String name = new ItemStack(item).getHoverName().getString();
            Toasts.info(carried.getOrDefault(item, 0) > 0 ? t("%s is in your inventory, not in the hotbar", name) : t("You have no %s", name));
            return;
        }
    }

    // ---- Every tick ----

    static void tick() {
        ticks++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (held && !mc.options.keyAttack.isDown()) held = false;
        // The window also shows what a file needs that is not being built.
        if (ticks % 10 == 0 && (active == null || placing || !here(active)) && Compat.screen() instanceof BlueprintScreen) carried = Materials.carried();
        if (active == null) {
            if (Config.building != null && ticks % 20 == 0 && !loading) reload();
            return;
        }
        if (!Modules.BLUEPRINT.on || print == null) return;
        if (placing) {
            follow(player);
            if (ticks % 5 == 0) rows = hints();
            return;
        }
        if (!here(active)) {
            if (!rows.isEmpty()) rows = List.of();
            return;
        }
        scan(player);
        if (ticks % 2 == 0) looked = crosshair(player);
        if (ticks % 10 == 0) refresh();
        if (ticks % 100 == 0) {
            note();
            watch();
        }
        Together.tick();
    }

    /** Reads the file again if it was replaced while the build is open. */
    private static void watch() {
        Config.Build b = active;
        work(() -> FOLDER.resolve(b.file).toFile().lastModified(), time -> {
            if (b != active || placing || time == 0) return;
            boolean changed = fileTime != 0 && fileTime != time;
            fileTime = time;
            if (changed) resume(b);
        }, e -> { });
    }

    /** After a restart the last build is back as soon as the player is in the right world. */
    private static void reload() {
        Config.Build b = Config.builds.stream().filter(i -> i.id.equals(Config.building)).findFirst().orElse(null);
        if (b == null || !Modules.BLUEPRINT.on) Config.building = null;
        else if (here(b)) {
            resume(b);
            // If the file is gone, do not try again every second.
            Config.building = null;
            Toasts.info(t("Continuing: %s", b.name));
        }
    }

    private static void follow(LocalPlayer player) {
        HitResult hit = player.pick(REACH, 1, false);
        BlockPos p = BlockPos.containing(hit.getLocation());
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            p = block.getDirection() == Direction.UP || block.getDirection() == Direction.DOWN ? block.getBlockPos().relative(block.getDirection()) : block.getBlockPos();
        }
        active.x = p.getX() - print.w() / 2;
        active.y = p.getY() + lift;
        active.z = p.getZ() - print.l() / 2;
    }

    private static int layerOf(int cell) {
        return cell / (print.w() * print.l());
    }

    private static void scan(LocalPlayer player) {
        // Around the player right away, everything else in turns.
        BlockPos me = player.blockPosition();
        for (int y = -NEAR; y <= NEAR; y++) for (int z = -NEAR; z <= NEAR; z++) for (int x = -NEAR; x <= NEAR; x++) {
            int cell = print.cell(me.getX() + x - active.x, me.getY() + y - active.y, me.getZ() + z - active.z);
            if (cell >= 0) look(cell);
        }
        for (int i = 0; i < Math.min(PER_TICK, checks.length); i++) {
            look(next);
            if (++next < checks.length) continue;
            next = 0;
            boolean first = !scanned;
            scanned = true;
            if (first) advance(false);
        }
    }

    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    private static void look(int cell) {
        if (print.cells()[cell] == 0) return;
        int row = cell % (print.w() * print.l());
        AT.set(active.x + row % print.w(), active.y + layerOf(cell), active.z + row / print.w());
        var level = Minecraft.getInstance().level;
        if (!level.hasChunk(AT.getX() >> 4, AT.getZ() >> 4)) return;
        Materials.Check now = Materials.check(print.at(cell), level.getBlockState(AT)), before = checks[cell];
        if (now == before) return;
        checks[cell] = now;
        dirty = true;
        count(cell, before, -1);
        count(cell, now, 1);
        if (now == Materials.Check.DONE && scanned) {
            if (open[layerOf(cell)] == 0) advance(true);
        }
    }

    private static void count(int cell, Materials.Check c, int by) {
        if (c == Materials.Check.DONE) {
            done += by;
            placed[print.cells()[cell]] += by;
            open[layerOf(cell)] -= by;
        } else if (c == Materials.Check.WRONG || c == Materials.Check.TURN) {
            wrong += by;
        } else if (c == Materials.Check.EXTRA) {
            extra += by;
        }
    }

    /** @param built a layer was just finished, not only found finished */
    private static void advance(boolean built) {
        if (built && done == blocks) {
            boolean before = active.finished;
            active.finished = true;
            note();
            if (!before) {
                Toasts.alarm(new ItemStack(Items.NETHER_STAR), t("%s is finished!", active.name), t("%s blocks in %s", String.format(de.hugoutility.logic.Money.locale, "%,d", blocks), time(active.seconds)), "Silent");
                Compat.fanfare();
            }
            return;
        }
        if (built && !active.all && open[active.layer] == 0) Toasts.alarm(t("Layer %s is done, %s left", active.layer + 1, layersLeft()), "Chime");
        if (active.follow && !active.all) {
            active.layer = lowest();
            dirty = true;
        }
    }

    private static int lowest() {
        int layer = 0;
        while (layer < open.length - 1 && open[layer] == 0) layer++;
        return layer;
    }

    public static int layersLeft() {
        return (int) Arrays.stream(open).filter(o -> o > 0).count();
    }

    /** Remembers progress and time; standing around for minutes does not count. */
    private static void note() {
        long now = System.currentTimeMillis();
        if (here(active) && now - workedAt < 60_000) active.seconds += Math.round((now - workedAt) / 1000.0);
        workedAt = now;
        active.usedAt = now;
        if (scanned) active.done = done;
        active.total = blocks;
        if (ticks % 1200 == 0) Config.saveBuilds();
    }

    // ---- What is shown ----

    public static int done() {
        return done;
    }

    public static int blocks() {
        return blocks;
    }

    /** Blocks that have to go or be turned. */
    public static int wrong() {
        return wrong + (Modules.BLUEPRINT_EXTRA.value ? extra : 0);
    }

    public static boolean scanned() {
        return scanned;
    }

    public static int open(int layer) {
        return open[layer];
    }

    public static Materials.Check check(int cell) {
        return checks[cell];
    }

    static boolean shown(int layer) {
        return placing || active.all || layer == active.layer;
    }

    static BlockPos looked() {
        return looked;
    }

    /** @return what belongs here, or null outside */
    static BlockState at(BlockPos p) {
        int cell = active == null || print == null ? -1 : print.cell(p.getX() - active.x, p.getY() - active.y, p.getZ() - active.z);
        return cell < 0 ? null : print.at(cell);
    }

    private static BlockPos crosshair(LocalPlayer player) {
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1);
        HitResult hit = Minecraft.getInstance().hitResult;
        double far = hit == null || hit.getType() == HitResult.Type.MISS ? 5 : Math.min(5, hit.getLocation().distanceTo(eye) + 0.05);
        for (double d = 0; d <= far; d += 0.05) {
            Vec3 v = eye.add(look.scale(d));
            BlockPos p = BlockPos.containing(v);
            int cell = print.cell(p.getX() - active.x, p.getY() - active.y, p.getZ() - active.z);
            if (cell < 0 || !shown(layerOf(cell))) continue;
            Materials.Check c = checks[cell];
            if (c == Materials.Check.MISSING || c == Materials.Check.TURN || c == Materials.Check.WRONG) return p;
        }
        return null;
    }

    /** @param layer -1 for the whole build */
    public static List<Need> needs(int layer) {
        Map<Item, int[]> sums = new LinkedHashMap<>();
        if (print == null) return List.of();
        int[] all = total, stand = placed;
        if (layer >= 0) {
            all = new int[total.length];
            stand = new int[total.length];
            int size = print.w() * print.l();
            for (int i = layer * size; i < (layer + 1) * size; i++) {
                all[print.cells()[i]]++;
                if (checks[i] == Materials.Check.DONE) stand[print.cells()[i]]++;
            }
        }
        for (int i = 2; i < all.length; i++) for (Map.Entry<Item, Integer> e : costs.get(i).entrySet()) {
            int[] sum = sums.computeIfAbsent(e.getKey(), k -> new int[2]);
            sum[0] += all[i] * e.getValue();
            sum[1] += stand[i] * e.getValue();
        }
        if (layer < 0) Materials.things(print).forEach((item, count) -> {
            int[] sum = sums.computeIfAbsent(item, k -> new int[2]);
            sum[0] += count;
            sum[1] += Math.min(count, present.getOrDefault(BuiltInRegistries.ITEM.getKey(item).toString(), 0));
        });
        Map<Item, Integer> mates = Together.carried();
        return sums.entrySet().stream().filter(e -> e.getValue()[0] > 0)
                .map(e -> new Need(e.getKey(), e.getValue()[0], e.getValue()[1], Math.min(carried.getOrDefault(e.getKey(), 0), e.getValue()[0] - e.getValue()[1]), mates.getOrDefault(e.getKey(), 0)))
                .sorted(Comparator.comparing((Need n) -> n.missing() == 0).thenComparing(n -> n.open() == 0).thenComparing(Need::missing, Comparator.reverseOrder())
                        .thenComparing(Need::open, Comparator.reverseOrder())).toList();
    }

    /** The same for a file that is only looked at. */
    public static List<Need> needs(Blueprint b) {
        return Materials.cost(b).entrySet().stream().map(e -> new Need(e.getKey(), e.getValue(), 0, Math.min(carried.getOrDefault(e.getKey(), 0), e.getValue()), 0))
                .sorted(Comparator.comparing((Need n) -> n.missing() == 0).thenComparing(Need::missing, Comparator.reverseOrder())).toList();
    }

    /** Animals, supplies and contents: first what the file is sure about, then what it only hints at. */
    public static List<Also> also(Blueprint b) {
        List<Also> out = new ArrayList<>();
        Map<String, Integer> here = b == print ? present : Map.of(), mobs = new LinkedHashMap<>();
        for (Extras.Thing i : b.extras().things()) if (Materials.egg(i.id()) != null) mobs.merge(i.id(), 1, Integer::sum);
        mobs.forEach((id, n) -> out.add(new Also(id, true, Materials.egg(id), n, Math.min(n, here.getOrDefault(id, 0)), t("Yellow boxes show where they belong"))));
        if (hinted != b) {
            hints = Materials.hints(b);
            hinted = b;
        }
        hints.forEach((id, note) -> {
            Item egg = Materials.egg(id), icon = egg != null ? egg : BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
            out.add(new Also(id, egg != null, icon, 0, egg != null || Materials.item(id) != null ? here.getOrDefault(id, 0) : carried.getOrDefault(icon, 0), note));
        });
        b.extras().inside().forEach((id, n) -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                .ifPresent(item -> out.add(new Also(id, false, item, n, Math.min(n, carried.getOrDefault(item, 0)), t("Belongs into hoppers or dispensers")))));
        return out;
    }

    /** Where animals and minecarts are still missing. */
    static List<Extras.Thing> waiting() {
        return waiting;
    }

    /** In the inventory, also inside shulkers. */
    public static Map<Item, Integer> own() {
        return carried;
    }

    private static void refresh() {
        carried = Materials.carried();
        Map<String, Integer> found = new HashMap<>();
        if (here(active)) {
            AABB box = new AABB(active.x - 2, active.y - 2, active.z - 2, active.x + print.w() + 2, active.y + print.h() + 2, active.z + print.l() + 2);
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) if (box.contains(e.position())) found.merge(EntityType.getKey(e.getType()).toString(), 1, Integer::sum);
        }
        present = found;
        Map<String, Long> all = print.extras().things().stream().collect(Collectors.groupingBy(Extras.Thing::id, Collectors.counting()));
        waiting = print.extras().things().stream().filter(i -> i.placed() && found.getOrDefault(i.id(), 0) < all.get(i.id())).toList();
        rows = build();
    }

    static List<Hud.Row> rows() {
        return rows;
    }

    private static List<Hud.Row> hints() {
        return List.of(Hud.Row.of(Items.FILLED_MAP, active.name), Hud.Row.of(Items.EMERALD, t("Left click or Enter: put it here"), Theme.GREEN), Hud.Row.of(Items.LADDER, t("Mouse wheel: higher, lower")),
                Hud.Row.of(Items.COMPASS, t("R: turn, M: mirror")), Hud.Row.of(Items.BARRIER, t("Right click: cancel"), Theme.RED_LIGHT));
    }

    private static List<Hud.Row> build() {
        List<Hud.Row> out = new ArrayList<>();
        out.add(Hud.Row.of(Items.FILLED_MAP, active.name + "  " + (scanned ? percent(done, blocks) : "…"), done == blocks ? Theme.GREEN : Theme.TEXT));
        LocalPlayer player = Minecraft.getInstance().player;
        double dx = active.x + print.w() / 2.0 - player.getX(), dz = active.z + print.l() / 2.0 - player.getZ();
        double away = Math.sqrt(dx * dx + dz * dz) - Math.max(print.w(), print.l()) / 2.0;
        if (away > 48) {
            String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
            double angle = Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot();
            out.add(Hud.Row.of(Items.COMPASS, arrows[Math.floorMod(Math.round(angle / 45), 8)] + " " + t("%s blocks away", Math.round(away)), Theme.YELLOW));
            return out;
        }
        if (!active.all) out.add(Hud.Row.of(Items.LADDER, t("Layer %s of %s", active.layer + 1, print.h()) + " · " + (open[active.layer] == 0 ? t("done") : t("%s left", open[active.layer]))));
        if (wrong() > 0) out.add(Hud.Row.of(Items.REDSTONE, t("%s wrong", wrong()), Theme.RED_LIGHT));
        BlockState s = looked == null ? null : at(looked);
        if (s != null) {
            Item item = Materials.of(s).keySet().stream().findFirst().orElse(s.getBlock().asItem());
            int n = carried.getOrDefault(item, 0);
            out.add(Hud.Row.of(item == Items.AIR ? Items.STRUCTURE_VOID : item, "» " + s.getBlock().getName().getString() + facing(s), n > 0 ? Theme.GREEN : Theme.RED_LIGHT));
        }
        List<Need> needs = needs(active.all ? -1 : active.layer);
        needs.stream().filter(n -> n.open() > 0).limit(4).forEach(n -> out.add(Hud.Row.of(n.item, n.carried + "/" + n.open() + " " + new ItemStack(n.item).getHoverName().getString(),
                n.carried >= n.open() ? Theme.GREEN : n.missing() == 0 ? Theme.YELLOW : Theme.TEXT)));
        if (active.all) also(print).stream().filter(a -> a.mob && a.have < Math.max(1, a.need)).limit(2)
                .forEach(a -> out.add(Hud.Row.of(a.icon, a.have + "/" + (a.need == 0 ? "?" : a.need) + " " + name(a.id), Theme.YELLOW)));
        Together.mates().stream().filter(Together.Mate::online).limit(4)
                .forEach(m -> out.add(Hud.Row.of(Items.PLAYER_HEAD, m.name() + " · " + (m.layer() < 0 ? t("all layers") : t("Layer %s", m.layer() + 1)), Theme.MUTED)));
        return out;
    }

    /** Of an animal, in the language of the game. */
    public static String name(String mob) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(mob)).map(e -> e.getDescription().getString()).orElse(mob);
    }

    /** How a block has to be placed, as far as the player decides it. */
    private static String facing(BlockState s) {
        List<String> out = new ArrayList<>();
        String facing = Materials.value(s, "facing"), axis = Materials.value(s, "axis"), half = Materials.value(s, "half"), type = Materials.value(s, "type");
        if (facing != null) out.add(t(switch (facing) {
            case "north" -> "facing north";
            case "south" -> "facing south";
            case "east" -> "facing east";
            case "west" -> "facing west";
            case "up" -> "facing up";
            default -> "facing down";
        }));
        if (axis != null) out.add(axis.equals("y") ? t("upright") : t(axis.equals("x") ? "lying east-west" : "lying north-south"));
        if ("top".equals(half) || "top".equals(type)) out.add(t("upper half"));
        if ("bottom".equals(half) || "bottom".equals(type)) out.add(t("lower half"));
        return out.isEmpty() ? "" : " (" + out.stream().collect(Collectors.joining(", ")) + ")";
    }

    public static String percent(int part, int all) {
        // Never 100 % as long as something is missing.
        return all == 0 ? "0 %" : (part == all ? 100 : Math.min(99, (int) (100L * part / all))) + " %";
    }

    public static String time(long seconds) {
        return seconds < 3600 ? t("%s min", Math.max(1, seconds / 60)) : t("%s h %s min", seconds / 3600, seconds % 3600 / 60);
    }

    /** Opens the window; from there everything else is reached. */
    public static void open() {
        Compat.openNextTick(new BlueprintScreen());
    }
}
