package ol1v3.skirmish.data;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

/** Lists of ids and tags ({@code #namespace:tag}) in the mod's data files, matched against items and entity types. */
public final class Matcher {
    private Matcher() {
    }

    public static boolean item(List<String> entries, ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (String entry : entries) {
            if (entry.startsWith("#")) {
                Identifier tag = Identifier.tryParse(entry.substring(1));
                if (tag != null && stack.is(TagKey.create(Registries.ITEM, tag))) return true;
            } else {
                Identifier id = Identifier.tryParse(entry);
                if (id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id)) return true;
            }
        }
        return false;
    }

    public static boolean entity(List<String> entries, EntityType<?> type) {
        for (String entry : entries) {
            if (entry.startsWith("#")) {
                Identifier tag = Identifier.tryParse(entry.substring(1));
                if (tag != null && type.builtInRegistryHolder().is(TagKey.create(Registries.ENTITY_TYPE, tag))) return true;
            } else {
                Identifier id = Identifier.tryParse(entry);
                if (id != null && BuiltInRegistries.ENTITY_TYPE.getKey(type).equals(id)) return true;
            }
        }
        return false;
    }
}
