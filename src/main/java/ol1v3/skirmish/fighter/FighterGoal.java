package ol1v3.skirmish.fighter;

import java.util.EnumSet;
import java.util.Locale;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.MobCombat;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.ServerCombat;
import ol1v3.skirmish.combat.Shields;
import ol1v3.skirmish.combat.Kicks;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.AttackStats;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * A fighter's mind: it takes its place in the {@link Squad}, swings at you with the same attacks, timings and traced
 * blades as a player (wind-up, release, recovery), and reads your attacks to parry, dodge or trade. How well depends on
 * its {@link Tier}, its class's skills and its {@link Personality}; it also learns over a fight which of its attacks you
 * parry and whether you feint, and changes up what it does.
 *
 * <p>The tells are the point: every attack is wound up from a direction you can see, fodder slowly, elites quickly,
 * and an elite that sees you parry early morphs into another attack or feints, so the skill is in reading them and
 * parrying late, baiting their parries with your own feints, stepping out of reach, and breaking their stamina.
 */
public final class FighterGoal extends Goal {
    final Mob mob;
    LivingEntity target;
    private FighterClass cls;
    private Personality personality = Personality.STEADY;
    private Squad squad;
    private Squad.Member member;

    // attacking
    private int attackDelay = 20;
    private int chainLeft;
    private boolean feintPlanned;
    private float feintAt;
    private boolean followUp;
    private int lastAngle = -2;
    private int lastAngle2 = -2;
    private final int[] parriedBy = new int[AttackType.values().length];
    private Phase lastPhase = Phase.IDLE;
    private AttackType lastType = AttackType.RIGHT;
    private boolean tokenWanted = true;
    private int tokenCooldown;

    // defending
    private long readKey = Long.MIN_VALUE;
    private long readAt = -1;
    private long parryAt = -1;
    private int feintsSeen;
    private int parriesSeen;

    // moods and movement
    private int backOff;
    private int falter;
    private int fury;
    private int strafeDir = 1;
    private int strafeTicks;
    private int repath;
    private int lastHurtTime;
    private String doing = "";
    /** A shield-bearer's guard: up from {@code guardFrom} to {@code guardUntil} (game time) to take a blow it saw coming. */
    private long guardFrom = -1, guardUntil = -1;
    /** The target is turtling behind a guard: step in close enough to kick it open. */
    private boolean closeToKick;
    /** A shield-bearer's patience: ticks it has waited behind its shield for an opening. */
    private int patience;
    private boolean named;

    public FighterGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // --- squad questions -------------------------------------------------------------------------------------------

    Role role() {
        return cls != null ? cls.role() : Role.BRAWLER;
    }

    Tier tier() {
        return cls != null ? cls.tier() : Tier.FODDER;
    }

    float reach() {
        WeaponClass w = weapon();
        return w != null ? w.reach() : 1.6f;
    }

    /** How far from the target to stand to swing (the blade reaches past its middle). */
    float engageRadius() {
        float r = reach() * 0.72f + (target != null ? target.getBbWidth() * 0.5f : 0.3f);
        return Math.max(1.1f, role() == Role.POLEARM ? reach() * 0.85f : r);
    }

    /** How far to wait: just out of the target's reach, so stepping in to it is a choice. */
    float waitRadius() {
        float theirs = 3f;
        if (target != null) {
            WeaponClass tw = WeaponClasses.of(mob.level(), target.getMainHandItem());
            if (tw != null) theirs = tw.reach();
        }
        return Math.max(engageRadius() + 1f, theirs + 0.9f);
    }

    float tokenCost() {
        return tier() == Tier.FODDER ? 0.5f : 1f;
    }

    boolean busy() {
        CombatState s = CombatHolder.of(mob);
        return s.phase.isAttack() || s.phase == Phase.FEINT || chainLeft > 0 || followUp;
    }

    boolean wantsToken() {
        CombatState s = CombatHolder.of(mob);
        return tokenWanted && tokenCooldown <= 0 && falter <= 0 && backOff <= 0 && !s.exhausted && weapon() != null;
    }

