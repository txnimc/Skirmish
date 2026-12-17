package ol1v3.skirmish.combat;

import java.util.List;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Kicks and shield bashes: the answer to someone hiding behind a guard. A kick (with the shield up: a bash) lands a
 * few ticks after the key; whoever is in front, close, takes a shove, a bit of damage and a loss of stamina, and a
 * raised shield or a parry breaks under it; a wind-up is knocked out of them. It can't be parried or blocked; step
 * back or dodge.
 */
public final class Kicks {
    /** When the foot (or the shield's face) lands, and how long the whole move takes. */
    public static final int KICK_HIT = 5, KICK_LENGTH = 13, BASH_HIT = 4, BASH_LENGTH = 12;
    private static final double KICK_REACH = 1.55, BASH_REACH = 1.35;

    private Kicks() {
    }

    public static int hitTick(boolean bash) {
        return bash ? BASH_HIT : KICK_HIT;
    }

    public static int length(boolean bash) {
        return bash ? BASH_LENGTH : KICK_LENGTH;
    }

    /** Whether the entity may kick now: not mid-swing, not staggered, enough stamina. */
    public static boolean canKick(LivingEntity entity, CombatState s) {
        if (s.kick >= 0 || s.exhausted) return false;
        return switch (s.phase) {
            case IDLE -> true;
            case RECOVERY -> s.tick >= s.length / 2;
            case PARRY -> s.riposteTicks > 0;
            default -> false;
        };
    }

    /** Starts a kick, or a bash when the shield is up. False when it can't. */
    public static boolean start(LivingEntity entity, CombatState s) {
        s.ensureStamina();
        if (!canKick(entity, s)) return false;
        boolean bash = Shields.raising(entity) && s.shieldDown <= 0;
        SkirmishConfig.Common config = SkirmishConfig.common();
        float cost = (bash ? config.bashCost : config.kickCost).get().floatValue();
        if (s.stamina <= 0f) return false;
        if (!(entity instanceof Player p && p.isCreative())) s.spend(cost);
        if (s.phase != Phase.IDLE) s.reset();
        s.kick = 0;
        s.bash = bash;
        if (bash) Shields.bashes++;
        else Shields.kicks++;
        ServerCombat.play(entity, ModSounds.KICK, 0.7f, bash ? 0.8f : 1f);
        Network.toTrackingAndSelf(entity, new Payloads.Move(entity.getId(), bash ? Payloads.Move.BASH : Payloads.Move.KICK));
        return true;
    }

    /** The client's copy of a kick runs on its own (for prediction and the animation). */
    public static void clientTick(CombatState s) {
        if (s.kick < 0) return;
        if (++s.kick >= length(s.bash)) {
            s.kick = -1;
            s.bash = false;
        }
    }

    /** Every server tick of an entity that is kicking. */
    public static void tick(LivingEntity entity, CombatState s) {
        if (s.kick < 0) return;
        s.kick++;
        if (s.kick == hitTick(s.bash) && entity.level() instanceof ServerLevel level) land(entity, s, level);
        if (s.kick >= length(s.bash)) {
            s.kick = -1;
            s.bash = false;
        }
    }

    /** Where the kick goes: a player's look; a mob kicks at its target (its head may be turned mid-step). */
    private static float facing(LivingEntity kicker) {
        if (kicker instanceof Mob mob && mob.getTarget() != null) {
            Vec3 to = mob.getTarget().position().subtract(mob.position());
            return (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        }
        return kicker.getYHeadRot();
    }

    private static void land(LivingEntity kicker, CombatState s, ServerLevel level) {
        double reach = s.bash ? BASH_REACH : KICK_REACH;
        float facing = facing(kicker);
        Vec3 look = Vec3.directionFromRotation(0, facing);
        AABB area = kicker.getBoundingBox().expandTowards(look.scale(reach + 0.6)).inflate(0.6, 0.2, 0.6);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, area, e -> e != kicker && e.isAlive() && !e.isSpectator() && e.isPickable());
        LivingEntity target = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : near) {
            Vec3 to = e.position().subtract(kicker.position());
            double flat = Math.sqrt(to.x * to.x + to.z * to.z) - e.getBbWidth() * 0.5;
            if (flat > reach || Math.abs(to.y) > 1.2) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            if (Math.abs(Mth.wrapDegrees(yaw - facing)) > 55f) continue;
            if (flat < best) {
                best = flat;
                target = e;
            }
        }
        if (target == null) {
            Shields.lastKick = "missed: " + near.size() + " near, facing " + Math.round(facing);
            for (LivingEntity e : near) {
                Vec3 to = e.position().subtract(kicker.position());
                Shields.lastKick += String.format(java.util.Locale.ROOT, " [%s flat %.2f dy %.2f yaw %.0f]", e.getType().toShortString(),
                    Math.sqrt(to.x * to.x + to.z * to.z) - e.getBbWidth() * 0.5, to.y, Math.toDegrees(Math.atan2(-to.x, to.z)));
            }
            return;
        }
        Shields.lastKick = "landed on " + target.getType().toShortString();
        Shields.kickHits++;
        SkirmishConfig.Common config = SkirmishConfig.common();
        CombatState ts = CombatHolder.of(target);
        ts.ensureStamina();
        boolean guarded = Shields.raising(target) || ts.phase == Phase.PARRY;
        if (Shields.raising(target)) Shields.breakGuard(target, ts, level, s.bash ? 10 : 0);
        if (ts.phase == Phase.PARRY || (ts.phase == Phase.WINDUP && !ts.riposte) || ts.phase == Phase.FEINT) {
            ts.stagger(target instanceof Player ? (guarded ? 10 : 6) : (guarded ? 22 : 14));
            ServerCombat.broadcast(target, ts, true);
        } else if (guarded) {
            ServerCombat.broadcast(target, ts, true);
        } else if (target instanceof Mob && ts.phase == Phase.IDLE) {
            ts.stagger(8);
            ServerCombat.broadcast(target, ts, true);
        }
        if (!(target instanceof Player p && p.isCreative())) ts.spend(config.kickDrain.get().floatValue());
        Vec3 push = target.position().subtract(kicker.position()).multiply(1, 0, 1);
        if (push.lengthSqr() < 1.0E-6) push = Vec3.directionFromRotation(0, facing);
        push = push.normalize();
        float damage = s.bash ? 2f : 1f;
        var source = kicker instanceof Player player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(kicker);
        // through a raised shield? it was broken above, so vanilla's blocking doesn't take it
        target.hurtServer(level, source, damage);
        target.knockback(s.bash ? 0.85 : 0.65, -push.x, -push.z, source, damage);
        if (target instanceof Mob mob) mob.getNavigation().stop();
        Vec3 at = target.getEyePosition().add(kicker.getEyePosition()).scale(0.5).add(0, -0.4, 0);
        level.playSound(null, at.x, at.y, at.z, s.bash ? ModSounds.SHIELD_BASH : ModSounds.KICK_HIT, kicker.getSoundSource(), 1f,
            0.85f + level.getRandom().nextFloat() * 0.25f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.2);
    }
}
