package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.Bounce;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.combat.TurnCap;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The first-person weapon during attacks. Vanilla places the held item as usual; then {@link ItemAim} moves the whole
 * item so its grip is where the {@link HeldPose} puts the hand and its blade lies along the pose, stretched to the
 * pose's length. The pose's attack phases are the server's trace ({@link Swing}), so the blade drawn is the one that
 * hits.
 *
 * <p>Space here: the camera's before the hand is placed (x right, y up, -z forward); {@link HeldPose} uses +z forward
 * and a right hand, converted at the edges.
 */
public final class FirstPersonAnimation {
    /** Where vanilla's first-person hand holds the grip, in the camera's space (right hand). */
    private static final float GRIP_X = 0.56f + 0.07f, GRIP_Y = -0.52f - 0.054f, GRIP_Z = -0.72f - 0.022f;

    private static Matrix4f base;
    /** The posed weapon this frame, for the arms: grip, blade direction (camera space), how far the arms are in. */
    private static Vector3f armHand, armDir;
    private static float armWeight;
    private static boolean armTwoHanded, armPolearm;
    private static int armInvert = 1;

    private FirstPersonAnimation() {
    }

    /** From the renderer: a hand is about to be drawn. */
    public static void begin(PoseStack poseStack, InteractionHand hand) {
        ItemAim.clear();
        base = hand == InteractionHand.MAIN_HAND ? new Matrix4f(poseStack.last().pose()) : null;
    }

    public static void end() {
        ItemAim.clear();
        base = null;
        armHand = null;
    }

    /** In place of vanilla's swing for the main hand. True when the weapon is posed here (vanilla's swing is skipped). */
    public static boolean apply(PoseStack poseStack, InteractionHand hand, int invert, float partialTick) {
        ItemAim.clear();
        armHand = null;
        if (hand != InteractionHand.MAIN_HAND || base == null) return false;
        LocalPlayer player = Minecraft.getInstance().player;
        WeaponClass weapon = player == null ? null : ClientCombat.heldWeapon(player);
        if (weapon == null) return false;
        if (DebugPose.phase == null && CombatHolder.of(player).phase == Phase.IDLE) return false;
        ItemAim.request(base, new Vector3f(GRIP_X * invert, GRIP_Y, GRIP_Z), (grip, axis, edge, length) -> {
            HeldPose rest = new HeldPose(new Swing.Pose(toPose(grip, invert), toPose(axis, invert), length), toPose(edge, invert), 0);
            HeldPose t = target(player, weapon, rest, partialTick, invert);
            if (t == null) return null;
            armHand = fromPose(t.pose().hand(), invert);
            armDir = fromPose(t.pose().dir(), invert).normalize();
            armWeight = armWeight(player);
            armTwoHanded = weapon.twoHanded();
            armPolearm = weapon.grip() == WeaponClass.Grip.POLEARM;
            armInvert = invert;
            return new ItemAim.Target(fromPose(t.pose().hand(), invert), fromPose(t.pose().dir(), invert), fromPose(t.lead(), invert),
                (float) t.flat(), new Vector3f(), (float) t.pose().length(), wallClip(player, t, invert, partialTick));
        });
        ItemAim.head(weapon.head());
        return true;
    }

    /** Draws the arm holding the weapon (both for a two-handed one), after the item, when it was posed. */
    public static void arms(PoseStack poseStack, java.util.function.BiConsumer<PoseStack, net.minecraft.world.entity.HumanoidArm> submit) {
        if (armHand == null || armWeight <= 0.01f) return;
        // the arms slide in from below at the start of an attack and back out at its end
        Vector3f drop = new Vector3f(0, -0.7f * (1f - armWeight), 0.1f * (1f - armWeight));
        Vector3f main = new Vector3f(armHand).add(drop);
        arm(poseStack, submit, armInvert > 0 ? net.minecraft.world.entity.HumanoidArm.RIGHT : net.minecraft.world.entity.HumanoidArm.LEFT, main, armInvert);
        if (armTwoHanded) {
            float along = armPolearm ? -0.24f : -0.11f;
            Vector3f second = new Vector3f(armDir).mul(along).add(armHand).add(drop);
            arm(poseStack, submit, armInvert > 0 ? net.minecraft.world.entity.HumanoidArm.LEFT : net.minecraft.world.entity.HumanoidArm.RIGHT, second, -armInvert);
        }
    }