    void tokenLost() {
        tokenCooldown = 20 + mob.getRandom().nextInt(25);
    }

    void allyDown(boolean gruesome) {
        RandomSource random = mob.getRandom();
        boolean brave = tier().ordinal() >= Tier.VETERAN.ordinal() || personality == Personality.AGGRESSIVE;
        if (brave) {
            fury = 100 + random.nextInt(60);
        } else if (random.nextFloat() < (gruesome ? 0.65f : 0.3f)) {
            falter = 20 + random.nextInt(gruesome ? 40 : 20);
        }
    }

    // --- the goal --------------------------------------------------------------------------------------------------

    @Override
    public boolean canUse() {
        if (!Fighters.enabled()) return false;
        cls = Fighters.classOf(mob);
        if (cls == null) return false;
        FighterData data = Fighters.data(mob);
        personality = data != null ? data.personality() : Personality.STEADY;
        LivingEntity t = mob.getTarget();
        return t != null && t.isAlive() && mob.canAttack(t);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity t = mob.getTarget();
        return Fighters.enabled() && t != null && t.isAlive() && mob.canAttack(t) && !(t.isSpectator());
    }

    @Override
    public void start() {
        target = mob.getTarget();
        mob.setAggressive(true);
        attackDelay = 10 + mob.getRandom().nextInt(20);
    }

    @Override
    public void stop() {
        if (squad != null) squad.leave(this);
        squad = null;
        member = null;
        target = null;
        mob.setAggressive(false);
        mob.getNavigation().stop();
        clearName();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity t = mob.getTarget();
        if (t == null) return;
        if (t != target) {
            if (squad != null) squad.leave(this);
            target = t;
        }
        long now = mob.level().getGameTime();
        squad = Squad.of(target);
        member = squad.join(this, now);
        squad.update(now);

        CombatState s = CombatHolder.of(mob);
        WeaponClass w = weapon();
        moods(s);
        noteOutcome(s);
        defend(s, w, now);
        kickIfTurtling(s);
        boolean hurling = hurl(s, now);
        if (!hurling) attack(s, w);
        shieldWork(s, now);
        if (hurling) mob.getNavigation().stop();
        else move(s);
        mob.getLookControl().setLookAt(target, 30f, 30f);
        debugName(s);
        lastPhase = s.phase;
    }

    private WeaponClass weapon() {
        return WeaponClasses.of(mob.level(), mob.getMainHandItem());
    }

    private float skill() {
        return SkirmishConfig.common().aiSkill.get().floatValue();
    }

    private void moods(CombatState s) {
        if (backOff > 0) backOff--;
        if (falter > 0) falter--;
        if (fury > 0) fury--;
        if (tokenCooldown > 0) tokenCooldown--;
        if (attackDelay > 0) attackDelay--;
        // just hurt: the careful ones step back to think again
        if (mob.hurtTime > lastHurtTime && mob.hurtTime > 0) {
            float chance = personality == Personality.CAUTIOUS ? 0.55f : tier() == Tier.FODDER ? 0.05f : 0.2f;
            if (fury > 0) chance *= 0.3f;
            if (mob.getRandom().nextFloat() < chance) backOff = 12 + mob.getRandom().nextInt(12);
        }
        lastHurtTime = mob.hurtTime;
        if (s.exhausted) backOff = Math.max(backOff, 10);
    }

    /** What happened to the last attack: parried (it remembers the direction you read), or it got through. */
    private void noteOutcome(CombatState s) {
        if (s.phase == Phase.STAGGER && (lastPhase == Phase.RELEASE || lastPhase == Phase.WINDUP)) {
            parriedBy[lastType.ordinal()]++;
            chainLeft = 0;
            followUp = false;
            if (tier() != Tier.ELITE && mob.getRandom().nextFloat() < 0.35f) backOff = 15;
        }
    }

    // --- defending -------------------------------------------------------------------------------------------------

