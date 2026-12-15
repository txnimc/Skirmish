package ol1v3.skirmish.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Supplier;
import ol1v3.skirmish.client.ItemAim;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets {@link ItemAim} move a held weapon once its display transform is applied. */
@Mixin(targets = "net.minecraft.client.renderer.item.ItemStackRenderState$LayerRenderState")
abstract class ItemLayerMixin {
    @Shadow
    private Supplier<Vector3fc[]> extents;
    @Shadow
    private ItemQuads quads;

    @Inject(method = "applyTransform", at = @At("TAIL"))
    private void skirmish$aim(PoseStack.Pose localPose, CallbackInfo ci) {
        if (ItemAim.active()) ItemAim.correct(localPose, extents.get(), !quads.isEmpty());
    }

    @ModifyArg(method = "submit", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitItem(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;III[ILnet/minecraft/client/resources/model/geometry/ItemQuads;Lnet/minecraft/client/renderer/item/ItemStackRenderState$FoilType;)V"),
        index = 6)
    private ItemQuads skirmish$stretch(ItemQuads quads) {
        return ItemAim.active() ? ItemAim.quads(quads) : quads;
    }
}
