package com.k33bz.sanctuary.mixin;

import com.k33bz.sanctuary.XpPassThrough;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * XP orbs pass through the blocks listed in {@code xpPassThrough} (hoppers and glass as shipped)
 * as if they were air. An orb that lands in a hopper's bowl sits there, and glass keeps it from a
 * player on the other side.
 *
 * <p>Every entity collision asks a block state for its shape with the asker in the context. For
 * an orb and a listed block the answer is "nothing"; every other asker, and the shape the game
 * caches per state (asked for without an entity), get the usual one. This runs for each block any
 * entity touches, so the orb test comes first and is two type checks.
 * {@link ExperienceOrbMixin} is the other half.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateCollisionMixin {

    @Shadow
    public abstract Block getBlock();

    @ModifyReturnValue(
            method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN")
    )
    private VoxelShape sanctuary$orbsPassThrough(VoxelShape shape, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext asker && asker.getEntity() instanceof ExperienceOrb
                && XpPassThrough.passes(this.getBlock())) {
            return Shapes.empty();
        }
        return shape;
    }
}
