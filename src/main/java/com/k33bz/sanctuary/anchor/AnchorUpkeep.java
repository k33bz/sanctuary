package com.k33bz.sanctuary.anchor;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.SanctuaryConfig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Protection decay for player-raised sanctuaries: an anchor burns fuel (real hours of server
 * time), extended by feeding the crystal emeralds (right-click; sneak to feed the whole stack;
 * emerald blocks are worth 9). A dry anchor goes DORMANT — it stays placed and keeps its
 * crystal, but grants no safety and loses its Flan claim until refueled. Exempt (admin) anchors
 * never decay.
 */
public final class AnchorUpkeep {
    private AnchorUpkeep() {
    }

    /**
     * Last known active-state per anchor (keyed by anchor id), for transition detection. Keyed by id
     * and not by position: a crystal broken and re-placed on the same block is a NEW anchor and must
     * go through "became active" again, or it gets no Flan claim and no spinning shell.
     */
    private static final Map<String, Boolean> LAST_ACTIVE = new HashMap<>();
    /**
     * Anchors (by id) whose spinning shell does not match their state yet. The shell is an entity:
     * in an unloaded chunk {@code kill} finds nothing while {@code summon} still adds one, which
     * stacked another shell on every far-away anchor at each restart. So it waits for the chunk.
     */
    private static final Set<String> SHELL_DUE = new HashSet<>();

    public static void register() {
        UseBlockCallback.EVENT.register(AnchorUpkeep::onUseBlock);
    }

    // --- feeding ---

