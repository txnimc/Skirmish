package ol1v3.skirmish.combat;

import ol1v3.skirmish.Skirmish;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

/**
 * Blades glancing off solid blocks. Only blocks you would bump into count (grass, flowers, crops have no collision
 * and are cut through), and blocks in {@code #skirmish:swing_passes} (leaves by default) let the blade through.
 * Used by the server's trace (the bounce) and by the client's drawing (the blade stops at the wall).
 */
public final class Bounce {
    public static final TagKey<Block> PASSES = TagKey.create(Registries.BLOCK, Skirmish.id("swing_passes"));
    public static final TagKey<Block> SINKS = TagKey.create(Registries.BLOCK, Skirmish.id("blade_sinks"));

    private Bounce() {
    }

    /**
     * The first solid block between {@code from} and {@code to}, or null. {@code ignoreFloor}: blocks that are no
     * higher than the attacker's feet don't count (a sideways or low swing isn't stopped by the ground it stands on).
     */
    public static @Nullable BlockHitResult clip(Level level, Entity attacker, Vec3 from, Vec3 to, boolean ignoreFloor) {
        if (from.distanceToSqr(to) < 1.0E-8) return null;
        double floor = attacker.getY() + 0.01;
        CollisionContext context = CollisionContext.of(attacker);
        return BlockGetter.traverseBlocks(from, to, level, (l, pos) -> {
            BlockState state = l.getBlockState(pos);
            if (state.isAir() || state.is(PASSES)) return null;
            VoxelShape shape = state.getCollisionShape(l, pos, context);
            if (shape.isEmpty()) return null;
            if (ignoreFloor && pos.getY() + shape.max(Direction.Axis.Y) <= floor) return null;
            return shape.clip(from, to, pos.immutable());
        }, l -> null);
    }

    /**
     * How far to the sides of the view and above it a blade can meet a block, in blocks from the eye. Beyond that (and
     * behind the eye) it passes: an overhead fits under a ceiling 3 blocks up and a side swing fits in a 3 wide tunnel
     * (a block of air on each side). Ahead and below there is no limit: a wall in front and the ground stop it.
     */
    public static final double ROOM = 1.22;

    /**
     * Like {@link #clip(Level, Entity, Vec3, Vec3, boolean)} for a segment given in eye space ({@code from}, {@code to};
     * x right, y up, z forward), only the part of it inside the room ({@link #ROOM}) checked.
     */
    public static @Nullable BlockHitResult clipInRoom(Level level, Entity attacker, Vec3 eye, Vec3[] basis, Vector3d from, Vector3d to, boolean ignoreFloor) {
        double[] range = {0, 1};
        Vector3d d = new Vector3d(to).sub(from);
        // keep z >= 0, x <= ROOM, -x <= ROOM, y <= ROOM
        if (!keep(-from.z, -d.z, range) || !keep(from.x - ROOM, d.x, range) || !keep(-from.x - ROOM, -d.x, range)
            || !keep(from.y - ROOM, d.y, range)) return null;
        Vector3d a = new Vector3d(d).mul(range[0]).add(from);
        Vector3d b = new Vector3d(d).mul(range[1]).add(from);
        return clip(level, attacker, Swing.toWorld(eye, basis, a), Swing.toWorld(eye, basis, b), ignoreFloor);
    }

    /** Narrows {@code range} to where {@code c + t * dc <= 0}; false when nothing is left. */
    private static boolean keep(double c, double dc, double[] range) {
        if (Math.abs(dc) < 1.0E-9) return c <= 0;
        double t = -c / dc;
        if (dc > 0) range[1] = Math.min(range[1], t);
        else range[0] = Math.max(range[0], t);
        return range[0] < range[1];
    }

    /** Blocks a blade sinks into instead of glancing off (wood). */
    public static boolean sinksInto(BlockState state) {
        return state.is(SINKS);
    }

    /** Degrees below the horizon from which the ground in front of you stops a blade. */
    public static final float LOOK_DOWN = 30f;

    /** Whether the ground under the attacker is ignored: unless they are looking down (pitch, down positive). */
    public static boolean ignoresFloor(float pitch) {
        return pitch < LOOK_DOWN;
    }

    /**
     * Whether the ground stops this attack: only an overhead or a stab driven down into it (looking {@link #LOOK_DOWN}
     * or more down). Side and rising swings aimed low skim over the ground, so they reach legs and small animals
     * (the drawn blade still stops at the ground).
     */
    public static boolean ignoresFloor(AttackType type, float pitch) {
        if (type != AttackType.OVERHEAD && type != AttackType.STAB) return true;
        return ignoresFloor(pitch);
    }
}
