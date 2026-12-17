package ol1v3.skirmish.body;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlot;

/** Where a blow lands on a body. Each has its own damage multiplier per weapon class and its own armour slot. */
public enum BodyPart implements StringRepresentable {
    HEAD("head", EquipmentSlot.HEAD),
    TORSO("torso", EquipmentSlot.CHEST),
    ARM("arm", EquipmentSlot.CHEST),
    LEG("leg", EquipmentSlot.LEGS);

    public static final Codec<BodyPart> CODEC = StringRepresentable.fromEnum(BodyPart::values);
    private static final BodyPart[] VALUES = values();
    private final String name;
    private final EquipmentSlot armor;

    BodyPart(String name, EquipmentSlot armor) {
        this.name = name;
        this.armor = armor;
    }

    /** The armour slot that covers this part (the boots cover the lower leg too: see {@link Anatomy}). */
    public EquipmentSlot armor() {
        return armor;
    }

    public static BodyPart byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : TORSO;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
