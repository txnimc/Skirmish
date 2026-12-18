package ol1v3.skirmish.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where the crosshair is, when a camera mod puts it somewhere other than along the player's own look (Shoulder Surfing:
 * a camera over the shoulder, often turned apart from the body). Attacks, parries, kicks and throws turn the body to
 * face what the crosshair is on, so they go where the player aims. Without such a mod it does nothing.
 */
public final class CrosshairAim {
    /** A camera mod's view of the crosshair. */
    public interface Source {
        /** The camera is the mod's own now. */
        boolean active();

        /** The point the crosshair is on (a hit) or, with nothing in range, the far end of its ray. */
        Vec3 target(LocalPlayer player, double range, float partialTick);

        /** Where the mod draws the crosshair, in GUI pixels from the screen centre (+y down); null: the centre. */
        default float[] screenOffset() {
            return null;
        }
    }

    private static Source source;

    private CrosshairAim() {
    }

    public static void set(Source s) {
        source = s;
    }

    public static boolean active() {
        return source != null && source.active();
    }

    /** Where the crosshair is drawn, in GUI pixels from the screen centre (+y down): the combat HUD goes there. */
    public static float[] screenOffset() {
        if (!active()) return ZERO;
        try {
            float[] o = source.screenOffset();
            return o == null ? ZERO : o;
        } catch (RuntimeException | LinkageError e) {
            ol1v3.skirmish.Skirmish.LOG.warn("Crosshair position failed, turned off", e);
            source = null;
            return ZERO;
        }
    }

    private static final float[] ZERO = {0f, 0f};

    /**
     * Turns the player to face the crosshair's target within {@code range}. {@code now}: also tell the server at
     * once (an intent about to be sent is judged with the new look).
     */
    public static void face(LocalPlayer player, double range, boolean now) {
        if (!active()) return;
        Vec3 target;
        try {
            target = source.target(player, range, 1f);
        } catch (RuntimeException | LinkageError e) {
            ol1v3.skirmish.Skirmish.LOG.warn("Crosshair aim failed, turned off", e);
            source = null;
            return;
        }
        if (target == null) return;
        Vec3 d = target.subtract(player.getEyePosition());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        if (flat < 1.0E-4 && Math.abs(d.y) < 1.0E-4) return;
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG);
        // the shorter way round, keeping the angle continuous so the body turns instead of spinning
        float newYaw = player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot());
        float newPitch = Math.clamp(pitch, -90f, 90f);
        if (Math.abs(newYaw - player.getYRot()) < 0.01f && Math.abs(newPitch - player.getXRot()) < 0.01f) return;
        player.setYRot(newYaw);
        player.setXRot(newPitch);
        player.setYHeadRot(newYaw);
        if (now && player.connection != null) {
            player.connection.send(new ServerboundMovePlayerPacket.Rot(newYaw, newPitch, player.onGround(), player.horizontalCollision));
        }
    }
}
