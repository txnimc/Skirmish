package ol1v3.skirmish;

import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.platform.Platform;
import ol1v3.skirmish.registry.ModItems;
import ol1v3.skirmish.registry.ModSounds;
import ol1v3.skirmish.weapon.WeaponClassLoader;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point: directional melee combat. Everything that decides a fight runs on the server
 * ({@link ol1v3.skirmish.combat.ServerCombat}); the client sends what the player wants to do and animates.
 */
public final class Skirmish {
    public static final String MOD_ID = "skirmish";
    public static final String NAME = "Skirmish";
    public static final Logger LOG = LoggerFactory.getLogger(NAME);

    private Skirmish() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    public static void init(Platform platform) {
        Platform.set(platform);
        SkirmishConfig.register();
        ModSounds.register();
        ModItems.register();
        ol1v3.skirmish.registry.ModEntities.register();
        Network.register();
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(WeaponClassLoader.ID, new WeaponClassLoader());
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id("materials"),
            new ol1v3.skirmish.data.DataLoader<>("material", ol1v3.skirmish.body.Anatomy.MATERIALS_SERVER));
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id("bodies"),
            new ol1v3.skirmish.data.DataLoader<>("body", ol1v3.skirmish.body.Anatomy.BODIES_SERVER));
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id("chop"),
            new ol1v3.skirmish.data.DataLoader<>("chop", ol1v3.skirmish.combat.Chopping.POWERS));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.register(ol1v3.skirmish.combat.Chopping::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ol1v3.skirmish.combat.Chopping.clear());
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id("fighters"),
            new ol1v3.skirmish.data.DataLoader<>("fighter", ol1v3.skirmish.fighter.Fighters.CLASSES));
        ol1v3.skirmish.fighter.Fighters.init();
        // an empty hand on a body pulls out the last weapon thrown into it
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()
                || !(entity instanceof net.minecraft.world.entity.LivingEntity living)) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            var stuck = ol1v3.skirmish.throwing.ThrownWeapon.inBody(living);
            if (stuck.isEmpty()) return net.minecraft.world.InteractionResult.PASS;
            if (!level.isClientSide()) stuck.getLast().pullOut(player);
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Network.sendClasses(handler.player));
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            WeaponClasses.server().clearCache();
            ol1v3.skirmish.body.Anatomy.clearCaches();
            Network.sendClassesToAll(server);
        });
        LOG.info("{} loaded on {}", NAME, platform.loader());
    }
}
