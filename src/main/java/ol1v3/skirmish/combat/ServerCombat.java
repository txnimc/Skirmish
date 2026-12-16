package ol1v3.skirmish.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.registry.ModTags;
import ol1v3.skirmish.weapon.AttackStats;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The server side of the combat: intents, the state machine, hit tracing, parries and mob attacks. */
public final class ServerCombat {
    private static final Identifier EXHAUSTED = Skirmish.id("exhausted");
    /** Intents that arrive a little early (latency) wait this many ticks for their moment. */
    private static final int QUEUE_TICKS = 4;

    private ServerCombat() {
    }

    // --- intents -------------------------------------------------------------------------------------------------

    public static void onIntent(ServerPlayer player, Payloads.Intent intent) {
        CombatState s = CombatHolder.of(player);
        AttackType type = AttackType.byId(intent.attackType());
        int angle = sanitize(type, intent.angle());
        if (type != AttackType.STAB) type = Swing.category(angle);
        if (!tryIntent(player, s, intent.kind(), type, angle)) {
            if (intent.kind() == Payloads.Intent.ATTACK || intent.kind() == Payloads.Intent.PARRY) {
                s.queuedKind = intent.kind();
                s.queuedType = type;
                s.queuedAngle = angle;
                s.queuedTicks = QUEUE_TICKS;
            } else {
                broadcast(player, s, true);
            }
        }
    }

    /** A swing's angle as the rules allow it; a stab leans at most 25 degrees to a side. */
    static int sanitize(AttackType type, int angle) {
        if (type != AttackType.STAB) return Swing.clampAngle(angle);
        return Math.clamp(angle, -25, 25);
    }

