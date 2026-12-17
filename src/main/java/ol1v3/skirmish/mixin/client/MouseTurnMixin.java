package ol1v3.skirmish.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ol1v3.skirmish.client.TurnLimiter;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The mouse turning the view: where the swing angle comes from, and where the turn caps apply. Taken where the mouse
 * hands its movement to the player, not in the player's own turn, because a camera mod (Shoulder Surfing) can take
 * the movement there for its camera alone: the angle and the caps then still follow the mouse and the camera.
 */
@Mixin(MouseHandler.class)
abstract class MouseTurnMixin {
    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void skirmish$turn(LocalPlayer player, double xo, double yo, Operation<Void> original) {
        TurnLimiter.mouseTurn(player, xo, yo, (x, y) -> original.call(player, x, y));
    }
}
