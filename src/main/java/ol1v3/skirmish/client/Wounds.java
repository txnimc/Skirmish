package ol1v3.skirmish.client;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import ol1v3.skirmish.body.Blood;
import ol1v3.skirmish.body.BodyPart;
import ol1v3.skirmish.body.Severing;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.weapon.DamageKind;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * What blows look like on the client: the spray of blood along the cut, wounds that drip for a while, blood on the
 * weapon that did it, the flinch of the one struck, severed parts flying off and the parts each body has lost.
 */
public final class Wounds {
    /** A recoil: when it started (game ticks), which way (world, horizontal) and how far (degrees). */
    public record Flinch(long start, float dx, float dz, float degrees) {
    }

    private static final class Bleed {
        final int entityId;
        final Vec3 local;  // the wound, from the feet, in the body's own frame (x right, z forward)
        final int color;
        int ticks;
        final int every;

        Bleed(int entityId, Vec3 local, int color, int ticks, int every) {
            this.entityId = entityId;
            this.local = local;
            this.color = color;
            this.ticks = ticks;
            this.every = every;
        }
    }

    private static final class Bloodied {
        int color;
        float amount;
    }

    private static final Int2ObjectOpenHashMap<Flinch> FLINCH = new Int2ObjectOpenHashMap<>();
    private static final Int2IntOpenHashMap SEVERED = new Int2IntOpenHashMap();
    private static final Int2ObjectOpenHashMap<Bloodied> WEAPONS = new Int2ObjectOpenHashMap<>();
    private static final List<Bleed> BLEEDING = new ArrayList<>();
    /** The view kick of the local player's last landed blow: ticks left and its strength. */
    public static int kickTicks;
    public static float kickStrength;
    public static int hits;

    private Wounds() {
    }

    public static int severed(int entityId) {
        return SEVERED.get(entityId);
    }

    public static Flinch flinch(int entityId) {
        return FLINCH.get(entityId);
    }

    public static void onSevered(Payloads.Severed p) {
        if (p.mask() == 0) SEVERED.remove(p.entityId());
        else SEVERED.put(p.entityId(), p.mask());
    }

