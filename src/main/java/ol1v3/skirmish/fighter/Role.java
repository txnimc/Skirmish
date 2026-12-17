package ol1v3.skirmish.fighter;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Where a fighter wants to be in a group fight. */
public enum Role implements StringRepresentable {
    /** Into the front line. */
    BRAWLER("brawler"),
    /** Takes the side and the back of its target. */
    FLANKER("flanker"),
    /** Holds the front, in the target's face, shield up (phase 4: shields). */
    SHIELD("shield"),
    /** Stays a step back and fights over its allies' shoulders with reach. */
    POLEARM("polearm"),
    /** Keeps its distance and shoots when nobody friendly is in the way (vanilla bow/crossbow AI, kept). */
    ARCHER("archer");

    public static final Codec<Role> CODEC = StringRepresentable.fromEnum(Role::values);
    private final String name;

    Role(String name) {
        this.name = name;
    }

    public boolean melee() {
        return this != ARCHER;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
