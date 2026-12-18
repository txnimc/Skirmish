package ol1v3.skirmish.combat;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.weapon.AttackStats;
import ol1v3.skirmish.weapon.WeaponClass;

/**
 * One living entity's combat: the attack or parry it is in, its stamina and its timers. Every living entity has one
 * ({@link CombatHolder}). The same state machine runs on the server, which decides, and on the client, which
 * predicts its own player and replays what the server sends about others.
 */
public final class CombatState {
    public Phase phase = Phase.IDLE;
    public AttackType type = AttackType.RIGHT;
    /** The clock angle the attack comes from ({@link Swing}); for a stab, the small side lean it has. */
    public int angle = 90;
    /** Where the attack is aimed (yaw, pitch): the look, turn capped ({@link TurnCap}); a tick ago in prevAim. */
    public float aimYaw, aimPitch, prevAimYaw, prevAimPitch;
    public boolean aiming;
    /** After a capped phase: the cap eases off over {@code easeTotal} ticks ({@code easeTick} so far) from these caps. */
    public int easeTick, easeTotal;
    public float easeYaw = -1, easePitch = -1;
    /** This recovery follows the blade meeting something at {@code bounceAt} (0 to 1) of the release: see IMPACT_*. */
    public int impact;
    public static final int IMPACT_NONE = 0, IMPACT_BOUNCE = 1, IMPACT_SINK = 2;
    /** The recovery after hitting a block: no combo out of it. */
    public boolean bounced;
    public float bounceAt;
    /** Server: bounces so far (for playtests). */
    public int bounces;
    /** Server: times the blade stuck in a target or in wood (for playtests). */
    public int sinks;
    /** Chops this entity's swings made (playtests). */
    public int chops;
    /** The last impact's recovery length (for playtests). */
    public int impactLength, lastImpact;
    public float lastImpactAt;
    /** Ticks the current phase stands still: the blade held in what it just cut (hitstop). */
    public int hold;
    /** Where the attack was aimed the moment the blade sank in: the stuck blade stays there in the world. */
    public float anchorYaw, anchorPitch;
    /** Ticks a sunk blade is held fast before it is pulled out (then {@link #PULL} ticks to work it loose). */
    public int sinkHold = 3;
    public static final int PULL = 4;
    /** Parts this body has lost ({@link ol1v3.skirmish.body.Severing} bits). */
    public int severed;
    /** A mob's resistance to being flinched out of a wind-up by light blows (0: none). */
    public int poise;
    /** Ticks spent in the current phase. */
    /**
     * 1 for the rest of the server tick in which a parry ran out: a blow landing in that tick still meets it, whether
     * the defender or the attacker happened to be ticked first.
     */
    public int parryEnded;
    public int tick;
    /** Length of the current phase in ticks. */
    public int length;
    /** The weapon class the current attack or parry was started with (null for mobs without one). */
    public WeaponClass weapon;
    /** The current attack is a riposte: shorter wind-up, can't be flinched. */
    public boolean riposte;
    /** Ticks left in which a new attack counts as a riposte. */
    public int riposteTicks;
    /** A blow on this player held back for their ping, in case their parry is on its way (LagGrace). */
    public LagGrace.Pending pending;
    /** Ticks until the next parry is allowed. */
    public int parryCooldown;
    /** Ticks in which melee hits miss (dodge). */
    public int iframes;
    public int dodgeCooldown;
    public float stamina = -1;
    public int regenDelay;
    public boolean exhausted;
    /** Entities hit by the current swing. */
    public final IntSet hit = new IntOpenHashSet();
    /** The entity a mob's attack is aimed at (also shown in the target's HUD), or -1. */
    public int targetId = -1;
    /** Release progress at the end of the previous tick, for tracing the arc between ticks. */
    public float lastTraced;
    /** Changed in a way the other side has to know about. */
    public boolean dirty;
    /** Bow drain: fractional stamina carried between ticks. */
    public float drainCarry;
    /** Server: an intent that came a little early, retried for {@link #queuedTicks} ticks. */
    public int queuedKind;
    public AttackType queuedType = AttackType.RIGHT;
    public int queuedAngle = 90;
    public int queuedTicks;
    /** Server: what the player was last told about their stamina. */
    public float sentStamina = -1;
    public boolean sentExhausted;
    public int sentRiposte;
    /** Client: the max stamina the server uses. */
    public float knownMax = -1;

    /** A kick or shield bash under way: ticks since it began, or -1. */
    public int kick = -1;
    public boolean bash;
    /** Ticks this entity's shield can't be raised (broken). */
    public int shieldDown;
    /** Server: game time the shield came up (to tell a perfect block), or -1. */
    public long shieldUpAt = -1;

