package com.k33bz.sanctuary.anchor;

import com.google.gson.JsonParser;
import com.k33bz.sanctuary.anchor.BaseRepairRules.Mode;
import com.k33bz.sanctuary.anchor.BaseRepairRules.Outcome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** System 12 — base auto-repair policy. */
class BaseRepairRulesTest {

    private static final long H = (long) AnchorFuel.TICKS_PER_HOUR;

    // Mirrors the SanctuaryConfig defaults so the tests read like the shipped balance.
    private static final List<Double> HARDNESS = List.of(0.6, 2.0, 5.0);
    private static final List<String> PRECIOUS = List.of(
            "minecraft:diamond_block", "minecraft:netherite_block", "minecraft:beacon");
    private static final List<Double> DELAY_S = List.of(60.0, 300.0, 1800.0, 14400.0);
    private static final List<Double> COST_H = List.of(0.001, 0.005, 0.05, 0.5);

    // --- tiers: cheaper blocks are lower tiers ---

    @Test
    void tiersRiseWithHardness() {
        assertEquals(0, BaseRepairRules.tier(0.5, "minecraft:dirt", HARDNESS, PRECIOUS));
        assertEquals(0, BaseRepairRules.tier(0.6, "minecraft:sand", HARDNESS, PRECIOUS)); // inclusive ceiling
        assertEquals(1, BaseRepairRules.tier(1.5, "minecraft:stone", HARDNESS, PRECIOUS));
        assertEquals(1, BaseRepairRules.tier(2.0, "minecraft:oak_planks", HARDNESS, PRECIOUS));
        assertEquals(2, BaseRepairRules.tier(5.0, "minecraft:iron_block", HARDNESS, PRECIOUS));
        assertEquals(3, BaseRepairRules.tier(50.0, "minecraft:obsidian", HARDNESS, PRECIOUS));
    }

    @Test
    void preciousBlocksAreTopTierEvenWhenSoft() {
        // A diamond block is only hardness 5, but it must never rebuild on the cheap schedule.
        assertEquals(3, BaseRepairRules.tier(5.0, "minecraft:diamond_block", HARDNESS, PRECIOUS));
        assertEquals(3, BaseRepairRules.tier(3.0, "minecraft:beacon", HARDNESS, PRECIOUS));
    }

    @Test
    void unbreakableHardnessIsTopTier() {
        assertEquals(3, BaseRepairRules.tier(-1.0, "minecraft:bedrock", HARDNESS, PRECIOUS));
    }

    // --- delay and cost scale with the owner's chosen speed ---

    @Test
    void cheapBlocksComeBackFasterAndCheaper() {
        long dirt = BaseRepairRules.delayTicks(0, Mode.NORMAL, DELAY_S);
        long netherite = BaseRepairRules.delayTicks(3, Mode.NORMAL, DELAY_S);
        assertEquals(60 * 20, dirt);
        assertEquals(14400 * 20, netherite);
        assertTrue(BaseRepairRules.costHours(0, Mode.NORMAL, COST_H)
                < BaseRepairRules.costHours(3, Mode.NORMAL, COST_H));
    }

    @Test
    void fasterModesWaitLessButBurnMore() {
        long slow = BaseRepairRules.delayTicks(1, Mode.SLOW, DELAY_S);
        long normal = BaseRepairRules.delayTicks(1, Mode.NORMAL, DELAY_S);
        long fast = BaseRepairRules.delayTicks(1, Mode.FAST, DELAY_S);
        long turbo = BaseRepairRules.delayTicks(1, Mode.TURBO, DELAY_S);
        assertTrue(slow > normal && normal > fast && fast > turbo);

        double cSlow = BaseRepairRules.costHours(1, Mode.SLOW, COST_H);
        double cNormal = BaseRepairRules.costHours(1, Mode.NORMAL, COST_H);
        double cTurbo = BaseRepairRules.costHours(1, Mode.TURBO, COST_H);
        assertTrue(cSlow < cNormal && cNormal < cTurbo);
    }

    @Test
    void queuedDamageFollowsTheSpeedTheOwnerHasNow() {
        long hit = 1_000_000L;
        long normal = BaseRepairRules.dueAt(hit, 2, Mode.NORMAL, DELAY_S);
        assertEquals(hit + 1800 * 20, normal);
        assertEquals(hit + 180 * 20, BaseRepairRules.dueAt(hit, 2, Mode.TURBO, DELAY_S), "triple price, tenth of the wait");
        assertTrue(BaseRepairRules.dueAt(hit, 2, Mode.SLOW, DELAY_S) > normal, "no fast repair at the slow price");
    }

    @Test
    void delayNeverDropsBelowOneSecond() {
        // Even turbo on the cheapest tier with a zero-second config waits a second, so a blast
        // never rebuilds inside the same tick the explosion is still resolving.
        assertEquals(20, BaseRepairRules.delayTicks(0, Mode.TURBO, List.of(0.0)));
    }

