package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class GhostTargetMixin {
    /** Mobs treat a ghost as something they cannot attack. */
    @Inject(method = "canTakeDamage", at = @At("HEAD"), cancellable = true)
    private void speedglitch$ignoreGhost(CallbackInfoReturnable<Boolean> cir) {
        if (SpearManager.isGhost((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }
}
