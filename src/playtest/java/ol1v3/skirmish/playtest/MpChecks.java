package ol1v3.skirmish.playtest;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import ol1v3.comparator.api.CheckSet;
import ol1v3.comparator.api.Checks;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.throwing.ThrownWeapon;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;

/**
 * Client-side checks for the two-client run on a dedicated server (dev/playtest/mp): each game sees only its own
 * world, so everything here is read from the client's copy of it. The two scripts keep in step through a scoreboard
 * objective "step" shown in the player list (so the server sends its scores to every client).
 */
public final class MpChecks implements CheckSet {
    /** Phases seen on each player (by name) since the last reset. */
    private static final Map<String, EnumSet<Phase>> SEEN = new HashMap<>();
    private static boolean hurt;
    private static int hurtCount;
    private static float lastHealth = Float.MAX_VALUE;
    private static String tracked;
    /** Per player: the most kick lift, hurl and whether a bash or a used item (a raised shield) was seen. */
    private static final Map<String, float[]> MOVES = new HashMap<>();
    private static final List<Float> TRACK = new ArrayList<>();

    @Override
    public void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            for (Player p : mc.level.players()) {
                CombatState cs = CombatHolder.of(p);
                SEEN.computeIfAbsent(p.getPlainTextName(), k -> EnumSet.noneOf(Phase.class)).add(cs.phase);
                if (p.getPlainTextName().equals(tracked)) TRACK.add(p.getYHeadRot());
                ol1v3.skirmish.client.Moves.Look look = ol1v3.skirmish.client.Moves.look(p, 0);
                float[] m = MOVES.computeIfAbsent(p.getPlainTextName(), k -> new float[4]);
                if (look != null) {
                    m[0] = Math.max(m[0], look.kick());
                    if (!Float.isNaN(look.hurl())) m[1] = Math.max(m[1], Math.abs(look.hurl()));
                    if (look.bash()) m[2] = 1;
                }
                if (p.isUsingItem()) m[3] = 1;
            }
            float health = mc.player.getHealth();
            if (health < lastHealth - 0.01f) {
                hurt = true;
                hurtCount++;
            }
            lastHealth = health;
        });

        // java mp_step <holder> <n>: the "step" score of that holder is at least n (use with await)
        Checks.registerWithArgument("mp_step", arg -> {
            String[] p = arg.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            Objective o = mc.level.getScoreboard().getObjective("step");
            ReadOnlyScoreInfo info = o == null ? null : mc.level.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(p[0]), o);
            int v = info == null ? -1 : info.value();
            return Checks.result(v >= Integer.parseInt(p[1]), p[0] + " step " + v);
        });

        // java mp_ping <name> <score holder>: the player's ping as the server reports it (the tab list, the server's
        // slowly averaged estimate) has reached the holder's score in "step" (set by mp.py: most of the proxy's delay)
        Checks.registerWithArgument("mp_ping", arg -> {
            String[] p = arg.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            Objective o = mc.level.getScoreboard().getObjective("step");
            ReadOnlyScoreInfo info = o == null ? null : mc.level.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(p[1]), o);
            int want = info == null ? Integer.MAX_VALUE : info.value();
            var entry = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p[0]);
            int ping = entry == null ? -1 : entry.getLatency();
            return Checks.result(ping >= want, p[0] + " ping " + ping + " ms, waiting for " + want);
        });

        // java mp_player <name>: that player is in this client's world
        Checks.registerWithArgument("mp_player", arg -> {
            Player p = player(arg.trim());
            return Checks.result(p != null, p == null ? "no " + arg.trim() + " here" : arg.trim() + " at " + p.blockPosition().toShortString());
        });

        // java mp_seen reset | <name|self> <PHASE> [no]: this client saw that player in the phase (synced from the server)
        Checks.registerWithArgument("mp_seen", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (p[0].equals("reset")) {
                SEEN.clear();
                return Checks.result(true, "forgot");
            }
            String name = name(p[0]);
            EnumSet<Phase> seen = SEEN.getOrDefault(name, EnumSet.noneOf(Phase.class));
            boolean want = p.length < 3 || !p[2].equals("no");
            boolean got = seen.contains(Phase.valueOf(p[1].toUpperCase(Locale.ROOT)));
            return Checks.result(got == want, name + " seen in " + seen);
        });

        // java mp_hurt reset | yes | no: this client's player was hurt since the reset
        Checks.registerWithArgument("mp_hurt", arg -> {
            String a = arg.trim();
            Minecraft mc = Minecraft.getInstance();
            if (a.equals("reset")) {
                hurt = false;
                hurtCount = 0;
                return Checks.result(true, "health " + mc.player.getHealth());
            }
            return Checks.result(hurt == a.equals("yes"), (hurt ? "hurt " + hurtCount + "x" : "not hurt") + ", health " + mc.player.getHealth());
        });

        // java mp_heal: back to full health is the server's job (effects); this just reports the health
        Checks.register("mp_health", () -> Checks.result(true, "health " + Minecraft.getInstance().player.getHealth()));

        // java mp_track <name> | report <max jump back>: that player's head yaw each tick, as this client sees it; the
        // report fails when it ever jumped back against the way it was turning by more than the given degrees
        Checks.registerWithArgument("mp_track", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (!p[0].equals("report")) {
                tracked = p[0];
                TRACK.clear();
                return Checks.result(true, "tracking " + tracked);
            }
            float maxBack = Float.parseFloat(p[1]);
            float total = 0, worst = 0, biggest = 0;
            for (int i = 1; i < TRACK.size(); i++) total += Mth.wrapDegrees(TRACK.get(i) - TRACK.get(i - 1));
            float sign = Math.signum(total);
            for (int i = 1; i < TRACK.size(); i++) {
                float d = Mth.wrapDegrees(TRACK.get(i) - TRACK.get(i - 1));
                if (d * sign < 0) worst = Math.max(worst, Math.abs(d));
                biggest = Math.max(biggest, Math.abs(d));
            }
            tracked = null;
            return Checks.result(worst <= maxBack, String.format(Locale.ROOT, "%d ticks, turned %.1f, largest step %.1f, largest step back %.1f",
                TRACK.size(), total, biggest, worst));
        });

        // java mp_yaw <name|self> <yaw> <tolerance>: the player's head yaw as this client sees it
        Checks.registerWithArgument("mp_yaw", arg -> {
            String[] p = arg.trim().split("\\s+");
            Player pl = player(name(p[0]));
            if (pl == null) return Checks.result(false, "no " + p[0]);
            float d = Math.abs(Mth.wrapDegrees(pl.getYHeadRot() - Float.parseFloat(p[1])));
            return Checks.result(d <= Float.parseFloat(p[2]), "head yaw " + pl.getYHeadRot() + " (body " + pl.getYRot() + ")");
        });

        // java mp_yaw_score <name|self> <holder> <tolerance>: the player's head yaw here matches the "step" score of the
        // holder (the server's rotation, stored there by the other client)
        Checks.registerWithArgument("mp_yaw_score", arg -> {
            String[] p = arg.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            Player pl = player(name(p[0]));
            Objective o = mc.level.getScoreboard().getObjective("step");
            ReadOnlyScoreInfo info = o == null ? null : mc.level.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(p[1]), o);
            if (pl == null || info == null) return Checks.result(false, "no " + p[0] + " or no score " + p[1]);
            float d = Math.abs(Mth.wrapDegrees(pl.getYHeadRot() - info.value()));
            return Checks.result(d <= Float.parseFloat(p[2]), "head yaw here " + pl.getYHeadRot() + ", server " + info.value());
        });

        // java mp_body <name|self> <n>: at least n thrown weapons stuck in that player, as this client sees them
        Checks.registerWithArgument("mp_body", arg -> {
            String[] p = arg.trim().split("\\s+");
            Player pl = player(name(p[0]));
            if (pl == null) return Checks.result(false, "no " + p[0]);
            int n = 0;
            List<String> modes = new ArrayList<>();
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
                if (!(e instanceof ThrownWeapon w)) continue;
                modes.add(w.mode() + (w.host() != null ? "@" + w.host().getPlainTextName() : ""));
                if (w.mode() == ThrownWeapon.BODY && w.host() == pl) n++;
            }
            return Checks.result(n >= Integer.parseInt(p[1]), n + " in " + pl.getPlainTextName() + "; thrown weapons here: " + modes);
        });

        // java mp_thrown <mode> <n>: at least n thrown weapons in that mode (0 flying, 1 stuck, 2 lying, 3 body) here
        Checks.registerWithArgument("mp_thrown", arg -> {
            String[] p = arg.trim().split("\\s+");
            int mode = Integer.parseInt(p[0]), n = 0;
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
                if (e instanceof ThrownWeapon w && w.mode() == mode) n++;
            }
            return Checks.result(n >= Integer.parseInt(p[1]), n + " thrown weapons in mode " + mode);
        });

        // java mp_move reset | <name|self> kick|hurl|bash|using: this client drew that move on the player since the reset
        Checks.registerWithArgument("mp_move", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (p[0].equals("reset")) {
                MOVES.clear();
                return Checks.result(true, "forgot");
            }
            float[] m = MOVES.getOrDefault(name(p[0]), new float[4]);
            int i = switch (p[1]) {
                case "kick" -> 0;
                case "hurl" -> 1;
                case "bash" -> 2;
                default -> 3;
            };
            return Checks.result(m[i] > 0.3f, String.format(Locale.ROOT, "%s: kick %.2f hurl %.2f bash %s shield/using %s", name(p[0]), m[0], m[1], m[2] > 0, m[3] > 0));
        });

        // java mp_phase <name|self>: prints the phase this client has for the player (always passes)
        Checks.registerWithArgument("mp_phase", arg -> {
            Player pl = player(name(arg.trim()));
            if (pl == null) return Checks.result(false, "no " + arg.trim());
            CombatState cs = CombatHolder.of(pl);
            return Checks.result(true, pl.getPlainTextName() + " " + cs.phase + " " + cs.type + " " + cs.angle + " tick " + cs.tick + "/" + cs.length
                + " health " + pl.getHealth());
        });
    }

    private static String name(String n) {
        return n.equals("self") ? Minecraft.getInstance().player.getPlainTextName() : n;
    }

    private static Player player(String name) {
        Minecraft mc = Minecraft.getInstance();
        for (Player p : mc.level.players()) if (p.getPlainTextName().equals(name)) return p;
        return null;
    }
}