    public static void onHit(Minecraft mc, Payloads.Hit p) {
        if (mc.level == null) return;
        hits++;
        Entity entity = mc.level.getEntity(p.entityId());
        Blood blood = Blood.byId(p.blood());
        DamageKind kind = DamageKind.values()[Math.clamp(p.kind(), 0, 2)];
        BodyPart part = BodyPart.byId(p.part());
        boolean killed = (p.flags() & Payloads.Hit.KILLED) != 0;
        Vec3 at = new Vec3(p.x(), p.y(), p.z());
        Vec3 cut = new Vec3(p.cx(), p.cy(), p.cz());
        RandomSource random = mc.level.getRandom();
        if (p.severed() != 0) SEVERED.put(p.entityId(), SEVERED.get(p.entityId()) | p.severed());

        // the recoil: away from the blow, harder for heavy and blunt ones
        if (!killed && SkirmishConfig.client().flinch.get()) {
            Vec3 flat = new Vec3(cut.x, 0, cut.z);
            if (entity != null && (flat.lengthSqr() < 0.05 || kind == DamageKind.PIERCE)) {
                Entity attacker = mc.level.getEntity(p.attackerId());
                if (attacker != null) flat = entity.position().subtract(attacker.position()).multiply(1, 0, 1);
            }
            if (flat.lengthSqr() > 1.0E-4) {
                flat = flat.normalize();
                float degrees = Math.min(20f, 6f + p.share() * 45f) * (kind == DamageKind.BLUNT ? 1.35f : 1f) * (part == BodyPart.HEAD ? 1.2f : 1f);
                FLINCH.put(p.entityId(), new Flinch(mc.level.getGameTime(), (float) flat.x, (float) flat.z, degrees));
            }
        }

        // the attacker's own view kicks a little when the blow lands
        if (p.attackerId() == (mc.player != null ? mc.player.getId() : -1)) {
            float feedback = SkirmishConfig.client().hitFeedback.get().floatValue();
            if (feedback > 0) {
                kickTicks = 4;
                kickStrength = feedback * Math.min(1f, 0.35f + p.share() * 2f) * (kind == DamageKind.BLUNT ? 1.3f : 1f);
            }
        }

        boolean bloodOn = SkirmishConfig.client().blood.get();
        if (blood.style() == Blood.Style.NONE || !bloodOn) {
            if ((p.flags() & Payloads.Hit.SEVERED) != 0 && entity instanceof LivingEntity living) Gibs.spawn(living, p.severed(), cut, 0, false);
            return;
        }
        float amount = SkirmishConfig.client().bloodAmount.get().floatValue();
        int color = blood.color();
        boolean liquid = blood.style() == Blood.Style.LIQUID;

        // the spray: thrown along the cut (a thrust: out of the back), more the harder the blow
        float kindFactor = kind == DamageKind.SLASH ? 1f : kind == DamageKind.PIERCE ? 0.75f : 0.5f;
        int drops = Math.round((5 + p.share() * 70) * kindFactor * amount * (killed ? 1.4f : 1f));
        if ((p.flags() & (Payloads.Hit.SEVERED | Payloads.Hit.CRUSHED)) != 0) drops = Math.round(drops * 1.6f + 10 * amount);
        drops = Math.min(drops, 120);
        if (blood.style() == Blood.Style.SPARKS) {
            for (int i = 0; i < Math.min(drops, 16); i++) {
                Vec3 v = cut.scale(0.2).add(random.nextGaussian() * 0.1, random.nextFloat() * 0.15, random.nextGaussian() * 0.1);
                mc.level.addParticle(blood == Blood.MAGMA ? ParticleTypes.FLAME : ParticleTypes.CRIT, at.x, at.y, at.z, v.x, v.y, v.z);
            }
        } else {
            Vec3 along = kind == DamageKind.PIERCE ? cut : cut.scale(0.8);
            for (int i = 0; i < drops; i++) {
                double speed = 0.08 + random.nextFloat() * 0.22;
                Vec3 v = along.scale(speed).add(random.nextGaussian() * 0.05, 0.04 + random.nextFloat() * 0.08, random.nextGaussian() * 0.05);
                if (kind == DamageKind.BLUNT) v = v.add(random.nextGaussian() * 0.06, random.nextFloat() * 0.06, random.nextGaussian() * 0.06);
                float size = 0.035f + random.nextFloat() * 0.05f;
                drop(mc, at.add(random.nextGaussian() * 0.04, random.nextGaussian() * 0.04, random.nextGaussian() * 0.04), v, color, liquid, size,
                    size > 0.07f ? 3 : 2);
            }
            // a few heavy drops that fall straight down: a puddle right under the wound
            if (liquid) {
                for (int i = 0; i < 2 + Math.round(p.share() * 6); i++) {
                    drop(mc, at, new Vec3(random.nextGaussian() * 0.02, 0, random.nextGaussian() * 0.02), color, true, 0.08f, 3 + random.nextInt(2));
                }
            }
        }
        if ((p.flags() & Payloads.Hit.CRUSHED) != 0) {
            // bone and brain: a burst of light bits with the blood
            for (int i = 0; i < 8; i++) {
                Vec3 v = new Vec3(random.nextGaussian() * 0.12, 0.1 + random.nextFloat() * 0.15, random.nextGaussian() * 0.12);
                drop(mc, at, v, 0xE8E2D0, false, 0.05f, 0);
            }
        }

        if (entity instanceof LivingEntity living) {
            // the wound keeps dripping for a while, a cut off stump much longer
            float yaw = (float) Math.toRadians(living.yBodyRot);
            Vec3 local = at.subtract(living.position()).yRot(yaw);
            if (liquid) {
                int ticks = Math.round(40 + p.share() * 240);
                BLEEDING.add(new Bleed(p.entityId(), local, color, ticks, p.share() > 0.3f ? 3 : 6));
                if (p.severed() != 0 && (p.flags() & Payloads.Hit.SEVERED) != 0) {
                    BLEEDING.add(new Bleed(p.entityId(), stump(p.severed(), living), color, killed ? 60 : 400, 2));
                }
                if (BLEEDING.size() > 64) BLEEDING.remove(0);
            }
            if ((p.flags() & Payloads.Hit.SEVERED) != 0) Gibs.spawn(living, p.severed(), cut, color, liquid);
            // the weapon that did it
            Entity attacker = mc.level.getEntity(p.attackerId());
            if (attacker instanceof LivingEntity && liquid && (p.flags() & Payloads.Hit.THROWN) == 0) {
                Bloodied b = WEAPONS.computeIfAbsent(p.attackerId(), id -> new Bloodied());
                b.color = color;
                b.amount = Math.min(1f, b.amount + 0.25f + p.share());
            }
        }
    }

