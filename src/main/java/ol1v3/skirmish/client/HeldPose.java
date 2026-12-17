package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.Swing;
import org.joml.Matrix3d;
import org.joml.Vector3d;

/**
 * Where the weapon is drawn: the {@link Swing} model's pose (grip, direction, length) plus which way its edge faces
 * and how far its flat is turned towards the viewer. Space as in {@link Swing}: from the eyes, x right, y up, z
 * forward. The attack phases come straight from {@link Swing}, so the drawn blade is the traced one; the wind-up,
 * parry, stagger and feint around them are blended from the weapon's resting pose.
 *
 * @param flat 0: the edge leads exactly; 1: the flat is turned fully towards the viewer
 */
public record HeldPose(Swing.Pose pose, Vector3d lead, double flat) {
    public HeldPose blend(HeldPose other, double t) {
        if (t <= 0) return this;
        if (t >= 1) return other;
        Vector3d l = new Vector3d(lead).lerp(other.lead, t);
        if (l.lengthSquared() < 1.0E-8) l.set(other.lead);
        return new HeldPose(pose.blend(other.pose, t), l.normalize(), flat + (other.flat - flat) * t);
    }

    public HeldPose transform(Matrix3d m) {
        Vector3d d = m.transform(new Vector3d(pose.dir()));
        return new HeldPose(new Swing.Pose(m.transform(new Vector3d(pose.hand())), d, pose.length()), m.transform(new Vector3d(lead)), flat);
    }

    /**
     * The pose for an entity's state, or null while it is idle. {@code toView}: from where the attack is aimed to the
     * look it is drawn in (null: the same).
     */
    public static HeldPose of(CombatState s, float partialTick, HeldPose rest, double reach, Matrix3d toView) {
        if (s == null || s.phase == Phase.IDLE) return null;
        HeldPose pose = of(s.phase, s.type, s.angle, s.phase == Phase.WINDUP ? drawn(s, partialTick) : s.progress(partialTick), rest, reach,
            s.impact == CombatState.IMPACT_NONE ? null : new Impact(s.impact, s.bounceAt, s.length, s.sinkHold));
        if (s.couched && s.type == AttackType.STAB && s.impact == CombatState.IMPACT_NONE) {
            // a couched lance: tucked under the arm and levelled, then brought back up to rest
            if (s.phase == Phase.RELEASE) {
                pose = new HeldPose(Swing.lance(s.angle, s.progress(partialTick), reach), new Vector3d(0, 1, 0), 0.6);
            } else if (s.phase == Phase.RECOVERY) {
                HeldPose end = new HeldPose(Swing.lance(s.angle, 1f, reach), new Vector3d(0, 1, 0), 0.6);
                pose = end.blend(rest, Swing.smooth(s.progress(partialTick)));
            }
        }
        return pose == null || toView == null || !(s.phase == Phase.WINDUP || s.phase == Phase.RELEASE) ? pose : pose.transform(toView);
    }

    /** Ticks the weapon takes to be drawn back; a longer wind-up (a slow fighter's) holds the drawn-back pose the rest. */
    public static final float DRAW = 8f;

    /**
     * The wind-up's progress as the pose uses it: drawn back at a natural speed over at most {@link #DRAW} ticks, then
     * held (the beat before the blow that a slow fighter's long wind-up gives you to read it).
     */
    public static float drawn(CombatState s, float partialTick) {
        float ticks = s.tick + partialTick;
        float draw = Math.max(1f, Math.min(s.length * 0.9f, DRAW));
        return Math.min(1f, ticks / draw) / 1.1f;
    }

    /** Held back past the natural draw: 0 until the weapon is drawn, then rising to 1 at the end of the wind-up. */
    public static float held(CombatState s, float partialTick) {
        if (s.phase != Phase.WINDUP) return 0f;
        float draw = Math.max(1f, Math.min(s.length * 0.9f, DRAW));
        float rest = s.length - draw;
        return rest < 1f ? 0f : Math.clamp((s.tick + partialTick - draw) / rest, 0f, 1f);
    }

