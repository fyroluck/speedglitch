package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class BodySaveMixin {
    /** Ghost bodies are never written to disk, so a crash cannot leave one behind. */
    @Inject(method = "shouldSave", at = @At("HEAD"), cancellable = true)
    private void speedglitch$skipBody(CallbackInfoReturnable<Boolean> cir) {
        if (SpearManager.hasBodyTag((Entity) (Object) this)) cir.setReturnValue(false);
    }
}