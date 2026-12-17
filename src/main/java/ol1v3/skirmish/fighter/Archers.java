package ol1v3.skirmish.fighter;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Archers that keep a line of fire: one that would shoot through an ally holds its draw and sidesteps until the shot
 * is clear, instead of putting an arrow into its own front line.
 */
public final class Archers {
    private Archers() {
    }

    /** Whether a hostile mob stands between the archer and its target (checked against their boxes, a little grown). */
    public static boolean allyInTheWay(Mob archer, LivingEntity target) {
        Vec3 from = archer.getEyePosition();
        Vec3 to = target.getBoundingBox().getCenter();
        AABB span = new AABB(from, to).inflate(1.0);
        for (Mob other : archer.level().getEntitiesOfClass(Mob.class, span, m -> m != archer && m != target && m instanceof Enemy && m.isAlive())) {
            if (other.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    /** Holds the shot and steps aside (each archer always to the same side, so two don't dance into each other). */
    public static void stepAside(Mob archer, LivingEntity target) {
        archer.getMoveControl().strafe(0f, (archer.getId() & 1) == 0 ? 0.6f : -0.6f);
        archer.getLookControl().setLookAt(target, 30f, 30f);
        FighterStats.holds++;
    }
}
