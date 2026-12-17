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
    public static final SoundEvent CHOP = create("weapon.chop");
    /** Blows landing: a blade in flesh, on bone, on armour, and a heavy blunt blow. */
    public static final SoundEvent HIT_FLESH = create("weapon.hit_flesh");
    public static final SoundEvent HIT_BONE = create("weapon.hit_bone");
    public static final SoundEvent HIT_ARMOR = create("weapon.hit_armor");
    public static final SoundEvent HIT_BLUNT = create("weapon.hit_blunt");
    public static final SoundEvent SEVER = create("weapon.sever");
    public static final SoundEvent CHAMBER = create("weapon.chamber");
    public static final SoundEvent SHIELD_BLOCK = create("shield.block");
    public static final SoundEvent SHIELD_BASH = create("shield.bash");
    public static final SoundEvent GUARD_UP = create("shield.raise");
    public static final SoundEvent KICK = create("player.kick");
    public static final SoundEvent KICK_HIT = create("player.kick_hit");
    public static final SoundEvent THROW = create("weapon.throw");
    public static final SoundEvent STICK = create("weapon.stick");
    public static final SoundEvent CLATTER = create("weapon.clatter");

    private ModSounds() {
    }

    private static SoundEvent create(String name) {
        return SoundEvent.createVariableRangeEvent(Skirmish.id(name));
    }

    public static void register() {
        for (SoundEvent sound : new SoundEvent[] {SWING, STAB, PARRY, GUARD_BREAK, FEINT, DODGE, MOB_TELL, BOUNCE, BOUNCE_RING, SINK, CHOP,
            HIT_FLESH, HIT_BONE, HIT_ARMOR, HIT_BLUNT, SEVER, CHAMBER, SHIELD_BLOCK, SHIELD_BASH, GUARD_UP, KICK, KICK_HIT, THROW, STICK, CLATTER}) {
            Registry.register(BuiltInRegistries.SOUND_EVENT, sound.location(), sound);
        }
    }
}
