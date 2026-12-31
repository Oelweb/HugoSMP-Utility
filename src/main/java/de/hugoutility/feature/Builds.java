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
import de.hugoutility.logic.Changes;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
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
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LeverBlock;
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
    /** One material. @param stored in chests at the build @param mates what friends in the same build carry */
    public record Need(Item item, int total, int placed, int carried, int stored, int mates) {
        public int missing() {
            return Math.max(0, total - placed - carried - stored - mates);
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
    private static final int MAX_FILE = 32 << 20, MAX_FILES = 2000, PER_TICK = 15_000, NEAR = 5, REACH = 40, SURE = 20;
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("HugoUtility-Builds").unstarted(r));

    /** The build on the screen right now, or null. */
    private static Config.Build active;
    /** As in the file; then with added blocks and turned the way it stands; then with the blocks the player chose instead. */
    private static Blueprint plain, base, print;
    /** What is right as well, per palette entry: the block from the file, or null if none was chosen instead. */
    private static List<BlockState> also = List.of();
    private static List<Map<Item, Integer>> costs = List.of();
    private static Materials.Check[] checks = {};
    /** Blocks per palette entry and how many of them stand; open blocks per layer. */
    private static int[] total = {}, placed = {}, open = {};
    private static int next, blocks, done, wrong, extra;
    /** Blocks nobody has looked at since the start because their chunk was not loaded. */
    private static int unknown;
    /** Every block was looked at once since the start. */
    private static boolean scanned;
    /** Since then the whole build is known. */
    private static boolean settled;
    static boolean dirty;
    /** Places that were right and do not look like it any more → tick since when. */
    private static final Int2IntOpenHashMap doubts = new Int2IntOpenHashMap();
    /** Something changed since it was last written down. */
    private static boolean learned;

    /** Is the build still following the crosshair? */
    private static boolean placing;
    private static int lift;
    private static BlockPos looked;
    /** Position of a standing build while it is moved: x, y, z, quarter turns, mirrored. */
    private static int[] before;
    /** What was on the screen before a new build was started, in case that is cancelled. */
    private static Config.Build previous;

    private static Map<Item, Integer> carried = Map.of(), stored = Map.of();
    /** Blocks that are wrong, turned or in the way. */
    private static final IntOpenHashSet mistakes = new IntOpenHashSet();
    /** Item in the hand, if the build still needs it. */
    private static Item hand;
    /** Would the block in the hand be right where the crosshair points? null if that cannot be said. */
    private static Boolean fits;
    /** Animals, minecarts and so on standing in the build right now. */
    private static Map<String, Integer> present = Map.of();
    private static List<Extras.Thing> waiting = List.of();
    private static Blueprint hinted;
    private static Map<String, Materials.Hint> hints = Map.of();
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

    /** Saves a blueprint as a new file. @param done gets the path below the folder */
    static void store(Blueprint b, String folder, String name, Consumer<String> done, Consumer<String> failed) {
        work(() -> {
            String safe = name.replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
            Path file = free(FOLDER.resolve(folder).resolve((safe.isEmpty() ? "build" : safe) + ".schem"));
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
        if (!placing) previous = active;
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

    static void show(Config.Build b, Blueprint file, boolean place) {
        pause();
        active = b;
        placing = place;
        lift = 0;
        fileTime = 0;
        Modules.BLUEPRINT.on = true;
        b.theirs.values().forEach(m -> m.forEach(b.swaps::putIfAbsent));
        b.theirs.clear();
        plain = file;
        use();
        if (!place && b.known != null && version().equals(b.knownFor) && Materials.unpack(b.known, checks.length) instanceof Materials.Check[] known) restore(known, i -> true);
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
        if (!placing) {
            note();
            remember();
        }
        undo();
        active = null;
        print = null;
        placing = false;
        checks = new Materials.Check[0];
        rows = List.of();
        present = Map.of();
        waiting = List.of();
        looked = null;
        stored = Map.of();
        hand = null;
        fits = null;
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

    private static void use() {
        base = plain.added(active.swaps).turned(active.turn, active.mirror);
        Map<Item, Item> swaps = swaps();
        Blueprint turned = print = base.swapped(swaps);
        also = new ArrayList<>();
        for (BlockState s : base.palette()) also.add(swaps.containsKey(s.getBlock().asItem()) ? s : null);
        costs = turned.palette().stream().map(Materials::of).toList();
        total = turned.counts();
        placed = new int[total.length];
        open = new int[turned.h()];
        blocks = unknown = turned.blocks();
        done = wrong = extra = next = 0;
        scanned = settled = false;
        mistakes.clear();
        doubts.clear();
        checks = new Materials.Check[turned.cells().length];
        Arrays.fill(checks, Materials.Check.UNKNOWN);
        for (int i = 0; i < checks.length; i++) if (!itself(i)) open[layerOf(i)]++;
        waiting = turned.extras().things().stream().filter(Extras.Thing::placed).toList();
        looked = null;
        dirty = true;
        Ghosts.clear();
    }

    private static String id(Item i) {
        return BuiltInRegistries.ITEM.getKey(i).toString();
    }

    /** Which blocks are built instead of those in the file. */
    private static Map<Item, Item> swaps() {
        Map<Item, Item> out = new HashMap<>();
        active.swaps.forEach((from, to) -> {
            if (!from.startsWith("@") && ItemPrices.icon(from).getItem() instanceof BlockItem a && ItemPrices.icon(to).getItem() instanceof BlockItem b && a != b) out.put(a, b);
        });
        return out;
    }

    /** @param to empty for like in the file */
    private static void choose(String what, String to) {
        Changes.set(active.swaps, active.swapTimes, what, to, System.currentTimeMillis() / 1000);
    }

    /** @return the block of the file this one is built instead of, or null */
    public static Item swapped(Item now) {
        return active == null ? null : swaps().entrySet().stream().filter(e -> e.getValue() == now).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /** From now on the whole build uses another block; the one from the file brings it back. */
    public static void swap(Item from, Item to) {
        if (active == null || print == null || from == to) return;
        boolean back = swaps().get(to) == from;
        swaps().forEach((file, now) -> {
            if (now == from) choose(id(file), file == to ? "" : id(to));
        });
        // The same block may be in the file as well; going back must not change that one.
        if (!back && base.palette().stream().anyMatch(s -> s.getBlock().asItem() == from) && !swaps().containsKey(from)) choose(id(from), id(to));
        swapped();
        Together.hurry();
    }

    static void swapped() {
        Config.saveBuilds();
        Materials.Check[] known = checks;
        Blueprint old = print;
        use();
        // Only what changed is looked at again, and not if it is too far away; otherwise the progress would start over.
        boolean here = here(active);
        restore(known, i -> old.at(i) == print.at(i) || !here || !Minecraft.getInstance().level.hasChunk(position(i).getX() >> 4, position(i).getZ() >> 4));
    }

    private static void restore(Materials.Check[] known, IntPredicate which) {
        for (int i = 0; i < known.length; i++) {
            if (known[i] == Materials.Check.UNKNOWN || print.cells()[i] == 0 || !which.test(i)) continue;
            checks[i] = known[i];
            count(i, Materials.Check.UNKNOWN, -1);
            count(i, known[i], 1);
        }
        learned = true;
    }

    /** What is known only counts for the same file at the same place. */
    private static String version() {
        return active.x + " " + active.y + " " + active.z + " " + active.turn + " " + active.mirror + " " + Arrays.hashCode(plain.cells()) + " " + plain.palette().toString().hashCode();
    }

    /** Keeps what was seen for the next start. */
    static void remember() {
        if (active == null || placing || print == null || !learned) return;
        learned = false;
        active.known = Materials.pack(checks);
        active.knownFor = version();
    }

    private static int cell(BlockPos p) {
        return print.cell(p.getX() - active.x, p.getY() - active.y, p.getZ() - active.z);
    }

    /** The block the player looks at if it is in the way or the wrong way round, or null. The file itself may have a mistake there. */
    private static BlockPos doubtful() {
        if (looked != null) return checks[cell(looked)] == Materials.Check.TURN ? looked : null;
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        int cell = cell(hit.getBlockPos());
        return cell >= 0 && shown(layerOf(cell)) && checks[cell] == Materials.Check.EXTRA ? hit.getBlockPos() : null;
    }

    /** Key in {@link Config.Build#swaps} for a place in the world. */
    private static String origin(BlockPos p) {
        return plain.origin(p.getX() - active.x, p.getY() - active.y, p.getZ() - active.z, active.turn, active.mirror);
    }

    /** Was the missing block the player looks at chosen for this place? */
    private static boolean undoable() {
        return looked != null && checks[cell(looked)] == Materials.Check.MISSING && !active.swaps.getOrDefault(origin(looked), "").isEmpty();
    }

    private static String name(Block b) {
        return b.getName().getString();
    }

    /** The key for one's own blocks: instead of a wrong one, or where the file has none. */
    private static boolean accept() {
        BlockPos p = doubtful();
        if (instead() instanceof Item there) {
            instead(there);
        } else if (p != null) {
            BlockState s = Minecraft.getInstance().level.getBlockState(p);
            Block there = s.getBlock();
            if (!Market.confirmed("add" + p, t(looked == null ? "Does %s belong here? Press again." : "Should %s stay like this? Press again.", name(there)))) return true;
            choose(origin(p), Blueprint.choice(s, active.turn, active.mirror));
            swapped();
            Together.hurry();
            Toasts.info(t("%s now counts as right here", name(there)));
        } else if (undoable()) {
            choose(origin(looked), "");
            swapped();
            Together.hurry();
        } else {
            return false;
        }
        return true;
    }

    /** The wrong block the player looks at, if it could be used instead. */
    private static Item instead() {
        if (looked == null || checks[cell(looked)] != Materials.Check.WRONG) return null;
        Item there = Minecraft.getInstance().level.getBlockState(looked).getBlock().asItem();
        return there instanceof BlockItem && at(looked).getBlock().asItem() instanceof BlockItem ? there : null;
    }

    private static void instead(Item there) {
        Item wanted = at(looked).getBlock().asItem();
        String a = new ItemStack(there).getHoverName().getString(), b = new ItemStack(wanted).getHoverName().getString();
        if (!Market.confirmed("swap" + id(wanted) + id(there), t("%s instead of %s in the whole build? Press again.", a, b))) return;
        swap(wanted, there);
        Toasts.info(t("%s now counts as right instead of %s", a, b));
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
        // Mirroring something turned reverses the turn.
        if (mirror) {
            active.mirror = !active.mirror;
            active.turn = -active.turn & 3;
        } else {
            active.turn = active.turn + 1 & 3;
        }
        use();
        if (!placing) moved();
    }

    public static void shift(int x, int y, int z) {
        if (active == null || placing || Together.guest(active)) return;
        active.x += x;
        active.y += y;
        active.z += z;
        use();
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
        else use();
        Config.saveBuilds();
    }

    /** Puts the build down where it is shown right now. */
    public static void put() {
        if (active == null || !placing || Minecraft.getInstance().level == null) return;
        placing = false;
        held = true;
        previous = null;
        before = null;
        active.server = place();
        active.dimension = dimension();
        if (!Config.builds.contains(active)) Config.builds.add(active);
        Config.building = active.id;
        use();
        moved();
        HugoUtility.LOG.info("Build: put down at {} {} {} in {}", active.x, active.y, active.z, active.dimension);
        Toasts.alarm(new ItemStack(Items.FILLED_MAP), active.name, t("Placed. Have fun building!"), "Chime");
    }

    public static void cancel() {
        HugoUtility.LOG.info("Build: placing cancelled");
        Config.Build b = active;
        boolean stood = Config.builds.contains(b);
        Config.Build back = stood ? b : previous;
        previous = null;
        pause();
        if (stood) Toasts.info(t("%s stays where it was", b.name));
        else Toasts.info(back == null ? t("Cancelled, nothing was put down") : t("Cancelled, you go on with %s", back.name));
        if (back != null && Config.builds.contains(back)) resume(back);
    }

    // ---- Keys and mouse ----

    /** While placing, the keys belong to the build. */
    public static boolean key(KeyEvent e) {
        if (Capture.marking()) return Modules.BLUEPRINT.on && Capture.key(e.key());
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
        else if (Keys.matches(Modules.BLUEPRINT_SWAP, e)) return accept();
        else return false;
        return true;
    }

    public static boolean mouse(int button) {
        if (!busy()) return false;
        if (Capture.marking()) {
            held = button == InputConstants.MOUSE_BUTTON_LEFT;
            return Capture.mouse(button);
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) put();
        else if (button == InputConstants.MOUSE_BUTTON_RIGHT) cancel();
        else return false;
        return true;
    }

    /** From the attack key itself; only gets here if {@link #mouse} did not. */
    static boolean attack(int clicks) {
        if (held) return true;
        if (!busy()) return false;
        if (clicks > 0 && Capture.marking()) {
            Capture.corner();
            held = true;
        } else if (clicks > 0) {
            put();
        }
        return true;
    }

    public static boolean scroll(double by) {
        if (!busy()) return false;
        if (Capture.marking()) Capture.scroll((int) Math.signum(by));
        else lift += (int) Math.signum(by);
        return true;
    }

    private static boolean busy() {
        return (placing && active != null || Capture.marking()) && Modules.BLUEPRINT.on && Compat.screen() == null;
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
        if (!all && scanned && open[active.layer] == 0) active.layer = lowest();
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
        Capture.tick(player);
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
        Chests.tick(active, print, ticks);
        if (ticks % 2 == 0) {
            BlockPos last = looked;
            Boolean fitted = fits;
            looked = crosshair(player);
            fits = fits(player);
            Item held = hand(player);
            if (held != hand) dirty = true;
            hand = held;
            if (!Objects.equals(last, looked) || fits != fitted) rows = build();
        }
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

    private static Item hand(LocalPlayer player) {
        if (!Modules.BLUEPRINT_HAND.value) return null;
        for (ItemStack s : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            for (int i = 2; i < total.length; i++) if (placed[i] < total[i] && costs.get(i).containsKey(s.getItem())) return s.getItem();
        }
        return null;
    }

    /** Flowing water, upper halves of doors and so on: nobody places them, so nothing waits for them. */
    private static boolean itself(int cell) {
        return print.cells()[cell] < 2 || costs.get(print.cells()[cell]).isEmpty();
    }

    /** Water that comes from its source. */
    static boolean flows(int cell) {
        return itself(cell) && !print.at(cell).getFluidState().isEmpty();
    }

    /** Is the material used up here? A block that only looks the wrong way does not have to be bought again. */
    private static boolean used(int cell, Materials.Check c) {
        Map<Item, Integer> cost = costs.get(print.cells()[cell]);
        return c == Materials.Check.DONE || c == Materials.Check.TURN && cost.size() == 1 && cost.containsValue(1);
    }

    /** With a block in the hand only its places stand out. */
    static boolean highlighted(int cell) {
        return hand == null || costs.get(print.cells()[cell]).containsKey(hand);
    }

    /** Can this block be placed right now, or does it need a neighbor first? */
    static boolean ready(int cell) {
        var level = Minecraft.getInstance().level;
        BlockPos p = position(cell);
        BlockState there = level.getBlockState(p);
        boolean touches = !there.isAir() && there.getFluidState().isEmpty();
        for (Direction d : Direction.values()) {
            if (touches) break;
            BlockState s = level.getBlockState(p.relative(d));
            touches = !s.isAir() && !s.canBeReplaced();
        }
        return touches && print.at(cell).canSurvive(level, p);
    }

    /** What the game would place with this click, compared with what belongs there. Nothing is placed or changed. */
    private static Boolean fits(LocalPlayer player) {
        if (looked == null || !(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        ItemStack s = player.getMainHandItem();
        // Torches and signs decide between floor and wall by themselves.
        if (!(s.getItem() instanceof BlockItem item) || item instanceof StandingAndWallBlockItem) return null;
        BlockState wanted = at(looked);
        BlockPlaceContext click = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, s, hit);
        if (wanted == null || Materials.of(wanted).isEmpty() || !click.getClickedPos().equals(looked) || Materials.of(wanted).getOrDefault(item, 1) > 1) return null;
        if (!Materials.of(wanted).containsKey(item)) return false;
        BlockState now = item.getBlock().getStateForPlacement(click);
        return now == null ? null : Materials.right(wanted, now);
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

    static BlockPos position(int cell) {
        int row = cell % (print.w() * print.l());
        return new BlockPos(active.x + row % print.w(), active.y + layerOf(cell), active.z + row / print.w());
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
            scanned = true;
            if (settled || unknown > 0) continue;
            settled = true;
            advance(false);
        }
    }

    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    private static void look(int cell) {
        if (print.cells()[cell] == 0) return;
        int row = cell % (print.w() * print.l());
        AT.set(active.x + row % print.w(), active.y + layerOf(cell), active.z + row / print.w());
        var level = Minecraft.getInstance().level;
        if (!level.hasChunk(AT.getX() >> 4, AT.getZ() >> 4)) return;
        BlockState wanted = print.at(cell), there = level.getBlockState(AT);
        Materials.Check now = Materials.check(wanted, there), before = checks[cell];
        if (now == Materials.Check.TURN && Materials.half(wanted, there) && !level.getBlockState(AT.relative(ChestBlock.getConnectedDirection(wanted))).is(wanted.getBlock())) now = Materials.Check.DONE;
        // Only what somebody chose instead; everything else stays wrong.
        if (now == Materials.Check.WRONG && also.get(print.cells()[cell]) instanceof BlockState s) now = Materials.check(s, there);
        if (now == before || Materials.worse(before, now) && !sure(cell, before)) {
            if (now == before && !doubts.isEmpty()) doubts.remove(cell);
            return;
        }
        doubts.remove(cell);
        checks[cell] = now;
        dirty = learned = true;
        count(cell, before, -1);
        count(cell, now, 1);
        if (now == Materials.Check.DONE && scanned && !itself(cell) && open[layerOf(cell)] == 0) advance(before == Materials.Check.MISSING || before == Materials.Check.TURN);
    }

    /** Close enough that the server shows the real blocks. */
    static boolean close(BlockPos p) {
        return p.distToCenterSqr(Minecraft.getInstance().player.getEyePosition()) < 30;
    }

    /** Is this place really worse than before? {@link #AT} is there. What is right stays right until it was wrong for a second. */
    private static boolean sure(int cell, Materials.Check before) {
        var level = Minecraft.getInstance().level;
        // Behind solid blocks on all sides nobody sees anything, there the server never shows the real block.
        if (!close(AT) || Arrays.stream(Direction.values()).allMatch(d -> level.getBlockState(AT.relative(d)).isSolidRender())) {
            doubts.remove(cell);
            return false;
        }
        return !Materials.worse(before, Materials.Check.MISSING) || ticks - doubts.computeIfAbsent(cell, c -> ticks) >= SURE;
    }

    private static void count(int cell, Materials.Check c, int by) {
        if (c == Materials.Check.UNKNOWN && !itself(cell)) unknown += by;
        if (used(cell, c)) placed[print.cells()[cell]] += by;
        if (c == Materials.Check.DONE) {
            if (itself(cell)) return;
            done += by;
            open[layerOf(cell)] -= by;
        } else if (c == Materials.Check.WRONG || c == Materials.Check.TURN) {
            wrong += by;
            mistake(cell, by);
        } else if (c == Materials.Check.EXTRA) {
            extra += by;
            mistake(cell, by);
        }
    }

    private static void mistake(int cell, int by) {
        if (by > 0) mistakes.add(cell);
        else mistakes.remove(cell);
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
        // A layer chosen by hand stays until it is done, then it goes on by itself.
        if (!active.all && open[active.layer] == 0) active.follow = true;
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
        active.done = done();
        active.total = blocks;
        if (ticks % 1200 == 0) {
            remember();
            Config.saveBuilds();
        }
    }

    // ---- What is shown ----

    /** From far away the last progress we know counts. */
    public static int done() {
        return unknown == 0 ? done : Math.max(done, active.done);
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
        return placing || active.all || layer == active.layer || Together.layers().contains(layer);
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
            if (cell < 0 || !shown(layerOf(cell)) || flows(cell)) continue;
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
                if (used(i, checks[i])) stand[print.cells()[i]]++;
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
                .map(e -> new Need(e.getKey(), e.getValue()[0], e.getValue()[1], Math.min(carried.getOrDefault(e.getKey(), 0), e.getValue()[0] - e.getValue()[1]), stored.getOrDefault(e.getKey(), 0), mates.getOrDefault(e.getKey(), 0)))
                .sorted(Comparator.comparing((Need n) -> n.missing() == 0).thenComparing(n -> n.open() == 0).thenComparing(Need::missing, Comparator.reverseOrder())
                        .thenComparing(Need::open, Comparator.reverseOrder())).toList();
    }

    /** The same for a file that is only looked at. */
    public static List<Need> needs(Blueprint b) {
        return Materials.cost(b).entrySet().stream().map(e -> new Need(e.getKey(), e.getValue(), 0, Math.min(carried.getOrDefault(e.getKey(), 0), e.getValue()), 0, 0))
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
        hints.forEach((id, hint) -> {
            Item egg = Materials.egg(id), icon = egg != null ? egg : BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
            int have = egg != null || Materials.item(id) != null ? here.getOrDefault(id, 0) : carried.getOrDefault(icon, 0) + stored.getOrDefault(icon, 0);
            out.add(new Also(id, egg != null, icon, hint.count(), hint.count() > 0 ? Math.min(have, hint.count()) : have, hint.note()));
        });
        b.extras().inside().forEach((id, n) -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                .ifPresent(item -> out.add(new Also(id, false, item, n, Math.min(n, carried.getOrDefault(item, 0) + stored.getOrDefault(item, 0)), t("Belongs into hoppers or dispensers")))));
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

    /** In the chests at the build. */
    public static Map<Item, Integer> stored() {
        return stored;
    }

    private static void refresh() {
        carried = Materials.carried();
        Map<String, Integer> found = new HashMap<>();
        if (!placing && here(active)) {
            stored = Chests.stored(active, print);
            AABB box = new AABB(active.x - 2, active.y - 2, active.z - 2, active.x + print.w() + 2, active.y + print.h() + 2, active.z + print.l() + 2);
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) if (box.contains(e.position())) found.merge(EntityType.getKey(e.getType()).toString(), 1, Integer::sum);
        }
        present = found;
        Map<String, Long> all = print.extras().things().stream().collect(Collectors.groupingBy(Extras.Thing::id, Collectors.counting()));
        waiting = print.extras().things().stream().filter(i -> i.placed() && found.getOrDefault(i.id(), 0) < all.get(i.id())).toList();
        rows = build();
    }

    static List<Hud.Row> rows() {
        return Capture.marking() ? Capture.rows() : rows;
    }

    private static List<Hud.Row> hints() {
        var level = Minecraft.getInstance().level;
        boolean fits = active.y >= level.getMinY() && active.y + print.h() - 1 <= level.getMaxY();
        return List.of(fits ? Hud.Row.of(Items.FILLED_MAP, active.name) : Hud.Row.of(Items.BARRIER, t("Sticks out of the world"), Theme.RED_LIGHT), Hud.Row.of(Items.EMERALD, t("Left click or Enter: put it here"), Theme.GREEN), Hud.Row.of(Items.LADDER, t("Mouse wheel: higher, lower")),
                Hud.Row.of(Items.COMPASS, t("R: turn, M: mirror")), Hud.Row.of(Items.BARRIER, t("Right click: cancel"), Theme.RED_LIGHT));
    }

    private static List<Hud.Row> build() {
        List<Hud.Row> out = new ArrayList<>();
        out.add(Hud.Row.of(Items.FILLED_MAP, active.name + "  " + (scanned ? percent(done(), blocks) : "…"), done() == blocks ? Theme.GREEN : Theme.TEXT));
        LocalPlayer player = Minecraft.getInstance().player;
        double dx = active.x + print.w() / 2.0 - player.getX(), dz = active.z + print.l() / 2.0 - player.getZ();
        double away = Math.sqrt(dx * dx + dz * dz) - Math.max(print.w(), print.l()) / 2.0;
        if (away > 48) {
            out.add(Hud.Row.of(Items.COMPASS, arrow(player, dx, dz) + " " + t("%s blocks away", Math.round(away)), Theme.YELLOW));
            return out;
        }
        if (!active.all) out.add(Hud.Row.of(Items.LADDER, t("Layer %s of %s", active.layer + 1, print.h()) + " · " + (open[active.layer] == 0 ? t("done") : t("%s left", open[active.layer]))));
        if (wrong() > 0) out.add(Hud.Row.of(Items.REDSTONE, t("%s wrong", wrong()) + mistake(player), Theme.RED_LIGHT));
        BlockState s = looked == null ? null : at(looked);
        if (s != null) {
            Item item = Materials.of(s).keySet().stream().findFirst().orElse(s.getBlock().asItem());
            int n = carried.getOrDefault(item, 0);
            out.add(Hud.Row.of(item == Items.AIR ? Items.STRUCTURE_VOID : item, "» " + s.getBlock().getName().getString() + facing(s), n > 0 ? Theme.GREEN : Theme.RED_LIGHT));
        }
        if (instead() instanceof Item there) out.add(Hud.Row.of(there, t("%s: use %s instead", Modules.BLUEPRINT_SWAP.display(), new ItemStack(there).getHoverName().getString()), Theme.YELLOW));
        BlockPos p = doubtful();
        if (p != null) {
            Block there = Minecraft.getInstance().level.getBlockState(p).getBlock();
            out.add(Hud.Row.of(there.asItem() == Items.AIR ? Items.STRUCTURE_VOID : there.asItem(), looked == null ? t("%s: %s belongs here", Modules.BLUEPRINT_SWAP.display(), name(there)) : t("%s: is right like this", Modules.BLUEPRINT_SWAP.display()), Theme.YELLOW));
        }
        if (undoable()) out.add(Hud.Row.of(Items.BARRIER, t("%s: not needed here after all", Modules.BLUEPRINT_SWAP.display()), Theme.YELLOW));
        if (fits != null) out.add(fits ? Hud.Row.of(Items.EMERALD, t("Fits, place it"), Theme.GREEN)
                : Hud.Row.of(Items.BARRIER, s != null && Materials.of(s).containsKey(player.getMainHandItem().getItem()) ? t("Would face the wrong way") : t("Not the right block"), Theme.RED_LIGHT));
        List<Need> needs = needs(active.all ? -1 : active.layer);
        needs.stream().filter(n -> n.open() > 0).limit(4).forEach(n -> out.add(Hud.Row.of(n.item, t("%s to place", n.open() + " " + new ItemStack(n.item).getHoverName().getString()) + " · " + t("with you %s", n.carried)
                        + (n.stored > 0 ? " · " + t("chests %s", n.stored) : "") + (n.mates > 0 ? " · " + t("friends %s", n.mates) : ""),
                n.carried >= n.open() ? Theme.GREEN : n.missing() == 0 ? Theme.YELLOW : Theme.TEXT)));
        if (active.all) also(print).stream().filter(a -> a.mob && a.have < Math.max(1, a.need)).limit(2)
                .forEach(a -> out.add(Hud.Row.of(a.icon, a.have + "/" + (a.need == 0 ? "?" : a.need) + " " + name(a.id), Theme.YELLOW)));
        Together.mates().stream().filter(Together.Mate::online).limit(4)
                .forEach(m -> out.add(Hud.Row.of(Items.PLAYER_HEAD, m.name() + " · " + (m.layer() < 0 ? t("all layers") : t("Layer %s", m.layer() + 1)), Theme.MUTED)));
        return out;
    }

    private static String arrow(LocalPlayer player, double dx, double dz) {
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        double angle = Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot();
        return arrows[Math.floorMod(Math.round(angle / 45), 8)];
    }

    /** Way to the nearest mistake, e.g. " · ↗ 12 m, 3 higher". */
    private static String mistake(LocalPlayer player) {
        BlockPos nearest = null;
        double best = Double.MAX_VALUE;
        for (var i = mistakes.iterator(); i.hasNext();) {
            int cell = i.nextInt();
            if (checks[cell] == Materials.Check.EXTRA && !Modules.BLUEPRINT_EXTRA.value) continue;
            BlockPos p = position(cell);
            double away = p.distToCenterSqr(player.position());
            if (away >= best) continue;
            best = away;
            nearest = p;
        }
        if (nearest == null) return "";
        double dx = nearest.getX() + 0.5 - player.getX(), dz = nearest.getZ() + 0.5 - player.getZ();
        int up = nearest.getY() - player.blockPosition().getY();
        return " · " + arrow(player, dx, dz) + " " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " m" + (up > 1 ? ", " + t("%s higher", up) : up < 0 ? ", " + t("%s lower", -up) : "");
    }

    /** Of an animal, in the language of the game. */
    public static String name(String mob) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(mob)).map(e -> e.getDescription().getString()).orElse(mob);
    }

    /** How a block has to be placed, as far as the player decides it. */
    private static String facing(BlockState s) {
        List<String> out = new ArrayList<>();
        String facing = Materials.value(s, "facing"), axis = Materials.value(s, "axis"), half = Materials.value(s, "half"), type = Materials.value(s, "type");
        if (facing == null && Materials.value(s, "rotation") != null) facing = Materials.direction(s).getName();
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
        String face = Materials.value(s, "face"), hinge = Materials.value(s, "hinge"), delay = Materials.value(s, "delay"), note = Materials.value(s, "note");
        if ("ceiling".equals(face) || "true".equals(Materials.value(s, "hanging"))) out.add(t("on the ceiling"));
        if ("wall".equals(face)) out.add(t("on the wall"));
        if (hinge != null) out.add(t(hinge.equals("left") ? "hinge left" : "hinge right"));
        if (delay != null) out.add(t("delay %s", delay));
        if ("subtract".equals(Materials.value(s, "mode"))) out.add(t("front torch on"));
        if (note != null) out.add(t("note %s", note));
        if (Materials.on(s)) out.add(t(s.getBlock() instanceof LeverBlock ? "switched on" : "open"));
        if (Materials.of(s).size() > 1 && "true".equals(Materials.value(s, "waterlogged"))) out.add(t("with water"));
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
