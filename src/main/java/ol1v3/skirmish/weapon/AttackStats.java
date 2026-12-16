package ol1v3.skirmish.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Timing and cost of one attack of a weapon class. Ticks are game ticks (20 a second).
 *
 * @param windup   ticks from the click until the blade moves (can be feinted, morphed, flinched)
 * @param release  ticks the blade travels through its arc and can hit
 * @param recovery ticks of follow-through before the next action
 * @param damage   multiplier on the item's attack damage
 * @param stamina  stamina the attack costs
 * @param damageKind slash, pierce or blunt (not used by the mod itself yet)
 */
public record AttackStats(int windup, int release, int recovery, float damage, float stamina, java.util.Optional<DamageKind> damageKind) {
    public static final Codec<AttackStats> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.intRange(1, 200).fieldOf("windup").forGetter(AttackStats::windup),
        Codec.intRange(1, 100).fieldOf("release").forGetter(AttackStats::release),
        Codec.intRange(0, 200).fieldOf("recovery").forGetter(AttackStats::recovery),
        Codec.floatRange(0f, 100f).optionalFieldOf("damage", 1f).forGetter(AttackStats::damage),
        Codec.floatRange(0f, 1000f).optionalFieldOf("stamina", 10f).forGetter(AttackStats::stamina),
        DamageKind.CODEC.optionalFieldOf("damage_kind").forGetter(AttackStats::damageKind)
    ).apply(i, AttackStats::new));

    public int total() {
        return windup + release + recovery;
    }
}
