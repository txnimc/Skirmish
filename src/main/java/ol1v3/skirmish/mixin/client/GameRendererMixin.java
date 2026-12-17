package ol1v3.skirmish.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import ol1v3.skirmish.client.Wounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A small kick of the view when your own blow lands (the "Hit Feedback" client option). */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "bobHurt", at = @At("TAIL"))
    private void skirmish$hitKick(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        ol1v3.skirmish.client.Moves.view(poseStack, partial);
        if (Wounds.kickTicks <= 0) return;
        float t = Math.max(0f, Wounds.kickTicks - partial) / 4f;
        float kick = Wounds.kickStrength * t * t;
        poseStack.rotateDegrees(Axis.XP, kick * 0.9f);
        poseStack.rotateDegrees(Axis.ZP, kick * 0.5f);
    }
}
