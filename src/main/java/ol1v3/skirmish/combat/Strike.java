package ol1v3.skirmish.combat;

import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.weapon.DamageKind;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One blow landing: who struck whom with what, where (the body part and the contact point), which way the blade was
 * moving, and the damage multiplier that comes of all that. While {@link #perform} runs vanilla's attack (players:
 * {@link Player#attack}, so enchantments, crits, knockback and durability work; mobs: {@link Mob#doHurtTarget}),
 * mixins scale the damage the target takes by {@link #multiplier} and leave out vanilla's sweep.
 *
 * @param weapon the weapon class, or null for an unarmed mob
 * @param point  where the weapon met the target (world)
 * @param cut    the way the weapon was moving there (world, unit length; for a stab, along the thrust)
 * @param multiplier everything but the item's own damage: attack, body part, armour or hide, distance
 */
public record Strike(LivingEntity attacker, Entity target, @Nullable WeaponClass weapon, AttackType type, DamageKind kind,
                     BodyPart part, Vec3 point, Vec3 cut, float multiplier, boolean thrown) {
    private static final ThreadLocal<Strike> CURRENT = new ThreadLocal<>();
    /** A thrown weapon's own hurt call, used by {@link #perform} in place of the attacker's melee attack. */
    private static final ThreadLocal<java.util.function.BooleanSupplier> HIT = new ThreadLocal<>();

    /** Runs {@code deliver} (which performs the strike) with {@code hit} as the blow itself: a thrown weapon. */
    public static boolean withHit(java.util.function.BooleanSupplier hit, java.util.function.BooleanSupplier deliver) {
        HIT.set(hit);
        try {
            return deliver.getAsBoolean();
        } finally {
            HIT.remove();
        }
    }

    /** Runs the attacker's vanilla attack on the target with this strike's rules; true when the target was hurt. */
    public boolean perform() {
        Strike previous = CURRENT.get();
        CURRENT.set(this);
        try {
            java.util.function.BooleanSupplier hit = HIT.get();
            if (hit != null) {
                HIT.remove();
                float before = target instanceof LivingEntity l ? l.getHealth() : 0f;
                boolean hurt = hit.getAsBoolean();
                return hurt && (!(target instanceof LivingEntity l) || l.getHealth() < before || l.isDeadOrDying());
            }
            if (attacker instanceof Player player) {
                float before = target instanceof LivingEntity l ? l.getHealth() : 0f;
                player.attack(target);
                return !(target instanceof LivingEntity l) || l.getHealth() < before || l.isDeadOrDying();
            }
            if (attacker instanceof Mob mob && mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
                return mob.doHurtTarget(level, target);
            }
            return false;
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    /** The strike being performed, or null. */
    public static @Nullable Strike current() {
        return CURRENT.get();
    }

    public static boolean active() {
        return CURRENT.get() != null;
    }
}
