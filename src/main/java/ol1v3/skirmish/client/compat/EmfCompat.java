package ol1v3.skirmish.client.compat;

import ol1v3.skirmish.client.ThirdPersonAnimation;
import traben.entity_model_features.EMFAnimationApi;

/**
 * Entity Model Features (Fresh Animations): EMF runs a model's animation again as its parts are drawn, after the
 * combat pose was applied, and so wrote over every part it animates (a mob's kick leg, its drawn-back throwing arm).
 * Its own hook, called when that animation is done, puts the combat pose back on top. Only loaded when EMF is.
 */
public final class EmfCompat {
    private EmfCompat() {
    }

    public static void init() {
        try {
            EMFAnimationApi.registerAnimationHook(new EMFAnimationApi.EMFAnimationHook() {
                @Override
                public void onAnimationEnd(EMFAnimationApi.EMFAnimationHook.AnimationContext context, boolean cancelled) {
                    if (context.error() == null) ThirdPersonAnimation.reapply(context.animatingModelRoot());
                }
            });
        } catch (Exception e) {
            ol1v3.skirmish.Skirmish.LOG.warn("Could not hook into Entity Model Features' animations", e);
        }
    }
}
