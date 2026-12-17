package ol1v3.skirmish.registry;

import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.throwing.ThrownWeapon;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final ResourceKey<EntityType<?>> THROWN_WEAPON_KEY = ResourceKey.create(Registries.ENTITY_TYPE, Skirmish.id("thrown_weapon"));
    public static final EntityType<ThrownWeapon> THROWN_WEAPON = Registry.register(BuiltInRegistries.ENTITY_TYPE, THROWN_WEAPON_KEY,
        EntityType.Builder.<ThrownWeapon>of(ThrownWeapon::new, MobCategory.MISC)
            .noLootTable()
            .sized(0.4f, 0.4f)
            .eyeHeight(0.1f)
            .clientTrackingRange(6)
            .updateInterval(2)
            .build(THROWN_WEAPON_KEY));

    private ModEntities() {
    }

    public static void register() {
        // the fields above register on class load
    }
}
