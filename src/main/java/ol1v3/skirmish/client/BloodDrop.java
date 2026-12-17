package ol1v3.skirmish.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A drop of blood: a little square of colour (a white block particle, tinted) that falls, and leaves a splash where it
 * lands when it is liquid. Dust (bone, dry husks) drifts and leaves nothing.
 */
public final class BloodDrop extends TerrainParticle {
    private final int color;
    private final boolean liquid;
    private final int splat;

    public BloodDrop(ClientLevel level, Vec3 at, Vec3 velocity, int color, boolean liquid, float size, int splat) {
        super(level, at.x, at.y, at.z, 0, 0, 0, Blocks.CONCRETE.white().defaultBlockState());
        this.xd = velocity.x;
        this.yd = velocity.y;
        this.zd = velocity.z;
        this.color = color;
        this.liquid = liquid;
        this.splat = splat;
        // white concrete is a light grey: lift the tint so the colour comes out as given
        float lift = 1.2f;
        setColor(Math.min(1f, (color >> 16 & 0xFF) / 255f * lift), Math.min(1f, (color >> 8 & 0xFF) / 255f * lift), Math.min(1f, (color & 0xFF) / 255f * lift));
        this.gravity = liquid ? 0.9f : 0.25f;
        this.friction = liquid ? 0.98f : 0.9f;
        this.quadSize = size;
        this.lifetime = liquid ? 60 + random.nextInt(30) : 14 + random.nextInt(10);
    }

    @Override
    public void tick() {
        super.tick();
        if (!liquid || removed) return;
        if (onGround) {
            BlockPos below = BlockPos.containing(x, y - 0.05, z);
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) && splat > 0) {
                ImpactMarks.splat(below, Direction.UP, new Vec3(x, below.getY() + 1, z), color, splat);
            }
            remove();
        }
    }
}
