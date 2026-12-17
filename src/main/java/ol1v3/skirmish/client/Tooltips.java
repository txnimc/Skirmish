package ol1v3.skirmish.client;

import java.util.ArrayList;
import java.util.List;
import ol1v3.skirmish.body.Anatomy;
import ol1v3.skirmish.body.Material;
import ol1v3.skirmish.body.Resist;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.weapon.DamageKind;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * One short line under weapons (what kind of damage they do) and armour (what it stops and what gets through), from
 * the classes and materials the server sent.
 */
public final class Tooltips {
    private Tooltips() {
    }

    public static void append(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
        WeaponClass weapon = WeaponClasses.client().get(stack);
        if (weapon != null) {
            lines.add(insertAt(lines), weaponLine(weapon));
            return;
        }
        Material material = Anatomy.clientMaterial(stack);
        if (material != null) {
            Component line = armorLine(material.resist());
            if (line != null) lines.add(insertAt(lines), line);
        }
    }

    /** Right under the name. */
    private static int insertAt(List<Component> lines) {
        return Math.min(1, lines.size());
    }

    private static Component weaponLine(WeaponClass weapon) {
        DamageKind swing = weapon.damageKind(AttackType.RIGHT);
        MutableComponent line = kind(swing).copy();
        if (weapon.stab().isPresent()) {
            DamageKind stab = weapon.damageKind(AttackType.STAB);
            line.append(Component.literal(" · ")).append(Component.translatable("tooltip.skirmish.stab." + stab.getSerializedName()));
        }
        if (weapon.twoHanded()) line.append(Component.literal(" · ")).append(Component.translatable("tooltip.skirmish.two_handed"));
        return line.withStyle(ChatFormatting.GRAY);
    }

    private static Component armorLine(Resist resist) {
        List<Component> strong = new ArrayList<>(), weak = new ArrayList<>();
        for (DamageKind kind : DamageKind.values()) {
            float r = resist.get(kind);
            if (r <= 0.85f) strong.add(noun(kind));
            else if (r >= 1.08f) weak.add(noun(kind));
        }
        if (strong.isEmpty() && weak.isEmpty()) return null;
        MutableComponent line = Component.empty();
        if (!strong.isEmpty()) line.append(Component.translatable("tooltip.skirmish.stops", join(strong)));
        if (!weak.isEmpty()) {
            if (!strong.isEmpty()) line.append(Component.literal(" · "));
            line.append(Component.translatable("tooltip.skirmish.weak", join(weak)));
        }
        return line.withStyle(ChatFormatting.GRAY);
    }

    private static Component kind(DamageKind kind) {
        return Component.translatable("tooltip.skirmish.kind." + kind.getSerializedName());
    }

    private static Component noun(DamageKind kind) {
        return Component.translatable("tooltip.skirmish.noun." + kind.getSerializedName());
    }

    private static Component join(List<Component> parts) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) out.append(Component.literal(", "));
            out.append(parts.get(i));
        }
        return out;
    }
}
