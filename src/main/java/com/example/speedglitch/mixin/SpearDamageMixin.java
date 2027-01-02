package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class SpearDamageMixin {
    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true)
    private float speedglitch$spearBonus(float amount, ServerWorld world, DamageSource source) {
        // Direct hits made while holding right-click (the charge).
        ServerPlayerEntity player = speedglitch$charger(source);
        return amount > 0 && player != null ? amount + SpearManager.chargeBonus(player) : amount;
    }

    @Inject(method = "damage", at = @At("RETURN"))
    private void speedglitch$spearHit(ServerWorld world, DamageSource source, float amount,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        ServerPlayerEntity player = speedglitch$charger(source);
        if (player != null) SpearManager.onChargeHit(player);
    }

    @Unique
    private ServerPlayerEntity speedglitch$charger(DamageSource source) {
        ServerPlayerEntity player = SpearManager.directAttacker(source);
        return player != null && player.isUsingItem() && !SpearManager.isBody((LivingEntity) (Object) this)
                && SpearManager.isPhantomSpear(player.getActiveItem()) ? player : null;
    }
}
