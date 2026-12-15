package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/** The attacks on humanoid models (players, zombies, skeletons...): the weapon arm follows the pose, both arms for two-handed weapons. */
public final class ThirdPersonAnimation {
    private ThirdPersonAnimation() {
    }

    /** From LivingEntityRenderer.extractRenderState. */
    public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTick) {
        if (!(state instanceof PoseCarrier carrier)) return;
        WeaponPose pose = DebugPose.override != null && entity == net.minecraft.client.Minecraft.getInstance().player
            ? DebugPose.override : WeaponPose.of(CombatHolder.of(entity), partialTick);
        WeaponClass weapon = pose == null ? null : WeaponClasses.client().get(entity.getMainHandItem());
        carrier.skirmish$setPose(pose, weapon != null && weapon.twoHanded());
    }

    /** After the model's own setupAnim. */
    public static void apply(Model<?> model, Object state) {
        if (!(model instanceof HumanoidModel<?> humanoid) || !(state instanceof PoseCarrier carrier)) return;
        WeaponPose pose = carrier.skirmish$pose();
        if (pose == null || pose.weight <= 0f) return;
        HumanoidArm mainArm = state instanceof ArmedEntityRenderState armed ? armed.mainArm : HumanoidArm.RIGHT;
        boolean right = mainArm == HumanoidArm.RIGHT;
        float side = right ? 1f : -1f;
        ModelPart arm = right ? humanoid.rightArm : humanoid.leftArm;
        ModelPart other = right ? humanoid.leftArm : humanoid.rightArm;
        float w = pose.weight;
        // arm pointing along the pose (pitch 0 = straight ahead), following the head's look
        float xRot = (float) Math.toRadians(-(90f - pose.pitch)) + humanoid.head.xRot;
        float yRot = (float) Math.toRadians(side * pose.yaw * 0.85f) + humanoid.head.yRot;
        float zRot = (float) Math.toRadians(side * pose.roll * 0.15f);
        arm.xRot = lerp(arm.xRot, xRot, w);
        arm.yRot = lerp(arm.yRot, yRot, w);
        arm.zRot = lerp(arm.zRot, zRot, w);
        if (carrier.skirmish$twoHanded()) {
            other.xRot = lerp(other.xRot, xRot + 0.1f, w);
            other.yRot = lerp(other.yRot, yRot + side * 0.55f, w);
            other.zRot = lerp(other.zRot, -zRot, w);
        }
    }

    /** From ItemInHandLayer, just before the held item is drawn: tilts the weapon in the hand by the pose's bladeUp. */
    public static void tiltItem(Object state, HumanoidArm arm, com.mojang.blaze3d.vertex.PoseStack poseStack) {
        if (!(state instanceof PoseCarrier carrier) || !(state instanceof ArmedEntityRenderState armed) || arm != armed.mainArm) return;
        WeaponPose pose = carrier.skirmish$pose();
        if (pose == null || pose.weight <= 0f) return;
        poseStack.rotateDegrees(com.mojang.math.Axis.XP, (pose.bladeUp - WeaponPose.REST_UP) * pose.weight);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
