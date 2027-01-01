package com.k33bz.sanctuary;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Charged Bottles o' Enchanting: a bottle that holds an exact number of XP points and gives exactly
 * that back when it breaks.
 *
 * <p>Filled by sneak-using an enchanting table: a glass bottle becomes a charged bottle holding
 * everything the player has (up to {@code xpBottleMaxPoints}), and a charged bottle is topped up the
 * same way. Released by throwing it, from a hand or a dispenser: {@code ThrownXpBottleMixin} swaps
 * vanilla's 3-11 roll for the stored points, so the XP comes back as ordinary orbs.
 *
 * <p>A charged bottle is an ordinary {@code experience_bottle} with a custom-data tag, so vanilla
 * clients need nothing. Identity rests on that tag alone: the name and lore are decoration, and an
 * anvil rename changes nothing.
 */
public final class XpBottles {

    /** XP points a plain bottle costs at the table: the trade that was always there. */
    public static final int PLAIN_COST = 12;

    /** Custom-data key holding the stored XP points. */
    static final String KEY = "sanctuary_xp";

    /**
     * Ticks after a sneak-use of the table in which that player cannot throw a bottle. A vanilla
     * client predicts a sneak-use as "the block ignored it" and sends a plain use-item right behind
     * it, which would throw the bottle that was just filled.
     */
    private static final int THROW_GUARD_TICKS = 5;

    private static final Map<UUID, Integer> SNEAK_USED_AT = new HashMap<>();

    private XpBottles() {
    }

    /** XP points the stack holds: 0 for a plain bottle and for anything that is not a bottle. */
    public static int stored(ItemStack stack) {
        if (!stack.is(Items.EXPERIENCE_BOTTLE)) {
            return 0;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : Math.max(0, data.copyTag().getIntOr(KEY, 0));
    }

    public static boolean isCharged(ItemStack stack) {
        return stored(stack) > 0;
    }

    /** A new charged bottle holding {@code points}. */
    public static ItemStack create(int points) {
        ItemStack bottle = new ItemStack(Items.EXPERIENCE_BOTTLE);
        write(bottle, points);
        return bottle;
    }

    /** Set what a bottle holds and redraw its name and lore to match. */
    static void write(ItemStack bottle, int points) {
        CustomData.update(DataComponents.CUSTOM_DATA, bottle, tag -> tag.putInt(KEY, points));
        // Unstackable: two bottles rarely hold the same amount, and a stack of 64 full ones in a
        // single slot would be 64 x 100 levels.
        bottle.set(DataComponents.MAX_STACK_SIZE, 1);
        bottle.set(DataComponents.ITEM_NAME, Component.literal("Charged Bottle o' Enchanting"));
        bottle.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal(String.format(Locale.ROOT, "Holds %,d XP", points))
                        .withStyle(style -> style.withColor(ChatFormatting.GREEN).withItalic(false)),
                Component.literal("Level " + SurvivalLogic.levelForXpPoints(points) + " from nothing")
                        .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false)),
                Component.literal("Throw to release")
                        .withStyle(style -> style.withColor(ChatFormatting.DARK_GRAY).withItalic(false)))));
    }

    /** What a breaking bottle pays out: its stored points when charged, else vanilla's own roll. */
    public static int releaseAmount(ItemStack thrown, int vanillaAmount) {
        int stored = stored(thrown);
        return stored > 0 ? stored : vanillaAmount;
    }

    /**
     * Sneak-use of an enchanting table with {@code held} in the main hand.
     *
     * @return true when this was a charge gesture and is now dealt with, even if nothing moved (a full
     *         bottle, an empty bar); false to let the plain 12-point trade or vanilla carry on
     */
    static boolean sneakUseTable(ServerPlayer sp, ItemStack held, SanctuaryConfig cfg) {
        int cap = cfg.xpBottleMaxPoints;
        if (cap < PLAIN_COST) {
            return false; // a cap below one plain bottle is charging switched off
        }
        boolean glass = held.is(Items.GLASS_BOTTLE);
        int before = glass ? 0 : stored(held);
        if (!glass && (before <= 0 || held.getCount() != 1)) {
            return false;
        }
        long has = SurvivalLogic.heldXpPoints(sp.experienceLevel, sp.experienceProgress);
        if (glass && has < PLAIN_COST) {
            return false; // same floor as the plain trade: nothing to bottle yet
        }
        // From here the gesture is ours whatever happens, so the client's follow-up throw is refused.
        SNEAK_USED_AT.put(sp.getUUID(), sp.level().getServer().getTickCount());
        int deposit = SurvivalLogic.bottleDeposit(has, before, cap);
        if (deposit <= 0) {
            sp.sendOverlayMessage(Component.literal(before >= cap
                            ? "This bottle is full."
                            : "You have no XP to add.")
                    .withStyle(ChatFormatting.GRAY));
            return true;
        }
        sp.giveExperiencePoints(-deposit);
        int after = before + deposit;
        if (glass) {
            held.shrink(1);
            ItemStack bottle = create(after);
            if (!sp.getInventory().add(bottle)) {
                sp.drop(bottle, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
        } else {
            write(held, after);
        }
        sp.level().playSound(null, sp.blockPosition(), SoundEvents.BOTTLE_FILL_DRAGONBREATH,
                SoundSource.PLAYERS, 1.0f, 0.9f);
        sp.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                        "Bottled %,d XP. The bottle holds %,d of %,d.", deposit, after, cap))
                .withStyle(ChatFormatting.GREEN));
        return true;
    }

    /**
     * Refuse a bottle throw that arrives right behind a sneak-use of the table (see
     * {@link #THROW_GUARD_TICKS}). The client already drew the throw, so its inventory is re-sent.
     */
    static InteractionResult guardThrow(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        Integer at = SNEAK_USED_AT.get(sp.getUUID());
        if (at == null) {
            return InteractionResult.PASS;
        }
        int now = sp.level().getServer().getTickCount();
        if (now < at || now - at > THROW_GUARD_TICKS) {
            SNEAK_USED_AT.remove(sp.getUUID());
            return InteractionResult.PASS;
        }
        if (!sp.getItemInHand(hand).is(Items.EXPERIENCE_BOTTLE)) {
            return InteractionResult.PASS;
        }
        sp.inventoryMenu.sendAllDataToRemote();
        return InteractionResult.FAIL;
    }
}
