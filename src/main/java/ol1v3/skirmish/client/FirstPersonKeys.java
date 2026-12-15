package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import org.joml.Vector3f;

/**
 * The first-person view's key poses. The view can't show the full arc the server traces (a 150 degree sweep would
 * put the hand off screen), so it has its own, compressed one: where the hand is ({@code yaw} to the right, {@code
 * pitch} downwards, {@code reach} along the arm from the shoulder) and where the blade points, as an azimuth (0
 * straight ahead, positive to the right) and an elevation, in the camera's frame.
 */
final class FirstPersonKeys {
    /** One key: hand yaw, pitch, reach; blade azimuth, elevation. */
    record Key(float yaw, float pitch, float reach, float az, float el) {
        Vector3f blade() {
            return direction(az, el);
        }
    }

    /** Vanilla's held sword: hand low right, blade up and leaning back a little. */
    static final Key REST = new Key(18f, 12f, 1f, 180f, 70f);
    static final Key PARRY = new Key(8f, -6f, 0.85f, -80f, 28f);
    static final Key STAGGER = new Key(46f, -6f, 0.85f, 70f, 55f);

    private FirstPersonKeys() {
    }

    /** {cocked, release start, middle, end} */
    static Key[] of(AttackType type) {
        return switch (type) {
            case RIGHT -> new Key[] {k(40, -4, 0.85f, -25, 65), k(40, -6, 0.95f, -40, 32), k(-8, 2, 1.05f, -75, 8), k(-48, 10, 0.95f, -120, -8)};
            case LEFT -> new Key[] {k(-36, -4, 0.8f, 25, 65), k(-34, -4, 0.95f, 42, 32), k(12, 2, 1.05f, 78, 8), k(52, 10, 0.95f, 120, -8)};
            case OVERHEAD -> new Key[] {k(12, -20, 0.9f, -35, 105), k(10, -18, 0.95f, -20, 90), k(6, -4, 1.05f, -8, 30), k(2, 26, 0.95f, -5, -35)};
            case UNDERHAND -> new Key[] {k(30, 4, 0.85f, 35, -30), k(22, 6, 0.95f, 20, -20), k(8, -4, 1.05f, 0, 12), k(2, -30, 0.95f, -8, 65)};
            case STAB -> new Key[] {k(20, -4, 0.6f, -12, 10), k(18, -4, 0.7f, -10, 8), k(10, -6, 1.15f, -6, 4), k(8, -6, 1.25f, -5, 4)};
        };
    }

    private static Key k(float yaw, float pitch, float reach, float az, float el) {
        return new Key(yaw, pitch, reach, az, el);
    }

    static Vector3f direction(float az, float el) {
        double a = Math.toRadians(az), e = Math.toRadians(el);
        return new Vector3f((float) (Math.sin(a) * Math.cos(e)), (float) Math.sin(e), (float) (-Math.cos(a) * Math.cos(e)));
    }
}
