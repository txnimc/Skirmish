package ol1v3.skirmish.combat;

import ol1v3.skirmish.body.Anatomy;
import ol1v3.skirmish.body.Blood;
import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.body.Material;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.AttackStats;
import ol1v3.skirmish.weapon.DamageKind;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A traced weapon meeting a target: dodges, parries, then the blow itself (which part it lands on, what kind of damage
 * against what armour or hide), the flinch it causes and how it sounds and looks.
 */
public final class Strikes {
    /** What came of a contact: it missed (a dodge), it hit, or it stopped the swing (parried, blocked). */
    public enum Outcome {
        MISSED, HIT, STOPPED
    }

    /** The last strike that hurt something, for the playtests and the debug overlay ("type part xMultiplier dealt"). */
    public static volatile String last = "";
    private static String where = "";

    private Strikes() {
    }

    public static Outcome land(LivingEntity attacker, CombatState as, WeaponClass weapon, SwingTrace.Contact hit) {
        Entity target = hit.entity();
        BodyPart part = BodyPart.TORSO;
        if (target instanceof LivingEntity living) {
            CombatState ts = CombatHolder.of(living);
            if (ts.iframes > 0) return Outcome.MISSED;
            if (Chambers.chamber(living, ts, attacker, as)) return Outcome.STOPPED;
            if (ts.phase == Phase.PARRY || (ts.phase == Phase.IDLE && ts.parryEnded > 0)) {
                if (ServerCombat.parry(living, ts, attacker, as, weapon.staminaDrain())) return Outcome.STOPPED;
            }
            part = Anatomy.locate(living, hit.core());
            if (Shields.block(living, ts, attacker, as, weapon, part, hit.point(), hit.t()) == Shields.Result.BLOCKED) return Outcome.STOPPED;
        }
        AttackStats stats = weapon.stats(as.type);
        DamageKind kind = weapon.damageKind(as.type);
        float multiplier = stats.damage() * weapon.parts().get(part);
        if (weapon.closeRange() > 0 && hit.distance() < weapon.closeRange()) multiplier *= weapon.closeDamage();
        if (target instanceof LivingEntity living) multiplier *= Anatomy.resist(living, part, kind);
        float charge = Mounted.bonus(attacker, target, as.couched && as.couch > 0);
        Mounted.lastBonus = charge;
        multiplier *= charge;
        Strike strike = new Strike(attacker, target, weapon, as.type, kind, part, hit.point(), hit.cut(), multiplier, false);
        int grace = as.couched || !(target instanceof LivingEntity) ? 0 : LagGrace.ticks((LivingEntity) target, attacker);
        if (grace > 0) {
            // a player whose parry may still be on its way: the blow waits out their ping (LagGrace)
            LivingEntity living = (LivingEntity) target;
            LagGrace.hold(living, CombatHolder.of(living), new LagGrace.Pending(attacker, as, weapon, strike, part, hit.point(), hit.t(), grace));
        } else {
            if (target instanceof LivingEntity living) {
                where = String.format(java.util.Locale.ROOT, " at y %.2f side %.2f", hit.core().y - living.getY(), Anatomy.lateral(living, hit.core()));
            }
            deliver(strike);
        }
        if (!weapon.stopsOnHit()) {
            // the blade drags through what it cuts: a beat held in the target before it carries on
            as.hold = Math.max(as.hold, weapon.twoHanded() ? 2 : 1);
        }
        return Outcome.HIT;
    }

    /** Performs a strike and everything that follows it: the flinch, the sound, the blood. */
    public static boolean deliver(Strike strike) {
        Entity target = strike.target();
        float before = target instanceof LivingEntity l ? l.getHealth() : 0f;
        boolean hurt = strike.perform();
        if (!hurt || !(target.level() instanceof ServerLevel level)) return hurt;
        float dealt = target instanceof LivingEntity l ? Math.max(0f, before - l.getHealth()) : 0f;
        boolean killed = target instanceof LivingEntity l && l.isDeadOrDying();
        last = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()) + " " + strike.part().getSerializedName()
            + " x" + String.format(java.util.Locale.ROOT, "%.2f", strike.multiplier()) + " " + String.format(java.util.Locale.ROOT, "%.1f", dealt) + where;
        where = "";
        if (target instanceof LivingEntity living) {
            Reactions.struck(living, strike, dealt, killed);
            sound(level, living, strike);
        }
        Gore.strike(level, strike, dealt, killed);
        return true;
    }

    /** What the blow sounds like: by what it hit (the armour piece over the part, or the body's own hide). */
    private static void sound(ServerLevel level, LivingEntity target, Strike strike) {
        Vec3 p = strike.point();
        float pitch = 0.9f + target.getRandom().nextFloat() * 0.2f;
        var worn = target.getItemBySlot(strike.part().armor());
        Material material = worn.isEmpty() ? null : Anatomy.material(level, worn);
        SoundEvent sound;
        if (material != null && material.resist().slash() < 0.8f) sound = ModSounds.HIT_ARMOR;
        else if (strike.kind() == DamageKind.BLUNT) sound = ModSounds.HIT_BLUNT;
        else if (Anatomy.body(target).blood() == Blood.BONE) sound = ModSounds.HIT_BONE;
        else if (Anatomy.body(target).blood().style() == Blood.Style.LIQUID) sound = ModSounds.HIT_FLESH;
        else sound = null;
        if (sound != null) level.playSound(null, p.x, p.y, p.z, sound, strike.attacker().getSoundSource(), 0.8f, pitch);
        if (sound == ModSounds.HIT_ARMOR && strike.kind() == DamageKind.BLUNT) {
            level.playSound(null, p.x, p.y, p.z, ModSounds.HIT_BLUNT, strike.attacker().getSoundSource(), 0.7f, pitch * 0.9f);
        }
    }

    /** A player hit while winding up loses the wind-up (unless it is a riposte). Mobs: see {@link Reactions}. */
    static boolean flinchesPlayer(LivingEntity target, CombatState ts) {
        return target instanceof Player && ts.phase == Phase.WINDUP && !ts.riposte && SkirmishConfig.common().flinchStagger.get() > 0;
    }
}
