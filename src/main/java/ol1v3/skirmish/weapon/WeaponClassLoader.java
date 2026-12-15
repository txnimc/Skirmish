package ol1v3.skirmish.weapon;

import java.util.Map;
import ol1v3.skirmish.Skirmish;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Reads {@code data/<namespace>/skirmish/weapon_class/*.json} on every data pack (re)load. */
public final class WeaponClassLoader extends SimpleJsonResourceReloadListener<WeaponClass> {
    public static final Identifier ID = Skirmish.id("weapon_classes");

    public WeaponClassLoader() {
        super(WeaponClass.CODEC, FileToIdConverter.json("skirmish/weapon_class"));
    }

    @Override
    protected void apply(Map<Identifier, WeaponClass> classes, ResourceManager manager, ProfilerFiller profiler) {
        WeaponClasses.server().set(classes);
        Skirmish.LOG.info("Loaded {} weapon classes", classes.size());
    }
}
