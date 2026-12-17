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

    /** The off-hand slot greyed while a two-handed weapon takes both hands. */
    @org.spongepowered.asm.mixin.injection.Inject(method = "extractItemHotbar", at = @At("TAIL"))
    private void skirmish$offhandLocked(net.minecraft.client.gui.GuiGraphicsExtractor graphics, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (!(mc.getCameraEntity() instanceof net.minecraft.world.entity.player.Player player) || player.getOffhandItem().isEmpty()
            || !ol1v3.skirmish.combat.TwoHanded.locksOffhand(player)) return;
        int center = graphics.guiWidth() / 2, y = graphics.guiHeight() - 19;
        int x = player.getMainArm().getOpposite() == net.minecraft.world.entity.HumanoidArm.LEFT ? center - 91 - 26 : center + 91 + 10;
        graphics.fill(x, y, x + 16, y + 16, 0xB0303030);
    }

    @Redirect(method = "extractCrosshair",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getCurrentItemAttackStrengthDelay()F"))
    private float skirmish$attackDelay(LocalPlayer player) {
        if (SkirmishConfig.client().hideAttackIndicator.get() && ClientCombat.heldWeapon(player) != null) return 0f;
        return player.getCurrentItemAttackStrengthDelay();
    }
}
