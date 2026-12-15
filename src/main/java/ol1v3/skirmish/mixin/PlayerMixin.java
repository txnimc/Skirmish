package ol1v3.skirmish.mixin;

import ol1v3.skirmish.combat.SkirmishAttack;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla's attack, inside the directional combat: weapons with a weapon class only hit through the swing (a plain
 * attack packet does nothing), and the swing's hits have full strength, their damage multiplier and no sweep.
 */
@Mixin(Player.class)
abstract class PlayerMixin extends net.minecraft.world.entity.LivingEntity {
    protected PlayerMixin(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.LivingEntity> type, net.minecraft.world.level.Level level) {
        super(type, level);
    }

    /** The weapon comes up in a fixed few ticks after a swap, not over vanilla's attack cooldown (which this mod replaces). */
    @Inject(method = "getItemSwapScale", at = @At("HEAD"), cancellable = true)
    private void skirmish$quickSwap(float a, CallbackInfoReturnable<Float> cir) {
        if (WeaponClasses.of(level(), getMainHandItem()) != null) cir.setReturnValue(Math.clamp((itemSwapTicker + a) / 8f, 0f, 1f));
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void skirmish$onlySwings(Entity target, CallbackInfo ci) {
        if (SkirmishAttack.active()) return;
        Player self = (Player) (Object) this;
        if (self instanceof ServerPlayer player && Network.hasMod(player) && WeaponClasses.of(self.level(), self.getMainHandItem()) != null) {
            ci.cancel();
        }
    }

    @Inject(method = "getAttackStrengthScale", at = @At("HEAD"), cancellable = true)
    private void skirmish$fullStrength(float a, CallbackInfoReturnable<Float> cir) {
        if (SkirmishAttack.active()) cir.setReturnValue(1f);
    }

    @Inject(method = "isSweepAttack", at = @At("HEAD"), cancellable = true)
    private void skirmish$noSweep(boolean fullStrength, boolean critical, boolean knockback, CallbackInfoReturnable<Boolean> cir) {
        if (SkirmishAttack.active()) cir.setReturnValue(false);
    }

    @ModifyArg(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 1)
    private float skirmish$damage(float damage) {
        return SkirmishAttack.active() ? damage * SkirmishAttack.multiplier() : damage;
    }
}
