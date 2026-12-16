package ol1v3.skirmish.weapon;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** The kind of damage an attack does, for a slashing / piercing / bludgeoning split. Data only for now. */
public enum DamageKind implements StringRepresentable {
    SLASH("slash"),
    PIERCE("pierce"),
    BLUNT("blunt");

    public static final Codec<DamageKind> CODEC = StringRepresentable.fromEnum(DamageKind::values);
    private final String name;

    DamageKind(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
