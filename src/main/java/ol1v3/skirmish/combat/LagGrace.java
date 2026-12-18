package ol1v3.skirmish.combat;

import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Parries on a laggy server: a player sees a swing coming their ping late, and their parry reaches the server their
 * ping late again. A blow that lands on a player who isn't defending is held back for that player's ping (capped by
 * "Parry Lag Grace"); a parry, a raised shield or a chamber that arrives in that time was in time on their screen and
 * stops the blow as if it had been there when it landed. Otherwise the blow lands when the time is up.
 */
public final class LagGrace {
    /** A blow waiting out the defender's ping. */
    public record Pending(LivingEntity attacker, CombatState as, WeaponClass weapon, Strike strike, BodyPart part, Vec3 point, float t, int ticks,
                          long since) {
        public Pending(LivingEntity attacker, CombatState as, WeaponClass weapon, Strike strike, BodyPart part, Vec3 point, float t, int ticks) {
            this(attacker, as, weapon, strike, part, point, t, ticks, attacker.level().getGameTime());
        }
    }

    /** Playtests: blows stopped late, blows delivered late, and what happened last. */
    public static int saved, delivered;
    public static volatile String last = "";

    private LagGrace() {
    }

    /** Ticks a blow on this defender is held back (0: none; only players, by their ping and the cap). */
    public static int ticks(LivingEntity defender, LivingEntity attacker) {
        if (!(defender instanceof ServerPlayer player) || attacker == defender) return 0;
        int cap = SkirmishConfig.common().parryLagGrace.get();
        if (cap <= 0) return 0;
        int ms = Math.min(player.connection.latency() + SkirmishConfig.common().debugLatency.get(), cap);
        return ms / 50;
    }

    /** Holds the blow back on the defender. A blow already waiting there lands first. */
    public static void hold(LivingEntity defender, CombatState ds, Pending blow) {
        if (ds.pending != null) deliver(ds);
        ds.pending = blow;
    }

    /** Every server tick of the defender: stop the waiting blow if they now defend, else count down and land it. */
    public static void tick(LivingEntity defender, CombatState ds) {
        Pending p = ds.pending;
        if (p == null) return;
        LivingEntity attacker = p.attacker();
        if (!defender.isAlive()) {
            ds.pending = null;
            return;
        }
        CombatState as = p.as();
        boolean answerable = attacker.isAlive() && (as.phase == Phase.RELEASE || as.phase == Phase.RECOVERY);
        if (answerable && stopped(defender, ds, attacker, as, p)) {
            ds.pending = null;
            saved++;
            return;
        }
        // the tick the blow landed in doesn't count: whether the defender is ticked before or after the attacker
        // must not take a tick off their grace
        if (defender.level().getGameTime() == p.since()) return;
        int left = p.ticks() - 1;
        if (left <= 0 || !answerable) {
            deliver(ds);
        } else {
            ds.pending = new Pending(attacker, as, p.weapon(), p.strike(), p.part(), p.point(), p.t(), left, p.since());
        }
    }

    private static boolean stopped(LivingEntity defender, CombatState ds, LivingEntity attacker, CombatState as, Pending p) {
        if (Chambers.chamber(defender, ds, attacker, as)) {
            last = "chambered late";
            return true;
        }
        if ((ds.phase == Phase.PARRY || (ds.phase == Phase.IDLE && ds.parryEnded > 0)) && ServerCombat.parry(defender, ds, attacker, as, p.weapon().staminaDrain())) {
            last = "parried late";
            return true;
        }
        Shields.Result shield = Shields.block(defender, ds, attacker, as, p.weapon(), p.part(), p.point(), p.t());
        if (shield == Shields.Result.BLOCKED) {
            last = "blocked late";
            return true;
        }
        return false;
    }

    private static void deliver(CombatState ds) {
        Pending p = ds.pending;
        ds.pending = null;
        if (p == null) return;
        delivered++;
        last = "landed late";
        Strikes.deliver(p.strike());
    }

    public static void reset() {
        saved = delivered = 0;
        last = "";
    }
}
