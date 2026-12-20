package com.k33bz.sanctuary.mixin;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.rift.RiftWorldgen;

/**
 * Keeps structures out of the gathering world: no ruined portals, strongholds, villages, swamp huts,
 * trail ruins, trial chambers, ancient cities. Nothing generates unless {@code riftAllowedStructures} names it.
 *
 * <p>{@code StructureSet.tryGenerateStructure} is the right seam because it is handed BOTH the candidate
 * structure and the dimension the chunk belongs to, so the decision is exact and strictly per-dimension: the
 * home world generates exactly what it always did. It also sits below the structure-set machinery, so
 * datapack structures (Terralith and friends) are covered without naming them. Up to Minecraft 26.3 this
 * method lived on {@code ChunkGenerator} and returned a boolean; 26.4 moved it here, made it static and has
 * it return the {@code StructureStart}.
 *
 * <p>Returning null is the same answer vanilla gives when a structure loses its placement roll
 * ({@code Structure.generate} returns null and {@code tryGenerateStartInChunk} moves on to the next
 * candidate), so nothing downstream has to be taught about the refusal. Chunks already generated keep what
 * they have; the weekly reset regenerates them clean.
 */
@Mixin(StructureSet.class)
public class StructureSetSuppressMixin {

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private static void sanctuary$suppressStructure(Holder<Structure> structure,
                                                    ChunkGenerator generator,
                                                    HolderGetter.Provider lookups,
                                                    RandomState randomState,
                                                    StructureTemplateManager templateManager,
                                                    long seed,
                                                    ChunkPos chunkPos,
                                                    LevelHeightAccessor heightAccessor,
                                                    ResourceKey<Level> dimension,
                                                    Climate.Sampler sampler,
                                                    CallbackInfoReturnable<StructureStart> cir) {
        if (RiftWorldgen.suppressStructure(Sanctuary.CONFIG, dimension, structure)) {
            cir.setReturnValue(null);
        }
    }
}
