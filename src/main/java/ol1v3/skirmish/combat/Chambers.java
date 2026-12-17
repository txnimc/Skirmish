package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.fighter.Squad;
import ol1v3.skirmish.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Chambers: answering an attack with the same attack. When a blow lands on someone who is winding up (or already
 * swinging) the same swing back at the attacker, started after it, the two blades meet: the blow is stopped, the
 * attacker is thrown off balance and the defender's swing carries on as a riposte. Forgiving on purpose: the angle
 * only has to be on the same side (Chamber Tolerance), any stab chambers a stab, and it costs a little stamina.
 */
public final class Chambers {
    /** Playtests and the debug overlay. */
    public static int count, byMobs;
    public static String last = "";
    /** Playtests: fighters that can chamber always do. */
    public static boolean always;

    private Chambers() {
    }

    public static boolean enabled() {
        return SkirmishConfig.common().chambers.get();
    }

    /** The same attack: stab against stab, or swings whose angles are within the tolerance. */
    public static boolean matches(AttackType mine, int myAngle, AttackType theirs, int theirAngle) {
        if ((mine == AttackType.STAB) != (theirs == AttackType.STAB)) return false;
        if (mine == AttackType.STAB) return true;
        int d = Math.abs(myAngle - theirAngle) % 360;
        return Math.min(d, 360 - d) <= SkirmishConfig.common().chamberTolerance.get();
    }

    /** Called where a blow lands: true when the defender's own attack chambered it (the blow is stopped). */
    public static boolean chamber(LivingEntity defender, CombatState ds, LivingEntity attacker, CombatState as) {
        if (!enabled() || attacker == defender) return false;
        last = "called on " + defender.getType() + " " + ds.phase;
        if (ds.phase != Phase.WINDUP && ds.phase != Phase.RELEASE) {
            last = "defender " + ds.phase;
            return false;
        }
        if (ds.attackTicks >= as.attackTicks) {
            last = "defender first (" + as.attackTicks + " vs " + ds.attackTicks + ")";
            return false; // they swung first or together: a trade, not a chamber
        }
        if (!matches(ds.type, ds.angle, as.type, as.angle)) {
            last = "no match: " + ds.type + " " + ds.angle + " vs " + as.type + " " + as.angle;
            return false;
        }
        float off = Math.abs(Mth.wrapDegrees(Squad.yawFrom(defender, attacker.position()) - defender.getYHeadRot()));
        if (off > 80f) {
            last = "facing away " + Math.round(off);
            return false;
        }
        float cost = SkirmishConfig.common().chamberCost.get().floatValue();
        ds.ensureStamina();
        if (ds.stamina < cost) {
            last = "no stamina";
            return false;
        }
        ds.spend(cost);
        ds.riposte = true;
        as.stagger(attacker instanceof Player ? SkirmishConfig.common().parriedStagger.get() : SkirmishConfig.common().mobStagger.get());
        if (attacker instanceof Mob mob) mob.getNavigation().stop();
        count++;
        if (defender instanceof Mob) byMobs++;
        last = "chambered " + as.type + " " + as.angle + " with " + ds.type + " " + ds.angle + " (" + as.attackTicks + " vs " + ds.attackTicks + " ticks in)";
        ServerCombat.play(defender, ModSounds.CHAMBER, 1f, 0.95f + defender.getRandom().nextFloat() * 0.15f);
        if (defender.level() instanceof ServerLevel level) {
            Vec3 mid = defender.getEyePosition().add(attacker.getEyePosition()).scale(0.5);
            level.sendParticles(ParticleTypes.CRIT, mid.x, mid.y - 0.1, mid.z, 12, 0.12, 0.12, 0.12, 0.3);
            level.sendParticles(ParticleTypes.ENCHANTED_HIT, mid.x, mid.y - 0.1, mid.z, 6, 0.1, 0.1, 0.1, 0.2);
        }
        ServerCombat.broadcast(defender, ds, true);
        ServerCombat.broadcast(attacker, as, true);
        return true;
    }

    public static void reset() {
        count = byMobs = 0;
        last = "";
    }
}
