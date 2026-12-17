package ol1v3.skirmish.mixin;

import ol1v3.skirmish.fighter.Fighters;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A skeleton re-picks its attack goal whenever its hands change: a fighter gets its own back. */
@Mixin(AbstractSkeleton.class)
abstract class AbstractSkeletonMixin {
    @Inject(method = "reassessWeaponGoal", at = @At("TAIL"))
    private void skirmish$fighter(CallbackInfo ci) {
        Fighters.install((AbstractSkeleton) (Object) this);
    }
}
