package ol1v3.skirmish.client;

import java.util.ArrayList;
import java.util.List;
import ol1v3.skirmish.body.Severing;
import ol1v3.skirmish.config.SkirmishConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;

/**
 * How wounds change the way a body is drawn: the recoil of a fresh blow (the whole model tilts away from it about the
 * feet, which works for any model, also Fresh Animations' EMF ones), the parts it has lost (hidden on humanoid models),
 * a limp or a crawl without legs.
 *
 * @param severed the parts lost ({@link Severing} bits)
 * @param dx      the recoil's direction (world, horizontal)
 * @param dz      the recoil's direction
 * @param degrees how far it leans now
 */
public record WoundLook(int severed, float dx, float dz, float degrees) {
    private static final List<ModelPart> HIDDEN = new ArrayList<>();

    public static WoundLook of(LivingEntity entity, float partialTick) {
        int severed = Wounds.severed(entity.getId());
        Wounds.Flinch flinch = Wounds.flinch(entity.getId());
        float degrees = 0f, dx = 0f, dz = 0f;
        if (flinch != null && Minecraft.getInstance().level != null) {
            float age = Minecraft.getInstance().level.getGameTime() - flinch.start() + partialTick;
            // snaps away in two ticks, comes back over eight
            float f = age < 2f ? age / 2f : (float) Math.pow(Math.max(0f, 1f - (age - 2f) / 8f), 2);
            degrees = flinch.degrees() * f;
            dx = flinch.dx();
            dz = flinch.dz();
        }
        if (severed == 0 && degrees <= 0.01f) return null;
        return new WoundLook(severed, dx, dz, degrees);
    }

    /** In the renderer's frame right after it turned to the body's yaw (feet at the origin, entity scale applied). */
    public void tilt(LivingEntityRenderState state, PoseStack poseStack, float bodyRot) {
        if (state.deathTime > 0) return;
        int legs = Severing.legsLost(severed);
        if (legs >= 2) {
            // no legs: down on the ground, the body pitched forward, crawling
            poseStack.translate(0f, -0.72f * state.ageScale, 0f);
            poseStack.rotateDegrees(com.mojang.math.Axis.XP, 62f);
        } else if (legs == 1) {
            // one leg: leans to the side it lost
            poseStack.rotateDegrees(com.mojang.math.Axis.ZP, (severed & Severing.RIGHT_LEG) != 0 ? 7f : -7f);
        }
        if (degrees > 0.01f && SkirmishConfig.client().flinch.get()) {
            // the recoil is in world terms: back out of the body's yaw, lean, and turn back
            float yaw = 180f - bodyRot;
            poseStack.rotateDegrees(com.mojang.math.Axis.YP, -yaw);
            poseStack.rotate(new Quaternionf().rotateAxis((float) Math.toRadians(degrees), dz, 0f, -dx));
            poseStack.rotateDegrees(com.mojang.math.Axis.YP, yaw);
        }
    }

    /** Hides the parts this body has lost on a humanoid model, until {@link #restore()} (after it is drawn). */
    public void hide(HumanoidModel<?> model) {
        restore();
        if (severed == 0) return;
        if ((severed & Severing.ANY_HEAD) != 0) hide(model.head);
        if ((severed & Severing.RIGHT_ARM) != 0) hide(model.rightArm);
        if ((severed & Severing.LEFT_ARM) != 0) hide(model.leftArm);
        if ((severed & Severing.RIGHT_LEG) != 0) hide(model.rightLeg);
        if ((severed & Severing.LEFT_LEG) != 0) hide(model.leftLeg);
    }

    private static void hide(ModelPart part) {
        if (!part.visible) return;
        part.visible = false;
        HIDDEN.add(part);
    }

    public static void restore() {
        for (ModelPart part : HIDDEN) part.visible = true;
        HIDDEN.clear();
    }
}
