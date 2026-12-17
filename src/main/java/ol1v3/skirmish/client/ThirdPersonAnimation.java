package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.combat.TurnCap;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The attacks on humanoid models (players, zombies, skeletons...), from the same {@link HeldPose} as the first-person
 * view: the weapon arm reaches for the pose's hand, the torso turns with the swing, the weapon lies along the pose's
 * blade (by {@link ItemAim}) and two-handed weapons bring the other hand onto the grip or the shaft.
 *
 * <p>Model space: pixels, x to the entity's left, y down, -z forward; the neck at the origin.
 */
public final class ThirdPersonAnimation {
    /** The resting hold the attack blends from and back to: hand low in front, blade up and forward. */
    private static final HeldPose REST = new HeldPose(
        Swing.Pose.between(new Vector3d(0.30, -0.62, 0.30), new Vector3d(0.30, 0.05, 0.95)), new Vector3d(0, 0, 1), 0);
    /** How long the drawn weapon is (it isn't stretched in third person, only turned). */
    private static final double TP_REACH = 1.6;

    /** What the render state carries: the pose in the entity's look space, how much of it applies, and the grip. */
    public record Pose(HeldPose held, float weight, boolean twoHanded, WeaponClass.Grip grip, float pxPerBlock) {
    }

    private ThirdPersonAnimation() {
    }

