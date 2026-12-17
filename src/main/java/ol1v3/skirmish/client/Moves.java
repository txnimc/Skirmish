package ol1v3.skirmish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Kicks;
import ol1v3.skirmish.network.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The body moves that aren't the weapon: kicks (a leg up and out), shield bashes (the shield arm driven forward) and
 * a mob's raised shield (vanilla only poses players' shields). Third person on the models, first person as a push of
 * the shield and a dip of the view.
 */
public final class Moves {
    /** What a render state needs: how far into a kick or bash (0 none, then 0..1), and which arm holds up a shield. */
    public record Look(float kick, boolean bash, HumanoidArm shieldArm, float hurl) {
    }

    /** Playtests: holds every mob in a kick or bash at this point (null: off). */
    public static Float debugLift;
    public static boolean debugBash;

    private Moves() {
    }

    /** From the server: someone began a kick or bash, or their shield broke. */
    public static void onMove(Minecraft mc, Payloads.Move move) {
        if (mc.level == null) return;
        if (!(mc.level.getEntity(move.entityId()) instanceof LivingEntity living)) return;
        CombatState s = CombatHolder.of(living);
        switch (move.kind()) {
            case Payloads.Move.KICK, Payloads.Move.BASH -> {
                if (living == mc.player && s.kick >= 0) return; // predicted already
                s.kick = 0;
                s.bash = move.kind() == Payloads.Move.BASH;
            }
            case Payloads.Move.THROW -> {
                if (living == mc.player && s.throwing >= 0) return;
                s.throwing = 0;
            }
            case Payloads.Move.GUARD_BROKEN -> {
                if (living == mc.player) {
                    Wounds.kickTicks = 4;
                    Wounds.kickStrength = 2.5f;
                }
            }
            default -> {
                if (move.kind() >= Payloads.Move.THROW_HELD) {
                    s.throwing = 0;
                    s.throwHold = move.kind() - Payloads.Move.THROW_HELD;
                }
            }
        }
    }

    /** 0 to 1 to 0 over a kick: up to the hit, held a moment, then back. */
    public static float lift(CombatState s, float partial) {
        if (s.kick < 0) return 0f;
        float t = s.kick + partial;
        float hit = Kicks.hitTick(s.bash), length = Kicks.length(s.bash);
        if (t <= hit) return smooth(t / hit);
        if (t <= hit + 2) return 1f;
        return 1f - smooth((t - hit - 2) / (length - hit - 2));
    }

