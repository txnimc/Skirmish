package ol1v3.skirmish.combat;

import net.minecraft.world.entity.LivingEntity;

/** Added to every {@link LivingEntity} by a mixin: its {@link CombatState}. */
public interface CombatHolder {
    CombatState skirmish$combat();

    static CombatState of(LivingEntity entity) {
        return ((CombatHolder) entity).skirmish$combat();
    }
}
