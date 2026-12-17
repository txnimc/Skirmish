package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.registry.ModTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;

/** Mobs in the combat: telegraphed attacks of unarmed mobs, and the ticking of armed ones (traced like players). */
public final class MobCombat {
    private MobCombat() {
    }

    // --- telegraphed attacks of unarmed mobs ----------------------------------------------------------------------------------------------------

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
        // at least as long as fodder's: an unarmed mob's tell is as easy to read as the weakest fighter's
        int windup = Math.round(SkirmishConfig.common().mobWindup.get() * Math.max(1f, ol1v3.skirmish.fighter.Tier.FODDER.windup()));
        s.setPhase(Phase.WINDUP, windup);
        ServerCombat.play(mob, ModSounds.MOB_TELL, 0.7f, 0.8f + mob.getRandom().nextFloat() * 0.3f);
        ServerCombat.broadcast(mob, s, false);
    }

    /** A mob's swing: any angle a player could choose, overheads a little more often. */
    static int randomAngle(Mob mob) {
        var random = mob.getRandom();
        if (random.nextInt(4) == 0) return 0;
        int a = Swing.clampAngle(30 + random.nextInt(121));
        return random.nextBoolean() ? a : Swing.mirrored(a);
    }

    static void tick(Mob mob, CombatState s) {
        if (s.weapon != null || s.phase == Phase.PARRY) {
            tickArmed(mob, s);
            return;
        }
        boolean changed = s.tick();
        if (ol1v3.skirmish.fighter.Fighters.classOf(mob) != null) s.tickStamina(); // a fighter between swings gets its breath back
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

    /**
     * An armed fighter: the same state machine and traced blade as a player. Its aim turns to the target while it winds
     * up and slowly once the blade is moving (so stepping aside in time makes a swing miss), and it tires like a player.
     */
    private static void tickArmed(Mob mob, CombatState s) {
        s.ensureStamina();
        if (s.phase.isAttack() || s.phase == Phase.PARRY) {
            WeaponClass held = WeaponClasses.of(mob.level(), mob.getMainHandItem());
            if (held != s.weapon || !mob.isAlive()) {
                s.reset();
                ServerCombat.broadcast(mob, s, true);
            }
        }
        boolean changed = s.tick();
        if (s.phase == Phase.STAGGER) mob.getNavigation().stop();
        Entity targetEntity = s.targetId >= 0 ? mob.level().getEntity(s.targetId) : mob.getTarget();
        if (targetEntity instanceof LivingEntity target && (s.phase == Phase.WINDUP || s.phase == Phase.RELEASE)) {
            aimAt(mob, target, s.phase == Phase.WINDUP ? 30f : releaseTurn(mob));
        }
        TurnCap.step(mob, s);
        if (changed && s.phase == Phase.RELEASE) {
            ServerCombat.play(mob, s.type == AttackType.STAB ? ModSounds.STAB : ModSounds.SWING, 0.8f, s.weapon != null && s.weapon.twoHanded() ? 0.8f : 1.05f);
        }
        if (s.phase == Phase.RELEASE) SwingTrace.trace(mob, s);
        if (changed && s.phase == Phase.IDLE) s.targetId = -1;
        s.tickStamina();
    }

    /** How fast a fighter's swing can follow a target that steps aside, degrees a tick. */
    private static float releaseTurn(Mob mob) {
        var cls = ol1v3.skirmish.fighter.Fighters.classOf(mob);
        if (cls == null) return 6f;
        return switch (cls.tier()) {
            case FODDER -> 4f;
            case TRAINED -> 6f;
            case VETERAN -> 8f;
            case ELITE -> 10f;
        };
    }

    /** Turns the mob (body, head and look) toward the middle of the target, at most {@code cap} degrees a tick. */
    private static void aimAt(Mob mob, LivingEntity target, float cap) {
        double dx = target.getX() - mob.getX();
        double dz = target.getZ() - mob.getZ();
        double dy = target.getY() + target.getBbHeight() * 0.55 - mob.getEyeY();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        float now = mob.getYRot();
        float turned = now + Math.clamp(Mth.wrapDegrees(yaw - now), -cap, cap);
        mob.setYRot(turned);
        mob.yBodyRot = turned;
        mob.setYHeadRot(turned);
        mob.setXRot(Math.clamp(pitch, -60f, 70f));
    }

    private static void resolveMobHit(Mob mob, CombatState s, LivingEntity target) {
        mob.swingForAttack(InteractionHand.MAIN_HAND);
        if (target == null || !target.isAlive() || !(mob.level() instanceof ServerLevel level)) return;
        if (!inMobReach(mob, target) || !mob.getSensing().hasLineOfSight(target)) {
            ServerCombat.play(mob, ModSounds.SWING, 0.6f, 0.8f);
            return;
        }
        CombatState ts = CombatHolder.of(target);
        if (ts.iframes > 0) return;
        if (ts.phase == Phase.PARRY) {
            if (ServerCombat.parry(target, ts, mob, s, SkirmishConfig.common().mobStaminaDrain.get().floatValue())) return;
        }
        // an unarmed blow: it lands on the middle of the body, from the side the mob swung
        net.minecraft.world.phys.Vec3 point = target.getBoundingBox().getCenter();
        net.minecraft.world.phys.Vec3 cut = point.subtract(mob.getEyePosition()).normalize();
        Strikes.deliver(new Strike(mob, target, null, s.type, ol1v3.skirmish.weapon.DamageKind.BLUNT, ol1v3.skirmish.body.BodyPart.TORSO,
            point, cut, 1f, false));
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

}