    /** From LivingEntityRenderer.extractRenderState. */
    public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTick) {
        if (!(state instanceof PoseCarrier carrier)) return;
        carrier.skirmish$setPose(poseFor(entity, partialTick));
        carrier.skirmish$setWounds(WoundLook.of(entity, partialTick));
        carrier.skirmish$setMoves(Moves.look(entity, partialTick));
        carrier.skirmish$setOffhandLocked(ol1v3.skirmish.combat.TwoHanded.locksOffhand(entity));
    }

    private static Pose poseFor(LivingEntity entity, float partialTick) {
        CombatState s = CombatHolder.of(entity);
        boolean debug = DebugPose.phase != null && entity == Minecraft.getInstance().player;
        Phase phase = debug ? DebugPose.phase : s.phase;
        if (phase == Phase.IDLE) return null;
        WeaponClass weapon = WeaponClasses.client().get(entity.getMainHandItem());
        float p = debug ? DebugPose.progress : s.progress(partialTick);
        HeldPose held;
        if (debug) {
            held = HeldPose.of(phase, DebugPose.type, DebugPose.angle, p, REST, TP_REACH, DebugPose.impact());
        } else {
            // others are drawn swinging where their attack is aimed (turn capped), which is where it hits; the local
            // player along their own view, like in first person
            Matrix3d toView = s.aiming && entity != Minecraft.getInstance().player
                ? HeldPose.between(TurnCap.yaw(s, partialTick), TurnCap.pitch(s, partialTick), entity.getViewYRot(partialTick), entity.getViewXRot(partialTick))
                : null;
            held = HeldPose.anchored(s, partialTick, REST, TP_REACH, toView, entity.getViewYRot(partialTick), entity.getViewXRot(partialTick), false);
        }
        if (held == null) return null;
        float weight = switch (phase) {
            case WINDUP -> (float) Swing.smooth(p * 4f);
            case RECOVERY -> 1f - (float) Swing.smooth((p - 0.7f) / 0.3f);
            case FEINT -> 1f - (float) Swing.smooth(p);
            case PARRY -> (float) Swing.smooth(p * 5f) * (1f - (float) Swing.smooth((p - 0.85f) / 0.15f));
            case STAGGER -> (float) Math.sin(Math.min(1f, p) * Math.PI);
            default -> 1f;
        };
        boolean twoHanded = weapon != null && weapon.twoHanded();
        WeaponClass.Grip grip = weapon != null ? weapon.grip() : WeaponClass.Grip.ONE_HANDED;
        return new Pose(held, weight, twoHanded, grip, entity instanceof Player ? 17.07f : 16f);
    }

    // --- arms ----------------------------------------------------------------------------------------------------

    /** After the model's own setupAnim. */
    /** The model posed last, until it is drawn: Entity Model Features animates it again as it is drawn (see EmfCompat). */
    private static Model<?> lastModel;
    private static Object lastState;
    private static boolean reapplying;

    /** After another mod's animation of the model being drawn: the combat pose put back on top of it. */
    public static void reapply(net.minecraft.client.model.geom.ModelPart root) {
        if (reapplying || lastModel == null || lastModel.root() != root) return;
        reapplying = true;
        try {
            apply(lastModel, lastState);
        } finally {
            reapplying = false;
        }
    }

    /** The model has been drawn. */
    public static void drawn() {
        lastModel = null;
        lastState = null;
    }

    public static void apply(Model<?> model, Object state) {
        if (!(model instanceof HumanoidModel<?> humanoid) || !(state instanceof PoseCarrier carrier)) return;
        lastModel = model;
        lastState = state;
        WoundLook wounds = carrier.skirmish$wounds();
        if (wounds != null) wounds.hide(humanoid);
        else WoundLook.restore();
        Pose pose = carrier.skirmish$pose();
        if (pose == null || pose.weight <= 0f || !(state instanceof LivingEntityRenderState living)) {
            Moves.apply(humanoid, state, carrier.skirmish$moves());
            return;
        }
        HumanoidArm mainArm = state instanceof ArmedEntityRenderState armed ? armed.mainArm : HumanoidArm.RIGHT;
        float side = mainArm == HumanoidArm.RIGHT ? 1f : -1f;
        ModelPart arm = side > 0 ? humanoid.rightArm : humanoid.leftArm;
        ModelPart other = side > 0 ? humanoid.leftArm : humanoid.rightArm;
        float w = pose.weight;
        Mapping map = new Mapping(living, side, pose.pxPerBlock);

        Vector3f handTarget = map.point(pose.held.pose().hand());
        Vector3f bladeDir = map.direction(pose.held.pose().dir());

        // the torso turns with the hands: towards the start side when wound up, through to the other side
        float handSide = (float) (pose.held.pose().hand().x - 0.14);
        float twist = Math.clamp(handSide * 1.5f, -0.6f, 0.6f) * side; // + : weapon shoulder back
        humanoid.body.yRot = lerp(humanoid.body.yRot, twist, w);
        float t = humanoid.body.yRot;
        float scale = living.ageScale;
        humanoid.rightArm.z = (float) Math.sin(t) * 5f * scale;
        humanoid.rightArm.x = (float) -Math.cos(t) * 5f * scale;
        humanoid.leftArm.z = (float) -Math.sin(t) * 5f * scale;
        humanoid.leftArm.x = (float) Math.cos(t) * 5f * scale;

        Vector3f shoulder = new Vector3f(arm.x, arm.y, arm.z);
        // the arm points at the hand, leaning the way the blade goes (raised and back when wound up, out along the cut)
        Vector3f reach = new Vector3f(handTarget).sub(shoulder);
        if (reach.lengthSquared() < 1.0E-4f) reach.set(0, 1, 0);
        reach.normalize().add(new Vector3f(bladeDir).mul(0.55f)).normalize();
        aim(arm, reach, w);

        if (pose.twoHanded) {
            // the other hand on the grip below the first (a greatsword) or up the shaft (a polearm)
            Vector3f hand = new Vector3f(reach).mul(10f).add(shoulder);
            float along = pose.grip == WeaponClass.Grip.POLEARM ? -5.5f : -3.0f;
            Vector3f second = new Vector3f(bladeDir).mul(along).add(hand);
            Vector3f otherShoulder = new Vector3f(other.x, other.y, other.z);
            Vector3f toSecond = second.sub(otherShoulder);
            if (toSecond.lengthSquared() > 1.0E-4f) aim(other, toSecond.normalize(), w);
        }
        Moves.apply(humanoid, state, carrier.skirmish$moves());
    }

    /** Points a hanging arm (along +y) along {@code v}. */
    private static void aim(ModelPart arm, Vector3f v, float w) {
        float x = (float) -Math.acos(Math.clamp(v.y, -1f, 1f));
        float y = (float) Math.atan2(-v.x, -v.z);
        if (Math.abs(Math.sin(x)) < 1.0E-3) y = arm.yRot;
        arm.xRot = lerpAngle(arm.xRot, x, w);
        arm.yRot = lerpAngle(arm.yRot, y, w);
        arm.zRot = lerp(arm.zRot, 0f, w);
    }

    // --- the held item ----------------------------------------------------------------------------------------------

    private static Pose itemPose;
    private static float itemSide;
    private static LivingEntityRenderState itemState;

    /** From ItemInHandLayer, before the arm's item: asks {@link ItemAim} to lay the weapon along the pose. */
    public static void beginItem(Object state, HumanoidArm arm, PoseStack poseStack) {
        ItemAim.clear();
        itemPose = null;
        if (!(state instanceof PoseCarrier carrier) || !(state instanceof ArmedEntityRenderState armed) || arm != armed.mainArm) return;
        Pose pose = carrier.skirmish$pose();
        if (pose == null || pose.weight <= 0f) return;
        itemPose = pose;
        itemSide = arm == HumanoidArm.RIGHT ? 1f : -1f;
        itemState = armed;
        Matrix4f base = new Matrix4f(poseStack.last().pose());
        ItemAim.request(base, null, (grip, axis, edge, length) -> {
            Mapping map = new Mapping(itemState, itemSide, itemPose.pxPerBlock);
            // the model frame here is in blocks (pixels / 16)
            Vector3f dir = map.direction(itemPose.held.pose().dir());
            Vector3f lead = map.direction(itemPose.held.lead());
            float w = itemPose.weight;
            Vector3f d = new Vector3f(axis).lerp(dir, w).normalize();
            Vector3f l = new Vector3f(edge).lerp(lead, w);
            return new ItemAim.Target(grip, d, l, 0f, null, length);
        });
    }

    /** Just before the item is submitted: the hand is where the pose stack's origin is now. */
    public static void gripItem(PoseStack poseStack) {
        if (itemPose == null || !ItemAim.pending()) return;
        Matrix4f inv = new Matrix4f(ItemAim.base()).invert();
        Vector3f origin = new Matrix4f(inv).mul(poseStack.last().pose()).transformPosition(new Vector3f());
        ItemAim.grip(origin);
    }

    public static void endItem() {
        ItemAim.clear();
        itemPose = null;
        itemState = null;
    }

    /** From the entity's look space (blocks from the eyes, x right, y up, z forward) to its model space. */
    private static final class Mapping {
        private final Vec3Basis basis;
        private final float eyeY;
        private final float px;
        private final float side;

        Mapping(LivingEntityRenderState state, float side, float px) {
            this.basis = new Vec3Basis(state.yRot, state.xRot);
            // the eyes are a few pixels above the neck (more for a sneaking player, whose head drops)
            this.eyeY = -3.6f + (state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState h && h.isCrouching ? 4.2f : 0f);
            this.px = px;
            this.side = side;
        }

        Vector3f point(Vector3d look) {
            Vector3f d = direction(look);
            float len = (float) look.length() * px;
            return d.mul(len).add(0, eyeY, 0);
        }

        /** As a unit-length direction (point()'s scale aside). */
        Vector3f direction(Vector3d look) {
            Vector3d l = new Vector3d(look.x * side, look.y, look.z);
            Vector3d e = basis.toLocal(l); // entity-local: x left, y up, z forward
            Vector3f v = new Vector3f((float) e.x, (float) -e.y, (float) -e.z);
            float n = v.length();
            return n < 1.0E-6f ? v : v.div(n);
        }
    }

    /** The head's look relative to the body, as a basis. */
    private record Vec3Basis(Vector3d right, Vector3d up, Vector3d forward) {
        Vec3Basis(float yawDeg, float pitchDeg) {
            this(basis(yawDeg, pitchDeg));
        }

        private Vec3Basis(net.minecraft.world.phys.Vec3[] b) {
            this(new Vector3d(b[1].x, b[1].y, b[1].z), new Vector3d(b[2].x, b[2].y, b[2].z), new Vector3d(b[0].x, b[0].y, b[0].z));
        }

        private static net.minecraft.world.phys.Vec3[] basis(float yawDeg, float pitchDeg) {
            return Swing.basis(yawDeg, pitchDeg);
        }

        Vector3d toLocal(Vector3d l) {
            return new Vector3d(right).mul(l.x).add(new Vector3d(up).mul(l.y)).add(new Vector3d(forward).mul(l.z));
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float lerpAngle(float a, float b, float t) {
        float d = (float) Math.IEEEremainder(b - a, Math.PI * 2);
        return a + d * t;
    }
}