    /** Ticks into a throw (-1: not throwing). */
    public int throwing = -1;
    /** Ticks the drawn-back moment of a throw is still held (a mob's tell). */
    public int throwHold;

    /** A couched lance: ticks it can still be held out at full reach (see {@link Mounted}). */
    public int couch;
    /** This stab was couched (it stays true after the lance is lowered, until the release ends). */
    public boolean couched;

    /** Server: the last positions of this entity, for tracing laggy players' swings ({@link LagCompensation}). */
    public final double[] pastX = new double[LagCompensation.HISTORY], pastY = new double[LagCompensation.HISTORY], pastZ = new double[LagCompensation.HISTORY];
    public int pastHead, pastCount;

    /** Ticks since the current attack began (its wind-up included), for telling who swung first. */
    public int attackTicks;

    public boolean isIdle() {
        return phase == Phase.IDLE;
    }

    public float progress(float partialTick) {
        if (length <= 0 || held()) return 1f;
        return Math.min(1f, (tick + partialTick) / length);
    }

    /** A couched lance held out at the end of its release. */
    public boolean held() {
        return couch > 0 && phase == Phase.RELEASE && tick >= length - 1;
    }

    public void setPhase(Phase phase, int length) {
        this.phase = phase;
        this.length = Math.max(0, length);
        this.tick = 0;
        this.dirty = true;
        this.bounced = false;
        this.impact = IMPACT_NONE;
        this.hold = 0;
        if (phase == Phase.RELEASE) {
            lastTraced = 0f;
        }
    }

    public void reset() {
        parryEnded = 0;
        setPhase(Phase.IDLE, 0);
        riposte = false;
        hit.clear();
    }

    // --- stamina -------------------------------------------------------------------------------------------------

    public float maxStamina() {
        return SkirmishConfig.common().maxStamina.get().floatValue();
    }

    public void ensureStamina() {
        if (stamina < 0) stamina = maxStamina();
    }

    public void spend(float amount) {
        ensureStamina();
        if (amount <= 0) return;
        stamina = Math.max(0f, stamina - amount);
        regenDelay = SkirmishConfig.common().regenDelay.get();
        if (stamina <= 0f) exhausted = true;
        dirty = true;
    }

    public void refund(float amount) {
        ensureStamina();
        stamina = Math.min(maxStamina(), stamina + amount);
    }

    public boolean canAct() {
        return !exhausted && kick < 0 && throwing < 0;
    }

    // --- what is allowed now -------------------------------------------------------------------------------------

    /** A new attack can start now (from rest, late in a recovery as a combo, or right after a parry as a riposte). */
    public boolean canStartAttack() {
        if (!canAct()) return false;
        return switch (phase) {
            case IDLE -> true;
            case RECOVERY -> !bounced && tick >= length * SkirmishConfig.common().comboWindow.get().floatValue();
            case PARRY -> riposteTicks > 0;
            default -> false;
        };
    }

    /** The current wind-up can still turn into another attack. */
    public boolean canMorph(AttackType newType, int newAngle) {
        return phase == Phase.WINDUP && isDifferent(newType, newAngle) && !riposte && tick <= length * SkirmishConfig.common().morphWindow.get().floatValue();
    }

    /** Another attack than the current one: swing and stab, or a swing from an angle at least 15 degrees away. */
    public boolean isDifferent(AttackType newType, int newAngle) {
        if ((newType == AttackType.STAB) != (type == AttackType.STAB)) return true;
        if (newType == AttackType.STAB) return false;
        int d = Math.abs(newAngle - angle) % 360;
        return Math.min(d, 360 - d) >= 15;
    }

    public boolean canParry() {
        if (!canAct() || parryCooldown > 0) return false;
        return switch (phase) {
            case IDLE, WINDUP, FEINT -> true;
            case RECOVERY -> tick >= length / 2;
            default -> false;
        };
    }

    public boolean canFeint() {
        return phase == Phase.WINDUP && !riposte;
    }

    public boolean canDodge() {
        return canAct() && dodgeCooldown <= 0 && phase != Phase.RELEASE && phase != Phase.STAGGER;
    }

    // --- actions -------------------------------------------------------------------------------------------------

    public void startAttack(WeaponClass weapon, AttackType type, int angle) {
        boolean asRiposte = riposteTicks > 0;
        boolean combo = phase == Phase.RECOVERY;
        AttackStats stats = weapon.stats(type);
        int windup = stats.windup();
        if (asRiposte) windup = Math.max(1, Math.round(windup * SkirmishConfig.common().riposteWindup.get().floatValue()));
        else if (combo) windup = Math.max(1, Math.round(windup * SkirmishConfig.common().comboWindup.get().floatValue()));
        attackTicks = 0;
        this.weapon = weapon;
        this.type = type;
        this.angle = angle;
        this.riposte = asRiposte;
        this.riposteTicks = 0;
        this.hit.clear();
        setPhase(Phase.WINDUP, windup);
    }

