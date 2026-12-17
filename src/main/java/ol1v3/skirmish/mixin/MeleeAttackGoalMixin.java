package ol1v3.skirmish.mixin;

import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.ServerCombat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Telegraphed mob attacks: a mob in the skirmish:telegraphed tag winds up first (arm raised, a sound, a direction) and
 * its hit lands when the wind-up ends, unless it is parried or the target stepped out of reach.
 */
@Mixin(MeleeAttackGoal.class)
abstract class MeleeAttackGoalMixin {
    @Shadow
    @Final
    protected PathfinderMob mob;

    @Shadow
    protected abstract boolean canPerformAttack(LivingEntity target);

    @Shadow
    protected abstract void resetAttackCooldown();

    @Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
    private void skirmish$telegraph(LivingEntity target, CallbackInfo ci) {
        if (!ol1v3.skirmish.combat.MobCombat.telegraphs(mob)) return;
        ci.cancel();
        CombatState state = CombatHolder.of(mob);
        if (!state.isIdle()) return;
        if (!canPerformAttack(target)) return;
        resetAttackCooldown();
        ol1v3.skirmish.combat.MobCombat.startMobAttack(mob, target);
    }
}
