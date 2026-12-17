package ol1v3.skirmish.combat;

import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.body.Anatomy;
import ol1v3.skirmish.body.Body;
import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.body.Severing;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.DamageKind;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What a landed blow does to the body: decides whether a head or limb comes off (or a skull caves in), applies what
 * that means (a lost weapon arm drops its weapon, a lost leg slows) and tells the clients, which draw the blood, the
 * flinch and the flying part.
 */
public final class Gore {
    private static final Identifier LOST_LEG = Skirmish.id("lost_leg");

    private Gore() {
    }

    static void strike(ServerLevel level, Strike strike, float dealt, boolean killed) {
        if (!(strike.target() instanceof LivingEntity target)) return;
        Body body = Anatomy.body(target);
        CombatState ts = CombatHolder.of(target);
        float share = dealt / Math.max(1f, target.getMaxHealth());
        boolean right = Anatomy.lateral(target, strike.point()) >= 0;
        int cut = sever(target, body, ts, strike, share, killed, right);
        int flags = (killed ? Payloads.Hit.KILLED : 0) | (strike.type() == AttackType.STAB ? Payloads.Hit.STAB : 0)
            | (strike.thrown() ? Payloads.Hit.THROWN : 0);
        if (cut == Severing.HEAD_CRUSHED) flags |= Payloads.Hit.CRUSHED;
        else if (cut != 0) flags |= Payloads.Hit.SEVERED;
        Vec3 p = strike.point(), c = strike.cut();
        Network.toTrackingAndSelf(target, new Payloads.Hit(target.getId(), strike.attacker().getId(), (float) p.x, (float) p.y, (float) p.z,
            (float) c.x, (float) c.y, (float) c.z, strike.kind().ordinal(), strike.part().ordinal(), body.blood().ordinal(), share, flags, cut));
        if (cut != 0) {
            level.playSound(null, p.x, p.y, p.z, cut == Severing.HEAD_CRUSHED ? ModSounds.HIT_BONE : ModSounds.SEVER,
                target.getSoundSource(), 1f, 0.9f + target.getRandom().nextFloat() * 0.2f);
        }
    }

    /** The part this blow takes off (a {@link Severing} bit), or 0. */
    private static int sever(LivingEntity target, Body body, CombatState ts, Strike strike, float share, boolean killed, boolean right) {
        if (!body.severable() || target instanceof Player || strike.weapon() == null || !SkirmishConfig.common().dismemberment.get()) return 0;
        BodyPart part = strike.part();
        DamageKind kind = strike.kind();
        int bit = 0;
        if (part == BodyPart.HEAD && killed && (ts.severed & Severing.ANY_HEAD) == 0) {
            if (kind == DamageKind.SLASH) bit = Severing.HEAD;
            else if (kind == DamageKind.BLUNT) bit = Severing.HEAD_CRUSHED;
        } else if ((part == BodyPart.ARM || part == BodyPart.LEG) && kind == DamageKind.SLASH
            && (killed || share >= SkirmishConfig.common().severShare.get())) {
            bit = Severing.limb(part, right);
            if ((ts.severed & bit) != 0) bit = Severing.limb(part, !right);
            if ((ts.severed & bit) != 0) bit = 0;
        }
        if (bit == 0) return 0;
        ts.severed |= bit;
        if (!killed) lose(target, ts, bit);
        return bit;
    }

    /** A living mob without an arm drops what that hand held; without a leg it is slow, without both it crawls. */
    private static void lose(LivingEntity target, CombatState ts, int bit) {
        if (bit == Severing.RIGHT_ARM || bit == Severing.LEFT_ARM) {
            boolean main = (bit == Severing.RIGHT_ARM) == (target.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
            EquipmentSlot slot = main ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            ItemStack held = target.getItemBySlot(slot);
            if (!held.isEmpty() && target.level() instanceof ServerLevel level) {
                target.spawnAtLocation(level, held.copy());
                target.setItemSlot(slot, ItemStack.EMPTY);
            }
            if (main) ts.weapon = null;
        } else {
            AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                int legs = Severing.legsLost(ts.severed);
                speed.removeModifier(LOST_LEG);
                speed.addTransientModifier(new AttributeModifier(LOST_LEG, legs >= 2 ? -0.75 : -0.45, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }
}
