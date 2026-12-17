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
    /** Ticks a parry that succeeded at once stays up, so other players see it. */
    private static final int PARRY_SHOWN = 4;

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
                    if (Shields.raising(player)) player.stopUsingItem(); // the shield comes down for the swing
                    if (s.riposte && Shields.hasShield(player)) Shields.ripostes++;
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
            case Payloads.Intent.KICK -> {
                if (player.isSpectator() || player.isPassenger()) return false;
                if (!Kicks.start(player, s)) return false;
                broadcast(player, s, false);
                return true;
            }
            case Payloads.Intent.THROW -> {
                if (player.isSpectator()) return false;
                if (!ol1v3.skirmish.throwing.Throws.start(player, s)) return false;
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
        LagCompensation.record(entity, s);
        LagGrace.tick(entity, s);
        Shields.tick(entity, s);
        Kicks.tick(entity, s);
        ol1v3.skirmish.throwing.Throws.tick(entity, s);
        Mounted.tick(entity, s);
        if (entity instanceof ServerPlayer player) {
            tickPlayer(player, s);
        } else if (entity instanceof Mob mob) {
            MobCombat.tick(mob, s);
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
        if (s.phase == Phase.RELEASE) SwingTrace.trace(player, s);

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

    /**
     * A parry meets an attack, from any direction (a parry is a guard, not an aim). Returns true when it holds; false when the defender had too little stamina left (the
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
        if (defender instanceof Mob) ol1v3.skirmish.fighter.FighterStats.parries++;
        ds.refund(SkirmishConfig.common().parryRefund.get().floatValue());
        // a parry that meets the blow on its first tick or two would be gone before anyone else saw it raised: it
        // stays up a moment (still a riposte opening, as after any parry)
        boolean fresh = ds.phase == Phase.PARRY && ds.tick < 2;
        ds.parried();
        if (fresh) ds.setPhase(Phase.PARRY, PARRY_SHOWN);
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

    // --- helpers -------------------------------------------------------------------------------------------------

    public static void broadcast(LivingEntity entity, CombatState s, boolean forced) {
        if (!(entity.level() instanceof ServerLevel)) return;
        int flags = (forced ? Payloads.Sync.FORCED : 0) | (s.riposte ? Payloads.Sync.RIPOSTE : 0) | (s.bounced ? Payloads.Sync.BOUNCED : 0)
            | (s.impact == CombatState.IMPACT_BOUNCE ? Payloads.Sync.BOUNCE_POSE : 0) | (s.impact == CombatState.IMPACT_SINK ? Payloads.Sync.SINK_POSE : 0);
        Payloads.Sync sync = new Payloads.Sync(entity.getId(), s.phase.ordinal(), s.type.ordinal(), s.angle, s.length, s.tick, s.targetId, flags, s.bounceAt, s.hold,
            s.anchorYaw, s.anchorPitch, s.sinkHold);
        Network.toTracking(entity, sync);
        if (forced && entity instanceof ServerPlayer player) Network.toPlayer(player, sync);
    }

    static void play(Entity at, SoundEvent sound, float volume, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, at.getSoundSource(), volume, pitch);
    }

    static SoundSource source(Entity entity) {
        return entity.getSoundSource();
    }
}
