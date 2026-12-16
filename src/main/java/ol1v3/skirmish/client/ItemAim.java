package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Moves a held item, already placed by vanilla (display transform included), so that its grip, blade direction, edge
 * and length are what an animation wants. The item's own geometry (its extents) says where its grip and tip are, so it
 * works for any weapon model. Used for one item at a time: a renderer {@link #request}s it just before the item is
 * submitted and {@link #clear}s it after; the item layer calls {@link #correct} once its transform is applied.
 */
public final class ItemAim {
    /**
     * What the item should become, in the request's base frame. {@code flat}: 0 edge leads, 1 flat towards
     * {@code eye}. {@code clip}: nothing farther than this from the hand is drawn (a wall), infinity for no limit.
     */
    public record Target(Vector3f hand, Vector3f dir, Vector3f lead, float flat, Vector3f eye, float length, float clip) {
        public Target(Vector3f hand, Vector3f dir, Vector3f lead, float flat, Vector3f eye, float length) {
            this(hand, dir, lead, flat, eye, length, Float.POSITIVE_INFINITY);
        }
    }

    /** The item as vanilla placed it, in the base frame: grip point, unit axis to the tip, edge side, grip-to-tip length. */
    public interface Targeter {
        Target target(Vector3f grip, Vector3f axis, Vector3f edge, float length);
    }

    private static Matrix4f base;
    private static Vector3f gripRef;
    private static Targeter targeter;
    private static Matrix4f correction;
    private static boolean quadsKnown;
    private static Matrix4f stretchItem;
    private static Vector3f stretchGrip, stretchAxis;
    private static float stretchK = 1f;
    /** Clip limit along the axis from {@code stretchGrip}, in the item frame (before the stretch), or infinity. */
    private static float stretchClip = Float.POSITIVE_INFINITY;
    private static boolean failed;
    /** The part of the item at its tip (a fraction of its length) that keeps its shape when it is lengthened. */
    private static float head;
    private static float stretchRigid = Float.POSITIVE_INFINITY;

    private ItemAim() {
    }

    /**
     * @param baseFrame the frame targets are given in (a pose stack's matrix)
     * @param grip      roughly where the hand holds the item, in that frame
     */
    public static void request(Matrix4f baseFrame, Vector3f grip, Targeter t) {
        base = new Matrix4f(baseFrame);
        gripRef = grip;
        targeter = t;
        correction = null;
        failed = false;
        stretchItem = null;
        head = 0f;
    }

    /** A head at the tip that isn't lengthened with the rest (a mace's), as a fraction of the item's length. */
    public static void head(float fraction) {
        head = Math.clamp(fraction, 0f, 0.8f);
    }

    /** Sets where the hand holds the item, when it is only known after {@link #request}. */
    public static void grip(Vector3f grip) {
        gripRef = grip;
    }

    public static void clear() {
        stretchItem = null;
        base = null;
        targeter = null;
        correction = null;
    }

    /** Requested, the grip perhaps not known yet. */
    public static boolean pending() {
        return base != null && targeter != null;
    }

    public static Matrix4f base() {
        return base;
    }

    public static boolean active() {
        return base != null && targeter != null && gripRef != null;
    }

    /** From the item layer, after its transform: applies the correction (worked out from the first layer). */
    public static void correct(PoseStack.Pose localPose, Vector3fc[] extents, boolean hasQuads) {
        if (!active() || failed) return;
        quadsKnown = hasQuads;
        if (correction == null) {
            correction = compute(localPose.pose(), extents);
            if (correction == null) {
                failed = true;
                return;
            }
        }
        Matrix4f result = new Matrix4f(correction).mul(localPose.pose());
        localPose.setIdentity();
        localPose.mulPose(result);
    }

    private static Matrix4f compute(Matrix4f local, Vector3fc[] extents) {
        if (extents == null || extents.length == 0) return null;
        Matrix4f baseInv = new Matrix4f(base).invert();
        Matrix4f item = new Matrix4f(baseInv).mul(local);

        // the tip: the item's point farthest from the hand; the butt: the one farthest from the tip
        Vector3f[] points = new Vector3f[extents.length];
        Vector3f tip = null;
        float far = -1;
        for (int i = 0; i < extents.length; i++) {
            points[i] = item.transformPosition(extents[i], new Vector3f());
            float d = points[i].distanceSquared(gripRef);
            if (d > far) {
                far = d;
                tip = points[i];
            }
        }
        Vector3f butt = tip;
        far = -1;
        for (Vector3f p : points) {
            float d = p.distanceSquared(tip);
            if (d > far) {
                far = d;
                butt = p;
            }
        }
        Vector3f axis = new Vector3f(tip).sub(butt);
        float full = axis.length();
        if (full < 1.0E-3f) return null;
        axis.div(full);
        float along = Math.clamp(new Vector3f(gripRef).sub(butt).dot(axis), 0f, full * 0.9f);
        Vector3f grip = new Vector3f(axis).mul(along).add(butt);
        float length = full - along;
        // the blade starts past the guard: the widest part in the lower half after the narrowest (the grip)
        float bladeFrom = guardEnd(points, butt, axis, full, along);

        // the flat's normal and the edge side (the model's upper left, where axe heads are)
        Vector3f face = item.transformDirection(new Vector3f(0, 0, 1));
        face.sub(new Vector3f(axis).mul(face.dot(axis)));
        if (face.lengthSquared() < 1.0E-6f) face = perpendicular(axis);
        face.normalize();
        Vector3f edge = item.transformDirection(new Vector3f(-1, 1, 0));
        edge.sub(new Vector3f(axis).mul(edge.dot(axis))).sub(new Vector3f(face).mul(edge.dot(face)));
        if (edge.lengthSquared() < 1.0E-4f) edge = new Vector3f(face).cross(axis);
        edge.normalize();

        Target t = targeter.target(new Vector3f(grip), new Vector3f(axis), new Vector3f(edge), length);
        if (t == null) return null;
        Vector3f dir = new Vector3f(t.dir()).normalize();
        Vector3f lead = new Vector3f(t.lead());
        lead.sub(new Vector3f(dir).mul(lead.dot(dir)));
        if (lead.lengthSquared() < 1.0E-4f) lead = perpendicular(dir);
        lead.normalize();
        // the wrist turns the flat partly towards the eye, the smaller way round
        if (t.flat() > 0 && t.eye() != null) {
            Vector3f toEye = new Vector3f(t.eye()).sub(t.hand());
            toEye.sub(new Vector3f(dir).mul(toEye.dot(dir)));
            if (toEye.lengthSquared() > 1.0E-4f) {
                toEye.normalize();
                Vector3f f0 = new Vector3f(dir).cross(lead);
                double ang = Math.atan2(new Vector3f(f0).cross(toEye).dot(dir), f0.dot(toEye));
                if (ang > Math.PI / 2) ang -= Math.PI;
                if (ang < -Math.PI / 2) ang += Math.PI;
                lead.rotateAxis((float) (ang * t.flat()), dir.x, dir.y, dir.z);
            }
        }

        // rotation taking (axis, edge, axis x edge) onto (dir, lead, dir x lead)
        Matrix3f src = new Matrix3f(axis, edge, new Vector3f(axis).cross(edge));
        Matrix3f dst = new Matrix3f(dir, lead, new Vector3f(dir).cross(lead));
        Matrix3f rot = dst.mul(src.transpose());
        // stretched along the blade to the wanted length (the blade only, see BladeStretch), a little thicker so a
        // long blade isn't a needle; special models (no quads to bend) are stretched whole
        float k = t.length() / length;
        float kp = Math.clamp(1f + (k - 1f) * 0.06f, 1f, 1.15f);
        stretchItem = item;
        stretchGrip = new Vector3f(axis).mul(bladeFrom - along).add(grip);
        stretchAxis = axis;
        float fixedPart = bladeFrom - along;
        float headLen = Math.min(head * full, Math.max(0f, full - bladeFrom) * 0.9f);
        stretchRigid = headLen > 0 ? full - headLen - bladeFrom : Float.POSITIVE_INFINITY;
        stretchK = Math.max(1f, (t.length() / kp - fixedPart - headLen) / Math.max(1.0E-3f, full - bladeFrom - headLen));
        stretchClip = Float.isFinite(t.clip()) ? t.clip() / kp - fixedPart : Float.POSITIVE_INFINITY;
        Matrix3f stretch = new Matrix3f().scaling(kp);
        if (!quadsKnown) {
            Matrix3f aat = new Matrix3f(
                axis.x * axis.x, axis.y * axis.x, axis.z * axis.x,
                axis.x * axis.y, axis.y * axis.y, axis.z * axis.y,
                axis.x * axis.z, axis.y * axis.z, axis.z * axis.z);
            stretch.add(aat.scale(k - kp));
        }
        Matrix4f c = new Matrix4f().translation(t.hand()).mul(new Matrix4f(rot.mul(stretch))).translate(-grip.x, -grip.y, -grip.z);
        return new Matrix4f(base).mul(c).mul(baseInv);
    }

    /** Where along the axis (from the butt) the blade begins: just past the guard, or a little past the grip. */
    private static float guardEnd(Vector3f[] points, Vector3f butt, Vector3f axis, float full, float along) {
        int bins = 24;
        float[] width = new float[bins];
        Vector3f d = new Vector3f();
        for (Vector3f p : points) {
            p.sub(butt, d);
            float s = d.dot(axis);
            int b = Math.clamp((int) (s / full * bins), 0, bins - 1);
            float w = d.sub(new Vector3f(axis).mul(s)).length();
            width[b] = Math.max(width[b], w);
        }
        int half = bins / 2;
        int narrow = 0;
        for (int b = 1; b < half; b++) if (width[b] > 0 && (width[narrow] == 0 || width[b] < width[narrow])) narrow = b;
        int guard = -1;
        for (int b = narrow + 1; b < half; b++) if (width[b] > width[narrow] * 1.8f && (guard < 0 || width[b] >= width[guard])) guard = b;
        float fallback = Math.min(full * 0.9f, along + full * 0.08f);
        if (guard < 0) return fallback;
        return Math.max(along, Math.min(full * 0.9f, (guard + 1) / (float) bins * full));
    }

    /** The item's quads with the blade lengthened, while a correction is active. */
    public static net.minecraft.client.resources.model.geometry.ItemQuads quads(net.minecraft.client.resources.model.geometry.ItemQuads quads) {
        if (!active() || failed || correction == null || stretchItem == null) return quads;
        return BladeStretch.stretch(quads, stretchItem, stretchGrip, stretchAxis, stretchK, stretchClip, stretchRigid);
    }

    private static Vector3f perpendicular(Vector3f v) {
        Vector3f p = Math.abs(v.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        return p.sub(new Vector3f(v).mul(p.dot(v))).normalize();
    }
}
