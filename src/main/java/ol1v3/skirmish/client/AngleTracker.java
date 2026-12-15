package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.config.SkirmishConfig;

/**
 * The swing direction: the last direction the mouse moved, as in Mordhau. Turning is summed over a short window;
 * once it passes the deadzone the bigger axis picks the swing (up: overhead, down: underhand, left / right: a swing
 * from that side). With no movement for a while it falls back to the default direction.
 */
public final class DirectionTracker {
    private static double sumX;
    private static double sumY;
    private static AttackType current;
    private static int age = Integer.MAX_VALUE;

    private DirectionTracker() {
    }

    /** Called with the player's turn, in degrees (yaw to the right, pitch downwards). */
    public static void onTurn(double yawDegrees, double pitchDegrees) {
        sumX += yawDegrees;
        sumY += pitchDegrees;
        double deadzone = SkirmishConfig.client().deadzone.get().floatValue();
        if (Math.abs(sumX) < deadzone && Math.abs(sumY) < deadzone) return;
        if (Math.abs(sumX) >= Math.abs(sumY)) {
            current = sumX > 0 ? AttackType.RIGHT : AttackType.LEFT;
        } else {
            current = sumY < 0 ? AttackType.OVERHEAD : AttackType.UNDERHAND;
        }
        age = 0;
        sumX = 0;
        sumY = 0;
    }

    public static void tick() {
        sumX *= 0.5;
        sumY *= 0.5;
        if (age < Integer.MAX_VALUE) age++;
    }

    public static AttackType current() {
        if (current == null || age > SkirmishConfig.client().directionMemory.get()) return defaultDirection();
        return current;
    }

    /** Whether the direction comes from recent mouse movement (not the default). */
    public static boolean isFresh() {
        return current != null && age <= SkirmishConfig.client().directionMemory.get();
    }

    private static AttackType defaultDirection() {
        return switch (SkirmishConfig.client().defaultDirection.get()) {
            case LEFT -> AttackType.LEFT;
            case OVERHEAD -> AttackType.OVERHEAD;
            case UNDERHAND -> AttackType.UNDERHAND;
            default -> AttackType.RIGHT;
        };
    }

    /** For tests: forget the mouse. */
    public static void clear() {
        current = null;
        age = Integer.MAX_VALUE;
        sumX = 0;
        sumY = 0;
    }

    /** For tests: as if the mouse just moved that way. */
    public static void force(AttackType type) {
        current = type;
        age = 0;
    }
}
