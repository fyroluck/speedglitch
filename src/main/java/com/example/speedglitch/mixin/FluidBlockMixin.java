package com.example.speedglitch.mixin;

import com.example.speedglitch.MomentumManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.EntityShapeContext;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FluidBlock.class)
public class FluidBlockMixin {
    // Just above the still-water surface (8/9), so the player never counts as "in water".
    @Unique
    private static final VoxelShape speedglitch$SURFACE = VoxelShapes.cuboid(0, 0, 0, 1, 0.9, 1);

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void speedglitch$solidWater(BlockState state, BlockView world, BlockPos pos,
                                        ShapeContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (!(context instanceof EntityShapeContext entityContext)
                || !(entityContext.getEntity() instanceof PlayerEntity player)
                || !MomentumManager.isWaterRunning(player)
                || context.isDescending()) { // sneak to dive
            return;
        }
        FluidState fluid = state.getFluidState();
        if (fluid.isIn(FluidTags.WATER) && fluid.isStill()
                && !world.getFluidState(pos.up()).isIn(FluidTags.WATER)
                && context.isAbove(speedglitch$SURFACE, pos, false)) {
            cir.setReturnValue(speedglitch$SURFACE);
        }
    }
}
