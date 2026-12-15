package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.PoseCarrier;
import ol1v3.skirmish.client.WeaponPose;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
abstract class LivingEntityRenderStateMixin implements PoseCarrier {
    @Unique
    private WeaponPose skirmish$pose;
    @Unique
    private boolean skirmish$twoHanded;

    @Override
    public WeaponPose skirmish$pose() {
        return skirmish$pose;
    }

    @Override
    public void skirmish$setPose(WeaponPose pose, boolean twoHanded) {
        this.skirmish$pose = pose;
        this.skirmish$twoHanded = twoHanded;
    }

    @Override
    public boolean skirmish$twoHanded() {
        return skirmish$twoHanded;
    }
}
