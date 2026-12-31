package de.hugoutility.feature;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.hugoutility.compat.Models;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Materials.Check;
import de.hugoutility.gui.Theme;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Draws the missing blocks of a build see-through and marks the wrong ones. */
final class Ghosts {
    /** More would cost too many frames; the nearest ones stay. */
    private static final int MAX = 5000, MAX_WHOLE = 8_000, MAX_EDGES = 12_000;
    private static final int LIGHT = 0xF000F0, NO_OVERLAY = 10 << 16;
    private static final int WRONG = 0xFFFF3B30, TURN = 0xFFFFA726, EXTRA = 0xFFC45CFF, READY = 0xFF63F58A, LATER = 0xFF4F8B99, ARROW = 0xFFFFFFFF, THING = 0xFFFFD83D;
    private static final double ARROWS = 6;
    private static final Direction[] SIDES = Direction.values();

    /** Corners of all faces: x, y, z, u, v each; and one color per face. */
    private static float[] corners = new float[0];
    private static int[] colors = new int[0];
    private static int faces;
    /** Both ends of all edges, x, y, z each; and one color per edge. */
    private static float[] edges = new float[0];
    private static int[] edgeColors = new int[0];
    private static int edgeCount;
    /** Neighbors share their edges; each one is drawn once. */
    private static final IntOpenHashSet drawn = new IntOpenHashSet();
    private static Vec3 builtAt;
    private static long builtTime;
    private static double alpha;
    private static boolean extra, lines, whole, empty = true;

    private Ghosts() {}

    static void clear() {
        empty = true;
        faces = edgeCount = 0;
        Builds.dirty = true;
    }

