package ol1v3.skirmish.combat;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * The one model of where the weapon is. Every attack has an angle: the clock direction its blade comes from, as the
 * attacker sees it (0 straight down from above, 90 from the right, 270 from the left). The blade's tip sweeps a
 * plane through the eyes at that angle, so on screen it runs along a line through the crosshair, from the start
 * side to the far side; the hands stay low in front of the chest and move a little the same way. The server traces
 * hits along the segments this gives and the first-person view draws the weapon on them, so what is seen is what
 * hits.
 *
 * <p>Space: blocks from the eyes, x to the right, y up, z forward (where the attacker looks, locked when the
 * release starts).
 */
public final class Swing {
    /** Where the hands are at the middle of a swing, and how far they move along its line. */
    private static final double HAND_X = 0.16, HAND_Y = -0.36, HAND_Z = 0.86, HAND_SWAY = 0.30, HAND_DIP = 0.12;
    /** Where the tip is at the start and the end of the release, in degrees from straight ahead towards the start side. */
    public static final float START = 80f, END = -75f;
    /** Wound up: the tip drawn back this far towards the start side, and raised. */
    private static final float COCKED = 110f;
    /** The follow-through after the release, in degrees past its end. */
    private static final float FOLLOW = 14f;
    /** The hitting part starts this far along the weapon from the hand (the grip doesn't hit). */
    public static final double GRIP = 0.3;

    /** Vanilla's held weapon in first person: hand low right, blade up and leaning back. */
    public static final Vector3d REST_HAND = new Vector3d(0.56, -0.52, 0.72);
    public static final Vector3d REST_DIR = new Vector3d(0, 0.94, -0.34).normalize();

    private Swing() {
    }

    /** The weapon: its grip point, the direction to the tip and the length from grip to tip. */
    public record Pose(Vector3d hand, Vector3d dir, double length) {
        public Vector3d tip() {
            return new Vector3d(dir).mul(length).add(hand);
        }

        public static Pose between(Vector3d hand, Vector3d tip) {
            Vector3d d = new Vector3d(tip).sub(hand);
            double len = d.length();
            return new Pose(new Vector3d(hand), len < 1.0E-6 ? new Vector3d(0, 0, 1) : d.div(len), len);
        }

        /** In-between pose: hand and length lerped, the direction turned. */
        public Pose blend(Pose other, double t) {
            if (t <= 0) return this;
            if (t >= 1) return other;
            Vector3d d = new Vector3d(dir).lerp(other.dir, t);
            if (d.lengthSquared() < 1.0E-8) d.set(other.dir);
            return new Pose(new Vector3d(hand).lerp(other.hand, t), d.normalize(), length + (other.length - length) * t);
        }
    }

    // --- angles --------------------------------------------------------------------------------------------------

    /**
     * The angle a swing can actually have, from any clock angle: the top 60 degrees become the straight overhead (0),
     * the bottom 60 degrees go to the nearest lower edge (150 or 210); the sides are free, in steps of 5 degrees.
     */
    public static int clampAngle(double raw) {
        double a = ((raw % 360) + 360) % 360;
        if (a < 30 || a > 330) return 0;
        if (a > 150 && a < 210) a = a < 180 ? 150 : 210;
        return (int) (Math.round(a / 5.0) * 5) % 360;
    }

    /** Whether an angle is one a swing can have. */
    public static boolean validAngle(int angle) {
        return angle == 0 || (angle >= 30 && angle <= 150) || (angle >= 210 && angle <= 330);
    }

    /** The kind of attack an angle is, for the weapon's numbers: overhead, a side swing, or a low (rising) one. */
    public static AttackType category(int angle) {
        if (angle == 0) return AttackType.OVERHEAD;
        if (angle > 120 && angle < 240) return AttackType.UNDERHAND;
        return angle < 180 ? AttackType.RIGHT : AttackType.LEFT;
    }

    /** The same angle seen by the one being attacked (their left is the attacker's right). */
    public static int mirrored(int angle) {
        return (360 - angle) % 360;
    }

    // --- the swing -----------------------------------------------------------------------------------------------

    private static Vector3d side(int angle) {
        double a = Math.toRadians(angle);
        return new Vector3d(Math.sin(a), Math.cos(a), 0);
    }

    /** Direction of the tip, {@code phi} degrees from straight ahead towards the start side. */
    private static Vector3d tipDir(int angle, double phi) {
        double p = Math.toRadians(phi);
        return side(angle).mul(Math.sin(p)).add(0, 0, Math.cos(p));
    }

    private static Vector3d hand(int angle, double phi) {
        double s = Math.sin(Math.toRadians(phi));
        return side(angle).mul(HAND_SWAY * s).add(HAND_X, HAND_Y, HAND_Z - HAND_DIP * Math.abs(s));
    }

    /** The weapon on its arc, the tip at full reach. */
    public static Pose arc(int angle, double phi, double reach) {
        return Pose.between(hand(angle, phi), tipDir(angle, phi).mul(reach));
    }

