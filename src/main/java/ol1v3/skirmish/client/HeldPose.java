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
        HeldPose pose = of(s.phase, s.type, s.angle, s.progress(partialTick), rest, reach, s.bounced ? s.bounceAt : -1f);
        return pose == null || toView == null || !(s.phase == Phase.WINDUP || s.phase == Phase.RELEASE) ? pose : pose.transform(toView);
    }

    /** {@code bounceAt}: a recovery after the blade glanced off a block at that point of the release (negative: none). */
    public static HeldPose of(Phase phase, AttackType type, int angle, float p, HeldPose rest, double reach, float bounceAt) {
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
                if (bounceAt >= 0) return bounced(type, angle, p, bounceAt, rest, reach);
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

    /**
     * Glancing off a block: a fast kick back along the way the blade came (a stab springs back towards its wind-up),
     * a short shudder, then the long way home to rest.
     */
    static HeldPose bounced(AttackType type, int angle, float p, float at, HeldPose rest, double reach) {
        HeldPose contact = release(type, angle, at, reach);
        HeldPose back = type == AttackType.STAB
            ? contact.blend(cocked(type, angle, reach), 0.5)
            : release(type, angle, Math.max(0f, at - 0.32f), reach).blend(cocked(type, angle, reach), 0.25);
        if (p < 0.18f) return contact.blend(back, easeOutCubic(p / 0.18f));
        if (p < 0.34f) {
            // the weapon shudders from the impact
            double q = (p - 0.18f) / 0.16f;
            double shake = Math.sin(q * Math.PI * 3) * (1 - q) * 0.12;
            return back.blend(contact, Math.max(0, shake));
        }
        // home by way of a short pose (pulled back for a stab, low for a swing), as in a normal recovery
        HeldPose via = type == AttackType.STAB ? pulledBack(rest)
            : new HeldPose(Swing.low(back.pose.length() * 0.85), new Vector3d(0, 0, 1), 0.3);
        if (p < 0.62f) return back.blend(via, Swing.smooth((p - 0.34f) / 0.28f));
        return via.blend(rest, Swing.smooth((p - 0.62f) / 0.38f));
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
