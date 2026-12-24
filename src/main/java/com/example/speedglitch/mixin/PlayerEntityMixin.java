package com.example.speedglitch.mixin;

import com.example.speedglitch.MomentumManager;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntity.class)
public class PlayerEntityMixin {
    @Inject(method = "handleFallDamage", at = @At("HEAD"), cancellable = true)
    private void speedglitch$noFall(double fallDistance, float damagePerDistance, DamageSource source,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (MomentumManager.hasNoFall((PlayerEntity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
