package com.k33bz.sanctuary.mixin;

import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.SanctuaryConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/**
 * An XP orb passes through a hopper as if it were air ({@code xpThroughHoppersEnabled}). An orb
 * that lands in a hopper's bowl sits there: hoppers take items only, and the rim stops the orb
 * from reaching a player beside it.
 *
 * <p>{@code HopperBlock} has no {@code getCollisionShape} of its own, so this adds one: nothing to
 * collide with when the asker is an orb, the hopper's usual shape for everything else. The shape
 * the game caches per block state is asked for without an entity and stays the usual one.
 * {@link ExperienceOrbMixin} is the other half.
 */
@Mixin(HopperBlock.class)
public abstract class HopperBlockMixin extends BaseEntityBlock {

    private HopperBlockMixin(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext asker && asker.getEntity() instanceof ExperienceOrb) {
            SanctuaryConfig cfg = Sanctuary.CONFIG;
            if (cfg != null && cfg.xpThroughHoppersEnabled) return Shapes.empty();
        }
        return super.getCollisionShape(state, level, pos, context);
    }
}