    /** How far a blade held fast in the world can be turned from the view before it is dragged along (degrees). */
    static final float ANCHOR_YAW = 35f, ANCHOR_PITCH = 25f;

    /**
     * The pose, with a blade that is held fast (sunk into wood or a body, the hitstop in flesh, the moment it rests on
     * stone) kept where it is in the world: drawn at the aim it had when it met the thing, not at the view, so turning
     * moves the arms and not the blade, as far as {@link #ANCHOR_YAW} / {@link #ANCHOR_PITCH} from the view; then it
     * is pulled loose along the blade and comes back to the view. {@code viewYaw} / {@code viewPitch}: the look the pose
     * is drawn in; {@code mirror}: the pose's x is the view's -x (a left-handed first-person arm).
     */
    public static HeldPose anchored(CombatState s, float partialTick, HeldPose rest, double reach, Matrix3d toView, float viewYaw, float viewPitch,
                                    boolean mirror) {
        HeldPose pose = of(s, partialTick, rest, reach, toView);
        if (pose == null) return null;
        double a = anchorWeight(s, partialTick);
        if (a <= 0) return pose;
        HeldPose raw = of(s.phase, s.type, s.angle, s.progress(partialTick), rest, reach,
            s.impact == CombatState.IMPACT_NONE ? null : new Impact(s.impact, s.bounceAt, s.length, s.sinkHold));
        float dy = Math.clamp(net.minecraft.util.Mth.wrapDegrees(s.anchorYaw - viewYaw), -ANCHOR_YAW, ANCHOR_YAW);
        float dp = Math.clamp(s.anchorPitch - viewPitch, -ANCHOR_PITCH, ANCHOR_PITCH);
        Matrix3d m = between(viewYaw + dy, viewPitch + dp, viewYaw, viewPitch);
        if (mirror) {
            Matrix3d flip = new Matrix3d().scaling(-1, 1, 1);
            m = new Matrix3d(flip).mul(m).mul(flip);
        }
        return pose.blend(raw.transform(m), a);
    }

    /** 1 while the blade is held fast in the world, easing to 0 as it comes free. */
    public static double anchorWeight(CombatState s, float partialTick) {
        if (s.phase == Phase.RELEASE && s.hold > 0) return 1;
        if (s.phase != Phase.RECOVERY) return 0;
        float ticks = s.tick + partialTick;
        if (s.impact == CombatState.IMPACT_SINK) {
            float held = s.sinkHold + CombatState.PULL;
            return ticks < held ? 1 : 1 - Swing.smooth((ticks - held) / 3f);
        }
        if (s.impact == CombatState.IMPACT_BOUNCE) {
            return ticks < HOLD ? 1 : 1 - Swing.smooth((ticks - HOLD) / 4f);
        }
        return 0;
    }

    /**
     * How a recovery began: the blade met something {@code at} (0 to 1) of the way through the release and glanced off
     * or stuck ({@code kind}, CombatState.IMPACT_*); {@code length}: the recovery's ticks.
     */
    public record Impact(int kind, float at, int length, int hold) {
        public Impact(int kind, float at, int length) {
            this(kind, at, length, 3);
        }
    }

