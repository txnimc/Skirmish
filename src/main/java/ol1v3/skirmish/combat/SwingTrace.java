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
        // a couched lance held out still sweeps through what the charge carries it into
        if (to <= from && !s.held()) return;
        Vec3 eye = attacker.getEyePosition();
        float reach = weapon.reach();
        boolean debug = SkirmishConfig.common().debugTrace.get();
        boolean bounce = SkirmishConfig.common().bounceOffBlocks.get();
        boolean ignoreFloor = Bounce.ignoresFloor(s.type, s.aimPitch);
        boolean sinks = weapon.stopsOnHit();
        // a player hits what their screen showed: the targets where they were a ping ago
        int rewind = LagCompensation.rewindTicks(attacker);
        List<Entity> candidates = level.getEntities(attacker, attacker.getBoundingBox().inflate(reach + 2.0 + rewind * 0.7), e -> canBeHit(attacker, e, s));
        java.util.Map<Entity, Vec3> shifts = new java.util.HashMap<>();
        for (Entity e : candidates) shifts.put(e, LagCompensation.shift(e, rewind));

        Focus focus = attacker instanceof net.minecraft.world.entity.player.Player ? Focus.of(attacker, s, eye, reach, candidates, ignoreFloor) : null;
        List<Contact> hits = new ArrayList<>();
        BlockHitResult wall = null;
        float wallAt = 0f;
        float wallYaw = s.aimYaw, wallPitch = s.aimPitch;
        Vector3d lastTip = null;
        Vec3 lastTipWorld = null;
        float lastT = from;
        for (int k = 0; k <= STEPS; k++) {
            float f = k / (float) STEPS;
            float t = from + (to - from) * f;
            // the aim moves through the tick with the (turn capped) look
            float stepYaw = TurnCap.yaw(s, f), stepPitch = TurnCap.pitch(s, f);
            Vec3[] basis = Swing.basis(stepYaw, stepPitch);
            Swing.Pose pose = s.couched ? Swing.lance(s.angle, t, reach) : Swing.release(s.type, s.angle, t, reach);
            Vector3d aEye = blade(pose, weapon), bEye = pose.tip();
            Vec3 a = Swing.toWorld(eye, basis, aEye);
            Vec3 b = Swing.toWorld(eye, basis, bEye);
            Vec3 end = b;
            if (bounce) {
                // the blade itself, then the tip's path since the last step (a thin wall between two steps); only
                // where the blade is in front of the body, so tunnels leave room to swing
                BlockHitResult w = Bounce.clipInRoom(level, attacker, eye, basis, aEye, bEye, ignoreFloor);
                if (w != null && focus != null && !focus.stops(w, t, eye)) w = null;
                if (w != null) {
                    end = w.getLocation();
                    // where it touched, found with this step's aim (a fast turn can't carry the blade on past it)
                    wallAt = k == 0 ? t : touch(attacker, s, weapon, eye, basis, lastT, t, ignoreFloor);
                } else if (lastTip != null) {
                    w = Bounce.clipInRoom(level, attacker, eye, basis, lastTip, bEye, ignoreFloor);
                    if (w != null && focus != null && !focus.stops(w, t, eye)) w = null;
                    wallAt = t;
                }
                // the block the crosshair is on: the blade meets it where the crosshair is, as it passes that point
                if (w == null && focus != null && focus.block != null && passes(a, b, lastTipWorld, focus.block.getLocation())) {
                    w = focus.block;
                    end = w.getLocation();
                    wallAt = t;
                }
                if (w != null) {
                    wall = w;
                    wallYaw = stepYaw;
                    wallPitch = stepPitch;
                }
            }
            if (debug && k % 2 == 0) drawSegment(level, a, end);
            Vec3 cut = lastTipWorld != null && b.distanceToSqr(lastTipWorld) > 1.0E-8 ? b.subtract(lastTipWorld).normalize()
                : b.subtract(a).normalize();
            for (Entity e : candidates) {
                if (s.hit.contains(e.getId()) || hits.stream().anyMatch(h -> h.entity == e)) continue;
                Vec3 shift = shifts.get(e);
                AABB box = hitBox(e).move(shift);
                Vec3 point = box.contains(a) ? a : box.clip(a, end).orElse(null);
                if (point == null) continue;
                if (blocked(attacker, eye, point, e, shift)) continue;
                Vec3 exit = box.contains(end) ? end : box.clip(end, a).orElse(point);
                if (shift != Vec3.ZERO) {
                    LagCompensation.last = String.format(java.util.Locale.ROOT, "%s traced %d ticks back (%.2f blocks)", e.getType().toShortString(), rewind, shift.length());
                }
                // found where the target was; the blow lands on the body where it is now
                hits.add(new Contact(e, point.subtract(shift), core(e, a.subtract(shift), end.subtract(shift), point.lerp(exit, 0.5).subtract(shift)),
                    s.type == AttackType.STAB ? b.subtract(a).normalize() : cut, eye.distanceTo(point), k, t));
            }
            lastTip = bEye;
            lastTipWorld = b;
            lastT = t;
            // an axe or a mace stops in the first thing it hits
            if (wall != null || (sinks && !hits.isEmpty())) break;
        }
        if (attacker instanceof net.minecraft.world.entity.player.Player) {
            // for the playtests: what each traced tick of a player's swing met
            String note = String.format(java.util.Locale.ROOT, "[%s %.2f-%.2f aim %.0f/%.0f cand %d%s%s]", s.type, from, to, s.aimYaw, s.aimPitch,
                candidates.size(), wall != null ? " wall " + level.getBlockState(wall.getBlockPos()).getBlock().getName().getString() + "@" + wall.getBlockPos().toShortString() : "",
                hits.isEmpty() ? "" : " hit " + hits.get(0).entity.getType().toShortString());
            lastNotes = (s.tick == 0 && s.phase == Phase.RELEASE ? "" : lastNotes) + note;
            if (lastNotes.length() > 1200) lastNotes = lastNotes.substring(lastNotes.length() - 1200);
        }
        hits.sort(Comparator.comparingInt(Contact::step).thenComparingDouble(Contact::distance));
        if (sinks && hits.size() > 1) hits.subList(1, hits.size()).clear();
        if (sinks && !hits.isEmpty()) wall = null; // stopped in the target before the wall
        boolean landed = false;
        for (Contact hit : hits) {
            s.hit.add(hit.entity.getId());
            // the blade is held where it met the body (the flesh hitstop, an axe stuck in it)
            float hf = hit.step / (float) STEPS;
            s.anchorYaw = TurnCap.yaw(s, hf);
            s.anchorPitch = TurnCap.pitch(s, hf);
            boolean lance = s.couched && s.couch > 0;
            Strikes.Outcome outcome = Strikes.land(attacker, s, weapon, hit);
            if (lance && outcome != Strikes.Outcome.MISSED) Mounted.lanced(attacker, s, hit.entity);
            if (outcome == Strikes.Outcome.STOPPED) return;
            landed |= outcome == Strikes.Outcome.HIT;
        }
        if (s.phase != Phase.RELEASE) return;
        if (sinks && !hits.isEmpty()) {
            // stuck in the target for a moment, then pulled out
            s.sinkHold = 3;
            s.impact(CombatState.IMPACT_SINK, hits.get(0).t, 3, false);
            s.sinks++;
            ServerCombat.broadcast(attacker, s, true);
        } else if (wall != null) {
            BlockState state = level.getBlockState(wall.getBlockPos());
            if (!s.hit.isEmpty()) {
                // it cut through something and then met the wall: the target took the blow, no clang
                s.anchor(wallYaw, wallPitch, 3);
                s.impact(CombatState.IMPACT_SINK, wallAt, 0, false);
                ServerCombat.broadcast(attacker, s, true);
            } else if (Bounce.sinksInto(state)) {
                s.anchor(wallYaw, wallPitch, 3);
                Impacts.bite(attacker, s, wall, state, wallAt, cutAt(s, weapon, wallYaw, wallPitch, wallAt));
            } else {
                s.anchorYaw = wallYaw;
                s.anchorPitch = wallPitch;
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
    private static float touch(LivingEntity attacker, CombatState s, WeaponClass weapon, Vec3 eye, Vec3[] basis, float t0, float t1, boolean ignoreFloor) {
        for (int i = 0; i < 5; i++) {
            float m = (t0 + t1) / 2;
            Swing.Pose pose = s.couched ? Swing.lance(s.angle, m, weapon.reach()) : Swing.release(s.type, s.angle, m, weapon.reach());
            if (Bounce.clipInRoom(attacker.level(), attacker, eye, basis, blade(pose, weapon), pose.tip(), ignoreFloor) != null) t1 = m;
            else t0 = m;
        }
        return t1;
    }

    /** The way the blade's tip moves at {@code t} of the release (world space; for a stab, along the blade). */
    static Vec3 cutAt(CombatState s, WeaponClass weapon, float yaw, float pitch, float t) {
        Vec3[] basis = Swing.basis(yaw, pitch);
        Vec3 origin = Vec3.ZERO;
        Swing.Pose now = Swing.release(s.type, s.angle, t, weapon.reach());
        if (s.type == AttackType.STAB) return Swing.toWorld(origin, basis, now.dir()).normalize();
        Swing.Pose before = Swing.release(s.type, s.angle, Math.max(0f, t - 0.06f), weapon.reach());
        Vec3 d = Swing.toWorld(origin, basis, now.tip()).subtract(Swing.toWorld(origin, basis, before.tip()));
        return d.lengthSqr() > 1.0E-8 ? d.normalize() : Swing.toWorld(origin, basis, now.dir()).normalize();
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
    /** For the playtests: the traced ticks of the last player swing. */
    public static String lastNotes = "";

    static boolean canBeHit(LivingEntity attacker, Entity e, CombatState s) {
        if (!e.isAlive() || !e.isPickable() || !e.isAttackable() || e.isSpectator()) return false;
        if (e == attacker.getVehicle() || attacker.isPassengerOfSameVehicle(e) || attacker.isAlliedTo(e)) return false;
        if (e instanceof OwnableEntity pet && pet.getOwner() == attacker) return false;
        if (e instanceof ArmorStand stand && stand.isMarker()) return false;
        if (attacker instanceof Enemy && e instanceof Enemy && !(attacker instanceof net.minecraft.world.entity.Mob m && m.getTarget() == e)) return false;
        return !s.hit.contains(e.getId());
    }

    /**
     * What a player's crosshair is on when the swing is traced (the look ray within reach): a target, or a block. It
     * makes walls forgiving: with a target in the crosshair only a block genuinely between the blade and the target,
     * met in the middle of the cut, stops the swing; with a block in the crosshair the swing meets that block, at the
     * crosshair, and no other. With neither, every block in front stops it (the room rule).
     */
    record Focus(Vec3 target, BlockHitResult block) {
        /** How far apart (degrees, seen from the eye) a wall and the target can be for the wall to stop the blade. */
        static final double BETWEEN = 6;

        static Focus of(LivingEntity attacker, CombatState s, Vec3 eye, float reach, List<Entity> candidates, boolean ignoreFloor) {
            Vec3 look = Vec3.directionFromRotation(s.aimPitch, s.aimYaw);
            Vec3 far = eye.add(look.scale(reach));
            Vec3 best = null;
            double bestD = Double.MAX_VALUE;
            for (Entity e : candidates) {
                Vec3 p = hitBox(e).clip(eye, far).orElse(null);
                if (p == null) continue;
                double d = p.distanceToSqr(eye);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            BlockHitResult block = Bounce.clip(attacker.level(), attacker, eye, far, ignoreFloor);
            if (best != null && (block == null || block.getLocation().distanceToSqr(eye) > bestD)) {
                return new Focus(best, null);
            }
            return block != null ? new Focus(null, block) : null;
        }

        /** Whether a block the blade met at {@code t} of the release stops it. */
        boolean stops(BlockHitResult w, float t, Vec3 eye) {
            if (block != null) {
                // that block, or the one above or below it (a trunk, a wall: the blade can meet it a little higher or
                // lower than the crosshair, aiming up or down)
                net.minecraft.core.BlockPos p = w.getBlockPos(), f = block.getBlockPos();
                return p.getX() == f.getX() && p.getZ() == f.getZ() && Math.abs(p.getY() - f.getY()) <= 1;
            }
            Vec3 toWall = w.getLocation().subtract(eye), toTarget = target.subtract(eye);
            double cos = toWall.normalize().dot(toTarget.normalize());
            boolean between = cos >= Math.cos(Math.toRadians(BETWEEN)) && toWall.length() <= toTarget.length() + 0.5;
            return between && t >= 0.25f && t <= 0.85f;
        }
    }

    /** Whether the blade (a to b), or the tip's path since the last step, passes the point. */
    private static boolean passes(Vec3 a, Vec3 b, Vec3 lastTip, Vec3 p) {
        if (distanceToSegment(p, a, b) <= 0.3) return true;
        return lastTip != null && distanceToSegment(p, lastTip, b) <= 0.3;
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len = ab.lengthSqr();
        double t = len < 1.0E-9 ? 0 : Math.clamp(p.subtract(a).dot(ab) / len, 0, 1);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private static boolean blocked(Entity attacker, Vec3 eye, Vec3 point, Entity target, Vec3 shift) {
        // the same blocks a blade bounces off (leaves and the like don't hide a target); aimed a little into the target,
        // since the edge of its (grown) hit box can be inside the floor it stands on
        Vec3 inner = point.lerp(target.getBoundingBox().getCenter().add(shift), 0.35);
        return Bounce.clip(attacker.level(), attacker, eye, inner, false) != null;
    }
}
