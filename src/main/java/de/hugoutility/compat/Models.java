package de.hugoutility.compat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
//? if >=26.1 {
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
//?} else {
/*import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
*///?}
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Faces of block models, to draw blocks that are not in the world. */
public final class Models {
    /**
     * @param corners x, y, z, u, v of four corners
     * @param color without alpha, already shaded
     * @param side only seen if nothing covers this side; null = always
     */
    public record Face(float[] corners, int color, Direction side) {}

    private static final Map<BlockState, List<Face>> CACHE = new HashMap<>();
    /** Another object after resource packs were loaded again; then all texture positions are different. */
    private static Object source;
    private static TextureAtlasSprite white;

    private Models() {}

    public static List<Face> of(BlockState s) {
        check();
        return CACHE.computeIfAbsent(s, Models::build);
    }

    private static void check() {
        //? if >=26.1 {
        Object now = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        //?} else
        /*Object now = particle(Blocks.SNOW_BLOCK.defaultBlockState());*/
        if (now == source) return;
        source = now;
        CACHE.clear();
        white = particle(Blocks.SNOW_BLOCK.defaultBlockState());
    }

    /** Middle of a plain white texture, for areas in one color. */
    public static float whiteU() {
        check();
        return white.getU(0.5f);
    }

    public static float whiteV() {
        check();
        return white.getV(0.5f);
    }

    private static TextureAtlasSprite particle(BlockState s) {
        //? if >=26.1 {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(s).sprite();
        //?} else
        /*return Minecraft.getInstance().getBlockRenderer().getBlockModel(s).particleIcon();*/
    }

    private static List<Face> build(BlockState s) {
        List<Face> out = new ArrayList<>();
        //? if >=26.1 {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(s).collectParts(RandomSource.create(42), parts);
        for (BlockStateModelPart p : parts) {
        //?} else {
        /*List<BlockModelPart> parts = Minecraft.getInstance().getBlockRenderer().getBlockModel(s).collectParts(RandomSource.create(42));
        for (BlockModelPart p : parts) {
        *///?}
            for (BakedQuad q : p.getQuads(null)) out.add(face(s, q, null));
            for (Direction d : Direction.values()) for (BakedQuad q : p.getQuads(d)) out.add(face(s, q, d));
        }
        // Chests, beds, signs and fluids have no such model: their outline with the texture of their particles.
        if (out.isEmpty()) {
            List<AABB> boxes = s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            if (boxes.isEmpty()) boxes = List.of(new AABB(0, 0, 0, 1, s.getFluidState().isEmpty() ? 1 : 0.875, 1));
            TextureAtlasSprite sprite = particle(s);
            for (AABB b : boxes) box(out, b, sprite, s.getFluidState().isEmpty() ? 0xFFFFFF : s.getBlock() == Blocks.LAVA ? 0xFF9A40 : 0x3F76E4);
        }
        return List.copyOf(out);
    }

    private static Face face(BlockState s, BakedQuad q, Direction side) {
        float[] c = new float[20];
        for (int i = 0; i < 4; i++) {
            c[i * 5] = q.position(i).x();
            c[i * 5 + 1] = q.position(i).y();
            c[i * 5 + 2] = q.position(i).z();
            c[i * 5 + 3] = UVPair.unpackU(q.packedUV(i));
            c[i * 5 + 4] = UVPair.unpackV(q.packedUV(i));
        }
        return new Face(c, shade(tint(s, q), q.direction()), side);
    }

    /** Grass and leaves are gray without this. */
    private static int tint(BlockState s, BakedQuad q) {
        //? if >=26.1 {
        if (!q.materialInfo().isTinted()) return 0xFFFFFF;
        var source = Minecraft.getInstance().getBlockColors().getTintSource(s, q.materialInfo().tintIndex());
        return source == null ? 0xFFFFFF : source.color(s) & 0xFFFFFF;
        //?} else {
        /*if (!q.isTinted()) return 0xFFFFFF;
        return Minecraft.getInstance().getBlockColors().getColor(s, null, null, q.tintIndex()) & 0xFFFFFF;
        *///?}
    }

    private static int shade(int color, Direction d) {
        double f = d == Direction.UP ? 1 : d == Direction.DOWN ? 0.5 : d.getAxis() == Direction.Axis.Z ? 0.8 : 0.65;
        return (int) ((color >> 16 & 255) * f) << 16 | (int) ((color >> 8 & 255) * f) << 8 | (int) ((color & 255) * f);
    }

    private static void box(List<Face> out, AABB b, TextureAtlasSprite sprite, int color) {
        float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ, x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
        float[][][] sides = {
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}}, {{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}},
                {{x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {x1, y0, z0}}, {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}}, {{x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {x1, y0, z1}}};
        for (Direction d : Direction.values()) {
            float[] c = new float[20];
            for (int i = 0; i < 4; i++) {
                float[] p = sides[d.ordinal()][i];
                System.arraycopy(p, 0, c, i * 5, 3);
                c[i * 5 + 3] = sprite.getU(Math.clamp(d.getAxis() == Direction.Axis.X ? p[2] : p[0], 0, 1));
                c[i * 5 + 4] = sprite.getV(Math.clamp(d.getAxis() == Direction.Axis.Y ? p[2] : 1 - p[1], 0, 1));
            }
            out.add(new Face(c, shade(color, d), null));
        }
    }
}
