package ol1v3.skirmish;

import ol1v3.skirmish.client.ClientCombat;
import ol1v3.skirmish.client.CombatHud;
import ol1v3.skirmish.client.Keys;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/** Client-only setup, called by each loader's client entry after {@link Skirmish#init}. Never runs on a dedicated server. */
public final class SkirmishClient {
    private SkirmishClient() {
    }

    public static void init() {
        SkirmishConfig.registerClient();
        Keys.register();
        if (ol1v3.skirmish.platform.Platform.get().isModLoaded("entity_model_features")) {
            // by name: the class refers to EMF and must only load with it
            try {
                Class.forName("ol1v3.skirmish.client.compat.EmfCompat").getMethod("init").invoke(null);
            } catch (ReflectiveOperationException | LinkageError e) {
                Skirmish.LOG.warn("Entity Model Features compat not loaded", e);
            }
        }
        if (ol1v3.skirmish.platform.Platform.get().isModLoaded("shouldersurfing")) {
            try {
                Class.forName("ol1v3.skirmish.client.compat.ShoulderSurfingCompat").getMethod("init").invoke(null);
            } catch (ReflectiveOperationException | LinkageError e) {
                Skirmish.LOG.warn("Shoulder Surfing compat not loaded", e);
            }
        }
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ENTITY_RENDERER,
            Skirmish.id("thrown_weapon"), (net.minecraft.client.renderer.entity.EntityRendererProvider<ol1v3.skirmish.throwing.ThrownWeapon>) ol1v3.skirmish.client.ThrownWeaponRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Sync.TYPE, (payload, context) -> ClientCombat.onSync(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Move.TYPE, (payload, context) -> ol1v3.skirmish.client.Moves.onMove(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Stamina.TYPE, (payload, context) -> ClientCombat.onStamina(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Classes.TYPE, (payload, context) -> ClientCombat.onClasses(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Rules.TYPE, (payload, context) -> ol1v3.skirmish.combat.TurnCap.setClient(payload.rules()));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Mark.TYPE, (payload, context) -> ol1v3.skirmish.client.ImpactMarks.add(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Gash.TYPE, (payload, context) -> ol1v3.skirmish.client.Gashes.add(payload));
        ClientTickEvents.END_CLIENT_TICK.register(ClientCombat::tick);
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(ol1v3.skirmish.client.Tooltips::append);
        ClientTickEvents.END_CLIENT_TICK.register(ol1v3.skirmish.client.ImpactMarks::tick);
        ClientTickEvents.END_CLIENT_TICK.register(ol1v3.skirmish.client.Gashes::tick);
        ClientTickEvents.END_CLIENT_TICK.register(ol1v3.skirmish.client.Wounds::tick);
        ClientTickEvents.END_CLIENT_TICK.register(ol1v3.skirmish.client.Gibs::tick);
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Hit.TYPE, (payload, context) -> ol1v3.skirmish.client.Wounds.onHit(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Severed.TYPE, (payload, context) -> ol1v3.skirmish.client.Wounds.onSevered(payload));
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(ol1v3.skirmish.client.Gibs::submit);
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(ol1v3.skirmish.client.ImpactMarks::submit);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, Skirmish.id("combat"), CombatHud::extract);
        Skirmish.LOG.info("{} client ready", Skirmish.NAME);
    }
}
