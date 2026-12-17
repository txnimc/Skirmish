package ol1v3.skirmish.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.ToIntFunction;
import ol1v3.skirmish.Skirmish;
import net.minecraft.resources.Identifier;

/**
 * Entries of one kind of the mod's data files (materials, bodies, fighter classes...), loaded on the server and sent
 * to clients. Lookups by a key (an item, an entity type) pick the highest-priority entry that matches, cached per key.
 *
 * @param <T> the entry
 * @param <K> what entries are looked up by (the cache key: an Item or an EntityType)
 */
public final class DataSet<T, K> {
    private final String name;
    private final Codec<T> codec;
    private final ToIntFunction<T> priority;
    private volatile Map<Identifier, T> byId = Map.of();
    private volatile List<T> ordered = List.of();
    private final Map<K, Optional<T>> cache = new IdentityHashMap<>();

    public DataSet(String name, Codec<T> codec, ToIntFunction<T> priority) {
        this.name = name;
        this.codec = codec;
        this.priority = priority;
    }

    public String name() {
        return name;
    }

    public Codec<T> codec() {
        return codec;
    }

    public Map<Identifier, T> all() {
        return byId;
    }

    public T get(Identifier id) {
        return byId.get(id);
    }

    public Identifier idOf(T entry) {
        for (Map.Entry<Identifier, T> e : byId.entrySet()) if (e.getValue() == entry) return e.getKey();
        return null;
    }

    public void set(Map<Identifier, T> entries) {
        Map<Identifier, T> copy = new LinkedHashMap<>(entries);
        List<T> list = new ArrayList<>(copy.values());
        list.sort(Comparator.comparingInt(priority).reversed());
        byId = copy;
        ordered = List.copyOf(list);
        clearCache();
    }

    public void clearCache() {
        synchronized (cache) {
            cache.clear();
        }
    }

    /** The best entry for {@code key} ({@code probe} decides what matches), cached by {@code key}. */
    public <P> T find(K key, P probe, BiPredicate<T, P> matches) {
        synchronized (cache) {
            Optional<T> cached = cache.get(key);
            if (cached != null) return cached.orElse(null);
        }
        T found = null;
        for (T entry : ordered) {
            if (matches.test(entry, probe)) {
                found = entry;
                break;
            }
        }
        synchronized (cache) {
            cache.put(key, Optional.ofNullable(found));
        }
        return found;
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        for (Map.Entry<Identifier, T> e : byId.entrySet()) {
            codec.encodeStart(JsonOps.INSTANCE, e.getValue()).result().ifPresent(json -> root.add(e.getKey().toString(), json));
        }
        return root;
    }

    public void setFromJson(JsonObject root) {
        Map<Identifier, T> entries = new LinkedHashMap<>();
        if (root != null) {
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                Identifier id = Identifier.tryParse(e.getKey());
                if (id == null) continue;
                codec.parse(JsonOps.INSTANCE, e.getValue())
                    .resultOrPartial(error -> Skirmish.LOG.warn("{} {} from the server: {}", name, id, error))
                    .ifPresent(entry -> entries.put(id, entry));
            }
        }
        set(entries);
    }
}
