package ol1v3.skirmish.client.compat;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.world.phys.PickContext;
import ol1v3.skirmish.client.CrosshairAim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Shoulder Surfing Reloaded: its camera sits over the shoulder and can turn apart from the body, so the crosshair is
 * not where the player looks. Its own object picker says what the crosshair is on; combat actions face that. Only
 * loaded when the mod is.
 */
public final class ShoulderSurfingCompat {
    private ShoulderSurfingCompat() {
    }

    public static void init() {
        CrosshairAim.set(new CrosshairAim.Source() {
            @Override
            public boolean active() {
                return IShoulderSurfing.getInstance().isShoulderSurfing();
            }

            @Override
            public Vec3 target(LocalPlayer player, double range, float partialTick) {
                IShoulderSurfing ss = IShoulderSurfing.getInstance();
                var camera = Minecraft.getInstance().gameRenderer.mainCamera();
                // measured from the camera, behind the player: its distance is added so the reach stays the player's
                double r = range + ss.getCamera().getCameraDistance();
                PickContext context = new PickContext.Builder(camera).withEntity(player).build();
                return ss.getObjectPicker().pick(context, r, partialTick, player).getLocation();
            }
        });
    }
}