    /** {@code impact}: the recovery after the blade met a block or a target (null: a normal one). */
    public static HeldPose of(Phase phase, AttackType type, int angle, float p, HeldPose rest, double reach, Impact impact) {
        switch (phase) {
            case WINDUP -> {
                // drawn back and up to the start side, slowing into the cocked position
                double e = easeOutCubic(Math.min(1f, p * 1.1f));
                return rest.blend(cocked(type, angle, reach), e);
            }
            case RELEASE -> {
                return release(type, angle, p, reach);
            }
            case RECOVERY -> {
                if (impact != null) {
                    float ticks = p * Math.max(1, impact.length());
                    return impact.kind() == CombatState.IMPACT_SINK ? sunk(type, angle, ticks, impact, rest, reach)
                        : bounced(type, angle, ticks, impact, rest, reach);
                }
                HeldPose end;
                if (type == AttackType.STAB) {
                    end = release(type, angle, 1f, reach);
                } else {
                    Swing.Pose pose = Swing.arc(angle, Swing.followPhi(p), reach);
                    end = new HeldPose(pose, Swing.lead(type, angle, Swing.followPhi(p)), 0.3);
                }
                if (type == AttackType.STAB) {
                    // pulled straight back first (short, still pointing ahead), then turned back to rest: a long blade
                    // swinging up across the view looks wrong
                    HeldPose back = pulledBack(rest);
                    if (p < 0.45f) return end.blend(back, Swing.smooth((p - 0.1) / 0.35));
                    return back.blend(rest, Swing.smooth((p - 0.45) / 0.55));
                }
                // the swing's way back goes low, out of sight, instead of sweeping back across the view
                HeldPose low = new HeldPose(Swing.low(end.pose.length() * 0.85), new Vector3d(0, 0, 1), 0.3);
                if (p < 0.6f) return end.blend(low, Swing.smooth((p - 0.2) / 0.4));
                return low.blend(rest, Swing.smooth((p - 0.6) / 0.4));
            }
            case PARRY -> {
                // the blade across the body, point to the off side and raised, flat to the attacker
                double e = easeOutCubic(Math.min(1f, p * 3f));
                double len = rest.pose.length() * 1.15;
                Vector3d hand = new Vector3d(0.18, -0.30, 0.48);
                Vector3d tip = new Vector3d(-0.72, 0.42, 0.55).normalize().mul(len).add(hand);
                HeldPose guard = new HeldPose(Swing.Pose.between(hand, tip), new Vector3d(0, 0.4, 1).normalize(), 0.15);
                double out = Swing.smooth((p - 0.8) / 0.2);
                return rest.blend(guard, e * (1 - out));
            }
            case STAGGER -> {
                // knocked aside and up, then back
                double out = Math.sin(Math.min(1f, p) * Math.PI);
                Vector3d hand = new Vector3d(rest.pose.hand()).add(0.16, 0.12, -0.12);
                Vector3d dir = new Vector3d(rest.pose.dir()).add(0.7, 0.1, -0.2).normalize();
                HeldPose knocked = new HeldPose(new Swing.Pose(hand, dir, rest.pose.length()), rest.lead, rest.flat);
                return rest.blend(knocked, out);
            }
            case FEINT -> {
                return cocked(type, angle, reach).blend(rest, easeInOut(p));
            }
            default -> {
                return null;
            }
        }
    }

    /** Ticks the blade rests against what it hit before it moves away. */
    static final float HOLD = 2.5f;

    /**
     * Glancing off a block: the blade rests on the spot it hit for a moment, shivering, then is thrown back along the
     * way it came (a stab springs back towards its wind-up) and goes home to rest. {@code ticks} into the recovery.
     */
    static HeldPose bounced(AttackType type, int angle, float ticks, Impact impact, HeldPose rest, double reach) {
        HeldPose contact = release(type, angle, impact.at(), reach);
        HeldPose back = type == AttackType.STAB
            ? contact.blend(cocked(type, angle, reach), 0.55)
            : release(type, angle, Math.max(0f, impact.at() - 0.38f), reach).blend(cocked(type, angle, reach), 0.3);
        float recoil = 5f;
        if (ticks < HOLD) {
            // the impact shivers through the blade
            double shake = Math.sin(ticks / HOLD * Math.PI * 4) * (1 - ticks / HOLD) * 0.025;
            return contact.blend(back, Math.max(0, shake));
        }
        if (ticks < HOLD + recoil) return contact.blend(back, easeOutCubic((ticks - HOLD) / recoil));
        return home(type, back, rest, ticks - HOLD - recoil, impact.length() - HOLD - recoil);
    }

