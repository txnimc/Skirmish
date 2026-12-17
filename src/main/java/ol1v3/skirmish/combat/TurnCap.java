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
    public record Rules(boolean caps, float windupYaw, float windupPitch, float releaseYaw, float releasePitch, boolean bounce, float easeOut,
                        float stuckYaw, float stuckPitch) {
        public void write(RegistryFriendlyByteBuf buf) {
            buf.writeBoolean(caps);
            buf.writeFloat(windupYaw);
            buf.writeFloat(windupPitch);
            buf.writeFloat(releaseYaw);
            buf.writeFloat(releasePitch);
            buf.writeBoolean(bounce);
            buf.writeFloat(easeOut);
            buf.writeFloat(stuckYaw);
            buf.writeFloat(stuckPitch);
        }

        public static Rules read(RegistryFriendlyByteBuf buf) {
            return new Rules(buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readFloat());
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

        /** The phase's cap, or the stuck cap while the weapon is held in what it sank into. */
        public float yawCap(CombatState s) {
            return caps && s.stuck() ? stuckYaw : yawCap(s.phase);
        }

        public float pitchCap(CombatState s) {
            return caps && s.stuck() ? stuckPitch : pitchCap(s.phase);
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
            c.releaseYawCap.get().floatValue(), c.releasePitchCap.get().floatValue(), c.bounceOffBlocks.get(),
            c.turnEaseOut.get().floatValue(), c.stuckYawCap.get().floatValue(), c.stuckPitchCap.get().floatValue());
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

    /** Whether the look is capped now: winding up, cutting, or stuck in what the blade sank into. */
    public static boolean capped(CombatState s) {
        return capped(s.phase) || s.stuck();
    }

    /**
     * The cap on this state's yaw (degrees a second), or negative for none: the phase's own, or after an attack the
     * last one eased off through the recovery and {@link Rules#easeOut} seconds more (it grows as 1 / (1 - q)^2).
     */
    public static float yawCap(Rules r, CombatState s) {
        float c = r.yawCap(s);
        return c >= 0 || !r.caps() ? c : eased(s, s.easeYaw);
    }

    public static float pitchCap(Rules r, CombatState s) {
        float c = r.pitchCap(s);
        return c >= 0 || !r.caps() ? c : eased(s, s.easePitch);
    }

    private static float eased(CombatState s, float from) {
        if (from < 0 || s.easeTotal <= 0 || s.easeTick >= s.easeTotal) return -1;
        float k = 1f - s.easeTick / (float) s.easeTotal;
        return k < 0.1f ? -1 : from / (k * k);
    }

    /** Once a tick, after the state ticked: the aim follows the entity's look, capped for players. */
    public static void step(LivingEntity entity, CombatState s) {
        if (!capped(s)) {
            if (s.aiming) {
                // the attack is over: the caps ease off through what is left of the recovery and a little more
                Rules r = rules(entity.level().isClientSide());
                s.easeTick = 0;
                s.easeTotal = (s.phase == Phase.RECOVERY ? Math.max(0, s.length - s.tick) : 0) + Math.round(r.easeOut() * 20f);
            } else if (s.easeTick < s.easeTotal) {
                s.easeTick++;
            }
            s.aiming = false;
            return;
        }
        Rules capRules = rules(entity.level().isClientSide());
        s.easeYaw = capRules.yawCap(s);
        s.easePitch = capRules.pitchCap(s);
        s.easeTotal = 0;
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
            float yc = r.yawCap(s), pc = r.pitchCap(s);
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
