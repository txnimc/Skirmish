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
        s.ensureStamina();
        float cost = SkirmishConfig.common().throwCost.get().floatValue();
        if (!canThrow(entity, s) || s.stamina <= 0f) return false;
        s.spend(cost);
        if (s.phase != Phase.IDLE) s.reset();
        s.throwing = 0;
        Network.toTrackingAndSelf(entity, new Payloads.Move(entity.getId(), Payloads.Move.THROW));
        return true;
    }

    public static void clientTick(CombatState s) {
        if (s.throwing < 0) return;
        if (++s.throwing >= LENGTH) s.throwing = -1;
    }

    /** Server, every tick of a throwing entity: lets go of the weapon at the release tick. */
    public static void tick(LivingEntity entity, CombatState s) {
        if (s.throwing < 0) return;
        s.throwing++;
        if (s.throwing == RELEASE && entity.level() instanceof ServerLevel level) release(entity, level);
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
        thrown.shootFromRotation(entity, entity.getXRot(), entity.getYHeadRot(), 0f, speed, entity instanceof Player ? 0.6f : 3f);
        thrown.launched(speed);
        thrown.pickup = infinite ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
        level.addFreshEntity(thrown);
        level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), ModSounds.THROW, entity.getSoundSource(), 1f,
            weapon.twoHanded() ? 0.8f : 1.0f + entity.getRandom().nextFloat() * 0.1f);
    }

    /** Blocks a tick: spears fly fastest, two-handed weapons are heavy. */
    private static float speed(WeaponClass weapon, ThrowStyle style) {
        float speed = style == ThrowStyle.POINT ? 2.1f : 1.6f;
        if (weapon.twoHanded()) speed *= 0.75f;
        return speed;
    }
}
