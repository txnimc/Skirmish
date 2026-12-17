package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;

/**
 * A kind of body: its build (where the head and legs are), what it bleeds and how its own hide takes each damage kind
 * (bone shrugs off points and shatters under a mace, flesh opens to a cut). Loaded from
 * {@code data/<namespace>/skirmish/body/*.json}; entities with no entry get a fallback from their size.
 *
 * @param entities  entity type ids and tags
 * @param priority  the highest wins when several match
 * @param shape     the build
 * @param blood     what it bleeds
 * @param severable heads and limbs can come off (humanoid models only)
 * @param headSize  radius of the head in blocks; 0 works it out from the size
 * @param resist    the body's own resistance where no armour covers the part hit
 */
public record Body(List<String> entities, int priority, Shape shape, Blood blood, boolean severable, float headSize, Resist resist) {
    public static final Codec<Body> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.listOf().fieldOf("entities").forGetter(Body::entities),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(Body::priority),
        Shape.CODEC.optionalFieldOf("shape", Shape.HUMANOID).forGetter(Body::shape),
        Blood.CODEC.optionalFieldOf("blood", Blood.RED).forGetter(Body::blood),
        Codec.BOOL.optionalFieldOf("severable", false).forGetter(Body::severable),
        Codec.floatRange(0f, 4f).optionalFieldOf("head_size", 0f).forGetter(Body::headSize),
        Resist.MAP_CODEC.forGetter(Body::resist)
    ).apply(i, Body::new));
}