    public void morph(AttackType newType, int newAngle) {
        AttackStats stats = weapon.stats(newType);
        this.type = newType;
        this.angle = newAngle;
        setPhase(Phase.WINDUP, stats.windup());
    }

    public void feint() {
        riposte = false;
        setPhase(Phase.FEINT, SkirmishConfig.common().feintRecovery.get());
    }

    public void startParry(WeaponClass weapon) {
        this.weapon = weapon;
        this.riposte = false;
        setPhase(Phase.PARRY, weapon.parryWindow());
        parryCooldown = weapon.parryCooldown();
    }

    /** Successful parry: the parry ends, the cooldown is gone and a riposte may follow. */
    public void parried() {
        parryEnded = 0;
        parryCooldown = 0;
        riposteTicks = SkirmishConfig.common().riposteWindow.get();
        setPhase(Phase.IDLE, 0);
    }

    /** The blade hit a solid block {@code at} of the way through the release: it glances off into a longer recovery. */
    public void bounce(float at, int extraTicks) {
        impact(IMPACT_BOUNCE, at, extraTicks, true);
    }

    /**
     * The blade stopped {@code at} of the way through the release: {@code kind} says how it is drawn (glancing off or
     * stuck for a moment); {@code block}: it hit a block (no combo out of it).
     */
    public void impact(int kind, float at, int extraTicks, boolean block) {
        AttackStats stats = weapon != null ? weapon.stats(type) : null;
        setPhase(Phase.RECOVERY, (stats != null ? stats.recovery() : 8) + Math.max(0, extraTicks));
        impact = kind;
        impactLength = this.length;
        lastImpact = kind;
        lastImpactAt = at;
        bounced = block;
        bounceAt = at;
    }

    /** The weapon is held in what it sank into (wood or a body): it stays put and the look is held back. */
    public boolean stuck() {
        return phase == Phase.RECOVERY && impact == IMPACT_SINK && tick < sinkHold + PULL;
    }

    /** Sets where the sinking blade is anchored and how long it is held, before {@link #impact}. */
    public void anchor(float yaw, float pitch, int holdTicks) {
        anchorYaw = yaw;
        anchorPitch = pitch;
        sinkHold = Math.max(1, holdTicks);
    }

    public void stagger(int ticks) {
        riposte = false;
        hit.clear();
        setPhase(ticks > 0 ? Phase.STAGGER : Phase.IDLE, ticks);
    }

    /**
     * Advances the timers and the phase by one tick. Returns true when the phase changed this tick (to
     * {@link #phase}).
     */
    public boolean tick() {
        if (parryEnded > 0) parryEnded--;
        if (phase.isAttack()) attackTicks++;
        if (parryCooldown > 0) parryCooldown--;
        if (iframes > 0) iframes--;
        if (dodgeCooldown > 0) dodgeCooldown--;
        if (riposteTicks > 0 && phase != Phase.PARRY) riposteTicks--;
        if (phase == Phase.IDLE) return false;
        if (hold > 0) {
            hold--;
            return false;
        }
        if (held()) {
            couch--;
            return false;
        }
        tick++;
        if (tick < length) return false;
        switch (phase) {
            case WINDUP -> {
                AttackStats stats = weapon != null ? weapon.stats(type) : null;
                setPhase(Phase.RELEASE, stats != null ? stats.release() : 3);
            }
            case RELEASE -> {
                AttackStats stats = weapon != null ? weapon.stats(type) : null;
                setPhase(Phase.RECOVERY, stats != null ? stats.recovery() : 8);
            }
            default -> {
                if (phase == Phase.PARRY) parryEnded = 1;
                riposte = false;
                setPhase(Phase.IDLE, 0);
            }
        }
        return true;
    }

    /** Stamina regen (the server's job; the client is told the result). */
    public void tickStamina() {
        ensureStamina();
        SkirmishConfig.Common config = SkirmishConfig.common();
        if (regenDelay > 0) {
            regenDelay--;
        } else if (stamina < maxStamina()) {
            stamina = Math.min(maxStamina(), stamina + config.regenPerSecond.get().floatValue() / 20f);
            dirty = true;
        }
        if (exhausted && stamina >= Math.min(config.exhaustedRecover.get().floatValue(), maxStamina())) {
            exhausted = false;
            dirty = true;
        }
    }
}
