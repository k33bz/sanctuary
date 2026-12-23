package com.k33bz.sanctuary.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WitherSkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.rift.RiftWorldgen;

/**
 * The gathering world refuses every hostile at the gate, but vanilla clears the skulls and soul sand
 * before it adds the Wither, so building one there only ate the blocks. {@link BlockItemPlaceMixin}
 * tells a player who places a skull; this covers dispensers, which do not go through an item placement.
 */
@Mixin(WitherSkullBlock.class)
public class WitherSkullMixin {

    @Inject(
            method = "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SkullBlockEntity;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void sanctuary$noWitherInGatheringWorld(Level level, BlockPos pos, SkullBlockEntity skull,
                                                           CallbackInfo ci) {
        if (RiftWorldgen.isGathering(Sanctuary.CONFIG, level.dimension())) {
            ci.cancel();
        }
    }
}
