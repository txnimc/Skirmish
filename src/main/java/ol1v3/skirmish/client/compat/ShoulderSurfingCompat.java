package ol1v3.skirmish.client.compat;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.world.phys.PickContext;
import com.github.exopandora.shouldersurfing.api.math.Vec2f;
import ol1v3.skirmish.Skirmish;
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

            @Override
            public float[] screenOffset() {
                // its dynamic crosshair (or one moved off a blocked line) is drawn shifted by an offset it works out
                // each frame; the API says whether it is dynamic but not where, so the offset is read from its renderer
                if (warned) return null;
                var renderer = IShoulderSurfing.getInstance().getCrosshairRenderer();
                // it works an offset out for the static crosshair too, but only moves a dynamic one
                if (!renderer.isCrosshairDynamic()) return null;
                if (offsetField == null || offsetField.getDeclaringClass() != renderer.getClass()) {
                    try {
                        offsetField = renderer.getClass().getDeclaredField("crosshairOffset");
                        offsetField.setAccessible(true);
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        if (!warned) Skirmish.LOG.info("Shoulder Surfing's crosshair position isn't readable; the combat HUD stays centred");
                        warned = true;
                        return null;
                    }
                }
                try {
                    if (!(offsetField.get(renderer) instanceof Vec2f v)) return null;
                    return new float[] {v.x(), -v.y()};
                } catch (IllegalAccessException e) {
                    return null;
                }
            }
        });
    }

    private static java.lang.reflect.Field offsetField;
    private static boolean warned;
}
