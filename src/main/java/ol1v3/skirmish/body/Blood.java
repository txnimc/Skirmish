package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * What comes out of a body when it is cut: its colour and how it behaves. {@code liquid} sprays, drips and leaves
 * splats on the ground; {@code dust} puffs (bone, dried husks) and leaves no splats; {@code sparks} (iron golems)
 * flashes; {@code none} nothing.
 */
public enum Blood implements StringRepresentable {
    RED("red", 0x8A0B0B, Style.LIQUID),
    DARK("dark", 0x4E1010, Style.LIQUID),
    GREEN("green", 0x4C6B1E, Style.LIQUID),
    SLIME("slime", 0x6FBF4A, Style.LIQUID),
    MAGMA("magma", 0xF27A1A, Style.SPARKS),
    ENDER("ender", 0x6A2A9C, Style.LIQUID),
    BONE("bone", 0xE4DFCB, Style.DUST),
    DUST("dust", 0xB29A6A, Style.DUST),
    SPARKS("sparks", 0xFFD27A, Style.SPARKS),
    NONE("none", 0, Style.NONE);

    public enum Style {
        LIQUID, DUST, SPARKS, NONE
    }

    public static final Codec<Blood> CODEC = StringRepresentable.fromEnum(Blood::values);
    private static final Blood[] VALUES = values();
    private final String name;
    private final int color;
    private final Style style;

    Blood(String name, int color, Style style) {
        this.name = name;
        this.color = color;
        this.style = style;
    }

    public int color() {
        return color;
    }

    public Style style() {
        return style;
    }

    public static Blood byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : RED;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
