package ol1v3.skirmish.playtest;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.Perspective;
import ol1v3.comparator.api.CheckSet;
import ol1v3.comparator.api.Checks;
import ol1v3.skirmish.client.AngleTracker;
import ol1v3.skirmish.client.TurnLimiter;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** Checks for a run with Shoulder Surfing Reloaded installed (dev/playtest/client/ssr.txt). Only loaded with it. */
public final class SsrChecks implements CheckSet {
    @Override
    public void register() {
        // java ssr on|off: the shoulder camera, or back to first person
        Checks.registerWithArgument("ssr", arg -> {
            IShoulderSurfing ss = IShoulderSurfing.getInstance();
            ss.changePerspective(arg.trim().equals("on") ? Perspective.SHOULDER_SURFING : Perspective.FIRST_PERSON);
            return Checks.result(ss.isShoulderSurfing() == arg.trim().equals("on"), "shoulder " + ss.isShoulderSurfing() + ", decoupled " + ss.isCameraDecoupled());
        });
        // java ssr_camera <yaw> <pitch>: points the shoulder camera (not the body)
        Checks.registerWithArgument("ssr_camera", arg -> {
            String[] p = arg.trim().split("\\s+");
            var cam = IShoulderSurfing.getInstance().getCamera();
            cam.setYRot(Float.parseFloat(p[0]));
            cam.setXRot(Float.parseFloat(p[1]));
            return Checks.result(true, describe());
        });
        // java ssr_mouse <dyaw> <dpitch>: moves the mouse by that many degrees (the way the game hands it on)
        Checks.registerWithArgument("ssr_mouse", arg -> {
            String[] p = arg.trim().split("\\s+");
            var player = Minecraft.getInstance().player;
            TurnLimiter.mouseTurn(player, Double.parseDouble(p[0]) / 0.15, Double.parseDouble(p[1]) / 0.15, player::turn);
            return Checks.result(true, describe() + ", angle " + AngleTracker.current());
        });
        // java angle_is <deg>: the swing angle the mouse movement gave, within 30 degrees
        Checks.registerWithArgument("angle_is", arg -> {
            double want = Double.parseDouble(arg.trim());
            double got = AngleTracker.current();
            return Checks.result(Math.abs(Mth.wrapDegrees(got - want)) <= 30, "angle " + got);
        });
        // java body_yaw <yaw> [tolerance]: the player's own yaw
        Checks.registerWithArgument("body_yaw", arg -> {
            String[] p = arg.trim().split("\\s+");
            float tol = p.length > 1 ? Float.parseFloat(p[1]) : 15f;
            float yaw = Minecraft.getInstance().player.getYRot();
            return Checks.result(Math.abs(Mth.wrapDegrees(yaw - Float.parseFloat(p[0]))) <= tol, describe());
        });
        // java ssr_crosshair <STATIC|DYNAMIC|...>: Shoulder Surfing's crosshair type (its config value, set for this run)
        Checks.registerWithArgument("ssr_crosshair", arg -> {
            try {
                Object config = com.github.exopandora.shouldersurfing.config.Config.CLIENT.getCrosshairConfig();
                java.lang.reflect.Field f = config.getClass().getDeclaredField("crosshairType");
                f.setAccessible(true);
                Object value = f.get(config);
                value.getClass().getMethod("set", Object.class).invoke(value,
                    com.github.exopandora.shouldersurfing.api.client.CrosshairType.valueOf(arg.trim()));
                return Checks.result(true, "crosshair " + com.github.exopandora.shouldersurfing.config.Config.CLIENT.getCrosshairConfig().getCrosshairType());
            } catch (ReflectiveOperationException e) {
                return Checks.result(false, e.toString());
            }
        });
        // java hud_at_crosshair <min offset px>: the combat HUD was last drawn where Shoulder Surfing draws its crosshair,
        // which is at least that far from the screen centre
        Checks.registerWithArgument("hud_at_crosshair", arg -> {
            var window = Minecraft.getInstance().getWindow();
            int w = window.getGuiScaledWidth(), h = window.getGuiScaledHeight();
            float ox, oy;
            try {
                Object renderer = IShoulderSurfing.getInstance().getCrosshairRenderer();
                java.lang.reflect.Field f = renderer.getClass().getDeclaredField("crosshairOffset");
                f.setAccessible(true);
                var v = (com.github.exopandora.shouldersurfing.api.math.Vec2f) f.get(renderer);
                boolean moved = v != null && IShoulderSurfing.getInstance().getCrosshairRenderer().isCrosshairDynamic();
                ox = moved ? v.x() : 0;
                oy = moved ? -v.y() : 0;
            } catch (ReflectiveOperationException e) {
                return Checks.result(false, e.toString());
            }
            int[] c = ol1v3.skirmish.client.CombatHud.lastCenter;
            int wantX = w / 2 + Math.round(ox), wantY = h / 2 + Math.round(oy);
            boolean there = Math.abs(c[0] - wantX) <= 1 && Math.abs(c[1] - wantY) <= 1;
            boolean far = Math.hypot(ox, oy) >= Double.parseDouble(arg.trim());
            return Checks.result(there && far, String.format(java.util.Locale.ROOT,
                "hud at %d,%d, crosshair at %d,%d (offset %.1f,%.1f, gui %dx%d)", c[0], c[1], wantX, wantY, ox, oy, w, h));
        });
        // java camera_yaw <yaw> [tolerance]
        Checks.registerWithArgument("camera_yaw", arg -> {
            String[] p = arg.trim().split("\\s+");
            float tol = p.length > 1 ? Float.parseFloat(p[1]) : 15f;
            float yaw = IShoulderSurfing.getInstance().getCamera().getYRot();
            return Checks.result(Math.abs(Mth.wrapDegrees(yaw - Float.parseFloat(p[0]))) <= tol, describe());
        });
    }

    private static String describe() {
        var cam = IShoulderSurfing.getInstance().getCamera();
        var player = Minecraft.getInstance().player;
        return "camera " + Math.round(cam.getYRot()) + "/" + Math.round(cam.getXRot()) + ", body " + Math.round(player.getYRot()) + "/" + Math.round(player.getXRot());
    }
}
