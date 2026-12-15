package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.DirectionTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The mouse turning the local player: where the swing direction comes from. */
@Mixin(Entity.class)
abstract class EntityTurnMixin {
    @Inject(method = "turn", at = @At("HEAD"))
    private void skirmish$track(double xo, double yo, CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer) DirectionTracker.onTurn(xo * 0.15, yo * 0.15);
    }
}
