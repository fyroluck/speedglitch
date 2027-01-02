package com.example.speedglitch.mixin;

import com.example.speedglitch.SpearManager;
import net.minecraft.entity.EntityPosition;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(ServerPlayNetworkHandler.class)
public class TeleportMixin {
    @Shadow
    public ServerPlayerEntity player;

    @Inject(method = "requestTeleport(Lnet/minecraft/entity/EntityPosition;Ljava/util/Set;)V", at = @At("RETURN"))
    private void speedglitch$teleported(EntityPosition pos, Set<PositionFlag> flags, CallbackInfo ci) {
        SpearManager.onTeleport(player);
    }
}