    private void defend(CombatState s, WeaponClass w, long now) {
        CombatState ts = CombatHolder.of(target);
        WeaponClass tw = ts.weapon;
        float skill = skill();
        if (ts.phase == Phase.FEINT && s.phase == Phase.PARRY) {
            // it bit on a feint: it learns to wait longer
            feintsSeen++;
        }
        if (ts.phase == Phase.WINDUP && tw != null && threatened(ts, tw) && skill > 0f) {
            long key = ((long) target.getId() << 32) ^ (now - ts.tick) ^ ((long) ts.angle << 20) ^ ts.type.ordinal();
            if (key != readKey) {
                readKey = key;
                int reaction = Math.max(1, Math.round(tier().reaction / skill)) + mob.getRandom().nextInt(3) - 1;
                if (falter > 0) reaction += 4;
                readAt = now + reaction;
                parryAt = -1;
            } else if (now == readAt) {
                decide(s, ts, tw, w, now);
            }
        }
        if (parryAt >= 0 && now >= parryAt) {
            parryAt = -1;
            if (w != null && s.canParry() && (ts.phase == Phase.WINDUP || ts.phase == Phase.RELEASE)) {
                if (s.phase == Phase.WINDUP) s.spend(SkirmishConfig.common().feintCost.get().floatValue());
                s.startParry(w);
                chainLeft = 0;
                followUp = false;
                feintPlanned = false;
                ServerCombat.broadcast(mob, s, false);
                FighterStats.guards++;
            }
        }
    }

    /** Whether the target's attack can reach this mob: close enough and aimed near it. */
    private boolean threatened(CombatState ts, WeaponClass tw) {
        double dist = mob.distanceTo(target) - mob.getBbWidth() * 0.5;
        if (dist > tw.reach() + 0.6) return false;
        float toMe = Squad.yawFrom(target, mob.position());
        float off = Math.abs(Mth.wrapDegrees(toMe - target.getYHeadRot()));
        return off < (ts.type == AttackType.STAB ? 35f : 80f);
    }

    /** Reads an incoming attack: parry (on time or, for the less trained, early), dodge away, or take it. */
    private void decide(CombatState s, CombatState ts, WeaponClass tw, WeaponClass w, long now) {
        RandomSource random = mob.getRandom();
        float skill = skill();
        float parry = (tier().parry + skills().parry() + personality.parry) * skill;
        float dodge = (tier().dodge + skills().dodge() + personality.dodge) * skill;
        if (fury > 0) parry -= 0.15f;
        if (falter > 0) dodge += 0.15f;
        if (s.phase == Phase.WINDUP && !s.riposte) parry *= tier().ordinal() >= Tier.VETERAN.ordinal() ? 0.8f : 0.3f; // committed
        if (s.phase == Phase.RELEASE || s.phase == Phase.STAGGER) return;
        if (w == null) parry = 0f;
        int remaining = ts.length - ts.tick;
        // the best answer a swing with the same swing: a chamber stops it and theirs goes on as a riposte
        if (w != null && !shield() && tier().ordinal() >= Tier.VETERAN.ordinal() && ol1v3.skirmish.combat.Chambers.enabled()
            && (s.phase == Phase.IDLE || s.phase == Phase.RECOVERY) && s.canStartAttack() && (ts.type != AttackType.STAB || w.canStab())
            && s.stamina > w.stats(ts.type).stamina() + SkirmishConfig.common().chamberCost.get().floatValue()) {
            float chance = (tier() == Tier.ELITE ? 0.3f : 0.12f) * skill;
            if (ol1v3.skirmish.combat.Chambers.always || random.nextFloat() < chance) {
                s.spend(w.stats(ts.type).stamina());
                s.startAttack(w, ts.type, ts.angle);
                s.length = windup(s.length);
                s.targetId = target.getId();
                chainLeft = 0;
                followUp = false;
                feintPlanned = false;
                ServerCombat.broadcast(mob, s, false);
                FighterStats.chambers++;
                return;
            }
        }
        float r = random.nextFloat();
        if (shield() && s.shieldDown <= 0) {
            // a shield is easier than a parry: most see it coming in time; the best raise it at the last moment
            // (a perfect block that throws you off balance), the rest as soon as they see it
            float guard = Math.min(0.95f, parry + 0.4f * Math.min(1f, skill));
            if (r < guard) {
                int delay = 5;
                int lead = switch (tier()) {
                    case ELITE -> delay + 1 + random.nextInt(2);
                    case VETERAN -> delay + 2 + random.nextInt(4);
                    default -> remaining;
                };
                guardFrom = now + Math.max(0, remaining - lead);
                guardUntil = now + remaining + 8;
                parriesSeen++;
                return;
            }
        }
        if (r < parry && s.stamina > tw.staminaDrain() * 0.5f) {
            int window = w.parryWindow();
            // the trained raise their guard as soon as they see it coming (a feint takes them); the best wait for it
            int lead = switch (tier()) {
                case ELITE -> 1 + random.nextInt(2);
                case VETERAN -> 2 + random.nextInt(Math.max(1, window / 2));
                default -> Math.max(2, window - 1 - Math.min(window - 2, feintsSeen));
            };
            if (feintsSeen > 0 && tier().ordinal() >= Tier.TRAINED.ordinal()) lead = Math.min(lead, 2 + random.nextInt(2));
            lead = Math.min(lead, window - 1);
            parryAt = now + Math.max(0, remaining - lead);
            parriesSeen++;
        } else if (r < parry + dodge && s.canDodge() && s.stamina >= SkirmishConfig.common().dodgeCost.get().floatValue() * 0.6f) {
            dodge(s);
        }
    }

