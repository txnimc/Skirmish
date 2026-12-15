package ol1v3.skirmish.client;

/** Added to living entities' render states by a mixin: the weapon pose to apply to their arms this frame. */
public interface PoseCarrier {
    WeaponPose skirmish$pose();

    void skirmish$setPose(WeaponPose pose, boolean twoHanded);

    boolean skirmish$twoHanded();
}
