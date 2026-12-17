package ol1v3.skirmish.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Traces one tick of a release along the {@link Swing} model (6 steps), for players and armed mobs alike: what the
 * blade passes through, in order, and the first solid block it meets. Hits go to {@link Strikes}; blocks make it glance
 * off or bite in ({@link Impacts}).
 */
public final class SwingTrace {
    private static final int STEPS = 6;

    private SwingTrace() {
    }

    /**
     * A target the blade passed through this tick: {@code point} where it went in, {@code core} the middle of the part
     * of the blade inside the target (which decides the body part: a sweeping blade always enters at the side).
     */
    public record Contact(Entity entity, Vec3 point, Vec3 core, Vec3 cut, double distance, int step, float t) {
    }

    public static void trace(LivingEntity attacker, CombatState s) {
        WeaponClass weapon = s.weapon;
        if (weapon == null || s.length <= 0 || !(attacker.level() instanceof ServerLevel level)) return;
        float from = s.lastTraced;
        float to = Math.min(1f, (s.tick + 1f) / s.length);
        s.lastTraced = to;
        if (to <= from) return;
        Vec3 eye = attacker.getEyePosition();
        float reach = weapon.reach();
        boolean debug = SkirmishConfig.common().debugTrace.get();
        boolean bounce = SkirmishConfig.common().bounceOffBlocks.get();
        boolean ignoreFloor = Bounce.ignoresFloor(s.type, s.aimPitch);
        boolean sinks = weapon.stopsOnHit();
        List<Entity> candidates = level.getEntities(attacker, attacker.getBoundingBox().inflate(reach + 2.0), e -> canBeHit(attacker, e, s));

        List<Contact> hits = new ArrayList<>();
        BlockHitResult wall = null;
        float wallAt = 0f;
        Vector3d lastTip = null;
        Vec3 lastTipWorld = null;
        float lastT = from;
        for (int k = 0; k <= STEPS; k++) {
            float f = k / (float) STEPS;
            float t = from + (to - from) * f;
            // the aim moves through the tick with the (turn capped) look
            Vec3[] basis = Swing.basis(TurnCap.yaw(s, f), TurnCap.pitch(s, f));
            Swing.Pose pose = Swing.release(s.type, s.angle, t, reach);
            Vector3d aEye = blade(pose, weapon), bEye = pose.tip();
            Vec3 a = Swing.toWorld(eye, basis, aEye);
            Vec3 b = Swing.toWorld(eye, basis, bEye);
            Vec3 end = b;
            if (bounce) {
                // the blade itself, then the tip's path since the last step (a thin wall between two steps); only
                // where the blade is in front of the body, so tunnels leave room to swing
                BlockHitResult w = Bounce.clipInRoom(level, attacker, eye, basis, aEye, bEye, ignoreFloor);
                if (w != null) {
                    end = w.getLocation();
                    wallAt = k == 0 ? t : touch(attacker, s, weapon, eye, lastT, t, ignoreFloor);
                } else if (lastTip != null) {
                    w = Bounce.clipInRoom(level, attacker, eye, basis, lastTip, bEye, ignoreFloor);
                    wallAt = t;
                }
                if (w != null) wall = w;
            }
            if (debug && k % 2 == 0) drawSegment(level, a, end);
            Vec3 cut = lastTipWorld != null && b.distanceToSqr(lastTipWorld) > 1.0E-8 ? b.subtract(lastTipWorld).normalize()
                : b.subtract(a).normalize();
            for (Entity e : candidates) {
                if (s.hit.contains(e.getId()) || hits.stream().anyMatch(h -> h.entity == e)) continue;
                AABB box = hitBox(e);
                Vec3 point = box.contains(a) ? a : box.clip(a, end).orElse(null);
                if (point == null) continue;
                if (blocked(attacker, eye, point, e)) continue;
                Vec3 exit = box.contains(end) ? end : box.clip(end, a).orElse(point);
                hits.add(new Contact(e, point, core(e, a, end, point.lerp(exit, 0.5)), s.type == AttackType.STAB ? b.subtract(a).normalize() : cut, eye.distanceTo(point), k, t));
            }
            lastTip = bEye;
            lastTipWorld = b;
            lastT = t;
            // an axe or a mace stops in the first thing it hits
            if (wall != null || (sinks && !hits.isEmpty())) break;
        }
        hits.sort(Comparator.comparingInt(Contact::step).thenComparingDouble(Contact::distance));
        if (sinks && hits.size() > 1) hits.subList(1, hits.size()).clear();
        if (sinks && !hits.isEmpty()) wall = null; // stopped in the target before the wall
        boolean landed = false;
        for (Contact hit : hits) {
            s.hit.add(hit.entity.getId());
            Strikes.Outcome outcome = Strikes.land(attacker, s, weapon, hit);
            if (outcome == Strikes.Outcome.STOPPED) return;
            landed |= outcome == Strikes.Outcome.HIT;
        }
        if (s.phase != Phase.RELEASE) return;
        if (sinks && !hits.isEmpty()) {
            // stuck in the target for a moment, then pulled out
            s.impact(CombatState.IMPACT_SINK, hits.get(0).t, 3, false);
            s.sinks++;
            ServerCombat.broadcast(attacker, s, true);
        } else if (wall != null) {
            BlockState state = level.getBlockState(wall.getBlockPos());
            if (!s.hit.isEmpty()) {
                // it cut through something and then met the wall: the target took the blow, no clang
                s.impact(CombatState.IMPACT_SINK, wallAt, 0, false);
                ServerCombat.broadcast(attacker, s, true);
            } else if (Bounce.sinksInto(state)) {
                Impacts.bite(attacker, s, wall, state, wallAt);
            } else {
                Impacts.glance(attacker, s, wall, state, wallAt);
            }
        } else if (landed && s.hold > 0) {
            ServerCombat.broadcast(attacker, s, true);
        }
    }

