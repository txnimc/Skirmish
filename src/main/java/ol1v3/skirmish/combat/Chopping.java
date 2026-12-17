package ol1v3.skirmish.combat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.data.DataSet;
import ol1v3.skirmish.data.Matcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Axes chop logs: a swing that bites into a block in {@code #skirmish:choppable} counts as one chop on it, and when
 * the chops reach what the axe needs ({@code data/<namespace>/skirmish/chop/*.json}: netherite 1, diamond 2, gold and
 * iron 3, copper and stone 4, wood 5) the block is broken by the player as if mined (drops, durability, protection and
 * adventure mode, break events). Progress is per block, shared by everyone, and forgotten after a minute without a chop
 * (as long as the gashes show) or when the block changes.
 */
public final class Chopping {
    public static final TagKey<Block> CHOPPABLE = TagKey.create(Registries.BLOCK, Skirmish.id("choppable"));
    public static final DataSet<Power, Item> POWERS = new DataSet<>("chop powers", Power.CODEC, Power::priority);
    /** The server's, as the client was told (to know when a left click on a log is a chop). */
    public static final DataSet<Power, Item> POWERS_CLIENT = new DataSet<>("chop powers", Power.CODEC, Power::priority);
    /** Ticks a block remembers its chops (the gash marks last as long). */
    public static final int MEMORY = 1200;
    private static final Map<ResourceKey<Level>, Map<BlockPos, Progress>> PROGRESS = new HashMap<>();

    /** {@code chops}: swings it takes to fell one block. */
    public record Power(List<String> items, int priority, int chops) {
        public static final Codec<Power> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("items").forGetter(Power::items),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(Power::priority),
            Codec.intRange(1, 64).fieldOf("chops").forGetter(Power::chops)
        ).apply(i, Power::new));
    }

    private record Progress(BlockState state, int chops, long last) {
    }

    /** What a chop did: this was chop {@code count} of {@code needed}; {@code felled} when the block came down. */
    public record Result(int count, int needed, boolean felled) {
    }

    private Chopping() {
    }

    /** Chops the item needs per block, or 0 when it doesn't chop. */
    public static int chopsFor(ItemStack stack) {
        return chopsFor(stack, false);
    }

    public static int chopsFor(ItemStack stack, boolean clientSide) {
        if (stack.isEmpty()) return 0;
        Power power = (clientSide ? POWERS_CLIENT : POWERS).find(stack.getItem(), stack, (p, s) -> Matcher.item(p.items(), s));
        return power != null ? power.chops() : 0;
    }

    public static boolean choppable(BlockState state) {
        return state.is(CHOPPABLE);
    }

    /** One chop on the block (null when it isn't one: not an axe, not wood, a player who may not break it). */
    public static Result chop(ServerPlayer player, BlockPos pos, BlockState state) {
        int needed = chopsFor(player.getMainHandItem());
        if (needed <= 0 || !choppable(state)) return null;
        ServerLevel level = player.level();
        if (player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer()) || !level.mayInteract(player, pos)) return null;
        long now = level.getGameTime();
        Map<BlockPos, Progress> blocks = PROGRESS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Progress was = blocks.get(pos);
        int count = (was == null || was.state != state || now - was.last > MEMORY) ? 1 : was.chops + 1;
        if (count < needed) {
            blocks.put(pos.immutable(), new Progress(state, count, now));
            return new Result(count, needed, false);
        }
        blocks.remove(pos);
        boolean felled = player.gameMode.destroyBlock(pos);
        if (felled) {
            // the breaker gets the break particles and sound too (vanilla leaves them out for the one who mined it)
            player.connection.send(new ClientboundLevelEventPacket(2001, pos, Block.getId(state), false));
        }
        return new Result(count, needed, felled);
    }

    /** Chops on a block now (0 when none), for the playtests. */
    public static int progress(Level level, BlockPos pos) {
        Map<BlockPos, Progress> blocks = PROGRESS.get(level.dimension());
        Progress p = blocks != null ? blocks.get(pos) : null;
        if (p == null || level.getGameTime() - p.last > MEMORY || level.getBlockState(pos) != p.state) return 0;
        return p.chops;
    }

    /** Now and then: forget blocks nobody chopped for a minute. */
    public static void tick(ServerLevel level) {
        if (level.getGameTime() % 200 != 0) return;
        Map<BlockPos, Progress> blocks = PROGRESS.get(level.dimension());
        if (blocks == null) return;
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Progress>> it = blocks.entrySet().iterator(); it.hasNext(); ) {
            Progress p = it.next().getValue();
            if (now - p.last > MEMORY) it.remove();
        }
    }

    public static void clear() {
        PROGRESS.clear();
    }

    /** Playtests: as if {@code ticks} had passed since every chop. */
    public static void age(int ticks) {
        for (Map<BlockPos, Progress> blocks : PROGRESS.values()) {
            blocks.replaceAll((pos, p) -> new Progress(p.state, p.chops, p.last - ticks));
        }
    }
}
