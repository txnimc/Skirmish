package ol1v3.skirmish.fighter;

import com.mojang.serialization.Codec;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;

/** A fighter's temper, rolled once: two veterans of the same class still fight differently. */
public enum Personality implements StringRepresentable {
    STEADY("steady", 0f, 0f, 0f, 0f),
    /** Presses in, attacks more, defends less. */
    AGGRESSIVE("aggressive", 0.3f, -0.1f, -0.05f, 0f),
    /** Hangs back, parries and steps away more, attacks less. */
    CAUTIOUS("cautious", -0.25f, 0.1f, 0.12f, -0.05f),
    /** Loves a feint. */
    TRICKSTER("trickster", 0.05f, 0f, 0.05f, 0.2f);

    public static final Codec<Personality> CODEC = StringRepresentable.fromEnum(Personality::values);
    private final String name;
    public final float aggression, parry, dodge, feint;

    Personality(String name, float aggression, float parry, float dodge, float feint) {
        this.name = name;
        this.aggression = aggression;
        this.parry = parry;
        this.dodge = dodge;
        this.feint = feint;
    }

    public static Personality roll(RandomSource random) {
        float r = random.nextFloat();
        return r < 0.4f ? STEADY : r < 0.65f ? AGGRESSIVE : r < 0.85f ? CAUTIOUS : TRICKSTER;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
