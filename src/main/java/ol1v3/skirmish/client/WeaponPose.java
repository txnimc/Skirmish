package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.Arc;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;

/**
 * Where the weapon arm points and how the blade sits in the hand, worked out from the combat state each frame. The
 * same numbers drive the first-person view and the third-person arms. Angles are degrees: yaw to the right and pitch
 * downwards are positive (as in {@link Arc}); {@code bladeUp} is how far the blade is raised from the line of the arm
 * (0: straight out along the arm, 90: upright); {@code roll} turns the blade around the arm; {@code reach} scales
 * how far the arm is stretched.
 */
public final class WeaponPose {
    public float yaw;
    public float pitch;
    public float bladeUp;
    public float roll;
    public float reach = 1f;
    /** 0..1: how much of this pose replaces the vanilla one (eases in and out at the ends of an action). */
    public float weight;
    /** First person: the hand (yaw, pitch, reach around the shoulder) and the blade's direction in camera space. */
    public float fpYaw = 18f, fpPitch = 12f, fpReach = 1f;
    public final org.joml.Vector3f blade = FirstPersonKeys.REST.blade();

    /** The arm and blade at rest, close to how vanilla holds a sword in first person. */
    private static final float REST_YAW = 18f, REST_PITCH = 12f, REST_ROLL = 0f;
    static final float REST_UP = 72f;

    private WeaponPose() {
    }

    /** The pose for the state, or null while it is idle (vanilla animates). */
    public static WeaponPose of(CombatState s, float partialTick) {
        if (s == null) return null;
        Phase phase = s.phase;
        if (phase == Phase.IDLE) return null;
        float p = s.progress(partialTick);
        WeaponPose pose = new WeaponPose();
        AttackType type = s.type;
        switch (phase) {
            case WINDUP -> {
                float e = easeOutCubic(p);
                float[] start = cocked(type);
                pose.set(lerp(REST_YAW, start[0], e), lerp(REST_PITCH, start[1], e), lerp(REST_UP, start[2], e), lerp(REST_ROLL, start[3], e));
                pose.reach = type == AttackType.STAB ? lerp(1f, 0.62f, e) : lerp(1f, 0.92f, e);
                pose.weight = Math.min(1f, p * 3f + 0.35f);
                pose.fp(FirstPersonKeys.REST, FirstPersonKeys.of(type)[0], e);
            }
            case RELEASE -> {
                float e = Arc.ease(p);
                float[] angles = Arc.at(type, e);
                float[] start = cocked(type);
                float[] end = followThrough(type);
                float[] arcStart = Arc.start(type);
                float back = 1f - smooth(Math.min(1f, p / 0.3f)); // the draw-back past the arc's start unwinds early
                pose.set(angles[0] + (start[0] - arcStart[0]) * back, angles[1] + (start[1] - arcStart[1]) * back,
                    lerp(start[2], end[2], e), lerp(start[3], end[3], e));
                pose.reach = type == AttackType.STAB ? lerp(0.62f, 1.25f, (float) Math.sqrt(p)) : lerp(0.92f, 1.05f, e);
                pose.weight = 1f;
                FirstPersonKeys.Key[] keys = FirstPersonKeys.of(type);
                float u = Math.min(2.999f, (type == AttackType.STAB ? (float) Math.sqrt(p) : e) * 3f);
                int i = (int) u;
                pose.fp(keys[i], keys[i + 1], u - i);
            }
            case RECOVERY -> {
                float e = easeInOut(p);
                float[] end = followThrough(type);
                float[] arcEnd = Arc.end(type);
                pose.set(lerp(arcEnd[0], REST_YAW, e), lerp(arcEnd[1], REST_PITCH, e), lerp(end[2], REST_UP, e), lerp(end[3], REST_ROLL, e));
                pose.reach = type == AttackType.STAB ? lerp(1.25f, 1f, e) : lerp(1.05f, 1f, e);
                pose.weight = 1f - smooth(Math.max(0f, (p - 0.6f) / 0.4f));
                pose.fp(FirstPersonKeys.of(type)[3], FirstPersonKeys.REST, e);
            }
            case PARRY -> {
                // blade held across the body, rising into place fast and holding
                float e = easeOutCubic(Math.min(1f, p * 3f));
                pose.set(lerp(REST_YAW, -4f, e), lerp(REST_PITCH, 2f, e), lerp(REST_UP, 88f, e), lerp(REST_ROLL, -82f, e));
                pose.reach = lerp(1f, 0.85f, e);
                pose.weight = Math.min(1f, p * 4f + 0.3f) * (1f - smooth(Math.max(0f, (p - 0.8f) / 0.2f)));
                pose.fp(FirstPersonKeys.REST, FirstPersonKeys.PARRY, e);
            }
            case STAGGER -> {
                // knocked aside, then back
                float out = (float) Math.sin(Math.min(1f, p) * Math.PI);
                pose.set(REST_YAW + 38f * out, REST_PITCH - 22f * out, REST_UP + 10f * out, REST_ROLL + 25f * out);
                pose.weight = out;
                pose.fp(FirstPersonKeys.REST, FirstPersonKeys.STAGGER, out);
            }
            case FEINT -> {
                float e = easeInOut(p);
                pose.set(REST_YAW, REST_PITCH, REST_UP, REST_ROLL);
                pose.weight = 1f - e;
            }
            default -> {
                return null;
            }
        }
        return pose;
    }

    /** Wound up: the blade drawn back past where its arc starts. {yaw, pitch, bladeUp, roll} */
    private static float[] cocked(AttackType type) {
        float[] s = Arc.start(type);
        return switch (type) {
            case OVERHEAD -> new float[] {s[0] + 6f, s[1] - 18f, 40f, 0f};
            case LEFT -> new float[] {s[0] - 14f, s[1] - 8f, 25f, 90f};
            case RIGHT -> new float[] {s[0] + 14f, s[1] - 8f, 25f, -90f};
            case UNDERHAND -> new float[] {s[0] - 6f, s[1] + 12f, 20f, 0f};
            case STAB -> new float[] {s[0] + 6f, s[1] + 4f, 0f, 0f};
        };
    }

    /** Blade orientation through the end of the arc. {unused, unused, bladeUp, roll} */
    private static float[] followThrough(AttackType type) {
        return switch (type) {
            case OVERHEAD -> new float[] {0f, 0f, 0f, 0f};
            case LEFT -> new float[] {0f, 0f, 0f, 90f};
            case RIGHT -> new float[] {0f, 0f, 0f, -90f};
            case UNDERHAND -> new float[] {0f, 0f, 0f, 0f};
            case STAB -> new float[] {0f, 0f, 0f, 0f};
        };
    }

    /** Sets the first-person part between two keys. */
    private void fp(FirstPersonKeys.Key a, FirstPersonKeys.Key b, float t) {
        fpYaw = lerp(a.yaw(), b.yaw(), t);
        fpPitch = lerp(a.pitch(), b.pitch(), t);
        fpReach = lerp(a.reach(), b.reach(), t);
        a.blade().lerp(b.blade(), t, blade);
        if (blade.lengthSquared() < 1.0E-4f) blade.set(b.blade());
        blade.normalize();
    }

    private void set(float yaw, float pitch, float bladeUp, float roll) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.bladeUp = bladeUp;
        this.roll = roll;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float easeOutCubic(float t) {
        float u = 1f - Math.clamp(t, 0f, 1f);
        return 1f - u * u * u;
    }

    static float easeInOut(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
