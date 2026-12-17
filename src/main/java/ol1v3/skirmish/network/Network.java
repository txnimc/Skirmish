package ol1v3.skirmish.network;

import ol1v3.skirmish.combat.ServerCombat;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Packet registration and sending (Fabric API networking). */
public final class Network {
    private Network() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Intent.TYPE, Payloads.Intent.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Sync.TYPE, Payloads.Sync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Stamina.TYPE, Payloads.Stamina.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Move.TYPE, Payloads.Move.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Classes.TYPE, Payloads.Classes.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Rules.TYPE, Payloads.Rules.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Mark.TYPE, Payloads.Mark.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Gash.TYPE, Payloads.Gash.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Hit.TYPE, Payloads.Hit.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Severed.TYPE, Payloads.Severed.CODEC);
        net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
            if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
                int mask = ol1v3.skirmish.combat.CombatHolder.of(living).severed;
                if (mask != 0) toPlayer(player, new Payloads.Severed(entity.getId(), mask));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Intent.TYPE, (payload, context) -> ServerCombat.onIntent(context.player(), payload));
    }

    /** The player's client has this mod (and so swings, parries and animates with it). */
    public static boolean hasMod(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, Payloads.Sync.TYPE);
    }

    public static void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (ServerPlayNetworking.canSend(player, payload.type())) ServerPlayNetworking.send(player, payload);
    }

    public static void toTracking(Entity entity, CustomPacketPayload payload) {
        for (ServerPlayer player : PlayerLookup.tracking(entity)) {
            if (player != entity) toPlayer(player, payload);
        }
    }

    /** To every player who can see the entity, and the entity itself when it is a player. */
    public static void toTrackingAndSelf(Entity entity, CustomPacketPayload payload) {
        toTracking(entity, payload);
        if (entity instanceof ServerPlayer self) toPlayer(self, payload);
    }

    /** To every player who can see this block. */
    public static void toTracking(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, CustomPacketPayload payload) {
        for (ServerPlayer player : PlayerLookup.tracking(level, pos)) toPlayer(player, payload);
    }

    public static void sendClasses(ServerPlayer player) {
        toPlayer(player, new Payloads.Classes(dataJson()));
        toPlayer(player, new Payloads.Rules(ol1v3.skirmish.combat.TurnCap.fromConfig()));
    }

    /** Everything the client needs from the server's data packs, as one JSON object. */
    private static String dataJson() {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        root.add("weapon_classes", com.google.gson.JsonParser.parseString(WeaponClasses.server().toJson()));
        ol1v3.skirmish.body.Anatomy.writeJson(root);
        return root.toString();
    }

    public static void sendClassesToAll(MinecraftServer server) {
        for (ServerPlayer player : PlayerLookup.all(server)) sendClasses(player);
    }
}
