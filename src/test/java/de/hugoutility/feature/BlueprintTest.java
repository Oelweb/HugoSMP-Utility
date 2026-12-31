package de.hugoutility.feature;

import static org.junit.jupiter.api.Assertions.*;

import de.hugoutility.feature.Materials.Check;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.Test;

class BlueprintTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final int OLD = 3465; // 1.20.1

    private static byte[] pack(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    private static CompoundTag xyz(int x, int y, int z) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        return t;
    }

    private static CompoundTag state(String name, String... values) {
        CompoundTag t = new CompoundTag(), p = new CompoundTag();
        t.putString("Name", "minecraft:" + name);
        for (int i = 0; i < values.length; i += 2) p.putString(values[i], values[i + 1]);
        t.put("Properties", p);
        return t;
    }

    private static ListTag list(CompoundTag... tags) {
        ListTag l = new ListTag();
        l.addAll(List.of(tags));
        return l;
    }

    /** 3 x 2 x 2: stone, stairs to the east, air, something unknown. */
    private static Blueprint litematic() throws IOException {
        int[] states = {1, 2, 0, 3, 1, 1, 0, 0, 0, 0, 0, 4};
        long data = 0;
        for (int i = 0; i < states.length; i++) data |= (long) states[i] << i * 3;
        CompoundTag root = new CompoundTag(), regions = new CompoundTag(), a = new CompoundTag(), about = new CompoundTag();
        a.put("Position", xyz(5, 0, 5));
        a.put("Size", xyz(-3, 2, 2)); // Reaches from 3 to 5
        a.put("BlockStatePalette", list(state("air"), state("stone"), state("oak_stairs", "facing", "east", "half", "top"), state("made_up"), state("grass")));
        a.putLongArray("BlockStates", new long[] {data});
        regions.put("a", a);
        root.put("Regions", regions);
        root.putInt("MinecraftDataVersion", OLD);
        about.putString("Name", "§cMy\nfarm");
        about.putString("Author", "Ben");
        root.put("Metadata", about);
        return Blueprint.read(pack(root), "dir/file.litematic");
    }

    private static final BlockState STAIRS = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST).setValue(BlockStateProperties.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);

    @Test
    void readsLitematic() throws IOException {
        Blueprint b = litematic();
        assertEquals("Myfarm Ben 3 2 2 1", b.name() + " " + b.author() + " " + b.w() + " " + b.h() + " " + b.l() + " " + b.unknown());
        assertSame(Blocks.STONE, b.at(b.cell(0, 0, 0)).getBlock());
        assertSame(STAIRS, b.at(b.cell(1, 0, 0)));
        assertTrue(b.at(b.cell(2, 0, 0)).isAir());
        assertSame(Blueprint.ANY, b.at(b.cell(0, 0, 1)));
        // Has had another name since 1.20.3.
        assertSame(Blocks.SHORT_GRASS, b.at(b.cell(2, 1, 1)).getBlock());
        assertEquals(5, b.blocks());
        assertEquals(-1, b.cell(3, 0, 0));
        assertEquals(-1, b.cell(0, -1, 0));
    }

    private static CompoundTag thing(String id, double x, double y, double z) {
        CompoundTag t = new CompoundTag();
        ListTag at = new ListTag();
        for (double d : new double[] {x, y, z}) at.add(DoubleTag.valueOf(d));
        t.putString("id", id);
        t.put("Pos", at);
        return t;
    }

    @Test
    void readsAnimalsContentsAndSigns() throws IOException {
        CompoundTag root = new CompoundTag(), regions = new CompoundTag(), a = new CompoundTag(), sign = new CompoundTag(), front = new CompoundTag(), hopper = new CompoundTag(), item = new CompoundTag(), cart = thing("minecraft:hopper_minecart", 0.5, 0, 1.5);
        a.put("Position", xyz(5, 0, 5));
        a.put("Size", xyz(-3, 2, 2)); // Positions count from the corner at 5, not from the smallest one at 3.
        a.put("BlockStatePalette", list(state("air"), state("hopper")));
        a.putLongArray("BlockStates", new long[] {1});
        cart.put("Passengers", list(thing("minecraft:villager", 0, 0, 0)));
        a.put("Entities", list(thing("minecraft:fox", -1.5, 0, 0.5), thing("minecraft:chicken", 900, 0, 0), cart, thing("minecraft:arrow", 0, 0, 0)));
        ListTag lines = new ListTag();
        for (String s : new String[] {"\"foxes go on \"", "{\"text\":\"carpet\",\"extra\":[\" 2 each\"]}", "\"\"", "\"Bone meal, turtle\""}) lines.add(StringTag.valueOf(s));
        front.put("messages", lines);
        sign.putString("id", "minecraft:sign");
        sign.put("front_text", front);
        item.putString("id", "minecraft:stone");
        item.putByte("Count", (byte) 41);
        hopper.putString("id", "minecraft:hopper");
        hopper.put("Items", list(item, item));
        a.put("TileEntities", list(sign, hopper));
        regions.put("a", a);
        root.put("Regions", regions);
        root.putInt("MinecraftDataVersion", OLD);

        Blueprint b = Blueprint.read(pack(root), "x.litematic");
        for (Blueprint p : List.of(b, b.turned(1, true).turned(1, true), Blueprint.read(b.write(), "x.schem"))) {
            Extras e = p.extras();
            assertEquals(List.of("minecraft:fox", "minecraft:chicken", "minecraft:hopper_minecart", "minecraft:villager", "minecraft:arrow"), e.things().stream().map(Extras.Thing::id).toList());
            assertEquals(new Extras.Thing("minecraft:fox", 0.5, 0, 0.5), e.things().getFirst());
            assertFalse(e.things().get(1).placed());
            assertEquals(Map.of("minecraft:stone", 82), e.inside());
            assertEquals(List.of("foxes go on carpet 2 each Bone meal, turtle"), e.notes());
            // Foxes are in the file already; an arrow is nothing to place.
            assertEquals(Set.of("minecraft:turtle", "minecraft:bone_meal"), Materials.hints(p).keySet());
            assertEquals(Map.of(Items.HOPPER, 1, Items.HOPPER_MINECART, 1), Materials.cost(p));
        }
        assertEquals(new Extras.Thing("minecraft:fox", 1.5, 0, 0.5), b.turned(1, false).extras().things().getFirst());
    }

    @Test
    void guessesWhatFarmsNeed() {
        assertEquals(Set.of("minecraft:villager"), hints("Iron farm v2", Blocks.STONE));
        assertEquals(Set.of(), hints("Iron door", Blocks.STONE));
        assertEquals(Set.of("minecraft:fox"), hints("berries", Blocks.HOPPER, Blocks.SWEET_BERRY_BUSH, Blocks.SWEET_BERRY_BUSH, Blocks.SWEET_BERRY_BUSH, Blocks.SWEET_BERRY_BUSH));
        assertEquals(Set.of("minecraft:hopper_minecart"), hints("track", Blocks.HOPPER, Blocks.POWERED_RAIL));
    }

    @Test
    void countsWhatSignsSay() {
        Extras signs = new Extras(List.of(), Map.of(), List.of("foxes go on carpet 2 each", "12 villagers here", "a cow"));
        Blueprint b = Blueprint.of("x", "", 5, 1, 1, (x, y, z) -> x < 3 ? RED_CARPET : Blocks.STONE.defaultBlockState(), () -> signs);
        Map<String, Materials.Hint> hints = Materials.hints(b);
        assertEquals(6, hints.get("minecraft:fox").count());
        assertEquals(12, hints.get("minecraft:villager").count());
        assertEquals(0, hints.get("minecraft:cow").count());
        assertEquals("minecraft:red_carpet 5 x", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.at(2).getBlock()) + " " + b.blocks() + " " + b.name());
    }

    private static final BlockState RED_CARPET = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("minecraft:red_carpet")).defaultBlockState();

    @Test
    void knowsWhichWay() {
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH), left = chest.setValue(ChestBlock.TYPE, ChestType.LEFT), right = chest.setValue(ChestBlock.TYPE, ChestType.RIGHT);
        assertTrue(Materials.right(left, chest));
        assertFalse(Materials.right(left, chest.setValue(ChestBlock.FACING, Direction.EAST)));
        assertFalse(Materials.right(STAIRS, STAIRS.setValue(StairBlock.FACING, Direction.WEST)));
        assertTrue(Materials.right(STAIRS, STAIRS.setValue(BlockStateProperties.WATERLOGGED, true)));
        assertSame(Direction.EAST, Materials.direction(STAIRS));
        assertSame(Direction.UP, Materials.direction(Blocks.OAK_LOG.defaultBlockState()));
        assertNull(Materials.direction(Blocks.STONE.defaultBlockState()));
        // Both halves lead to the same place: seen from the north, left is the western one.
        BlockPos p = new BlockPos(10, 64, 5);
        assertEquals(p, Chests.first(p, chest));
        assertEquals(Chests.first(p, left), Chests.first(p.relative(Direction.EAST), right));
    }

    private static Set<String> hints(String name, Block... blocks) {
        List<BlockState> palette = new ArrayList<>(List.of(Blueprint.ANY, Blocks.AIR.defaultBlockState()));
        char[] cells = new char[blocks.length];
        for (int i = 0; i < blocks.length; i++) {
            palette.add(blocks[i].defaultBlockState());
            cells[i] = (char) (i + 2);
        }
        return Materials.hints(new Blueprint(name, "", blocks.length, 1, 1, palette, cells, 0, Extras.NONE)).keySet();
    }

    @Test
    void numbersAcrossTwoLongs() {
        long[] data = new long[2];
        for (int i = 0; i < 25; i++) {
            long v = i * 7 % 32;
            int bit = i * 5;
            data[bit / 64] |= v << bit % 64;
            if (bit % 64 > 59) data[bit / 64 + 1] |= v >>> 64 - bit % 64;
        }
        for (int i = 0; i < 25; i++) assertEquals(i * 7 % 32, Blueprint.unpack(data, 5, i));
    }

    @Test
    void writesWhatItReads() throws IOException {
        Blueprint a = litematic(), b = Blueprint.read(a.write(), "x.schem");
        assertEquals("Myfarm Ben 3 2 2", b.name() + " " + b.author() + " " + b.w() + " " + b.h() + " " + b.l());
        for (int i = 0; i < a.cells().length; i++) assertSame(a.at(i), b.at(i));
    }

    @Test
    void readsOldNumbersAndStructures() throws IOException {
        CompoundTag old = new CompoundTag();
        old.putShort("Width", (short) 2);
        old.putShort("Height", (short) 1);
        old.putShort("Length", (short) 1);
        old.putByteArray("Blocks", new byte[] {1, 17});
        old.putByteArray("Data", new byte[] {3, 1}); // Diorite, spruce log
        Blueprint b = Blueprint.read(pack(old), "a.schematic");
        assertEquals("a", b.name());
        assertSame(Blocks.DIORITE, b.at(0).getBlock());
        assertSame(Blocks.SPRUCE_LOG, b.at(1).getBlock());

        CompoundTag s = new CompoundTag(), block = new CompoundTag();
        ListTag size = new ListTag(), pos = new ListTag();
        for (int i : new int[] {1, 2, 1}) size.add(IntTag.valueOf(i));
        for (int i : new int[] {0, 1, 0}) pos.add(IntTag.valueOf(i));
        block.put("pos", pos);
        block.putInt("state", 0);
        s.put("size", size);
        s.put("palette", list(state("stone")));
        s.put("blocks", list(block));
        s.putInt("DataVersion", OLD);
        b = Blueprint.read(pack(s), "b.nbt");
        assertSame(Blueprint.ANY, b.at(0));
        assertSame(Blocks.STONE, b.at(1).getBlock());
    }

    @Test
    void saysWhatIsWrong() throws IOException {
        assertThrows(Blueprint.Unreadable.class, () -> Blueprint.read(new byte[0], "a.schem"));
        assertThrows(Blueprint.Unreadable.class, () -> Blueprint.read("hello, this is text".getBytes(), "a.schem"));
        assertEquals("This is not a schematic", assertThrows(Blueprint.Unreadable.class, () -> Blueprint.read(pack(new CompoundTag()), "a.schem")).getMessage());
        CompoundTag big = new CompoundTag();
        big.putShort("Width", (short) 2000);
        big.putShort("Height", (short) 2000);
        big.putShort("Length", (short) 2000);
        big.put("Palette", new CompoundTag());
        big.putByteArray("BlockData", new byte[5]);
        assertEquals("This schematic is too big", assertThrows(Blueprint.Unreadable.class, () -> Blueprint.read(pack(big), "a.schem")).getMessage());
    }

    @Test
    void turnsAndMirrors() throws IOException {
        Blueprint b = litematic();
        Blueprint r = b.turned(1, false);
        assertEquals("2 2 3", r.w() + " " + r.h() + " " + r.l());
        assertSame(Direction.SOUTH, r.at(r.cell(1, 0, 1)).getValue(StairBlock.FACING));
        assertSame(Direction.WEST, b.turned(0, true).at(b.cell(1, 0, 0)).getValue(StairBlock.FACING));
        same(b, r.turned(3, false));
        same(b, b.turned(0, true).turned(0, true));
        // The way Builds.turn counts: every step on what is shown has to match one step from the file.
        for (int q = 0; q < 4; q++) for (boolean m : new boolean[] {false, true}) {
            same(b.turned(q + 1 & 3, m), b.turned(q, m).turned(1, false));
            same(b.turned(-q & 3, !m), b.turned(q, m).turned(0, true));
        }
    }

    private static void same(Blueprint a, Blueprint b) {
        assertEquals(a.w() + " " + a.l(), b.w() + " " + b.l());
        for (int i = 0; i < a.cells().length; i++) assertSame(a.at(i), b.at(i));
    }

    @Test
    void comparesBlocks() {
        BlockState stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState();
        assertEquals(Check.DONE, Materials.check(stone, stone));
        assertEquals(Check.MISSING, Materials.check(stone, air));
        assertEquals(Check.MISSING, Materials.check(stone, Blocks.SHORT_GRASS.defaultBlockState()));
        assertEquals(Check.WRONG, Materials.check(stone, dirt));
        assertEquals(Check.EXTRA, Materials.check(air, dirt));
        assertEquals(Check.FREE, Materials.check(air, air));
        assertEquals(Check.FREE, Materials.check(Blueprint.ANY, dirt));
        assertEquals(Check.TURN, Materials.check(STAIRS, STAIRS.setValue(StairBlock.FACING, Direction.WEST)));
        assertEquals(Check.DONE, Materials.check(STAIRS, STAIRS.setValue(BlockStateProperties.WATERLOGGED, true)));
        // What the world changes by itself is not a mistake.
        BlockState bush = Blocks.SWEET_BERRY_BUSH.defaultBlockState();
        assertEquals(Check.DONE, Materials.check(bush.setValue(BlockStateProperties.AGE_3, 3), bush));
        assertEquals(Check.DONE, Materials.check(Blocks.GRASS_BLOCK.defaultBlockState(), dirt));
        assertEquals(Check.TURN, Materials.check(Blocks.TORCH.defaultBlockState(), Blocks.WALL_TORCH.defaultBlockState()));
        assertEquals(Check.TURN, Materials.check(Blocks.FARMLAND.defaultBlockState(), dirt));
    }

    private static BlockState block(String text) {
        String[] parts = text.split("[\\[\\]]");
        BlockState s = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(parts[0])).defaultBlockState();
        if (parts.length > 1) for (String p : parts[1].split(",")) for (var i : List.copyOf(s.getProperties())) if (i.getName().equals(p.split("=")[0])) s = Blueprint.with(s, i, p.split("=")[1]);
        return s;
    }

    private static Check check(String wanted, String there) {
        return Materials.check(block(wanted), block(there));
    }

    @Test
    void saysWhatIsNotFinishedYet() {
        assertEquals(Check.TURN, check("lever[powered=true]", "lever"));
        assertEquals(Check.DONE, check("lever", "lever[powered=true]"));
        assertEquals(Check.TURN, check("oak_fence_gate[open=true]", "oak_fence_gate"));
        assertEquals(Check.DONE, check("oak_fence_gate[open=true,powered=true]", "oak_fence_gate")); // Redstone opens it.
        assertEquals(Check.TURN, check("oak_stairs[waterlogged=true]", "oak_stairs"));
        assertEquals(Check.TURN, check("potted_poppy", "flower_pot"));
        assertEquals(Check.TURN, check("candle_cake", "cake"));
        assertEquals(Check.DONE, check("oak_sign[rotation=0]", "oak_sign[rotation=15]"));
        assertEquals(Check.TURN, check("oak_sign[rotation=0]", "oak_sign[rotation=3]"));
        assertEquals(Map.of(Items.OAK_STAIRS, 1, Items.WATER_BUCKET, 1), Materials.of(block("oak_stairs[waterlogged=true]")));
        assertSame(Items.FLOWER_POT, Materials.of(block("potted_poppy")).keySet().iterator().next());
        assertTrue(Materials.half(block("chest[type=left]"), block("chest")));
        assertFalse(Materials.half(block("chest[type=left]"), block("chest[facing=east]")));
        assertFalse(Materials.half(block("chest"), block("chest[type=left]")));
        assertSame(Direction.SOUTH, Materials.direction(block("oak_sign[rotation=0]")));
        assertSame(Direction.NORTH, Materials.direction(block("skeleton_skull[rotation=15]")));
    }

    @Test
    void remembersWhatWasSeen() {
        // Rock the server sends instead of far away blocks makes it worse, the real block makes it better again.
        assertTrue(Materials.worse(Check.DONE, Check.WRONG));
        assertTrue(Materials.worse(Check.FREE, Check.EXTRA));
        assertTrue(Materials.worse(Check.DONE, Check.MISSING));
        assertTrue(Materials.worse(Check.MISSING, Check.WRONG));
        assertFalse(Materials.worse(Check.WRONG, Check.MISSING));
        assertFalse(Materials.worse(Check.MISSING, Check.DONE));
        for (Check c : Check.values()) assertFalse(Materials.worse(Check.UNKNOWN, c));
        Check[] seen = {Check.DONE, Check.UNKNOWN, Check.FREE, Check.EXTRA, Check.MISSING};
        assertArrayEquals(seen, Materials.unpack(Materials.pack(seen), 5));
        assertNull(Materials.unpack(Materials.pack(seen), 4));
        assertNull(Materials.unpack(Materials.pack(seen), 6));
        assertNull(Materials.unpack("rubbish!", 5));
    }

    private static Blueprint column(BlockState... states) {
        List<BlockState> palette = new ArrayList<>(List.of(Blueprint.ANY, Blocks.AIR.defaultBlockState()));
        char[] cells = new char[states.length];
        for (int i = 0; i < states.length; i++) {
            palette.add(states[i]);
            cells[i] = (char) (i + 2);
        }
        return new Blueprint("a", "", 1, states.length, 1, palette, cells, 0, Extras.NONE);
    }

    @Test
    void countsOnlyWhatIsPlaced() {
        assertEquals(3, column(block("oak_door"), block("oak_door[half=upper]"), block("water"), block("water[level=3]"), block("stone")).blocks());
    }

    @Test
    void usesOtherBlocksOnlyWhereChosen() {
        Blueprint b = column(block("oak_stairs[facing=west,half=top]"), block("stone"), block("wall_torch[facing=east]"));
        assertSame(b, b.swapped(Map.of()));
        Blueprint s = b.swapped(Map.of(Items.OAK_STAIRS, Items.SPRUCE_STAIRS, Items.TORCH, Items.SOUL_TORCH));
        assertSame(block("spruce_stairs[facing=west,half=top]"), s.at(0));
        assertSame(Blocks.STONE, s.at(1).getBlock());
        assertSame(block("soul_wall_torch[facing=east]"), s.at(2));
        assertEquals(Check.WRONG, Materials.check(b.at(0), s.at(0))); // Never by itself, however similar.
        assertTrue(Materials.similar(Items.OAK_STAIRS).contains(Items.SPRUCE_STAIRS));
        assertFalse(Materials.similar(Items.OAK_STAIRS).contains(Items.STONE));
    }

    @Test
    void mirrorsDoubleChestsAndCorners() {
        for (String facing : List.of("north", "east", "south", "west")) {
            BlockState chest = block("chest[facing=" + facing + ",type=left]"), m = column(chest).turned(0, true).at(0);
            Direction before = ChestBlock.getConnectedDirection(chest);
            assertSame(before.getAxis() == Direction.Axis.X ? before.getOpposite() : before, ChestBlock.getConnectedDirection(m));
        }
        assertSame(block("oak_stairs[facing=west,shape=inner_right]"), column(block("oak_stairs[facing=east,shape=inner_left]")).turned(0, true).at(0));
        assertSame(block("oak_stairs[facing=north,shape=outer_left]"), column(block("oak_stairs[facing=north,shape=outer_right]")).turned(0, true).at(0));
    }

    @Test
    void joinsHalvesOfOldDoors() throws IOException {
        CompoundTag old = new CompoundTag();
        old.putShort("Width", (short) 1);
        old.putShort("Height", (short) 2);
        old.putShort("Length", (short) 1);
        old.putByteArray("Blocks", new byte[] {64, 64});
        old.putByteArray("Data", new byte[] {1, 9}); // Facing south, hinge on the right
        Blueprint b = Blueprint.read(pack(old), "a.schematic");
        assertSame(block("oak_door[facing=south,hinge=right]"), b.at(0));
        assertSame(block("oak_door[facing=south,hinge=right,half=upper]"), b.at(1));
    }

    @Test
    void drawsOnlyTheSideThatIsSeen() {
        // A rail: top and bottom in the very same place.
        float[] top = {0, .06f, 0, 0, 0, 0, .06f, 1, 0, 1, 1, .06f, 1, 1, 1, 1, .06f, 0, 1, 0}, bottom = {0, .06f, 1, 0, 0, 0, .06f, 0, 0, 1, 1, .06f, 0, 1, 1, 1, .06f, 1, 1, 0};
        for (float y : new float[] {-3, 5}) {
            assertEquals(y > 0, Ghosts.front(top, 0, 8, y, 2));
            assertEquals(y < 0, Ghosts.front(bottom, 0, 8, y, 2));
        }
    }

    @Test
    void addsWhatTheFileForgot() throws IOException {
        Blueprint b = litematic();
        assertSame(b, b.added(Map.of("minecraft:stone", "minecraft:dirt", "@99/0/0", "minecraft:dirt", "@x/0/0", "minecraft:dirt", "@0/0/0/0", "minecraft:dirt")));
        for (int cell = 0; cell < b.cells().length; cell++) {
            int x = cell % b.w(), z = cell / b.w() % b.l(), y = cell / b.w() / b.l();
            Blueprint more = b.added(Map.of("@" + x + "/" + y + "/" + z, "minecraft:bricks"));
            assertSame(Blocks.BRICKS, more.at(cell).getBlock());
        }
        // What stands there turned comes back the same way, also with everything the player does not decide.
        for (String text : List.of("observer[facing=west]", "oak_stairs[facing=north,half=top]", "chest[facing=east,type=left]", "oak_sign[rotation=5]", "oak_log[axis=x]", "stone")) for (int q = 0; q < 4; q++) for (boolean m : new boolean[] {false, true}) {
            String choice = Blueprint.choice(block(text), q, m);
            assertTrue(("hugoutility.swap:10/20/30/" + choice.substring(10)).matches("[a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,80}"), choice); // Or our server refuses it.
            assertSame(block(text), column(block("dirt")).added(Map.of("@0/0/0", choice)).turned(q, m).at(0));
        }
        // However the build stands, a place in it leads back to the same place in the file.
        for (int q = 0; q < 4; q++) for (boolean m : new boolean[] {false, true}) {
            Blueprint t = b.turned(q, m);
            for (int y = 0; y < t.h(); y++) for (int z = 0; z < t.l(); z++) for (int x = 0; x < t.w(); x++) {
                String[] o = b.origin(x, y, z, q, m).substring(1).split("/");
                assertEquals(t.cells()[t.cell(x, y, z)], b.cells()[b.cell(Integer.parseInt(o[0]), Integer.parseInt(o[1]), Integer.parseInt(o[2]))]);
            }
        }
    }
}
