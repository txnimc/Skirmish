package ol1v3.skirmish.registry;

import ol1v3.skirmish.Skirmish;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/** Tags the mod reads. */
public final class ModTags {
    /** Melee mobs whose attacks wind up visibly and can be parried. */
    public static final TagKey<EntityType<?>> TELEGRAPHED = TagKey.create(Registries.ENTITY_TYPE, Skirmish.id("telegraphed"));

    /** Blocks a thrown blade or point sticks in (wood, earth, hay, wool); anything else it glances off. */
    public static final TagKey<net.minecraft.world.level.block.Block> THROW_STICKS = TagKey.create(Registries.BLOCK, Skirmish.id("throw_sticks"));
    public static final TagKey<net.minecraft.world.level.block.Block> BLADE_SINKS = ol1v3.skirmish.combat.Bounce.SINKS;

    private ModTags() {
    }
}
