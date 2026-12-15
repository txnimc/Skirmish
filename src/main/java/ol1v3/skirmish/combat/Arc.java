package ol1v3.skirmish.combat;

import net.minecraft.world.phys.Vec3;

/**
 * The path of the blade for each attack, around the attacker's eyes and relative to where they look. The server traces
 * hits along it and the client animates along it, so what is seen is what hits.
 *
 * <p>Angles are in degrees: yaw to the attacker's right is positive, pitch downwards is positive.
 */
public final class Arc {
    private Arc() {
    }

    /** Blade angles {yaw, pitch} at the start (t = 0) and end (t = 1) of the release. */
    public static float[] start(AttackType type) {
        return switch (type) {
            case OVERHEAD -> new float[] {12f, -70f};
            case LEFT -> new float[] {-78f, 8f};
            case RIGHT -> new float[] {78f, 8f};
            case UNDERHAND -> new float[] {-12f, 55f};
            case STAB -> new float[] {4f, 4f};
        };
    }

    public static float[] end(AttackType type) {
        return switch (type) {
            case OVERHEAD -> new float[] {-2f, 58f};
            case LEFT -> new float[] {72f, 24f};
            case RIGHT -> new float[] {-72f, 24f};
            case UNDERHAND -> new float[] {6f, -38f};
            case STAB -> new float[] {0f, 2f};
        };
    }

    /** Release progress eased the way the blade moves: fast through the middle. */
    public static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Blade angles {yaw, pitch} at release progress t (already eased or not, as the caller wants). */
    public static float[] at(AttackType type, float t) {
        float[] a = start(type);
        float[] b = end(type);
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
    }

    /** For a stab: how far out the tip is, as a share of the reach, at release progress t. */
    public static float stabExtension(float t) {
        return 0.55f + 0.45f * Math.clamp(t, 0f, 1f);
    }

    /** The world direction of the blade, from the attacker's look vector and the blade angles. */
    public static Vec3 direction(Vec3 look, float yawDeg, float pitchDeg) {
        Vec3 forward = look.normalize();
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = forward.cross(worldUp);
        if (right.lengthSqr() < 1.0E-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(forward).normalize();
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cp = Math.cos(pitch);
        return forward.scale(cp * Math.cos(yaw)).add(right.scale(cp * Math.sin(yaw))).add(up.scale(-Math.sin(pitch)));
    }
}
