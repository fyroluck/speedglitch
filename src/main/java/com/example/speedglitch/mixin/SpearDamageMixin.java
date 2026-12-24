package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public class SpearDamageMixin {
    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true)
    private float speedglitch$spearBonus(float amount, ServerWorld world, DamageSource source) {
        // Direct melee hits only: the player is both the attacker and the thing that touched.
        if (amount > 0 && source.getAttacker() instanceof ServerPlayerEntity player
                && source.getSource() == player
                && SpearManager.isPhantomSpear(player.getMainHandStack())) {
            return amount + SpearManager.bonusDamage(player, (LivingEntity) (Object) this);
        }
        return amount;
    }
}
