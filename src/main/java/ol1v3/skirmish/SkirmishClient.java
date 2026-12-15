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
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Sync.TYPE, (payload, context) -> ClientCombat.onSync(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Stamina.TYPE, (payload, context) -> ClientCombat.onStamina(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Classes.TYPE, (payload, context) -> ClientCombat.onClasses(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Rules.TYPE, (payload, context) -> ol1v3.skirmish.combat.TurnCap.setClient(payload.rules()));
        ClientTickEvents.END_CLIENT_TICK.register(ClientCombat::tick);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, Skirmish.id("combat"), CombatHud::extract);
        Skirmish.LOG.info("{} client ready", Skirmish.NAME);
    }
}
