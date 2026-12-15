package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ClientCombat;
import ol1v3.skirmish.config.SkirmishConfig;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Vanilla's attack cooldown indicator means nothing for weapons with a weapon class: hidden while one is held. */
@Mixin(Hud.class)
abstract class HudMixin {
    @Redirect(method = {"extractCrosshair", "extractItemHotbar"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
    private float skirmish$attackStrength(LocalPlayer player, float a) {
        if (SkirmishConfig.client().hideAttackIndicator.get() && ClientCombat.heldWeapon(player) != null) return 1f;
        return player.getAttackStrengthScale(a);
    }

    @Redirect(method = "extractCrosshair",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getCurrentItemAttackStrengthDelay()F"))
    private float skirmish$attackDelay(LocalPlayer player) {
        if (SkirmishConfig.client().hideAttackIndicator.get() && ClientCombat.heldWeapon(player) != null) return 0f;
        return player.getCurrentItemAttackStrengthDelay();
    }
}
