package ol1v3.skirmish.mixin;

import ol1v3.skirmish.fighter.Archers;
import ol1v3.skirmish.fighter.Fighters;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fighter archers don't loose while an ally is in the way: they hold the draw and sidestep (see {@link Archers}). */
@Mixin(RangedBowAttackGoal.class)
abstract class RangedBowAttackGoalMixin<T extends Monster> {
    @Shadow
    @Final
    private T mob;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void skirmish$lineOfFire(CallbackInfo ci) {
        LivingEntity target = mob.getTarget();
        if (target == null || !mob.isUsingItem() || mob.getTicksUsingItem() < 16 || !Fighters.enabled() || Fighters.data(mob) == null) return;
        if (!Archers.allyInTheWay(mob, target)) return;
        Archers.stepAside(mob, target);
        ci.cancel();
    }
}
