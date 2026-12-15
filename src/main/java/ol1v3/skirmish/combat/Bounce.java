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
import org.jspecify.annotations.Nullable;

/**
 * Blades glancing off solid blocks. Only blocks you would bump into count (grass, flowers, crops have no collision
 * and are cut through), and blocks in {@code #skirmish:swing_passes} (leaves by default) let the blade through.
 * Used by the server's trace (the bounce) and by the client's drawing (the blade stops at the wall).
 */
public final class Bounce {
    public static final TagKey<Block> PASSES = TagKey.create(Registries.BLOCK, Skirmish.id("swing_passes"));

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

    /** Whether a swing of this kind ignores the floor under the attacker (everything but overheads and stabs). */
    public static boolean ignoresFloor(AttackType type) {
        return type != AttackType.OVERHEAD && type != AttackType.STAB;
    }
}