    private static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        BlockPos pos = hit.getBlockPos();
        if (!(level.getBlockState(pos).getBlock() instanceof AbstractSkullBlock)) {
            return InteractionResult.PASS;
        }
        AnchorState.PlacedAnchor anchor = AnchorState.get().anchorAt(level, pos);
        if (anchor == null) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (fuelWorth(held) <= 0.0) {
            // Not fuel (empty hand, tools, whatever): open the sanctuary menu instead.
            if (Sanctuary.CONFIG != null && Sanctuary.CONFIG.anchorDialogMenu) {
                AnchorDialog.open(sp, pos.immutable(), anchor);
            } else {
                AnchorMenu.open(sp, pos.immutable(), anchor);
            }
            return InteractionResult.SUCCESS;
        }
        // Fuel in hand: quick top-up without the menu. One item per click, stack while sneaking.
        feed(sp, pos, anchor, held, player.isShiftKeyDown() ? held.getCount() : 1);
        return InteractionResult.SUCCESS;
    }

    /** Hours one item of this stack is worth (0 = not fuel). */
    static double fuelWorth(ItemStack stack) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (stack.is(Items.DRAGON_EGG)) {
            return cfg == null ? 168.0 : cfg.anchorHoursPerEgg;
        }
        if (stack.is(Items.EMERALD)) {
            return cfg == null ? 2.5 : cfg.anchorHoursPerEmerald;
        }
        if (stack.is(Items.EMERALD_BLOCK)) {
            return cfg == null ? 24.0 : cfg.anchorHoursPerEmeraldBlock;
        }
        return 0.0;
    }

    /**
     * Feed up to {@code count} items from {@code stack} into the anchor. Shared by the direct
     * right-click path and the furnace menu. Handles the dormant-needs-an-egg rule, the bank cap,
     * consumption, effects, and the status readout.
     */
    public static void feed(ServerPlayer player, BlockPos pos, AnchorState.PlacedAnchor anchor,
                            ItemStack stack, int count) {
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // An open menu can outlive its crystal: take no fuel for a sanctuary that has ended.
        if (AnchorState.get().byId(anchor.id) != anchor) {
            player.sendOverlayMessage(Component.literal("This sanctuary is gone.").withStyle(ChatFormatting.RED));
            return;
        }
        long now = level.getGameTime();
        double worth = fuelWorth(stack);
        if (worth <= 0.0 || cfg == null || !anchor.needsFuel()) {
            player.sendOverlayMessage(status(anchor, now));
            return;
        }
        // A dormant anchor's flame is out — emeralds can't relight it. Only a dragon egg can.
        if (!anchor.isActive(now) && !stack.is(Items.DRAGON_EGG)) {
            player.sendOverlayMessage(Component
                    .literal("The sanctuary is dormant — only a dragon egg can rekindle it.")
                    .withStyle(ChatFormatting.DARK_RED));
            return;
        }
        count = Math.max(1, Math.min(count, stack.getCount()));
        long base = AnchorFuel.baseTick(anchor.expiry, now);
        long fed = AnchorFuel.fedExpiry(anchor.expiry, now, worth, count, cfg.anchorMaxFuelHours);
        if (fed <= base) {
            player.sendOverlayMessage(Component.literal("The sanctuary can hold no more power.")
                    .withStyle(ChatFormatting.YELLOW));
            return;
        }
        int accepted = AnchorFuel.acceptedItems(fed, base, worth, count);
        anchor.expiry = fed;
        AnchorState.get().save();
        stack.shrink(accepted);

        run(level.getServer(), String.format(Locale.ROOT,
                "playsound minecraft:block.amethyst_block.chime block @a %.1f %.1f %.1f 1 0.7",
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
        run(level.getServer(), String.format(Locale.ROOT,
                "particle minecraft:happy_villager %.1f %.1f %.1f 0.3 0.3 0.3 0.01 8",
                pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5));
        player.sendOverlayMessage(status(anchor, now));
    }

    /**
     * Tell a player whose crystal did not start with a fresh one's fuel, because it carries on where
     * their last removed one stopped ({@link AnchorRules#startTicks}). In chat, not the actionbar:
     * the zone message of the new sanctuary would replace it at once.
     */
    public static void announceStart(ServerPlayer player, long startTicks, double freshHours) {
        if (startTicks <= 0L) {
            player.sendSystemMessage(Component.literal("This crystal has no power left. The sanctuary is dormant"
                    + " until you feed it a dragon egg.").withStyle(ChatFormatting.DARK_RED));
        } else if (startTicks < AnchorRules.startTicks(null, freshHours)) {
            player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "This crystal kept the power it had left: %.1f hours.",
                    startTicks / AnchorFuel.TICKS_PER_HOUR)).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static Component status(AnchorState.PlacedAnchor anchor, long now) {
        String[] t = remaining(anchor, now);
        return Component.literal("Sanctuary ")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("(" + t[0] + ")").withStyle(ChatFormatting.valueOf(t[1])));
    }

    /**
     * Fuzzy remaining time + color name. Fuzzy buckets above a day; under 24h it goes exact and
     * heats up toward expiry: yellow (12–24h) → gold (6–12h) → red (<6h).
     */
    public static String[] remaining(AnchorState.PlacedAnchor a, long now) {
        if (!a.needsFuel()) {
            return new String[]{"eternal", "LIGHT_PURPLE"};
        }
        double h = a.hoursLeft(now);
        if (h <= 0.0) {
            return new String[]{"dormant — needs a dragon egg", "DARK_RED"};
        }
        if (h > 24 * 365) {
            return new String[]{"> 1 year remaining", "GREEN"};
        }
        if (h > 24 * 30) {
            return new String[]{"> 30 days remaining", "GREEN"};
        }
        if (h > 24 * 7) {
            return new String[]{"> 7 days remaining", "GREEN"};
        }
        if (h > 24) {
            return new String[]{"> 1 day remaining", "GREEN"};
        }
        String txt = String.format(Locale.ROOT, "%.1fh remaining", h);
        return new String[]{txt, h < 6 ? "RED" : h < 12 ? "GOLD" : "YELLOW"};
    }

    // --- expiry sweep (dormancy transitions, Flan claim lifecycle, label text) ---

    private static int sweepCounter = 0;

    /**
     * The one way an anchor ends: unregister it, remove its label and shell, release its Flan claim,
     * start its graveyard's clock and forget its sweep state. Used when a player breaks the crystal
     * and when the sweep finds the crystal gone.
     */
    public static void dissolve(MinecraftServer server, AnchorState.PlacedAnchor a) {
        BlockPos pos = BlockPos.containing(a.x, a.y, a.z);
        AnchorState.get().unregister(a, server.overworld().getGameTime());
        LAST_ACTIVE.remove(a.id);
        SHELL_DUE.remove(a.id);
        com.k33bz.sanctuary.grave.Graves.orphanYard(a.id);
        AnchorInteraction.removeDisplays(server, pos);
        SanctuaryConfig cfg = Sanctuary.CONFIG;
        if (cfg != null && cfg.flanIntegration && FlanIntegration.available()) {
            FlanIntegration.removeClaim(server.overworld(), pos, cfg.flanClaimRadius, a);
        }
    }

    /**
     * A block was just placed at {@code pos}. If an anchor was still registered there, its crystal is
     * already gone (nothing can be placed into a standing head), so the entry is a leftover: end it
     * now, before an ordinary head in the same spot can pass for the crystal.
     */
    public static void onBlockPlaced(ServerLevel level, BlockPos pos) {
        AnchorState.PlacedAnchor a = AnchorState.get().anchorAt(level, pos);
        if (a != null && crystalGone(level.getServer(), Sanctuary.CONFIG, a, level)) {
            dissolve(level.getServer(), a);
        }
    }

    /**
     * Has this anchor's crystal left the world? Only a player breaking it fires the block-break
     * event; water, pistons and explosions pop the head off silently, which used to leave the
     * sanctuary running with no block to break while the crystal was free to found another one.
     * Answers false unless every scaling dimension has the spot loaded and none holds a head or
     * beacon there, so an unloaded chunk never costs anyone their sanctuary.
     *
     * <p>A crystal standing higher or lower in the same column is still this anchor's: up to 0.8.15 a
     * column was one anchor, so a re-placed or WorldEdited crystal kept its old recorded height. The
     * record then follows the crystal.
     *
     * @param placedIn the level a block was just placed in at the anchor's spot (what stands there now is
     *                 not its crystal), or null
     */
    private static boolean crystalGone(MinecraftServer server, SanctuaryConfig cfg, AnchorState.PlacedAnchor a,
                                       ServerLevel placedIn) {
        if (a.isLegacy()) {
            return false; // no recorded height: there is no block to look at
        }
        BlockPos pos = BlockPos.containing(a.x, a.y, a.z);
        boolean looked = false;
        for (ServerLevel level : server.getAllLevels()) {
            if (!cfg.isScalingDimension(level)) {
                continue;
            }
            // Entities load after their chunk; ending the anchor earlier would leave its label and shell.
            if (!level.isLoaded(pos)
                    || (level != placedIn && !level.areEntitiesLoaded(ChunkPos.pack(pos)))) {
                return false;
            }
            looked = true;
            BlockState state = level.getBlockState(pos);
            if (level != placedIn
                    && (state.getBlock() instanceof AbstractSkullBlock || state.is(Blocks.BEACON))) {
                if (!a.seen) {
                    a.seen = true;
                    AnchorState.get().save();
                }
                return false;
            }
            BlockPos moved = crystalInColumn(level, pos);
            if (moved != null) {
                AnchorInteraction.removeDisplays(server, pos);
                a.y = moved.getY();
                a.seen = true;
                AnchorState.get().save();
                AnchorInteraction.removeDisplays(server, moved);
                AnchorInteraction.spawnAnchorDisplays(server, moved);
                SHELL_DUE.add(a.id);
                return false;
            }
        }
        return looked;
    }

    /** A Sanctuary Crystal at another height in {@code pos}'s column, or null. */
    private static BlockPos crystalInColumn(ServerLevel level, BlockPos pos) {
        for (var be : level.getChunkAt(pos).getBlockEntities().values()) {
            BlockPos p = be.getBlockPos();
            if (p.getX() == pos.getX() && p.getZ() == pos.getZ() && p.getY() != pos.getY()
                    && be instanceof SkullBlockEntity skull && SanctuaryCrystal.isCrystal(skull.getOwnerProfile())) {
                return p.immutable();
            }
        }
        return null;
    }

    /** Called once per player-tick interval (~1s). Cheap: the real sweep runs every ~5s. */
    public static void tick(MinecraftServer server, SanctuaryConfig cfg) {
        ServerLevel overworld = server.overworld();
        AnchorState.NOW = overworld.getGameTime();
        if (++sweepCounter < 5) {
            return;
        }
        sweepCounter = 0;
        long now = AnchorState.NOW;
        boolean flan = cfg.flanIntegration && FlanIntegration.available();

        // A copy: dissolving an anchor removes it from the live list.
        for (AnchorState.PlacedAnchor a : new ArrayList<>(AnchorState.get().anchors)) {
            BlockPos pos = BlockPos.containing(a.x, a.y, a.z);
            if (crystalGone(server, cfg, a, null)) {
                Sanctuary.LOGGER.info("[sanctuary] Anchor at {},{} lost its crystal without being broken"
                        + " (water, piston or blast); the sanctuary ends", pos.getX(), pos.getZ());
                dissolve(server, a);
                continue;
            }
            boolean active = a.isActive(now);
            Boolean last = LAST_ACTIVE.put(a.id, active);
            refreshLabel(server, a, now);
            // Low fuel warning: the crystal smokes through its final 24 hours, harder under 6.
            double h = a.hoursLeft(now);
            if (active && a.needsFuel() && h < 24.0) {
                run(server, String.format(Locale.ROOT,
                        "particle minecraft:campfire_cosy_smoke %.1f %.1f %.1f 0.12 0.25 0.12 0.004 %d",
                        a.x, a.y + 0.6, a.z, h < 6.0 ? 10 : 4));
            }
            boolean changed = last == null || last != active;
            if (changed) {
                SHELL_DUE.add(a.id);
            }
            if (SHELL_DUE.contains(a.id) && overworld.isLoaded(pos)
                    && overworld.areEntitiesLoaded(ChunkPos.pack(pos))) {
                SHELL_DUE.remove(a.id);
                if (active) {
                    AnchorInteraction.spawnSpinDisplay(server, pos); // the shell spins only while alive
                } else {
                    AnchorInteraction.removeSpinDisplay(server, pos); // still crystal = dead crystal
                }
            }
            if (!changed) {
                continue; // no transition
            }
            if (active) {
                if (flan) {
                    FlanIntegration.createClaim(overworld, pos, cfg.flanClaimRadius, a);
                }
                if (last != null) {
                    Sanctuary.LOGGER.info("[sanctuary] Anchor at {},{} reawakened", pos.getX(), pos.getZ());
                }
            } else {
                if (flan) {
                    FlanIntegration.removeClaim(overworld, pos, cfg.flanClaimRadius, a);
                }
                if (last != null) {
                    Sanctuary.LOGGER.info("[sanctuary] Anchor at {},{} went dormant (out of fuel)",
                            pos.getX(), pos.getZ());
                }
            }
        }
    }

    /** Rebuild the floating label for an anchor at the current server time. */
    public static void refreshLabel(MinecraftServer server, AnchorState.PlacedAnchor a) {
        refreshLabel(server, a, server.overworld().getGameTime());
    }

    /**
     * Compose and push an anchor's floating label. Top line is the sanctuary's given name (or the
     * default "Sanctuary Anchor"); eternal anchors read gold with no timer, fueled ones purple with
     * the fuzzy timer stacked below (heating yellow->gold->red inside the final 24h).
     */
    public static void refreshLabel(MinecraftServer server, AnchorState.PlacedAnchor a, long now) {
        BlockPos pos = BlockPos.containing(a.x, a.y, a.z);
        boolean named = a.name != null && !a.name.isBlank();
        String title = named ? escapeNbt(a.name) : "Sanctuary Anchor";
        if (!a.needsFuel()) {
            setLabel(server, pos, String.format(Locale.ROOT,
                    "{text:\"%s\",color:\"gold\",bold:1b}", title));
        } else {
            String[] t = remaining(a, now);
            String timerColor = t[1].equals("GREEN") ? "light_purple" : t[1].toLowerCase(Locale.ROOT);
            setLabel(server, pos, String.format(Locale.ROOT,
                    "{text:\"%s\",color:\"light_purple\",bold:1b,"
                            + "extra:[{text:\"\\n%s\",color:\"%s\",bold:0b}]}",
                    title, t[0], timerColor));
        }
    }

    /** Escape a player-supplied string for embedding in a double-quoted SNBT text field. */
    private static String escapeNbt(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Rewrite the floating label nearest to this anchor. */
    private static void setLabel(MinecraftServer server, BlockPos pos, String textNbt) {
        run(server, String.format(Locale.ROOT,
                "execute positioned %.1f %.1f %.1f run data merge entity "
                        + "@e[type=minecraft:text_display,tag=%s,distance=..3,limit=1] {text:%s}",
                pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, "sanctuary_anchor_display", textNbt));
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
