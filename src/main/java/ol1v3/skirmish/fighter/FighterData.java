package ol1v3.skirmish.fighter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

/** What is saved with a fighter mob: its class, its temper and the parts it has lost. */
public record FighterData(Identifier id, Personality personality, int severed, int thrown) {
    public static final Codec<FighterData> CODEC = RecordCodecBuilder.create(i -> i.group(
        Identifier.CODEC.fieldOf("class").forGetter(FighterData::id),
        Personality.CODEC.optionalFieldOf("personality", Personality.STEADY).forGetter(FighterData::personality),
        Codec.INT.optionalFieldOf("severed", 0).forGetter(FighterData::severed),
        Codec.INT.optionalFieldOf("thrown", 0).forGetter(FighterData::thrown)
    ).apply(i, FighterData::new));

    public FighterData withSevered(int mask) {
        return new FighterData(id, personality, mask, thrown);
    }

    public FighterData withThrown(int thrown) {
        return new FighterData(id, personality, severed, thrown);
    }
}