    /** One arm, its fist on {@code hand} (camera space), running back to its shoulder. {@code side}: 1 right arm, -1 left. */
    private static void arm(PoseStack poseStack, java.util.function.BiConsumer<PoseStack, net.minecraft.world.entity.HumanoidArm> submit,
                            net.minecraft.world.entity.HumanoidArm which, Vector3f hand, int side) {
        Vector3f shoulder = new Vector3f(0.30f * side, -0.85f, 0.10f);
        Vector3f up = new Vector3f(hand).sub(shoulder);
        if (up.lengthSquared() < 1.0E-4f) return;
        up.normalize(); // shoulder to hand
        // the arm's outer side faces away from the body (and a little up)
        Vector3f out = new Vector3f(side, 0.35f, 0f);
        out.sub(new Vector3f(up).mul(out.dot(up)));
        if (out.lengthSquared() < 1.0E-4f) out.set(0, 0, 1).sub(new Vector3f(up).mul(up.z));
        out.normalize();
        // the arm part: pivot (-+5, 2, 0) px, tilted by zRot +-0.1 when drawn as a hand; its axis runs down (+y) to the fist
        float z = side > 0 ? 0.1f : -0.1f;
        org.joml.Matrix3f tilt = new org.joml.Matrix3f().rotationZ(z);
        Vector3f axisP = tilt.transform(new Vector3f(0, 1, 0));
        Vector3f outP = tilt.transform(new Vector3f(side > 0 ? -1 : 1, 0, 0));
        Vector3f fistP = tilt.transform(new Vector3f(side > 0 ? -1f : 1f, 9f, 0f)).add(side > 0 ? -5f : 5f, 2f, 0f).div(16f);
        org.joml.Matrix3f src = new org.joml.Matrix3f(axisP, outP, new Vector3f(axisP).cross(outP));
        org.joml.Matrix3f dst = new org.joml.Matrix3f(up, out, new Vector3f(up).cross(out));
        org.joml.Matrix3f rot = dst.mul(src.transpose());
        // a slimmer arm than the model's: Minecraft's block arm this close to the eye would fill the view
        Matrix4f m = new Matrix4f().translation(hand).mul(new Matrix4f(rot)).scale(0.72f, 1f, 0.72f).translate(-fistP.x, -fistP.y, -fistP.z);
        poseStack.pushPose(); // back at the frame the hand started from (the item's own push is popped)
        poseStack.mulPose(m);
        submit.accept(poseStack, which);
        poseStack.popPose();
    }

    private static float armWeight(LocalPlayer player) {
        Phase phase = DebugPose.phase != null ? DebugPose.phase : CombatHolder.of(player).phase;
        float p = DebugPose.phase != null ? DebugPose.progress : CombatHolder.of(player).progress(0f);
        return switch (phase) {
            case WINDUP -> (float) Swing.smooth(p * 3.5f);
            case RECOVERY -> 1f - (float) Swing.smooth((p - 0.55f) / 0.45f);
            case PARRY -> (float) Swing.smooth(p * 5f) * (1f - (float) Swing.smooth((p - 0.8f) / 0.2f));
            case FEINT -> 1f - (float) Swing.smooth(p);
            case STAGGER -> 1f;
            default -> 1f;
        };
    }

    private static HeldPose target(LocalPlayer player, WeaponClass weapon, HeldPose rest, float partial, int invert) {
        double reach = weapon.reach();
        if (DebugPose.phase != null) {
            return HeldPose.of(DebugPose.phase, DebugPose.type, DebugPose.angle, DebugPose.progress, rest, reach, DebugPose.impact());
        }
        // in the camera's own space: the swing turns with the view (which the turn caps keep with the server's aim),
        // except a blade held fast in what it hit, which stays where it is in the world while the view turns
        return HeldPose.anchored(CombatHolder.of(player), partial, rest, reach, null, player.getViewYRot(partial), player.getViewXRot(partial), invert < 0);
    }

    /**
     * How far from the hand the blade can be drawn before it meets a solid block (the same blocks the server bounces
     * off), or infinity. The first-person weapon is drawn over the world, so without this it would pass through walls.
     */
    private static float wallClip(LocalPlayer player, HeldPose t, int invert, float partial) {
        if (!TurnCap.rules(true).bounce()) return Float.POSITIVE_INFINITY;
        CombatState s = CombatHolder.of(player);
        Phase phase = DebugPose.phase != null ? DebugPose.phase : s.phase;
        // only the cut and what follows it: a blade drawn back in the wind-up isn't stopped by the room around you
        if (phase != Phase.RELEASE && phase != Phase.RECOVERY) return Float.POSITIVE_INFINITY;
        AttackType type = DebugPose.phase != null ? DebugPose.type : s.type;
        var basis = Swing.basis(player.getViewYRot(partial), player.getViewXRot(partial));
        Vec3 eye = player.getEyePosition(partial);
        Vector3d hand = new Vector3d(t.pose().hand()).mul(invert, 1, 1);
        Vector3d tip = new Vector3d(t.pose().tip()).mul(invert, 1, 1);
        // the ground always stops the drawn blade (a low swing skims it)
        BlockHitResult hit = Bounce.clipInRoom(player.level(), player, eye, basis, hand, tip, false);
        return hit == null ? Float.POSITIVE_INFINITY : (float) Swing.toWorld(eye, basis, hand).distanceTo(hit.getLocation());
    }

    /** Camera space to the pose's (+z forward, right-handed weapon arm). */
    private static Vector3d toPose(Vector3f v, int invert) {
        return new Vector3d(v.x * invert, v.y, -v.z);
    }

    private static Vector3f fromPose(Vector3d v, int invert) {
        return new Vector3f((float) v.x * invert, (float) v.y, (float) -v.z);
    }
}
