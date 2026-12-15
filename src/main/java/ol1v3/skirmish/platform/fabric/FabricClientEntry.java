package ol1v3.skirmish.platform.fabric;

//? fabric {
import ol1v3.skirmish.SkirmishClient;
import net.fabricmc.api.ClientModInitializer;

public final class FabricClientEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SkirmishClient.init();
    }
}
//?}