    @Test
    void perTierClampsToTheListEnds() {
        assertEquals(0.5, BaseRepairRules.perTier(COST_H, 99), 0.0);
        assertEquals(0.001, BaseRepairRules.perTier(COST_H, -3), 0.0);
        assertEquals(0.0, BaseRepairRules.perTier(List.of(), 1), 0.0);
    }

    // --- paying for repairs out of the fuel bank ---

    @Test
    void repairsDrainTheFuelBank() {
        long now = 1_000_000L;
        long expiry = now + 10 * H;
        long after = BaseRepairRules.paidExpiry(expiry, 0.5);
        assertEquals(expiry - H / 2, after); // half an hour of fuel gone
        assertEquals(9.5, AnchorFuel.hoursLeft(after, now), 1e-9);
    }

    @Test
    void repairsNeverTipASanctuaryIntoDormancy() {
        long now = 1_000_000L;
        long expiry = now + H;                      // one hour left
        assertTrue(BaseRepairRules.canAfford(expiry, now, 0.5, 0.5));   // leaves exactly the reserve
        assertFalse(BaseRepairRules.canAfford(expiry, now, 0.6, 0.5));  // would dip under it
        assertFalse(BaseRepairRules.canAfford(now - 1, now, 0.001, 0.0)); // already dormant
    }

    @Test
    void eternalAnchorsRepairForFree() {
        assertTrue(BaseRepairRules.canAfford(0L, 123L, 1_000.0, 1_000.0));
        assertEquals(0L, BaseRepairRules.paidExpiry(0L, 1_000.0));
    }

    // --- deciding a due journal entry ---

    @Test
    void blastHoleIsRebuilt() {
        assertEquals(Outcome.RESTORE, BaseRepairRules.decide(
                "minecraft:air", "minecraft:air", "minecraft:stone_bricks", true, false, true));
    }

    @Test
    void trampledFarmlandIsRebuiltFromDirt() {
        // dirt is not replaceable, but it is exactly what the trample left behind
        assertEquals(Outcome.RESTORE, BaseRepairRules.decide(
                "minecraft:dirt", "minecraft:dirt", "minecraft:farmland", false, false, true));
    }

    @Test
    void ownerBuildingOverTheSpotWins() {
        // The owner put glass where the wall was: never overwrite a player's newer choice.
        assertEquals(Outcome.SUPERSEDED, BaseRepairRules.decide(
                "minecraft:glass", "minecraft:air", "minecraft:stone_bricks", false, false, true));
    }

    @Test
    void alreadyFixedByHandIsDropped() {
        assertEquals(Outcome.SUPERSEDED, BaseRepairRules.decide(
                "minecraft:stone_bricks", "minecraft:air", "minecraft:stone_bricks", false, false, true));
    }

    @Test
    void waterFlowingIntoTheHoleDoesNotBlockTheRepair() {
        // water/fire/grass are replaceable: the repair overwrites them
        assertEquals(Outcome.RESTORE, BaseRepairRules.decide(
                "minecraft:water", "minecraft:air", "minecraft:oak_planks", true, false, true));
    }

    @Test
    void blockedOrBrokeWaits() {
        assertEquals(Outcome.WAIT, BaseRepairRules.decide(
                "minecraft:air", "minecraft:air", "minecraft:dirt", true, true, true));
        assertEquals(Outcome.WAIT, BaseRepairRules.decide(
                "minecraft:air", "minecraft:air", "minecraft:dirt", true, false, false));
    }

    // --- the journal scan ---

    /** Passes of {@code checks} checks and {@code budget} rebuilds until nothing restorable is left. */
    private static int passesUntilDone(List<Boolean> restorable, int checks, int budget) {
        int start = 0;
        for (int pass = 1; pass <= 1000; pass++) {
            int i = start;
            int checksLeft = checks;
            int budgetLeft = budget;
            while (i < restorable.size() && checksLeft > 0 && budgetLeft > 0) {
                checksLeft--;
                if (restorable.get(i)) {
                    restorable.remove(i);
                    budgetLeft--;
                } else {
                    i++;
                }
            }
            if (!restorable.contains(true)) {
                return pass;
            }
            start = BaseRepairRules.nextScanStart(start, i, restorable.size(), checksLeft <= 0);
        }
        return -1;
    }

    @Test
    void blockedEntriesDoNotHideTheOnesBehindThem() {
        List<Boolean> queue = new java.util.ArrayList<>(java.util.Collections.nCopies(1000, false));
        queue.addAll(java.util.Collections.nCopies(40, true));
        int passes = passesUntilDone(queue, 256, 8);
        assertTrue(passes > 0 && passes <= 10, "4 passes to get there, 5 to rebuild; took " + passes);
        assertEquals(1000, queue.size(), "blocked entries are kept");
    }

