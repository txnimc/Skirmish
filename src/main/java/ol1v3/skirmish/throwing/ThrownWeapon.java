package ol1v3.skirmish.throwing;

import ol1v3.skirmish.body.Anatomy;
import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.Impacts;
import ol1v3.skirmish.combat.Strike;
import ol1v3.skirmish.combat.Strikes;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.registry.ModEntities;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.registry.ModTags;
import ol1v3.skirmish.weapon.DamageKind;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A thrown weapon. Swords and axes turn end over end, spears and halberds fly point first, maces tumble. It hits with
 * the weapon's own damage (more on a head), and where it meets a block it sticks in (wood, earth, hay: point or edge
 * first) or glances off (stone, metal, or the wrong end first) with a clatter, bouncing until it lies still. It stays
 * where it ends up until someone picks it up.
 */
public class ThrownWeapon extends AbstractArrow {
    public static final byte FLYING = 0, STUCK = 1, LYING = 2;
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> STYLE = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> REST_SPIN = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.FLOAT);

    /** Playtests and the debug overlay. */
    public static int thrown, hits, headHits, sticks, bounces;
    public static String last = "";
    public static final java.util.ArrayList<String> history = new java.util.ArrayList<>();

    private boolean dealtDamage;
    private float launchSpeed = 1.5f;
    private int bounced;

    public ThrownWeapon(EntityType<? extends ThrownWeapon> type, Level level) {
        super(type, level);
    }

    public ThrownWeapon(Level level, LivingEntity owner, ItemStack stack, ThrowStyle style) {
        super(ModEntities.THROWN_WEAPON, owner, level, stack, null);
        entityData.set(ITEM, stack.copy());
        entityData.set(STYLE, (byte) style.ordinal());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ITEM, ItemStack.EMPTY);
        builder.define(MODE, FLYING);
        builder.define(STYLE, (byte) 0);
        builder.define(REST_SPIN, 0f);
    }

    public ItemStack item() {
        return entityData.get(ITEM);
    }

    public ThrowStyle style() {
        return ThrowStyle.values()[Math.clamp(entityData.get(STYLE), 0, ThrowStyle.values().length - 1)];
    }

    public byte mode() {
        return entityData.get(MODE);
    }

    public void launched(float speed) {
        launchSpeed = speed;
        thrown++;
    }

    /** How far the weapon has turned end over end (degrees; 0 is point or edge first). */
    public float spin(float partial) {
        if (mode() != FLYING) return entityData.get(REST_SPIN);
        return style().spinPerTick() * (tickCount + partial);
    }

    /**
     * The turn at a point part way ({@code frac}) through this tick's move, while the server or client ticks it
     * (the render shows the position between the last tick and this one with the turn of the next).
     */
    private float spinAt(float frac) {
        return style().spinPerTick() * (tickCount + 1 + frac);
    }

    /** How far through this tick's move the weapon got to reach {@code at}. */
    private float fraction(Vec3 at) {
        Vec3 from = new Vec3(xo, yo, zo);
        double step = getDeltaMovement().length();
        return step < 1.0E-4 ? 0f : (float) Math.clamp(from.distanceTo(at) / step, 0.0, 1.0);
    }

    /** Point or edge first (the blade, not the hilt, leading), give or take {@code window} degrees either way. */
    private boolean leading(float spin, float window) {
        if (style() == ThrowStyle.POINT) return true;
        if (style() == ThrowStyle.TUMBLE) return false;
        float a = ((spin % 360f) + 360f) % 360f;
        return a <= window || a >= 360f - window;
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(Items.IRON_SWORD);
    }

    @Override
    protected float getWaterInertia() {
        return 0.8f;
    }

    @Override
    protected void tickDespawn() {
        // a weapon stays where it fell: only the ones nobody may pick up go away
        if (pickup != Pickup.ALLOWED) super.tickDespawn();
    }

    @Override
    protected @Nullable EntityHitResult findHitEntity(Vec3 from, Vec3 to) {
        return dealtDamage ? null : super.findHitEntity(from, to);
    }

    @Override
    protected java.util.Collection<EntityHitResult> findHitEntities(Vec3 from, Vec3 to) {
        EntityHitResult hit = findHitEntity(from, to);
        return hit != null ? java.util.List.of(hit) : java.util.List.of();
    }

    // --- hitting a body ---------------------------------------------------------------------------------------------

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        dealtDamage = true;
        Vec3 v = getDeltaMovement();
        if (!(level() instanceof ServerLevel level)) {
            setDeltaMovement(v.scale(-0.08).add(0, 0.15, 0));
            return;
        }
        ItemStack stack = getPickupItemStackOrigin();
        WeaponClass weapon = WeaponClasses.of(level, stack);
        SkirmishConfig.Common config = SkirmishConfig.common();
        // forgiving: anything but the very hilt counts as the edge or point
        boolean edge = leading(spinAt(fraction(result.getLocation())), 130f);
        DamageKind kind = style() == ThrowStyle.TUMBLE ? DamageKind.BLUNT
            : style() == ThrowStyle.POINT ? DamageKind.PIERCE
            : !edge ? DamageKind.BLUNT
            : weapon != null ? weapon.damageKind(AttackType.RIGHT) : DamageKind.SLASH;
        BodyPart part = BodyPart.TORSO;
        Vec3 point = result.getLocation();
        if (target instanceof LivingEntity living) part = Anatomy.locate(living, point);
        float speed = (float) v.length();
        float multiplier = config.throwDamage.get().floatValue() * Math.clamp(speed / Math.max(0.1f, launchSpeed), 0.45f, 1.15f);
        multiplier *= weapon != null ? weapon.parts().get(part) : WeaponClass.PartDamage.DEFAULT.get(part);
        if (part == BodyPart.HEAD) multiplier *= config.throwHeadshot.get().floatValue();
        if (!edge && style() == ThrowStyle.SPIN) multiplier *= 0.45f;
        if (target instanceof LivingEntity living) multiplier *= Anatomy.resist(living, part, kind);
        float base = baseDamage(stack);
        Entity owner = getOwner();
        DamageSource source = damageSources().thrown(this, owner == null ? this : owner);
        boolean hurt;
        if (owner instanceof LivingEntity attacker) {
            Strike strike = new Strike(attacker, target, weapon, style() == ThrowStyle.POINT ? AttackType.STAB : AttackType.OVERHEAD, kind, part, point,
                v.normalize(), multiplier, true);
            hurt = Strike.withHit(() -> target.hurtServer(level, source, base), () -> Strikes.deliver(strike));
        } else {
            hurt = target.hurtServer(level, source, base * multiplier);
        }
        if (hurt) {
            hits++;
            if (part == BodyPart.HEAD) headHits++;
            last = "hit " + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).getPath() + " " + part.getSerializedName()
                + " " + kind.getSerializedName() + String.format(java.util.Locale.ROOT, " x%.2f base %.1f", multiplier, base);
            wear(stack);
            if (target instanceof LivingEntity living) doKnockback(living, source);
        } else {
            last = "no hurt on " + target.getType().toShortString() + " (" + part.getSerializedName() + ")";
            playSound(ModSounds.CLATTER, 0.8f, 1.2f);
        }
        // it falls away from what it hit
        setDeltaMovement(v.scale(-0.08).add(0, 0.15, 0));
        needsSync = true;
    }

    /** The item's attack damage (the attribute it gives in the main hand, plus the base of 1). */
    private float baseDamage(ItemStack stack) {
        double[] sum = {1.0};
        var modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            modifiers.forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
                if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE) {
                    sum[0] += modifier.amount();
                }
            });
        }
        return (float) Math.max(1.0, sum[0]);
    }

    private void wear(ItemStack stack) {
        if (!stack.isDamageableItem()) return;
        int damage = Math.min(stack.getMaxDamage() - 1, stack.getDamageValue() + 1);
        stack.setDamageValue(damage);
        ItemStack shown = item().copy();
        shown.setDamageValue(damage);
        entityData.set(ITEM, shown);
    }

    // --- hitting a block --------------------------------------------------------------------------------------------

    @Override
    protected void onHitBlock(BlockHitResult result) {
        BlockState state = level().getBlockState(result.getBlockPos());
        Vec3 v = getDeltaMovement();
        double speed = v.length();
        Direction face = result.getDirection();
        Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        double square = speed > 1.0E-4 ? -v.dot(n) / speed : 0; // 1: straight in, 0: grazing
        boolean soft = state.is(ModTags.THROW_STICKS);
        float spin = spinAt(fraction(result.getLocation()));
        // the blade bites when it leads (a spinning sword's edge, not only its point); the hilt first knocks it away
        boolean stick = soft && style() != ThrowStyle.TUMBLE && leading(spin, state.is(ModTags.BLADE_SINKS) ? 100f : 110f)
            && speed > 0.4 && square > 0.3;
        if (!level().isClientSide() && !state.isAir()) {
            history.add(String.format(java.util.Locale.ROOT, "%s spin %.0f (tick %d) speed %.2f square %.2f soft %b", state.getBlock().getDescriptionId()
                .replace("block.minecraft.", ""), ((spin % 360) + 360) % 360, tickCount, speed, square, soft));
            while (history.size() > 12) history.removeFirst();
        }
        if (stick) {
            float rest = spin;
            super.onHitBlock(result); // in the ground: stopped, the shake of an arrow
            entityData.set(REST_SPIN, rest);
            entityData.set(MODE, STUCK);
            if (level() instanceof ServerLevel level) {
                sticks++;
                last = "stuck in " + state.getBlock().getDescriptionId() + String.format(java.util.Locale.ROOT, " at %.0f deg", ((rest % 360) + 360) % 360);
                playSound(ModSounds.STICK, 1.0f, 0.9f + random.nextFloat() * 0.2f);
                Impacts.mark(level, result, 6f);
            }
            return;
        }
        // a glance: the part along the face carries on, the part into it comes back much weaker
        Vec3 into = n.scale(v.dot(n));
        Vec3 along = v.subtract(into);
        double keep = soft ? 0.35 : 0.6, back = soft ? 0.12 : 0.32;
        Vec3 out = along.scale(keep).subtract(into.scale(back));
        // a little scatter from the edge, the same on both sides (seeded by the entity and tick)
        long seed = getId() * 31L + tickCount;
        double jx = ((seed * 1103515245L + 12345L) >> 8 & 255) / 255.0 - 0.5, jz = ((seed * 22695477L + 1L) >> 8 & 255) / 255.0 - 0.5;
        out = out.add(jx * 0.06 * speed, 0, jz * 0.06 * speed);
        Vec3 at = result.getLocation().add(n.scale(0.03));
        setPos(at);
        bounced++;
        if (out.length() < 0.14 && face == Direction.UP) {
            // too slow to bounce again: it comes to rest, lying flat
            setDeltaMovement(Vec3.ZERO);
            entityData.set(REST_SPIN, getYRot());
            entityData.set(MODE, LYING);
            setInGround(true);
            if (!level().isClientSide()) playSound(ModSounds.CLATTER, 0.5f, 0.8f);
            return;
        }
        setDeltaMovement(out);
        needsSync = true;
        if (level() instanceof ServerLevel level) {
            bounces++;
            last = "bounced off " + state.getBlock().getDescriptionId() + String.format(java.util.Locale.ROOT, " %.2f -> %.2f", speed, out.length());
            float volume = (float) Math.min(1.0, 0.3 + speed);
            playSound(ModSounds.CLATTER, volume, soft ? 0.75f : 1.0f + random.nextFloat() * 0.2f);
            var sounds = state.getSounds(level);
            sounds.hitSound().ifPresent(sound -> level.playSound(null, at.x, at.y, at.z, sound.value(), getSoundSource(), volume * 0.8f * sounds.volume(), sounds.pitch() * 0.9f));
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 4 + (int) (speed * 6), 0.05, 0.05, 0.05, 0.1);
            if (!soft && speed > 0.6) {
                level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 5, 0.04, 0.04, 0.04, 0.25);
                Impacts.mark(level, result, (float) (speed * 5));
            }
        }
    }

    @Override
    protected SoundEvent getDefaultHitGroundSoundEvent() {
        return ModSounds.STICK;
    }

    // --- picking it up ----------------------------------------------------------------------------------------------

    @Override
    public void playerTouch(Player player) {
        if (mode() == FLYING && !isInGround()) return;
        super.playerTouch(player);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("DealtDamage", dealtDamage);
        output.putByte("Mode", mode());
        output.putByte("Style", entityData.get(STYLE));
        output.putFloat("RestSpin", entityData.get(REST_SPIN));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        dealtDamage = input.getBooleanOr("DealtDamage", false);
        entityData.set(MODE, input.getByteOr("Mode", FLYING));
        entityData.set(STYLE, input.getByteOr("Style", (byte) 0));
        entityData.set(REST_SPIN, input.getFloatOr("RestSpin", 0f));
        entityData.set(ITEM, getPickupItemStackOrigin().copy());
    }

    public static void resetStats() {
        thrown = hits = headHits = sticks = bounces = 0;
        history.clear();
        last = "";
    }

    public static String describe() {
        return "thrown " + thrown + " hits " + hits + " head " + headHits + " stuck " + sticks + " bounces " + bounces + ": " + last + " | " + String.join("; ", history);
    }
}
