package ol1v3.skirmish.client;

import ol1v3.skirmish.config.SkirmishConfig;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.network.Payloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Small scuffs where blades hit blocks: a square of 3 to 5 texels on the block's own 16x16 grid, darker in the middle
 * with a lighter pixel or two at the edge, drawn as translucent entity geometry (black for the dent, white for
 * the scrapes), which shader packs (Iris) draw too: the block-breaking overlay blend reads better but shader packs skip it. A mark lasts a minute, fades out in its last 10 seconds, and goes when
 * the block changes. At most {@link #MAX} at once, the oldest dropped first.
 */
public final class ImpactMarks {
    private static final int MAX = 600;
    static final int LIFE = 1200;
    private static final int FADE = 200;
    private static final int IMPACT = 0, BLOOD = 1, GASH = 2;
    /** A white texture: the vertex colour is the shade (0.5 leaves the block as it is). */
    private static final Identifier WHITE = Skirmish.id("textures/misc/mark.png");
    private static final Deque<Mark> MARKS = new ArrayDeque<>();

    /** {@code argb}: a colour per texel of the size x size square, 0 where nothing is drawn. */
    private static final class Mark {
        final BlockPos pos;
        final BlockState state;
        final Direction face;
        final int u0, v0, size, life, kind;
        final int[] argb;
        final long born;
        /** The light in front of the face, looked up once a tick (not every frame). */
        int light = -1;
        /** The texels merged into rectangles of one colour: u, v, width, height, argb per rectangle. */
        final int[] rects;

        Mark(BlockPos pos, BlockState state, Direction face, int u0, int v0, int size, int[] argb, long born, int life, int kind) {
            this.pos = pos;
            this.state = state;
            this.face = face;
            this.u0 = u0;
            this.v0 = v0;
            this.size = size;
            this.argb = argb;
            this.born = born;
            this.life = life;
            this.kind = kind;
            this.rects = merge(argb, size);
        }

        /** Greedy meshing: each run of one colour grows right, then down while the whole row below matches. */
        private static int[] merge(int[] argb, int size) {
            boolean[] done = new boolean[argb.length];
            int[] out = new int[argb.length * 5];
            int n = 0;
            for (int v = 0; v < size; v++) {
                for (int u = 0; u < size; u++) {
                    int c = argb[v * size + u];
                    if (c == 0 || done[v * size + u]) continue;
                    int w = 1;
                    while (u + w < size && argb[v * size + u + w] == c && !done[v * size + u + w]) w++;
                    int h = 1;
                    rows:
                    while (v + h < size) {
                        for (int i = 0; i < w; i++) {
                            int k = (v + h) * size + u + i;
                            if (argb[k] != c || done[k]) break rows;
                        }
                        h++;
                    }
                    for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) done[(v + j) * size + u + i] = true;
                    out[n++] = u;
                    out[n++] = v;
                    out[n++] = w;
                    out[n++] = h;
                    out[n++] = c;
                }
            }
            return java.util.Arrays.copyOf(out, n);
        }
    }

    private ImpactMarks() {
    }

    public static void add(Payloads.Mark m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Direction face = Direction.from3DDataValue(m.face());
        int size = Math.clamp(m.size(), 2, 8);
        // the contact point on the face's texel grid, the square centred on it and kept on the face
        double[] uv = faceUv(m.pos(), face, new Vec3(m.x(), m.y(), m.z()));
        int u0 = Math.clamp((int) Math.floor(uv[0] * 16) - size / 2, 0, 16 - size);
        int v0 = Math.clamp((int) Math.floor(uv[1] * 16) - size / 2, 0, 16 - size);
        RandomSource random = RandomSource.create(m.pos().asLong() * 31 + u0 * 17L + v0);
        int[] argb = new int[size * size];
        double c = (size - 1) / 2.0;
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double d = Math.max(Math.abs(i - c), Math.abs(j - c)) / Math.max(1.0, c);
                boolean corner = (i == 0 || i == size - 1) && (j == 0 || j == size - 1);
                float v;
                if (m.round()) {
                    // a stab's mark: round, a dark pit with a dim ring and no scrapes
                    double r = Math.hypot(i - c, j - c) / Math.max(1.0, c + 0.35);
                    if (r > 1.0) continue;
                    v = r < 0.55 ? 0.16f + random.nextFloat() * 0.04f : 0.33f + random.nextFloat() * 0.05f;
                } else if (corner) v = random.nextFloat() < 0.6f ? -1f : 0.44f;           // mostly left out: a rounder mark
                else if (d < 0.5) v = 0.2f + random.nextFloat() * 0.05f;           // the dent
                else if (random.nextFloat() < 0.3f) v = 0.78f;                     // a bright scrape at the rim
                else v = 0.32f + random.nextFloat() * 0.06f;
                if (v < 0) continue;
                // darker than half: black, lighter: white, the further from half the more opaque
                int g = v < 0.5f ? 0 : 255;
                int alpha = Math.round(Math.min(1f, Math.abs(v - 0.5f) * 2.2f) * 255);
                argb[j * size + i] = alpha << 24 | g << 16 | g << 8 | g;
            }
        }
        add(new Mark(m.pos(), mc.level.getBlockState(m.pos()), face, u0, v0, size, argb, mc.level.getGameTime(), LIFE, IMPACT));
    }

    /** A face's gashes (16x16), in place of what it showed before. */
    static void putGash(BlockPos pos, BlockState state, Direction face, int[] argb, long now) {
        MARKS.removeIf(m -> m.kind == GASH && m.face == face && m.pos.equals(pos));
        add(new Mark(pos.immutable(), state, face, 0, 0, 16, argb, now, LIFE, GASH));
    }

    private static void add(Mark mark) {
        MARKS.addLast(mark);
        while (MARKS.size() > MAX) MARKS.removeFirst();
    }

    /**
     * A splash of blood on a block face: a ragged blot of about {@code size} texels across around the point, darker
     * in the middle, with a drop or two beside it. Stays for the client's "Blood Stays" seconds.
     */
    public static void splat(BlockPos pos, Direction face, Vec3 point, int color, int size) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || size <= 0) return;
        size = Math.clamp(size, 1, 7);
        int box = size + 2;
        double[] uv = faceUv(pos, face, point);
        int cu = (int) Math.floor(uv[0] * 16), cv = (int) Math.floor(uv[1] * 16);
        int u0 = Math.clamp(cu - box / 2, 0, 16 - box), v0 = Math.clamp(cv - box / 2, 0, 16 - box);
        RandomSource random = RandomSource.create();
        int[] argb = new int[box * box];
        double c = (box - 1) / 2.0, r = size / 2.0 + 0.3;
        int rgb = color & 0xFFFFFF;
        int dark = darker(rgb, 0.7f);
        for (int j = 0; j < box; j++) {
            for (int i = 0; i < box; i++) {
                double d = Math.hypot(i - c, j - c);
                if (d > r * (0.7 + random.nextFloat() * 0.5)) continue;
                boolean core = d < r * 0.5;
                int alpha = core ? 225 : random.nextBoolean() ? 175 : 200;
                argb[j * box + i] = alpha << 24 | (core ? dark : rgb);
            }
        }
        // a stray drop beside the blot
        if (size >= 2 && random.nextFloat() < 0.7f) {
            int i = random.nextBoolean() ? 0 : box - 1, j = random.nextInt(box);
            if (random.nextBoolean()) {
                int t = i;
                i = j;
                j = t;
            }
            argb[j * box + i] = 190 << 24 | rgb;
        }
        int life = SkirmishConfig.client().bloodSeconds.get() * 20;
        add(new Mark(pos, mc.level.getBlockState(pos), face, u0, v0, box, argb, mc.level.getGameTime(), life, BLOOD));
    }

    private static int darker(int rgb, float f) {
        int r = Math.round((rgb >> 16 & 0xFF) * f), g = Math.round((rgb >> 8 & 0xFF) * f), b = Math.round((rgb & 0xFF) * f);
        return r << 16 | g << 8 | b;
    }

    /** For playtests: the marks shown now, as "x y z face size" lines. */
    public static int splats() {
        return (int) MARKS.stream().filter(m -> m.kind == BLOOD).count();
    }

    public static java.util.List<String> describe() {
        return MARKS.stream().filter(m -> m.kind == IMPACT).map(m -> m.pos.toShortString() + " " + m.face + " " + m.size).toList();
    }

    /** Once a tick: old marks and marks on changed blocks go. */
    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            MARKS.clear();
            return;
        }
        long now = mc.level.getGameTime();
        for (Iterator<Mark> it = MARKS.iterator(); it.hasNext(); ) {
            Mark m = it.next();
            if (now - m.born >= m.life || now < m.born || mc.level.getBlockState(m.pos) != m.state) it.remove();
            else m.light = net.minecraft.util.LightCoordsUtil.getLightCoords(mc.level, m.pos.relative(m.face));
        }
    }

    public static void submit(LevelSubmitContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (MARKS.isEmpty() || mc.level == null) return;
        Vec3 cam = context.levelState().cameraRenderState.pos;
        var camState = context.levelState().cameraRenderState;
        Vec3 look = Vec3.directionFromRotation(camState.xRot, camState.yRot);
        long now = mc.level.getGameTime();
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(WHITE), (pose, buffer) -> {
            for (Mark m : MARKS) {
                if (m.pos.distToCenterSqr(cam) > 64 * 64) continue;
                // behind the camera: nothing to draw (a block's half diagonal of slack, so nothing at the edge is lost)
                double dx = m.pos.getX() + 0.5 - cam.x, dy = m.pos.getY() + 0.5 - cam.y, dz = m.pos.getZ() + 0.5 - cam.z;
                if (dx * look.x + dy * look.y + dz * look.z < -0.9) continue;
                float fade = Math.clamp((m.life - (now - m.born)) / (float) Math.min(FADE, m.life / 4), 0f, 1f);
                if (m.light < 0) m.light = net.minecraft.util.LightCoordsUtil.getLightCoords(mc.level, m.pos.relative(m.face));
                Direction f = m.face;
                // the face's plane, a hair outside the block
                int nx = f.getStepX(), ny = f.getStepY(), nz = f.getStepZ();
                Vec3[] axes = axes(f);
                double ux = axes[0].x, uy = axes[0].y, uz = axes[0].z, vx = axes[1].x, vy = axes[1].y, vz = axes[1].z;
                double ox = m.pos.getX() + 0.5 + nx * 0.502 - cam.x, oy = m.pos.getY() + 0.5 + ny * 0.502 - cam.y, oz = m.pos.getZ() + 0.5 + nz * 0.502 - cam.z;
                int[] r = m.rects;
                for (int k = 0; k < r.length; k += 5) {
                    int c = r[k + 4];
                    int alpha = Math.round((c >>> 24) * fade);
                    if (alpha <= 0) continue;
                    int rgb = c & 0xFFFFFF;
                    double a0 = (m.u0 + r[k]) / 16.0 - 0.5, a1 = (m.u0 + r[k] + r[k + 2]) / 16.0 - 0.5;
                    double b0 = (m.v0 + r[k + 1]) / 16.0 - 0.5, b1 = (m.v0 + r[k + 1] + r[k + 3]) / 16.0 - 0.5;
                    vertex(buffer, pose, ox + ux * a0 + vx * b0, oy + uy * a0 + vy * b0, oz + uz * a0 + vz * b0, nx, ny, nz, rgb, alpha, m.light);
                    vertex(buffer, pose, ox + ux * a1 + vx * b0, oy + uy * a1 + vy * b0, oz + uz * a1 + vz * b0, nx, ny, nz, rgb, alpha, m.light);
                    vertex(buffer, pose, ox + ux * a1 + vx * b1, oy + uy * a1 + vy * b1, oz + uz * a1 + vz * b1, nx, ny, nz, rgb, alpha, m.light);
                    vertex(buffer, pose, ox + ux * a0 + vx * b1, oy + uy * a0 + vy * b1, oz + uz * a0 + vz * b1, nx, ny, nz, rgb, alpha, m.light);
                }
            }
        });
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buffer, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                               double x, double y, double z, int nx, int ny, int nz, int rgb, int alpha, int light) {
        // every element a block-like format can have: shader mods (Iris) swap in formats with overlay and normal, and a
        // vertex missing one of them is a crash. Elements the format hasn't got are skipped by the buffer.
        buffer.addVertex(pose, (float) x, (float) y, (float) z).setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, alpha).setUv(0.5f, 0.5f)
            .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose, nx, ny, nz);
    }

    /** The face's in-plane axes (u, v), with u x v pointing out of the face, so the quads face outwards. */
    static Vec3[] axes(Direction face) {
        Vec3 n = Vec3.atLowerCornerOf(face.getUnitVec3i());
        Vec3 u = face.getAxis() == Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0).cross(n);
        Vec3 v = n.cross(u);
        return new Vec3[] {u, v};
    }

    /** Where a point on a block face is in the face's (u, v), each 0 to 1 (the same axes as {@link #axes}). */
    static double[] faceUv(BlockPos pos, Direction face, Vec3 point) {
        Vec3[] axes = axes(face);
        Vec3 local = point.subtract(Vec3.atLowerCornerOf(pos).add(0.5, 0.5, 0.5));
        return new double[] {Math.clamp(local.dot(axes[0]) + 0.5, 0.0, 0.999), Math.clamp(local.dot(axes[1]) + 0.5, 0.0, 0.999)};
    }
}
