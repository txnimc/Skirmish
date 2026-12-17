package ol1v3.skirmish.fighter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A kind of armed mob: who can be one ({@link #entities}), how often ({@link #weight}), how good it is ({@link #tier}
 * plus {@link Skills} adjustments), how it fights in a group ({@link #role}) and what it carries ({@link #loadout}: per
 * slot a list of item ids, one picked at random, "" for nothing). Loaded from
 * {@code data/<namespace>/skirmish/fighter/*.json}.
 *
 * @param minDifficulty the regional difficulty (0 to about 6.75) from which this class can appear at all
 */
public record FighterClass(List<String> entities, int weight, Tier tier, Role role, Map<String, List<String>> loadout,
                           Skills skills, float minDifficulty, Optional<String> name) {
    public static final Codec<FighterClass> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.listOf().fieldOf("entities").forGetter(FighterClass::entities),
        Codec.intRange(0, 10000).optionalFieldOf("weight", 10).forGetter(FighterClass::weight),
        Tier.CODEC.optionalFieldOf("tier", Tier.TRAINED).forGetter(FighterClass::tier),
        Role.CODEC.optionalFieldOf("role", Role.BRAWLER).forGetter(FighterClass::role),
        Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf()).optionalFieldOf("loadout", Map.of()).forGetter(FighterClass::loadout),
        Skills.CODEC.optionalFieldOf("skills", Skills.NONE).forGetter(FighterClass::skills),
        Codec.FLOAT.optionalFieldOf("min_difficulty", 0f).forGetter(FighterClass::minDifficulty),
        Codec.STRING.optionalFieldOf("name").forGetter(FighterClass::name)
    ).apply(i, FighterClass::new));

    /** Changes to the tier's skills: added to them (so 0.1 makes it parry 10% more often). */
    public record Skills(float parry, float feint, float dodge, float combo, float aggression, float health) {
        public static final Skills NONE = new Skills(0, 0, 0, 0, 0, 0);
        public static final Codec<Skills> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.optionalFieldOf("parry", 0f).forGetter(Skills::parry),
            Codec.FLOAT.optionalFieldOf("feint", 0f).forGetter(Skills::feint),
            Codec.FLOAT.optionalFieldOf("dodge", 0f).forGetter(Skills::dodge),
            Codec.FLOAT.optionalFieldOf("combo", 0f).forGetter(Skills::combo),
            Codec.FLOAT.optionalFieldOf("aggression", 0f).forGetter(Skills::aggression),
            Codec.FLOAT.optionalFieldOf("health", 0f).forGetter(Skills::health)
        ).apply(i, Skills::new));
    }

    public int priority() {
        return 0;
    }
}