    private boolean shield() {
        return Shields.enabled() && Shields.hasShield(mob);
    }

    /**
     * The shield: up while a blow it read is coming, while it waits its turn in the ring (a shield wall), and against a
     * drawn bow; down for its own swings and kicks and while the guard is broken.
     */
    private void shieldWork(CombatState s, long now) {
        if (!shield()) return;
        boolean want = now >= guardFrom && now <= guardUntil;
        // the guard is its stance: up whenever it isn't swinging, once the target is near
        if (s.isIdle() && mob.distanceTo(target) < 6.0) want = true;
        if (target.isUsingItem() && (target.getUseItem().getItem() instanceof net.minecraft.world.item.BowItem
            || target.getUseItem().getItem() instanceof net.minecraft.world.item.CrossbowItem)) want = true;
        if (s.phase.isAttack() || s.phase == Phase.FEINT || s.phase == Phase.STAGGER || (s.kick >= 0 && !s.bash) || s.shieldDown > 0 || s.exhausted) want = false;
        if (s.kick >= 0 && s.bash && s.shieldDown <= 0) want = true; // a bash is the shield driven forward: it stays up
        if (want) Shields.raise(mob);
        else if (Shields.raising(mob)) mob.stopUsingItem();
    }

    /** Against someone hiding behind a shield (or parrying over and over): the trained step in and kick or bash it open. */
    private void kickIfTurtling(CombatState s) {
        closeToKick = false;
        if (tier() == Tier.FODDER || s.kick >= 0 || !s.isIdle() || s.exhausted || falter > 0) return;
        CombatState ts = CombatHolder.of(target);
        boolean turtling = (Shields.raising(target) && target.getTicksUsingItem() > 12) || ts.phase == Phase.PARRY;
        if (!turtling) return;
        closeToKick = member != null && member.token;
        double gap = mob.distanceTo(target) - target.getBbWidth() * 0.5;
        if (gap > 1.3) return;
        float chance = (tier() == Tier.ELITE ? 0.18f : tier() == Tier.VETERAN ? 0.12f : 0.06f) * skill();
        if (mob.getRandom().nextFloat() >= chance) return;
        if (Kicks.start(mob, s)) {
            mob.getNavigation().stop();
            ServerCombat.broadcast(mob, s, false);
            FighterStats.kicks++;
        }
    }

