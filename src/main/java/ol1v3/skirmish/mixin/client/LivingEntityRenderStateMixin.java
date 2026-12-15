package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.PoseCarrier;
import ol1v3.skirmish.client.ThirdPersonAnimation;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
abstract class LivingEntityRenderStateMixin implements PoseCarrier {
    @Unique
    private ThirdPersonAnimation.Pose skirmish$pose;

    @Override
    public ThirdPersonAnimation.Pose skirmish$pose() {
        return skirmish$pose;
    }

    @Override
    public void skirmish$setPose(ThirdPersonAnimation.Pose pose) {
        this.skirmish$pose = pose;
    }
}
