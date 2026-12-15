package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.config.SkirmishConfig;

/**
 * The swing angle, as in Mordhau: the direction the mouse last moved is the side the next swing comes from, at any
 * angle. Turning is summed with a short decay; once the sum passes the deadzone its direction is the new angle (a clock
 * angle: up 0, right 90, down 180, left 270), which {@link Swing#clampAngle} then fits to the angles a swing can have.
 * With no movement for a while it falls back to the default angle.
 */
public final class AngleTracker {
    private static double sumX;
    private static double sumY;
    private static double raw = Double.NaN;
    private static int age = Integer.MAX_VALUE;

    private AngleTracker() {
    }

    /** Called with the player's turn, in degrees (yaw to the right, pitch downwards). */
    public static void onTurn(double yawDegrees, double pitchDegrees) {
        sumX += yawDegrees;
        sumY += pitchDegrees;
        double deadzone = SkirmishConfig.client().deadzone.get().floatValue();
        if (sumX * sumX + sumY * sumY < deadzone * deadzone) return;
        raw = (Math.toDegrees(Math.atan2(sumX, -sumY)) + 360) % 360;
        age = 0;
        // keep a little of the movement so a curving mouse turns the angle smoothly instead of jumping
        sumX *= 0.35;
        sumY *= 0.35;
    }

    public static void tick() {
        sumX *= 0.5;
        sumY *= 0.5;
        if (age < Integer.MAX_VALUE) age++;
    }

    /** The angle the next swing would come from. */
    public static int current() {
        return Swing.clampAngle(rawAngle());
    }

    /** Before clamping, for the HUD. */
    public static double rawAngle() {
        if (!isFresh()) return SkirmishConfig.client().defaultAngle.get();
        return raw;
    }

    /** A stab leans a little to the side the mouse last moved towards. */
    public static int stabLean() {
        if (!isFresh()) return 0;
        double side = Math.sin(Math.toRadians(raw));
        return (int) Math.round(side * 10);
    }

    /** Whether the angle comes from recent mouse movement (not the default). */
    public static boolean isFresh() {
        return !Double.isNaN(raw) && age <= SkirmishConfig.client().directionMemory.get();
    }

    /** For tests: forget the mouse. */
    public static void clear() {
        raw = Double.NaN;
        age = Integer.MAX_VALUE;
        sumX = 0;
        sumY = 0;
    }

    /** For tests: as if the mouse just moved towards that clock angle. */
    public static void force(double angle) {
        raw = ((angle % 360) + 360) % 360;
        age = 0;
    }
}
