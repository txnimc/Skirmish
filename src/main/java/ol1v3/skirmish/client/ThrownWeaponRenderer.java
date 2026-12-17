package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import ol1v3.skirmish.throwing.ThrowStyle;
import ol1v3.skirmish.throwing.ThrownWeapon;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;

/**
 * Draws a thrown weapon from its item model: along its flight, turning end over end in the plane of the blade, its
 * point in the block when it sticks, flat on the ground when it comes to rest.
 */
public class ThrownWeaponRenderer extends EntityRenderer<ThrownWeapon, ThrownWeaponRenderer.State> {
    /** Item models are drawn a little over a block long; the weapon's point is this far from its middle. */
    private static final float SCALE = 1.1f, TIP = 0.62f;
    /** How far the leading edge or point goes into a block (a little over two texture pixels), and past a body's point. */
    private static final float DEPTH = 0.16f, BODY_DEPTH = 0.06f;
    private static final org.joml.Matrix4f MODEL = new org.joml.Matrix4f().rotateZ((float) Math.toRadians(-45)).scale(SCALE).rotateY((float) Math.PI);
    private final ItemModelResolver items;

    public static class State extends EntityRenderState {
        public final ItemStackRenderState item = new ItemStackRenderState();
        public float yRot, xRot, spin, shake;
        /** In a body: from where the entity is drawn to where it sits in the body this frame. */
        public double bodyX, bodyY, bodyZ;
        public byte mode;
        public ThrowStyle style = ThrowStyle.SPIN;
    }

    public ThrownWeaponRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.items = context.getItemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ThrownWeapon entity, State state, float partial) {
        super.extractRenderState(entity, state, partial);
        items.updateForNonLiving(state.item, entity.item(), ItemDisplayContext.FIXED, entity);
        state.yRot = entity.getYRot(partial);
        state.xRot = entity.getXRot(partial);
        state.spin = entity.spin(partial);
        state.mode = entity.mode();
        state.style = entity.style();
        state.shake = entity.shakeTime - partial;
        state.bodyX = state.bodyY = state.bodyZ = 0;
        if (state.mode == ThrownWeapon.BODY) {
            // follows the body smoothly (between ticks, as the body is drawn), not the weapon's own last position
            net.minecraft.world.entity.LivingEntity host = entity.host();
            if (host != null) {
                net.minecraft.world.phys.Vec3 at = entity.bodyPoint(host, partial).subtract(entity.getPosition(partial));
                state.bodyX = at.x;
                state.bodyY = at.y;
                state.bodyZ = at.z;
                state.yRot = entity.bodyYaw(host, partial);
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        if (state.mode == ThrownWeapon.LYING) {
            // flat on the ground, pointing the way it was going
            pose.translate(0f, 0.035f, 0f);
            pose.rotateDegrees(Axis.YP, state.yRot - 90f);
            pose.rotateDegrees(Axis.XP, 90f);
        } else {
            pose.translate(state.bodyX, state.bodyY, state.bodyZ);
            // +x along the flight
            pose.rotateDegrees(Axis.YP, state.yRot - 90f);
            pose.rotateDegrees(Axis.ZP, state.xRot);
            if (state.shake > 0f) pose.rotateDegrees(Axis.ZP, -Mth.sin(state.shake * 3f) * state.shake * 0.8f);
            pose.rotateDegrees(Axis.ZP, -state.spin);
            // a point-first weapon (and one stuck in a block or a body) has its leading part where the entity is: the
            // part of this model farthest along the flight at this turn, sunk in by DEPTH
            if (state.mode == ThrownWeapon.STUCK || state.mode == ThrownWeapon.BODY || state.style == ThrowStyle.POINT) {
                float depth = state.mode == ThrownWeapon.STUCK ? DEPTH : state.mode == ThrownWeapon.BODY ? BODY_DEPTH : 0f;
                pose.translate(-leading(state.item) + depth, 0f, 0f);
            }
        }
        // the item sprite runs from the grip (bottom left) to the point (top right)
        pose.rotateDegrees(Axis.ZP, -45f);
        pose.scale(SCALE, SCALE, SCALE);
        // the flat (inventory) model, as an item frame shows it: undo the frame's half turn
        pose.rotateDegrees(Axis.YP, 180f);
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    /** How far the model reaches ahead along the flight (+x, after the turn) from where it is drawn. */
    private static float leading(ItemStackRenderState item) {
        float[] max = {Float.NEGATIVE_INFINITY};
        org.joml.Vector3f p = new org.joml.Vector3f();
        item.visitExtents(v -> max[0] = Math.max(max[0], MODEL.transformPosition(p.set(v)).x));
        return Float.isFinite(max[0]) ? max[0] : TIP;
    }

    @Override
    public boolean shouldRender(ThrownWeapon entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z, float partial) {
        // just out of your own hand it would fill the view in first person: the hand's own animation shows it go
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        if (entity.tickCount < 3 && entity.getOwner() == mc.getCameraEntity() && firstPerson) return false;
        // one stuck in you is not drawn through your own eyes (it is in third person and for everyone else)
        if (firstPerson && entity.mode() == ThrownWeapon.BODY && entity.host() == mc.getCameraEntity()) return false;
        return super.shouldRender(entity, frustum, x, y, z, partial);
    }

    @Override
    protected AABB getBoundingBoxForCulling(ThrownWeapon entity, float partial) {
        return super.getBoundingBoxForCulling(entity, partial).inflate(1.0);
    }
}
