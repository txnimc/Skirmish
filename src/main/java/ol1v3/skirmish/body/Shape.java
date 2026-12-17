package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * The rough build of a body, which decides where its parts are (see {@link Anatomy}).
 * <ul>
 * <li>{@code humanoid}: upright, head on top, arms at the sides of the upper body, legs below (zombies, players);</li>
 * <li>{@code quadruped}: head at the front at eye height, legs under the body (cows, wolves, horses);</li>
 * <li>{@code small}: little animals: head near the eyes, legs at the bottom (chickens, rabbits);</li>
 * <li>{@code arthropod}: low wide body with legs all round it (spiders);</li>
 * <li>{@code blob}: all one piece, the top counts as the head (slimes);</li>
 * <li>{@code flyer}: a body in the air, head near the eyes, no legs to speak of (phantoms, bats).</li>
 * </ul>
 */
public enum Shape implements StringRepresentable {
    HUMANOID("humanoid", 0.38f),
    QUADRUPED("quadruped", 0.4f),
    SMALL("small", 0.3f),
    ARTHROPOD("arthropod", 0.45f),
    BLOB("blob", 0f),
    FLYER("flyer", 0f);

    public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);
    private final String name;
    /** The legs are the lowest this share of the height. */
    private final float legs;

    Shape(String name, float legs) {
        this.name = name;
        this.legs = legs;
    }

    public float legs() {
        return legs;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