    /** Where a severed part was, from the feet in the body's frame: the stump the blood comes from. */
    private static Vec3 stump(int bit, LivingEntity entity) {
        float h = entity.getBbHeight();
        return switch (bit) {
            case Severing.HEAD -> new Vec3(0, h * 0.76, 0);
            case Severing.RIGHT_ARM -> new Vec3(-0.32, h * 0.7, 0);
            case Severing.LEFT_ARM -> new Vec3(0.32, h * 0.7, 0);
            case Severing.RIGHT_LEG -> new Vec3(-0.12, h * 0.38, 0);
            case Severing.LEFT_LEG -> new Vec3(0.12, h * 0.38, 0);
            default -> new Vec3(0, h * 0.5, 0);
        };
    }

    public static void drop(Minecraft mc, Vec3 at, Vec3 velocity, int color, boolean liquid, float size, int splat) {
        if (mc.level == null || mc.particleEngine == null) return;
        mc.particleEngine.add(new BloodDrop(mc.level, at, velocity, color, liquid, size, splat));
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            FLINCH.clear();
            SEVERED.clear();
            WEAPONS.clear();
            BLEEDING.clear();
            return;
        }
        if (mc.isPaused()) return;
        if (kickTicks > 0) kickTicks--;
        long now = mc.level.getGameTime();
        FLINCH.int2ObjectEntrySet().removeIf(e -> now - e.getValue().start() > 20 || mc.level.getEntity(e.getIntKey()) == null);
        SEVERED.int2IntEntrySet().removeIf(e -> mc.level.getEntity(e.getIntKey()) == null);
        RandomSource random = mc.level.getRandom();
        boolean bloodOn = SkirmishConfig.client().blood.get();
        for (Iterator<Bleed> it = BLEEDING.iterator(); it.hasNext(); ) {
            Bleed b = it.next();
            Entity e = mc.level.getEntity(b.entityId);
            if (e == null || --b.ticks <= 0) {
                it.remove();
                continue;
            }
            if (!bloodOn || now % b.every != 0) continue;
            float yaw = (float) Math.toRadians(e instanceof LivingEntity l ? l.yBodyRot : e.getYRot());
            Vec3 at = e.position().add(b.local.yRot(-yaw)).add(random.nextGaussian() * 0.03, 0, random.nextGaussian() * 0.03);
            drop(mc, at, new Vec3(random.nextGaussian() * 0.01, -0.02, random.nextGaussian() * 0.01), b.color, true, 0.04f + random.nextFloat() * 0.02f,
                random.nextFloat() < 0.5f ? 1 : 2);
        }
        for (Iterator<Int2ObjectOpenHashMap.Entry<Bloodied>> it = WEAPONS.int2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
            var entry = it.next();
            Bloodied b = entry.getValue();
            Entity e = mc.level.getEntity(entry.getIntKey());
            b.amount -= 0.0025f;
            if (e == null || b.amount <= 0) {
                it.remove();
                continue;
            }
            if (bloodOn && random.nextFloat() < b.amount * 0.12f && e instanceof LivingEntity living && !living.getMainHandItem().isEmpty()) {
                drop(mc, weaponDrip(mc, living, random), new Vec3(0, -0.03, 0), b.color, true, 0.035f, 1);
            }
        }
    }

    /** Somewhere along the held weapon, roughly: below the hand and out along the blade. */
    private static Vec3 weaponDrip(Minecraft mc, LivingEntity entity, RandomSource random) {
        float along = 0.2f + random.nextFloat() * 0.6f;
        if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Vec3 look = entity.getViewVector(1f);
            Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
            return entity.getEyePosition().add(right.scale(0.45)).add(look.scale(0.55 + along * 0.3)).add(0, -0.45, 0);
        }
        float yaw = (float) Math.toRadians(entity.yBodyRot);
        Vec3 local = new Vec3(-0.38, entity.getBbHeight() * 0.42, 0.25 + along * 0.6);
        return entity.position().add(local.yRot(-yaw));
    }
}
