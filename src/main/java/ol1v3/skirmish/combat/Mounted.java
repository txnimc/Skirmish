package ol1v3.skirmish.combat;

import java.util.Locale;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Fighting from the saddle. A blow carries the mount's speed: the closing speed between rider and target (blocks a
 * second) adds to the damage. A polearm stabbed at a gallop is couched: it stays out at full reach while the mount keeps
 * up the charge, and rides into the first thing in its line with the whole charge behind it, throwing riders out of the
 * saddle.
 */
public final class Mounted {
    /** Playtest counters. */
    public static int lanceHits, dismounts, couches;
    public static String last = "";
    /** The momentum multiplier of the last blow that landed (1 on foot). */
    public static float lastBonus = 1f;

    private Mounted() {
    }

    public static void resetStats() {
        lanceHits = dismounts = couches = 0;
        last = "";
    }

    public static String describe() {
        return String.format(Locale.ROOT, "momentum x%.2f, ", lastBonus) + "couches " + couches + " lance hits " + lanceHits + " dismounts " + dismounts + ": " + last;
    }

    /** Riding something alive (a horse, a camel, a pig, a strider), not a boat or a minecart. */
    public static boolean riding(Entity e) {
        return e.isPassenger() && e.getVehicle() instanceof LivingEntity;
    }

    /** How fast it moves, blocks a second (a rider: the mount's speed). */
    public static Vec3 velocity(Entity e) {
        return e.getKnownSpeed().scale(20.0);
    }

    /** How fast the attacker closes on the target, along the line between them (blocks a second, never below 0). */
    public static double closing(LivingEntity attacker, Entity target) {
        Vec3 d = target.getBoundingBox().getCenter().subtract(attacker.position());
        Vec3 flat = new Vec3(d.x, 0, d.z);
        if (flat.lengthSqr() < 1.0E-6) return 0;
        flat = flat.normalize();
        return Math.max(0, velocity(attacker).dot(flat) - velocity(target).dot(flat));
    }

    /** The damage multiplier a blow from the saddle gets (1 on foot). */
    public static float bonus(LivingEntity attacker, Entity target, boolean lance) {
        var cfg = SkirmishConfig.common();
        if (!cfg.mounted.get() || !riding(attacker)) return 1f;
        float per = (lance ? cfg.lanceDamage : cfg.mountedDamage).get().floatValue();
        float max = (lance ? cfg.lanceMax : cfg.mountedMax).get().floatValue();
        return 1f + (float) Math.min(Math.max(0f, max - 1f), closing(attacker, target) * per);
    }

    /** A weapon that can be couched: a polearm that stabs. */
    public static boolean lance(WeaponClass weapon) {
        return weapon != null && weapon.canStab() && weapon.grip() == WeaponClass.Grip.POLEARM;
    }

    private static boolean galloping(Entity e, float factor) {
        return velocity(e).horizontalDistance() >= SkirmishConfig.common().lanceSpeed.get() * factor;
    }

    /**
     * Before the state ticks, on the server and on every client: couches a stab made at a gallop when its release
     * reaches full reach, and lowers the lance when the charge is spent.
     */
    public static void tick(LivingEntity e, CombatState s) {
        if (s.type != AttackType.STAB || s.phase == Phase.IDLE || s.phase == Phase.WINDUP) {
            s.couch = 0;
            s.couched = false;
            return;
        }
        if (s.phase != Phase.RELEASE) {
            // the recovery brings a couched lance back up from the hip
            s.couch = 0;
            return;
        }
        if (!s.couched) {
            if (SkirmishConfig.common().lancing.get() && riding(e) && lance(s.weapon) && galloping(e, 1f)) {
                s.couch = SkirmishConfig.common().lanceTicks.get();
                s.couched = true;
                if (!e.level().isClientSide()) couches++;
            }
            return;
        }
        if (s.couch > 0 && (!riding(e) || !galloping(e, 0.6f))) s.couch = 0;
    }

    /** After a couched lance struck: the charge is spent, the target is thrown back (and out of the saddle). */
    public static void lanced(LivingEntity attacker, CombatState s, Entity target) {
        s.couch = 0;
        lanceHits++;
        double speed = closing(attacker, target);
        last = String.format(Locale.ROOT, "lanced %s at %.1f b/s x%.2f", target.getType().toShortString(), speed, bonus(attacker, target, true));
        if (!(attacker.level() instanceof ServerLevel level)) return;
        Vec3 push = target.position().subtract(attacker.position());
        push = new Vec3(push.x, 0, push.z);
        if (push.lengthSqr() > 1.0E-6 && target instanceof LivingEntity living) {
            push = push.normalize();
            living.knockback(Math.min(2.0, 0.5 + speed * 0.12), -push.x, -push.z, level.damageSources().mobAttack(attacker), 0f);
        }
        if (target.isPassenger() && speed >= SkirmishConfig.common().dismountSpeed.get()) {
            target.stopRiding();
            dismounts++;
            last += " (unhorsed)";
        }
        Vec3 at = target.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 14, 0.25, 0.3, 0.25, 0.35);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 0.6f, 0.75f);
        level.playSound(null, at.x, at.y, at.z, ModSounds.STAB, SoundSource.PLAYERS, 1.0f, 0.7f);
    }
}
