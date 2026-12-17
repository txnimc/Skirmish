package ol1v3.skirmish.mixin;

import ol1v3.skirmish.combat.Strike;
import ol1v3.skirmish.network.Network;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla's attack, inside the directional combat: weapons with a weapon class only hit through the swing (a plain
 * attack packet does nothing), and the swing's hits have full strength and no sweep (their damage is scaled in
 * LivingEntityMixin, where every strike's is).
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
        if (Strike.active()) return;
        Player self = (Player) (Object) this;
        if (self instanceof ServerPlayer player && Network.hasMod(player) && WeaponClasses.of(self.level(), self.getMainHandItem()) != null) {
            ci.cancel();
        }
    }

    @Inject(method = "getAttackStrengthScale", at = @At("HEAD"), cancellable = true)
    private void skirmish$fullStrength(float a, CallbackInfoReturnable<Float> cir) {
        if (Strike.active()) cir.setReturnValue(1f);
    }

    /** The two-handed lock: nothing in the off hand is used on an entity (a lead, a name tag, food for an animal). */
    @Inject(method = "interactOn", at = @At("HEAD"), cancellable = true)
    private void skirmish$twoHandedInteract(net.minecraft.world.entity.Entity entity, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.Vec3 location,
                                            CallbackInfoReturnable<net.minecraft.world.InteractionResult> cir) {
        if (ol1v3.skirmish.combat.TwoHanded.refuses((net.minecraft.world.entity.player.Player) (Object) this, hand)) {
            cir.setReturnValue(net.minecraft.world.InteractionResult.PASS);
        }
    }

    @Inject(method = "isSweepAttack", at = @At("HEAD"), cancellable = true)
    private void skirmish$noSweep(boolean fullStrength, boolean critical, boolean knockback, CallbackInfoReturnable<Boolean> cir) {
        if (Strike.active()) cir.setReturnValue(false);
    }
}
