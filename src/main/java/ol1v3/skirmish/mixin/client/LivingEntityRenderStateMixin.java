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

    @Unique
    private ol1v3.skirmish.client.WoundLook skirmish$wounds;

    @Override
    public ol1v3.skirmish.client.WoundLook skirmish$wounds() {
        return skirmish$wounds;
    }

    @Override
    public void skirmish$setWounds(ol1v3.skirmish.client.WoundLook wounds) {
        this.skirmish$wounds = wounds;
    }

    @Override
    public ThirdPersonAnimation.Pose skirmish$pose() {
        return skirmish$pose;
    }

    @Override
    public void skirmish$setPose(ThirdPersonAnimation.Pose pose) {
        this.skirmish$pose = pose;
    }
}