    private static boolean tryIntent(ServerPlayer player, CombatState s, int kind, AttackType type, int angle) {
        s.ensureStamina();
        WeaponClass weapon = WeaponClasses.of(player.level(), player.getMainHandItem());
        SkirmishConfig.Common config = SkirmishConfig.common();
        switch (kind) {
            case Payloads.Intent.ATTACK -> {
                if (weapon == null || player.isSpectator()) return false;
                if (type == AttackType.STAB && !weapon.canStab()) return false;
                AttackStats stats = weapon.stats(type);
                if (s.canMorph(type, angle) && s.weapon == weapon) {
                    s.spend(stats.stamina() * config.morphExtraCost.get().floatValue());
                    s.morph(type, angle);
                } else if (s.phase == Phase.WINDUP && s.weapon == weapon && !s.isDifferent(type, angle)) {
                    return true; // the same attack again: nothing to do
                } else if (s.canStartAttack() && s.stamina > 0f) {
                    s.spend(stats.stamina());
                    s.startAttack(weapon, type, angle);
                } else {
                    return false;
                }
                s.targetId = -1;
                broadcast(player, s, false);
                return true;
            }
            case Payloads.Intent.FEINT -> {
                if (!s.canFeint()) return false;
                s.spend(config.feintCost.get().floatValue());
                s.feint();
                play(player, ModSounds.FEINT, 0.6f, 1.2f);
                broadcast(player, s, false);
                return true;
            }
            case Payloads.Intent.PARRY -> {
                if (weapon == null || !s.canParry()) return false;
                if (s.phase == Phase.WINDUP) s.spend(config.feintCost.get().floatValue());
                s.startParry(weapon);
                broadcast(player, s, false);
                return true;
            }
            case Payloads.Intent.DODGE -> {
                if (!s.canDodge() || s.stamina < config.dodgeCost.get().floatValue()) return false;
                s.spend(config.dodgeCost.get().floatValue());
                s.iframes = config.dodgeIFrames.get();
                s.dodgeCooldown = config.dodgeCooldown.get();
                if (s.phase == Phase.WINDUP || s.phase == Phase.PARRY) s.reset();
                play(player, ModSounds.DODGE, 0.5f, 1.0f);
                broadcast(player, s, false);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    // --- ticking -------------------------------------------------------------------------------------------------

    /** Every server tick of every living entity. */
    public static void tick(LivingEntity entity) {
        CombatState s = CombatHolder.of(entity);
        if (entity instanceof ServerPlayer player) {
            tickPlayer(player, s);
        } else if (entity instanceof Mob mob) {
            tickMob(mob, s);
        } else {
            s.tick();
        }
    }

    private static void tickPlayer(ServerPlayer player, CombatState s) {
        s.ensureStamina();
        if (s.phase.isAttack() || s.phase == Phase.PARRY) {
            WeaponClass held = WeaponClasses.of(player.level(), player.getMainHandItem());
            if (held != s.weapon || !player.isAlive()) {
                s.reset();
                broadcast(player, s, true);
            }
        }
        boolean changed = s.tick();
        TurnCap.step(player, s);
        if (changed && s.phase == Phase.RELEASE) {
            play(player, s.type == AttackType.STAB ? ModSounds.STAB : ModSounds.SWING, 0.8f, pitchFor(s.weapon));
        }
        if (s.phase == Phase.RELEASE) traceSwing(player, s);

        if (s.queuedTicks > 0) {
            s.queuedTicks--;
            if (tryIntent(player, s, s.queuedKind, s.queuedType, s.queuedAngle)) {
                s.queuedTicks = 0;
            } else if (s.queuedTicks == 0) {
                broadcast(player, s, true);
            }
        }

        tickBowDrain(player, s);
        s.tickStamina();
        applyExhaustion(player, s);
        sendStamina(player, s);
    }

    private static float pitchFor(WeaponClass weapon) {
        if (weapon == null) return 1f;
        return weapon.twoHanded() ? 0.8f : 1.05f;
    }

    private static void tickBowDrain(ServerPlayer player, CombatState s) {
        float perSecond = SkirmishConfig.common().bowDrainPerSecond.get().floatValue();
        if (perSecond <= 0f || !player.isUsingItem() || !(player.getUseItem().getItem() instanceof BowItem) || player.isCreative()) return;
        s.drainCarry += perSecond / 20f;
        if (s.drainCarry >= 1f) {
            float whole = (float) Math.floor(s.drainCarry);
            s.drainCarry -= whole;
            s.spend(whole);
        }
        if (s.exhausted) player.stopUsingItem();
    }

    private static void applyExhaustion(ServerPlayer player, CombatState s) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean has = speed.hasModifier(EXHAUSTED);
        if (s.exhausted && !has) {
            speed.addTransientModifier(new AttributeModifier(EXHAUSTED, -SkirmishConfig.common().exhaustedSlowness.get().floatValue(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!s.exhausted && has) {
            speed.removeModifier(EXHAUSTED);
        }
    }

    private static void sendStamina(ServerPlayer player, CombatState s) {
        boolean changed = Math.abs(s.stamina - s.sentStamina) >= 0.5f || s.exhausted != s.sentExhausted
            || (s.stamina >= s.maxStamina() && s.sentStamina < s.maxStamina()) || s.riposteTicks != s.sentRiposte;
        if (!changed) return;
        s.sentStamina = s.stamina;
        s.sentExhausted = s.exhausted;
        s.sentRiposte = s.riposteTicks;
        Network.toPlayer(player, new Payloads.Stamina(s.stamina, s.maxStamina(), s.exhausted, s.riposteTicks, s.parryCooldown));
    }

    // --- the swing -----------------------------------------------------------------------------------------------

    private record Hit(Entity entity, Vec3 point, double distance, int step, float t) {
    }

    private static void traceSwing(ServerPlayer player, CombatState s) {
        WeaponClass weapon = s.weapon;
        if (weapon == null || s.length <= 0) return;
        float from = s.lastTraced;
        float to = Math.min(1f, (s.tick + 1f) / s.length);
        s.lastTraced = to;
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        float reach = weapon.reach();
        boolean debug = SkirmishConfig.common().debugTrace.get();
        boolean bounce = SkirmishConfig.common().bounceOffBlocks.get();
        boolean ignoreFloor = Bounce.ignoresFloor(s.aimPitch);
        boolean sinks = weapon.stopsOnHit();
        List<Entity> candidates = level.getEntities(player, player.getBoundingBox().inflate(reach + 2.0), e -> canBeHit(player, e, s));

        List<Hit> hits = new ArrayList<>();
        BlockHitResult wall = null;
        float wallAt = 0f;
        org.joml.Vector3d lastTip = null;
        float lastT = from;
        int steps = 6;
        for (int k = 0; k <= steps; k++) {
            float f = k / (float) steps;
            float t = from + (to - from) * f;
            // the aim moves through the tick with the (turn capped) look
            Vec3[] basis = Swing.basis(TurnCap.yaw(s, f), TurnCap.pitch(s, f));
            Swing.Pose pose = Swing.release(s.type, s.angle, t, reach);
            org.joml.Vector3d aEye = blade(pose, weapon), bEye = pose.tip();
            Vec3 a = Swing.toWorld(eye, basis, aEye);
            Vec3 b = Swing.toWorld(eye, basis, bEye);
            Vec3 end = b;
            if (bounce) {
                // the blade itself, then the tip's path since the last step (a thin wall between two steps); only
                // where the blade is in front of the body, so tunnels leave room to swing
                BlockHitResult w = Bounce.clipInRoom(level, player, eye, basis, aEye, bEye, ignoreFloor);
                if (w != null) {
                    end = w.getLocation();
                    wallAt = k == 0 ? t : touch(player, s, weapon, eye, lastT, t, ignoreFloor);
                } else if (lastTip != null) {
                    w = Bounce.clipInRoom(level, player, eye, basis, lastTip, bEye, ignoreFloor);
                    wallAt = t;
                }
                if (w != null) wall = w;
            }
            if (debug && k % 2 == 0) drawSegment(level, a, end);
            for (Entity e : candidates) {
                if (s.hit.contains(e.getId()) || hits.stream().anyMatch(h -> h.entity == e)) continue;
                AABB box = e.getBoundingBox().inflate(e.getPickRadius() + 0.1);
                Vec3 point = box.contains(a) ? a : box.clip(a, end).orElse(null);
                if (point == null) continue;
                if (blocked(player, eye, point)) continue;
                hits.add(new Hit(e, point, eye.distanceTo(point), k, t));
            }
            lastTip = bEye;
            lastT = t;
            // an axe or a mace stops in the first thing it hits
            if (wall != null || (sinks && !hits.isEmpty())) break;
        }
        hits.sort(Comparator.comparingInt(Hit::step).thenComparingDouble(Hit::distance));
        if (sinks && hits.size() > 1) hits.subList(1, hits.size()).clear();
        if (sinks && !hits.isEmpty()) wall = null; // stopped in the target before the wall
        for (Hit hit : hits) {
            s.hit.add(hit.entity.getId());
            if (resolvePlayerHit(player, s, weapon, hit)) return;
        }
        if (s.phase != Phase.RELEASE) return;
        if (sinks && !hits.isEmpty()) {
            // stuck in the target for a moment, then pulled out
            s.impact(CombatState.IMPACT_SINK, hits.get(0).t, 3, false);
            s.sinks++;
            broadcast(player, s, true);
        } else if (wall != null) {
            BlockState state = level.getBlockState(wall.getBlockPos());
            if (!s.hit.isEmpty()) {
                // it cut through something and then met the wall: the target took the blow, no clang
                s.impact(CombatState.IMPACT_SINK, wallAt, 0, false);
                broadcast(player, s, true);
            } else if (Bounce.sinksInto(state)) {
                bite(player, s, wall, state, wallAt);
            } else {
                glance(player, s, wall, state, wallAt);
            }
        }
    }

    /**
     * Where between two release points the blade first touches a block (so the bounce is drawn touching it): a few
     * halvings between {@code t0} (clear) and {@code t1} (in the block).
     */
    private static float touch(ServerPlayer player, CombatState s, WeaponClass weapon, Vec3 eye, float t0, float t1, boolean ignoreFloor) {
        Vec3[] basis = Swing.basis(s.aimYaw, s.aimPitch);
        for (int i = 0; i < 5; i++) {
            float m = (t0 + t1) / 2;
            Swing.Pose pose = Swing.release(s.type, s.angle, m, weapon.reach());
            if (Bounce.clipInRoom(player.level(), player, eye, basis, blade(pose, weapon), pose.tip(), ignoreFloor) != null) t1 = m;
            else t0 = m;
        }
        return t1;
    }

    /** The blade glances off a block: the metal clang and the block's own breaking sound, sparks, a recoil. */
    private static void glance(ServerPlayer player, CombatState s, BlockHitResult wall, BlockState state, float at) {
        s.bounce(at, SkirmishConfig.common().bouncePenalty.get());
        s.bounces++;
        ServerLevel level = player.level();
        Vec3 p = wall.getLocation();
        float pitch = (s.weapon != null && s.weapon.twoHanded() ? 0.85f : 1.0f) + player.getRandom().nextFloat() * 0.15f;
        level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE, player.getSoundSource(), 0.9f, pitch);
        level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE_RING, player.getSoundSource(), 0.8f, pitch);
        blockSound(level, p, state, player, 0.85f);
        Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i()).scale(0.05);
        level.sendParticles(ParticleTypes.CRIT, p.x + out.x, p.y + out.y, p.z + out.z, 7, 0.05, 0.05, 0.05, 0.35);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x + out.x, p.y + out.y, p.z + out.z, 6, 0.05, 0.05, 0.05, 0.1);
        mark(player, s, wall);
        broadcast(player, s, true);
    }

    /** The blade bites into wood: stuck for a moment with a dull thunk and the wood's breaking sound, then pulled out. */
    private static void bite(ServerPlayer player, CombatState s, BlockHitResult wall, BlockState state, float at) {
        s.impact(CombatState.IMPACT_SINK, at, SkirmishConfig.common().bouncePenalty.get(), true);
        s.bounces++;
        s.sinks++;
        ServerLevel level = player.level();
        Vec3 p = wall.getLocation();
        float pitch = 0.9f + player.getRandom().nextFloat() * 0.15f;
        level.playSound(null, p.x, p.y, p.z, ModSounds.SINK, player.getSoundSource(), 1.0f, pitch);
        level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE, player.getSoundSource(), 0.25f, pitch * 0.8f);
        blockSound(level, p, state, player, 1.0f);
        Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i()).scale(0.05);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x + out.x, p.y + out.y, p.z + out.z, 10, 0.06, 0.06, 0.06, 0.12);
        mark(player, s, wall);
        broadcast(player, s, true);
    }

    /** A small scuff where the blade hit, 3 to 5 texels across by the attack's damage, shown for a minute. */
    private static void mark(ServerPlayer player, CombatState s, BlockHitResult wall) {
        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * (s.weapon != null ? s.weapon.stats(s.type).damage() : 1f);
        int size = damage < 7f ? 3 : damage < 10f ? 4 : 5;
        Vec3 p = wall.getLocation();
        Network.toTracking(player.level(), wall.getBlockPos(),
            new Payloads.Mark(wall.getBlockPos(), wall.getDirection().ordinal(), (float) p.x, (float) p.y, (float) p.z, size));
    }

    /** The block's own breaking sound (so stone, wood, dirt and metal each sound like themselves). */
    private static void blockSound(ServerLevel level, Vec3 p, BlockState state, ServerPlayer player, float volume) {
        var sounds = state.getSounds(level);
        sounds.breakSound().ifPresent(sound -> level.playSound(null, p.x, p.y, p.z, sound.value(), player.getSoundSource(),
            volume * sounds.volume(), sounds.pitch() * 0.95f));
    }

    static org.joml.Vector3d blade(Swing.Pose pose, WeaponClass weapon) {
        double along = Math.clamp(pose.length() - (weapon.reach() - weapon.bladeStart()), Swing.GRIP, pose.length());
        return new org.joml.Vector3d(pose.dir()).mul(along).add(pose.hand());
    }

    private static void drawSegment(ServerLevel level, Vec3 a, Vec3 b) {
        int n = (int) Math.ceil(a.distanceTo(b) / 0.2);
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, i / (double) Math.max(1, n));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    private static boolean canBeHit(ServerPlayer player, Entity e, CombatState s) {
        if (!e.isAlive() || !e.isPickable() || !e.isAttackable() || e.isSpectator()) return false;
        if (e == player.getVehicle() || player.isPassengerOfSameVehicle(e) || player.isAlliedTo(e)) return false;
        if (e instanceof OwnableEntity pet && pet.getOwner() == player) return false;
        if (e instanceof ArmorStand stand && stand.isMarker()) return false;
        return !s.hit.contains(e.getId());
    }

    private static boolean blocked(Entity attacker, Vec3 eye, Vec3 point) {
        // the same blocks a blade bounces off (leaves and the like don't hide a target)
        return Bounce.clip(attacker.level(), attacker, eye, point, false) != null;
    }

    /** Applies one hit of a player's swing. Returns true when the swing ends there (it was parried). */
    private static boolean resolvePlayerHit(ServerPlayer player, CombatState s, WeaponClass weapon, Hit hit) {
        if (hit.entity instanceof LivingEntity target) {
            CombatState ts = CombatHolder.of(target);
            if (ts.iframes > 0) return false;
            if (ts.phase == Phase.PARRY && facing(target, player)) {
                if (parry(target, ts, player, s, weapon.staminaDrain())) return true;
            }
            if (target instanceof Player && ts.phase == Phase.WINDUP && !ts.riposte) {
                ts.stagger(SkirmishConfig.common().flinchStagger.get());
                broadcast(target, ts, true);
            }
        }
        float multiplier = weapon.stats(s.type).damage();
        if (weapon.closeRange() > 0 && hit.distance < weapon.closeRange()) multiplier *= weapon.closeDamage();
        SkirmishAttack.perform(player, hit.entity, multiplier);
        return false;
    }

    /** Whether the defender faces the attacker closely enough for a parry to cover the attack. */
    public static boolean facing(LivingEntity defender, Entity attacker) {
        Vec3 look = defender.getViewVector(1f).multiply(1, 0, 1);
        Vec3 toAttacker = attacker.position().subtract(defender.position()).multiply(1, 0, 1);
        if (look.lengthSqr() < 1.0E-6 || toAttacker.lengthSqr() < 1.0E-6) return true;
        double cos = look.normalize().dot(toAttacker.normalize());
        return cos >= Math.cos(Math.toRadians(SkirmishConfig.common().parryAngle.get().floatValue()));
    }

    /**
     * A parry meets an attack. Returns true when it holds; false when the defender had too little stamina left (the
     * guard breaks: the hit lands and the defender is exhausted).
     */
    public static boolean parry(LivingEntity defender, CombatState ds, LivingEntity attacker, CombatState as, float drain) {
        ds.ensureStamina();
        if (ds.stamina < drain) {
            ds.spend(drain);
            ds.reset();
            broadcast(defender, ds, true);
            play(defender, ModSounds.GUARD_BREAK, 1f, 0.9f);
            return false;
        }
        ds.spend(drain);
        ds.refund(SkirmishConfig.common().parryRefund.get().floatValue());
        ds.parried();
        as.stagger(attacker instanceof Player ? SkirmishConfig.common().parriedStagger.get() : SkirmishConfig.common().mobStagger.get());
        if (attacker instanceof Mob mob) {
            Vec3 away = attacker.position().subtract(defender.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1.0E-6) {
                away = away.normalize().scale(0.45);
                mob.push(away.x, 0.12, away.z);
                mob.syncVelocity = true;
            }
            mob.getNavigation().stop();
        }
        play(defender, ModSounds.PARRY, 1f, 0.9f + defender.getRandom().nextFloat() * 0.25f);
        if (defender.level() instanceof ServerLevel level) {
            Vec3 mid = defender.getEyePosition().add(attacker.getEyePosition()).scale(0.5);
            level.sendParticles(ParticleTypes.CRIT, mid.x, mid.y - 0.2, mid.z, 8, 0.15, 0.15, 0.15, 0.25);
        }
        broadcast(defender, ds, true);
        broadcast(attacker, as, true);
        return true;
    }

    // --- mobs ----------------------------------------------------------------------------------------------------

    /** Whether this mob's melee attacks are telegraphed and parryable. */
    public static boolean telegraphs(Mob mob) {
        return SkirmishConfig.common().enabled.get() && SkirmishConfig.common().mobTells.get() && mob.is(ModTags.TELEGRAPHED);
    }

    /** A mob (in the tag) begins its attack instead of hitting at once. */
    public static void startMobAttack(Mob mob, LivingEntity target) {
        CombatState s = CombatHolder.of(mob);
        s.weapon = null;
        s.riposte = false;
        s.hit.clear();
        s.angle = randomAngle(mob);
        s.type = Swing.category(s.angle);
        s.targetId = target.getId();
        int windup = SkirmishConfig.common().mobWindup.get();
        s.setPhase(Phase.WINDUP, windup);
        play(mob, ModSounds.MOB_TELL, 0.7f, 0.8f + mob.getRandom().nextFloat() * 0.3f);
        broadcast(mob, s, false);
    }

    /** A mob's swing: any angle a player could choose, overheads a little more often. */
    static int randomAngle(Mob mob) {
        var random = mob.getRandom();
        if (random.nextInt(4) == 0) return 0;
        int a = Swing.clampAngle(30 + random.nextInt(121));
        return random.nextBoolean() ? a : Swing.mirrored(a);
    }

    private static void tickMob(Mob mob, CombatState s) {
        boolean changed = s.tick();
        if (s.phase == Phase.STAGGER) {
            mob.getNavigation().stop();
        }
        Entity targetEntity = s.targetId >= 0 ? mob.level().getEntity(s.targetId) : null;
        LivingEntity target = targetEntity instanceof LivingEntity living ? living : null;
        if (s.phase == Phase.WINDUP && target != null) {
            mob.getLookControl().setLookAt(target, 30f, 30f);
        }
        if (changed && s.phase == Phase.RELEASE) {
            resolveMobHit(mob, s, target);
        }
        if (changed && s.phase == Phase.IDLE) {
            s.targetId = -1;
        }
    }

    private static void resolveMobHit(Mob mob, CombatState s, LivingEntity target) {
        mob.swingForAttack(InteractionHand.MAIN_HAND);
        if (target == null || !target.isAlive() || !(mob.level() instanceof ServerLevel level)) return;
        if (!inMobReach(mob, target) || !mob.getSensing().hasLineOfSight(target)) {
            play(mob, ModSounds.SWING, 0.6f, 0.8f);
            return;
        }
        CombatState ts = CombatHolder.of(target);
        if (ts.iframes > 0) return;
        if (ts.phase == Phase.PARRY && facing(target, mob)) {
            if (parry(target, ts, mob, s, SkirmishConfig.common().mobStaminaDrain.get().floatValue())) return;
        }
        if (target instanceof Player && ts.phase == Phase.WINDUP && !ts.riposte) {
            ts.stagger(SkirmishConfig.common().flinchStagger.get());
            broadcast(target, ts, true);
        }
        mob.doHurtTarget(level, target);
    }

    private static boolean inMobReach(Mob mob, LivingEntity target) {
        if (mob.isWithinMeleeAttackRange(target)) return true;
        double reach = mob.getBbWidth() * 0.5 + 0.83 + SkirmishConfig.common().mobReachBonus.get().floatValue();
        AABB box = target.getBoundingBox();
        double cx = Math.clamp(mob.getX(), box.minX, box.maxX);
        double cz = Math.clamp(mob.getZ(), box.minZ, box.maxZ);
        double dx = cx - mob.getX();
        double dz = cz - mob.getZ();
        boolean vertical = box.minY < mob.getBoundingBox().maxY + 0.5 && box.maxY > mob.getBoundingBox().minY - 0.5;
        return vertical && dx * dx + dz * dz <= reach * reach;
    }

    // --- helpers -------------------------------------------------------------------------------------------------

    public static void broadcast(LivingEntity entity, CombatState s, boolean forced) {
        if (!(entity.level() instanceof ServerLevel)) return;
        int flags = (forced ? Payloads.Sync.FORCED : 0) | (s.riposte ? Payloads.Sync.RIPOSTE : 0) | (s.bounced ? Payloads.Sync.BOUNCED : 0)
            | (s.impact == CombatState.IMPACT_BOUNCE ? Payloads.Sync.BOUNCE_POSE : 0) | (s.impact == CombatState.IMPACT_SINK ? Payloads.Sync.SINK_POSE : 0);
        Payloads.Sync sync = new Payloads.Sync(entity.getId(), s.phase.ordinal(), s.type.ordinal(), s.angle, s.length, s.tick, s.targetId, flags, s.bounceAt);
        Network.toTracking(entity, sync);
        if (forced && entity instanceof ServerPlayer player) Network.toPlayer(player, sync);
    }

    private static void play(Entity at, SoundEvent sound, float volume, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, at.getSoundSource(), volume, pitch);
    }

    static SoundSource source(Entity entity) {
        return entity.getSoundSource();
    }
}
