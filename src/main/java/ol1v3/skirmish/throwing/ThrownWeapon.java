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
import net.minecraft.util.Mth;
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
 * where it ends up until someone picks it up. Edge or point first into a living body it stays in the body
 * ({@link #BODY}): drawn there, carried along, until the body dies (it falls out), someone pulls it out (an empty hand
 * on the body) or, in a player, it works loose after a while.
 */
public class ThrownWeapon extends AbstractArrow {
    public static final byte FLYING = 0, STUCK = 1, LYING = 2, BODY = 3;
    /** Ticks a weapon stays in a player before it works loose. */
    public static final int LOOSE_IN_PLAYER = 200;
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> STYLE = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> REST_SPIN = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.FLOAT);
    /** In a body: the body's entity id, where in it (body space, see {@link #toWorld}) and the weapon's yaw there. */
    /** Degrees a tick it turns end over end (the style's, set to arrive edge first where the thrower aimed). */
    private static final EntityDataAccessor<Float> SPIN_RATE = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> HOST = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3fc> OFFSET = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> REL_YAW = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.FLOAT);

    /** Playtests and the debug overlay. */
    public static int thrown, hits, headHits, sticks, bounces, inBodies, pulled, fellOut, parried, dodged;
    public static String last = "";
    public static final java.util.ArrayList<String> history = new java.util.ArrayList<>();

    private boolean dealtDamage;
    private float launchSpeed = 1.5f;
    private int bounced;
    /** In a body: the body's id once it is found again after a reload, and ticks spent in it. */
    private java.util.@Nullable UUID hostId;
    private int inBody, hostMissing;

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
        builder.define(SPIN_RATE, -1f);
        builder.define(HOST, -1);
        builder.define(OFFSET, new org.joml.Vector3f());
        builder.define(REL_YAW, 0f);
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

    /** What is picked up (and drawn) when it is found again. */
    public void setPickupItem(ItemStack stack) {
        setPickupItemStack(stack);
        entityData.set(ITEM, stack.copy());
    }

    /**
     * The thrower judges the distance: the weapon turns just fast enough to arrive edge (or point) first at
     * {@code distance} blocks (what they aimed at), close to its style's own turn.
     */
    public void judge(double distance, float speed) {
        float base = style().spinPerTick();
        if (base <= 0f) return;
        double pos = 0, v = speed, t = 0;
        double to = Math.max(0.5, distance - 0.3);
        while (pos + v < to && t < 100) {
            pos += v;
            v *= 0.99;
            t++;
        }
        // the move that arrives is made in tick t + 1 (tickCount counts the ticks begun), part way through
        t += 1 + Math.clamp((to - pos) / Math.max(0.05, v), 0, 1);
        long turns = Math.max(1, Math.round(base * t / 360.0));
        entityData.set(SPIN_RATE, (float) Math.clamp(360.0 * turns / t, base * 0.5, base * 2.0));
    }

    private float spinRate() {
        float rate = entityData.get(SPIN_RATE);
        return rate >= 0f ? rate : style().spinPerTick();
    }

    public void launched(float speed) {
        launchSpeed = speed;
        thrown++;
    }

    /** How far the weapon has turned end over end (degrees; 0 is point or edge first). */
    public float spin(float partial) {
        if (mode() != FLYING) return entityData.get(REST_SPIN);
        return spinRate() * (tickCount + partial);
    }

    /**
     * The turn at a point part way ({@code frac}) through this tick's move, while the server or client ticks it
     * (the render shows the position between the last tick and this one with the turn of the next).
     */
    private float spinAt(float frac) {
        return spinRate() * (tickCount + frac);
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

    /** A dodge's moment of grace lets a thrown weapon fly by. */
    @Override
    protected boolean canHitEntity(Entity target) {
        if (target instanceof LivingEntity living && ol1v3.skirmish.combat.CombatHolder.of(living).iframes > 0) {
            if (!level().isClientSide() && dodgedBy.add(target.getId())) {
                dodged++;
                last = "dodged by " + target.getType().toShortString();
            }
            return false;
        }
        return super.canHitEntity(target);
    }

    private final it.unimi.dsi.fastutil.ints.IntSet dodgedBy = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();

    /** A parry facing the throw knocks the weapon aside (and opens a riposte like any parry). */
    private boolean parriedBy(ServerLevel level, LivingEntity defender, Vec3 v) {
        var ds = ol1v3.skirmish.combat.CombatHolder.of(defender);
        if (ds.phase != ol1v3.skirmish.combat.Phase.PARRY || v.lengthSqr() < 1.0E-6) return false;
        Vec3 look = defender.getLookAngle().multiply(1, 0, 1);
        Vec3 from = v.scale(-1).multiply(1, 0, 1);
        if (look.lengthSqr() < 1.0E-6 || from.lengthSqr() < 1.0E-6 || look.normalize().dot(from.normalize()) < Math.cos(Math.toRadians(75))) return false;
        ds.ensureStamina();
        ds.spend(6f);
        ds.parried();
        ol1v3.skirmish.combat.ServerCombat.broadcast(defender, ds, true);
        setDeltaMovement(v.scale(-0.15).add(look.normalize().cross(new Vec3(0, 1, 0)).scale(0.12)).add(0, 0.22, 0));
        Vec3 at = position();
        level.playSound(null, at.x, at.y, at.z, ModSounds.PARRY, getSoundSource(), 1f, 1.1f);
        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.1, 0.1, 0.1, 0.25);
        parried++;
        last = "parried by " + defender.getType().toShortString();
        needsSync = true;
        return true;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        dealtDamage = true;
        Vec3 v = getDeltaMovement();
        if (!(level() instanceof ServerLevel level)) {
            setDeltaMovement(v.scale(-0.08).add(0, 0.15, 0));
            return;
        }
        if (target instanceof LivingEntity defender && parriedBy(level, defender, v)) return;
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
            if (target instanceof LivingEntity living) {
                doKnockback(living, source);
                // edge or point first into a body that is still standing: it stays in
                boolean sticks = config.throwStickBodies.get() && edge && style() != ThrowStyle.TUMBLE && living.isAlive()
                    && Anatomy.body(living).blood() != ol1v3.skirmish.body.Blood.MAGMA && Anatomy.body(living).blood() != ol1v3.skirmish.body.Blood.DUST;
                if (sticks) {
                    enterBody(living, point, v);
                    return;
                }
            }
        } else {
            last = "no hurt on " + target.getType().toShortString() + " (" + part.getSerializedName() + ")";
            playSound(ModSounds.CLATTER, 0.8f, 1.2f);
        }
        // it falls away from what it hit
        setDeltaMovement(v.scale(-0.08).add(0, 0.15, 0));
        needsSync = true;
    }

    // --- in a body ---------------------------------------------------------------------------------------------------

    /** A body's turn (living entities' yaw) applied to a point in its own space: +z ahead, +x to its left. */
    public static Vec3 toWorld(Vec3 local, float bodyYaw) {
        double r = Math.toRadians(bodyYaw), c = Math.cos(r), s = Math.sin(r);
        return new Vec3(local.x * c - local.z * s, local.y, local.x * s + local.z * c);
    }

    public static Vec3 toLocal(Vec3 world, float bodyYaw) {
        double r = Math.toRadians(bodyYaw), c = Math.cos(r), s = Math.sin(r);
        return new Vec3(world.x * c + world.z * s, world.y, -world.x * s + world.z * c);
    }

    private void enterBody(LivingEntity host, Vec3 point, Vec3 v) {
        // a little way in, along the flight
        Vec3 in = point.add(v.normalize().scale(style() == ThrowStyle.POINT ? 0.25 : 0.12)).subtract(host.position());
        Vec3 local = toLocal(in, host.yBodyRot);
        entityData.set(OFFSET, new org.joml.Vector3f((float) local.x, (float) local.y, (float) local.z));
        // arrows turn the other way from bodies: the weapon keeps its angle to the body as the body turns
        entityData.set(REL_YAW, getYRot() + host.yBodyRot);
        entityData.set(REST_SPIN, style() == ThrowStyle.POINT ? 0f : spinAt(1f));
        entityData.set(HOST, host.getId());
        entityData.set(MODE, BODY);
        hostId = host.getUUID();
        inBody = 0;
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);
        noPhysics = true;
        inBodies++;
        last += " (stuck in it)";
        // a mob holding a weapon of yours doesn't wander off and despawn with it
        if (host instanceof net.minecraft.world.entity.Mob mob) mob.setPersistenceRequired();
        playSound(ModSounds.STICK, 0.8f, 0.7f);
    }

    /** The body this weapon is in (null when it isn't in one, or the body isn't here). */
    public @Nullable LivingEntity host() {
        if (mode() != BODY) return null;
        Entity e = level().getEntity(entityData.get(HOST));
        if (e == null && hostId != null && !level().isClientSide()) {
            e = level().getEntity(hostId);
            if (e != null) entityData.set(HOST, e.getId());
        }
        return e instanceof LivingEntity living ? living : null;
    }

    /** Where in the world the weapon sits in its body at {@code partial} (null when it isn't in one). */
    public @Nullable Vec3 bodyPoint(LivingEntity host, float partial) {
        org.joml.Vector3fc o = entityData.get(OFFSET);
        float yaw = Mth.rotLerp(partial, host.yBodyRotO, host.yBodyRot);
        return host.getPosition(partial).add(toWorld(new Vec3(o.x(), o.y(), o.z()), yaw));
    }

    /** The weapon's yaw (arrow convention) in its body at {@code partial}. */
    public float bodyYaw(LivingEntity host, float partial) {
        return entityData.get(REL_YAW) - Mth.rotLerp(partial, host.yBodyRotO, host.yBodyRot);
    }

    @Override
    public void tick() {
        if (mode() != BODY) {
            super.tick();
            return;
        }
        LivingEntity host = host();
        if (level().isClientSide()) {
            if (host != null) {
                setOldPosAndRot();
                setPos(bodyPoint(host, 1f));
            }
            return;
        }
        if (host == null) {
            // after a reload the body may come in a moment later; a body that is gone for good lets it fall
            if (++hostMissing > 60) fallOut(null);
            return;
        }
        hostMissing = 0;
        inBody++;
        if (!host.isAlive() || host.isRemoved()) {
            fallOut(host);
            return;
        }
        if (host instanceof Player && inBody > LOOSE_IN_PLAYER) {
            fallOut(host);
            return;
        }
        setOldPosAndRot();
        setPos(bodyPoint(host, 1f));
        setYRot(bodyYaw(host, 1f));
    }

    /** Out of the body (it died, it is gone, the weapon worked loose): it drops and comes to rest where it lands. */
    public void fallOut(@Nullable LivingEntity host) {
        entityData.set(MODE, FLYING);
        entityData.set(HOST, -1);
        hostId = null;
        noPhysics = false;
        setNoGravity(false);
        dealtDamage = true;
        Vec3 out = host != null ? position().subtract(host.position()).multiply(1, 0, 1) : Vec3.ZERO;
        out = out.lengthSqr() > 1.0E-6 ? out.normalize().scale(0.12) : Vec3.ZERO;
        setDeltaMovement(out.add(0, 0.12, 0));
        fellOut++;
        needsSync = true;
    }

    /** Pulled out by a hand: the weapon goes to the one who pulls it (or drops at their feet when their hands are full). */
    public void pullOut(Player player) {
        ItemStack stack = getPickupItemStackOrigin().copy();
        LivingEntity host = host();
        if (!player.getInventory().add(stack)) player.spawnAtLocation((ServerLevel) level(), stack);
        pulled++;
        if (host != null && level() instanceof ServerLevel level) {
            level.playSound(null, host.getX(), host.getY(), host.getZ(), ModSounds.SINK, getSoundSource(), 0.8f, 1.3f);
        }
        discard();
    }

    /** The weapons in this body, the last one in first. */
    public static java.util.List<ThrownWeapon> inBody(LivingEntity host) {
        java.util.List<ThrownWeapon> list = host.level().getEntitiesOfClass(ThrownWeapon.class, host.getBoundingBox().inflate(2.0),
            w -> w.mode() == BODY && w.entityData.get(HOST) == host.getId());
        list.sort(java.util.Comparator.comparingInt((ThrownWeapon w) -> w.inBody));
        return list;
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
            // the arrow is pulled back out of the block by up to 0.09: it rests just outside the face where it met it
            // (lit by the air there) and its leading edge is drawn sunk in from there (ThrownWeaponRenderer)
            setPos(result.getLocation().subtract(v.normalize().scale(0.01)));
            entityData.set(REST_SPIN, rest);
            entityData.set(MODE, STUCK);
            if (level() instanceof ServerLevel level) {
                sticks++;
                last = "stuck in " + state.getBlock().getDescriptionId() + String.format(java.util.Locale.ROOT, " at %.0f deg", ((rest % 360) + 360) % 360);
                playSound(ModSounds.STICK, 1.0f, 0.9f + random.nextFloat() * 0.2f);
                // point first (a spear, or a sword at the end of its turn): a hole; an edge: a scuff
                float turn = ((rest % 360f) + 360f) % 360f;
                boolean point = style() == ThrowStyle.POINT || turn < 30f || turn > 330f;
                if (point && ol1v3.skirmish.combat.Chopping.choppable(state)) {
                    Impacts.gash(level, result, v.normalize(), 1, 0, false, Impacts.puncture((float) (speed * 5)));
                } else {
                    Impacts.mark(level, result, 6f, point);
                }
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
                Impacts.mark(level, result, (float) (speed * 5), false);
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
        if ((mode() == FLYING && !isInGround()) || mode() == BODY) return;
        super.playerTouch(player);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("DealtDamage", dealtDamage);
        output.putByte("Mode", mode());
        output.putByte("Style", entityData.get(STYLE));
        output.putFloat("RestSpin", entityData.get(REST_SPIN));
        output.putFloat("SpinRate", entityData.get(SPIN_RATE));
        if (mode() == BODY && hostId != null) {
            output.store("Host", net.minecraft.core.UUIDUtil.CODEC, hostId);
            org.joml.Vector3fc o = entityData.get(OFFSET);
            output.putFloat("BodyX", o.x());
            output.putFloat("BodyY", o.y());
            output.putFloat("BodyZ", o.z());
            output.putFloat("BodyYaw", entityData.get(REL_YAW));
            output.putInt("InBody", inBody);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        dealtDamage = input.getBooleanOr("DealtDamage", false);
        entityData.set(MODE, input.getByteOr("Mode", FLYING));
        entityData.set(STYLE, input.getByteOr("Style", (byte) 0));
        entityData.set(REST_SPIN, input.getFloatOr("RestSpin", 0f));
        entityData.set(SPIN_RATE, input.getFloatOr("SpinRate", -1f));
        entityData.set(ITEM, getPickupItemStackOrigin().copy());
        hostId = input.read("Host", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        if (mode() == BODY) {
            if (hostId == null) {
                entityData.set(MODE, FLYING);
            } else {
                entityData.set(OFFSET, new org.joml.Vector3f(input.getFloatOr("BodyX", 0f), input.getFloatOr("BodyY", 1f), input.getFloatOr("BodyZ", 0f)));
                entityData.set(REL_YAW, input.getFloatOr("BodyYaw", 0f));
                inBody = input.getIntOr("InBody", 0);
                noPhysics = true;
                setNoGravity(true);
            }
        }
    }

    public static void resetStats() {
        thrown = hits = headHits = sticks = bounces = inBodies = pulled = fellOut = parried = dodged = 0;
        history.clear();
        last = "";
    }

    public static String describe() {
        return "thrown " + thrown + " hits " + hits + " head " + headHits + " stuck " + sticks + " bounces " + bounces + " in bodies " + inBodies + " pulled " + pulled + " fell out " + fellOut
            + " parried " + parried + " dodged " + dodged + ": " + last + " | " + String.join("; ", history);
    }
}
