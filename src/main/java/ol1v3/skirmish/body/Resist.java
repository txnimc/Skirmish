package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ol1v3.skirmish.weapon.DamageKind;

/**
 * How much of each kind of damage gets through (multipliers: 1 is unchanged, 0.6 takes 40% off, 1.3 is a weakness).
 * Applied on top of vanilla's own armour reduction, which still works as before.
 */
public record Resist(float slash, float pierce, float blunt) {
    public static final Resist NEUTRAL = new Resist(1f, 1f, 1f);

    public static final MapCodec<Resist> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.floatRange(0f, 10f).optionalFieldOf("slash", 1f).forGetter(Resist::slash),
        Codec.floatRange(0f, 10f).optionalFieldOf("pierce", 1f).forGetter(Resist::pierce),
        Codec.floatRange(0f, 10f).optionalFieldOf("blunt", 1f).forGetter(Resist::blunt)
    ).apply(i, Resist::new));

    public float get(DamageKind kind) {
        return switch (kind) {
            case SLASH -> slash;
            case PIERCE -> pierce;
            case BLUNT -> blunt;
        };
    }
}
