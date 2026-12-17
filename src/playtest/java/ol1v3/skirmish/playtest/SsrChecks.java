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
