package ol1v3.skirmish.mixin;

import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.ServerCombat;
import ol1v3.skirmish.combat.TurnCap;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives every living entity its combat state, ticks it, and applies two-handed weapons and dodge i-frames. */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin implements CombatHolder {
    @Unique
    private final CombatState skirmish$state = new CombatState();

    @Override
    public CombatState skirmish$combat() {
        return skirmish$state;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void skirmish$tick(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide()) {
            ol1v3.skirmish.combat.Mounted.tick(self, skirmish$state);
            skirmish$state.tick();
            ol1v3.skirmish.combat.Kicks.clientTick(skirmish$state);
            ol1v3.skirmish.throwing.Throws.clientTick(skirmish$state);
            TurnCap.step(self, skirmish$state);
        } else {
            ServerCombat.tick(self); // steps the aim itself, before tracing
        }
    }

    /** A two-handed weapon leaves no hand free: nothing in the off hand can be used (shields included). */
    @Inject(method = "startUsingItem", at = @At("HEAD"), cancellable = true)
    private void skirmish$twoHanded(InteractionHand hand, CallbackInfo ci) {
        if (hand != InteractionHand.OFF_HAND) return;
        LivingEntity self = (LivingEntity) (Object) this;
        WeaponClass main = WeaponClasses.of(self.level(), self.getMainHandItem());
        if (main != null && main.twoHanded()) ci.cancel();
    }

    /** A strike of the directional combat: the damage it does to its target is scaled by where and how it landed. */
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float skirmish$strike(float damage) {
        ol1v3.skirmish.combat.Strike strike = ol1v3.skirmish.combat.Strike.current();
        return strike != null && strike.target() == (Object) this ? damage * strike.multiplier() : damage;
    }

    /**
     * With the shield overhaul, a traced swing meets the shield in {@link ol1v3.skirmish.combat.Shields} (which knows
     * where it landed): vanilla's wide blocking leaves it alone. Anything else blocked costs stamina.
     */
    @Inject(method = "applyItemBlocking", at = @At("HEAD"), cancellable = true)
    private void skirmish$shieldStrike(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<java.util.Optional<Float>> cir) {
        // (a thrown weapon is blocked the vanilla way, like any projectile)
        if (ol1v3.skirmish.combat.Shields.enabled() && ol1v3.skirmish.combat.Strike.active() && !ol1v3.skirmish.combat.Strike.current().thrown()) {
            cir.setReturnValue(java.util.Optional.empty());
        }
    }

    @Inject(method = "applyItemBlocking", at = @At("RETURN"))
    private void skirmish$shieldDrain(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<java.util.Optional<Float>> cir) {
        java.util.Optional<Float> blocked = cir.getReturnValue();
        if (blocked != null && blocked.isPresent()) ol1v3.skirmish.combat.Shields.blockedOther((LivingEntity) (Object) this, blocked.get());
    }

    /** Dodging: melee hits (dealt directly by a living attacker) miss for a few ticks. */
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void skirmish$dodge(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if (skirmish$state.iframes > 0 && source.isDirect() && source.getEntity() instanceof LivingEntity) cir.setReturnValue(false);
    }
}
