package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import ol1v3.skirmish.combat.CombatHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * The first-person weapon: replaces vanilla's swing with the arm turning around the shoulder along the attack's arc,
 * the blade turning in the hand. Runs after vanilla has placed the hand ({@code applyItemArmTransform}).
 */
public final class FirstPersonAnimation {
    /** Vanilla's first-person hand position (applyItemArmTransform), relative to the camera. */
    private static final float HAND_X = 0.56f, HAND_Y = -0.52f, HAND_Z = -0.72f;
    /** The shoulder the arm turns around, and the arm's length to the hand. */
    private static final float SHOULDER_X = 0.30f, SHOULDER_Y = -0.36f, ARM = 0.78f;
    /** Rest values of {@link WeaponPose} (what vanilla's held pose looks like). */
    private static final float REST_YAW = 18f, REST_PITCH = 12f, REST_UP = 72f;

    private FirstPersonAnimation() {
    }

    /** Returns true when the main hand was posed (vanilla's swing animation is then skipped). */
    public static boolean apply(PoseStack poseStack, InteractionHand hand, int invert, float partialTick) {
        if (hand != InteractionHand.MAIN_HAND) return false;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || ClientCombat.heldWeapon(player) == null) return false;
        WeaponPose pose = DebugPose.override != null ? DebugPose.override : WeaponPose.of(CombatHolder.of(player), partialTick);
        if (pose == null) return false;
        float w = pose.weight;
        float yaw = WeaponPose.lerp(REST_YAW, pose.yaw, w);
        float pitch = WeaponPose.lerp(REST_PITCH, pose.pitch, w);
        float up = WeaponPose.lerp(REST_UP, pose.bladeUp, w);
        float roll = WeaponPose.lerp(0f, pose.roll, w);
        float reach = WeaponPose.lerp(1f, pose.reach, w);

        poseStack.translate(-invert * HAND_X, -HAND_Y, -HAND_Z);
        poseStack.translate(invert * SHOULDER_X, SHOULDER_Y, 0f);
        poseStack.rotateDegrees(Axis.YP, -invert * yaw);
        poseStack.rotateDegrees(Axis.XP, -pitch);
        poseStack.translate(0f, 0f, -ARM * reach);
        // undo the arm's own turn so the item keeps vanilla's hand orientation at rest
        poseStack.rotateDegrees(Axis.XP, REST_PITCH);
        poseStack.rotateDegrees(Axis.YP, invert * REST_YAW);
        poseStack.rotateDegrees(Axis.ZP, invert * roll);
        poseStack.rotateDegrees(Axis.XP, -(REST_UP - up));
        return true;
    }
}
