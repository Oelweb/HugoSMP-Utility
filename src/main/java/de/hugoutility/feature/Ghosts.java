package de.hugoutility.feature;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.hugoutility.compat.Models;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Materials.Check;
import de.hugoutility.gui.Theme;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Draws the missing blocks of a build see-through and marks the wrong ones. */
final class Ghosts {
    /** More would cost too many frames; the nearest ones stay. */
    private static final int MAX = 5000, MAX_WHOLE = 8_000;
    private static final int LIGHT = 0xF000F0, NO_OVERLAY = 10 << 16;
    private static final int WRONG = 0xFFFF3B30, TURN = 0xFFFFA726, EXTRA = 0xFFC45CFF;
    private static final Direction[] SIDES = Direction.values();

    /** Corners of all faces: x, y, z, u, v each; and one color per face. */
    private static float[] corners = new float[0];
    private static int[] colors = new int[0];
    private static int faces;
    private static Vec3 builtAt;
    private static long builtTime;
    private static double alpha;
    private static boolean extra, whole, empty = true;

    private Ghosts() {}

    static void clear() {
        empty = true;
        faces = 0;
        Builds.dirty = true;
    }

    static void draw(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        Config.Build b = Builds.active();
        Blueprint print = Builds.print();
        if (b == null || print == null || !Modules.BLUEPRINT.on || Minecraft.getInstance().level == null || !Builds.placing() && !Builds.here(b)) return;
        update(b, print, camera);
        pose.pushPose();
        pose.translate(b.x - camera.x, b.y - camera.y, b.z - camera.z);
        if (faces > 0) out.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS), Ghosts::faces);
        BlockPos looked = Builds.placing() ? null : Builds.looked();
        int layer = b.layer;
        boolean single = !b.all && !Builds.placing();
        out.submitCustomGeometry(pose, RenderTypes.lines(), (p, v) -> {
            box(p, v, 0, 0, 0, print.w(), print.h(), print.l(), Theme.accent, 2.5f);
            if (single) box(p, v, 0, layer, 0, print.w(), layer + 1, print.l(), Theme.PURPLE, 2);
            if (looked != null) {
                int x = looked.getX() - b.x, y = looked.getY() - b.y, z = looked.getZ() - b.z;
                box(p, v, x, y, z, x + 1, y + 1, z + 1, 0xFFFFFFFF, 3);
            }
        });
        pose.popPose();
    }

    /** Only builds the faces again when something has changed, at most a few times per second. */
    private static void update(Config.Build b, Blueprint print, Vec3 camera) {
        long now = System.currentTimeMillis();
        boolean settings = alpha != Modules.BLUEPRINT_ALPHA.value || extra != Modules.BLUEPRINT_EXTRA.value || whole != Builds.placing();
        // A build that is being placed moves along as it is.
        boolean moved = !Builds.placing() && (builtAt == null || builtAt.distanceToSqr(camera) > 9);
        if (!empty && !settings && !(Builds.dirty || moved) || !empty && now - builtTime < 150) return;
        builtAt = camera;
        builtTime = now;
        alpha = Modules.BLUEPRINT_ALPHA.value;
        extra = Modules.BLUEPRINT_EXTRA.value;
        whole = Builds.placing();
        empty = false;
        Builds.dirty = false;
        faces = 0;
        int[] cells = whole ? all(print) : near(b, print, camera);
        for (int cell : cells) block(print, cell);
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
            mark(x, y, z, c == Check.WRONG ? WRONG : c == Check.TURN ? TURN : EXTRA);
            return;
        }
        BlockState s = print.at(cell);
        int a = (int) Math.round(alpha * 2.55);
        for (Models.Face f : Models.of(s)) {
            if (f.side() != null) {
                // Between two ghosts nothing is seen.
                int n = neighbor(print, cell, f.side());
                if (n >= 0 && (whole || Builds.check(n) == Check.MISSING && Builds.shown(n / size)) && (print.at(n).isSolidRender() || print.at(n) == s && s.canOcclude())) continue;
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

    private static void faces(PoseStack.Pose pose, VertexConsumer out) {
        for (int f = 0; f < faces; f++) {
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