    /** Wound up, before the release: drawn back to the start side and raised. */
    public static Pose cocked(AttackType type, int angle, double reach) {
        if (type == AttackType.STAB) {
            Vector3d s = side(angle);
            Vector3d hand = new Vector3d(0.20, -0.34, 0.28).add(s.x * 0.06, s.y * 0.06, 0);
            Vector3d tip = new Vector3d(s.x * 0.04, s.y * 0.04 - 0.02, reach * 0.5);
            return Pose.between(hand, tip);
        }
        Vector3d s = side(angle);
        Vector3d hand = new Vector3d(s).mul(HAND_SWAY * 1.15).add(HAND_X, HAND_Y + 0.06, HAND_Z - HAND_DIP);
        // drawn back to the start side, raised for the upper angles and low for the lower ones
        double lift = 0.55 * (s.y + 0.6) / 1.6;
        Vector3d tip = new Vector3d(s).mul(0.75).add(0, lift, -0.3).normalize().mul(reach * 0.9);
        return Pose.between(hand, tip);
    }

    /** During the release, at progress {@code t} (0..1, not eased). The server traces these. */
    public static Pose release(AttackType type, int angle, float t, double reach) {
        if (type == AttackType.STAB) {
            double u = Math.sqrt(Math.clamp(t, 0f, 1f));
            Pose from = cocked(type, angle, reach);
            Vector3d hand = new Vector3d(from.hand).lerp(new Vector3d(0.08, -0.22, 0.80), u);
            Vector3d tip = new Vector3d(from.tip()).lerp(new Vector3d(0, 0, reach), u);
            return Pose.between(hand, tip);
        }
        double u = smooth(t);
        Pose onArc = arc(angle, phi(t), reach);
        // leaving the raised wind-up: the blade drops into the plane over the first part
        double w = smooth(u / 0.25);
        return w >= 1 ? onArc : cocked(type, angle, reach).blend(onArc, w);
    }

    /**
     * A stab couched at a gallop: the release goes on from the stab into a lance tucked under the arm at the hip,
     * levelled at the aim. The server traces this one for a couched stab.
     */
    public static Pose lance(int angle, float t, double reach) {
        Pose stab = release(AttackType.STAB, angle, t, reach);
        Pose couched = Pose.between(new Vector3d(0.26, -0.50, 0.30), new Vector3d(0.04, -0.22, reach));
        return stab.blend(couched, smooth(Math.clamp(t, 0f, 1f)));
    }

    /** Where the tip is on the arc at release progress {@code t}, in degrees from straight ahead towards the start side. */
    public static double phi(float t) {
        return START + (END - START) * smooth(t);
    }

    /** The follow-through angle at recovery progress {@code p}. */
    public static double followPhi(float p) {
        return END - FOLLOW * Math.sin(Math.min(1.0, p / 0.35) * Math.PI / 2);
    }

    /**
     * Which way the edge faces at a point of the arc: the way the tip moves (a swing cuts with its edge first). For a
     * stab, up.
     */
    public static Vector3d lead(AttackType type, int angle, double phi) {
        if (type == AttackType.STAB) return new Vector3d(0, 1, 0);
        double p = Math.toRadians(phi);
        return side(angle).mul(-Math.cos(p)).add(0, 0, Math.sin(p)).normalize();
    }

    /** Wound-up angle of the tip (past the arc's start). */
    public static double cockedPhi() {
        return COCKED;
    }

    /** The follow-through and the way back to rest, at recovery progress {@code p}. */
    public static Pose recovery(AttackType type, int angle, float p, double reach, Pose rest) {
        Pose end;
        if (type == AttackType.STAB) {
            end = release(type, angle, 1f, reach);
        } else {
            end = arc(angle, followPhi(p), reach);
        }
        return end.blend(rest, smooth((p - 0.3) / 0.7));
    }

    /** On the way back from a swing the weapon drops low (out of the way) before it comes up to rest. */
    public static Pose low(double length) {
        Vector3d hand = new Vector3d(HAND_X, HAND_Y - 0.22, HAND_Z - 0.1);
        return Pose.between(hand, new Vector3d(0.25, -0.75, 0.9).normalize().mul(length).add(hand));
    }

    // --- in the world ----------------------------------------------------------------------------------------------

    /** The look basis for a yaw and pitch (degrees, Minecraft's): forward, right, up. */
    public static Vec3[] basis(float yawDeg, float pitchDeg) {
        Vec3 forward = Vec3.directionFromRotation(pitchDeg, yawDeg);
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-6) {
            double y = Math.toRadians(yawDeg);
            right = new Vec3(-Math.cos(y), 0, -Math.sin(y));
        }
        right = right.normalize();
        Vec3 up = right.cross(forward).normalize();
        return new Vec3[] {forward, right, up};
    }

    /** A point of this space in the world, from the eyes and the basis. */
    public static Vec3 toWorld(Vec3 eye, Vec3[] basis, Vector3d p) {
        return eye.add(basis[1].scale(p.x)).add(basis[2].scale(p.y)).add(basis[0].scale(p.z));
    }

    /** A world direction in this space (for drawing a locked swing from a camera that has turned since). */
    public static Vector3d fromWorld(Vec3[] basis, Vec3 v) {
        return new Vector3d(v.dot(basis[1]), v.dot(basis[2]), v.dot(basis[0]));
    }

    public static double smooth(double t) {
        t = Math.clamp(t, 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }
}
