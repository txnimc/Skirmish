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
    public record Pose(HeldPose held, float weight, boolean twoHanded, WeaponClass.Grip grip, float pxPerBlock, Phase phase,
                       ol1v3.skirmish.combat.AttackType type, float progress, float drawn, float hold) {
    }

    /**
     * A stab drawn back to the eye line, the elbow up and out, the point angled in at the target: the plainest tell a
     * stab can give (a blade aimed straight at the viewer is end on and can't be seen).
     */
    private static final HeldPose STAB_COCKED = new HeldPose(
        Swing.Pose.between(new Vector3d(0.42, 0.06, -0.16), new Vector3d(0.42 - 0.50, 0.06 - 0.32, -0.16 + 0.80)), new Vector3d(0, 1, 0), 0.6);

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
        ol1v3.skirmish.combat.AttackType type = debug ? DebugPose.type : s.type;
        float drawn = debug ? Math.min(1f, p * 1.1f) : phase == Phase.WINDUP ? Math.min(1f, HeldPose.drawn(s, partialTick) * 1.1f) : 1f;
        float hold = debug ? 0f : HeldPose.held(s, partialTick);
        if (type == ol1v3.skirmish.combat.AttackType.STAB && !s.couched) {
            // third person only (it hits nothing): the stab is drawn back beside the head, then thrust from there
            if (phase == Phase.WINDUP) held = held.blend(STAB_COCKED, Swing.smooth(drawn));
            else if (phase == Phase.RELEASE && p < 0.35f && s.impact == CombatState.IMPACT_NONE) held = STAB_COCKED.blend(held, Swing.smooth(p / 0.35f));
            else if (phase == Phase.FEINT) held = STAB_COCKED.blend(held, Swing.smooth(p));
        }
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
        return new Pose(held, weight, twoHanded, grip, entity instanceof Player ? 17.07f : 16f, phase, type, p, drawn, hold);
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
        if (!(state instanceof PoseCarrier carrier)) return;
        HumanoidModel<?> humanoid = model instanceof HumanoidModel<?> h ? h : null;
        Parts parts = humanoid != null ? Parts.of(humanoid) : Parts.illager(model);
        if (parts == null) return;
        lastModel = model;
        lastState = state;
        if (humanoid != null) {
            WoundLook wounds = carrier.skirmish$wounds();
            if (wounds != null) wounds.hide(humanoid);
            else WoundLook.restore();
        }
        Pose pose = carrier.skirmish$pose();
        if (pose == null || pose.weight <= 0f || !(state instanceof LivingEntityRenderState living)) {
            Moves.apply(parts, state, carrier.skirmish$moves());
            return;
        }
        if (humanoid == null) parts.showArms();
        HumanoidArm mainArm = state instanceof ArmedEntityRenderState armed ? armed.mainArm : HumanoidArm.RIGHT;
        float side = mainArm == HumanoidArm.RIGHT ? 1f : -1f;
        ModelPart arm = side > 0 ? parts.rightArm : parts.leftArm;
        ModelPart other = side > 0 ? parts.leftArm : parts.rightArm;
        float w = pose.weight;
        Mapping map = new Mapping(living, side, pose.pxPerBlock);

        Vector3f handTarget = map.point(pose.held.pose().hand());
        Vector3f bladeDir = map.direction(pose.held.pose().dir());

        // the torso turns with the hands: towards the start side when wound up, through to the other side
        float handSide = (float) (pose.held.pose().hand().x - 0.14);
        float twist = Math.clamp(handSide * 1.5f, -0.6f, 0.6f) * side; // + : weapon shoulder back
        parts.body.yRot = lerp(parts.body.yRot, twist, w);
        float t = parts.body.yRot;
        float scale = living.ageScale;
        parts.rightArm.z = (float) Math.sin(t) * 5f * scale;
        parts.rightArm.x = (float) -Math.cos(t) * 5f * scale;
        parts.leftArm.z = (float) -Math.sin(t) * 5f * scale;
        parts.leftArm.x = (float) Math.cos(t) * 5f * scale;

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
        body(parts, pose, side, other, living);
        Moves.apply(parts, state, carrier.skirmish$moves());
    }

    /** The parts a pose moves: a humanoid model's, or an illager's (vindicators), which has no common type with it. */
    record Parts(ModelPart head, ModelPart hat, ModelPart body, ModelPart rightArm, ModelPart leftArm,
                         ModelPart rightLeg, ModelPart leftLeg, ModelPart crossed) {
        static Parts of(HumanoidModel<?> m) {
            return new Parts(m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, null);
        }

        static Parts illager(Model<?> model) {
            if (!(model instanceof net.minecraft.client.model.monster.illager.IllagerModel<?>)) return null;
            ModelPart r = model.root();
            try {
                // the hat is the head's child here: it turns with the head by itself
                return new Parts(r.getChild("head"), null, r.getChild("body"), r.getChild("right_arm"), r.getChild("left_arm"),
                    r.getChild("right_leg"), r.getChild("left_leg"), r.getChild("arms"));
            } catch (java.util.NoSuchElementException e) {
                return null; // a model pack without these parts
            }
        }

        /** An illager attacking with its arms crossed (a vindicator that hasn't seen its target yet) uncrosses them. */
        void showArms() {
            if (crossed == null) return;
            crossed.visible = false;
            rightArm.visible = true;
            leftArm.visible = true;
        }
    }

    /**
     * The whole body behind the blow, read from the front: the coil of the wind-up (weight on the rear foot, leaning
     * back, the off hand out as a guard or, for a stab, reaching at the target), held while the wind-up lasts; the
     * lunge of the release (a step in, the body pitched forward, the off arm thrown back to balance it); the follow-
     * through easing out over the recovery. Positions are set from the model's own resting pose, so applying it twice
     * (Fresh Animations re-animates the model as it is drawn, see EmfCompat) gives the same result.
     */
    private static void body(Parts m, Pose pose, float side, ModelPart offArm, LivingEntityRenderState state) {
        float[] b = language(pose);
        float w = pose.weight;
        float lean = b[0], lunge = b[1], front = b[2], rear = b[3], offX = b[4], offOut = b[5], headX = b[6], twist = b[7];
        m.body.yRot = lerp(m.body.yRot, m.body.yRot + twist * side, w);
        m.body.xRot = lerp(m.body.xRot, lean, w);
        // leaning about the neck carries the hips back; the lunge carries everything forward (-z)
        float hipsBack = 12f * (float) Math.sin(lean);
        float hipsUp = 12f * (1f - (float) Math.cos(lean));
        ModelPart rearLeg = side > 0 ? m.rightLeg : m.leftLeg;
        ModelPart frontLeg = side > 0 ? m.leftLeg : m.rightLeg;
        for (ModelPart leg : new ModelPart[] {m.rightLeg, m.leftLeg}) {
            var init = leg.getInitialPose();
            leg.z = lerp(leg.z, init.z() + hipsBack - lunge, w);
            leg.y = lerp(leg.y, init.y() - hipsUp, w);
        }
        rearLeg.xRot = lerp(rearLeg.xRot, rear, w);
        frontLeg.xRot = lerp(frontLeg.xRot, front, w);
        for (ModelPart part : new ModelPart[] {m.head, m.hat, m.body}) {
            if (part != null) part.z = lerp(part.z, part.getInitialPose().z() - lunge, w);
        }
        // the arms were just placed by the twist above
        m.rightArm.z -= lunge * w;
        m.leftArm.z -= lunge * w;
        m.head.xRot = lerp(m.head.xRot, state.xRot * ((float) Math.PI / 180f) + headX, w);
        if (m.hat != null) m.hat.xRot = m.head.xRot;
        if (!pose.twoHanded && Math.abs(offX) + Math.abs(offOut) > 1.0E-3f) {
            offArm.xRot = lerp(offArm.xRot, offX, w);
            offArm.yRot = lerp(offArm.yRot, -offOut * side * 0.4f, w);
            offArm.zRot = lerp(offArm.zRot, -offOut * side, w);
        }
    }

    /**
     * lean (+ forward), lunge (pixels forward), front leg, rear leg (xRot, + back), off arm xRot (- raised forward),
     * off arm out, head xRot (+ chin down), extra twist (+ weapon shoulder back).
     */
    private static float[] language(Pose pose) {
        boolean stab = pose.type == ol1v3.skirmish.combat.AttackType.STAB;
        boolean over = pose.type == ol1v3.skirmish.combat.AttackType.OVERHEAD;
        boolean under = pose.type == ol1v3.skirmish.combat.AttackType.UNDERHAND;
        float[] coil = stab ? new float[] {-0.10f, 0f, -0.32f, 0.48f, -1.40f, 0.10f, 0.14f, 0.45f}
            : over ? new float[] {-0.16f, 0f, -0.22f, 0.32f, -0.75f, 0.25f, 0.12f, 0.05f}
            : under ? new float[] {0.08f, 0f, -0.25f, 0.35f, -0.65f, 0.35f, 0.18f, 0.10f}
            : new float[] {-0.07f, 0f, -0.18f, 0.32f, -0.85f, 0.30f, 0.10f, 0.12f};
        float[] lunge = stab ? new float[] {0.34f, 3.5f, -0.78f, 0.58f, 0.75f, 0.15f, 0.05f, -0.30f}
            : over ? new float[] {0.30f, 2.2f, -0.55f, 0.48f, 0.45f, 0.25f, 0.20f, 0f}
            : under ? new float[] {0.06f, 1.6f, -0.50f, 0.40f, 0.30f, 0.40f, 0.05f, 0f}
            : new float[] {0.14f, 1.6f, -0.45f, 0.38f, 0.35f, 0.55f, 0.08f, 0f};
        float[] guard = {-0.08f, 0f, -0.12f, 0.22f, -0.60f, 0.20f, 0.05f, 0f};
        float[] out = new float[8];
        switch (pose.phase) {
            case WINDUP -> {
                // drawn back at a natural speed, then held: the hold deepens the coil a little more
                float e = (float) Swing.smooth(pose.drawn);
                for (int i = 0; i < 8; i++) out[i] = coil[i] * e;
                out[0] -= 0.05f * pose.hold;
                out[7] += 0.12f * pose.hold * (stab ? 1f : 0.5f);
            }
            case RELEASE -> {
                float a = (float) Swing.smooth(Math.min(1f, pose.progress * 1.6f));
                for (int i = 0; i < 8; i++) out[i] = coil[i] + (lunge[i] - coil[i]) * a;
            }
            case RECOVERY -> {
                // the follow-through stays a moment, then the body settles back
                float r = 1f - (float) Swing.smooth((pose.progress - 0.25f) / 0.75f);
                for (int i = 0; i < 8; i++) out[i] = lunge[i] * r;
            }
            case FEINT -> {
                // a twitch towards the blow, then pulled back out of it
                float jab = (float) Math.sin(Math.min(1f, pose.progress / 0.45f) * Math.PI) * 0.35f;
                float settle = 1f - (float) Swing.smooth(pose.progress);
                for (int i = 0; i < 8; i++) out[i] = coil[i] * settle + lunge[i] * jab;
            }
            case PARRY -> System.arraycopy(guard, 0, out, 0, 8);
            case STAGGER -> {
                float k = (float) Math.sin(Math.min(1f, pose.progress) * Math.PI);
                out[0] = -0.24f * k;
                out[1] = -1.5f * k;
                out[2] = -0.3f * k;
                out[3] = 0.25f * k;
                out[4] = -1.1f * k;
                out[5] = 0.6f * k;
                out[6] = -0.2f * k;
            }
            default -> {
            }
        }
        return out;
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
