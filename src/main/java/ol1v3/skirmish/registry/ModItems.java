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
 * Greatswords and halberds in copper, iron, diamond and netherite. Plain items: what makes them weapons is their
 * attributes and their weapon class (data/skirmish/skirmish/weapon_class).
 */
public final class ModItems {
    public static final List<Item> GREATSWORDS = new ArrayList<>();
    public static final List<Item> HALBERDS = new ArrayList<>();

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

        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("combat")))
            .register(output -> {
                List<ItemStack> stacks = new ArrayList<>();
                GREATSWORDS.forEach(item -> stacks.add(new ItemStack(item)));
                HALBERDS.forEach(item -> stacks.add(new ItemStack(item)));
                output.insertAfter(Items.NETHERITE_SPEAR, stacks);
            });
    }

    /** Two-handed sword: 2 more damage than the sword of its tier, slower (0.9 attacks a second in vanilla terms). */
    private static void greatsword(String tier, ToolMaterial material, boolean fireproof) {
        Item.Properties properties = new Item.Properties().sword(material, 5.0f, -3.1f);
        GREATSWORDS.add(item(tier + "_greatsword", properties, fireproof));
    }

    /** Polearm with an axe blade: the most damage, slowest, longest reach (its weapon class). */
    private static void halberd(String tier, ToolMaterial material, boolean fireproof) {
        Item.Properties properties = new Item.Properties()
            .durability(material.durability())
            .repairable(material.repairItems())
            .enchantable(material.enchantmentValue())
            .attributes(ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 5.5 + material.attackDamageBonus(), AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.2, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build())
            .component(net.minecraft.core.component.DataComponents.WEAPON, new Weapon(1, 3.0f));
        HALBERDS.add(item(tier + "_halberd", properties, fireproof));
    }

    private static Item item(String name, Item.Properties properties, boolean fireproof) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Skirmish.id(name));
        if (fireproof) properties = properties.fireResistant();
        Item item = new Item(properties.setId(key));
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }
}
