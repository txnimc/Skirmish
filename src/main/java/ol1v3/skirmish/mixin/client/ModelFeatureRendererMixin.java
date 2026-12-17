package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ThirdPersonAnimation;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the combat pose to a model right after its setupAnim, when it is drawn. */
@Mixin(ModelFeatureRenderer.class)
abstract class ModelFeatureRendererMixin {
    @Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
    private <S> void skirmish$pose(ModelFeatureRenderer.Submit<S> submit, CallbackInfo ci) {
        Model<? super S> model = submit.model();
        ThirdPersonAnimation.apply(model, submit.state());
    }

    /** Parts hidden for a wound are shown again once that model is drawn (models are shared between entities). */
    @Inject(method = "prepareModel", at = @At("TAIL"))
    private <S> void skirmish$unhide(ModelFeatureRenderer.Submit<S> submit, CallbackInfo ci) {
        ol1v3.skirmish.client.WoundLook.restore();
        ThirdPersonAnimation.drawn();
    }
}
