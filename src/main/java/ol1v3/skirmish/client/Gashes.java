package ol1v3.skirmish.client;

import java.util.HashMap;
import java.util.Map;
import ol1v3.skirmish.mixin.client.SpriteContentsAccessor;
import ol1v3.skirmish.network.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Gashes cut into wood: an axe's chop opens the bark along the line of the cut, showing the wood underneath (the
 * colours of the matching stripped log, texel for texel) with a dark torn edge; every chop on the same face cuts deeper
 * and darker where it lands again, or opens another gash, so you can read how far a log is chopped. A sword sinking in
 * leaves a thin slash. The shapes are drawn by hand on the block's own 16x16 grid at 0, 22.5, 45, 67.5 and 90 degrees
 * (and their mirror images): the nearest one to the cut is used, never a rotated texture.
 */
public final class Gashes {
    /** Rows from the top (+v) down; columns left to right (+u). '#': the cut itself, '+': its opened lips. */
    private static final String[][] SHAPES = {
        { // 0
            "..+++++++..",
            "###########",
            "..+++++++..",
        },
        { // 22.5
            ".......+++#",
            ".....++###.",
            "..+++##+++.",
            ".+###++....",
            "##+++......",
        },
        { // 45
            "........#",
            "......+#.",
            ".....+#+.",
            "....+#+..",
            "...+#+...",
            "..+#+....",
            ".+#+.....",
            ".#+......",
            "#........",
        },
        { // 67.5
            "....#",
            "..+#+",
            "..+#+",
            "..+#+",
            ".+#+.",
            ".+#+.",
            "+#+..",
            "+#+..",
            "+#+..",
            "#+...",
            "#....",
        },
        { // 90
            ".#.",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            "+#+",
            ".#.",
        },
    };
    /**
     * Stab holes, drawn by hand on the texel grid: small, large, and a blunt head's dent. '@': the hole (dark, deep),
     * '#': its sides, '+': the opened wood around it (the dark torn edge is added around everything).
     */
    private static final String[][] PUNCTURES = {
        { // small
            ".+.",
            "+@+",
            ".+.",
        },
        { // large
            ".+++.",
            "+###+",
            "+#@#+",
            "+###+",
            ".+++.",
        },
        { // blunt dent
            ".+++.",
            "+++++",
            "+++++",
            "+++++",
            ".+++.",
        },
    };
    private static final int MAX_DEPTH = 5;
    private static final Map<Long, Canvas> CANVASES = new HashMap<>();
    private static final Map<Block, int[]> WOOD = new HashMap<>();

    /** The cuts on one face of one block: how deep each texel is cut. */
    private static final class Canvas {
        final BlockState state;
        final int[] depth = new int[256];
        long last;
        boolean punctured, slashed;

        Canvas(BlockState state) {
            this.state = state;
        }
    }

    private Gashes() {
    }