    /**
     * The throwing arm over a throw, in radians of the arm's pitch: drawn back over the shoulder to the release, then
     * whipped forward and down, and back to rest. NaN when not throwing.
     */
    public static float hurl(CombatState s, float partial) {
        if (s.throwing < 0) return Float.NaN;
        float t = s.throwing + partial;
        float release = ol1v3.skirmish.throwing.Throws.RELEASE, length = ol1v3.skirmish.throwing.Throws.LENGTH;
        // a mob's tell: held drawn back
        if (s.throwHold > 0 && t >= release - 1) return -3.0f;
        if (t <= release - 1) return -3.0f * smooth(t / (release - 1)); // drawn back, the hand behind the head
        if (t <= release + 1) return -3.0f + 2.6f * smooth((t - release + 1) / 2f); // the throw
        return -0.4f * (1f - smooth((t - release - 1) / (length - release - 1)));
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3 - 2 * x);
    }

    // --- third person -----------------------------------------------------------------------------------------------

    public static Look look(LivingEntity entity, float partial) {
        CombatState s = CombatHolder.of(entity);
        float kick = lift(s, partial);
        boolean bash = s.bash;
        if (debugLift != null && !(entity instanceof Player)) {
            kick = debugLift;
            bash = debugBash;
        }
        HumanoidArm shieldArm = null;
        if (!(entity instanceof Player) && entity.isUsingItem() && entity.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) {
            shieldArm = entity.getUsedItemHand() == InteractionHand.MAIN_HAND ? entity.getMainArm() : entity.getMainArm().getOpposite();
        }
        float hurl = hurl(s, partial);
        if (kick <= 0f && shieldArm == null && Float.isNaN(hurl)) return null;
        return new Look(kick, bash, shieldArm, hurl);
    }

    /** After the model's own setupAnim (and the weapon pose). */
    static void apply(ThirdPersonAnimation.Parts model, Object state, Look look) {
        if (look == null) return;
        model.showArms();
        HumanoidArm mainArm = state instanceof ArmedEntityRenderState armed ? armed.mainArm : HumanoidArm.RIGHT;
        if (look.shieldArm != null) {
            ModelPart arm = look.shieldArm == HumanoidArm.RIGHT ? model.rightArm() : model.leftArm();
            boolean right = look.shieldArm == HumanoidArm.RIGHT;
            // vanilla's player blocking pose: the shield across the chest, following the head a little
            // (from a hanging arm: a zombie's own pose holds its arms out, which would lift the shield over its head)
            arm.xRot = -0.9424779f + Math.clamp(model.head().xRot, (float) (-Math.PI * 4.0 / 9.0), 0.43633232f);
            arm.yRot = (right ? -30f : 30f) * (float) (Math.PI / 180.0) + Math.clamp(model.head().yRot, (float) (-Math.PI / 6), (float) (Math.PI / 6));
            arm.zRot = 0f;
        }
        float side = mainArm == HumanoidArm.RIGHT ? 1f : -1f;
        if (!Float.isNaN(look.hurl)) {
            // the throwing arm: back over the shoulder and through, the body turning into it
            ModelPart arm = mainArm == HumanoidArm.RIGHT ? model.rightArm() : model.leftArm();
            arm.xRot = look.hurl;
            arm.yRot = 0f;
            arm.zRot = 0.1f * side;
            float wind = Math.clamp(-look.hurl / 3f, 0f, 1f);
            model.body().yRot = (0.35f * wind - 0.2f * (1f - wind)) * side;
        }
        float k = look.kick;
        if (k <= 0f) return;
        if (look.bash) {
            // the shield arm driven straight out, the shoulder behind it
            ModelPart arm = mainArm == HumanoidArm.RIGHT ? model.leftArm() : model.rightArm();
            arm.xRot = lerp(arm.xRot, -1.5f, k);
            arm.yRot = lerp(arm.yRot, 0.2f * side, k);
            arm.zRot = lerp(arm.zRot, 0f, k);
            model.body().yRot = lerp(model.body().yRot, 0.45f * side, k);
        } else {
            // a front kick with the leg on the weapon side, leaning back into it
            ModelPart leg = mainArm == HumanoidArm.RIGHT ? model.rightLeg() : model.leftLeg();
            ModelPart other = mainArm == HumanoidArm.RIGHT ? model.leftLeg() : model.rightLeg();
            leg.xRot = lerp(leg.xRot, -1.45f, k);
            leg.yRot = lerp(leg.yRot, 0f, k);
            other.xRot = lerp(other.xRot, 0.15f, k);
            model.body().xRot = lerp(model.body().xRot, -0.12f, k);
            model.head().xRot += 0.12f * k;
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // --- first person -----------------------------------------------------------------------------------------------

    /** Before a hand is drawn in first person: the shield pushed out in a bash, both hands dipping in a kick. */
    public static void firstPerson(PoseStack poseStack, InteractionHand hand, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        CombatState s = CombatHolder.of(mc.player);
        float h = hurl(s, partial);
        if (!Float.isNaN(h) && hand == InteractionHand.MAIN_HAND) {
            // drawn up and back past the view, then thrown forward
            float back = Math.clamp(-h / 3f, 0f, 1f);
            poseStack.translate(0f, 0.35f * back, 0.25f * back - 0.15f * (1f - back));
            poseStack.rotateDegrees(Axis.XP, 70f * back);
        }
        float k = lift(s, partial);
        if (k <= 0f) return;
        boolean offhand = hand == InteractionHand.OFF_HAND;
        float side = mc.player.getMainArm() == HumanoidArm.RIGHT ? 1f : -1f; // the off hand is on the other side
        if (s.bash && offhand) {
            poseStack.translate(0.22f * side * k, 0.06f * k, -0.38f * k);
            poseStack.rotateDegrees(Axis.YP, -12f * side * k);
        } else if (!s.bash) {
            poseStack.translate(0f, -0.12f * k, 0.06f * k);
        }
    }

    /** The view, during your own kick: a glance down at the foot. */
    public static void view(PoseStack poseStack, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        CombatState s = CombatHolder.of(mc.player);
        if (s.kick < 0) return;
        float k = lift(s, partial);
        poseStack.rotateDegrees(Axis.XP, (s.bash ? 2.5f : 4f) * k);
    }
}
