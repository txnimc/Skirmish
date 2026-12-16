package ol1v3.skirmish.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.model.geom.builders.UVPair;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Lengthens a held item's blade without lengthening its grip: every vertex past the hand moves out along the blade in
 * proportion to how far past the hand it is. The item's big flat faces are cut into a grid first so the stretch bends
 * them at the hand instead of skewing the whole face.
 */
final class BladeStretch {
    /** Each item model's quads, cut into pieces no bigger than one texture pixel. */
    private static final Map<ItemQuads, List<BakedQuad>> CUT = new WeakHashMap<>();

    private BladeStretch() {
    }

    /**
     * @param item  model space to the frame {@code grip} and {@code axis} are in
     * @param k     how many times longer the part past the grip becomes
     * @param clip  pieces wholly farther than this past {@code grip} after the stretch are left out (infinity: none)
     * @param rigid past this distance from {@code grip} the item only moves out, keeping its shape (a mace's head)
     */
    static ItemQuads stretch(ItemQuads quads, Matrix4f item, Vector3f grip, Vector3f axis, float k, float clip, float rigid) {
        if (quads.isEmpty() || (Math.abs(k - 1f) < 0.01f && !Float.isFinite(clip))) return quads;
        List<BakedQuad> cut = CUT.computeIfAbsent(quads, q -> cut(q.all()));
        Vector3f model = new Matrix4f(item).invert().transformDirection(new Vector3f(axis));
        Vector3f p = new Vector3f();
        List<BakedQuad> out = new ArrayList<>(cut.size());
        for (BakedQuad q : cut) {
            Vector3fc[] v = new Vector3fc[4];
            float nearest = Float.POSITIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                Vector3fc m = q.position(i);
                item.transformPosition(m, p);
                float s = p.sub(grip).dot(axis);
                float moved = (k - 1f) * Math.min(s, rigid);
                v[i] = s > 0 ? new Vector3f(model).mul(moved).add(m) : m;
                nearest = Math.min(nearest, s > 0 ? s + moved : s);
            }
            if (nearest > clip) continue; // past the wall
            out.add(new BakedQuad(v[0], v[1], v[2], v[3], q.packedUV0(), q.packedUV1(), q.packedUV2(), q.packedUV3(), q.direction(), q.materialInfo()));
        }
        return ItemQuads.split(out);
    }

    private static List<BakedQuad> cut(List<BakedQuad> quads) {
        List<BakedQuad> out = new ArrayList<>();
        for (BakedQuad q : quads) {
            float a = q.position0().distance(q.position1());
            float b = q.position1().distance(q.position2());
            int na = Math.clamp((int) Math.ceil(a * 16f - 0.01f), 1, 32);
            int nb = Math.clamp((int) Math.ceil(b * 16f - 0.01f), 1, 32);
            if (na == 1 && nb == 1) {
                out.add(q);
                continue;
            }
            for (int i = 0; i < na; i++) {
                for (int j = 0; j < nb; j++) {
                    float s0 = i / (float) na, s1 = (i + 1) / (float) na, t0 = j / (float) nb, t1 = (j + 1) / (float) nb;
                    // corners in the quad's own order: 0 (s0,t0), 1 (s1,t0), 2 (s1,t1), 3 (s0,t1); s along 0->1, t along 1->2
                    out.add(new BakedQuad(at(q, s0, t0), at(q, s1, t0), at(q, s1, t1), at(q, s0, t1),
                        uv(q, s0, t0), uv(q, s1, t0), uv(q, s1, t1), uv(q, s0, t1), q.direction(), q.materialInfo()));
                }
            }
        }
        return out;
    }

    /** Bilinear point of the quad: s along edge 0-1 (and 3-2), t along edge 0-3 (and 1-2). */
    private static Vector3f at(BakedQuad q, float s, float t) {
        Vector3f top = new Vector3f(q.position0()).lerp(q.position1(), s);
        Vector3f bottom = new Vector3f(q.position3()).lerp(q.position2(), s);
        return top.lerp(bottom, t);
    }

    private static long uv(BakedQuad q, float s, float t) {
        float u0 = lerp(UVPair.unpackU(q.packedUV0()), UVPair.unpackU(q.packedUV1()), s);
        float u1 = lerp(UVPair.unpackU(q.packedUV3()), UVPair.unpackU(q.packedUV2()), s);
        float v0 = lerp(UVPair.unpackV(q.packedUV0()), UVPair.unpackV(q.packedUV1()), s);
        float v1 = lerp(UVPair.unpackV(q.packedUV3()), UVPair.unpackV(q.packedUV2()), s);
        return UVPair.pack(lerp(u0, u1, t), lerp(v0, v1, t));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
