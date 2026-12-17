package ol1v3.skirmish.fighter;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * How good a fighter is. The tier sets the baseline of every skill (how quickly it reads your attacks, how often it
 * parries, feints, dodges and chains), which a class can raise or lower.
 */
public enum Tier implements StringRepresentable {
    /** Shambling rabble: swings when it gets close, never defends. */
    FODDER("fodder", 14, 0.0f, 0.0f, 0.0f, 0.1f, 0.0f, 1.0f),
    /** Knows the basics: blocks now and then, sometimes follows up. */
    TRAINED("trained", 9, 0.3f, 0.05f, 0.05f, 0.3f, 0.12f, 1.1f),
    /** Reads you: parries most attacks, feints, steps back, varies its timing. */
    VETERAN("veteran", 6, 0.6f, 0.22f, 0.15f, 0.45f, 0.25f, 1.3f),
    /** A duelist: late, sure parries, ripostes, baits your parry with feints and adapts to how you fight. */
    ELITE("elite", 4, 0.82f, 0.35f, 0.25f, 0.6f, 0.35f, 1.6f);

    public static final Codec<Tier> CODEC = StringRepresentable.fromEnum(Tier::values);
    private final String name;
    /** Ticks it takes to see a wind-up coming. */
    public final int reaction;
    public final float parry, feint, dodge, combo, tempo, health;

    Tier(String name, int reaction, float parry, float feint, float dodge, float combo, float tempo, float health) {
        this.name = name;
        this.reaction = reaction;
        this.parry = parry;
        this.feint = feint;
        this.dodge = dodge;
        this.combo = combo;
        this.tempo = tempo;
        this.health = health;
    }

    /** How many times the weapon's wind-up this tier takes (config: fodder slow and plain, elite as quick as a player). */
    public float windup() {
        var c = ol1v3.skirmish.config.SkirmishConfig.common();
        return switch (this) {
            case FODDER -> c.fodderWindup.get().floatValue();
            case TRAINED -> c.trainedWindup.get().floatValue();
            case VETERAN -> c.veteranWindup.get().floatValue();
            case ELITE -> c.eliteWindup.get().floatValue();
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
