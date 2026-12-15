package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.AngleTracker;
import ol1v3.skirmish.client.TurnLimiter;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The mouse turning the local player: where the swing angle comes from, and where the turn caps apply. */
@Mixin(Entity.class)
abstract class EntityTurnMixin {
    @Unique
    private static boolean skirmish$capped;

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void skirmish$turn(double xo, double yo, CallbackInfo ci) {
        if (skirmish$capped || !((Object) this instanceof LocalPlayer player)) return;
        // the swing angle reads what the mouse did, before any cap
        AngleTracker.onTurn(xo * 0.15, yo * 0.15);
        double[] allowed = TurnLimiter.limit(player, xo * 0.15, yo * 0.15);
        if (allowed == null) return;
        ci.cancel();
        skirmish$capped = true;
        try {
            ((Entity) (Object) this).turn(allowed[0] / 0.15, allowed[1] / 0.15);
        } finally {
            skirmish$capped = false;
        }
    }
}
