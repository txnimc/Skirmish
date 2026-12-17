package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ThirdPersonAnimation;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carries the combat pose into the render state, and applies it before the layers (held items, armour) are drawn. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {
    @Shadow
    protected M model;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void skirmish$extract(T entity, S state, float partialTicks, CallbackInfo ci) {
        ThirdPersonAnimation.extract(entity, state, partialTicks);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
    private void skirmish$layers(S state, com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector,
                                 net.minecraft.client.renderer.state.level.CameraRenderState camera, CallbackInfo ci) {
        ThirdPersonAnimation.apply(model, state);
    }

    /** The recoil of a fresh blow and the stance of a maimed body, about the feet, for every model. */
    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void skirmish$wounds(S state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
        if (state instanceof ol1v3.skirmish.client.PoseCarrier carrier && carrier.skirmish$wounds() != null) {
            carrier.skirmish$wounds().tilt(state, poseStack, bodyRot);
        }
    }
}