    /**
     * Stuck in a target or in wood: pushed in a little, held, worked loose back along the way it came, then home.
     */
    static HeldPose sunk(AttackType type, int angle, float ticks, Impact impact, HeldPose rest, double reach) {
        HeldPose contact = release(type, angle, impact.at(), reach);
        HeldPose deep = release(type, angle, Math.min(1f, impact.at() + 0.035f), reach);
        // worked loose straight back out along the blade, the way it went in
        double back = deep.pose.length() * 0.3;
        Vector3d hand = new Vector3d(deep.pose.dir()).mul(-back).add(deep.pose.hand());
        HeldPose out = new HeldPose(new Swing.Pose(hand, new Vector3d(deep.pose.dir()), deep.pose.length()), deep.lead, deep.flat);
        float hold = Math.max(1f, impact.hold()), pull = CombatState.PULL;
        if (ticks < 1f) return contact.blend(deep, easeOutCubic(ticks));
        if (ticks < hold) {
            // a little tug against what holds it
            double tug = Math.sin((ticks - 1f) / (hold - 1f) * Math.PI * 2) * 0.04;
            return deep.blend(out, Math.max(0, tug));
        }
        if (ticks < hold + pull) return deep.blend(out, easeInOut((ticks - hold) / pull));
        return home(type, out, rest, ticks - hold - pull, impact.length() - hold - pull);
    }

    /** The way home after an impact, by a short pose (pulled back for a stab, low for a swing), over {@code span} ticks. */
    private static HeldPose home(AttackType type, HeldPose from, HeldPose rest, float ticks, float span) {
        double q = Math.clamp(ticks / Math.max(1f, span), 0, 1);
        HeldPose via = type == AttackType.STAB ? pulledBack(rest)
            : new HeldPose(Swing.low(from.pose.length() * 0.85), new Vector3d(0, 0, 1), 0.3);
        if (q < 0.45) return from.blend(via, Swing.smooth(q / 0.45));
        return via.blend(rest, Swing.smooth((q - 0.45) / 0.55));
    }

    /** A stab drawn back in: the hand near the body, the blade its resting length, pointing ahead. */
    static HeldPose pulledBack(HeldPose rest) {
        double len = rest.pose.length();
        Vector3d hand = new Vector3d(0.20, -0.36, 0.42);
        Vector3d tip = new Vector3d(0.02, 0.10, 1).normalize().mul(len).add(hand);
        return new HeldPose(Swing.Pose.between(hand, tip), new Vector3d(0, 1, 0), 0.6);
    }

    public static HeldPose cocked(AttackType type, int angle, double reach) {
        return new HeldPose(Swing.cocked(type, angle, reach), Swing.lead(type, angle, Swing.cockedPhi()), type == AttackType.STAB ? 0.6 : 0.35);
    }

    public static HeldPose release(AttackType type, int angle, float p, double reach) {
        if (type == AttackType.STAB) return new HeldPose(Swing.release(type, angle, p, reach), new Vector3d(0, 1, 0), 0.6);
        // the edge turns from facing forward in the wind-up to leading along the arc (the wrist rolls into the cut)
        double phi = Swing.phi(p);
        Vector3d lead = Swing.lead(type, angle, phi);
        double roll = Swing.smooth(p / 0.3);
        Vector3d cockedLead = Swing.lead(type, angle, Swing.cockedPhi());
        lead = new Vector3d(cockedLead).lerp(lead, roll).normalize();
        return new HeldPose(Swing.release(type, angle, p, reach), lead, 0.35 - 0.1 * roll);
    }

    /** From one look (yaw, pitch) to another: turns a pose in the first one's space into the second one's. */
    public static Matrix3d between(float fromYaw, float fromPitch, float toYaw, float toPitch) {
        var a = Swing.basis(fromYaw, fromPitch);
        var b = Swing.basis(toYaw, toPitch);
        // columns: the from-space axes (right, up, forward) seen in the to-space
        Matrix3d m = new Matrix3d();
        for (int i = 0; i < 3; i++) {
            var axis = a[i == 0 ? 1 : i == 1 ? 2 : 0];
            Vector3d v = Swing.fromWorld(b, axis);
            m.setColumn(i, v);
        }
        return m;
    }

    static double easeOutCubic(double t) {
        double u = 1 - Math.clamp(t, 0, 1);
        return 1 - u * u * u;
    }

    static double easeInOut(double t) {
        t = Math.clamp(t, 0, 1);
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }
}
