package ol1v3.skirmish.combat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Runs vanilla's {@link Player#attack} for a hit of the directional combat, so enchantments, critical hits, knockback,
 * durability and statistics all work as usual. While it runs, mixins give the attack full strength, scale its damage
 * and leave out vanilla's sweep (the arc already hits everything it passes through).
 */
public final class SkirmishAttack {
    private static final ThreadLocal<Float> MULTIPLIER = new ThreadLocal<>();

    private SkirmishAttack() {
    }

    public static void perform(Player player, Entity target, float damageMultiplier) {
        Float previous = MULTIPLIER.get();
        MULTIPLIER.set(damageMultiplier);
        try {
            player.attack(target);
        } finally {
            if (previous == null) MULTIPLIER.remove();
            else MULTIPLIER.set(previous);
        }
    }

    /** True inside {@link #perform}. */
    public static boolean active() {
        return MULTIPLIER.get() != null;
    }

    public static float multiplier() {
        Float m = MULTIPLIER.get();
        return m == null ? 1f : m;
    }
}
