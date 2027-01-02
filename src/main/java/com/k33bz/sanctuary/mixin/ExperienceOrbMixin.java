package com.k33bz.sanctuary.mixin;

import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.SanctuaryConfig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The second half of orbs passing through hoppers ({@link HopperBlockMixin} is the first).
 *
 * <p>Before it moves, an orb asks twice whether its box is clear of blocks. Overlapping one, it
 * gets no gravity and is shoved out sideways or up. Both questions are asked without an entity, so
 * the hopper answers with its usual shape and an orb inside one would hang there. When vanilla
 * says "not clear", the question is asked again for the orb itself, which a hopper lets through.
 * Vanilla's "clear" is never turned into "blocked".
 */
@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbMixin {

    @WrapOperation(
            method = "tick()V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/phys/AABB;)Z"),
            require = 2
    )
    private boolean sanctuary$hoppersAreAir(Level level, AABB box, Operation<Boolean> vanilla) {
        if (vanilla.call(level, box)) return true;
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        return cfg != null && cfg.xpThroughHoppersEnabled && level.noCollision((Entity) (Object) this, box);
    }
}
