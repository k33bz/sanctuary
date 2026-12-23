package com.k33bz.sanctuary.mixin;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.rift.RiftWorldgen;

/**
 * Gives the gathering world its own seed.
 *
 * <p>A datapack dimension has no seed of its own: {@code ServerLevel.getSeed()} returns the one world
 * seed for every dimension, and the chunk map reads it once, while the level is being constructed, to
 * build the noise state and the structure placement state. Answering with the stored rift seed here is
 * therefore enough to give the gathering world different terrain, ores and decoration, and it is also why
 * a new seed only takes effect at a server start (see {@link RiftWorldgen#applyPendingReseed}).
 *
 * <p>Every other dimension, and a store with no rift seed, falls through to vanilla after one comparison.
 */
@Mixin(ServerLevel.class)
public class ServerLevelSeedMixin {

    @Inject(method = "getSeed()J", at = @At("HEAD"), cancellable = true)
    private void sanctuary$riftSeed(CallbackInfoReturnable<Long> cir) {
        long seed = RiftWorldgen.seedOverride(Sanctuary.CONFIG, (ServerLevel) (Object) this);
        if (seed != 0L) {
            cir.setReturnValue(seed);
        }
    }
}
