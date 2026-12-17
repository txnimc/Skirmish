package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import ol1v3.skirmish.body.Severing;
import ol1v3.skirmish.config.SkirmishConfig;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Severed heads and limbs: the very model part of the mob that lost it (its own texture, also a resource pack's), thrown
 * off by the blow, tumbling, bouncing and lying on the ground for a while, bleeding a little at first.
 */
public final class Gibs {
    private static final int MAX = 48;
    private static final Deque<Gib> GIBS = new ArrayDeque<>();

    private static final class Gib {
        final ModelPart part;
        final Identifier texture;
        final Vector3f center;   // the part's middle, from its pivot, in model pixels
        final float scale;
        final int color;
        final boolean liquid;
        Vec3 pos, prevPos, vel;
        Quaternionf rot = new Quaternionf(), prevRot = new Quaternionf();
        Vector3f spin;
        int age;
        boolean resting;

        Gib(ModelPart part, Identifier texture, Vector3f center, float scale, Vec3 pos, Vec3 vel, Vector3f spin, Quaternionf rot, int color, boolean liquid) {
            this.part = part;
            this.texture = texture;
            this.center = center;
            this.scale = scale;
            this.pos = this.prevPos = pos;
            this.vel = vel;
            this.spin = spin;
            this.rot = rot;
            this.prevRot = new Quaternionf(rot);
            this.color = color;
            this.liquid = liquid;
        }
    }

    private Gibs() {
    }

    /** Throws off the part {@code bit} of the entity, along {@code cut}. */
    public static void spawn(LivingEntity entity, int bit, Vec3 cut, int bloodColor, boolean liquid) {
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<? super LivingEntity, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> living) || !(living.getModel() instanceof HumanoidModel<?> model)) return;
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?> r = (LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?>) living;
        LivingEntityRenderState state = r.createRenderState(entity, 1f);
        Identifier texture = r.getTextureLocation(state);
        float scale = state.scale * state.ageScale;
        ModelPart part;
        Vector3f center, pivot;
        switch (bit) {
            case Severing.HEAD -> {
                part = model.head;
                center = new Vector3f(0, -4, 0);
                pivot = new Vector3f(0, 24, 0);
            }
            case Severing.RIGHT_ARM -> {
                part = model.rightArm;
                center = new Vector3f(-1, 4, 0);
                pivot = new Vector3f(-5, 22, 0);
            }
            case Severing.LEFT_ARM -> {
                part = model.leftArm;
                center = new Vector3f(1, 4, 0);
                pivot = new Vector3f(5, 22, 0);
            }
            case Severing.RIGHT_LEG -> {
                part = model.rightLeg;
                center = new Vector3f(0, 6, 0);
                pivot = new Vector3f(-1.9f, 12, 0);
            }
            case Severing.LEFT_LEG -> {
                part = model.leftLeg;
                center = new Vector3f(0, 6, 0);
                pivot = new Vector3f(1.9f, 12, 0);
            }
            default -> {
                return;
            }
        }
        // where the part is on the body (pixels in the model's frame: x to the mob's left, y up from the feet)
        float yaw = (float) Math.toRadians(-entity.yBodyRot);
        Vec3 local = new Vec3(pivot.x / 16f * scale, (pivot.y - center.y) / 16f * scale, 0);
        Vec3 at = entity.position().add(local.yRot(yaw));
        RandomSource random = entity.getRandom();
        Vec3 flat = new Vec3(cut.x, 0, cut.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(random.nextGaussian(), 0, random.nextGaussian()).normalize() : flat.normalize();
        Vec3 vel = flat.scale(0.12 + random.nextFloat() * 0.1).add(0, bit == Severing.HEAD ? 0.28 : 0.2, 0);
        Vector3f spin = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).mul(0.35f);
        Quaternionf rot = new Quaternionf().rotateY((float) Math.toRadians(180 - entity.yBodyRot));
        GIBS.addLast(new Gib(part, texture, center, scale, at, vel, spin, rot, bloodColor, liquid));
        while (GIBS.size() > MAX) GIBS.removeFirst();
    }

    public static int count() {
        return GIBS.size();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) {
            if (mc.level == null) GIBS.clear();
            return;
        }
        int life = SkirmishConfig.client().partSeconds.get() * 20;
        for (Iterator<Gib> it = GIBS.iterator(); it.hasNext(); ) {
            Gib g = it.next();
            if (++g.age > life) {
                it.remove();
                continue;
            }
            g.prevPos = g.pos;
            g.prevRot = new Quaternionf(g.rot);
            if (g.resting) continue;
            Vec3 vel = g.vel.add(0, -0.045, 0);
            Vec3 next = g.pos.add(vel);
            double radius = 0.12 * g.scale;
            double floor = floorBelow(mc, next, radius);
            if (next.y - radius < floor) {
                next = new Vec3(next.x, floor + radius, next.z);
                if (Math.abs(vel.y) < 0.08 && vel.horizontalDistanceSqr() < 0.002) {
                    g.resting = true;
                    // settle flat: keep the yaw it came to rest with, lie on a side
                    g.rot = settle(g.rot);
                } else {
                    vel = new Vec3(vel.x * 0.55, -vel.y * 0.3, vel.z * 0.55);
                    g.spin.mul(0.6f);
                }
            } else if (blocked(mc, next)) {
                vel = new Vec3(-vel.x * 0.3, vel.y, -vel.z * 0.3);
                next = g.pos;
            }
            g.pos = next;
            g.vel = vel.scale(0.98);
            g.rot = new Quaternionf().rotateXYZ(g.spin.x, g.spin.y, g.spin.z).mul(g.rot);
            // a little blood from the cut end while it flies
            if (g.liquid && g.age < 40 && g.age % 3 == 0 && mc.level != null) {
                Wounds.drop(mc, g.pos, new Vec3(0, -0.02, 0), g.color, true, 0.05f, 1);
            }
        }
    }

    private static Quaternionf settle(Quaternionf rot) {
        Vector3f fwd = rot.transform(new Vector3f(0, 0, 1));
        float yaw = (float) Math.atan2(fwd.x, fwd.z);
        return new Quaternionf().rotateY(yaw).rotateZ((float) Math.toRadians(90));
    }

    private static double floorBelow(Minecraft mc, Vec3 p, double radius) {
        BlockPos pos = BlockPos.containing(p.x, p.y - radius, p.z);
        VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
        if (shape.isEmpty()) return Double.NEGATIVE_INFINITY;
        return pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    private static boolean blocked(Minecraft mc, Vec3 p) {
        BlockPos pos = BlockPos.containing(p);
        VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
        return !shape.isEmpty() && shape.bounds().move(pos).contains(p);
    }

    public static void submit(LevelSubmitContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (GIBS.isEmpty() || mc.level == null) return;
        Vec3 cam = context.levelState().cameraRenderState.pos;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        int life = SkirmishConfig.client().partSeconds.get() * 20;
        for (Gib g : GIBS) {
            Vec3 at = g.prevPos.lerp(g.pos, partial);
            if (at.distanceToSqr(cam) > 64 * 64) continue;
            PoseStack poseStack = context.poseStack();
            poseStack.pushPose();
            // the last second: sink into the ground
            float sink = Math.max(0, g.age + partial - (life - 20)) / 20f;
            poseStack.translate(at.x - cam.x, at.y - cam.y - sink * 0.3 * g.scale, at.z - cam.z);
            poseStack.rotate(new Quaternionf(g.prevRot).slerp(g.rot, partial));
            poseStack.scale(-g.scale, -g.scale, g.scale);
            // turn about the part's middle, not its joint
            poseStack.translate(-g.center.x / 16f, -g.center.y / 16f, -g.center.z / 16f);
            int light = LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(at));
            ModelPart part = g.part;
            context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(g.texture), (pose, buffer) -> {
                PartPose saved = part.storePose();
                boolean visible = part.visible;
                part.loadPose(PartPose.ZERO);
                part.visible = true;
                PoseStack ps = new PoseStack();
                ps.last().set(pose);
                part.render(ps, buffer, light, OverlayTexture.NO_OVERLAY);
                part.loadPose(saved);
                part.visible = visible;
            });
            poseStack.popPose();
        }
    }
}
