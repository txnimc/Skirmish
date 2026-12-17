package ol1v3.skirmish.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import ol1v3.comparator.api.CheckSet;
import ol1v3.comparator.api.Checks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Performance numbers for perf.txt: client frame work time and FPS, the integrated server's tick time, and a way to
 * fill blood, marks and severed parts up to their caps.
 */
public final class PerfChecks implements CheckSet {
    private static boolean sampling;
    private static final List<Long> FRAME_NS = new ArrayList<>();
    private static final List<Integer> FPS = new ArrayList<>();
    private static final List<Long> TICK_NS = new ArrayList<>();
    private static int lastServerTick = -1;
    private static int ticks;

    @Override
    public void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!sampling) return;
            ticks++;
            FRAME_NS.add(mc.getFrameTimeNs());
            if (ticks % 20 == 0) FPS.add(mc.getFps());
            MinecraftServer server = mc.getSingleplayerServer();
            if (server != null) {
                int t = server.getTickCount();
                long[] times = server.getTickTimesNanos();
                // every server tick since the last sample (the array is a ring of the last 100)
                if (lastServerTick >= 0) for (int i = lastServerTick + 1; i <= t && i > t - times.length; i++) TICK_NS.add(times[i % times.length]);
                lastServerTick = t;
            }
        });

        // java respawn: a player left dead in the test world (a death screen when it loads) respawns
        Checks.register("respawn", () -> {
            Minecraft mc = Minecraft.getInstance();
            boolean dead = mc.player.isDeadOrDying();
            if (dead) {
                mc.player.respawn();
                mc.gui.setScreen(null);
            }
            return Checks.result(true, dead ? "was dead: respawned" : "alive");
        });

        // java perf_sample start | report <label>: frame work time and FPS on the client, tick time on the server
        Checks.registerWithArgument("perf_sample", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (p[0].equals("start")) {
                FRAME_NS.clear();
                FPS.clear();
                TICK_NS.clear();
                ticks = 0;
                lastServerTick = -1;
                sampling = true;
                return Checks.result(true, "sampling");
            }
            sampling = false;
            Minecraft mc = Minecraft.getInstance();
            long fighters = 0, mobs = 0;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof LivingEntity l && !(e instanceof Player)) {
                    mobs++;
                    if (ol1v3.skirmish.combat.CombatHolder.of(l).phase != ol1v3.skirmish.combat.Phase.IDLE) fighters++;
                }
            }
            String text = String.format(Locale.ROOT,
                "%s: %d ticks; client frame work %.2f ms avg, %.2f p95, %.2f max; FPS %s avg %.0f, min %d; server tick %.2f ms avg, %.2f p95, %.2f max (%d ticks);"
                    + " %d mobs (%d in combat now), %d blood splashes, %d impact marks, %d severed parts",
                p.length > 1 ? p[1] : "sample", ticks, avg(FRAME_NS), pct(FRAME_NS, 0.95), max(FRAME_NS), FPS, FPS.stream().mapToInt(i -> i).average().orElse(0),
                FPS.stream().mapToInt(i -> i).min().orElse(0), avg(TICK_NS), pct(TICK_NS, 0.95), max(TICK_NS), TICK_NS.size(), mobs, fighters,
                ol1v3.skirmish.client.ImpactMarks.splats(), ol1v3.skirmish.client.ImpactMarks.describe().size(), ol1v3.skirmish.client.Gibs.count());
            ol1v3.skirmish.Skirmish.LOG.info("[perf] " + text);
            return Checks.result(true, text);
        });

        // java perf_fill <radius> [splats|gibs]: blood splashes on the floor around the player up to the cap, severed parts thrown off
        // every mob near it up to their cap (client only: what the renderer has to draw)
        Checks.registerWithArgument("perf_fill", arg -> {
            Minecraft mc = Minecraft.getInstance();
            String[] a = arg.trim().split("\\s+");
            int r = Integer.parseInt(a[0]);
            boolean splats = a.length < 2 || a[1].equals("splats"), gibs = a.length < 2 || a[1].equals("gibs");
            RandomSource random = RandomSource.create(42);
            BlockPos at = mc.player.blockPosition();
            for (int i = 0; splats && i < 700; i++) {
                int x = at.getX() + random.nextInt(2 * r + 1) - r, z = at.getZ() + random.nextInt(2 * r + 1) - r;
                BlockPos floor = new BlockPos(x, at.getY() - 1, z);
                Vec3 point = new Vec3(x + random.nextDouble(), at.getY(), z + random.nextDouble());
                ol1v3.skirmish.client.ImpactMarks.splat(floor, Direction.UP, point, 0x8A0303, 3 + random.nextInt(5));
            }
            int n = 0;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!gibs || !(e instanceof LivingEntity l) || e instanceof Player) continue;
                for (int bit = 0; bit < 5 && n < 60; bit++, n++) {
                    ol1v3.skirmish.client.Gibs.spawn(l, 1 << bit, new Vec3(random.nextGaussian(), 0, random.nextGaussian()), 0x8A0303, true);
                }
            }
            return Checks.result(true, ol1v3.skirmish.client.ImpactMarks.splats() + " blood splashes, " + ol1v3.skirmish.client.Gibs.count() + " severed parts");
        });
    }

    private static double avg(List<Long> ns) {
        return ns.stream().mapToLong(l -> l).average().orElse(0) / 1e6;
    }

    private static double max(List<Long> ns) {
        return ns.stream().mapToLong(l -> l).max().orElse(0) / 1e6;
    }

    private static double pct(List<Long> ns, double q) {
        if (ns.isEmpty()) return 0;
        List<Long> sorted = new ArrayList<>(ns);
        Collections.sort(sorted);
        return sorted.get((int) Math.min(sorted.size() - 1, Math.floor(q * sorted.size()))) / 1e6;
    }
}
