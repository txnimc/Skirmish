package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.Phase;

/** For playtests: a fixed pose for the local player to take screenshots of ({@code phase} null: the real one). */
public final class DebugPose {
    public static Phase phase;
    public static AttackType type = AttackType.RIGHT;
    public static int angle = 90;
    public static float progress;
    /** A bounce's recovery: where the release hit the block (0 to 1), or negative for none. */
    public static float bounceAt = -1;

    private DebugPose() {
    }

    public static void set(Phase phase, AttackType type, int angle, float progress) {
        DebugPose.phase = phase;
        DebugPose.type = type;
        DebugPose.angle = angle;
        DebugPose.progress = progress;
        DebugPose.bounceAt = -1;
    }

    public static void off() {
        phase = null;
    }
}
