package com.k33bz.sanctuary;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import com.k33bz.sanctuary.anchor.AnchorInteraction;
import com.k33bz.sanctuary.anchor.AnchorState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * XP Vitality — turns experience into a survival resource.
 *
 * <ul>
 *   <li>System 1 (regen): passive healing funded by draining XP, on a server tick.</li>
 *   <li>System 2 (mitigation) and System 4 (world-danger scaling): in {@code LivingEntityDamageMixin}.</li>
 *   <li>System 3 (lethal save): an XP-funded death cancel via {@link ServerLivingEntityEvents#ALLOW_DEATH}.</li>
 * </ul>
 *
 * Server-authoritative: no client entrypoint, so vanilla clients can connect.
 */
public class Sanctuary implements ModInitializer {
    public static final String MOD_ID = "sanctuary";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Loaded once at init; read from the tick handler and the damage mixin. */
    public static SanctuaryConfig CONFIG;

    /** Per-player game-time of last damage, for the shield's out-of-combat regen cooldown. */
    private static final java.util.Map<java.util.UUID, Long> LAST_COMBAT = new java.util.concurrent.ConcurrentHashMap<>();

    /** Record that a player just took damage (called from the damage mixin). */
    public static void markCombat(java.util.UUID id, long gameTime) {
        LAST_COMBAT.put(id, gameTime);
    }

    /** Ticks since this player last took damage ({@code Long.MAX_VALUE} if never). */
    public static long ticksSinceCombat(ServerPlayer player) {
        Long last = LAST_COMBAT.get(player.getUUID());
        return last == null ? Long.MAX_VALUE : player.level().getGameTime() - last;
    }

    private int updateTickCounter = 0;

    @Override
    public void onInitialize() {
        CONFIG = SanctuaryConfig.load();
        // Before ANY world is opened: if the gathering world was renamed, move its save folder onto the
        // new id. Minecraft derives that folder from the dimension id, so doing this later would mean
        // generating an empty world and stranding the old one (bases in reset pads included).
        com.k33bz.sanctuary.rift.RiftWorldgen.migrateLegacyWorldFolder(CONFIG);
        // Same window, same reason: a requested re-seed deletes the gathering world's folder, and that is
        // only safe while no region file is open.
        com.k33bz.sanctuary.rift.RiftWorldgen.applyPendingReseed(CONFIG);
        VanillaTweaksPacks.register();
        // The crafted-sanctuary chain: two component-aware special recipes (Raw Wild Membrane;
        // Sanctuary Crystal) whose serializers must be registered before datapacks load.
        com.k33bz.sanctuary.anchor.SanctuaryRecipes.register();
        // Read the login guard now, not at the first login: see LoginGuardConfig.get().
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING
                .register(server -> com.k33bz.sanctuary.guard.LoginGuardConfig.get());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(StatBoards::ensureObjectives);
        // Clear courier allays orphaned in graveyards by the pre-0.8.1 buggy spawn (they never
        // flew or got discarded); a clean boot on the fixed build reaps them.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.grave.Gravekeeper::sweepOrphanCouriers);
        // Default gravekeeper (0.8.2): raise a hold-only keeper at the oldest sanctuary when no
        // graveyard has been consecrated yet, so there is always a reclaim/hold hub.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.grave.Graves::ensureDefaultKeeper);
        // 0.8.3.1 self-heal: for EVERY yard, re-raise its keeper if it went missing (lightning-witch
        // conversion, despawn, chunk-unload loss) so a keeper can never be permanently lost.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.grave.Graves::ensureKeepers);
        // 0.8.2.1: revert the 0.8.2 bug that applied podzol/grass/flora to WILD graves (flora is
        // graveyard-only). Restores each wild grave's original ground on the first fixed boot.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.grave.Graves::migrateWildFlora);
        // Cache the fire-resistant component (built from the is_fire damage tag) once registries
        // exist, so a Raw Wild Membrane's item entity can sit in lava while it tempers.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(server -> com.k33bz.sanctuary.anchor.WildMembrane
                        .primeFireResistance(server.registryAccess()));
        // Phase-2 rift reset: anchor the first weekly interval to first boot + recover from a crash
        // that interrupted a previous reset (partial clears are safe; just clear the phase flag).
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.rift.RiftReset::onServerStarted);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.event.NightEvents::onServerStarted);
        // Keep the default crying-obsidian rift portal lit, if an admin built its frame.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.rift.RiftPortals::onServerStarted);
        // System 10 -- right-clicks on headstones (claim/rob) and the Gravekeeper (summon menu).
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register(
                (p, world, hand, entity, hit) -> {
                    SanctuaryConfig cfg = CONFIG;
                    if (cfg == null || !cfg.gravesEnabled || world.isClientSide()
                            || !(p instanceof ServerPlayer sp)) {
                        return net.minecraft.world.InteractionResult.PASS;
                    }
                    // Only the main hand acts, but an off-hand click is swallowed too: passed on, it
                    // would open the keeper's vanilla trades or use a name tag on him.
                    boolean offHand = hand != net.minecraft.world.InteractionHand.MAIN_HAND;
                    String prefix = com.k33bz.sanctuary.grave.Graves.GRAVE_TAG + "_";
                    // Only the hitbox: a grave robber's wraith carries a tag with the same prefix.
                    boolean headstone = entity instanceof net.minecraft.world.entity.Interaction;
                    for (String tag : entity.entityTags()) {
                        if (headstone && tag.startsWith(prefix)) {
                            if (offHand) {
                                return net.minecraft.world.InteractionResult.SUCCESS;
                            }
                            var grave = com.k33bz.sanctuary.grave.Graves.byId(tag.substring(prefix.length()));
                            if (grave != null && com.k33bz.sanctuary.grave.Graves.isIn(grave, world)
                                    && entity.distanceToSqr(grave.x, grave.y, grave.z) <= 16.0) {
                                com.k33bz.sanctuary.grave.Graves.tryClaim(sp, grave, cfg);
                            } else {
                                // A headstone with no grave behind it here: its grave is gone, was moved,
                                // or lies in another dimension (before 0.8.16 those stones rose in the
                                // overworld). Sweep the stray away instead of opening a far-off grave.
                                com.k33bz.sanctuary.grave.Graves.discardStray((ServerLevel) world, entity, tag);
                            }
                            return net.minecraft.world.InteractionResult.SUCCESS;
                        }
                    }
                    if (entity.entityTags().contains(com.k33bz.sanctuary.grave.Gravekeeper.KEEPER_TAG)) {
                        if (!offHand) {
                            com.k33bz.sanctuary.grave.Gravekeeper.openDialog(sp, cfg);
                        }
                        return net.minecraft.world.InteractionResult.SUCCESS;
                    }
                    return net.minecraft.world.InteractionResult.PASS;
                });
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        String version = loader.getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        String mc = loader.getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        LOGGER.info("[sanctuary] v{} initialized (server-authoritative) for Minecraft {}", version, mc);

        AnchorState.get();        // load persisted sanctuary anchors (beacon + dragon egg)
        if (com.k33bz.sanctuary.anchor.FlanIntegration.available()) {
            com.k33bz.sanctuary.anchor.FlanIntegration.registerClaimGuard();
        }

        registerPlayerTick();
        registerLethalSave();
        registerMobScaling();
        registerAnchorBreak();
        registerCrystalDrops();
        registerNativeVtDrops();
        registerXpBottling();
        registerSoulRetention();
        com.k33bz.sanctuary.anchor.AnchorUpkeep.register();
        // System 12: base auto-repair (journal persistence, raid log, shutdown save).
        com.k33bz.sanctuary.anchor.BaseRepair.register();
        // Rift access is now via crying-obsidian nether portals (RiftPortals), not the Rift Anchor head.
        // Rifts.tick still drives travel + weekly-reset linking for the registered portals.
        com.k33bz.sanctuary.rift.RiftPortals.register();
        // Seal the gathering world against vanilla Nether/End portals — they would survive the weekly reset.
        com.k33bz.sanctuary.rift.RiftSeal.register();
        // Phase-2 rift reset: its own UNTHROTTLED server-tick handler (the state machine self-throttles;
        // it is a modulo-gated no-op while idle) + login-rescue for players offline across a reset.
        // PEACEFUL gathering world: hostiles are refused at the gate in the resource dimension.
        // This can't be done with data alone — dimension_type.monster_spawn_light_level is floored at 0 by
        // its codec, which still permits spawning in pitch-black caves, and fixed_time only silences the
        // surface. Refusing the load covers spawners and structure mobs too, not just natural spawns,
        // because every spawn path funnels through PersistentEntitySectionManager.addEntity.
        // Passive/creature mobs are untouched, so the world still has sheep and cows to farm.
        // Enemy (not Monster): slimes, ghasts, phantoms and shulkers don't extend Monster.
        // Refuse the spawn at the gate; do NOT let it be registered and then discard it.
        //
        // WHY NOT ENTITY_LOAD + discard() (this leaked ~27 entities/second on gmc101):
        // fabric-api fires ENTITY_LOAD from the TAIL of ServerLevel$EntityCallbacks
        // .onTrackingStart, and vanilla calls that from PersistentEntitySectionManager
        // .addEntity BETWEEN startTracking() and startTicking():
        //
        //     if (status.isAccessible()) this.startTracking(entity);  // ENTITY_LOAD fires here
        //     if (status.isTicking())    this.startTicking(entity);   // STILL RUNS on a dead entity
        //
        // discard() there completes the entire removal synchronously -- the entity is pulled
        // from its EntitySection, from byId and byUuid, and its levelCallback is set to
        // EntityInLevelCallback.NULL. Control then returns to addEntity, which calls
        // startTicking, whose ServerLevel callback does an UNCONDITIONAL
        // entityTickList.add(entity). Because the callback is now NULL, no later onRemove or
        // onMove can ever take it out again, so every monster that spawned in the rift
        // dimension left one permanent entry in ServerLevel.entityTickList. Measured on
        // gmc101: 368,859 stranded entries in an 8.7 GB heap dump, 100% removalReason
        // DISCARDED, 100% levelCallback NULL, 100% Monster subclasses, and only ever in
        // sanctuary:resource_world.
        //
        // ALLOW_LOAD is injected at addEntity HEAD and cancels before any registration
        // happens, so the entity is never added to a section, to byId, or to the tick list.
        ServerEntityEvents.ALLOW_LOAD.register((entity, world, spawnReason, loadedFromDisk) -> {
            SanctuaryConfig c = CONFIG;
            return !(c != null && entity instanceof Enemy
                    && c.riftDimension.equals(world.dimension().identifier().toString()));
        });
        ServerTickEvents.END_SERVER_TICK.register(com.k33bz.sanctuary.rift.RiftReset::tick);
        ServerTickEvents.END_SERVER_TICK.register(com.k33bz.sanctuary.event.NightEvents::tick);
        // World-danger age clock: accrue occupied ticks only while players are online.
        ServerTickEvents.END_SERVER_TICK.register(com.k33bz.sanctuary.DangerClock::tick);
        // Sleep-progress broadcast: tell the overworld how many more sleepers are needed.
        ServerTickEvents.END_SERVER_TICK.register(com.k33bz.sanctuary.SleepTracker::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(com.k33bz.sanctuary.DangerClock::load);
        // First-join traveller's kit (Middle-earth fare). Registered as its own listener so it is
        // independent of whatever else greets the player.
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> StartingKit.onJoin(handler.player));
        // Guide mail: welcome letter on join, tip letters on first use (via Postbox's outbox).
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> GuideMail.onJoin(handler.player));
        ServerTickEvents.END_SERVER_TICK.register(GuideMail::tick);
        // Big-orb ball: an orb holding more than the top sprite shows wears a ball that grows with it.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> OrbBalls.onLoad(entity));
        ServerTickEvents.END_SERVER_TICK.register(OrbBalls::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED
                .register(server -> OrbBalls.clear());
        // XP orbs pass through the blocks in xpPassThrough (hoppers and glass as shipped). The list
        // names tags, so it is worked out once the server has them and again when datapacks reload.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(server -> XpPassThrough.refresh());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD
                .register((server, resources, success) -> XpPassThrough.refresh());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED
                .register(server -> XpPassThrough.clear());
        // Achievements: reward parcels for completed advancements (via Postbox's outbox).
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
                .register(Achievements::reset);
        ServerTickEvents.END_SERVER_TICK.register(Achievements::tick);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() && hand == net.minecraft.world.InteractionHand.MAIN_HAND
                    && player instanceof ServerPlayer sp) {
                GuideMail.onUseBlock(sp, level.getBlockState(hit.getBlockPos()));
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> com.k33bz.sanctuary.rift.RiftReset.onPlayerJoin(server, handler.player));
        // Forget zone tracking on disconnect so the next login re-announces the player's zone.
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> {
                    MobDifficulty.clearPlayer(handler.player.getUUID());
                    AfkTracker.forget(handler.player.getUUID());
                    com.k33bz.sanctuary.rift.Rifts.forget(handler.player.getUUID());
                });
        // A summon fee can only be refunded to a player who is still here. (LEAVE, not DISCONNECT: it
        // runs on the server thread, before the player is saved.)
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.LEAVE.register(player ->
                com.k33bz.sanctuary.grave.Gravekeeper.settleRuns(player.level().getServer(), player.getUUID()));
        SanctuaryCommands.register();
        // Coalesced, off-thread grave-store persistence: mutations only flag the store dirty; this
        // flushes it at most once per interval, off the death hot path (see Graves.flushIfDue).
        ServerTickEvents.END_SERVER_TICK.register(
                server -> com.k33bz.sanctuary.grave.Graves.flushIfDue(server.overworld().getGameTime()));
        // Both rewrite their whole, ever-growing file: once a minute, not on every kill or door.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 1200 == 0) {
                com.k33bz.sanctuary.metrics.KillMetrics.flush();
                com.k33bz.sanctuary.siege.DoorRegistry.flush();
            }
        });
        // Final flush/close of the metrics + grave stores on clean shutdown.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            com.k33bz.sanctuary.DangerClock.save();
            com.k33bz.sanctuary.grave.Gravekeeper.settleRuns(server, null); // moves graves: before the save
            com.k33bz.sanctuary.grave.Graves.saveNow();
            com.k33bz.sanctuary.metrics.KillMetrics.flush();
            com.k33bz.sanctuary.siege.DoorRegistry.flush();
            com.k33bz.sanctuary.metrics.KillEventLog.close();
            com.k33bz.sanctuary.metrics.GraveEventLog.close();
        });
    }

    /** Distance beyond the nearest safe anchor, considering BOTH config anchors and placed anchors. */
    public static double blocksBeyondNearestAnchor(SanctuaryConfig cfg, double x, double z) {
        return Math.min(cfg.blocksBeyondSafe(x, z), AnchorState.get().blocksBeyondSafe(x, z));
    }

    /**
     * Anchor breaking: permission-gated (sanctuary.anchor.break, default allowed — LuckPerms can
     * restrict it), deactivates the anchor and cleans up its displays. The crystal head drops
     * itself with its profile intact, so it can be re-placed; legacy beacon anchors pop their
     * dragon egg back out.
     */
    private void registerAnchorBreak() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            // Grave protection (part c): the plot ground under a grave (podzol/grass) and the grave
            // block itself are unbreakable by EVERYONE, incl. the owner — Flan only stops
            // non-owners, which is why the ground could be dug out. Flora on top stays harvestable.
            //
            // Yard-region protection (0.8.3.3): additionally, ANY block inside a consecrated yard's
            // footprint + Y band is unbreakable — pure geometry, registry-independent, so it also
            // covers the bare yard floor and old/unregistered graves (the gmc101 gravel-dig grief).
            // Harvestable flora on graves is carved out inside isProtectedYardRegion.
            if (CONFIG != null && CONFIG.gravesEnabled && world instanceof ServerLevel gl
                    && (com.k33bz.sanctuary.grave.Graves.isProtectedGraveBlock(
                                gl.dimension().identifier().toString(), pos)
                        || com.k33bz.sanctuary.grave.Graves.isProtectedYardRegion(
                                gl.dimension().identifier().toString(), pos))) {
                // Grave robbing (issue #7): a non-owner digging a WILD grave's plot block at night,
                // once it has aged past its public window, DIGS IT UP instead of being blocked — the
                // rob runs and the break is allowed. Graveyard/yard-region blocks and ineligible
                // graves fall through to the normal protection below (the ground stays consecrated).
                if (player instanceof ServerPlayer sp && CONFIG.graveRobbingEnabled) {
                    String dim = gl.dimension().identifier().toString();
                    com.k33bz.sanctuary.grave.Graves.Grave g =
                            com.k33bz.sanctuary.grave.Graves.graveAt(dim, pos);
                    if (g != null && com.k33bz.sanctuary.grave.GraveRob.canRob(sp, g, CONFIG, gl)) {
                        com.k33bz.sanctuary.grave.GraveRob.rob(sp, g, gl, pos, CONFIG);
                        return true;
                    }
                }
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(net.minecraft.network.chat.Component
                            .literal("This rests on consecrated ground.")
                            .withStyle(net.minecraft.ChatFormatting.GRAY));
                }
                return false;
            }
            if (!AnchorState.get().isAnchor(world, pos)) {
                return true;
            }
            boolean isAnchorBlock = state.is(Blocks.BEACON) || state.getBlock() instanceof net.minecraft.world.level.block.AbstractSkullBlock;
            if (!isAnchorBlock) {
                return true;
            }
            if (player instanceof ServerPlayer sp
                    && !me.lucko.fabric.api.permissions.v0.Permissions.check(sp, "sanctuary.anchor.break", true)) {
                sp.sendOverlayMessage(net.minecraft.network.chat.Component
                        .literal("This sanctuary anchor is protected."));
                return false;
            }
            return true;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            boolean isAnchorBlock = state.is(Blocks.BEACON) || state.getBlock() instanceof net.minecraft.world.level.block.AbstractSkullBlock;
            AnchorState.PlacedAnchor broken = isAnchorBlock ? AnchorState.get().anchorAt(world, pos) : null;
            if (broken != null) {
                // Only a pre-crystal beacon anchor holds an egg. A beacon that merely stands in a
                // crystal's column does not (that paid out a free egg per break).
                boolean owesEgg = state.is(Blocks.BEACON) && broken.ownerId == null;
                MinecraftServer server = world.getServer();
                if (server != null) {
                    broken.seen = true; // it was standing until now
                    com.k33bz.sanctuary.anchor.AnchorUpkeep.dissolve(server, broken);
                    AnchorInteraction.removeDisplays(server, pos); // a legacy entry records no height
                }
                if (owesEgg) {
                    Block.popResource(world, pos, new ItemStack(Items.DRAGON_EGG));
                }
            }
        });
    }

    /** Sanctuary Crystals drop rarely from high-tier wildlands mobs killed by players. */
    private void registerCrystalDrops() {
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            SanctuaryConfig cfg = CONFIG;
            if (cfg == null || !(entity instanceof net.minecraft.world.entity.Mob mob)
                    || !(entity.level() instanceof ServerLevel level)) {
                return;
            }
            com.k33bz.sanctuary.metrics.KillMetrics.record(mob, level, source);
            if (CONFIG.killEventLogEnabled) {
                com.k33bz.sanctuary.metrics.KillEventLog.record(mob, level, source,
                        MobDifficulty.tierOf(mob, cfg.mobScaling));
            }
            if (!cfg.isScalingDimension(level) || !(source.getEntity() instanceof ServerPlayer)) {
                return;
            }
            int tier = MobDifficulty.tierOf(mob, cfg.mobScaling);
            boolean isWarden = mob instanceof net.minecraft.world.entity.monster.warden.Warden;
            // Warden kills attune players to bind more sanctuaries (any Warden, then Feral+, ...).
            if (isWarden && source.getEntity() instanceof ServerPlayer slayer) {
                int newCap = com.k33bz.sanctuary.anchor.PlayerProgress.tryRaise(
                        slayer.getUUID().toString(), Math.max(0, tier), cfg.anchorCapBase, cfg.anchorCapMax);
                if (newCap > 0) {
                    slayer.sendSystemMessage(net.minecraft.network.chat.Component.literal(String.format(
                            java.util.Locale.ROOT,
                            "The Warden's heart attunes to you — you may now bind %d sanctuaries.", newCap))
                            .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
                    LOGGER.info("[sanctuary] {} attuned to anchor cap {} (tier-{} warden)",
                            slayer.getGameProfile().name(), newCap, tier);
                }
            }
            // Wild Essence: the raw reagent of the crafted-sanctuary chain. A Warden always yields
            // one (pairs with the cap attunement above); otherwise ONLY the top scaling tier
            // (Nightmare / tier 4) drops it, by chance. There is NO Sanctuary Crystal mob-drop —
            // the crystal is craft-only as of 0.8.0.
            if (cfg.wildEssenceEnabled) {
                double essenceChance = isWarden ? cfg.wardenEssenceChance
                        : (tier >= MobDifficulty.MAX_TIER ? cfg.nightmareEssenceChance : 0.0);
                if (essenceChance > 0.0 && mob.getRandom().nextDouble() < essenceChance) {
                    Block.popResource(level, mob.blockPosition(),
                            com.k33bz.sanctuary.anchor.WildEssence.create());
                    if (isWarden) {
                        LOGGER.info("[sanctuary] A Warden yielded Wild Essence");
                    }
                }
            }
        });
    }

    /**
     * Native replacements for the two load-bearing Vanilla Tweaks drop packs (formerly opt-in
     * datapacks that could be silently off): {@code dragon_drops} (renewable dragon egg + elytra --
     * the Sanctuary Crystal recipe needs renewable eggs) and {@code bat_membranes} (bats yield a
     * phantom membrane). Config-gated, on by default; ports with the mod (compile/CI-caught).
     */
    private void registerNativeVtDrops() {
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            SanctuaryConfig cfg = CONFIG;
            if (cfg == null || !(entity.level() instanceof ServerLevel level)) {
                return;
            }
            if (cfg.dragonDropsEnabled
                    && entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) {
                Block.popResource(level, entity.blockPosition(),
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DRAGON_EGG));
                Block.popResource(level, entity.blockPosition(),
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA));
            } else if (cfg.batMembranesEnabled
                    && entity instanceof net.minecraft.world.entity.ambient.Bat
                    && entity.getRandom().nextBoolean()) {
                Block.popResource(level, entity.blockPosition(),
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PHANTOM_MEMBRANE));
            }
        });
    }

    /**
     * Native replacement for the xp_bottling Vanilla Tweaks datapack: right-click an enchanting table
     * with a glass bottle in the main hand to convert 12 XP points into a Bottle o' Enchanting
     * (consumes one glass bottle). Config-gated; the player must really hold 12 points, which keeps it a
     * fair, non-exploitable trade (12 removed vs a thrown bottle's ~3-11). Ports with the mod.
     *
     * <p>Sneaking turns the same gesture into a charge: everything the player holds goes into one
     * {@link XpBottles charged bottle} (a glass bottle makes a new one, a charged bottle is topped up).
     */
    private void registerXpBottling() {
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            SanctuaryConfig cfg = CONFIG;
            if (cfg == null || !cfg.xpBottlingEnabled || level.isClientSide()
                    || hand != net.minecraft.world.InteractionHand.MAIN_HAND
                    || !(player instanceof ServerPlayer sp)) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            if (!level.getBlockState(hit.getBlockPos())
                    .is(net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE)) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            net.minecraft.world.item.ItemStack held = sp.getItemInHand(hand);
            if (cfg.xpBottleChargeEnabled && sp.isShiftKeyDown() && XpBottles.sneakUseTable(sp, held, cfg)) {
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            if (!held.is(net.minecraft.world.item.Items.GLASS_BOTTLE)
                    || SurvivalLogic.heldXpPoints(sp.experienceLevel, sp.experienceProgress)
                            < XpBottles.PLAIN_COST) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            held.shrink(1);
            sp.giveExperiencePoints(-XpBottles.PLAIN_COST);
            net.minecraft.world.item.ItemStack bottle =
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EXPERIENCE_BOTTLE);
            if (!sp.getInventory().add(bottle)) {
                sp.drop(bottle, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
            level.playSound(null, hit.getBlockPos(), net.minecraft.sounds.SoundEvents.BOTTLE_FILL_DRAGONBREATH,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.25f);
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register(
                (player, level, hand) -> XpBottles.guardThrow(player, hand));
    }

    /**
     * System 8 — soul retention: on respawn after death, restore a level-scaled fraction of the
     * levels the player died with. Runs in the respawn copy, after vanilla has already dropped
     * the (small, capped) XP orb at the death site — that recovery orb is unchanged.
     */
    private void registerSoulRetention() {
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            SanctuaryConfig cfg = CONFIG;
            if (alive || cfg == null) {
                return;
            }
            // System 9 — record the death for the respawn-choice dialog (priced pre-retention).
            if (cfg.respawnChoiceEnabled) {
                double escalation = RespawnChoice.onDeath(oldPlayer, cfg);
                RespawnChoice.recordDeath(oldPlayer, escalation, cfg);
            }
            // Nothing was lost (vanilla's own test in ServerPlayer.restoreFrom), so there is nothing to
            // restore: setting the retained fraction here would take levels away.
            if (!cfg.deathKeepEnabled || oldPlayer.isSpectator()
                    || newPlayer.level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) {
                return;
            }
            int level = oldPlayer.experienceLevel;
            int kept = SurvivalLogic.deathKeptLevels(level, cfg.milestonesArray(),
                    cfg.deathKeepBase, cfg.deathKeepPerMilestone, cfg.deathKeepMax);
            if (kept > 0) {
                newPlayer.setExperienceLevels(kept);
                newPlayer.sendSystemMessage(net.minecraft.network.chat.Component
                        .literal(String.format(java.util.Locale.ROOT,
                                "The sanctuaries preserve part of your soul: %d of %d levels retained.",
                                kept, level))
                        .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
            }
        });
        // System 9 — after vanilla places the respawned player, move them to the nearest
        // sanctuary (the free default) and open the paid-upgrade dialog.
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register(
                (oldPlayer, newPlayer, alive) -> {
                    SanctuaryConfig cfg = CONFIG;
                    if (!alive && cfg != null && cfg.respawnChoiceEnabled) {
                        RespawnChoice.onRespawn(newPlayer, cfg);
                    }
                });
        // Attacking (melee, arrows, TNT) ends the respawn immunity. Not thorns: that is being attacked.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (source.getEntity() instanceof ServerPlayer attacker && attacker != entity
                    && !source.is(net.minecraft.world.damagesource.DamageTypes.THORNS)) {
                RespawnChoice.onDealtDamage(attacker);
            }
            return true;
        });
    }

    /** System 7 — buff hostiles by their spawn distance from the nearest anchor. */
    private void registerMobScaling() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            SanctuaryConfig cfg = CONFIG;
            if (cfg == null || !cfg.isScalingDimension(world)) {
                return;
            }
            // Enemy (not Monster): slimes, phantoms, and ghasts don't extend Monster but are
            // hostiles all the same — they scale too.
            if (entity instanceof net.minecraft.world.entity.Mob mob
                    && entity instanceof net.minecraft.world.entity.monster.Enemy) {
                MobDifficulty.onSpawn(mob, cfg);
            } else if (entity instanceof net.minecraft.world.entity.animal.Animal animal) {
                MobDifficulty.onAnimalLoad(animal, cfg);
            } else if (entity instanceof net.minecraft.world.entity.item.ItemEntity item) {
                // A fresh egg beside a feral hen becomes a Feral Egg at her tier.
                FeralEgg.onItemLoad(item, world, cfg);
            }
        });
    }

    /**
     * Per-interval player update: refresh leveling-driven attributes (armor / bonus hearts / shield),
     * then run XP-funded regen. Runs regardless of whether regen is enabled so the visual layers stay current.
     */
    private void registerPlayerTick() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            StatBoards.tick(server); // renders on its own slower interval
            com.k33bz.sanctuary.grave.Gravekeeper.tickCouriers(server);
            com.k33bz.sanctuary.grave.Gravekeeper.tickKeeperHover(server); // gentle hover-bob
            com.k33bz.sanctuary.grave.Gravekeeper.smiteSweep(server); // keeper zaps hostiles in-zone
            com.k33bz.sanctuary.grave.Graves.ensureKeepersPeriodic(server); // self-heal lost keepers
            SanctuaryConfig cfg = CONFIG;
            if (++updateTickCounter < cfg.regenIntervalTicks) {
                return;
            }
            updateTickCounter = 0;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.isDeadOrDying()) {
                    continue;
                }
                LevelAttributes.apply(player, cfg);
                RespawnChoice.tickPlayer(player, cfg);
                if (cfg.regenEnabled) {
                    tryRegen(player, cfg);
                }
                if (player.level() instanceof ServerLevel serverLevel) {
                    MobDifficulty.tickParticles(serverLevel, player, cfg);
                }
                MobDifficulty.tickBoundary(player, cfg);
                AfkTracker.tick(player, cfg);
                com.k33bz.sanctuary.event.NightEvents.tickPlayer(player, cfg);
            }
            AnchorInteraction.pulseAnchors(server); // focus pulse at active anchors
            com.k33bz.sanctuary.anchor.LavaCauldronCook.sweep(server, cfg); // temper raw membranes
            com.k33bz.sanctuary.anchor.AnchorUpkeep.tick(server, cfg);
            com.k33bz.sanctuary.anchor.BaseRepair.tick(server, cfg); // System 12: rebuild due damage
            com.k33bz.sanctuary.rift.Rifts.tick(server, cfg);
            com.k33bz.sanctuary.grave.Graves.sweep(server, cfg);
            com.k33bz.sanctuary.metrics.KillEventLog.flush();
            com.k33bz.sanctuary.metrics.GraveEventLog.flush();
        });
    }

    private void tryRegen(ServerPlayer player, SanctuaryConfig cfg) {
        if (player.isDeadOrDying()) {
            return;
        }
        float health = player.getHealth();
        float max = player.getMaxHealth();
        if (health >= max) {
            return;
        }
        if (SurvivalLogic.heldXpPoints(player.experienceLevel, player.experienceProgress) <= 0) {
            return;
        }
        float heal = Math.min(cfg.regenHealPerInterval, max - health);
        int cost = SurvivalLogic.regenXpCost(heal, cfg.regenXpPerHealth);
        if (cost <= 0) {
            return;
        }
        // Negative argument drains XP and re-derives level/progress safely (clamped at 0).
        player.giveExperiencePoints(-cost);
        player.setHealth(Math.min(max, health + heal));
    }

    /** Vanilla's own totem conditions ({@code LivingEntity.checkTotemDeathProtection}). */
    private static boolean totemWillSave(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source) {
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            if (player.getItemInHand(hand).has(net.minecraft.core.component.DataComponents.DEATH_PROTECTION)) {
                return true;
            }
        }
        return false;
    }

    /** System 3 — spend whole levels to cancel an otherwise-lethal hit, dropping to ~1 heart. */
    private void registerLethalSave() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            SanctuaryConfig cfg = CONFIG;
            if (!(entity instanceof ServerPlayer player)) {
                return true;
            }
            // A held totem saves the player by itself, right after this event. Step aside: spending
            // levels here would waste them, and sealing the inventory would bury the totem.
            if (totemWillSave(player, source)) {
                return true;
            }
            // Not the void or /kill: the next hit is just as lethal, so a save would only burn every
            // level (and the share soul retention keeps) before the same death.
            if (cfg.lethalSaveEnabled && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                int needed = SurvivalLogic.lethalSaveLevelCost(amount, cfg.lethalSaveLevelsPerDamage, cfg.lethalSaveMinLevels);
                if (player.experienceLevel >= needed) {
                    player.giveExperienceLevels(-needed);
                    player.setHealth(cfg.lethalSaveReviveHealth);
                    LOGGER.info("[sanctuary] Lethal save: {} spent {} level(s)", player.getName().getString(), needed);
                    Achievements.grant(player, "borrowed_time");
                    return false; // cancel death
                }
            }
            // Death proceeds: seal the inventory into a grave (System 10) before vanilla
            // scatters it. Respects keepInventory by definition — an empty inventory after
            // vanilla's keep means capture() sees nothing... but capture runs FIRST, so gate
            // on the gamerule explicitly.
            if (cfg.gravesEnabled
                    && !Boolean.TRUE.equals(player.level().getServer().getGlobalGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY))) {
                com.k33bz.sanctuary.grave.Graves.capture(player, cfg, source);
            }
            return true;
        });
    }
}
