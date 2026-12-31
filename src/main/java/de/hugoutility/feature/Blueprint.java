package de.hugoutility.feature;

import com.mojang.serialization.Dynamic;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.BlockStateData;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.StairsShape;

/**
 * The blocks of a schematic. Reads .litematic, .schem, .schematic and .nbt.
 *
 * @param w size in x, h in y, l in z
 * @param cells number in the palette for every block: x first, then z, then y
 * @param unknown blocks this Minecraft version does not have
 * @param extras animals, minecarts, contents and signs
 */
public record Blueprint(String name, String author, int w, int h, int l, List<BlockState> palette, char[] cells, int unknown, Extras extras) {
    /** Places the schematic says nothing about. */
    static final BlockState ANY = Blocks.STRUCTURE_VOID.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int MAX_CELLS = 8_000_000;
    private static final long MAX_MEMORY = 256L << 20;
    /** Minecraft 1.12.2 and 1.13: numbers instead of names before, no version in old files after. */
    private static final int NUMBERS = 1343, NAMES = 1519;

    /** The message is a text for the player. */
    public static final class Unreadable extends IOException {
        Unreadable(String message) {
            super(message);
        }
    }

    /** Collects states and gives them numbers. */
    private static final class Palette {
        final List<BlockState> states = new ArrayList<>(List.of(ANY, AIR));
        private final Map<BlockState, Integer> numbers = new HashMap<>(Map.of(ANY, 0, AIR, 1));

        int number(BlockState s) {
            // Also the air of caves and the void.
            return s.isAir() ? 1 : numbers.computeIfAbsent(s, k -> {
                states.add(k);
                return states.size() - 1;
            });
        }
    }

    public static Blueprint read(byte[] file, String fileName) throws IOException {
        String name = fileName.replaceFirst(".*[/\\\\]", "").replaceFirst("\\.[^.]*$", "");
        try {
            CompoundTag root = tag(file);
            if (root.contains("Regions")) return litematic(root, name);
            if (root.contains("Schematic")) root = root.getCompoundOrEmpty("Schematic");
            if (root.contains("Palette") || root.getCompoundOrEmpty("Blocks").contains("Palette")) return sponge(root, name);
            if (root.contains("Blocks") && root.contains("Data")) return numbers(root, name);
            if (root.contains("palette") || root.contains("palettes")) return structure(root, name);
        } catch (Unreadable e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Broken files can fail anywhere: NBT, compression, numbers outside the palette.
            throw (Unreadable) new Unreadable("This file is damaged").initCause(e);
        }
        throw new Unreadable("This is not a schematic");
    }

