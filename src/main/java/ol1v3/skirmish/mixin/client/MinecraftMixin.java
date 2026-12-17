package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ClientCombat;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Left click swings, right click parries, while a weapon with a weapon class is held. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void skirmish$swing(CallbackInfoReturnable<Boolean> cir) {
        Minecraft self = (Minecraft) (Object) this;
        if (self.player != null && !self.player.isHandsBusy() && ClientCombat.onAttackClick(self)) cir.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void skirmish$noHeldMining(boolean down, CallbackInfo ci) {
        Minecraft self = (Minecraft) (Object) this;
        if (down && self.player != null && ClientCombat.blocksContinuedAttack(self)) ci.cancel();
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void skirmish$attackFromShield(CallbackInfo ci) {
        ClientCombat.attackFromShield((Minecraft) (Object) this);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void skirmish$parry(CallbackInfo ci) {
        Minecraft self = (Minecraft) (Object) this;
        if (ClientCombat.holdsShieldDown(self)) {
            ci.cancel();
            return;
        }
        if (self.player != null && self.gameMode != null && !self.gameMode.isDestroying() && !self.player.isHandsBusy()
            && ClientCombat.onUseClick(self)) {
            ci.cancel();
        }
    }
}