    static void draw(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        AABB marked = Modules.BLUEPRINT.on && Minecraft.getInstance().level != null ? Capture.box() : null;
        if (marked != null) {
            pose.pushPose();
            pose.translate(marked.minX - camera.x, marked.minY - camera.y, marked.minZ - camera.z);
            out.submitCustomGeometry(pose, RenderTypes.lines(), (p, v) -> box(p, v, 0, 0, 0, (float) (marked.maxX - marked.minX), (float) (marked.maxY - marked.minY), (float) (marked.maxZ - marked.minZ), THING, 3));
            pose.popPose();
        }
        Config.Build b = Builds.active();
        Blueprint print = Builds.print();
        if (b == null || print == null || !Modules.BLUEPRINT.on || Minecraft.getInstance().level == null || !Builds.placing() && !Builds.here(b)) return;
        update(b, print, camera);
        pose.pushPose();
        pose.translate(b.x - camera.x, b.y - camera.y, b.z - camera.z);
        float cx = (float) (camera.x - b.x), cy = (float) (camera.y - b.y), cz = (float) (camera.z - b.z);
        if (faces > 0) out.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS), (p, v) -> faces(p, v, cx, cy, cz));
        BlockPos looked = Builds.placing() ? null : Builds.looked();
        int layer = b.layer;
        boolean single = !b.all && !Builds.placing();
        out.submitCustomGeometry(pose, RenderTypes.lines(), (p, v) -> {
            box(p, v, 0, 0, 0, print.w(), print.h(), print.l(), Theme.accent, 2.5f);
            for (int i = 0; i < edgeCount; i++) {
                int e = i * 6;
                float x = edges[e], y = edges[e + 1], z = edges[e + 2], nx = edges[e + 3] - x, ny = edges[e + 4] - y, nz = edges[e + 5] - z, length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                line(p, v, x, y, z, edges[e + 3], edges[e + 4], edges[e + 5], nx / length, ny / length, nz / length, edgeColors[i], edgeColors[i] == LATER ? 1.5f : 3);
            }
            for (Extras.Thing t : Builds.waiting()) {
                if (new Vec3(b.x + t.x(), b.y + t.y(), b.z + t.z()).distanceToSqr(camera) > 64 * 64) continue;
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(t.id())).orElse(null);
                if (type == null) continue;
                float x = (float) t.x(), y = (float) t.y(), z = (float) t.z(), r = type.getWidth() / 2;
                box(p, v, x - r, y, z - r, x + r, y + type.getHeight(), z + r, THING, 3);
            }
            if (single) for (int l : Together.layers()) if (l != layer && l < print.h()) box(p, v, 0, l, 0, print.w(), l + 1, print.l(), Theme.MUTED, 2);
            if (single) box(p, v, 0, layer, 0, print.w(), layer + 1, print.l(), Theme.PURPLE, 2);
            if (looked != null) {
                int x = looked.getX() - b.x, y = looked.getY() - b.y, z = looked.getZ() - b.z;
                AABB s = shape(print, print.cell(x, y, z));
                box(p, v, (float) (x + s.minX), (float) (y + s.minY), (float) (z + s.minZ), (float) (x + s.maxX), (float) (y + s.maxY), (float) (z + s.maxZ), 0xFFFFFFFF, 3);
            }
        });
        pose.popPose();
    }

    /** Only builds the faces again when something has changed, at most a few times per second. */
    private static void update(Config.Build b, Blueprint print, Vec3 camera) {
        long now = System.currentTimeMillis();
        boolean settings = alpha != Modules.BLUEPRINT_ALPHA.value || extra != Modules.BLUEPRINT_EXTRA.value || lines != Modules.BLUEPRINT_LINES.value || whole != Builds.placing();
        // A build that is being placed moves along as it is.
        boolean moved = !Builds.placing() && (builtAt == null || builtAt.distanceToSqr(camera) > 9);
        // Blocks next to the build decide as well what can be placed, and nobody tells us about those.
        boolean old = !Builds.placing() && now - builtTime > 1000;
        if (!empty && !settings && !(Builds.dirty || moved || old) || !empty && now - builtTime < 150) return;
        builtAt = camera;
        builtTime = now;
        alpha = Modules.BLUEPRINT_ALPHA.value;
        extra = Modules.BLUEPRINT_EXTRA.value;
        lines = Modules.BLUEPRINT_LINES.value;
        whole = Builds.placing();
        empty = false;
        Builds.dirty = false;
        faces = edgeCount = 0;
        drawn.clear();
        int[] cells = whole ? all(print) : near(b, print, camera);
        // From far to near, otherwise a ghost in front hides the ones behind it.
        for (int i = cells.length - 1; i >= 0; i--) block(print, cells[i]);
        if (whole) return;
        // The color of a mistake wins where two blocks share an edge.
        for (int cell : cells) if (Builds.check(cell) != Check.MISSING) outline(print, cell, color(Builds.check(cell)));
        if (Modules.BLUEPRINT_ARROWS.value) for (int cell : cells) arrow(b, print, cell, camera);
        if (!lines) return;
        boolean[] ready = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) {
            if (Builds.check(cells[i]) != Check.MISSING || !Builds.highlighted(cells[i])) continue;
            ready[i] = Builds.ready(cells[i]);
            if (ready[i]) outline(print, cells[i], READY);
        }
        for (int i = 0; i < cells.length; i++) if (!ready[i] && Builds.check(cells[i]) == Check.MISSING && !Builds.flows(cells[i])) outline(print, cells[i], LATER);
    }

    /** Surface of the whole thing; of very big ones only every so many blocks. */
    private static int[] all(Blueprint print) {
        int[] out = new int[print.cells().length];
        int n = 0;
        for (int i = 0; i < out.length; i++) if (print.cells()[i] > 1 && !hidden(print, i)) out[n++] = i;
        if (n <= MAX_WHOLE) return Arrays.copyOf(out, n);
        int[] some = new int[MAX_WHOLE];
        for (int i = 0; i < MAX_WHOLE; i++) some[i] = out[(int) ((long) i * n / MAX_WHOLE)];
        return some;
    }

    private static boolean hidden(Blueprint print, int cell) {
        for (Direction d : SIDES) {
            int n = neighbor(print, cell, d);
            if (n < 0 || !print.at(n).isSolidRender()) return false;
        }
        return true;
    }

    private static int neighbor(Blueprint print, int cell, Direction d) {
        int size = print.w() * print.l(), row = cell % size;
        return print.cell(row % print.w() + d.getStepX(), cell / size + d.getStepY(), row / print.w() + d.getStepZ());
    }

    private static AABB shape(Blueprint print, int cell) {
        VoxelShape shape = Builds.check(cell) == Check.MISSING ? print.at(cell).getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) : Shapes.block();
        return shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
    }

    /** Edges of a block that has to be placed or changed, in the shape it will have. */
    private static void outline(Blueprint print, int cell, int color) {
        int size = print.w() * print.l(), row = cell % size, x = row % print.w(), y = cell / size, z = row / print.w();
        AABB b = shape(print, cell);
        boolean full = b.minX == 0 && b.minY == 0 && b.minZ == 0 && b.maxX == 1 && b.maxY == 1 && b.maxZ == 1;
        for (int axis = 0; axis < 3; axis++) for (int i = 0; i < 4; i++) {
            if (edgeCount == MAX_EDGES) return;
            boolean first = i % 2 == 1, second = i > 1, bx = axis != 0 && first, by = axis == 0 ? first : axis == 2 && second, bz = axis != 2 && second;
            if (full && !drawn.add((((y + (by ? 1 : 0)) * (print.l() + 1) + z + (bz ? 1 : 0)) * (print.w() + 1) + x + (bx ? 1 : 0)) * 3 + axis)) continue;
            double x0 = x + (bx ? b.maxX : b.minX), y0 = y + (by ? b.maxY : b.minY), z0 = z + (bz ? b.maxZ : b.minZ);
            edge(x0, y0, z0, axis == 0 ? x + b.maxX : x0, axis == 1 ? y + b.maxY : y0, axis == 2 ? z + b.maxZ : z0, color);
        }
    }

    private static int color(Check c) {
        return c == Check.WRONG ? WRONG : c == Check.TURN ? TURN : EXTRA;
    }

    private static void edge(double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        if (edgeCount == edgeColors.length) {
            edgeColors = Arrays.copyOf(edgeColors, Math.max(1000, edgeCount * 2));
            edges = Arrays.copyOf(edges, edgeColors.length * 6);
        }
        int e = edgeCount * 6;
        edges[e] = (float) x0;
        edges[e + 1] = (float) y0;
        edges[e + 2] = (float) z0;
        edges[e + 3] = (float) x1;
        edges[e + 4] = (float) y1;
        edges[e + 5] = (float) z1;
        edgeColors[edgeCount++] = color;
    }

    /** Arrows on the sides of a close block that show where its front has to be. */
    private static void arrow(Config.Build b, Blueprint print, int cell, Vec3 camera) {
        Check c = Builds.check(cell);
        if (c != Check.MISSING && c != Check.TURN || !Builds.highlighted(cell)) return;
        if (c == Check.TURN && Materials.right(print.at(cell), Minecraft.getInstance().level.getBlockState(Builds.position(cell)))) return;
        int size = print.w() * print.l(), row = cell % size;
        Vec3 middle = new Vec3(row % print.w() + 0.5, cell / size + 0.5, row / print.w() + 0.5);
        if (middle.add(b.x, b.y, b.z).distanceToSqr(camera) > ARROWS * ARROWS) return;
        Direction to = Materials.direction(print.at(cell));
        if (to == null) return;
        boolean both = Materials.value(print.at(cell), "facing") == null && Materials.value(print.at(cell), "axis") != null;
        Vec3 way = step(to);
        for (Direction side : SIDES) {
            if (side.getAxis() == to.getAxis()) continue;
            Vec3 on = middle.add(step(side).scale(0.515)), tip = on.add(way.scale(0.32)), end = on.subtract(way.scale(0.32)), across = way.cross(step(side)).scale(0.15);
            arrowLine(end, tip);
            head(tip, way, across);
            if (both) head(end, way.scale(-1), across);
        }
    }

    private static void head(Vec3 tip, Vec3 way, Vec3 across) {
        Vec3 back = tip.subtract(way.scale(0.2));
        arrowLine(back.add(across), tip);
        arrowLine(back.subtract(across), tip);
    }

    private static void arrowLine(Vec3 from, Vec3 to) {
        edge(from.x, from.y, from.z, to.x, to.y, to.z, ARROW);
    }

    private static Vec3 step(Direction d) {
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    private static int[] near(Config.Build b, Blueprint print, Vec3 camera) {
        double range = Modules.BLUEPRINT_RANGE.value;
        double cx = camera.x - b.x, cy = camera.y - b.y, cz = camera.z - b.z;
        int x0 = (int) Math.max(0, cx - range), x1 = (int) Math.min(print.w() - 1, cx + range), z0 = (int) Math.max(0, cz - range), z1 = (int) Math.min(print.l() - 1, cz + range);
        int y0 = (int) Math.max(0, cy - range), y1 = (int) Math.min(print.h() - 1, cy + range);
        long[] found = new long[1024];
        int n = 0;
        for (int y = y0; y <= y1; y++) {
            if (!Builds.shown(y)) continue;
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                int cell = print.cell(x, y, z);
                Check c = Builds.check(cell);
                if (c != Check.MISSING && c != Check.WRONG && c != Check.TURN && !(extra && c == Check.EXTRA)) continue;
                double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz, away = dx * dx + dy * dy + dz * dz;
                if (away > range * range) continue;
                if (n == found.length) found = Arrays.copyOf(found, n * 2);
                found[n++] = (long) (away * 16) << 32 | cell; // Sorts by distance.
            }
        }
        Arrays.sort(found, 0, n);
        int[] out = new int[Math.min(n, MAX)];
        for (int i = 0; i < out.length; i++) out[i] = (int) found[i];
        return out;
    }

    private static void block(Blueprint print, int cell) {
        int size = print.w() * print.l(), row = cell % size, x = row % print.w(), y = cell / size, z = row / print.w();
        Check c = whole ? Check.MISSING : Builds.check(cell);
        if (c != Check.MISSING) {
            mark(x, y, z, color(c));
            return;
        }
        BlockState s = print.at(cell);
        boolean bright = whole || Builds.highlighted(cell);
        int a = (int) Math.round(alpha * (bright ? 2.55 : 1.5));
        // Textures like glass are see-through themselves; the game leaves out what is nearly invisible.
        if (!s.canOcclude()) a = Math.max(a, 115);
        for (Models.Face f : Models.of(s)) {
            if (f.side() != null) {
                // Between two ghosts nothing is seen.
                int n = neighbor(print, cell, f.side());
                if (n >= 0 && (whole || Builds.check(n) == Check.MISSING && Builds.shown(n / size) && Builds.highlighted(n) == bright) && (print.at(n).isSolidRender() || print.at(n) == s && s.canOcclude())) continue;
            }
            float[] p = f.corners();
            // A little smaller, otherwise it flickers where it touches real blocks.
            for (int i = 0; i < 20; i += 5) corner(i, x + small(p[i]), y + small(p[i + 1]), z + small(p[i + 2]), p[i + 3], p[i + 4]);
            face(a << 24 | f.color());
        }
    }

    private static float small(float v) {
        return 0.5f + (v - 0.5f) * 0.996f;
    }

    /** Colored shell a little bigger than the block that is there. */
    private static void mark(int x, int y, int z, int color) {
        float u = Models.whiteU(), v = Models.whiteV(), lo = -0.004f, hi = 1.004f;
        for (Direction d : SIDES) {
            float[][] c = switch (d) {
                case DOWN -> new float[][] {{lo, lo, lo}, {hi, lo, lo}, {hi, lo, hi}, {lo, lo, hi}};
                case UP -> new float[][] {{lo, hi, lo}, {lo, hi, hi}, {hi, hi, hi}, {hi, hi, lo}};
                case NORTH -> new float[][] {{lo, lo, lo}, {lo, hi, lo}, {hi, hi, lo}, {hi, lo, lo}};
                case SOUTH -> new float[][] {{lo, lo, hi}, {hi, lo, hi}, {hi, hi, hi}, {lo, hi, hi}};
                case WEST -> new float[][] {{lo, lo, lo}, {lo, lo, hi}, {lo, hi, hi}, {lo, hi, lo}};
                case EAST -> new float[][] {{hi, lo, lo}, {hi, hi, lo}, {hi, hi, hi}, {hi, lo, hi}};
            };
            for (int i = 0; i < 4; i++) corner(i * 5, x + c[i][0], y + c[i][1], z + c[i][2], u, v);
            face(color & 0xFFFFFF | 0x70000000);
        }
    }

    private static void corner(int offset, float x, float y, float z, float u, float v) {
        int i = faces * 20 + offset;
        if (i + 20 > corners.length) corners = Arrays.copyOf(corners, Math.max(20_000, corners.length * 2));
        corners[i] = x;
        corners[i + 1] = y;
        corners[i + 2] = z;
        corners[i + 3] = u;
        corners[i + 4] = v;
    }

    private static void face(int color) {
        if (faces == colors.length) colors = Arrays.copyOf(colors, Math.max(1000, faces * 2));
        colors[faces++] = color;
    }

    /** Is the front of a face turned to the camera? Rails, ladders and plants have two faces in the very same place, which flicker if both are drawn. */
    static boolean front(float[] c, int i, float cx, float cy, float cz) {
        float ax = c[i + 5] - c[i], ay = c[i + 6] - c[i + 1], az = c[i + 7] - c[i + 2], bx = c[i + 10] - c[i + 5], by = c[i + 11] - c[i + 6], bz = c[i + 12] - c[i + 7];
        return (ay * bz - az * by) * (cx - c[i]) + (az * bx - ax * bz) * (cy - c[i + 1]) + (ax * by - ay * bx) * (cz - c[i + 2]) > 0;
    }

    private static void faces(PoseStack.Pose pose, VertexConsumer out, float cx, float cy, float cz) {
        for (int f = 0; f < faces; f++) {
            if (!front(corners, f * 20, cx, cy, cz)) continue;
            for (int i = f * 20, end = i + 20; i < end; i += 5) {
                out.addVertex(pose, corners[i], corners[i + 1], corners[i + 2]).setColor(colors[f]).setUv(corners[i + 3], corners[i + 4])
                        .setOverlay(NO_OVERLAY).setLight(LIGHT).setNormal(pose, 0, 1, 0); // Always up: the colors are shaded already.
            }
        }
    }

    private static void box(PoseStack.Pose pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1, int color, float width) {
        for (int i = 0; i < 4; i++) {
            float x = i % 2 == 0 ? x0 : x1, y = i < 2 ? y0 : y1, z = i % 2 == 0 ? z0 : z1, z2 = i < 2 ? z0 : z1;
            line(pose, out, x0, y, z, x1, y, z, 1, 0, 0, color, width);
            line(pose, out, x, y, z0, x, y, z1, 0, 0, 1, color, width);
            line(pose, out, x, y0, z2, x, y1, z2, 0, 1, 0, color, width);
        }
    }

    private static void line(PoseStack.Pose pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1, float nx, float ny, float nz, int color, float width) {
        out.addVertex(pose, x0, y0, z0).setColor(color).setNormal(pose, nx, ny, nz).setLineWidth(width);
        out.addVertex(pose, x1, y1, z1).setColor(color).setNormal(pose, nx, ny, nz).setLineWidth(width);
    }
}
