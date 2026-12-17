package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.weapon.DamageKind;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * How the struck take a blow. A player winding up loses the wind-up. A mob flinches: a wind-up is broken off (but not a
 * riposte, and not by a blow too light for its build), the rest of it is set back a little; heavy blunt blows stagger
 * longer. The visible recoil is drawn on the client from vanilla's hurt animation and its direction.
 */
public final class Reactions {
    private Reactions() {
    }

    static void struck(LivingEntity target, Strike strike, float dealt, boolean killed) {
        if (killed) return;
        CombatState ts = CombatHolder.of(target);
        if (target instanceof Player) {
            if (Strikes.flinchesPlayer(target, ts)) {
                ts.stagger(SkirmishConfig.common().flinchStagger.get());
                ServerCombat.broadcast(target, ts, true);
            }
            return;
        }
        if (!(target instanceof Mob mob)) return;
        // how hard it was, against how much the mob can take
        float share = dealt / Math.max(1f, target.getMaxHealth());
        boolean heavy = strike.kind() == DamageKind.BLUNT || share > 0.3f;
        int ticks;
        if (ts.phase == Phase.WINDUP && !ts.riposte) {
            if (ts.poise > 0 && share < 0.25f) return; // a heavy fighter shrugs off a light blow in its wind-up
            ticks = heavy ? 14 : 9;
        } else if (ts.phase == Phase.RELEASE) {
            return; // already committed: trades go through
        } else {
            ticks = heavy ? 10 : share > 0.12f ? 6 : 0;
        }
        if (ticks <= 0 || ts.phase == Phase.STAGGER && ts.length - ts.tick >= ticks) return;
        ts.stagger(ticks);
        mob.getNavigation().stop();
        ServerCombat.broadcast(target, ts, true);
    }
}
