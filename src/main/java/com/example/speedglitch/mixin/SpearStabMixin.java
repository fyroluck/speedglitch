package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PiercingWeaponComponent.class)
public class SpearStabMixin {
    @Inject(method = "stab", at = @At("HEAD"))
    private void speedglitch$dash(LivingEntity attacker, EquipmentSlot slot, CallbackInfo ci) {
        if (attacker instanceof ServerPlayerEntity player
                && SpearManager.isPhantomSpear(player.getEquippedStack(slot))) {
            SpearManager.onStab(player);
        }
    }
}
