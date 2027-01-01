package com.k33bz.sanctuary.mixin;

import com.k33bz.sanctuary.GuideMail;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guide mail's level milestones are remembered at the moment a level is reached. A look every few
 * seconds is not enough: XP healing, an enchant or a bottle can take the level away again within the
 * second (a player arriving at exactly level 10 is back at 9 before the next look). Every level-up
 * passes through one of these two methods: orbs and {@code /xp add} through
 * {@code giveExperienceLevels}, {@code /xp set} and soul retention through {@code setExperienceLevels}.
 */
@Mixin(ServerPlayer.class)
public class PlayerLevelMixin {

    @Inject(method = "giveExperienceLevels(I)V", at = @At("TAIL"))
    private void sanctuary$levelsGiven(int levels, CallbackInfo ci) {
        GuideMail.onLevel((ServerPlayer) (Object) this);
    }

    @Inject(method = "setExperienceLevels(I)V", at = @At("TAIL"))
    private void sanctuary$levelsSet(int levels, CallbackInfo ci) {
        GuideMail.onLevel((ServerPlayer) (Object) this);
    }
}
