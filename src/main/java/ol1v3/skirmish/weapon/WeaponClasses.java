package ol1v3.skirmish.weapon;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.config.SkirmishConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The weapon classes in use, one set for the server (from its data packs) and one for the client (sent by the server
 * when a player joins and after every reload). Lookups go through {@link #of(Level, ItemStack)}.
 */
public final class WeaponClasses {
    private static final WeaponClasses SERVER = new WeaponClasses();
    private static final WeaponClasses CLIENT = new WeaponClasses();

    private volatile Map<Identifier, WeaponClass> byId = Map.of();
    private volatile List<WeaponClass> ordered = List.of();
    private final Map<Item, Optional<WeaponClass>> cache = new IdentityHashMap<>();

    private WeaponClasses() {
    }

    public static WeaponClasses server() {
        return SERVER;
    }

    public static WeaponClasses client() {
        return CLIENT;
    }

    public static WeaponClasses side(Level level) {
        return level.isClientSide() ? CLIENT : SERVER;
    }

    /** The class of the item, or null when it isn't a weapon of this mod's combat (or the combat is switched off). */
    public static WeaponClass of(Level level, ItemStack stack) {
        if (stack.isEmpty() || !SkirmishConfig.common().enabled.get()) return null;
        return side(level).get(stack);
    }

    public WeaponClass get(ItemStack stack) {
        Item item = stack.getItem();
        synchronized (cache) {
            Optional<WeaponClass> cached = cache.get(item);
            if (cached != null) return cached.orElse(null);
        }
        WeaponClass found = null;
        for (WeaponClass weaponClass : ordered) {
            if (matches(weaponClass, stack)) {
                found = weaponClass;
                break;
            }
        }
        synchronized (cache) {
            cache.put(item, Optional.ofNullable(found));
        }
        return found;
    }

    public Map<Identifier, WeaponClass> all() {
        return byId;
    }

    public Identifier idOf(WeaponClass weaponClass) {
        for (Map.Entry<Identifier, WeaponClass> e : byId.entrySet()) if (e.getValue() == weaponClass) return e.getKey();
        return null;
    }

    public void set(Map<Identifier, WeaponClass> classes) {
        Map<Identifier, WeaponClass> copy = new LinkedHashMap<>(classes);
        List<WeaponClass> list = new ArrayList<>(copy.values());
        list.sort(Comparator.comparingInt(WeaponClass::priority).reversed());
        byId = copy;
        ordered = List.copyOf(list);
        clearCache();
    }

    /** Tags can change without the classes changing (a data pack reload): forget what was matched. */
    public void clearCache() {
        synchronized (cache) {
            cache.clear();
        }
    }

    private static boolean matches(WeaponClass weaponClass, ItemStack stack) {
        for (String entry : weaponClass.items()) {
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

    /** The classes as JSON, to send to clients. */
    public String toJson() {
        JsonObject root = new JsonObject();
        for (Map.Entry<Identifier, WeaponClass> e : byId.entrySet()) {
            WeaponClass.CODEC.encodeStart(JsonOps.INSTANCE, e.getValue()).result().ifPresent(json -> root.add(e.getKey().toString(), json));
        }
        return root.toString();
    }

    public static Map<Identifier, WeaponClass> fromJson(String json) {
        Map<Identifier, WeaponClass> classes = new LinkedHashMap<>();
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                Identifier id = Identifier.tryParse(e.getKey());
                if (id == null) continue;
                WeaponClass.CODEC.parse(JsonOps.INSTANCE, e.getValue())
                    .resultOrPartial(error -> Skirmish.LOG.warn("Weapon class {} from the server: {}", id, error))
                    .ifPresent(c -> classes.put(id, c));
            }
        } catch (RuntimeException e) {
            Skirmish.LOG.warn("Could not read the weapon classes the server sent", e);
        }
        return classes;
    }
}
