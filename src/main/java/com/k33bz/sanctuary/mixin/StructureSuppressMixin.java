package com.k33bz.sanctuary.mixin;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.rift.RiftWorldgen;

/**
 * The search half of keeping structures out of the gathering world; the generation half is
 * {@link StructureSetSuppressMixin} (Minecraft 26.4 moved per-structure generation out of
 * {@code ChunkGenerator} into {@code StructureSet}).
 *
 * <p>This injection is not an optimisation, it is a hang fix. Suppressing generation leaves
 * {@code findNearestMapStructure} scanning outward on the SERVER THREAD for something that can never be
 * there, which burns the whole search radius and trips the watchdog; {@code /locate}, an eye of ender, an
 * explorer map and the dolphin treasure goal all reach it. Answering "not found" up front is both correct
 * and instant.
 */
@Mixin(ChunkGenerator.class)
public class StructureSuppressMixin {

    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void sanctuary$refuseStructureSearch(ServerLevel level, HolderSet<Structure> targets, BlockPos from,
                                                 int searchRadius, boolean skipKnownStructures,
                                                 CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        if (RiftWorldgen.suppressStructureSearch(Sanctuary.CONFIG, level, targets)) {
            cir.setReturnValue(null); // vanilla's own "nothing found" signal; every caller handles it.
        }
    }
}
