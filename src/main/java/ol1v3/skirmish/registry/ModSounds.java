package ol1v3.skirmish.registry;

import ol1v3.skirmish.Skirmish;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/** The mod's sound events. They play vanilla sound files (assets/skirmish/sounds.json), so packs can replace them. */
public final class ModSounds {
    public static final SoundEvent SWING = create("weapon.swing");
    public static final SoundEvent STAB = create("weapon.stab");
    public static final SoundEvent PARRY = create("weapon.parry");
    public static final SoundEvent GUARD_BREAK = create("weapon.guard_break");
    public static final SoundEvent FEINT = create("weapon.feint");
    public static final SoundEvent DODGE = create("player.dodge");
    public static final SoundEvent MOB_TELL = create("mob.tell");
    /** A blade glancing off a block: a sharp metal impact, and a ring layered on it. */
    public static final SoundEvent BOUNCE = create("weapon.bounce");
    public static final SoundEvent BOUNCE_RING = create("weapon.bounce_ring");
    public static final SoundEvent SINK = create("weapon.sink");

    private ModSounds() {
    }

    private static SoundEvent create(String name) {
        return SoundEvent.createVariableRangeEvent(Skirmish.id(name));
    }

    public static void register() {
        for (SoundEvent sound : new SoundEvent[] {SWING, STAB, PARRY, GUARD_BREAK, FEINT, DODGE, MOB_TELL, BOUNCE, BOUNCE_RING, SINK}) {
            Registry.register(BuiltInRegistries.SOUND_EVENT, sound.location(), sound);
        }
    }
}