    private static CompoundTag tag(byte[] file) throws IOException {
        boolean packed = file.length > 2 && (file[0] & 255) == 0x1F && (file[1] & 255) == 0x8B;
        InputStream in = new ByteArrayInputStream(file);
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(packed ? new GZIPInputStream(in) : in))) {
            return NbtIo.read(data, NbtAccounter.create(MAX_MEMORY));
        }
    }

    private static char[] cells(long w, long h, long l) throws Unreadable {
        if (w <= 0 || h <= 0 || l <= 0) throw new Unreadable("This file is damaged");
        if (w > MAX_CELLS || h > MAX_CELLS || l > MAX_CELLS || w * h > MAX_CELLS || w * h * l > MAX_CELLS) throw new Unreadable("This schematic is too big");
        return new char[(int) (w * h * l)];
    }

    // ---- Formats ----

    private static Blueprint litematic(CompoundTag root, String fileName) throws IOException {
        int version = root.getIntOr("MinecraftDataVersion", NAMES);
        CompoundTag regions = root.getCompoundOrEmpty("Regions"), about = root.getCompoundOrEmpty("Metadata");
        record Region(CompoundTag tag, int x, int y, int z, int w, int h, int l) {}
        List<Region> all = new ArrayList<>();
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (String key : regions.keySet()) {
            CompoundTag r = regions.getCompoundOrEmpty(key), at = r.getCompoundOrEmpty("Position"), size = r.getCompoundOrEmpty("Size");
            int w = size.getIntOr("x", 0), h = size.getIntOr("y", 0), l = size.getIntOr("z", 0);
            // A negative size reaches backwards from the position.
            int x = at.getIntOr("x", 0) + Math.min(0, w + 1), y = at.getIntOr("y", 0) + Math.min(0, h + 1), z = at.getIntOr("z", 0) + Math.min(0, l + 1);
            Region region = new Region(r, x, y, z, Math.abs(w), Math.abs(h), Math.abs(l));
            all.add(region);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x + region.w);
            y1 = Math.max(y1, y + region.h);
            z1 = Math.max(z1, z + region.l);
        }
        int w = x1 - x0, h = y1 - y0, l = z1 - z0, unknown = 0;
        char[] cells = cells((long) x1 - x0, (long) y1 - y0, (long) z1 - z0);
        Palette palette = new Palette();
        Extras.Reader extras = new Extras.Reader(version, w, h, l);
        for (Region r : all) {
            CompoundTag at = r.tag.getCompoundOrEmpty("Position");
            extras.entities(r.tag.getListOrEmpty("Entities"), new double[] {at.getIntOr("x", 0) - x0, at.getIntOr("y", 0) - y0, at.getIntOr("z", 0) - z0});
            extras.tiles(r.tag.getListOrEmpty("TileEntities"));
            ListTag states = r.tag.getListOrEmpty("BlockStatePalette");
            int[] numbers = new int[states.size()];
            for (int i = 0; i < numbers.length; i++) numbers[i] = number(palette, states.getCompoundOrEmpty(i), version);
            long[] data = r.tag.getLongArray("BlockStates").orElseThrow();
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(numbers.length - 1)), i = 0;
            for (int y = 0; y < r.h; y++) for (int z = 0; z < r.l; z++) for (int x = 0; x < r.w; x++, i++) {
                int n = numbers[unpack(data, bits, i)];
                if (n < 0) unknown++;
                // Regions may overlap; the air of one must not remove the blocks of another.
                int cell = ((y + r.y - y0) * l + z + r.z - z0) * w + x + r.x - x0;
                if (n > 1 || cells[cell] == 0) cells[cell] = (char) Math.max(0, n);
            }
        }
        return new Blueprint(text(about.getStringOr("Name", ""), fileName), text(about.getStringOr("Author", ""), ""), w, h, l, List.copyOf(palette.states), cells, unknown, extras.done());
    }

    /** Numbers of a fixed amount of bits, also across the border of two longs. */
    static int unpack(long[] data, int bits, int index) {
        long bit = (long) index * bits;
        int at = (int) (bit >> 6), shift = (int) (bit & 63);
        long v = data[at] >>> shift;
        if (shift + bits > 64) v |= data[at + 1] << 64 - shift;
        return (int) (v & (1L << bits) - 1);
    }

    /** WorldEdit since 1.13, versions 1 to 3. */
    private static Blueprint sponge(CompoundTag root, String fileName) throws IOException {
        CompoundTag blocks = root.contains("Blocks") ? root.getCompoundOrEmpty("Blocks") : root, about = root.getCompoundOrEmpty("Metadata");
        int version = root.getIntOr("DataVersion", NAMES), w = size(root, "Width"), h = size(root, "Height"), l = size(root, "Length"), unknown = 0;
        CompoundTag states = blocks.getCompoundOrEmpty("Palette");
        Palette palette = new Palette();
        Map<Integer, Integer> numbers = new HashMap<>();
        for (String s : states.keySet()) numbers.put(states.getIntOr(s, 0), number(palette, parse(s), version));
        byte[] data = blocks.getByteArray(blocks.contains("Data") ? "Data" : "BlockData").orElseThrow();
        char[] cells = cells(w, h, l);
        for (int i = 0, at = 0; i < cells.length; i++) {
            int v = 0, shift = 0;
            byte b;
            do {
                b = data[at++];
                v |= (b & 127) << shift;
                shift += 7;
            } while (b < 0);
            int n = numbers.get(v);
            if (n < 0) unknown++;
            cells[i] = (char) Math.max(0, n);
        }
        Extras.Reader extras = new Extras.Reader(version, w, h, l);
        int[] offset = root.getIntArray("Offset").filter(o -> o.length == 3).orElse(new int[3]);
        extras.entities(root.getListOrEmpty("Entities"), new double[3], new double[] {-offset[0], -offset[1], -offset[2]});
        extras.tiles(blocks.contains("BlockEntities") ? blocks.getListOrEmpty("BlockEntities") : root.getListOrEmpty("TileEntities"));
        ListTag notes = about.getListOrEmpty("HugoNotes");
        for (int i = 0; i < notes.size(); i++) extras.note(notes.getStringOr(i, ""));
        return new Blueprint(text(about.getStringOr("Name", ""), fileName), text(about.getStringOr("Author", ""), ""), w, h, l, List.copyOf(palette.states), cells, unknown, extras.done());
    }

    private static int size(CompoundTag root, String side) {
        return root.getShortOr(side, (short) 0) & 0xFFFF;
    }

    /** MCEdit and old Schematica files from before 1.13. */
    private static Blueprint numbers(CompoundTag root, String fileName) throws IOException {
        int w = size(root, "Width"), h = size(root, "Height"), l = size(root, "Length"), unknown = 0;
        byte[] blocks = root.getByteArray("Blocks").orElseThrow(), data = root.getByteArray("Data").orElseThrow(), add = root.getByteArray("AddBlocks").orElse(new byte[0]);
        char[] cells = cells(w, h, l);
        Palette palette = new Palette();
        Map<Integer, Integer> numbers = new HashMap<>();
        for (int i = 0; i < cells.length; i++) {
            int high = i / 2 < add.length ? add[i / 2] >> (i % 2 == 0 ? 0 : 4) & 15 : 0;
            int n = high > 0 ? -1 : numbers.computeIfAbsent((blocks[i] & 255) << 4 | data[i] & 15, k ->
                    number(palette, (CompoundTag) BlockStateData.getTag(k).convert(NbtOps.INSTANCE).getValue(), NUMBERS));
            if (n < 0) unknown++;
            cells[i] = (char) Math.max(0, n);
        }
        Extras.Reader extras = new Extras.Reader(root.getIntOr("DataVersion", NUMBERS), w, h, l);
        extras.entities(root.getListOrEmpty("Entities"), new double[3], new double[] {-root.getIntOr("WEOriginX", 0), -root.getIntOr("WEOriginY", 0), -root.getIntOr("WEOriginZ", 0)});
        extras.tiles(root.getListOrEmpty("TileEntities"));
        halves(palette, cells, w * l);
        return new Blueprint(fileName, "", w, h, l, List.copyOf(palette.states), cells, unknown, extras.done());
    }

    /** Before 1.13 each half of a door or tall plant only knew a part: the lower one the direction and plant, the upper one the hinge. */
    private static void halves(Palette palette, char[] cells, int layer) {
        for (int i = layer; i < cells.length; i++) {
            BlockState up = palette.states.get(cells[i]), low = palette.states.get(cells[i - layer]);
            boolean door = up.getBlock() instanceof DoorBlock && low.getBlock() == up.getBlock();
            if (!door && !(up.getBlock() instanceof DoublePlantBlock && low.getBlock() instanceof DoublePlantBlock)) continue;
            if (up.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.UPPER || low.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.LOWER) continue;
            if (door) low = low.setValue(DoorBlock.HINGE, up.getValue(DoorBlock.HINGE));
            cells[i - layer] = (char) palette.number(low);
            cells[i] = (char) palette.number(low.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        }
    }

    /** Structure blocks. */
    private static Blueprint structure(CompoundTag root, String fileName) throws IOException {
        ListTag size = root.getListOrEmpty("size"), blocks = root.getListOrEmpty("blocks");
        ListTag states = root.contains("palette") ? root.getListOrEmpty("palette") : (ListTag) root.getListOrEmpty("palettes").get(0);
        int version = root.getIntOr("DataVersion", NAMES), w = size.getIntOr(0, 0), h = size.getIntOr(1, 0), l = size.getIntOr(2, 0), unknown = 0;
        char[] cells = cells(w, h, l);
        Palette palette = new Palette();
        int[] numbers = new int[states.size()];
        for (int i = 0; i < numbers.length; i++) numbers[i] = number(palette, states.getCompoundOrEmpty(i), version);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompoundOrEmpty(i);
            ListTag at = b.getListOrEmpty("pos");
            int n = numbers[b.getIntOr("state", 0)];
            if (n < 0) unknown++;
            cells[(at.getIntOr(1, 0) * l + at.getIntOr(2, 0)) * w + at.getIntOr(0, 0)] = (char) Math.max(0, n);
        }
        Extras.Reader extras = new Extras.Reader(version, w, h, l);
        extras.entities(root.getListOrEmpty("entities"), new double[3]);
        extras.tiles(blocks);
        return new Blueprint(fileName, text(root.getStringOr("author", ""), ""), w, h, l, List.copyOf(palette.states), cells, unknown, extras.done());
    }

    interface World {
        BlockState at(int x, int y, int z);
    }

    /** From the world. @param extras is asked after all blocks */
    static Blueprint of(String name, String author, int w, int h, int l, World world, java.util.function.Supplier<Extras> extras) {
        char[] cells = new char[w * h * l];
        Palette palette = new Palette();
        for (int y = 0, i = 0; y < h; y++) for (int z = 0; z < l; z++) for (int x = 0; x < w; x++, i++) cells[i] = (char) palette.number(world.at(x, y, z));
        return new Blueprint(name, author, w, h, l, List.copyOf(palette.states), cells, 0, extras.get());
    }

    /** Names from files other people made: one short line. */
    private static String text(String s, String otherwise) {
        String clean = s.replaceAll("§.|\\p{Cntrl}", "").strip();
        return clean.isEmpty() || clean.equals("Unnamed") ? otherwise : clean.substring(0, Math.min(60, clean.length()));
    }

    // ---- States ----

    /** @return -1 if this block does not exist here */
    private static int number(Palette palette, CompoundTag tag, int version) {
        BlockState s = state(tag, version);
        return s == null ? -1 : palette.number(s);
    }

    private static BlockState state(CompoundTag saved, int version) {
        int now = SharedConstants.getCurrentVersion().dataVersion().version();
        Tag fixed = version >= now ? saved : DataFixers.getDataFixer().update(References.BLOCK_STATE, new Dynamic<>(NbtOps.INSTANCE, saved), version, now).getValue();
        CompoundTag tag = (CompoundTag) fixed;
        // The two names became lower case in 26.3.
        Identifier id = Identifier.tryParse(tag.getStringOr("Name", tag.getStringOr("id", "")));
        Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) return null;
        CompoundTag values = tag.getCompoundOrEmpty(tag.contains("Properties") ? "Properties" : "properties");
        BlockState s = block.defaultBlockState();
        for (Property<?> p : List.copyOf(s.getProperties())) s = with(s, p, values.getStringOr(p.getName(), ""));
        return s;
    }

    static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }

    /** "minecraft:oak_stairs[facing=north,half=top]" */
    private static CompoundTag parse(String text) {
        String[] parts = text.split("[\\[\\]]");
        CompoundTag tag = new CompoundTag(), values = new CompoundTag();
        tag.putString("Name", parts[0].contains(":") ? parts[0] : "minecraft:" + parts[0]);
        if (parts.length > 1) for (String p : parts[1].split(",")) {
            String[] pair = p.split("=", 2);
            if (pair.length == 2) values.putString(pair[0].strip(), pair[1].strip());
        }
        tag.put("Properties", values);
        return tag;
    }

    static String text(BlockState s) {
        String values = s.getProperties().stream().map(p -> p.getName() + "=" + value(s, p)).collect(Collectors.joining(","));
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()) + (values.isEmpty() ? "" : "[" + values + "]");
    }

    static <T extends Comparable<T>> String value(BlockState s, Property<T> p) {
        return p.getName(s.getValue(p));
    }

    // ---- Use ----

    public BlockState at(int cell) {
        return palette.get(cells[cell]);
    }

    public int cell(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= l ? -1 : (y * l + z) * w + x;
    }

    /** How often every entry of the palette occurs. */
    public int[] counts() {
        int[] out = new int[palette.size()];
        for (char c : cells) out[c]++;
        return out;
    }

    /** Blocks somebody has to place; flowing water and upper halves of doors come by themselves. */
    public int blocks() {
        int[] counts = counts();
        int sum = 0;
        for (int i = 2; i < counts.length; i++) if (!Materials.of(palette.get(i)).isEmpty()) sum += counts[i];
        return sum;
    }

    /** First mirrored along x, then turned clockwise. */
    public Blueprint turned(int quarters, boolean mirrored) {
        int q = quarters & 3;
        if (q == 0 && !mirrored) return this;
        int nw = q % 2 == 0 ? w : l, nl = q % 2 == 0 ? l : w;
        char[] out = new char[cells.length];
        for (int y = 0, i = 0; y < h; y++) for (int z = 0; z < l; z++) for (int x = 0; x < w; x++, i++) {
            int mx = mirrored ? w - 1 - x : x;
            int tx = q == 0 ? mx : q == 1 ? l - 1 - z : q == 2 ? w - 1 - mx : z, tz = q == 0 ? z : q == 1 ? mx : q == 2 ? l - 1 - z : w - 1 - mx;
            out[(y * nl + tz) * nw + tx] = cells[i];
        }
        Rotation rotation = Rotation.values()[q];
        List<BlockState> states = palette.stream().map(s -> (mirrored ? mirror(s) : s).rotate(rotation)).toList();
        return new Blueprint(name, author, nw, h, nl, states, out, unknown, extras.turned(q, mirrored, w, l));
    }

    /** With what a player chose for single places, "@x/y/z" → {@link #choice}; everything else in the map is left alone. */
    Blueprint added(Map<String, String> more) {
        List<BlockState> states = new ArrayList<>(palette);
        char[] out = cells.clone();
        more.forEach((at, id) -> {
            String[] p = at.startsWith("@") ? at.substring(1).split("/") : new String[0];
            BlockState s = chosen(id);
            if (p.length != 3 || s == null || !at.matches("@\\d{1,4}/\\d{1,4}/\\d{1,4}")) return;
            int cell = cell(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            if (cell < 0) return;
            out[cell] = (char) states.size();
            states.add(s);
        });
        return states.size() == palette.size() ? this : new Blueprint(name, author, w, h, l, List.copyOf(states), out, unknown, extras);
    }

    /** Block and direction as "minecraft:observer/facing.north", as they are in the file and not as they stand turned. */
    static String choice(BlockState s, int quarters, boolean mirrored) {
        BlockState r = s.rotate(Rotation.values()[-quarters & 3]), plain = mirrored ? mirror(r) : r;
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()) + plain.getProperties().stream().filter(p -> Materials.CHOSEN.contains(p.getName())).map(p -> "/" + p.getName() + "." + value(plain, p)).collect(Collectors.joining());
    }

    private static BlockState chosen(String text) {
        String[] parts = text.split("/");
        Block block = Identifier.tryParse(parts[0]) instanceof Identifier i ? BuiltInRegistries.BLOCK.getOptional(i).orElse(null) : null;
        if (block == null) return null;
        BlockState s = block.defaultBlockState();
        for (Property<?> p : List.copyOf(s.getProperties())) for (String v : parts) if (v.startsWith(p.getName() + ".")) s = with(s, p, v.substring(p.getName().length() + 1));
        return s;
    }

    /** Where a place of the turned blueprint is in this one, as "@x/y/z". */
    String origin(int x, int y, int z, int quarters, boolean mirrored) {
        int q = quarters & 3, mx = q == 0 ? x : q == 1 ? z : q == 2 ? w - 1 - x : w - 1 - z, oz = q == 0 ? z : q == 1 ? l - 1 - x : q == 2 ? l - 1 - z : x;
        return "@" + (mirrored ? w - 1 - mx : mx) + "/" + y + "/" + oz;
    }

    /** With other blocks in the places of some, given as items. */
    Blueprint swapped(Map<Item, Item> swaps) {
        if (swaps.isEmpty()) return this;
        List<BlockState> states = palette.stream().map(s -> swaps.get(s.getBlock().asItem()) instanceof Item to ? Materials.swap(s, to) : s).toList();
        return new Blueprint(name, author, w, h, l, states, cells, unknown, extras);
    }

    /** The game itself leaves double chests torn apart and corners of stairs the wrong way round. */
    private static BlockState mirror(BlockState s) {
        BlockState m = s.mirror(Mirror.FRONT_BACK);
        if (s.getBlock() instanceof ChestBlock) return m.setValue(ChestBlock.TYPE, s.getValue(ChestBlock.TYPE).getOpposite());
        if (!(s.getBlock() instanceof StairBlock)) return m;
        return s.setValue(StairBlock.FACING, Mirror.FRONT_BACK.mirror(s.getValue(StairBlock.FACING))).setValue(StairBlock.SHAPE, switch (s.getValue(StairBlock.SHAPE)) {
            case STRAIGHT -> StairsShape.STRAIGHT;
            case INNER_LEFT -> StairsShape.INNER_RIGHT;
            case INNER_RIGHT -> StairsShape.INNER_LEFT;
            case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
            case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
        });
    }

    /** As a .schem file with what this mod can show. */
    public byte[] write() throws IOException {
        CompoundTag root = new CompoundTag(), states = new CompoundTag(), about = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        root.putShort("Width", (short) w);
        root.putShort("Height", (short) h);
        root.putShort("Length", (short) l);
        for (int i = 0; i < palette.size(); i++) states.putInt(text(palette.get(i)), i);
        root.put("Palette", states);
        root.putInt("PaletteMax", palette.size());
        ByteArrayOutputStream data = new ByteArrayOutputStream(cells.length);
        for (char c : cells) {
            int v = c;
            for (; v > 127; v >>>= 7) data.write(v & 127 | 128);
            data.write(v);
        }
        root.putByteArray("BlockData", data.toByteArray());
        about.putString("Name", name);
        about.putString("Author", author);
        ListTag things = new ListTag(), tiles = new ListTag(), notes = new ListTag();
        for (Extras.Thing t : extras.things()) {
            CompoundTag e = new CompoundTag();
            ListTag at = new ListTag();
            for (double d : new double[] {t.x(), t.y(), t.z()}) at.add(DoubleTag.valueOf(d));
            e.putString("Id", t.id());
            e.put("Pos", at);
            things.add(e);
        }
        extras.inside().forEach((id, count) -> {
            for (int left = count; left > 0; left -= 64) {
                CompoundTag tile = new CompoundTag(), item = new CompoundTag();
                ListTag items = new ListTag();
                item.putString("id", id);
                item.putInt("count", Math.min(64, left));
                items.add(item);
                tile.putString("Id", "minecraft:hopper");
                tile.putIntArray("Pos", new int[3]);
                tile.put("Items", items);
                tiles.add(tile);
            }
        });
        extras.notes().forEach(n -> notes.add(StringTag.valueOf(n)));
        root.put("Entities", things);
        root.put("BlockEntities", tiles);
        about.put("HugoNotes", notes);
        root.put("Metadata", about);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }
}
