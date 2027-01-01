package com.k33bz.sanctuary.mixin;

import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.k33bz.sanctuary.XpBottles;

/**
 * A charged bottle pays out what it holds. Vanilla rolls 3-11 points in {@code onHit} and hands them
 * to {@code ExperienceOrb.awardWithDirection} (one call for a block hit, one for an entity hit); the
 * amount is swapped there, so a bottle thrown by a player and one fired by a dispenser behave alike.
 * A plain bottle keeps vanilla's roll.
 */
@Mixin(ThrownExperienceBottle.class)
public class ThrownXpBottleMixin {

    @ModifyArg(
            method = "onHit(Lnet/minecraft/world/phys/HitResult;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/ExperienceOrb;awardWithDirection("
                            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;"
                            + "Lnet/minecraft/world/phys/Vec3;I)V"),
            index = 3
    )
    private int sanctuary$storedXp(int vanillaAmount) {
        return XpBottles.releaseAmount(((ThrownExperienceBottle) (Object) this).getItem(), vanillaAmount);
    }
}
