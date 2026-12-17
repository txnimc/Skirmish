package ol1v3.skirmish.body;

/** The parts a body can lose, as bits of {@code CombatState.severed} (and the Hit / Severed packets). */
public final class Severing {
    public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
    /** The head was smashed, not cut off: hidden, but nothing flies. */
    public static final int HEAD_CRUSHED = 32;
    public static final int ANY_HEAD = HEAD | HEAD_CRUSHED;
    public static final int LEGS = RIGHT_LEG | LEFT_LEG;

    private Severing() {
    }

    /** The limb of that part on that side (right: the body's own right), or 0 for the head and torso. */
    public static int limb(BodyPart part, boolean right) {
        return switch (part) {
            case ARM -> right ? RIGHT_ARM : LEFT_ARM;
            case LEG -> right ? RIGHT_LEG : LEFT_LEG;
            default -> 0;
        };
    }

    public static int legsLost(int mask) {
        return Integer.bitCount(mask & LEGS);
    }
}
