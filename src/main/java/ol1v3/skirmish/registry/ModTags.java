package ol1v3.skirmish.registry;

import ol1v3.skirmish.Skirmish;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/** Tags the mod reads. */
public final class ModTags {
    /** Melee mobs whose attacks wind up visibly and can be parried. */
    public static final TagKey<EntityType<?>> TELEGRAPHED = TagKey.create(Registries.ENTITY_TYPE, Skirmish.id("telegraphed"));

    private ModTags() {
    }
}
