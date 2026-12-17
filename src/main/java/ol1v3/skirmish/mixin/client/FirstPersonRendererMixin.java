package ol1v3.skirmish.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.client.FirstPersonAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The attacks in first person, in place of vanilla's swing. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonRendererMixin {
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void skirmish$begin(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks, float xRot,
                                InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack,
                                SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        // a two-handed weapon takes both hands: the off-hand item is put away
        Minecraft mc = Minecraft.getInstance();
        if (hand == InteractionHand.OFF_HAND && mc.player != null && ol1v3.skirmish.combat.TwoHanded.locksOffhand(mc.player)) {
            ci.cancel();
            return;
        }
        FirstPersonAnimation.begin(poseStack, hand);
        ol1v3.skirmish.client.Moves.firstPerson(poseStack, hand, partialTicks);
    }

    @Inject(method = "submitArmWithItem", at = @At("TAIL"))
    private void skirmish$end(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks, float xRot,
                              InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack,
                              SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        if (hand == InteractionHand.MAIN_HAND && playerState.avatarRenderState != null && !playerState.avatarRenderState.isInvisible) {
            FirstPersonAnimation.arms(poseStack, (pose, arm) ->
                ((FirstPersonRendererInvoker) this).skirmish$submitPlayerHand(pose, collector, lightCoords, arm, playerState));
        }
        FirstPersonAnimation.end();
    }

    @Inject(method = "applyItemSwingAnimation", at = @At("HEAD"), cancellable = true)
    private void skirmish$pose(InteractionHand hand, float attack, PoseStack poseStack, LivingEntity.SwingDescription currentSwing,
                               int invert, HumanoidArm arm, CallbackInfo ci) {
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        if (FirstPersonAnimation.apply(poseStack, hand, invert, partial)) ci.cancel();
    }
}
