package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;

/**
 * What a piece of armour is made of, for the damage split: plate shrugs off cuts but not a mace, mail stops cuts but
 * lets points through, and so on. Loaded from {@code data/<namespace>/skirmish/material/*.json}; the piece worn over the
 * part that was hit decides.
 *
 * @param items    item ids and tags this material is
 * @param priority the highest wins when several match
 * @param resist   the multipliers per damage kind
 */
public record Material(List<String> items, int priority, Resist resist) {
    public static final Codec<Material> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.listOf().fieldOf("items").forGetter(Material::items),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(Material::priority),
        Resist.MAP_CODEC.forGetter(Material::resist)
    ).apply(i, Material::new));
}
