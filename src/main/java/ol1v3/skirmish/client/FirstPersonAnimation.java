package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.combat.CombatHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The first-person weapon: replaces vanilla's swing. The hand moves around the shoulder and the blade is turned to
 * point where the pose says, its flat towards the camera. Runs after vanilla has placed the hand
 * ({@code applyItemArmTransform}), so at weight 0 it changes nothing.
 */
public final class FirstPersonAnimation {
    /** Vanilla's first-person hand position (applyItemArmTransform), relative to the camera. */
    private static final float HAND_X = 0.56f, HAND_Y = -0.52f, HAND_Z = -0.72f;
    /** The shoulder the arm turns around, and the arm's length to the hand. */
    private static final float SHOULDER_X = 0.30f, SHOULDER_Y = -0.36f, ARM = 0.78f;
    /**
     * Vanilla's held item in the hand's frame (the handheld model's first-person transform): the blade's direction,
     * the face of the flat item, and the grip, which the rotation turns around.
     */
    private static final Vector3f REST_BLADE = new Vector3f(0f, 0.94f, 0.34f).normalize();
    private static final float GRIP_X = 0.07f, GRIP_Y = -0.054f, GRIP_Z = -0.022f;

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
        FirstPersonKeys.Key rest = FirstPersonKeys.REST;
        double yaw = Math.toRadians(WeaponPose.lerp(rest.yaw(), pose.fpYaw, w));
        double pitch = Math.toRadians(WeaponPose.lerp(rest.pitch(), pose.fpPitch, w));
        float reach = WeaponPose.lerp(rest.reach(), pose.fpReach, w);

        // the hand, around the shoulder (mirrored for the left arm)
        float hx = SHOULDER_X + (float) (Math.sin(yaw) * Math.cos(pitch)) * ARM * reach;
        float hy = SHOULDER_Y - (float) Math.sin(pitch) * ARM * reach;
        float hz = (float) (-Math.cos(yaw) * Math.cos(pitch)) * ARM * reach;
        poseStack.translate(invert * (hx - HAND_X), hy - HAND_Y, hz - HAND_Z);

        // the blade: turn vanilla's (direction, face) onto the pose's (direction, face towards the camera)
        Vector3f from = new Vector3f(REST_BLADE);
        Vector3f fromFace = new Vector3f(-invert, 0f, 0f);
        Vector3f to = new Vector3f(pose.blade).mul(invert, 1f, 1f).normalize();
        Vector3f toCamera = new Vector3f(-invert * hx, -hy, -hz).normalize();
        Vector3f toFace = toCamera.sub(new Vector3f(to).mul(to.dot(toCamera)), new Vector3f());
        if (toFace.lengthSquared() < 1.0E-4f) toFace.set(-invert, 0f, 0f).sub(new Vector3f(to).mul(-invert * to.x));
        toFace.normalize();
        Matrix3f src = new Matrix3f(from, fromFace, new Vector3f(from).cross(fromFace));
        Matrix3f dst = new Matrix3f(to, toFace, new Vector3f(to).cross(toFace));
        Quaternionf turn = dst.mul(src.transpose()).getNormalizedRotation(new Quaternionf());
        turn = new Quaternionf().slerp(turn, w);
        poseStack.rotateAround(turn, invert * GRIP_X, GRIP_Y, GRIP_Z);
        return true;
    }
}
