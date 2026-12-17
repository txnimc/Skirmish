package ol1v3.skirmish.throwing;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** How a weapon flies: end over end (swords, axes), point first (spears, polearms), or tumbling (maces). */
public enum ThrowStyle implements StringRepresentable {
    SPIN("spin", 110f),
    POINT("point", 0f),
    TUMBLE("tumble", 70f);

    public static final Codec<ThrowStyle> CODEC = StringRepresentable.fromEnum(ThrowStyle::values);
    private final String name;
    private final float spinPerTick;

    ThrowStyle(String name, float spinPerTick) {
        this.name = name;
        this.spinPerTick = spinPerTick;
    }

    public float spinPerTick() {
        return spinPerTick;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
