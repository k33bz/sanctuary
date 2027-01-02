package com.k33bz.sanctuary;

import com.mojang.brigadier.Command;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Op-only {@code /sanctuary} command tree for live, in-game tuning.
 *
 * <p>Knob getters/setters read {@link Sanctuary#CONFIG} fresh on every call, and the tick handler
 * and damage mixin also read it live — so {@code set}/{@code toggle} take effect on the very next
 * tick/hit with no restart. {@code save} writes the live values to disk; {@code reload} reads them back.
 */
public final class SanctuaryCommands {
    private SanctuaryCommands() {
    }

    private record NumKnob(DoubleSupplier get, DoubleConsumer set, double min, double max) {
    }

    private record BoolKnob(BooleanSupplier get, Consumer<Boolean> set) {
    }

    private static final Map<String, NumKnob> NUM = new LinkedHashMap<>();
    private static final Map<String, BoolKnob> BOOL = new LinkedHashMap<>();

    private static SanctuaryConfig cfg() {
        return Sanctuary.CONFIG;
    }

    /** Read one per-tier value (System 12 lists); 0 past the end. */
    private static double tierGet(java.util.List<Double> list, int tier) {
        return list != null && tier < list.size() ? list.get(tier) : 0.0;
    }

    /** Write one per-tier value, growing the list with the last value if it is short. */
    private static void tierSet(java.util.List<Double> list, int tier, double v) {
        while (list.size() <= tier) {
            list.add(list.isEmpty() ? 0.0 : list.get(list.size() - 1));
        }
        list.set(tier, v);
    }

    private static void num(String key, DoubleSupplier g, DoubleConsumer s, double min, double max) {
        NUM.put(key, new NumKnob(g, s, min, max));
    }

    private static void bool(String key, BooleanSupplier g, Consumer<Boolean> s) {
        BOOL.put(key, new BoolKnob(g, s));
    }

    static {
        num("regen.intervalTicks", () -> cfg().regenIntervalTicks, v -> cfg().regenIntervalTicks = (int) Math.round(v), 1, 1200);
        num("regen.healPerInterval", () -> cfg().regenHealPerInterval, v -> cfg().regenHealPerInterval = (float) v, 0, 100);
        num("regen.xpPerHealth", () -> cfg().regenXpPerHealth, v -> cfg().regenXpPerHealth = (float) v, 0, 1000);
        num("armor.perLevel", () -> cfg().armorPerLevel, v -> cfg().armorPerLevel = v, 0, 30);
        num("armor.max", () -> cfg().armorMax, v -> cfg().armorMax = v, 0, 30);
        num("hearts.hpPerMilestone", () -> cfg().hpPerMilestone, v -> cfg().hpPerMilestone = v, 0, 20);
        num("shield.maxFraction", () -> cfg().shieldMaxFraction, v -> cfg().shieldMaxFraction = v, 0, 10);
        num("oxygen.perLevel", () -> cfg().oxygenPerLevel, v -> cfg().oxygenPerLevel = v, 0, 1000);
        num("oxygen.max", () -> cfg().oxygenMax, v -> cfg().oxygenMax = v, 0, 100000);
        num("shield.cooldownBase", () -> cfg().shieldRegenCooldownBase, v -> cfg().shieldRegenCooldownBase = v, 0, 600);
        num("shield.cooldownPerMilestone", () -> cfg().shieldRegenCooldownPerMilestone, v -> cfg().shieldRegenCooldownPerMilestone = v, 0, 60);
        num("shield.cooldownMin", () -> cfg().shieldRegenCooldownMin, v -> cfg().shieldRegenCooldownMin = v, 0, 600);
        num("mobscaling.healthPerBlock", () -> cfg().mobScaling.healthPerBlock, v -> cfg().mobScaling.healthPerBlock = v, 0, 1);
        num("mobscaling.damagePerBlock", () -> cfg().mobScaling.damagePerBlock, v -> cfg().mobScaling.damagePerBlock = v, 0, 1);
        num("mobscaling.speedPerBlock", () -> cfg().mobScaling.speedPerBlock, v -> cfg().mobScaling.speedPerBlock = v, 0, 1);
        num("mobscaling.healthMax", () -> cfg().mobScaling.healthMaxMultiplier, v -> cfg().mobScaling.healthMaxMultiplier = v, 1, 200);
        num("mobscaling.damageMax", () -> cfg().mobScaling.damageMaxMultiplier, v -> cfg().mobScaling.damageMaxMultiplier = v, 1, 500);
        num("mobscaling.speedMax", () -> cfg().mobScaling.speedMaxMultiplier, v -> cfg().mobScaling.speedMaxMultiplier = v, 1, 10);
        num("mobscaling.indirectDamageFactor", () -> cfg().mobScaling.indirectDamageFactor, v -> cfg().mobScaling.indirectDamageFactor = v, 0, 10);
        num("mobscaling.xpPerBlock", () -> cfg().mobScaling.xpPerBlock, v -> cfg().mobScaling.xpPerBlock = v, 0, 1);
        num("mobscaling.xpMax", () -> cfg().mobScaling.xpMaxMultiplier, v -> cfg().mobScaling.xpMaxMultiplier = v, 1, 200);
        num("essence.wardenChance", () -> cfg().wardenEssenceChance, v -> cfg().wardenEssenceChance = v, 0, 1);
        num("essence.nightmareChance", () -> cfg().nightmareEssenceChance, v -> cfg().nightmareEssenceChance = v, 0, 1);
        bool("beaconLavaConsumed", () -> cfg().beaconLavaConsumed, b -> cfg().beaconLavaConsumed = b);
        num("anchor.labelHeight", () -> cfg().anchorLabelHeight, v -> cfg().anchorLabelHeight = v, 0, 4);
        num("anchor.startHours", () -> cfg().anchorStartHours, v -> cfg().anchorStartHours = v, 0, 100000);
        num("anchor.hoursPerEmerald", () -> cfg().anchorHoursPerEmerald, v -> cfg().anchorHoursPerEmerald = v, 0, 10000);
        num("anchor.hoursPerEmeraldBlock", () -> cfg().anchorHoursPerEmeraldBlock, v -> cfg().anchorHoursPerEmeraldBlock = v, 0, 100000);
        num("anchor.hoursPerEgg", () -> cfg().anchorHoursPerEgg, v -> cfg().anchorHoursPerEgg = v, 0, 1000000);
        num("anchor.maxFuelHours", () -> cfg().anchorMaxFuelHours, v -> cfg().anchorMaxFuelHours = v, 1, 1000000);
        num("anchor.flanClaimRadius", () -> cfg().flanClaimRadius, v -> cfg().flanClaimRadius = (int) Math.round(v), 1, 128);
        num("anchor.minSpacing", () -> cfg().anchorMinSpacing, v -> cfg().anchorMinSpacing = v, 0, 100000);
        // System 12 — base auto-repair.
        bool("repair", () -> cfg().baseRepairEnabled, b -> cfg().baseRepairEnabled = b);
        bool("repair.logPlayerBreaks", () -> cfg().baseRepairLogPlayerBreaks, b -> cfg().baseRepairLogPlayerBreaks = b);
        bool("anchor.flanClaimOwned", () -> cfg().flanClaimOwnedByAnchorOwner, b -> cfg().flanClaimOwnedByAnchorOwner = b);
        num("repair.dailyFuelHours", () -> cfg().baseRepairDailyFuelHours, v -> cfg().baseRepairDailyFuelHours = v, 0, 100000);
        num("repair.fuelReserveHours", () -> cfg().baseRepairFuelReserveHours, v -> cfg().baseRepairFuelReserveHours = v, 0, 100000);
        num("repair.maxPerTick", () -> cfg().baseRepairMaxPerTick, v -> cfg().baseRepairMaxPerTick = (int) Math.round(v), 1, 1000);
        num("repair.maxQueue", () -> cfg().baseRepairMaxQueue, v -> cfg().baseRepairMaxQueue = (int) Math.round(v), 1, 1_000_000);
        for (int i = 0; i < 4; i++) {
            final int t = i;
            num("repair.tier" + t + ".delaySeconds", () -> tierGet(cfg().baseRepairTierDelaySeconds, t),
                    v -> tierSet(cfg().baseRepairTierDelaySeconds, t, v), 0, 10_000_000);
            num("repair.tier" + t + ".costHours", () -> tierGet(cfg().baseRepairTierCostHours, t),
                    v -> tierSet(cfg().baseRepairTierCostHours, t, v), 0, 100000);
        }
        num("anchor.capBase", () -> cfg().anchorCapBase, v -> cfg().anchorCapBase = (int) Math.round(v), 1, 100);
        num("anchor.capMax", () -> cfg().anchorCapMax, v -> cfg().anchorCapMax = (int) Math.round(v), 1, 100);
        num("deathKeep.base", () -> cfg().deathKeepBase, v -> cfg().deathKeepBase = v, 0, 1);
        num("deathKeep.perMilestone", () -> cfg().deathKeepPerMilestone, v -> cfg().deathKeepPerMilestone = v, 0, 1);
        num("deathKeep.max", () -> cfg().deathKeepMax, v -> cfg().deathKeepMax = v, 0, 1);
        num("mobscaling.particleRange", () -> cfg().mobScaling.particleRange, v -> cfg().mobScaling.particleRange = v, 0, 256);
        num("lethalSave.levelsPerDamage", () -> cfg().lethalSaveLevelsPerDamage, v -> cfg().lethalSaveLevelsPerDamage = (float) v, 0, 100);
        num("lethalSave.minLevels", () -> cfg().lethalSaveMinLevels, v -> cfg().lethalSaveMinLevels = (int) Math.round(v), 0, 1000);
        num("lethalSave.reviveHealth", () -> cfg().lethalSaveReviveHealth, v -> cfg().lethalSaveReviveHealth = (float) v, 1, 1024);
        num("danger.difficultyWeight", () -> cfg().danger.difficultyWeight, v -> cfg().danger.difficultyWeight = (float) v, 0, 100);
        num("danger.perDayWeight", () -> cfg().danger.perDayWeight, v -> cfg().danger.perDayWeight = v, 0, 100);
        num("danger.perBlockWeight", () -> cfg().danger.perBlockWeight, v -> cfg().danger.perBlockWeight = v, 0, 100);
        num("danger.maxMultiplier", () -> cfg().danger.maxMultiplier, v -> cfg().danger.maxMultiplier = (float) v, 1, 1000);
        num("respawn.bedCost", () -> cfg().respawnBedCostFraction, v -> cfg().respawnBedCostFraction = v, 0, 1);
        num("respawn.backCost", () -> cfg().respawnBackCostFraction, v -> cfg().respawnBackCostFraction = v, 0, 1);
        num("respawn.minCostLevels", () -> cfg().respawnMinCostLevels, v -> cfg().respawnMinCostLevels = (int) Math.round(v), 0, 1000);
        num("respawn.escalationPerDeath", () -> cfg().respawnEscalationPerDeath, v -> cfg().respawnEscalationPerDeath = v, 0, 10);
        num("achievements.minPlayMinutes", () -> cfg().achievementMinPlayMinutes, v -> cfg().achievementMinPlayMinutes = v, 0, 100000);
        num("achievements.combineAbove", () -> cfg().achievementCombineAbove, v -> cfg().achievementCombineAbove = (int) Math.round(v), 0, 100000);
        num("afk.minutes", () -> cfg().afkMinutes, v -> cfg().afkMinutes = v, 1, 120);
        num("restless.minInsomniaDays", () -> cfg().restlessMinInsomniaDays, v -> cfg().restlessMinInsomniaDays = (int) Math.round(v), 1, 30);
        num("restless.maxCount", () -> cfg().restlessMaxCount, v -> cfg().restlessMaxCount = (int) Math.round(v), 1, 10);
        num("grave.driftHours", () -> cfg().graveDriftHours, v -> cfg().graveDriftHours = v, 0, 10000);
        num("grave.publicHours", () -> cfg().gravePublicHours, v -> cfg().gravePublicHours = v, 0, 10000);
        num("grave.claimFee", () -> cfg().graveClaimFeeFraction, v -> cfg().graveClaimFeeFraction = v, 0, 1);
        num("grave.summonFee", () -> cfg().graveSummonFeeFraction, v -> cfg().graveSummonFeeFraction = v, 0, 1);
        num("grave.memorialDecayDays", () -> cfg().graveMemorialDecayDays, v -> cfg().graveMemorialDecayDays = v, 0, 100000);
        bool("grave.robbing", () -> cfg().graveRobbingEnabled, b -> cfg().graveRobbingEnabled = b);
        bool("grave.robNightOnly", () -> cfg().graveRobNightOnly, b -> cfg().graveRobNightOnly = b);
        num("grave.robbableAfterHours", () -> cfg().graveRobbableAfterHours, v -> cfg().graveRobbableAfterHours = v, 0, 100000);
        num("grave.robXpPoints", () -> (double) cfg().graveRobXpPoints, v -> cfg().graveRobXpPoints = (int) v, 0, 100000);
        num("grave.robItemYield", () -> cfg().graveRobItemYieldFraction, v -> cfg().graveRobItemYieldFraction = v, 0, 1);
        num("grave.robItemDamage", () -> cfg().graveRobItemDamageFraction, v -> cfg().graveRobItemDamageFraction = v, 0, 1);
        num("grave.robWraithChance", () -> cfg().graveRobWraithChance, v -> cfg().graveRobWraithChance = v, 0, 1);
        num("grave.robWraithCount", () -> (double) cfg().graveRobWraithCount, v -> cfg().graveRobWraithCount = (int) v, 0, 20);
        num("grave.robCurseSeconds", () -> (double) cfg().graveRobCurseSeconds, v -> cfg().graveRobCurseSeconds = (int) v, 0, 100000);
        bool("grave.robMailOwner", () -> cfg().graveRobMailOwner, b -> cfg().graveRobMailOwner = b);
        bool("graveyard.smite", () -> cfg().graveyardSmiteEnabled, b -> cfg().graveyardSmiteEnabled = b);
        num("graveyard.orphanHours", () -> cfg().graveyardOrphanHours, v -> cfg().graveyardOrphanHours = v, 0, 100000);
        num("graveyard.smiteMargin", () -> (double) cfg().graveyardSmiteMargin,
                v -> cfg().graveyardSmiteMargin = (int) Math.round(v), 0, 128);
        num("graveyard.smiteInterval", () -> (double) cfg().graveyardSmiteIntervalTicks,
                v -> cfg().graveyardSmiteIntervalTicks = (int) Math.round(v), 1, 12000);
        num("respawn.escalationDecayPer10Min", () -> cfg().respawnEscalationDecayPer10Min, v -> cfg().respawnEscalationDecayPer10Min = v, 0, 10);

        bool("regen", () -> cfg().regenEnabled, b -> cfg().regenEnabled = b);
        bool("armor", () -> cfg().armorEnabled, b -> cfg().armorEnabled = b);
        bool("hearts", () -> cfg().heartsEnabled, b -> cfg().heartsEnabled = b);
        bool("shield", () -> cfg().shieldEnabled, b -> cfg().shieldEnabled = b);
        bool("breath", () -> cfg().breathEnabled, b -> cfg().breathEnabled = b);
        bool("mobscaling", () -> cfg().mobScaling.enabled, b -> cfg().mobScaling.enabled = b);
        bool("anchorlabel", () -> cfg().anchorShowLabel, b -> cfg().anchorShowLabel = b);
        bool("lethalSave", () -> cfg().lethalSaveEnabled, b -> cfg().lethalSaveEnabled = b);
        bool("danger", () -> cfg().danger.enabled, b -> cfg().danger.enabled = b);
        bool("anchorUpkeep", () -> cfg().anchorUpkeepEnabled, b -> cfg().anchorUpkeepEnabled = b);
        bool("deathKeep", () -> cfg().deathKeepEnabled, b -> cfg().deathKeepEnabled = b);
        bool("killEventLog", () -> cfg().killEventLogEnabled, b -> cfg().killEventLogEnabled = b);
        bool("dialogMenu", () -> cfg().anchorDialogMenu, b -> cfg().anchorDialogMenu = b);
        bool("sanctuarySpawnSuppression", () -> cfg().suppressHostileSpawnsInSanctuary,
                b -> cfg().suppressHostileSpawnsInSanctuary = b);
        bool("flanIntegration", () -> cfg().flanIntegration, b -> cfg().flanIntegration = b);
        bool("respawnChoice", () -> cfg().respawnChoiceEnabled, b -> cfg().respawnChoiceEnabled = b);
        bool("creeperTerrainProtection", () -> cfg().creeperTerrainProtection, b -> cfg().creeperTerrainProtection = b);
        bool("endermanClone", () -> cfg().endermanCloneNotSteal, b -> cfg().endermanCloneNotSteal = b);
        bool("afkTag", () -> cfg().afkTagEnabled, b -> cfg().afkTagEnabled = b);
        bool("sleepBroadcast", () -> cfg().sleepBroadcastEnabled, b -> cfg().sleepBroadcastEnabled = b);
        bool("restless", () -> cfg().restlessEnabled, b -> cfg().restlessEnabled = b);
        bool("graves", () -> cfg().gravesEnabled, b -> cfg().gravesEnabled = b);
        bool("wildEssence", () -> cfg().wildEssenceEnabled, b -> cfg().wildEssenceEnabled = b);
        bool("riftReset", () -> cfg().riftResetEnabled, b -> cfg().riftResetEnabled = b);
        bool("riftResetRestore", () -> cfg().riftResetRestoreFromSnapshot, b -> cfg().riftResetRestoreFromSnapshot = b);
        bool("riftResetCountdown", () -> cfg().riftResetCountdown, b -> cfg().riftResetCountdown = b);
        // Big-orb ball. The item (bigOrbBallItem) is text, so it is changed in the file and reloaded.
        bool("bigOrbBall", () -> cfg().bigOrbBallEnabled, b -> cfg().bigOrbBallEnabled = b);
        bool("bigOrbBall.glint", () -> cfg().bigOrbBallGlint, b -> cfg().bigOrbBallGlint = b);
        num("bigOrbBall.minPoints", () -> cfg().bigOrbMinPoints, v -> cfg().bigOrbMinPoints = (int) Math.round(v), 1, 10_000_000);
        num("bigOrbBall.scale", () -> cfg().bigOrbBallScale, v -> cfg().bigOrbBallScale = v, 0.05, 4);
        num("bigOrbBall.growth", () -> cfg().bigOrbBallGrowth, v -> cfg().bigOrbBallGrowth = v, 0, 1);
        num("bigOrbBall.maxScale", () -> cfg().bigOrbBallMaxScale, v -> cfg().bigOrbBallMaxScale = v, 0.05, 8);
        num("bigOrbBall.offsetY", () -> cfg().bigOrbBallOffsetY, v -> cfg().bigOrbBallOffsetY = v, -2, 2);
        // XP pass-through: the two shipped entries. Anything else in xpPassThrough is edited in the
        // file and reloaded.
        bool("xpPassThrough.hopper", () -> XpPassThrough.enabled(XpPassRules.HOPPER),
                b -> XpPassThrough.setEnabled(XpPassRules.HOPPER, b));
        bool("xpPassThrough.glass", () -> XpPassThrough.enabled(XpPassRules.GLASS),
                b -> XpPassThrough.setEnabled(XpPassRules.GLASS, b));
        bool("nightEvents", () -> cfg().nightEvents.enabled, b -> cfg().nightEvents.enabled = b);
        num("nightEvents.weight.ordinary", () -> cfg().nightEvents.ordinary.weight, v -> cfg().nightEvents.ordinary.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.blood_moon", () -> cfg().nightEvents.blood_moon.weight, v -> cfg().nightEvents.blood_moon.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.the_hunt", () -> cfg().nightEvents.the_hunt.weight, v -> cfg().nightEvents.the_hunt.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.meteor_shower", () -> cfg().nightEvents.meteor_shower.weight, v -> cfg().nightEvents.meteor_shower.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.still_night", () -> cfg().nightEvents.still_night.weight, v -> cfg().nightEvents.still_night.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.bloodMoon.powerFactor", () -> cfg().nightEvents.blood_moon.powerFactor, v -> cfg().nightEvents.blood_moon.powerFactor = v, 1, 10);
        num("nightEvents.bloodMoon.extraPerPlayer", () -> cfg().nightEvents.blood_moon.extraPerPlayer, v -> cfg().nightEvents.blood_moon.extraPerPlayer = (int) Math.round(v), 0, 40);
        bool("nightEvents.hunt.doorBreak", () -> cfg().nightEvents.the_hunt.doorBreak, b -> cfg().nightEvents.the_hunt.doorBreak = b);
        num("nightEvents.meteor.power", () -> cfg().nightEvents.meteor_shower.power, v -> cfg().nightEvents.meteor_shower.power = (float) v, 0, 20);
        bool("nightEvents.meteor.blockDamage", () -> cfg().nightEvents.meteor_shower.blockDamage, b -> cfg().nightEvents.meteor_shower.blockDamage = b);
        num("nightEvents.still.spawnCut", () -> cfg().nightEvents.still_night.spawnCut, v -> cfg().nightEvents.still_night.spawnCut = v, 0, 1);
        // Underground events
        num("nightEvents.weight.bad_air", () -> cfg().nightEvents.bad_air.weight, v -> cfg().nightEvents.bad_air.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.the_swarm", () -> cfg().nightEvents.the_swarm.weight, v -> cfg().nightEvents.the_swarm.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.tremors", () -> cfg().nightEvents.tremors.weight, v -> cfg().nightEvents.tremors.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.the_gloom", () -> cfg().nightEvents.the_gloom.weight, v -> cfg().nightEvents.the_gloom.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.weight.deep_riches", () -> cfg().nightEvents.deep_riches.weight, v -> cfg().nightEvents.deep_riches.weight = (int) Math.round(v), 0, 1000);
        num("nightEvents.undergroundDepth", () -> (double) cfg().nightEvents.undergroundDepth, v -> cfg().nightEvents.undergroundDepth = (int) Math.round(v), 1, 64);
        num("nightEvents.badAir.damage", () -> (double) cfg().nightEvents.bad_air.damage, v -> cfg().nightEvents.bad_air.damage = (float) v, 0, 20);
        num("nightEvents.tremors.debrisChance", () -> cfg().nightEvents.tremors.debrisChance, v -> cfg().nightEvents.tremors.debrisChance = v, 0, 1);
        bool("nightEvents.gloom.darkness", () -> cfg().nightEvents.the_gloom.darkness, b -> cfg().nightEvents.the_gloom.darkness = b);
        num("nightEvents.deepRiches.hasteAmplifier", () -> (double) cfg().nightEvents.deep_riches.hasteAmplifier, v -> cfg().nightEvents.deep_riches.hasteAmplifier = (int) Math.round(v), 0, 5);
        num("rift.resetIntervalTicks", () -> cfg().riftResetIntervalTicks, v -> cfg().riftResetIntervalTicks = (int) Math.round(v), 20, 100_000_000);
        num("rift.resetPadChunks", () -> cfg().riftResetPadChunks, v -> cfg().riftResetPadChunks = (int) Math.round(v), 0, 16);
        num("rift.resetChunksPerTick", () -> cfg().riftResetChunksPerTick, v -> cfg().riftResetChunksPerTick = (int) Math.round(v), 1, 8192);
        num("rift.resetRegionsPerTick", () -> cfg().riftResetRegionsPerTick, v -> cfg().riftResetRegionsPerTick = (int) Math.round(v), 1, 4096);
        num("rift.resetWarnSeconds", () -> cfg().riftResetWarnSeconds, v -> cfg().riftResetWarnSeconds = (int) Math.round(v), 0, 3600);
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(build());
            // Player-level (permission 0): backs the native-dialog menu's feed buttons. Acts only
            // on an anchor within 6 blocks, consuming fuel from the player's own inventory.
            dispatcher.register(Commands.literal("sanctuaryfeed")
                    .then(Commands.argument("type", StringArgument.word())
                            .then(Commands.argument("count", net.minecraft.commands.arguments.IntegerArgument.integer(0, 64))
                                    .executes(safe(SanctuaryCommands::dialogFeed)))));
            // Player-level (permission 0): backs the respawn-choice dialog's paid options.
            dispatcher.register(Commands.literal("sanctuaryrespawn")
                    .then(Commands.argument("choice", StringArgument.word())
                            .executes(safe(ctx -> RespawnChoice.applyChoice(
                                    ctx.getSource().getPlayerOrException(),
                                    StringArgument.getString(ctx, "choice"))))));
            // Player-level (permission 0): backs the respawn picker's "wake at chosen sanctuary"
            // single-option — a free redirect to another of the player's own active anchors.
            dispatcher.register(Commands.literal("sanctuarywake")
                    .then(Commands.argument("anchorId", StringArgument.word())
                            .executes(safe(ctx -> RespawnChoice.wakeAt(
                                    ctx.getSource().getPlayerOrException(),
                                    StringArgument.getString(ctx, "anchorId"))))));
            // Player-level (permission 0): the anchor-rename dialog. Bare form opens the text-input
            // dialog for the nearest owned anchor within 6 blocks; "set <name>" applies it. The
            // owner-or-creative check is enforced server-side here, not just in the dialog.
            dispatcher.register(Commands.literal("sanctuaryrename")
                    .executes(safe(ctx -> anchorRename(ctx, null)))
                    .then(Commands.literal("set")
                            .then(Commands.argument("name", StringArgument.greedyString())
                                    .executes(safe(ctx -> anchorRename(ctx,
                                            StringArgument.getString(ctx, "name")))))));
            // Player-level (permission 0): System 12 repair speed for the nearest OWNED anchor within
            // 6 blocks (or creative). Bare = status; "next" = cycle (the dialog button); or a mode name.
            dispatcher.register(Commands.literal("sanctuaryrepair")
                    .executes(safe(ctx -> anchorRepair(ctx, null)))
                    .then(Commands.argument("mode", StringArgument.word())
                            .suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(
                                    java.util.List.of("off", "slow", "normal", "fast", "turbo", "next"), b)))
                            .executes(safe(ctx -> anchorRepair(ctx, StringArgument.getString(ctx, "mode"))))));
            // Ops: wall-mounted holographic leaderboards for any scoreboard objective.
            dispatcher.register(Commands.literal("sanctuaryboard")
                    .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(Commands.literal("add")
                            .then(Commands.argument("objective", StringArgument.word())
                                    .executes(safe(ctx -> StatBoards.create(
                                            ctx.getSource().getPlayerOrException(),
                                            StringArgument.getString(ctx, "objective"), null)))
                                    .then(Commands.argument("title", StringArgument.greedyString())
                                            .executes(safe(ctx -> StatBoards.create(
                                                    ctx.getSource().getPlayerOrException(),
                                                    StringArgument.getString(ctx, "objective"),
                                                    StringArgument.getString(ctx, "title")))))))
                    .then(Commands.literal("remove")
                            .executes(safe(ctx -> StatBoards.remove(ctx.getSource().getPlayerOrException())))));
            // Player-level: backs the Gravekeeper dialog's summon buttons.
            dispatcher.register(Commands.literal("sanctuarygrave")
                    // Player-level (permission 0): backs the headstone right-click claim/rob.
                    // Bare = the nearest grave within 6 blocks; with an id = that grave. Either
                    // way it runs the SAME Graves.tryClaim path the UseEntityCallback uses, so all
                    // ownership/public/keeper-held/looted/fee/cooldown rules apply unchanged.
                    .then(Commands.literal("claim")
                            .executes(safe(ctx -> graveClaim(ctx, null)))
                            .then(Commands.argument("id", StringArgument.word())
                                    .executes(safe(ctx -> graveClaim(ctx,
                                            StringArgument.getString(ctx, "id"))))))
                    .then(Commands.literal("claimheld")
                            .then(Commands.argument("id", StringArgument.word())
                                    .executes(safe(ctx -> com.k33bz.sanctuary.grave.Graves.claimHeld(
                                            ctx.getSource().getPlayerOrException(),
                                            StringArgument.getString(ctx, "id"), cfg())))))
                    .then(Commands.literal("summon")
                            .then(Commands.argument("id", StringArgument.word())
                                    .executes(safe(ctx -> com.k33bz.sanctuary.grave.Gravekeeper.summon(
                                            ctx.getSource().getPlayerOrException(),
                                            StringArgument.getString(ctx, "id"))))))
                    // UI-facing grave search backing the Gravekeeper "Search" button (and manual
                    // use): bare = list every grave; greedy arg = filter by owner name. Who sees a
                    // position is GraveSearch.showsPlace's call.
                    // Returns TEXT RESULTS (never "unrecognized command"). Permission 0 so the
                    // dialog button — which runs as the clicking player — can invoke it.
                    .then(Commands.literal("search")
                            .executes(safe(ctx -> graveSearch(ctx, null)))
                            .then(Commands.argument("query", StringArgument.greedyString())
                                    .executes(safe(ctx -> graveSearch(ctx,
                                            StringArgument.getString(ctx, "query"))))))
                    // Ops (level 2): force-clear graves into the nearest keeper hold (loot safe).
                    // Default = wild graves only; "includegraveyard" also does in-yard graves.
                    .then(Commands.literal("clearworld")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(safe(ctx -> clearWorld(ctx, false)))
                            .then(Commands.literal("includegraveyard")
                                    .executes(safe(ctx -> clearWorld(ctx, true)))))
                    // Ops (level 2): debug — age a grave (shift its diedAtMs back N real days) to
                    // drive the epitaph-fuzz + flora aging without waiting. Bare = the nearest
                    // grave; with an id = that grave.
                    .then(Commands.literal("setage")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .then(Commands.argument("days", DoubleArgument.doubleArg(0, 100000))
                                    .executes(safe(ctx -> graveSetAge(ctx, null)))
                                    .then(Commands.argument("id", StringArgument.word())
                                            .executes(safe(ctx -> graveSetAge(ctx,
                                                    StringArgument.getString(ctx, "id")))))))
                    // Ops (level 2): debug — run the default-keeper check on demand (normally fires
                    // on SERVER_STARTED). Lets tests drive it without a server restart.
                    .then(Commands.literal("defaultkeeper")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(safe(ctx -> {
                                com.k33bz.sanctuary.grave.Graves.ensureDefaultKeeper(
                                        ctx.getSource().getServer());
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "Default-keeper check run."), true);
                                return 1;
                            })))
                    // Ops (level 2): debug — run the wild-flora migration on demand (normally fires
                    // on SERVER_STARTED). Lets tests drive the 0.8.2.1 cleanup without a restart.
                    .then(Commands.literal("migrateflora")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(safe(ctx -> {
                                com.k33bz.sanctuary.grave.Graves.migrateWildFlora(
                                        ctx.getSource().getServer());
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "Wild-flora migration run."), true);
                                return 1;
                            })))
                    // Ops (level 2): read-only diagnostics — list every consecrated yard (bounds +
                    // center + anchor), its grave count, and the live keeper count + entity positions
                    // per yard, plus the total world grave count. Invaluable for diagnosing keeper
                    // over-spawn and locating graves.
                    .then(Commands.literal("list")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(safe(SanctuaryCommands::graveList)))
                    // Ops (level 2): debug — run the keeper self-heal on demand (normally on
                    // SERVER_STARTED + periodically). Lets tests drive it without a restart.
                    .then(Commands.literal("healkeepers")
                            .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(safe(ctx -> {
                                com.k33bz.sanctuary.grave.Graves.ensureKeepers(
                                        ctx.getSource().getServer());
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "Keeper self-heal run."), true);
                                return 1;
                            }))));
            // Ops: world-age danger pressure readout / re-zero (persisted epoch; external
            // dashboards watch danger.epochTick in the config to lap leaderboard seasons).
            dispatcher.register(Commands.literal("sanctuarydanger")
                    .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(Commands.literal("status").executes(safe(ctx -> {
                        double days = com.k33bz.sanctuary.DangerClock.ageTicks() / 24000.0;
                        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                java.util.Locale.ROOT,
                                "World-age pressure: %.1f PLAYED days (time with a player online) since reset.",
                                days)), false);
                        return 1;
                    })))
                    .then(Commands.literal("reset").executes(safe(ctx -> {
                        com.k33bz.sanctuary.DangerClock.reset();
                        ctx.getSource().sendSuccess(() -> Component.literal(
                                "Danger age re-zeroed and saved."), true);
                        return 1;
                    }))));
            // Ops: define the graveyard for the sanctuary you stand in.
            dispatcher.register(Commands.literal("sanctuarygraveyard")
                    .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(Commands.literal("set")
                            .executes(safe(ctx -> graveyardSet(ctx, 0)))
                            .then(Commands.argument("radius", net.minecraft.commands.arguments.IntegerArgument.integer(4, 32))
                                    .executes(safe(ctx -> graveyardSet(ctx,
                                            net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "radius"))))))
                    .then(Commands.literal("remove")
                            .executes(safe(SanctuaryCommands::graveyardRemove)))
                    // Console-runnable consecration (no player entity needed — RCON/automation).
                    // Floods the pen from <pos> exactly like the survival ritual, so the yard gets
                    // real fence bounds; [owner] assigns ownership by offline-UUID name derivation.
                    .then(Commands.literal("consecrate")
                            .then(Commands.argument("pos",
                                            net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                    .executes(safe(ctx -> graveyardConsecrate(ctx, null)))
                                    .then(Commands.argument("owner", StringArgument.word())
                                            .executes(safe(ctx -> graveyardConsecrate(ctx,
                                                    StringArgument.getString(ctx, "owner"))))))));
            // Ops: manage the resource_world weekly reset (status / manual trigger / cancel / dry-run)
            // and close a rift that opened where it should not have.
            dispatcher.register(Commands.literal("sanctuaryrift")
                    .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(Commands.literal("status").executes(safe(ctx -> {
                        String s = com.k33bz.sanctuary.rift.RiftReset.status(ctx.getSource().getServer());
                        ctx.getSource().sendSuccess(() -> Component.literal("Rift reset: " + s), false);
                        return 1;
                    })))
                    .then(Commands.literal("remove").executes(safe(SanctuaryCommands::riftRemove)))
                    // Re-seed: the gathering world is deleted and regenerated from a new seed at the next
                    // server start (the seed is read while the level is constructed, so it cannot change live).
                    .then(Commands.literal("reseed")
                            .executes(safe(ctx -> riftReseed(ctx, 0L)))
                            .then(Commands.literal("cancel").executes(safe(ctx -> {
                                var store = com.k33bz.sanctuary.rift.RiftStore.get();
                                store.reseedPending = false;
                                store.reseedRequested = 0L;
                                store.save();
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "Rift re-seed cancelled; the gathering world keeps its seed."), true);
                                return 1;
                            })))
                            .then(Commands.argument("seed", net.minecraft.commands.arguments.LongArgument.longArg())
                                    .executes(safe(ctx -> riftReseed(ctx,
                                            net.minecraft.commands.arguments.LongArgument.getLong(ctx, "seed"))))))
                    .then(Commands.literal("reset")
                            .executes(safe(ctx -> {
                                boolean ok = com.k33bz.sanctuary.rift.RiftReset.requestManual(false);
                                ctx.getSource().sendSuccess(() -> Component.literal(ok
                                        ? "Rift reset triggered." : "A rift reset is already in progress."), true);
                                return ok ? 1 : 0;
                            }))
                            .then(Commands.literal("cancel").executes(safe(ctx -> {
                                com.k33bz.sanctuary.rift.RiftReset.requestCancel();
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "Rift reset cancellation requested."), true);
                                return 1;
                            })))
                            .then(Commands.literal("dryrun").executes(safe(ctx -> {
                                boolean ok = com.k33bz.sanctuary.rift.RiftReset.requestManual(true);
                                ctx.getSource().sendSuccess(() -> Component.literal(ok
                                        ? "Rift reset DRY-RUN triggered (logs the clear set, writes nothing)."
                                        : "A rift reset is already in progress."), true);
                                return ok ? 1 : 0;
                            })))));
            // Ops: inspect + drive the night-events schedule (force/skip make it bot-testable).
            dispatcher.register(Commands.literal("sanctuarynight")
                    .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(Commands.literal("status").executes(safe(ctx -> {
                        var sv = ctx.getSource().getServer();
                        long day = Math.floorDiv(sv.overworld().getOverworldClockTime(), 24000L);
                        com.k33bz.sanctuary.event.NightEvent tonight =
                                com.k33bz.sanctuary.event.NightEvents.resolveFor(sv, day, cfg().nightEvents);
                        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                                "Night events %s. Day %d tonight: %s. Active now: %s.",
                                cfg().nightEvents.enabled ? "ON" : "OFF", day, tonight.displayName(),
                                com.k33bz.sanctuary.event.NightEvents.ACTIVE.displayName())), false);
                        return 1;
                    })))
                    .then(Commands.literal("schedule").then(Commands.argument("days",
                            net.minecraft.commands.arguments.IntegerArgument.integer(1, 60)).executes(safe(ctx -> {
                        var sv = ctx.getSource().getServer();
                        long day = Math.floorDiv(sv.overworld().getOverworldClockTime(), 24000L);
                        int n = net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "days");
                        StringBuilder sb = new StringBuilder("Upcoming nights:");
                        for (int i = 0; i < n; i++) {
                            long d = day + i;
                            sb.append("\n  ").append(d).append(": ")
                              .append(com.k33bz.sanctuary.event.NightEvents.resolveFor(sv, d, cfg().nightEvents).displayName());
                        }
                        ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                        return 1;
                    }))))
                    .then(Commands.literal("preview").then(Commands.argument("day",
                            net.minecraft.commands.arguments.LongArgument.longArg(0)).executes(safe(ctx -> {
                        var sv = ctx.getSource().getServer();
                        long d = net.minecraft.commands.arguments.LongArgument.getLong(ctx, "day");
                        com.k33bz.sanctuary.event.NightEvent e =
                                com.k33bz.sanctuary.event.NightEvents.resolveFor(sv, d, cfg().nightEvents);
                        ctx.getSource().sendSuccess(() -> Component.literal("Day " + d + ": " + e.displayName() + " (" + e.key() + ")"), false);
                        return 1;
                    }))))
                    .then(Commands.literal("force").then(Commands.argument("event", StringArgument.word()).executes(safe(ctx -> {
                        long day = Math.floorDiv(ctx.getSource().getServer().overworld().getOverworldClockTime(), 24000L);
                        com.k33bz.sanctuary.event.NightEvent e =
                                com.k33bz.sanctuary.event.NightEvent.parse(StringArgument.getString(ctx, "event"));
                        com.k33bz.sanctuary.event.NightEventStore st = com.k33bz.sanctuary.event.NightEventStore.get();
                        st.skippedDays.remove(day);
                        st.forcedByDay.put(Long.toString(day), e.key());
                        st.activeNightDay = -1; // let the next tick re-arm to the forced event
                        st.save();
                        ctx.getSource().sendSuccess(() -> Component.literal("Forced tonight (day " + day + ") to " + e.displayName() + "."), true);
                        return 1;
                    }))))
                    .then(Commands.literal("skip").executes(safe(ctx -> {
                        long day = Math.floorDiv(ctx.getSource().getServer().overworld().getOverworldClockTime(), 24000L);
                        com.k33bz.sanctuary.event.NightEventStore st = com.k33bz.sanctuary.event.NightEventStore.get();
                        st.forcedByDay.remove(Long.toString(day));
                        st.skippedDays.add(day);
                        st.activeNightDay = -1;
                        st.save();
                        ctx.getSource().sendSuccess(() -> Component.literal("Tonight (day " + day + ") will be ordinary."), true);
                        return 1;
                    }))));
        });
    }

    /**
     * Consecrate a graveyard from the console: flood-fill the fence pen around {@code pos} (the
     * ground level at the yard's center — the scan origin sits two blocks above, where the ritual
     * skull would be) and raise the keeper. Replaces any existing yard on the same anchor, retiring
     * its keeper. No effigy is consumed; this is the admin/automation twin of the survival ritual.
     */
    private static int graveyardConsecrate(CommandContext<CommandSourceStack> ctx, String ownerName)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerLevel level = ctx.getSource().getLevel();
        net.minecraft.core.BlockPos ground =
                net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos");
        SanctuaryConfig cfg = cfg();
        if (Sanctuary.blocksBeyondNearestAnchor(cfg, ground.getX() + 0.5, ground.getZ() + 0.5) > 0) {
            ctx.getSource().sendFailure(Component.literal("Graveyards belong inside a sanctuary."));
            return 0;
        }
        String anchorId = nearestAnchorId(ground.getX(), ground.getZ());
        var scan = com.k33bz.sanctuary.grave.GraveyardRitual.scanPen(level, ground.above(2), cfg);
        if (!scan.ok()) {
            ctx.getSource().sendFailure(Component.literal(scan.error()));
            return 0;
        }
        var store = com.k33bz.sanctuary.grave.Graves.store();
        String fAnchor = anchorId;
        store.yards.stream().filter(y -> y.anchorId.equals(fAnchor)).findFirst().ifPresent(old ->
                com.k33bz.sanctuary.grave.Gravekeeper.retireKeeper(level.getServer(), old));
        store.yards.removeIf(y -> y.anchorId.equals(fAnchor));
        var yard = new com.k33bz.sanctuary.grave.Graves.Yard();
        yard.anchorId = anchorId;
        yard.owner = ownerName == null ? null : com.k33bz.sanctuary.grave.OfflineUuid.of(ownerName).toString();
        yard.dim = level.dimension().identifier().toString();
        yard.x = (scan.minX() + scan.maxX()) / 2;
        yard.y = ground.getY();
        yard.z = (scan.minZ() + scan.maxZ()) / 2;
        yard.radius = scan.radius();
        yard.bMinX = scan.minX();
        yard.bMaxX = scan.maxX();
        yard.bMinZ = scan.minZ();
        yard.bMaxZ = scan.maxZ();
        store.yards.add(yard);
        com.k33bz.sanctuary.grave.Graves.save();
        com.k33bz.sanctuary.grave.Gravekeeper.spawnKeeper(level, yard);
        int spanX = scan.spanX(), spanZ = scan.spanZ();
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Graveyard consecrated %dx%d (fence-bounded%s). The Gravekeeper rises.",
                spanX, spanZ, ownerName == null ? "" : ", owner " + ownerName)), true);
        return 1;
    }

    private static int graveyardSet(CommandContext<CommandSourceStack> ctx, int radius)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        SanctuaryConfig cfg = cfg();
        if (Sanctuary.blocksBeyondNearestAnchor(cfg, player.getX(), player.getZ()) > 0) {
            ctx.getSource().sendFailure(Component.literal("Graveyards belong inside a sanctuary."));
            return 0;
        }
        String anchorId = nearestAnchorId(player.getX(), player.getZ());
        var store = com.k33bz.sanctuary.grave.Graves.store();
        String fAnchor = anchorId;
        store.yards.removeIf(y -> y.anchorId.equals(fAnchor));
        var yard = new com.k33bz.sanctuary.grave.Graves.Yard();
        yard.anchorId = anchorId;
        yard.dim = player.level().dimension().identifier().toString();
        yard.x = player.blockPosition().getX();
        yard.y = player.blockPosition().getY();
        yard.z = player.blockPosition().getZ();
        yard.radius = radius > 0 ? radius : cfg.graveyardDefaultRadius;
        store.yards.add(yard);
        com.k33bz.sanctuary.grave.Graves.save();
        com.k33bz.sanctuary.grave.Gravekeeper.spawnKeeper(
                (net.minecraft.server.level.ServerLevel) player.level(), yard);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Graveyard consecrated (r" + yard.radius + "). The Gravekeeper has arrived."), true);
        return 1;
    }

    private static int graveyardRemove(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        var yard = com.k33bz.sanctuary.grave.Graves.yardNear(player, 32);
        if (yard == null) {
            ctx.getSource().sendFailure(Component.literal("No graveyard within 32 blocks."));
            return 0;
        }
        com.k33bz.sanctuary.grave.Graves.store().yards.remove(yard);
        com.k33bz.sanctuary.grave.Graves.save();
        com.k33bz.sanctuary.grave.Graves.run((net.minecraft.server.level.ServerLevel) player.level(),
                "kill @e[type=minecraft:villager,tag=" + com.k33bz.sanctuary.grave.Gravekeeper.KEEPER_TAG
                        + ",distance=..40]");
        ctx.getSource().sendSuccess(() -> Component.literal("Graveyard deconsecrated."), true);
        return 1;
    }

    /**
     * Headstone-claim backend (permission 0): the command twin of the right-click on a grave's
     * interaction hitbox. With an explicit id, resolves that grave; otherwise picks the NEAREST
     * grave (in this dimension) within 6 blocks of the player. It then calls the SAME
     * {@link com.k33bz.sanctuary.grave.Graves#tryClaim} path the {@code UseEntityCallback} uses,
     * so every rule is enforced identically — owner-only until public, public-robbery credits
     * {@code sanct_robbed} and logs {@code robbery:true}, looted graves say "only memories",
     * the in-graveyard claim fee, and the 1s per-grave cooldown. This is purely an alternate
     * trigger for the already-gated action; it grants no access the rules wouldn't already allow.
     */
    private static int graveClaim(CommandContext<CommandSourceStack> ctx, String id)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        SanctuaryConfig cfg = cfg();
        if (!cfg.gravesEnabled) {
            ctx.getSource().sendFailure(Component.literal("Graves are disabled."));
            return 0;
        }
        com.k33bz.sanctuary.grave.Graves.Grave grave;
        if (id != null) {
            grave = com.k33bz.sanctuary.grave.Graves.byId(id);
            if (grave == null) {
                ctx.getSource().sendFailure(Component.literal("No grave with id '" + id + "'."));
                return 0;
            }
            // Claiming by id must honour the SAME gates as the headstone right-click and the bare
            // branch below: keeper-held graves have no in-world headstone and carry a separate
            // fee/gate, and a grave is only reachable in its own dimension within 6 blocks. Without
            // this an id (/sanctuarygrave search shows those of public graves) reclaims keeper-held loot
            // fee-free and robs remote public graves without ever walking to them.
            if (grave.heldByKeeper) {
                ctx.getSource().sendFailure(Component.literal(
                        "That grave is held by a keeper — use /sanctuarygrave claimheld."));
                return 0;
            }
            String reachDim = player.level().dimension().identifier().toString();
            double rdx = grave.x - player.getX(), rdy = grave.y - player.getY(), rdz = grave.z - player.getZ();
            if (!reachDim.equals(grave.dim) || rdx * rdx + rdy * rdy + rdz * rdz > 6 * 6) {
                ctx.getSource().sendFailure(Component.literal("That grave is out of reach."));
                return 0;
            }
        } else {
            // Nearest grave to the player, in the same dimension, within 6 blocks — the same reach
            // the interaction hitbox affords. Keeper-held graves have no in-world headstone, so
            // (like the right-click) they are not reachable here; use /sanctuarygrave claimheld.
            grave = nearestReachableGrave(player, 6 * 6);
            if (grave == null) {
                ctx.getSource().sendFailure(Component.literal("No grave within reach."));
                return 0;
            }
        }
        // Same gated action as the headstone right-click.
        com.k33bz.sanctuary.grave.Graves.tryClaim(player, grave, cfg);
        return 1;
    }

    /** Ops read-only: list every consecrated yard (bounds/center/anchor), grave counts, and the live
     *  keeper population + positions per yard, plus the world grave total. */
    private static int graveList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(() -> Component.literal("Graveyards + keepers:"), false);
        for (String line : com.k33bz.sanctuary.grave.Graves.describeYardsAndKeepers(src.getServer())) {
            src.sendSuccess(() -> Component.literal("  " + line), false);
        }
        return 1;
    }

    /** UI-facing grave search (permission 0): text results by owner-name filter, or all graves. */
    private static int graveSearch(CommandContext<CommandSourceStack> ctx, String rawQuery) {
        CommandSourceStack src = ctx.getSource();
        // Strip the dialog-template sentinel (see Gravekeeper search input).
        String query = rawQuery != null && rawQuery.startsWith("*") ? rawQuery.substring(1) : rawQuery;
        List<String> results = com.k33bz.sanctuary.grave.Graves.searchGraves(query,
                src.getPlayer() == null ? null : src.getPlayer().getUUID().toString(),
                Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(src));
        boolean filtering = query != null && !query.isBlank();
        if (results.isEmpty()) {
            src.sendSuccess(() -> Component.literal(filtering
                    ? "No graves match \"" + query.trim() + "\"." : "No graves recorded."), false);
            return 0;
        }
        String header = filtering
                ? "Graves matching \"" + query.trim() + "\" (" + results.size() + "):"
                : "All graves (" + results.size() + "):";
        src.sendSuccess(() -> Component.literal(header), false);
        int shown = Math.min(results.size(), com.k33bz.sanctuary.grave.GraveSearch.MAX_LINES);
        for (String line : results.subList(0, shown)) {
            src.sendSuccess(() -> Component.literal("  " + line), false);
        }
        if (results.size() > shown) {
            src.sendSuccess(() -> Component.literal("  " + (results.size() - shown)
                    + " more. Search for an owner's name to narrow it down."), false);
        }
        return 1;
    }

    /** Op: close the rift nearest to the command's position, both ends, for good. */
    private static int riftRemove(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        var gone = com.k33bz.sanctuary.rift.RiftPortals.removeNearest(src.getLevel(), src.getPosition());
        if (gone.isEmpty()) {
            src.sendFailure(Component.literal("No rift within "
                    + (int) com.k33bz.sanctuary.rift.RiftPortals.REMOVE_RANGE + " blocks."));
            return 0;
        }
        for (var r : gone) {
            src.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                    "Removed the rift at %d, %d, %d in %s (opened by %s).", r.x, r.y, r.z, r.dim, r.owner)), true);
        }
        src.sendSuccess(() -> Component.literal("Its blocks still stand, but no rift will open there again."
                + " Anyone who used it to get in needs another rift to get out."), false);
        return gone.size();
    }

    /** Admin force-clear: move loot-bearing graves to the nearest keeper hold; delete empties. */
    private static int clearWorld(CommandContext<CommandSourceStack> ctx, boolean includeGraveyard) {
        var result = com.k33bz.sanctuary.grave.Graves.clearWorld(
                ctx.getSource().getServer(), includeGraveyard);
        if (result == null) {
            ctx.getSource().sendFailure(Component.literal(
                    "No graveyard exists — nowhere to hold the loot. Consecrate one first."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Cleared graves: %d moved to the keeper's hold (%s), %d empty removed.%s",
                result.movedToHold(),
                result.holdYard() == null ? "no hold" : "yard " + result.holdYard(),
                result.removed(),
                includeGraveyard ? " (graveyard graves included)" : " (wild graves only)")), true);
        return 1;
    }

    /** Debug: age a grave by shifting its diedAtMs back N real days (drives epitaph/flora aging). */
    private static int graveSetAge(CommandContext<CommandSourceStack> ctx, String id)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        double days = DoubleArgument.getDouble(ctx, "days");
        com.k33bz.sanctuary.grave.Graves.Grave grave;
        if (id != null) {
            grave = com.k33bz.sanctuary.grave.Graves.byId(id);
        } else {
            net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
            grave = nearestReachableGrave(player, 8 * 8);
        }
        if (grave == null) {
            ctx.getSource().sendFailure(Component.literal("No grave found to age."));
            return 0;
        }
        grave.diedAtMs = System.currentTimeMillis() - (long) (days * 86_400_000.0);
        grave.floraStage = null;   // force a flora + epitaph re-render on the next sweep
        grave.epitaphTier = null;
        com.k33bz.sanctuary.grave.Graves.save();
        final String gid = grave.id;
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Aged grave %s to %.1f days old.", gid, days)), true);
        return 1;
    }

    // --- shared nearest-entity scans (extracted from duplicated command backends) ---

    /** Id of the anchor nearest {@code (refX, refZ)} in the XZ plane (unbounded); "config" if none.
     *  A placed anchor without an id resolves to "legacy". */
    private static String nearestAnchorId(double refX, double refZ) {
        String id = "config";
        double bestSq = Double.MAX_VALUE;
        for (var a : com.k33bz.sanctuary.anchor.AnchorState.get().anchors) {
            double dx = a.x - refX, dz = a.z - refZ;
            double sq = dx * dx + dz * dz;
            if (sq < bestSq) {
                bestSq = sq;
                id = a.id != null ? a.id : "legacy";
            }
        }
        return id;
    }

    /** Placed anchor nearest the player within {@code radiusSq} (3D, scaling dimension only: an anchor
     *  can't be fed or renamed from another dimension or from far below), optionally passing
     *  {@code filter}; null if none in range. Entries without a recorded height ignore Y. */
    private static com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor nearestAnchorWithin(
            net.minecraft.server.level.ServerPlayer player, double radiusSq,
            java.util.function.Predicate<com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor> filter) {
        com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = null;
        double bestSq = radiusSq;
        if (!cfg().isScalingDimension(player.level())) {
            return null;
        }
        for (var a : com.k33bz.sanctuary.anchor.AnchorState.get().anchors) {
            double dx = a.x - player.getX(), dz = a.z - player.getZ();
            double dy = a.isLegacy() ? 0.0 : a.y + 0.5 - player.getEyeY();
            double sq = dx * dx + dy * dy + dz * dz;
            if (sq < bestSq && (filter == null || filter.test(a))) {
                bestSq = sq;
                best = a;
            }
        }
        return best;
    }

    /** Reachable (non-held, same-dim) grave nearest the player within {@code radiusSq} (3D); null if none. */
    private static com.k33bz.sanctuary.grave.Graves.Grave nearestReachableGrave(
            net.minecraft.server.level.ServerPlayer player, double radiusSq) {
        String dim = player.level().dimension().identifier().toString();
        com.k33bz.sanctuary.grave.Graves.Grave best = null;
        double bestSq = radiusSq;
        for (com.k33bz.sanctuary.grave.Graves.Grave g : com.k33bz.sanctuary.grave.Graves.store().graves) {
            if (g.heldByKeeper || !dim.equals(g.dim)) {
                continue;
            }
            double dx = g.x - player.getX(), dy = g.y - player.getY(), dz = g.z - player.getZ();
            double sq = dx * dx + dy * dy + dz * dz;
            if (sq < bestSq) {
                bestSq = sq;
                best = g;
            }
        }
        return best;
    }

    /** Feed the nearest anchor from the executing player's inventory (dialog button backend). */
    private static int dialogFeed(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        String type = StringArgument.getString(ctx, "type");
        int count = net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "count");

        // nearest placed anchor within 6 blocks
        com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = nearestAnchorWithin(player, 6 * 6, null);
        if (best == null) {
            ctx.getSource().sendFailure(Component.literal("No sanctuary anchor within reach."));
            return 0;
        }
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(best.x, best.y, best.z);

        if (!type.equals("status") && count > 0) {
            net.minecraft.world.item.Item item = switch (type) {
                case "emerald" -> net.minecraft.world.item.Items.EMERALD;
                case "block" -> net.minecraft.world.item.Items.EMERALD_BLOCK;
                case "egg" -> net.minecraft.world.item.Items.DRAGON_EGG;
                default -> null;
            };
            if (item == null) {
                return 0;
            }
            // find a matching stack in the player's inventory and feed from it
            net.minecraft.world.item.ItemStack found = net.minecraft.world.item.ItemStack.EMPTY;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                net.minecraft.world.item.ItemStack st = player.getInventory().getItem(i);
                if (st.is(item)) {
                    found = st;
                    break;
                }
            }
            if (found.isEmpty()) {
                String label = switch (type) {
                    case "block" -> "emerald blocks";
                    case "egg" -> "dragon eggs";
                    default -> "emeralds";
                };
                player.sendOverlayMessage(Component.literal("You have no " + label + ".")
                        .withStyle(net.minecraft.ChatFormatting.YELLOW));
            } else {
                com.k33bz.sanctuary.anchor.AnchorUpkeep.feed(player, pos, best, found,
                        Math.min(count, found.getCount()));
            }
        }
        // re-open with fresh numbers (this is the dialog's "refresh")
        com.k33bz.sanctuary.anchor.AnchorDialog.open(player, pos, best);
        return 1;
    }

    /**
     * Anchor rename backend (permission 0). Resolves the nearest anchor within 6 blocks the player
     * may rename (owner by UUID, or creative). {@code name == null} opens the text-input dialog;
     * a non-null name (from {@code set $(name)}) trims to 24 chars, strips section signs, applies,
     * and re-opens the anchor menu. Blank clears the name.
     */
    private static int anchorRename(CommandContext<CommandSourceStack> ctx, String name)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = nearestAnchorWithin(player, 6 * 6,
                a -> com.k33bz.sanctuary.anchor.AnchorDialog.canRename(player, a));
        if (best == null) {
            player.sendOverlayMessage(Component.literal("No sanctuary of yours within reach to name.")
                    .withStyle(net.minecraft.ChatFormatting.YELLOW));
            return 0;
        }
        if (name == null) {
            com.k33bz.sanctuary.anchor.AnchorDialog.openRename(player, best);
            return 1;
        }
        if (name.startsWith("*")) {
            name = name.substring(1); // dialog-template sentinel (see AnchorDialog rename input)
        }
        best.name = com.k33bz.sanctuary.anchor.AnchorRules.cleanName(name);
        com.k33bz.sanctuary.anchor.AnchorState.get().save();
        player.sendOverlayMessage(Component.literal(best.name == null
                        ? "The sanctuary's name was cleared."
                        : "This sanctuary is now \"" + best.name + "\".")
                .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        // Reflect the new label immediately; the periodic sweep also keeps it fresh.
        com.k33bz.sanctuary.anchor.AnchorUpkeep.refreshLabel(ctx.getSource().getServer(), best);
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(best.x, best.y, best.z);
        com.k33bz.sanctuary.anchor.AnchorDialog.open(player, pos, best);
        return 1;
    }

    /**
     * System 12 owner control: show or change the repair speed of the nearest owned sanctuary. The
     * owner-or-creative check is enforced here, server-side, not just by hiding the dialog button.
     */
    private static int anchorRepair(CommandContext<CommandSourceStack> ctx, String mode)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = nearestAnchorWithin(player, 6 * 6,
                a -> com.k33bz.sanctuary.anchor.AnchorDialog.canRename(player, a));
        if (best == null) {
            player.sendOverlayMessage(Component.literal("No sanctuary of yours within reach.")
                    .withStyle(net.minecraft.ChatFormatting.YELLOW));
            return 0;
        }
        com.k33bz.sanctuary.anchor.BaseRepairRules.Mode current = com.k33bz.sanctuary.anchor.BaseRepair.modeOf(best);
        if (mode != null) {
            com.k33bz.sanctuary.anchor.BaseRepairRules.Mode chosen = mode.equalsIgnoreCase("next")
                    ? current.next() : com.k33bz.sanctuary.anchor.BaseRepairRules.Mode.parse(mode, null);
            if (chosen == null) {
                ctx.getSource().sendFailure(Component.literal("Repair speed is one of: off, slow, normal, fast, turbo."));
                return 0;
            }
            best.repairMode = chosen.name();
            com.k33bz.sanctuary.anchor.AnchorState.get().save();
            current = chosen;
        }
        player.sendOverlayMessage(Component.literal("Repairs: " + current.label() + " — "
                        + com.k33bz.sanctuary.anchor.BaseRepair.queued(best) + " block(s) waiting")
                .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        if (mode != null && mode.equalsIgnoreCase("next") && cfg().anchorDialogMenu) {
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(best.x, best.y, best.z);
            com.k33bz.sanctuary.anchor.AnchorDialog.open(player, pos, best); // reopen with the new label
        }
        return 1;
    }

    /**
     * System 12 admin report: the gamerules and settings that decide what can damage a base, and
     * the repair state of every anchor. Leaf decay and ice melt have no gamerule and are never
     * repaired (they loop); they're listed so an admin knows that's deliberate.
     */
    private static int healReport(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        net.minecraft.server.level.ServerLevel level = src.getServer().overworld();
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("Base repair: " + (cfg().baseRepairEnabled ? "ON" : "OFF")
                + " (default speed " + cfg().baseRepairDefaultMode + ", " + com.k33bz.sanctuary.anchor.BaseRepair.queuedTotal()
                + " block(s) journaled)");
        lines.add("Gamerules (overworld):");
        // Reflective on purpose: gamerule constants get renamed between MC versions (26.x went
        // snake_case), and a report must never be the reason the mod fails to compile or boot.
        java.util.regex.Pattern wanted = java.util.regex.Pattern.compile(
                "MOB_GRIEFING|.*FIRE.*|.*TNT.*|.*EXPLOSION.*|.*BLOCK_DROPS.*|.*DECAY.*");
        for (java.lang.reflect.Field f : net.minecraft.world.level.gamerules.GameRules.class.getFields()) {
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !wanted.matcher(f.getName()).matches()) {
                continue;
            }
            try {
                Object rule = f.get(null);
                Object value = null;
                for (java.lang.reflect.Method m : level.getGameRules().getClass().getMethods()) {
                    if (m.getName().equals("get") && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isInstance(rule)) {
                        value = m.invoke(level.getGameRules(), rule);
                        break;
                    }
                }
                if (value != null) {
                    lines.add("  " + f.getName().toLowerCase(java.util.Locale.ROOT) + " = " + value);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // a rule we can't read is simply not listed
            }
        }
        lines.add("Sanctuary: creeperTerrainProtection=" + cfg().creeperTerrainProtection
                + ", endermanCloneNotSteal=" + cfg().endermanCloneNotSteal);
        lines.add("Not repaired by design: leaf decay, ice/snow melt (no gamerule; restoring them loops).");
        if (cfg().flanIntegration && com.k33bz.sanctuary.anchor.FlanIntegration.available()) {
            String flags = com.k33bz.sanctuary.anchor.FlanIntegration.globalFlagsSummary(level);
            lines.add("Flan globals: " + (flags == null ? "(unreadable)" : flags));
        } else {
            lines.add("Flan: not installed/disabled — anchor cores have NO claim protection.");
        }
        long now = level.getGameTime();
        for (var a : com.k33bz.sanctuary.anchor.AnchorState.get().anchors) {
            lines.add(String.format(java.util.Locale.ROOT, "  %s %s (%s): %s, repairs %s, %d waiting, claim %s",
                    com.k33bz.sanctuary.anchor.AnchorState.shortId(a.id),
                    a.name == null ? "" : "\"" + a.name + "\"",
                    a.owner == null ? "server" : a.owner,
                    a.isActive(now) ? "active" : "DORMANT",
                    com.k33bz.sanctuary.anchor.BaseRepair.modeOf(a).label(),
                    com.k33bz.sanctuary.anchor.BaseRepair.queued(a),
                    a.flanClaimId == null ? "none recorded" : com.k33bz.sanctuary.anchor.AnchorState.shortId(a.flanClaimId)));
        }
        for (String line : lines) {
            src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("sanctuary")
                .requires(Commands.<CommandSourceStack>hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").executes(safe(SanctuaryCommands::list)))
                .then(Commands.literal("get")
                        .then(Commands.argument("key", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(NUM.keySet(), b)))
                                .executes(safe(SanctuaryCommands::get))))
                .then(Commands.literal("set")
                        .then(Commands.argument("key", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(NUM.keySet(), b)))
                                .then(Commands.argument("value", DoubleArgument.doubleArg())
                                        .executes(safe(SanctuaryCommands::set)))))
                .then(Commands.literal("toggle")
                        .then(Commands.argument("system", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(BOOL.keySet(), b)))
                                .executes(safe(SanctuaryCommands::toggle))))
                .then(Commands.literal("heal")
                        .then(Commands.literal("report").executes(safe(SanctuaryCommands::healReport))))
                .then(Commands.literal("save").executes(safe(SanctuaryCommands::save)))
                .then(Commands.literal("reload").executes(safe(SanctuaryCommands::reload)))
                .then(Commands.literal("cap")
                        .then(Commands.literal("get")
                                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                        .executes(safe(SanctuaryCommands::capGet))))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                        .then(Commands.argument("cap", net.minecraft.commands.arguments.IntegerArgument.integer(0, 100))
                                                .executes(safe(SanctuaryCommands::capSet))))))
                .then(Commands.literal("metrics")
                        .then(Commands.literal("top").executes(safe(SanctuaryCommands::metricsTop)))
                        .then(Commands.literal("clear").executes(safe(SanctuaryCommands::metricsClear))))
                .then(Commands.literal("crystal")
                        .then(Commands.literal("give").executes(safe(SanctuaryCommands::crystalGive))))
                .then(Commands.literal("essence")
                        .then(Commands.literal("give").executes(safe(SanctuaryCommands::essenceGive))))
                // Debug backends for the crafted-sanctuary chain (bot harness drives these; the
                // crafting grid + item-in-cauldron don't bridge cleanly through ViaProxy).
                .then(Commands.literal("membrane")
                        .then(Commands.literal("give")
                                .then(Commands.literal("raw").executes(safe(c -> membraneGive(c, true))))
                                .then(Commands.literal("cooked").executes(safe(c -> membraneGive(c, false))))))
                .then(Commands.literal("testcook")
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(safe(SanctuaryCommands::testCook))))
                .then(Commands.literal("danger")
                        .then(Commands.literal("status").executes(safe(SanctuaryCommands::dangerStatus)))
                        .then(Commands.literal("reset").executes(safe(SanctuaryCommands::dangerReset))))
                .then(Commands.literal("anchor")
                        .then(Commands.literal("time")
                                .then(Commands.literal("add")
                                        .then(Commands.argument("hours", DoubleArgument.doubleArg(-100000, 100000))
                                                .executes(safe(c -> anchorTime(c, false, null)))
                                                .then(Commands.argument("ownerId", StringArgument.greedyString())
                                                        .executes(safe(c -> anchorTime(c, false,
                                                                StringArgument.getString(c, "ownerId")))))))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("hours", DoubleArgument.doubleArg(0, 100000))
                                                .executes(safe(c -> anchorTime(c, true, null)))
                                                .then(Commands.argument("ownerId", StringArgument.greedyString())
                                                        .executes(safe(c -> anchorTime(c, true,
                                                                StringArgument.getString(c, "ownerId")))))))
                        )
                        .then(Commands.literal("exempt").executes(safe(SanctuaryCommands::anchorExempt)))
                        .then(Commands.literal("list").executes(safe(SanctuaryCommands::anchorList))
                                .then(Commands.argument("filter", StringArgument.greedyString())
                                        .executes(safe(SanctuaryCommands::anchorList))))
                        .then(Commands.literal("clear").executes(safe(SanctuaryCommands::anchorClear)))
                        .then(Commands.literal("add")
                                .then(Commands.argument("x", DoubleArgument.doubleArg())
                                        .then(Commands.argument("z", DoubleArgument.doubleArg())
                                                .then(Commands.argument("radius", DoubleArgument.doubleArg(0))
                                                        .executes(safe(SanctuaryCommands::anchorAdd)))))));
    }

    /**
     * Admin time management. {@code add} offsets the charge (negative drains); {@code set} pins
     * remaining hours exactly. Targets the nearest anchor within 16 blocks, or — given an id
     * argument — every anchor whose owner UUID starts with it (the 8-char id from the menus) or
     * whose owner name matches. Exempt anchors are skipped (flip them with /sanctuary anchor
     * exempt first).
     */
    private static int anchorTime(CommandContext<CommandSourceStack> ctx, boolean set, String ownerSel)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        double hours = DoubleArgument.getDouble(ctx, "hours");
        long now = ctx.getSource().getServer().overworld().getGameTime();
        com.k33bz.sanctuary.anchor.AnchorState state = com.k33bz.sanctuary.anchor.AnchorState.get();

        java.util.List<com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor> targets = new java.util.ArrayList<>();
        if (ownerSel != null) {
            for (var a : state.anchors) {
                if (com.k33bz.sanctuary.anchor.AnchorState.matches(a, ownerSel)) {
                    targets.add(a);
                }
            }
        } else {
            net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
            com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = nearestAnchorWithin(player, 16 * 16, null);
            if (best != null) {
                targets.add(best);
            }
        }
        if (targets.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal(ownerSel == null
                    ? "No placed anchor within 16 blocks." : "No anchors match '" + ownerSel + "'."));
            return 0;
        }
        int changed = 0;
        for (var a : targets) {
            if (a.isExempt()) {
                continue; // eternal — /sanctuary anchor exempt to make it fueled first
            }
            long expiry = set ? now + (long) (hours * 72000.0)
                    : Math.max(a.expiry, now) + (long) (hours * 72000.0);
            a.expiry = Math.max(now, expiry); // <= now means dormant right now
            changed++;
            String msg = String.format(java.util.Locale.ROOT, "  (%.0f, %.0f) %s — now %s [%.1fh]",
                    a.x, a.z, a.owner == null ? "server" : a.owner,
                    com.k33bz.sanctuary.anchor.AnchorUpkeep.remaining(a, now)[0], a.hoursLeft(now));
            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
        }
        if (changed > 0) {
            state.save();
            int n = changed;
            ctx.getSource().sendSuccess(() -> Component.literal(n + " anchor(s) updated."), true);
        } else {
            ctx.getSource().sendFailure(Component.literal(
                    "Matched only eternal anchors — use /sanctuary anchor exempt to make them fueled first."));
        }
        return changed;
    }

    /** Toggle upkeep exemption on the placed anchor nearest the executing player (within 16 blocks). */
    private static int anchorExempt(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        com.k33bz.sanctuary.anchor.AnchorState state = com.k33bz.sanctuary.anchor.AnchorState.get();
        com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor best = null;
        double bestSq = 16 * 16;
        for (com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor a : state.anchors) {
            double dx = a.x - player.getX(), dz = a.z - player.getZ();
            if (dx * dx + dz * dz < bestSq) {
                bestSq = dx * dx + dz * dz;
                best = a;
            }
        }
        if (best == null) {
            ctx.getSource().sendFailure(Component.literal("No placed anchor within 16 blocks."));
            return 0;
        }
        if (best.isExempt()) {
            best.expiry = player.level().getGameTime() + (long) (cfg().anchorStartHours * 72000.0);
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "Anchor is now fueled (upkeep applies, starting charge granted)."), true);
        } else {
            best.expiry = -1L;
            ctx.getSource().sendSuccess(() -> Component.literal("Anchor is now eternal (upkeep exempt)."), true);
        }
        state.save();
        return 1;
    }

    private static int capGet(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
        String uuid = player.getUUID().toString();
        int cap = com.k33bz.sanctuary.anchor.PlayerProgress.capOf(uuid, cfg().anchorCapBase);
        int owned = com.k33bz.sanctuary.anchor.AnchorState.get().countOwnedBy(uuid);
        int req = com.k33bz.sanctuary.anchor.PlayerProgress.requiredTierForNextRaise(uuid, cfg().anchorCapBase);
        String next = cap >= cfg().anchorCapMax ? "admin only"
                : (req <= 0 ? "any Warden" : com.k33bz.sanctuary.MobDifficulty.tierName(req) + "+ Warden");
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "%s: %d/%d anchors bound (next raise: %s)",
                player.getGameProfile().name(), owned, cap, next)), false);
        return 1;
    }

    private static int capSet(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
        int cap = net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "cap");
        com.k33bz.sanctuary.anchor.PlayerProgress.setCap(player.getUUID().toString(), cap);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "%s's anchor cap set to %d.", player.getGameProfile().name(), cap)), true);
        return 1;
    }

    /** The busiest 64-block kill cells — a spawner-heavy hotspot is somebody's farm. */
    private static int metricsTop(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        var top = com.k33bz.sanctuary.metrics.KillMetrics.top(10);
        if (top.isEmpty()) {
            src.sendSuccess(() -> Component.literal("No kills recorded yet."), false);
            return 1;
        }
        src.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Kill hotspots (%d cells tracked, %d-block bins):",
                com.k33bz.sanctuary.metrics.KillMetrics.size(),
                com.k33bz.sanctuary.metrics.KillMetrics.CELL_SIZE)), false);
        for (var e : top) {
            var c = e.getValue();
            src.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                    "  %s — %d kills (%d by players, %d spawner-born, %d XP paid)",
                    e.getKey(), c.kills, c.playerKills, c.spawnerBorn, c.xp)), false);
        }
        return 1;
    }

    private static int metricsClear(CommandContext<CommandSourceStack> ctx) {
        com.k33bz.sanctuary.metrics.KillMetrics.clear();
        ctx.getSource().sendSuccess(() -> Component.literal("Kill metrics cleared."), true);
        return 1;
    }

    /** Mark the gathering world for deletion and a new seed at the next start ({@code seed} 0 = random). */
    private static int riftReseed(CommandContext<CommandSourceStack> ctx, long seed) {
        var store = com.k33bz.sanctuary.rift.RiftStore.get();
        store.reseedPending = true;
        store.reseedRequested = seed;
        store.save();
        ctx.getSource().sendSuccess(() -> Component.literal("Rift re-seed requested ("
                + (seed == 0L ? "random seed" : "seed " + seed)
                + "). The gathering world is deleted and regenerated at the next server start."), true);
        return 1;
    }

    /** Hand the executing player a Sanctuary Crystal (for testing/admin seeding). */
    private static int crystalGive(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        boolean added = player.getInventory().add(com.k33bz.sanctuary.anchor.SanctuaryCrystal.create());
        if (!added) {
            player.drop(com.k33bz.sanctuary.anchor.SanctuaryCrystal.create(), false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Gave 1 Sanctuary Crystal."), true);
        return 1;
    }

    private static int essenceGive(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        boolean added = player.getInventory().add(com.k33bz.sanctuary.anchor.WildEssence.create());
        if (!added) {
            player.drop(com.k33bz.sanctuary.anchor.WildEssence.create(), false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Gave 1 Wild Essence."), true);
        return 1;
    }

    /** Hand the player a Raw or cooked Wild Membrane (debug backend for the bot harness). */
    private static int membraneGive(CommandContext<CommandSourceStack> ctx, boolean raw)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        java.util.function.Supplier<net.minecraft.world.item.ItemStack> make = raw
                ? com.k33bz.sanctuary.anchor.WildMembrane::createRaw
                : com.k33bz.sanctuary.anchor.WildMembrane::create;
        if (!player.getInventory().add(make.get())) {
            player.drop(make.get(), false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        String which = raw ? "Raw " : "";
        ctx.getSource().sendSuccess(() -> Component.literal("Gave 1 " + which + "Wild Membrane."), true);
        return 1;
    }

    /**
     * Force the lava-cauldron temper at a position: if a Raw Wild Membrane item entity sits over a
     * LAVA cauldron there, run it to completion immediately (for the bot harness — it can't wait out
     * the natural cook timer reliably through ViaProxy). Reports what it found.
     */
    private static int testCook(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        net.minecraft.core.BlockPos pos =
                net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos");
        if (!(src.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            src.sendFailure(Component.literal("Not a server level."));
            return 0;
        }
        boolean cooked = com.k33bz.sanctuary.anchor.LavaCauldronCook.forceCook(level, pos, cfg());
        if (cooked) {
            src.sendSuccess(() -> Component.literal("Tempered a Raw Wild Membrane at " + pos + "."), true);
            return 1;
        }
        src.sendFailure(Component.literal(
                "No Raw Wild Membrane over a lava cauldron at " + pos + "."));
        return 0;
    }

    /** The world-age pressure: days accrued since the epoch and the multiplier it produces. */
    private static int dangerStatus(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        long age = com.k33bz.sanctuary.DangerClock.ageTicks();
        double days = age / 24000.0;
        float atSanctuary = SurvivalLogic.worldDangerMultiplier(
                src.getServer().overworld().getDifficulty().getId(), age, 0.0, cfg().danger);
        String msg = String.format(java.util.Locale.ROOT,
                "World-age danger: %.1f played days since last reset -> x%.2f inside a sanctuary (cap x%.1f)",
                days, atSanctuary, cfg().danger.maxMultiplier);
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    /** Re-zero the age pressure without touching the world clock. Persists immediately. */
    private static int dangerReset(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        com.k33bz.sanctuary.DangerClock.reset();
        src.sendSuccess(() -> Component.literal(
                "World-age danger reset — the world feels young again (saved to config)."), true);
        return 1;
    }

    /** Wraps a handler so any exception is logged with a full trace and reported, instead of a bare
     * "An unexpected error occurred" from the vanilla dispatcher. */
    private static Command<CommandSourceStack> safe(Command<CommandSourceStack> inner) {
        return ctx -> {
            try {
                return inner.run(ctx);
            } catch (Exception e) {
                Sanctuary.LOGGER.error("[sanctuary] command failed", e);
                ctx.getSource().sendFailure(Component.literal("sanctuary error: " + e));
                return 0;
            }
        };
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(() -> Component.literal("XP Vitality — live config:"), false);
        for (Map.Entry<String, BoolKnob> e : BOOL.entrySet()) {
            src.sendSuccess(() -> Component.literal("  [system] " + e.getKey() + " = " + e.getValue().get().getAsBoolean()), false);
        }
        for (Map.Entry<String, NumKnob> e : NUM.entrySet()) {
            src.sendSuccess(() -> Component.literal("  " + e.getKey() + " = " + e.getValue().get().getAsDouble()), false);
        }
        return 1;
    }

    private static int get(CommandContext<CommandSourceStack> ctx) {
        String key = StringArgument.getString(ctx, "key");
        NumKnob k = NUM.get(key);
        if (k == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown key: " + key));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(key + " = " + k.get().getAsDouble()), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) {
        String key = StringArgument.getString(ctx, "key");
        double value = DoubleArgument.getDouble(ctx, "value");
        NumKnob k = NUM.get(key);
        if (k == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown key: " + key));
            return 0;
        }
        if (value < k.min() || value > k.max()) {
            ctx.getSource().sendFailure(Component.literal(key + " must be within [" + k.min() + ", " + k.max() + "]"));
            return 0;
        }
        k.set().accept(value);
        double applied = k.get().getAsDouble();
        ctx.getSource().sendSuccess(() -> Component.literal(key + " = " + applied + " (live; use /sanctuary save to persist)"), true);
        return 1;
    }

    private static int toggle(CommandContext<CommandSourceStack> ctx) {
        String system = StringArgument.getString(ctx, "system");
        BoolKnob k = BOOL.get(system);
        if (k == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown system: " + system));
            return 0;
        }
        boolean next = !k.get().getAsBoolean();
        k.set().accept(next);
        ctx.getSource().sendSuccess(() -> Component.literal("System '" + system + "' " + (next ? "ENABLED" : "DISABLED") + " (live)"), true);
        return 1;
    }

    private static int save(CommandContext<CommandSourceStack> ctx) {
        cfg().save();
        ctx.getSource().sendSuccess(() -> Component.literal("Saved config to " + SanctuaryConfig.path()), true);
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        try {
            Sanctuary.CONFIG = SanctuaryConfig.read(SanctuaryConfig.path());
        } catch (java.io.IOException | RuntimeException e) {
            Sanctuary.LOGGER.error("[sanctuary] Reload failed; the running config stays active", e);
            String why = String.valueOf(e.getMessage()).lines().findFirst().orElse("");
            ctx.getSource().sendFailure(Component.literal("Reload FAILED, the running config stays active. "
                    + SanctuaryConfig.path() + " was not changed; fix it and reload again: " + why));
            return 0;
        }
        XpPassThrough.refresh();
        ctx.getSource().sendSuccess(() -> Component.literal("Reloaded config from disk."), true);
        return 1;
    }

    private static int anchorList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        String filter;
        try {
            filter = StringArgument.getString(ctx, "filter");
        } catch (IllegalArgumentException e) {
            filter = null;
        }
        src.sendSuccess(() -> Component.literal("Sanctuary anchors:"), false);
        List<SanctuaryConfig.Anchor> anchors = cfg().anchors;
        if (filter == null && anchors != null) {
            for (SanctuaryConfig.Anchor a : anchors) {
                src.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                        "  config (%.0f, %.0f) r=%.0f — global (server-owned)", a.x, a.z, a.safeRadius)), false);
            }
        }
        long now = src.getServer().overworld().getGameTime();
        int shown = 0;
        for (com.k33bz.sanctuary.anchor.AnchorState.PlacedAnchor a
                : com.k33bz.sanctuary.anchor.AnchorState.get().anchors) {
            if (filter != null && !com.k33bz.sanctuary.anchor.AnchorState.matches(a, filter)) {
                continue;
            }
            shown++;
            String owner = a.owner == null ? "server" : a.owner;
            String id = com.k33bz.sanctuary.anchor.AnchorState.shortId(a.id);
            String named = a.name == null || a.name.isBlank() ? "" : " \"" + a.name + "\"";
            String[] t = com.k33bz.sanctuary.anchor.AnchorUpkeep.remaining(a, now);
            String precise = a.isExempt() ? ""
                    : String.format(java.util.Locale.ROOT, " [%.1fh]", a.hoursLeft(now));
            src.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                    "  [%s]%s (%.0f, %d, %.0f) r=%.0f — %s — %s%s",
                    id, named, a.x, a.y, a.z, a.radius, owner, t[0], precise)), false);
        }
        if (filter != null && shown == 0) {
            src.sendSuccess(() -> Component.literal("  (no anchors match)"), false);
        }
        return 1;
    }

    private static int anchorAdd(CommandContext<CommandSourceStack> ctx) {
        double x = DoubleArgument.getDouble(ctx, "x");
        double z = DoubleArgument.getDouble(ctx, "z");
        double r = DoubleArgument.getDouble(ctx, "radius");
        if (cfg().anchors == null) {
            cfg().anchors = new java.util.ArrayList<>();
        }
        cfg().anchors.add(new SanctuaryConfig.Anchor(x, z, r));
        ctx.getSource().sendSuccess(() -> Component.literal("Added anchor (" + x + ", " + z + ") safeRadius=" + r + " (live)"), true);
        return 1;
    }

    private static int anchorClear(CommandContext<CommandSourceStack> ctx) {
        if (cfg().anchors != null) {
            cfg().anchors.clear();
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Cleared all danger anchors (live)."), true);
        return 1;
    }
}
