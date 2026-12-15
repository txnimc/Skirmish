package ol1v3.skirmish.combat;

/** Where an entity is in its attack or defence. Each phase has a length in ticks ({@link CombatState#length}). */
public enum Phase {
    /** Nothing going on: free to attack, parry or dodge. */
    IDLE,
    /** Drawing back for the attack. Can be feinted, morphed into another attack, or interrupted by a hit (flinch). */
    WINDUP,
    /** The blade is moving through its arc: the only phase that hits. */
    RELEASE,
    /** Following through. Late in it a new attack (a combo) or a parry can start. */
    RECOVERY,
    /** The parry window: an attack that lands now is parried. */
    PARRY,
    /** After a feint: a moment before anything else. */
    FEINT,
    /** Parried or flinched: no attack and no parry until it ends. */
    STAGGER;

    private static final Phase[] VALUES = values();

    public static Phase byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : IDLE;
    }

    /** Phases that animate an attack. */
    public boolean isAttack() {
        return this == WINDUP || this == RELEASE || this == RECOVERY;
    }
}
