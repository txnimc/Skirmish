package ol1v3.skirmish.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.client.ThirdPersonAnimation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turns a weapon in the hand during attacks so it lies along the swing (the arms are posed in setupAnim). */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void skirmish$begin(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack itemStack, HumanoidArm arm,
                                PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        // a two-handed weapon takes both hands: the off-hand item is put away
        if (arm != state.mainArm && state instanceof ol1v3.skirmish.client.PoseCarrier carrier && carrier.skirmish$offhandLocked()) {
            ci.cancel();
            return;
        }
        ThirdPersonAnimation.beginItem(state, arm, poseStack);
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void skirmish$grip(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack itemStack, HumanoidArm arm,
                               PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        ThirdPersonAnimation.gripItem(poseStack);
    }

    @Inject(method = "submitArmWithItem", at = @At("TAIL"))
    private void skirmish$end(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack itemStack, HumanoidArm arm,
                              PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        ThirdPersonAnimation.endItem();
    }
}
