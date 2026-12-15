package ol1v3.skirmish.mixin.client;

import ol1v3.skirmish.client.ClientCombat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The scroll wheel stabs while a weapon is held (no screen open); the number keys still pick hotbar slots. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void skirmish$stab(long handle, double xoffset, double yoffset, CallbackInfo ci) {
        if (handle == 0L || handle != minecraft.getWindow().handle()) return;
        if (minecraft.gui.overlay() != null || minecraft.gui.screen() != null || minecraft.player == null) return;
        if (ClientCombat.onScroll(minecraft, yoffset != 0 ? yoffset : xoffset)) ci.cancel();
    }
}
