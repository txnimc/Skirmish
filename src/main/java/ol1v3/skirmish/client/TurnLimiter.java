package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.TurnCap;
import net.minecraft.client.player.LocalPlayer;

/**
 * The client half of the turn caps: the mouse turns the view no faster than the cap while the local player winds up
 * or swings. The allowance fills with real time (a smooth limit at any frame rate, no stepping per tick); what is left
 * unspent carries over only up to a quarter of a tick's worth, so a flick after holding still can't spend more than
 * the server allows (it allows a quarter more than the cap per tick).
 */
public final class TurnLimiter {
    private static long last;
    private static boolean active;
    private static double yawBudget, pitchBudget;

    private TurnLimiter() {
    }

    /** The turn (degrees) the mouse asks for; returns the allowed one, or null when it is allowed as it is. */
    public static double[] limit(LocalPlayer player, double yaw, double pitch) {
        long now = System.nanoTime();
        double dt = active ? Math.clamp((now - last) / 1.0E9, 0.0, 0.05) : 0.0;
        last = now;
        CombatState s = CombatHolder.of(player);
        TurnCap.Rules rules = TurnCap.rules(true);
        float yc = TurnCap.yawCap(rules, s), pc = TurnCap.pitchCap(rules, s);
        if (DebugPose.phase != null || (yc < 0 && pc < 0)) {
            active = false;
            return null;
        }
        if (!active) {
            yawBudget = yc / 20.0 * 0.25;
            pitchBudget = pc / 20.0 * 0.25;
            active = true;
        }
        double y = yaw, p = pitch;
        if (yc >= 0) {
            yawBudget = Math.min(yc / 20.0 * 0.25, yawBudget) + yc * dt;
            y = Math.clamp(yaw, -yawBudget, yawBudget);
            yawBudget -= Math.abs(y);
        }
        if (pc >= 0) {
            pitchBudget = Math.min(pc / 20.0 * 0.25, pitchBudget) + pc * dt;
            p = Math.clamp(pitch, -pitchBudget, pitchBudget);
            pitchBudget -= Math.abs(p);
        }
        return y == yaw && p == pitch ? null : new double[] {y, p};
    }
}
