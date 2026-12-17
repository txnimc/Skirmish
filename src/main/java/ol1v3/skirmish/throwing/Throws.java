package ol1v3.skirmish.throwing;

import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * The throw key: the weapon in hand is drawn back over the shoulder and thrown where you look (with your own speed,
 * so a rider's throw carries the horse's). Tridents keep their vanilla throw.
 */
public final class Throws {
    /** Ticks from the key to the weapon leaving the hand, and to the end of the throw. */
    public static final int RELEASE = 5, LENGTH = 11;

    private Throws() {
    }

    public static boolean enabled() {
        return SkirmishConfig.common().throwing.get();
    }

    /** The weapon class of a throwable item in the hand, or null. */
    public static WeaponClass throwable(Level level, ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.TRIDENT)) return null;
        return WeaponClasses.of(level, stack);
    }

    public static boolean canThrow(LivingEntity entity, CombatState s) {
        if (!enabled() || !s.canAct() || entity.isUsingItem()) return false;
        if (throwable(entity.level(), entity.getMainHandItem()) == null) return false;
        return s.phase == Phase.IDLE || (s.phase == Phase.RECOVERY && s.canStartAttack());
    }

    /** Server: begins a throw. */
    public static boolean start(LivingEntity entity, CombatState s) {
        return start(entity, s, 0);
    }

    /**
     * Server: begins a throw whose drawn-back moment is held {@code hold} ticks (a mob's tell; a player's throw has
     * none).
     */
    public static boolean start(LivingEntity entity, CombatState s, int hold) {
        s.ensureStamina();
        float cost = SkirmishConfig.common().throwCost.get().floatValue();
        if (!canThrow(entity, s) || s.stamina <= 0f) return false;
        s.spend(cost);
        if (s.phase != Phase.IDLE) s.reset();
        s.throwing = 0;
        s.throwHold = hold;
        Network.toTrackingAndSelf(entity, new Payloads.Move(entity.getId(), hold > 0 ? Payloads.Move.THROW_HELD + Math.min(hold, 90) : Payloads.Move.THROW));
        if (hold > 0) {
            entity.level().playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), ModSounds.MOB_TELL, entity.getSoundSource(), 1f, 0.8f);
        }
        return true;
    }

    /** One tick of the throw's timer (shared): held drawn back just before the release while {@code throwHold} lasts. */
    /** Playtests: a held throw stays held (for screenshots of the tell). */
    public static boolean debugFreezeHold;

    private static void advance(CombatState s) {
        if (s.throwing == RELEASE - 1 && s.throwHold > 0) {
            if (!debugFreezeHold) s.throwHold--;
            return;
        }
        s.throwing++;
    }

    public static void clientTick(CombatState s) {
        if (s.throwing < 0) return;
        advance(s);
        if (s.throwing >= LENGTH) s.throwing = -1;
    }

    /** Server, every tick of a throwing entity: lets go of the weapon at the release tick. */
    public static void tick(LivingEntity entity, CombatState s) {
        if (s.throwing < 0) return;
        int before = s.throwing;
        advance(s);
        if (s.throwing == RELEASE && before != RELEASE && entity.level() instanceof ServerLevel level) release(entity, level);
        if (s.throwing >= LENGTH) s.throwing = -1;
    }

    private static void release(LivingEntity entity, ServerLevel level) {
        ItemStack held = entity.getMainHandItem();
        WeaponClass weapon = throwable(level, held);
        if (weapon == null) return; // swapped away mid-throw
        boolean infinite = entity instanceof Player player && player.hasInfiniteMaterials();
        ItemStack stack = infinite ? held.copyWithCount(1) : held.split(1);
        ThrowStyle style = weapon.throwStyle();
        ThrownWeapon thrown = new ThrownWeapon(level, entity, stack, style);
        float speed = speed(weapon, style) * SkirmishConfig.common().throwSpeed.get().floatValue();
        if (entity instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null) {
            aim(thrown, mob, mob.getTarget(), speed);
            // the mob carried spares: it draws the next one (worn ones; a thrower's arms aren't loot in mint condition)
            ItemStack next = stack.copyWithCount(1);
            if (stack.isDamageableItem()) stack.setDamageValue(Math.max(stack.getDamageValue(), (int) (stack.getMaxDamage() * (0.4f + 0.35f * entity.getRandom().nextFloat()))));
            thrown.setPickupItem(stack);
            entity.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, next);
        } else {
            thrown.shootFromRotation(entity, entity.getXRot(), entity.getYHeadRot(), 0f, speed, entity instanceof Player ? 0.6f : 3f);
        }
        thrown.judge(aimedDistance(entity, level), speed);
        thrown.launched(speed);
        thrown.pickup = infinite ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
        level.addFreshEntity(thrown);
        level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), ModSounds.THROW, entity.getSoundSource(), 1f,
            weapon.twoHanded() ? 0.8f : 1.0f + entity.getRandom().nextFloat() * 0.1f);
    }

    /** How far off what the thrower aims at is: a mob's target, or what a player looks at (up to 32 blocks). */
    private static double aimedDistance(LivingEntity entity, ServerLevel level) {
        if (entity instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null) {
            return entity.getEyePosition().distanceTo(mob.getTarget().getBoundingBox().getCenter());
        }
        net.minecraft.world.phys.Vec3 eye = entity.getEyePosition(), look = entity.getLookAngle();
        net.minecraft.world.phys.Vec3 end = eye.add(look.scale(32));
        var block = level.clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE, entity));
        double d = block.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? 32 : block.getLocation().distanceTo(eye);
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level, entity, eye, eye.add(look.scale(d)),
            entity.getBoundingBox().expandTowards(look.scale(d)).inflate(1.0), e -> e instanceof LivingEntity && e.isPickable() && !e.isSpectator(), 0.3f);
        return hit != null ? hit.getLocation().distanceTo(eye) : d;
    }

    /** A mob's throw: at the target's middle, where it will be, high enough for the drop on the way. */
    private static void aim(ThrownWeapon thrown, LivingEntity mob, LivingEntity target, float speed) {
        net.minecraft.world.phys.Vec3 from = thrown.position();
        net.minecraft.world.phys.Vec3 to = target.getBoundingBox().getCenter();
        double ticks = from.distanceTo(to) / speed;
        to = to.add(target.getDeltaMovement().multiply(1, 0, 1).scale(ticks));
        net.minecraft.world.phys.Vec3 d = to.subtract(from);
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        double drop = 0.5 * 0.05 * ticks * ticks;
        thrown.shoot(d.x, d.y + drop, d.z, speed, 1.2f);
    }

    /** Blocks a tick: spears fly fastest, two-handed weapons are heavy. */
    private static float speed(WeaponClass weapon, ThrowStyle style) {
        float speed = style == ThrowStyle.POINT ? 2.1f : 1.6f;
        if (weapon.twoHanded()) speed *= 0.75f;
        return speed;
    }
}
