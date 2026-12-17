package ol1v3.skirmish.combat;

import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

/**
 * A two-handed weapon takes both hands: while one is in the main hand nothing in the off hand can be used, placed or
 * eaten (players and mobs, both sides). The off-hand item stays where it is, put away: not drawn in the hand and greyed
 * in the hotbar's off-hand slot.
 */
public final class TwoHanded {
    /** Counted for the playtests: uses refused because the off hand was busy. */
    public static int refused;

    private TwoHanded() {
    }

    /** Whether this entity's off hand is taken by a two-handed weapon in the main hand. */
    public static boolean locksOffhand(LivingEntity entity) {
        WeaponClass main = WeaponClasses.of(entity.level(), entity.getMainHandItem());
        return main != null && main.twoHanded();
    }

    /** Whether this use with this hand is refused (counted). */
    public static boolean refuses(LivingEntity entity, InteractionHand hand) {
        if (hand != InteractionHand.OFF_HAND || !locksOffhand(entity)) return false;
        refused++;
        return true;
    }
}
