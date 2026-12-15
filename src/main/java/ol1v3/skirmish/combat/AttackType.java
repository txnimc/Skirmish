package ol1v3.skirmish.combat;

/**
 * The five attacks. The four swings are named after where the blade comes from, as seen by the attacker: an overhead
 * comes down from above, a {@link #LEFT} swing comes from the attacker's left and sweeps to the right.
 */
public enum AttackType {
    OVERHEAD,
    LEFT,
    RIGHT,
    UNDERHAND,
    STAB;

    private static final AttackType[] VALUES = values();

    public boolean isSwing() {
        return this != STAB;
    }

    public static AttackType byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : RIGHT;
    }

    /** The same attack seen by the one being attacked: left and right swap sides. */
    public AttackType mirrored() {
        return switch (this) {
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            default -> this;
        };
    }
}
