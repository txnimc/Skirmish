package ol1v3.skirmish.combat;

import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A weapon meeting a block: glancing off stone with a clang, biting into wood, and the scuff it leaves. */
public final class Impacts {
    private Impacts() {
    }

    /** The blade glances off a block: the metal clang and the block's own breaking sound, sparks, a recoil. */
    static void glance(LivingEntity attacker, CombatState s, BlockHitResult wall, BlockState state, float at) {
        s.bounce(at, SkirmishConfig.common().bouncePenalty.get());
        s.bounces++;
        ServerLevel level = (ServerLevel) attacker.level();
        Vec3 p = wall.getLocation();
        float pitch = (s.weapon != null && s.weapon.twoHanded() ? 0.85f : 1.0f) + attacker.getRandom().nextFloat() * 0.15f;
        level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE, attacker.getSoundSource(), 0.9f, pitch);
        level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE_RING, attacker.getSoundSource(), 0.8f, pitch);
        blockSound(level, p, state, attacker, 0.85f);
        Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i()).scale(0.05);
        level.sendParticles(ParticleTypes.CRIT, p.x + out.x, p.y + out.y, p.z + out.z, 7, 0.05, 0.05, 0.05, 0.35);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x + out.x, p.y + out.y, p.z + out.z, 6, 0.05, 0.05, 0.05, 0.1);
        mark(attacker, s, wall);
        ServerCombat.broadcast(attacker, s, true);
    }

    /**
     * The blade bites into wood: stuck for a moment with a dull thunk and the wood's breaking sound, then pulled out.
     * An axe in a log chops it ({@link Chopping}): held a little longer, a gash cut into the bark, and the last chop
     * brings the block down. {@code cut}: the way the blade was moving.
     */
    static void bite(LivingEntity attacker, CombatState s, BlockHitResult wall, BlockState state, float at, Vec3 cut) {
        ServerLevel level = (ServerLevel) attacker.level();
        BlockPos pos = wall.getBlockPos();
        Chopping.Result chop = attacker instanceof ServerPlayer player ? Chopping.chop(player, pos, state) : null;
        if (chop != null) s.sinkHold = 6;
        s.impact(CombatState.IMPACT_SINK, at, SkirmishConfig.common().bouncePenalty.get() + (chop != null ? 3 : 0), true);
        s.bounces++;
        s.sinks++;
        if (chop != null) s.chops++;
        Vec3 p = wall.getLocation();
        float pitch = 0.9f + attacker.getRandom().nextFloat() * 0.15f;
        Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i()).scale(0.05);
        if (chop != null) {
            level.playSound(null, p.x, p.y, p.z, ModSounds.CHOP, attacker.getSoundSource(), 1.0f, pitch);
            if (!chop.felled()) blockSound(level, p, state, attacker, 0.7f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x + out.x, p.y + out.y, p.z + out.z, 16, 0.08, 0.08, 0.08, 0.15);
        } else {
            level.playSound(null, p.x, p.y, p.z, ModSounds.SINK, attacker.getSoundSource(), 1.0f, pitch);
            level.playSound(null, p.x, p.y, p.z, ModSounds.BOUNCE, attacker.getSoundSource(), 0.25f, pitch * 0.8f);
            blockSound(level, p, state, attacker, 1.0f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x + out.x, p.y + out.y, p.z + out.z, 10, 0.06, 0.06, 0.06, 0.12);
        }
        if (chop != null && !chop.felled()) {
            gash(level, wall, cut, chop.count(), chop.needed(), true, 0);
        } else if (chop == null && Chopping.choppable(state)) {
            // a sword in a log: a thin slash; a stab: a hole
            gash(level, wall, cut, 1, 0, false, s.type == AttackType.STAB ? puncture(attacker, s) : 0);
        } else if (chop == null) {
            mark(attacker, s, wall);
        }
        ServerCombat.broadcast(attacker, s, true);
    }

    /** A gash in the bark along the cut, sent to those who can see the block. */
    public static void gash(ServerLevel level, BlockHitResult wall, Vec3 cut, int count, int needed, boolean deep, int puncture) {
        Vec3 p = wall.getLocation();
        Network.toTracking(level, wall.getBlockPos(), new Payloads.Gash(wall.getBlockPos(), wall.getDirection().ordinal(), (float) p.x, (float) p.y,
            (float) p.z, (float) cut.x, (float) cut.y, (float) cut.z, count, needed, deep, puncture));
    }

    /** A stab's hole in wood: small or large by the blow's damage, a dent for a blunt head (a mace's jab). */
    static int puncture(LivingEntity attacker, CombatState s) {
        if (s.weapon != null && s.weapon.head() > 0) return 3;
        return puncture(attackDamage(attacker) * (s.weapon != null ? s.weapon.stats(s.type).damage() : 1f));
    }

    /** By damage: 1 small, 2 large. */
    public static int puncture(float damage) {
        return damage < 8f ? 1 : 2;
    }

    /** A small scuff where the blade hit, 3 to 5 texels across by the attack's damage, shown for a minute. */
    static void mark(LivingEntity attacker, CombatState s, BlockHitResult wall) {
        float damage = attackDamage(attacker) * (s.weapon != null ? s.weapon.stats(s.type).damage() : 1f);
        mark(attacker.level(), wall, damage, s.type == AttackType.STAB);
    }

    /** {@code round}: a stab's or a point's mark. */
    public static void mark(net.minecraft.world.level.Level level, BlockHitResult wall, float damage, boolean round) {
        if (!(level instanceof ServerLevel server)) return;
        int size = damage < 7f ? 3 : damage < 10f ? 4 : 5;
        Vec3 p = wall.getLocation();
        Network.toTracking(server, wall.getBlockPos(),
            new Payloads.Mark(wall.getBlockPos(), wall.getDirection().ordinal(), (float) p.x, (float) p.y, (float) p.z, size, round));
    }

    /** The attacker's attack damage attribute (2 for those without one). */
    public static float attackDamage(LivingEntity entity) {
        var attribute = entity.getAttribute(Attributes.ATTACK_DAMAGE);
        return attribute != null ? (float) attribute.getValue() : 2f;
    }

    /** The block's own breaking sound (so stone, wood, dirt and metal each sound like themselves). */
    public static void blockSound(ServerLevel level, Vec3 p, BlockState state, LivingEntity source, float volume) {
        var sounds = state.getSounds(level);
        sounds.breakSound().ifPresent(sound -> level.playSound(null, p.x, p.y, p.z, sound.value(), source.getSoundSource(),
            volume * sounds.volume(), sounds.pitch() * 0.95f));
    }
}
