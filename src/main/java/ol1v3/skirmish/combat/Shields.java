package ol1v3.skirmish.combat;

import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Shields as Skirmish has them: a raised shield is a board in front of you. It stops a traced swing that meets it
 * (the front of the head, the body and the arms, within {@code Shield Cover} degrees of where you look), at a stamina
 * cost by the weapon; a blow from the side or a cut at the legs gets past. Raised just in time (a perfect block) it
 * throws the attacker off balance like a parry; any block opens a short riposte. An empty stamina bar, a kick or a
 * bash breaks the guard: the shield drops and can't come up for a while.
 */
public final class Shields {
    public enum Result {
        /** Not raised, or the blow came round it: the hit goes on. */
        NONE,
        /** Stopped on the shield. */
        BLOCKED,
        /** The guard broke under it: the hit goes on, the shield is down. */
        BROKEN
    }

    /** Counts for the playtests. */
    public static int blocks, perfects, breaks, kicks, bashes, kickHits, ripostes;
    public static String lastKick = "";

    private Shields() {
    }

    public static boolean enabled() {
        return SkirmishConfig.common().shields.get();
    }

    /** The shield the entity has raised (past the item's own short raise delay), or null. */
    public static ItemStack raised(LivingEntity entity) {
        if (CombatHolder.of(entity).shieldDown > 0) return null;
        ItemStack stack = entity.getItemBlockingWith();
        return stack != null && stack.has(DataComponents.BLOCKS_ATTACKS) ? stack : null;
    }

    /** Whether the entity is holding a shield up, raised or still coming up. */
    public static boolean raising(LivingEntity entity) {
        return entity.isUsingItem() && entity.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
    }

