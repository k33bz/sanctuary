package com.k33bz.sanctuary.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.grave.Graves;

/**
 * Graveyard yard protection for buckets, which place their fluid without going through
 * {@code BlockItem.place} (see {@link BlockItemPlaceMixin}): lava and water poured into a yard made
 * stone that nobody could mine again. Same rule as for blocks: everyone, creative and ops included.
 * Scooping fluid up stays allowed.
 */
@Mixin(BucketItem.class)
public class BucketEmptyMixin {

    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;)Z",
            at = @At("HEAD"), cancellable = true)
    private void sanctuary$gateYardPour(LivingEntity user, Level level, BlockPos pos, BlockHitResult hit,
                                        CallbackInfoReturnable<Boolean> cir) {
        if (!(user instanceof ServerPlayer player) || !(level instanceof ServerLevel serverLevel)
                || Sanctuary.CONFIG == null || !Sanctuary.CONFIG.gravesEnabled) {
            return;
        }
        // Since 26.2 an empty bucket comes through here as well, before it scoops.
        if (((BucketItem) (Object) this).getContent() == Fluids.EMPTY) {
            return;
        }
        // The block below counts too: the region leaves out the flower on a grave so it can be picked,
        // but a fluid washes that flower away and would spread into the yard from there.
        String dim = level.dimension().identifier().toString();
        if (!Graves.isProtectedYardRegion(dim, pos) && !Graves.isProtectedYardRegion(dim, pos.below())) {
            return;
        }
        player.sendOverlayMessage(Component.literal("You cannot pour that in a consecrated graveyard."));
        // The client has already emptied its bucket and shows the fluid: send both back.
        player.containerMenu.sendAllDataToRemote();
        player.connection.send(new ClientboundBlockUpdatePacket(serverLevel, pos));
        cir.setReturnValue(false);
    }
}