    public static void add(Payloads.Gash g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockPos pos = g.pos();
        Direction face = Direction.from3DDataValue(g.face());
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) return;
        long now = mc.level.getGameTime();
        long key = pos.asLong() * 7 + face.ordinal();
        Canvas canvas = CANVASES.get(key);
        if (canvas == null || canvas.state != state || now - canvas.last > ImpactMarks.LIFE) {
            canvas = new Canvas(state);
            CANVASES.put(key, canvas);
        }
        canvas.last = now;
        if (g.puncture() > 0) {
            puncture(canvas, PUNCTURES[Math.clamp(g.puncture(), 1, 3) - 1], ImpactMarks.faceUv(pos, face, new Vec3(g.x(), g.y(), g.z())));
            ImpactMarks.putGash(pos, state, face, paint(canvas, state, face), now);
            return;
        }
        Vec3[] axes = ImpactMarks.axes(face);
        Vec3 cut = new Vec3(g.cx(), g.cy(), g.cz());
        double cu = cut.dot(axes[0]), cv = cut.dot(axes[1]);
        // the line of the cut on the face (a gash has no direction: 0 to 180 degrees)
        double deg = cu * cu + cv * cv < 1.0E-4 ? 90 : Math.toDegrees(Math.atan2(cv, cu));
        deg = ((deg % 180) + 180) % 180;
        int step = (int) Math.round(deg / 22.5) % 8;
        boolean mirror = step > 4;
        String[] shape = SHAPES[mirror ? 8 - step : step];
        double[] uv = ImpactMarks.faceUv(pos, face, new Vec3(g.x(), g.y(), g.z()));
        int h = shape.length, w = shape[0].length();
        // centred on the texel the blade hit, kept on the face (with a texel to spare for the torn edge)
        int cx = (int) Math.floor(uv[0] * 16), cy = (int) Math.floor(uv[1] * 16);
        int left = Math.clamp(cx - w / 2, 0, 16 - w);
        int top = Math.clamp(cy + h / 2, h - 1, 15);
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                char ch = shape[r].charAt(mirror ? w - 1 - c : c);
                int add = ch == '#' ? (g.deep() ? 2 : 1) : ch == '+' && g.deep() ? 1 : 0;
                if (add == 0) continue;
                int u = left + c, v = top - r;
                if (u < 0 || u > 15 || v < 0 || v > 15) continue;
                int i = v * 16 + u;
                canvas.depth[i] = Math.min(MAX_DEPTH, canvas.depth[i] + add);
            }
        }
        canvas.slashed = true;
        ImpactMarks.putGash(pos, state, face, paint(canvas, state, face), now);
    }

    /** A stab's hole, centred on the texel that was hit (kept on the face). */
    private static void puncture(Canvas canvas, String[] shape, double[] uv) {
        int h = shape.length, w = shape[0].length();
        int cx = (int) Math.floor(uv[0] * 16), cy = (int) Math.floor(uv[1] * 16);
        int left = Math.clamp(cx - w / 2, 0, 16 - w);
        int top = Math.clamp(cy + h / 2, h - 1, 15);
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                int add = switch (shape[r].charAt(c)) {
                    case '@' -> 5;
                    case '#' -> 2;
                    case '+' -> 1;
                    default -> 0;
                };
                if (add == 0) continue;
                int i = (top - r) * 16 + left + c;
                canvas.depth[i] = Math.min(MAX_DEPTH, Math.max(canvas.depth[i] + 1, add));
            }
        }
        canvas.punctured = true;
    }

    /** Playtests: whether a block has a stab's hole (any face). */
    public static boolean punctured(BlockPos pos) {
        for (Direction face : Direction.values()) {
            Canvas c = CANVASES.get(pos.asLong() * 7 + face.ordinal());
            if (c != null && c.punctured) return true;
        }
        return false;
    }

    /** Playtests: whether a block has a swing's or a chop's gash (any face). */
    public static boolean slashed(BlockPos pos) {
        for (Direction face : Direction.values()) {
            Canvas c = CANVASES.get(pos.asLong() * 7 + face.ordinal());
            if (c != null && c.slashed) return true;
        }
        return false;
    }

    /** The face's colours: the wood under the bark where it is cut (darker the deeper), a dark torn edge around it. */
    private static int[] paint(Canvas canvas, BlockState state, Direction face) {
        int[] wood = wood(state.getBlock());
        int[] argb = new int[256];
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                int i = v * 16 + u;
                int d = canvas.depth[i];
                // the texture's row 0 is at the top of the face
                int sample = wood[(15 - v) * 16 + u];
                if (d > 0) {
                    float shade = switch (d) {
                        case 1 -> 1.2f;
                        case 2 -> 1.0f;
                        case 3 -> 0.8f;
                        case 4 -> 0.62f;
                        default -> 0.48f;
                    };
                    argb[i] = 0xFF000000 | scale(sample, shade);
                } else if (cutNear(canvas, u, v)) {
                    argb[i] = 0xFF000000 | scale(sample, 0.42f); // the torn edge of the bark
                }
            }
        }
        return argb;
    }

    private static boolean cutNear(Canvas canvas, int u, int v) {
        return (u > 0 && canvas.depth[v * 16 + u - 1] > 0) || (u < 15 && canvas.depth[v * 16 + u + 1] > 0)
            || (v > 0 && canvas.depth[(v - 1) * 16 + u] > 0) || (v < 15 && canvas.depth[(v + 1) * 16 + u] > 0);
    }

    private static int scale(int rgb, float f) {
        int r = Math.min(255, Math.round((rgb >> 16 & 0xFF) * f));
        int g = Math.min(255, Math.round((rgb >> 8 & 0xFF) * f));
        int b = Math.min(255, Math.round((rgb & 0xFF) * f));
        return r << 16 | g << 8 | b;
    }

    /** The colours of the wood under this block's bark, 16x16: its stripped log's texture (its own, lightened, if none). */
    private static int[] wood(Block block) {
        return WOOD.computeIfAbsent(block, b -> {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            Block stripped = b;
            boolean found = id.getPath().startsWith("stripped_");
            if (!found) {
                Identifier sid = Identifier.fromNamespaceAndPath(id.getNamespace(), "stripped_" + id.getPath());
                var other = BuiltInRegistries.BLOCK.getOptional(sid);
                if (other.isPresent()) {
                    stripped = other.get();
                    found = true;
                }
            }
            int[] pixels = sample(stripped.defaultBlockState());
            // dark woods (dark oak, spruce) are lifted a little so the cut still reads against their bark
            double lum = 0;
            for (int c : pixels) lum += 0.3 * (c >> 16 & 0xFF) + 0.59 * (c >> 8 & 0xFF) + 0.11 * (c & 0xFF);
            lum /= pixels.length;
            float lift = (found ? 1f : 1.35f) * (float) Math.clamp(110.0 / Math.max(1.0, lum), 1.0, 1.7);
            if (lift != 1f) for (int i = 0; i < pixels.length; i++) pixels[i] = scale(pixels[i], lift);
            return pixels;
        });
    }

    private static int[] sample(BlockState state) {
        int[] out = new int[256];
        try {
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
            var image = ((SpriteContentsAccessor) sprite.contents()).skirmish$image();
            int w = sprite.contents().width(), h = sprite.contents().height();
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    out[y * 16 + x] = image.getPixel(x * w / 16, y * h / 16) & 0xFFFFFF;
                }
            }
        } catch (RuntimeException e) {
            java.util.Arrays.fill(out, 0xB08A5A);
        }
        return out;
    }

    /** Resource reload: textures may have changed. */
    public static void clearColours() {
        WOOD.clear();
    }

    /** Once a tick: canvases for changed or forgotten blocks go. */
    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            CANVASES.clear();
            WOOD.clear(); // a resource pack may change before the next world
            return;
        }
        long now = mc.level.getGameTime();
        // a block that changed (felled, replaced) takes its cuts with it, even if the same wood is put back
        CANVASES.entrySet().removeIf(e -> now - e.getValue().last > ImpactMarks.LIFE
            || mc.level.getBlockState(BlockPos.of(Math.floorDiv(e.getKey(), 7L))) != e.getValue().state);
    }

    /** Playtests: the deepest cut on a block (any face), 0 when it has none. */
    public static int depth(BlockPos pos) {
        int best = 0;
        for (Direction face : Direction.values()) {
            Canvas c = CANVASES.get(pos.asLong() * 7 + face.ordinal());
            if (c == null) continue;
            for (int d : c.depth) best = Math.max(best, d);
        }
        return best;
    }

    /** Playtests: texels cut on a block (all faces). */
    public static int area(BlockPos pos) {
        int n = 0;
        for (Direction face : Direction.values()) {
            Canvas c = CANVASES.get(pos.asLong() * 7 + face.ordinal());
            if (c == null) continue;
            for (int d : c.depth) if (d > 0) n++;
        }
        return n;
    }
}