    /** Whether a blow from {@code from} landing on {@code part} meets the shield. */
    public static boolean covers(LivingEntity defender, Vec3 from, BodyPart part) {
        if (part == BodyPart.LEG) return false;
        Vec3 to = from.subtract(defender.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        return Math.abs(Mth.wrapDegrees(yaw - defender.getYHeadRot())) <= SkirmishConfig.common().shieldCover.get();
    }

    /** A traced swing reaching a defender: blocked on the shield, through it (guard broken), or not its business. */
    public static Result block(LivingEntity defender, CombatState ds, LivingEntity attacker, CombatState as, WeaponClass weapon, BodyPart part,
                               Vec3 point, float at) {
        if (!enabled() || !(defender.level() instanceof ServerLevel level)) return Result.NONE;
        ItemStack shield = raised(defender);
        if (shield == null || !covers(defender, attacker.position(), part)) return Result.NONE;
        SkirmishConfig.Common config = SkirmishConfig.common();
        ds.ensureStamina();
        long now = level.getGameTime();
        int delay = shield.get(DataComponents.BLOCKS_ATTACKS).blockDelayTicks();
        boolean perfect = ds.shieldUpAt >= 0 && now - ds.shieldUpAt <= delay + config.perfectBlock.get();
        float drain = weapon.staminaDrain() * config.shieldDrain.get().floatValue();
        if (heavy(attacker, weapon)) drain *= 1.6f;
        if (perfect) drain *= 0.5f;
        if (ds.stamina < drain && !(defender instanceof Player p && p.isCreative())) {
            ds.spend(drain);
            breakGuard(defender, ds, level, 0);
            return Result.BROKEN;
        }
        if (!(defender instanceof Player p && p.isCreative())) ds.spend(drain);
        blocks++;
        // the shield takes the wear, like vanilla's
        int wear = 1 + Math.round(weapon.staminaDrain() / 10f);
        if (defender instanceof Player) shield.hurtAndBreak(wear, defender, defender.getUsedItemHand().asEquipmentSlot());
        level.playSound(null, point.x, point.y, point.z, ModSounds.SHIELD_BLOCK, defender.getSoundSource(), 1f, 0.85f + level.getRandom().nextFloat() * 0.3f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()), point.x, point.y, point.z, 7, 0.08, 0.08, 0.08, 0.1);
        if (perfect) {
            perfects++;
            ds.refund(config.parryRefund.get().floatValue());
            ds.riposteTicks = config.riposteWindow.get();
            as.stagger(attacker instanceof Player ? config.parriedStagger.get() : config.mobStagger.get());
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 8, 0.12, 0.12, 0.12, 0.25);
            ServerCombat.play(defender, ModSounds.PARRY, 0.7f, 0.8f);
            if (attacker instanceof Mob mob) mob.getNavigation().stop();
        } else {
            ds.riposteTicks = Math.max(ds.riposteTicks, config.shieldRiposte.get());
            // the blade glances off the boards: a longer recovery, no combo out of it
            as.impact(CombatState.IMPACT_BOUNCE, at, config.bouncePenalty.get() / 2, true);
        }
        // a heavy blow still shoves the one behind the shield
        if (heavy(attacker, weapon)) {
            Vec3 away = defender.position().subtract(attacker.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1.0E-6) defender.knockback(0.35, -away.x, -away.z, level.damageSources().mobAttack(attacker), 0f);
        }
        ServerCombat.broadcast(defender, ds, true);
        ServerCombat.broadcast(attacker, as, true);
        return Result.BLOCKED;
    }

    /** Axes, maces and two-handed weapons beat on a shield harder. */
    static boolean heavy(LivingEntity attacker, WeaponClass weapon) {
        if (weapon.twoHanded()) return true;
        var w = attacker.getMainHandItem().get(DataComponents.WEAPON);
        return w != null && w.disableBlockingForSeconds() > 0;
    }

    /** The shield drops and can't come up for {@code Guard Break} ticks (plus {@code extra}). */
    public static void breakGuard(LivingEntity defender, CombatState ds, ServerLevel level, int extra) {
        int ticks = SkirmishConfig.common().guardBreak.get() + extra;
        ItemStack using = defender.isUsingItem() ? defender.getUseItem() : ItemStack.EMPTY;
        if (defender instanceof Player player && !using.isEmpty()) player.getCooldowns().addCooldown(using, ticks);
        if (!using.isEmpty() && using.has(DataComponents.BLOCKS_ATTACKS)) defender.stopUsingItem();
        ds.shieldDown = ticks;
        ds.shieldUpAt = -1;
        breaks++;
        level.playSound(null, defender.getX(), defender.getY(), defender.getZ(), SoundEvents.SHIELD_BREAK.value(), defender.getSoundSource(), 0.9f,
            0.8f + level.getRandom().nextFloat() * 0.3f);
        ServerCombat.play(defender, ModSounds.GUARD_BREAK, 0.6f, 1.1f);
        Network.toTrackingAndSelf(defender, new Payloads.Move(defender.getId(), Payloads.Move.GUARD_BROKEN));
    }

    /** Every server tick: the broken-shield timer, and noting the moment a shield comes up. */
    public static void tick(LivingEntity entity, CombatState s) {
        if (s.shieldDown > 0) {
            s.shieldDown--;
            if (raising(entity)) entity.stopUsingItem();
        }
        if (raising(entity)) {
            if (s.shieldUpAt < 0) {
                s.shieldUpAt = entity.level().getGameTime();
                if (entity instanceof Mob) ServerCombat.play(entity, ModSounds.GUARD_UP, 0.5f, 1.1f);
            }
        } else {
            s.shieldUpAt = -1;
        }
    }

    /** Raises a mob's shield (the hand holding it). */
    public static boolean raise(LivingEntity mob) {
        if (CombatHolder.of(mob).shieldDown > 0 || raising(mob)) return raising(mob);
        for (InteractionHand hand : InteractionHand.values()) {
            if (mob.getItemInHand(hand).has(DataComponents.BLOCKS_ATTACKS)) {
                mob.startUsingItem(hand);
                return true;
            }
        }
        return false;
    }

    public static boolean hasShield(LivingEntity entity) {
        return entity.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS);
    }

    /** Stamina for blocking anything that isn't a traced swing (arrows, an unarmed mob's hit); breaks the guard when it runs out. */
    public static void blockedOther(LivingEntity defender, float blocked) {
        if (!enabled() || blocked <= 0f || !(defender.level() instanceof ServerLevel level)) return;
        if (defender instanceof Player p && p.isCreative()) return;
        CombatState ds = CombatHolder.of(defender);
        ds.ensureStamina();
        float drain = blocked * SkirmishConfig.common().shieldDrainOther.get().floatValue();
        boolean broke = ds.stamina < drain;
        ds.spend(drain);
        blocks++;
        if (broke) breakGuard(defender, ds, level, 0);
    }

    public static void resetStats() {
        blocks = perfects = breaks = kicks = bashes = kickHits = ripostes = 0;
    }

    public static String describe() {
        return "blocks " + blocks + " perfect " + perfects + " breaks " + breaks + " kicks " + kicks + " bashes " + bashes + " landed " + kickHits + " ripostes " + ripostes + " (last kick " + lastKick + ")";
    }
}
