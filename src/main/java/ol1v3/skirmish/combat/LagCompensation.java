package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Fair hits on a laggy server: a player swings at what their screen showed, which is where the targets were a ping
 * ago. The server keeps the last few positions of every living entity and traces a player's swing against the targets
 * moved back by that player's latency (capped by the config), so a blade that met the target on screen meets it here.
 */
public final class LagCompensation {
    /** Ticks of positions kept (also the most a swing can be traced back). */
    public static final int HISTORY = 10;
    /** Playtests: the last rewind applied (ticks) and to what. */
    public static volatile String last = "";

    private LagCompensation() {
    }

    /** Every server tick, after the entity moved: remember where it is. */
    public static void record(LivingEntity entity, CombatState s) {
        int i = s.pastHead = (s.pastHead + 1) % HISTORY;
        s.pastX[i] = entity.getX();
        s.pastY[i] = entity.getY();
        s.pastZ[i] = entity.getZ();
        if (s.pastCount < HISTORY) s.pastCount++;
    }

    /** How many ticks to trace this attacker's swing back (0: none; mobs never). */
    public static int rewindTicks(LivingEntity attacker) {
        if (!(attacker instanceof ServerPlayer player)) return 0;
        int max = SkirmishConfig.common().lagCompensation.get();
        if (max <= 0) return 0;
        int ms = player.connection.latency() + SkirmishConfig.common().debugLatency.get();
        return Math.min(Math.min(ms, max) / 50, HISTORY - 1);
    }

    /**
     * Where {@code target} was {@code ticks} ago, as an offset from where it is now (zero when it has no history that
     * far back, or isn't alive).
     */
    public static Vec3 shift(Entity target, int ticks) {
        if (ticks <= 0 || !(target instanceof LivingEntity living)) return Vec3.ZERO;
        CombatState s = CombatHolder.of(living);
        if (s.pastCount <= ticks) return Vec3.ZERO;
        int i = Math.floorMod(s.pastHead - ticks, HISTORY);
        Vec3 then = new Vec3(s.pastX[i], s.pastY[i], s.pastZ[i]);
        // a teleport isn't a lag: don't reach for a place it never walked from
        Vec3 d = then.subtract(target.position());
        return d.lengthSqr() > 16.0 ? Vec3.ZERO : d;
    }
}
