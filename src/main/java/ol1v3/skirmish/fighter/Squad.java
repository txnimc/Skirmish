package ol1v3.skirmish.fighter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import ol1v3.skirmish.config.SkirmishConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * The fighters going after one target, and where each of them should be. Rebuilt twice a second from the fighters that
 * checked in: a ring around the target, shields in its face, flankers at its sides and back, polearms a step behind
 * the front line; and a few attack tokens, so that two swing at once while the others circle just out of reach and
 * wait for an opening (instead of the whole crowd swinging through each other).
 */
public final class Squad {
    private static final Map<LivingEntity, Squad> SQUADS = new WeakHashMap<>();
    private static final int REBUILD = 10;
    /** Places in front of the target (degrees from where it looks), in the order they fill. */
    private static final float[] FRONT = {0, -40, 40, -75, 75, -110, 110, 180, -145, 145};
    private static final float[] FLANK = {110, -110, 180, -145, 145, 75, -75, 40, -40, 0};
    private static final float[] REAR = {-18, 18, 0, -50, 50, -85, 85, 180};

    public final LivingEntity target;
    final List<Member> members = new ArrayList<>();
    private long rebuiltAt = -1000;

    public static final class Member {
        public final FighterGoal goal;
        long seen;
        /** Where to stand: a direction from the target (world yaw, degrees) and a distance. */
        public float bearing;
        public float radius;
        public boolean token;
        int tokenSince;

        Member(FighterGoal goal) {
            this.goal = goal;
        }
    }

    private Squad(LivingEntity target) {
        this.target = target;
    }

    public static Squad of(LivingEntity target) {
        return SQUADS.computeIfAbsent(target, Squad::new);
    }

    public static void clear() {
        SQUADS.clear();
    }

    /** Every squad, for the debug checks. */
    public static Iterable<Squad> all() {
        return new ArrayList<>(SQUADS.values());
    }

    public int size() {
        return members.size();
    }

    public List<Member> members() {
        return members;
    }

    /** A fighter after this target, this tick. */
    public Member join(FighterGoal goal, long now) {
        for (Member m : members) {
            if (m.goal == goal) {
                m.seen = now;
                return m;
            }
        }
        Member m = new Member(goal);
        m.seen = now;
        m.bearing = yawFrom(target, goal.mob.position());
        m.radius = goal.waitRadius();
        members.add(m);
        rebuiltAt = -1000; // a newcomer: find it a place now
        return m;
    }

    public void leave(FighterGoal goal) {
        members.removeIf(m -> m.goal == goal);
        if (members.isEmpty()) SQUADS.remove(target);
    }

    public void update(long now) {
        if (now - rebuiltAt < REBUILD) return;
        rebuiltAt = now;
        for (Iterator<Member> it = members.iterator(); it.hasNext(); ) {
            Member m = it.next();
            if (now - m.seen > 5 || !m.goal.mob.isAlive() || m.goal.target != target) it.remove();
        }
        if (members.isEmpty()) {
            SQUADS.remove(target);
            return;
        }
        places();
        tokens();
    }

    /** The ring: each fighter takes the free place it likes best that is nearest to where it already is. */
    private void places() {
        float facing = target.getYHeadRot();
        List<Member> order = new ArrayList<>(members);
        order.sort(Comparator.comparingInt(m -> switch (m.goal.role()) {
            case SHIELD -> 0;
            case BRAWLER -> 1;
            case FLANKER -> 2;
            case POLEARM -> 3;
            case ARCHER -> 4;
        }));
        List<Float> ringTaken = new ArrayList<>();
        List<Float> rearTaken = new ArrayList<>();
        for (Member m : order) {
            Role role = m.goal.role();
            float now = Mth.wrapDegrees(yawFrom(target, m.goal.mob.position()) - facing);
            float[] prefs = switch (role) {
                case FLANKER -> FLANK;
                case POLEARM -> REAR;
                default -> FRONT;
            };
            List<Float> taken = role == Role.POLEARM ? rearTaken : ringTaken;
            float best = now;
            float bestCost = Float.MAX_VALUE;
            for (int i = 0; i < prefs.length; i++) {
                float p = prefs[i];
                boolean used = false;
                for (float t : taken) used |= Math.abs(Mth.wrapDegrees(t - p)) < 20f;
                if (used) continue;
                // a place it likes, but not on the far side of the target (it would walk through it)
                float cost = i * 18f + Math.abs(Mth.wrapDegrees(p - now));
                if (cost < bestCost) {
                    bestCost = cost;
                    best = p;
                }
            }
            if (members.size() == 1) best = now; // alone: it comes at you from where it is
            taken.add(best);
            m.bearing = facing + best;
            m.radius = m.token || role == Role.POLEARM ? m.goal.engageRadius() : m.goal.waitRadius();
        }
    }

    /** Who may swing now: the ones already at it keep going; free tokens go to those closest. */
    private void tokens() {
        float capacity = SkirmishConfig.common().maxAttackers.get();
        int melee = 0;
        for (Member m : members) if (m.goal.role().melee()) melee++;
        if (melee <= 1) capacity = 99; // one on one: always
        float used = 0f;
        List<Member> order = new ArrayList<>(members);
        order.sort(Comparator.comparingDouble(m -> m.goal.mob.distanceToSqr(target)));
        for (Member m : members) {
            if (!m.token) continue;
            m.tokenSince += REBUILD;
            boolean keep = m.goal.busy() || m.tokenSince < 70 || melee <= 1;
            if (keep && used + m.goal.tokenCost() <= capacity) {
                used += m.goal.tokenCost();
            } else {
                m.token = false;
                m.goal.tokenLost();
            }
        }
        for (Member m : order) {
            if (m.token || !m.goal.role().melee() || !m.goal.wantsToken()) continue;
            if (used + m.goal.tokenCost() > capacity) continue;
            m.token = true;
            m.tokenSince = 0;
            used += m.goal.tokenCost();
            m.radius = m.goal.engageRadius();
        }
    }

    /** An ally fell (cut down where they could see it): the others react, each in its own way. */
    public static void allyDown(Mob dead, boolean gruesome) {
        LivingEntity target = dead.getTarget();
        if (target == null) return;
        Squad squad = SQUADS.get(target);
        if (squad == null) return;
        for (Member m : new ArrayList<>(squad.members)) {
            if (m.goal.mob == dead || m.goal.mob.distanceToSqr(dead) > 144) continue;
            m.goal.allyDown(gruesome);
        }
    }

    /** The point to stand on for {@code m}. */
    public Vec3 spot(Member m) {
        double r = Math.toRadians(m.bearing);
        return target.position().add(-Math.sin(r) * m.radius, 0, Math.cos(r) * m.radius);
    }

    /** The world yaw of the direction from {@code from} to {@code to} (Minecraft's: 0 is +z, 90 is -x). */
    public static float yawFrom(LivingEntity from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.getX()), to.z - from.getZ()));
    }

    public Member member(FighterGoal goal) {
        for (Member m : members) if (m.goal == goal) return m;
        return null;
    }

    public int tokensOut() {
        int n = 0;
        for (Member m : members) if (m.token) n++;
        return n;
    }
}
