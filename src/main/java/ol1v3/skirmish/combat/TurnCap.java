package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Turn caps: how fast an attacker's swing can turn with their view during the wind-up and the release (degrees a
 * second, yaw and pitch apart). The swing is aimed by {@link CombatState#aimYaw} / {@link CombatState#aimPitch},
 * which follow the entity's look but no faster than the cap: the server traces with it, so turning faster gets
 * nothing. The client caps the mouse the same way ({@code client/TurnLimiter}), so the view and the aim stay together.
 */
public final class TurnCap {
    /** The rules the client needs to know, sent by the server on join (its config decides). */
    public record Rules(boolean caps, float windupYaw, float windupPitch, float releaseYaw, float releasePitch, boolean bounce) {
        public void write(RegistryFriendlyByteBuf buf) {
            buf.writeBoolean(caps);
            buf.writeFloat(windupYaw);
            buf.writeFloat(windupPitch);
            buf.writeFloat(releaseYaw);
            buf.writeFloat(releasePitch);
            buf.writeBoolean(bounce);
        }

        public static Rules read(RegistryFriendlyByteBuf buf) {
            return new Rules(buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
        }

        /** Degrees a second the yaw may turn in this phase, or a negative number when it isn't capped. */
        public float yawCap(Phase phase) {
            if (!caps) return -1;
            return phase == Phase.WINDUP ? windupYaw : phase == Phase.RELEASE ? releaseYaw : -1;
        }

        public float pitchCap(Phase phase) {
            if (!caps) return -1;
            return phase == Phase.WINDUP ? windupPitch : phase == Phase.RELEASE ? releasePitch : -1;
        }
    }

    /** The server allows this much more than the cap in one tick: frames and ticks don't line up exactly. */
    public static final float SERVER_SLACK = 1.25f;

    private static Rules client;

    private TurnCap() {
    }

    public static Rules fromConfig() {
        SkirmishConfig.Common c = SkirmishConfig.common();
        return new Rules(c.turnCaps.get(), c.windupYawCap.get().floatValue(), c.windupPitchCap.get().floatValue(),
            c.releaseYawCap.get().floatValue(), c.releasePitchCap.get().floatValue(), c.bounceOffBlocks.get());
    }

    /** The rules in effect: the server's config, or on a client what the server sent. */
    public static Rules rules(boolean clientSide) {
        return clientSide && client != null ? client : fromConfig();
    }

    public static void setClient(Rules rules) {
        client = rules;
    }

    /** Whether the look is capped in this phase. */
    public static boolean capped(Phase phase) {
        return phase == Phase.WINDUP || phase == Phase.RELEASE;
    }

    /** Once a tick, after the state ticked: the aim follows the entity's look, capped for players. */
    public static void step(LivingEntity entity, CombatState s) {
        if (!capped(s.phase)) {
            s.aiming = false;
            return;
        }
        float yaw = entity.getYRot();
        float pitch = entity.getXRot();
        if (!s.aiming) {
            s.aimYaw = s.prevAimYaw = yaw;
            s.aimPitch = s.prevAimPitch = pitch;
            s.aiming = true;
            return;
        }
        s.prevAimYaw = s.aimYaw;
        s.prevAimPitch = s.aimPitch;
        float dy = Mth.wrapDegrees(yaw - s.aimYaw);
        float dp = pitch - s.aimPitch;
        if (entity instanceof Player) {
            Rules r = rules(entity.level().isClientSide());
            float yc = r.yawCap(s.phase), pc = r.pitchCap(s.phase);
            float slack = entity.level().isClientSide() ? 1f : SERVER_SLACK;
            if (yc >= 0) dy = Math.clamp(dy, -yc / 20f * slack, yc / 20f * slack);
            if (pc >= 0) dp = Math.clamp(dp, -pc / 20f * slack, pc / 20f * slack);
        }
        s.aimYaw += dy;
        s.aimPitch = Math.clamp(s.aimPitch + dp, -90f, 90f);
    }

    /** The aim {@code f} of the way through this tick (0: where it was a tick ago). */
    public static float yaw(CombatState s, float f) {
        return s.prevAimYaw + Mth.wrapDegrees(s.aimYaw - s.prevAimYaw) * f;
    }

    public static float pitch(CombatState s, float f) {
        return s.prevAimPitch + (s.aimPitch - s.prevAimPitch) * f;
    }
}
