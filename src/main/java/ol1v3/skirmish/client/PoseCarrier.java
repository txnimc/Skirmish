package ol1v3.skirmish.client;

/** Added to living entities' render states by a mixin: the weapon pose to apply to their arms and held item this frame. */
public interface PoseCarrier {
    ThirdPersonAnimation.Pose skirmish$pose();

    void skirmish$setPose(ThirdPersonAnimation.Pose pose);

    WoundLook skirmish$wounds();

    void skirmish$setWounds(WoundLook wounds);

    Moves.Look skirmish$moves();

    /** A two-handed weapon in the main hand: the off-hand item isn't drawn. */
    boolean skirmish$offhandLocked();

    void skirmish$setOffhandLocked(boolean locked);

    void skirmish$setMoves(Moves.Look moves);
}
