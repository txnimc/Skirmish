package ol1v3.skirmish.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.client.FirstPersonAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The directional attacks in first person, in place of vanilla's swing. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonRendererMixin {
    @Inject(method = "applyItemSwingAnimation", at = @At("HEAD"), cancellable = true)
    private void skirmish$pose(InteractionHand hand, float attack, PoseStack poseStack, LivingEntity.SwingDescription currentSwing,
                               int invert, HumanoidArm arm, CallbackInfo ci) {
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        if (FirstPersonAnimation.apply(poseStack, hand, invert, partial)) ci.cancel();
    }
}
