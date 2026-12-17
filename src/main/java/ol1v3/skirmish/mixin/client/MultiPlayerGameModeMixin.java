package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ClientCombat;
import ol1v3.skirmish.combat.TwoHanded;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The client's side of the two-handed lock: the off hand isn't tried at all (no packet, no prediction), and says so. */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void skirmish$twoHandedUse(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (TwoHanded.refuses(player, hand)) {
            ClientCombat.offhandBusy(player);
            cir.setReturnValue(InteractionResult.PASS);
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void skirmish$twoHandedUseOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (TwoHanded.refuses(player, hand)) {
            ClientCombat.offhandBusy(player);
            cir.setReturnValue(InteractionResult.PASS);
        }
    }
}