    @Test
    void theScanStartsOverAtTheEndAndStaysWhereItIsProductive() {
        assertEquals(0, BaseRepairRules.nextScanStart(512, 700, 700, false));
        assertEquals(0, BaseRepairRules.nextScanStart(512, 700, 700, true));
        assertEquals(768, BaseRepairRules.nextScanStart(512, 768, 2000, true));
        assertEquals(0, BaseRepairRules.nextScanStart(0, 9, 100, false), "a door's upper half comes back next second");
    }

    // --- modes ---

    @Test
    void modeParsingAndCycling() {
        assertEquals(Mode.FAST, Mode.parse("fast", Mode.NORMAL));
        assertEquals(Mode.NORMAL, Mode.parse(null, Mode.NORMAL));
        assertEquals(Mode.SLOW, Mode.parse("warp9", Mode.SLOW));
        assertEquals(Mode.OFF, Mode.TURBO.next());
        assertEquals(Mode.SLOW, Mode.OFF.next());
        assertEquals("Turbo", Mode.TURBO.label());
    }

    // --- which sanctuary covers a block ---

    @Test
    void coverIsInclusiveCircle() {
        assertTrue(BaseRepairRules.covers(0.5, 0.5, 128, 128.5, 0.5));
        assertFalse(BaseRepairRules.covers(0.5, 0.5, 128, 129.5, 0.5));
        assertFalse(BaseRepairRules.covers(0.5, 0.5, 128, 100.5, 100.5)); // corner of the square is outside
    }

    // --- daily budget: outsiders can't empty the bank ---

    @Test
    void theDailyBudgetStopsAndResets() {
        long today = BaseRepairRules.day(100 * 24 * H);
        assertTrue(BaseRepairRules.withinDailyCap(today, 23.5, today, 0.5, 24));
        assertFalse(BaseRepairRules.withinDailyCap(today, 23.6, today, 0.5, 24));
        assertTrue(BaseRepairRules.withinDailyCap(today, 24.0, today + 1, 0.5, 24), "a new day starts at zero");
        assertTrue(BaseRepairRules.withinDailyCap(today, 9999, today, 0.5, 0), "0 = no limit");
        assertEquals(today, BaseRepairRules.day(100 * 24 * H + 24 * H - 1));
        assertEquals(today + 1, BaseRepairRules.day(101 * 24 * H));
    }

    @Test
    void aBlockDearerThanTheWholeBudgetStillComesBack() {
        assertTrue(BaseRepairRules.withinDailyCap(5, 0.0, 5, 1.5, 1.0), "alone, as the day's first");
        assertFalse(BaseRepairRules.withinDailyCap(5, 0.2, 5, 1.5, 1.0));
    }

    /** The attack itself: a full 21x21 nether portal per cycle, on the default prices. */
    @Test
    void aMassRaidCostsAtMostTheBudget() {
        double spent = 0;
        long day = 7;
        for (int block = 0; block < 441; block++) {
            if (BaseRepairRules.withinDailyCap(day, spent, day, 0.5, 24)) {
                spent += 0.5;
            }
        }
        assertEquals(24.0, spent, 1e-9);
    }

    /** A torch checked once before its wall was due, then left alone for a month, still waits for the wall. */
    @Test
    void timeNobodyTriedDoesNotCountAsWaitingForSupport() {
        assertEquals(1000, BaseRepairRules.unsupportedSince(0, 0, 1000));
        assertEquals(1000, BaseRepairRules.unsupportedSince(1000, 1000, 1020), "tried every second: the clock runs");
        long month = 30L * 24 * 72000;
        assertEquals(1020 - 1000 + 0L, (1020 + month) - BaseRepairRules.unsupportedSince(1000, 1020, 1020 + month));
    }

    /** Repairs still queued when a server moves from 26.2 to 26.3 keep their block and its properties. */
    @Test
    void statesSavedBefore263AreReadUnderTheNewKeys() {
        assertEquals(JsonParser.parseString("{id:'minecraft:oak_stairs',properties:{facing:'east',half:'top'}}"),
                BaseRepairRules.currentStateKeys(JsonParser.parseString(
                        "{Name:'minecraft:oak_stairs',Properties:{facing:'east',half:'top'}}")));
        assertEquals(JsonParser.parseString("{id:'minecraft:stone'}"),
                BaseRepairRules.currentStateKeys(JsonParser.parseString("{Name:'minecraft:stone'}")));
    }

    @Test
    void statesSavedOn263AndLaterAreLeftAlone() {
        for (String s : List.of("'minecraft:stone'", "{id:'minecraft:oak_stairs',properties:{facing:'east'}}")) {
            assertEquals(JsonParser.parseString(s), BaseRepairRules.currentStateKeys(JsonParser.parseString(s)));
        }
        assertEquals(null, BaseRepairRules.currentStateKeys(null));
    }
}
