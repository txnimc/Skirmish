package ol1v3.skirmish.network;

import ol1v3.skirmish.Skirmish;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The mod's packets. The client only ever sends intents; the server decides and tells. */
public final class Payloads {
    private Payloads() {
    }

    /** Client to server: what the player wants to do. */
    public record Intent(int kind, int attackType, int angle) implements CustomPacketPayload {
        public static final int ATTACK = 0, FEINT = 1, PARRY = 2, DODGE = 3, KICK = 4, THROW = 5;
        public static final Type<Intent> TYPE = new Type<>(Skirmish.id("intent"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Intent> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeByte(p.kind);
                buf.writeByte(p.attackType);
                buf.writeShort(p.angle);
            },
            buf -> new Intent(buf.readByte(), buf.readByte(), buf.readShort()));

        @Override
        public Type<Intent> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: an entity's combat phase. Sent to everyone tracking it; to the player it is about only when
     * the server changed it on its own ({@code forced}: parried, flinched, refused).
     */
    public record Sync(int entityId, int phase, int attackType, int angle, int length, int tick, int targetId, int flags, float bounceAt, int hold,
                       float anchorYaw, float anchorPitch, int sinkHold) implements CustomPacketPayload {
        public static final int FORCED = 1, RIPOSTE = 2, BOUNCED = 4, BOUNCE_POSE = 8, SINK_POSE = 16;
        public static final Type<Sync> TYPE = new Type<>(Skirmish.id("sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeVarInt(p.entityId);
                buf.writeByte(p.phase);
                buf.writeByte(p.attackType);
                buf.writeShort(p.angle);
                buf.writeVarInt(p.length);
                buf.writeVarInt(p.tick);
                buf.writeVarInt(p.targetId + 1);
                buf.writeByte(p.flags);
                buf.writeByte(Math.round(Math.clamp(p.bounceAt, 0f, 1f) * 100));
                buf.writeByte(Math.clamp(p.hold, 0, 127));
                buf.writeFloat(p.anchorYaw);
                buf.writeFloat(p.anchorPitch);
                buf.writeByte(Math.clamp(p.sinkHold, 0, 127));
            },
            buf -> new Sync(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readShort(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt() - 1, buf.readByte(), buf.readByte() / 100f, buf.readByte(),
                buf.readFloat(), buf.readFloat(), buf.readByte()));

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    /** Server to client: an entity began a kick or a bash, or its shield was broken (for the animations). */
    public record Move(int entityId, int kind) implements CustomPacketPayload {
        /** THROW_HELD + n: a throw held drawn back n ticks (a mob's). */
        public static final int KICK = 1, BASH = 2, GUARD_BROKEN = 3, THROW = 4, THROW_HELD = 32;
        public static final Type<Move> TYPE = new Type<>(Skirmish.id("move"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeVarInt(p.entityId);
                buf.writeByte(p.kind);
            },
            buf -> new Move(buf.readVarInt(), buf.readByte()));

        @Override
        public Type<Move> type() {
            return TYPE;
        }
    }

    /** Server to client: the player's own stamina and timers that the HUD and prediction need. */
    public record Stamina(float stamina, float max, boolean exhausted, int riposteTicks, int parryCooldown) implements CustomPacketPayload {
        public static final Type<Stamina> TYPE = new Type<>(Skirmish.id("stamina"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Stamina> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeFloat(p.stamina);
                buf.writeFloat(p.max);
                buf.writeBoolean(p.exhausted);
                buf.writeVarInt(p.riposteTicks);
                buf.writeVarInt(p.parryCooldown);
            },
            buf -> new Stamina(buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<Stamina> type() {
            return TYPE;
        }
    }

    /** Server to client: the server's turn caps and bounce rule, on join and after a reload. */
    public record Rules(ol1v3.skirmish.combat.TurnCap.Rules rules) implements CustomPacketPayload {
        public static final Type<Rules> TYPE = new Type<>(Skirmish.id("rules"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Rules> CODEC = CustomPacketPayload.codec(
            (p, buf) -> p.rules.write(buf),
            buf -> new Rules(ol1v3.skirmish.combat.TurnCap.Rules.read(buf)));

        @Override
        public Type<Rules> type() {
            return TYPE;
        }
    }

    /** Server to client: a weapon left a mark where it hit a block (face, contact point, size in texels). */
    /** {@code round}: a stab's or a point's mark (round, no scrapes) rather than a swing's scuff. */
    public record Mark(net.minecraft.core.BlockPos pos, int face, float x, float y, float z, int size, boolean round) implements CustomPacketPayload {
        public static final Type<Mark> TYPE = new Type<>(Skirmish.id("mark"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Mark> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeBlockPos(p.pos);
                buf.writeByte(p.face);
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
                buf.writeByte(p.size);
                buf.writeBoolean(p.round);
            },
            buf -> new Mark(buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readBoolean()));

        @Override
        public Type<Mark> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: a blade cut into wood. {@code cut}: the way the blade moved, which the gash follows;
     * {@code count} of {@code needed}: the chop this was (a deeper, wider gash each time); {@code deep}: an axe's chop
     * (a sword leaves a thin slash). {@code puncture}: a stab's hole instead of a slash, 0 none, 1 small, 2 large,
     * 3 a blunt dent (a mace's jab).
     */
    public record Gash(net.minecraft.core.BlockPos pos, int face, float x, float y, float z, float cx, float cy, float cz, int count, int needed,
                       boolean deep, int puncture) implements CustomPacketPayload {
        public static final Type<Gash> TYPE = new Type<>(Skirmish.id("gash"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Gash> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeBlockPos(p.pos);
                buf.writeByte(p.face);
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
                buf.writeFloat(p.cx);
                buf.writeFloat(p.cy);
                buf.writeFloat(p.cz);
                buf.writeByte(p.count);
                buf.writeByte(p.needed);
                buf.writeBoolean(p.deep);
                buf.writeByte(p.puncture);
            },
            buf -> new Gash(buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readByte(), buf.readByte(), buf.readBoolean(), buf.readByte()));

        @Override
        public Type<Gash> type() {
            return TYPE;
        }
    }

    /** Server to client: the weapon classes (JSON), on join and after a reload. */
    public record Classes(String json) implements CustomPacketPayload {
        public static final Type<Classes> TYPE = new Type<>(Skirmish.id("classes"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Classes> CODEC = CustomPacketPayload.codec(
            (p, buf) -> buf.writeUtf(p.json, 1 << 20),
            buf -> new Classes(buf.readUtf(1 << 20)));

        @Override
        public Type<Classes> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: a blow landed. Where and which way the blade went, the body part, the damage kind, how much of
     * the target's health it took (0 to 1), what it bleeds and what came of it (killed, a part severed or crushed).
     */
    public record Hit(int entityId, int attackerId, float x, float y, float z, float cx, float cy, float cz, int kind, int part, int blood,
                      float share, int flags, int severed) implements CustomPacketPayload {
        public static final int KILLED = 1, SEVERED = 2, CRUSHED = 4, STAB = 8, THROWN = 16;
        public static final Type<Hit> TYPE = new Type<>(Skirmish.id("hit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hit> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeVarInt(p.entityId);
                buf.writeVarInt(p.attackerId + 1);
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
                buf.writeByte(Math.round(Math.clamp(p.cx, -1f, 1f) * 127));
                buf.writeByte(Math.round(Math.clamp(p.cy, -1f, 1f) * 127));
                buf.writeByte(Math.round(Math.clamp(p.cz, -1f, 1f) * 127));
                buf.writeByte(p.kind);
                buf.writeByte(p.part);
                buf.writeByte(p.blood);
                buf.writeByte(Math.round(Math.clamp(p.share, 0f, 1f) * 100));
                buf.writeByte(p.flags);
                buf.writeByte(p.severed);
            },
            buf -> new Hit(buf.readVarInt(), buf.readVarInt() - 1, buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readByte() / 127f, buf.readByte() / 127f, buf.readByte() / 127f, buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readByte() / 100f, buf.readByte(), buf.readByte()));

        @Override
        public Type<Hit> type() {
            return TYPE;
        }
    }

    /** Server to client: the parts an entity has lost (sent when a player starts seeing it). */
    public record Severed(int entityId, int mask) implements CustomPacketPayload {
        public static final Type<Severed> TYPE = new Type<>(Skirmish.id("severed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Severed> CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeVarInt(p.entityId);
                buf.writeByte(p.mask);
            },
            buf -> new Severed(buf.readVarInt(), buf.readByte()));

        @Override
        public Type<Severed> type() {
            return TYPE;
        }
    }
}
