package com.k33bz.sanctuary.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.k33bz.sanctuary.FeralEgg;
import com.k33bz.sanctuary.Sanctuary;

/**
 * Feral Egg hatches. The chick is stamped where vanilla hatches it: looking for an egg near any fresh
 * baby instead let one egg held in flight brand every calf and lamb born beside it.
 */
@Mixin(ThrownEgg.class)
public class ThrownEggHatchMixin {

    @ModifyArg(
            method = "onHit(Lnet/minecraft/world/phys/HitResult;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z")
    )
    private Entity sanctuary$feralHatch(Entity chick) {
        if (chick instanceof Chicken chicken && chicken.level() instanceof ServerLevel level) {
            FeralEgg.onHatch((ThrownEgg) (Object) this, chicken, level, Sanctuary.CONFIG);
        }
        return chick;
    }
}
