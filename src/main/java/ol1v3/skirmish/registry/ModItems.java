package ol1v3.skirmish.registry;

import java.util.ArrayList;
import java.util.List;
import ol1v3.skirmish.Skirmish;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Weapon;

/**
 * Greatswords, halberds and maces (two-handed hammers) in copper, iron, diamond and netherite. Plain items: what makes them weapons is their
 * attributes and their weapon class (data/skirmish/skirmish/weapon_class).
 */
public final class ModItems {
    public static final List<Item> GREATSWORDS = new ArrayList<>();
    public static final List<Item> HALBERDS = new ArrayList<>();
    public static final List<Item> MACES = new ArrayList<>();

    private ModItems() {
    }

    public static void register() {
        greatsword("copper", ToolMaterial.COPPER, false);
        greatsword("iron", ToolMaterial.IRON, false);
        greatsword("diamond", ToolMaterial.DIAMOND, false);
        greatsword("netherite", ToolMaterial.NETHERITE, true);
        halberd("copper", ToolMaterial.COPPER, false);
        halberd("iron", ToolMaterial.IRON, false);
        halberd("diamond", ToolMaterial.DIAMOND, false);
        halberd("netherite", ToolMaterial.NETHERITE, true);
        mace("copper", ToolMaterial.COPPER, false);
        mace("iron", ToolMaterial.IRON, false);
        mace("diamond", ToolMaterial.DIAMOND, false);
        mace("netherite", ToolMaterial.NETHERITE, true);

        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("combat")))
            .register(output -> {
                List<ItemStack> stacks = new ArrayList<>();
                GREATSWORDS.forEach(item -> stacks.add(new ItemStack(item)));
                HALBERDS.forEach(item -> stacks.add(new ItemStack(item)));
                MACES.forEach(item -> stacks.add(new ItemStack(item)));
                output.insertAfter(Items.NETHERITE_SPEAR, stacks);
            });
    }

    /** Two-handed sword: 2 more damage than the sword of its tier, slower (0.9 attacks a second in vanilla terms). */
    private static void greatsword(String tier, ToolMaterial material, boolean fireproof) {
        Item.Properties properties = new Item.Properties().sword(material, 5.0f, -3.1f);
        GREATSWORDS.add(item(tier + "_greatsword", properties, fireproof));
    }

    /** Two-handed hammer: hits hardest of all, slowest (0.7 attacks a second), and wears through shields. */
    private static void mace(String tier, ToolMaterial material, boolean fireproof) {
        MACES.add(item(tier + "_mace", heavy(material, 6.5, -3.3, 2.0f), fireproof));
    }

    /** Polearm with an axe blade: the most damage, slowest, longest reach (its weapon class). */
    private static void halberd(String tier, ToolMaterial material, boolean fireproof) {
        HALBERDS.add(item(tier + "_halberd", heavy(material, 5.5, -3.2, 3.0f), fireproof));
    }

    /** A heavy weapon's properties: damage over the base 1 (plus the tier's bonus), speed, shield disabling seconds. */
    private static Item.Properties heavy(ToolMaterial material, double damage, double speed, float disableShield) {
        return new Item.Properties()
            .durability(material.durability())
            .repairable(material.repairItems())
            .enchantable(material.enchantmentValue())
            .attributes(ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage + material.attackDamageBonus(), AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, speed, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build())
            .component(net.minecraft.core.component.DataComponents.WEAPON, new Weapon(1, disableShield));
    }

    private static Item item(String name, Item.Properties properties, boolean fireproof) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Skirmish.id(name));
        if (fireproof) properties = properties.fireResistant();
        Item item = new Item(properties.setId(key));
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }
}