    private void dodge(CombatState s) {
        RandomSource random = mob.getRandom();
        Vec3 away = mob.position().subtract(target.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1.0E-4) away = new Vec3(random.nextGaussian(), 0, random.nextGaussian());
        away = away.normalize();
        Vec3 side = new Vec3(-away.z, 0, away.x).scale(random.nextBoolean() ? 0.6 : -0.6);
        Vec3 push = away.add(side).normalize().scale(0.55);
        mob.push(push.x, mob.onGround() ? 0.22 : 0.0, push.z);
        mob.syncVelocity = true;
        s.spend(SkirmishConfig.common().dodgeCost.get().floatValue() * 0.6f);
        s.iframes = 4;
        s.dodgeCooldown = 30;
        if (s.phase == Phase.WINDUP || s.phase == Phase.PARRY) s.reset();
        chainLeft = 0;
        followUp = false;
        backOff = 8;
        mob.getNavigation().stop();
        mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), ModSounds.DODGE, mob.getSoundSource(), 0.5f, 1.1f);
        ServerCombat.broadcast(mob, s, true);
        FighterStats.dodges++;
    }

    private long nextThrow;

    /**
     * A thrower's throw: in range, in sight and free to act, it draws its weapon back over the shoulder (held a moment:
     * the tell) and throws. Returns true while a throw is under way (it stands still for it).
     */
    private boolean hurl(CombatState s, long now) {
        if (cls == null || cls.hurl().isEmpty() || !ol1v3.skirmish.throwing.Throws.enabled()) return false;
        if (s.throwing >= 0) return true;
        FighterClass.Hurl h = cls.hurl().get();
        FighterData d = Fighters.data(mob);
        if (d == null || d.thrown() >= h.count()) return false;
        double dist = mob.distanceTo(target);
        if (dist < h.minRange() || dist > h.maxRange() || !mob.getSensing().hasLineOfSight(target)) return false;
        // with throws left it keeps its distance between them (until its target comes close)
        if (now < nextThrow) {
            doing = "keeping range";
            return dist > h.minRange() + 1.5;
        }
        if (!ol1v3.skirmish.throwing.Throws.canThrow(mob, s)) return false;
        if (!ol1v3.skirmish.throwing.Throws.start(mob, s, h.hold())) return false;
        Fighters.setData(mob, d.withThrown(d.thrown() + 1));
        nextThrow = now + h.hold() + 30 + mob.getRandom().nextInt(40);
        FighterStats.throwsStarted++;
        doing = "throw";
        return true;
    }

    private FighterClass.Skills skills() {
        return cls != null ? cls.skills() : FighterClass.Skills.NONE;
    }

    // --- attacking -------------------------------------------------------------------------------------------------

    private void attack(CombatState s, WeaponClass w) {
        if (w == null) {
            unarmed(s);
            return;
        }
        // a wind-up under way: feint it, or change it when the target raised its guard too early
        if (s.phase == Phase.WINDUP) {
            CombatState ts = CombatHolder.of(target);
            if (feintPlanned && s.canFeint() && s.tick >= s.length * feintAt) {
                feintPlanned = false;
                s.spend(SkirmishConfig.common().feintCost.get().floatValue());
                s.feint();
                followUp = true;
                mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), ModSounds.FEINT, mob.getSoundSource(), 0.6f, 1.2f);
                ServerCombat.broadcast(mob, s, false);
                FighterStats.feints++;
                return;
            }
            if (ts.phase == Phase.PARRY && tier().ordinal() >= Tier.VETERAN.ordinal()) {
                int theirs = ts.length - ts.tick;
                int mine = s.length - s.tick;
                int pick = nextAngle(w, true);
                AttackType type = pick < 0 ? AttackType.STAB : Swing.category(pick);
                if (theirs < mine && s.canMorph(type, Math.max(0, pick)) && mob.getRandom().nextFloat() < (tier() == Tier.ELITE ? 0.85f : 0.4f) * skill()) {
                    AttackStats stats = w.stats(type);
                    s.spend(stats.stamina() * SkirmishConfig.common().morphExtraCost.get().floatValue());
                    s.morph(type, Math.max(0, pick));
                    s.length = windup(s.length);
                    lastType = type;
                    ServerCombat.broadcast(mob, s, false);
                    FighterStats.morphs++;
                }
            }
            return;
        }
        if (!s.canStartAttack() || s.stamina <= 0f || member == null) return;
        boolean riposte = s.riposteTicks > 0 && s.phase != Phase.RECOVERY;
        long time = mob.level().getGameTime();
        if (!riposte && time >= guardFrom && time <= guardUntil) return; // behind the shield, waiting for the blow
        boolean combo = s.phase == Phase.RECOVERY && chainLeft > 0 && !s.bounced;
        boolean after = followUp && s.phase == Phase.IDLE;
        double gap = mob.distanceTo(target) - target.getBbWidth() * 0.5;
        boolean inReach = gap <= w.reach() * 0.95;
        if (riposte) {
            float chance = (0.35f + tier().combo + skills().combo() + (shield() ? 0.3f : 0f)) * skill();
            if (!inReach || mob.getRandom().nextFloat() >= chance) {
                s.riposteTicks = 0;
                return;
            }
        } else if (combo || after) {
            if (!inReach) {
                chainLeft = 0;
                followUp = false;
                return;
            }
        } else {
            if (!member.token || !inReach || backOff > 0 || falter > 0) return;
            // the opening: the target whiffed or is reeling, the sharp ones go in at once
            CombatState ts = CombatHolder.of(target);
            boolean opening = (ts.phase == Phase.RECOVERY && ts.bounced) || ts.phase == Phase.STAGGER || (ts.exhausted && tier() != Tier.FODDER);
            if (attackDelay > 0 && !(opening && tier().ordinal() >= Tier.TRAINED.ordinal())) return;
            if (s.phase != Phase.IDLE) return;
            // behind a shield it waits for you to open up (a whiff, a stagger, a block it can answer); only a
            // long stand-off draws it out
            if (shield() && !opening && patience++ < 45 + mob.getRandom().nextInt(30)) return;
            patience = 0;
        }
        int angle = nextAngle(w, false);
        AttackType type = angle < 0 ? AttackType.STAB : Swing.category(angle);
        AttackStats stats = w.stats(type);
        if (s.stamina < stats.stamina() * 0.5f && !riposte) return;
        s.spend(stats.stamina());
        s.startAttack(w, type, Math.max(0, angle));
        s.length = windup(s.length);
        s.targetId = target.getId();
        lastAngle2 = lastAngle;
        lastAngle = angle;
        lastType = type;
        followUp = false;
        if (!combo && !riposte) {
            int extra = switch (tier()) {
                case FODDER -> 0;
                case TRAINED -> 1;
                case VETERAN -> 2;
                case ELITE -> 3;
            };
            chainLeft = 0;
            float chance = (tier().combo + skills().combo()) * skill();
            while (chainLeft < extra && mob.getRandom().nextFloat() < chance) chainLeft++;
        } else if (combo) {
            chainLeft--;
            FighterStats.combos++;
        }
        float feint = (tier().feint + skills().feint() + personality.feint) * skill();
        if (parriesSeen > 2) feint += 0.1f; // it's been parried: more feints
        feintPlanned = !riposte && mob.getRandom().nextFloat() < feint && s.stamina > 25f;
        feintAt = 0.35f + mob.getRandom().nextFloat() * 0.25f;
        float tellVolume = switch (tier()) {
            case FODDER, TRAINED -> 0.7f;
            case VETERAN -> 0.45f;
            case ELITE -> 0.3f;
        };
        mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), ModSounds.MOB_TELL, mob.getSoundSource(), tellVolume,
            0.85f + mob.getRandom().nextFloat() * 0.3f);
        ServerCombat.broadcast(mob, s, false);
        FighterStats.attacks++;
        if (riposte) FighterStats.ripostes++;
        float aggression = Math.clamp(personality.aggression + skills().aggression() + (fury > 0 ? 0.4f : 0f), -0.6f, 0.8f);
        int base = switch (tier()) {
            case FODDER -> 34;
            case TRAINED -> 26;
            case VETERAN -> 20;
            case ELITE -> 14;
        };
        attackDelay = Math.round((base + mob.getRandom().nextInt(base)) * (1f - aggression * 0.5f));
    }

    /** Wind-ups by tier: fodder telegraphs plainly, elites are quick. */
    private int windup(int length) {
        float k = switch (tier()) {
            case FODDER -> 1.35f;
            case TRAINED -> 1.15f;
            case VETERAN -> 1.0f;
            case ELITE -> 0.9f;
        };
        return Math.max(4, Math.round(length * k));
    }

    /**
     * The next attack's angle (-1: a stab). Varied: it seldom repeats itself, chains go on from where the last swing
     * ended (a right swing into a left one), and the attacks you have parried come less often.
     */
    private int nextAngle(WeaponClass w, boolean other) {
        RandomSource random = mob.getRandom();
        int count = 5;
        float[] weight = new float[count];
        int[] angle = new int[count];
        angle[0] = 0;
        angle[1] = Swing.clampAngle(60 + random.nextInt(61));
        angle[2] = Swing.mirrored(Swing.clampAngle(60 + random.nextInt(61)));
        angle[3] = random.nextBoolean() ? 150 : 210;
        angle[4] = -1;
        weight[0] = 1f;
        weight[1] = 1.2f;
        weight[2] = 1.2f;
        weight[3] = tier() == Tier.FODDER ? 0.2f : 0.6f;
        weight[4] = w.canStab() ? (w.reach() >= 3.8f ? 2f : 0.8f) : 0f;
        float smart = tier().ordinal() / 3f;
        for (int i = 0; i < count; i++) {
            AttackType type = angle[i] < 0 ? AttackType.STAB : Swing.category(angle[i]);
            if (lastAngle >= -1 && type == (lastAngle < 0 ? AttackType.STAB : Swing.category(lastAngle))) weight[i] *= other ? 0f : 0.3f;
            if (lastAngle2 >= -1 && type == (lastAngle2 < 0 ? AttackType.STAB : Swing.category(lastAngle2))) weight[i] *= 0.7f;
            weight[i] /= 1f + parriedBy[type.ordinal()] * 0.6f * smart;
        }
        // a chain: the natural next one, where the last swing ended
        if (chainLeft > 0 && lastAngle >= 0 && random.nextFloat() < 0.6f) {
            int next = lastAngle == 0 ? (random.nextBoolean() ? 150 : 210) : Swing.mirrored(lastAngle);
            if (Swing.category(next) != Swing.category(lastAngle)) return next;
        }
        float total = 0f;
        for (float f : weight) total += f;
        if (total <= 0f) return angle[1];
        float r = random.nextFloat() * total;
        for (int i = 0; i < count; i++) {
            r -= weight[i];
            if (r <= 0f) return angle[i];
        }
        return angle[1];
    }

    /** A fighter that lost its weapon arm fights on with its other fist, telegraphed. */
    private void unarmed(CombatState s) {
        if (!s.isIdle() || member == null || !member.token || attackDelay > 0) return;
        if (mob.distanceTo(target) - target.getBbWidth() * 0.5 > 1.4) return;
        MobCombat.startMobAttack(mob, target);
        attackDelay = 30 + mob.getRandom().nextInt(20);
    }

    // --- moving ----------------------------------------------------------------------------------------------------

    private void move(CombatState s) {
        if (s.phase == Phase.STAGGER || s.phase == Phase.RELEASE) {
            mob.getNavigation().stop();
            return;
        }
        double dist = mob.distanceTo(target);
        double speed = (fury > 0 ? 1.2 : 1.0) * (s.exhausted ? 0.7 : 1.0);
        if (s.phase == Phase.WINDUP || s.phase == Phase.FEINT) {
            // stepping into the blow
            float want = engageRadius();
            if (dist > want) {
                mob.getNavigation().moveTo(target, speed);
            } else {
                mob.getNavigation().stop();
            }
            doing = "swing";
            return;
        }
        if (dist > 10) {
            if (--repath <= 0) {
                mob.getNavigation().moveTo(target, speed * 1.1);
                repath = 10;
            }
            doing = "close in";
            return;
        }
        if (backOff > 0 || falter > 0) {
            Vec3 away = mob.position().subtract(target.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1.0E-4) {
                Vec3 to = target.position().add(away.normalize().scale(waitRadius() + 1.5));
                if (--repath <= 0) {
                    mob.getNavigation().moveTo(to.x, to.y, to.z, speed * 1.1);
                    repath = 6;
                }
            }
            doing = falter > 0 ? "falter" : "back off";
            return;
        }
        if (closeToKick) {
            mob.getNavigation().stop();
            mob.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), speed);
            doing = "kick";
            return;
        }
        Vec3 spot = squad.spot(member);
        double off = mob.position().multiply(1, 0, 1).distanceTo(spot.multiply(1, 0, 1));
        if (member.token) doing = "attack";
        else doing = role() == Role.POLEARM ? "reach" : "circle";
        if (off > (member.token ? 0.35 : 0.9)) {
            if (off < 1.6) {
                // the last step: a path this short counts as already there, so step straight to the spot
                mob.getNavigation().stop();
                mob.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, member.token ? speed * 1.05 : speed * 0.9);
            } else if (--repath <= 0) {
                mob.getNavigation().moveTo(spot.x, spot.y, spot.z, member.token ? speed * 1.05 : speed * 0.9);
                repath = 5;
            }
        } else {
            mob.getNavigation().stop();
            // a little life: sway from side to side, the waiting ones more
            if (--strafeTicks <= 0) {
                strafeTicks = 15 + mob.getRandom().nextInt(25);
                strafeDir = mob.getRandom().nextBoolean() ? 1 : -1;
            }
            if (!member.token) mob.getMoveControl().strafe(0f, strafeDir * 0.35f);
        }
    }

    // --- debugging -------------------------------------------------------------------------------------------------

    private void debugName(CombatState s) {
        if (!SkirmishConfig.common().debugFighters.get()) {
            clearName();
            return;
        }
        if (mob.tickCount % 5 != 0) return;
        String id = cls != null && Fighters.CLASSES.idOf(cls) != null ? Fighters.CLASSES.idOf(cls).getPath() : "?";
        String text = String.format(Locale.ROOT, "%s %s %s | %s%s | st %.0f", id, personality.getSerializedName(), s.phase.name().toLowerCase(Locale.ROOT),
            doing, member != null && member.token ? " *" : "", s.stamina);
        mob.setCustomName(Component.literal(text));
        mob.setCustomNameVisible(true);
        named = true;
    }

    private void clearName() {
        if (!named) return;
        named = false;
        mob.setCustomName(null);
        mob.setCustomNameVisible(false);
    }

    /** Its inner state, for the playtest checks. */
    public String explain() {
        CombatState s = CombatHolder.of(mob);
        WeaponClass w = weapon();
        double gap = target == null ? -1 : mob.distanceTo(target) - target.getBbWidth() * 0.5;
        return String.format(java.util.Locale.ROOT, "%s target=%s token=%s delay=%d back=%d falter=%d phase=%s st=%.0f ex=%s gap=%.2f reach=%s want=%s",
            doing, target == null ? "-" : target.getName().getString(), member != null && member.token, attackDelay, backOff, falter,
            s.phase, s.stamina, s.exhausted, gap, w == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", w.reach()), wantsToken());
    }

    public String doing() {
        return doing;
    }

    public boolean hasToken() {
        return member != null && member.token;
    }
}