    /**
     * Where a blow counts as landing for the body part: the blade's line where it passes nearest the body's middle (a
     * sweeping blade enters at the side, but cuts at the height it crosses the body), halfway towards the middle of the
     * part of the blade inside the box (so a blade that only clips the edge takes an arm).
     */
    static Vec3 core(Entity e, Vec3 a, Vec3 b, Vec3 inBox) {
        AABB box = e.getBoundingBox();
        Vec3 axis = box.getCenter();
        Vec3 ab = b.subtract(a);
        double lenSq = ab.x * ab.x + ab.z * ab.z;
        double t = lenSq < 1.0E-8 ? 0 : Math.clamp(((axis.x - a.x) * ab.x + (axis.z - a.z) * ab.z) / lenSq, 0, 1);
        Vec3 nearest = a.add(ab.scale(t));
        double y = Math.clamp(nearest.y, box.minY, box.maxY);
        Vec3 mid = new Vec3(nearest.x, y, nearest.z).lerp(new Vec3(inBox.x, y, inBox.z), 0.5);
        return mid;
    }

    /** A little bigger than the hit box, and never smaller than a chicken can be hit (small animals, babies). */
    static AABB hitBox(Entity e) {
        AABB box = e.getBoundingBox().inflate(e.getPickRadius() + 0.1);
        double grow = Math.max(0, 0.22 - box.getXsize() / 2), up = Math.max(0, 0.45 - box.getYsize());
        return grow > 0 || up > 0 ? new AABB(box.minX - grow, box.minY, box.minZ - grow, box.maxX + grow, box.maxY + up, box.maxZ + grow) : box;
    }

    /**
     * Where between two release points the blade first touches a block (so the bounce is drawn touching it): a few
     * halvings between {@code t0} (clear) and {@code t1} (in the block).
     */
    private static float touch(LivingEntity attacker, CombatState s, WeaponClass weapon, Vec3 eye, float t0, float t1, boolean ignoreFloor) {
        Vec3[] basis = Swing.basis(s.aimYaw, s.aimPitch);
        for (int i = 0; i < 5; i++) {
            float m = (t0 + t1) / 2;
            Swing.Pose pose = Swing.release(s.type, s.angle, m, weapon.reach());
            if (Bounce.clipInRoom(attacker.level(), attacker, eye, basis, blade(pose, weapon), pose.tip(), ignoreFloor) != null) t1 = m;
            else t0 = m;
        }
        return t1;
    }

    /** The start of the part of the weapon that hits (the grip and the arm don't). */
    static Vector3d blade(Swing.Pose pose, WeaponClass weapon) {
        double along = Math.clamp(pose.length() - (weapon.reach() - weapon.bladeStart()), Swing.GRIP, pose.length());
        return new Vector3d(pose.dir()).mul(along).add(pose.hand());
    }

    private static void drawSegment(ServerLevel level, Vec3 a, Vec3 b) {
        int n = (int) Math.ceil(a.distanceTo(b) / 0.2);
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, i / (double) Math.max(1, n));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    /**
     * What a swing can hit. Monsters don't cut each other down (their swings pass through other monsters; their AI
     * also keeps them from swinging through allies); everyone else can be hit by anyone.
     */
    static boolean canBeHit(LivingEntity attacker, Entity e, CombatState s) {
        if (!e.isAlive() || !e.isPickable() || !e.isAttackable() || e.isSpectator()) return false;
        if (e == attacker.getVehicle() || attacker.isPassengerOfSameVehicle(e) || attacker.isAlliedTo(e)) return false;
        if (e instanceof OwnableEntity pet && pet.getOwner() == attacker) return false;
        if (e instanceof ArmorStand stand && stand.isMarker()) return false;
        if (attacker instanceof Enemy && e instanceof Enemy && !(attacker instanceof net.minecraft.world.entity.Mob m && m.getTarget() == e)) return false;
        return !s.hit.contains(e.getId());
    }

    private static boolean blocked(Entity attacker, Vec3 eye, Vec3 point, Entity target) {
        // the same blocks a blade bounces off (leaves and the like don't hide a target); aimed a little into the target,
        // since the edge of its (grown) hit box can be inside the floor it stands on
        Vec3 inner = point.lerp(target.getBoundingBox().getCenter(), 0.35);
        return Bounce.clip(attacker.level(), attacker, eye, inner, false) != null;
    }
}
