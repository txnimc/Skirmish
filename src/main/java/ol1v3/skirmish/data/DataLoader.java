package ol1v3.skirmish.data;

import java.util.Map;
import ol1v3.skirmish.Skirmish;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Reads {@code data/<namespace>/skirmish/<folder>/*.json} into a {@link DataSet} on every data pack (re)load. */
public final class DataLoader<T> extends SimpleJsonResourceReloadListener<T> {
    private final DataSet<T, ?> target;

    public DataLoader(String folder, DataSet<T, ?> target) {
        super(target.codec(), FileToIdConverter.json("skirmish/" + folder));
        this.target = target;
    }

    @Override
    protected void apply(Map<Identifier, T> entries, ResourceManager manager, ProfilerFiller profiler) {
        target.set(entries);
        Skirmish.LOG.info("Loaded {} {}", entries.size(), target.name());
    }
}
